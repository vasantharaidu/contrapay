package com.example.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.Inflater
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface PdfTextExtractionResult {
    data class ExtractedText(val text: String, val streamCount: Int) : PdfTextExtractionResult
    data class NeedsOcr(val reason: String) : PdfTextExtractionResult
    data object PasswordProtected : PdfTextExtractionResult
}

/**
 * Pure-Kotlin + Android built-in reader for bank & GPay statements:
 *  - SAF / Google Drive / Sheets virtual document byte reader
 *  - Excel (.xlsx) Zip + SAX worksheet table reader
 *  - PDF text stream extractor (FlateDecode + uncompressed)
 *  - PdfRenderer + ML Kit on-device OCR fallback for image-based PDFs & screenshots
 */
object StatementPdfAndFileReader {

    private const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun readBytesFromUri(context: Context, uri: Uri): ByteArray {
        val resolver = context.contentResolver

        val direct = runCatching {
            resolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (direct != null && direct.isNotEmpty()) return direct

        val advertisedTypes = runCatching { resolver.getStreamTypes(uri, "*/*") }.getOrNull().orEmpty().toList()
        val candidateMimes = buildList {
            add("application/pdf")
            add(XLSX_MIME)
            add("text/csv")
            add("text/comma-separated-values")
            add("application/json")
            add("text/plain")
            add("text/html")
            addAll(advertisedTypes)
        }.distinct()

        for (mime in candidateMimes) {
            val virtualBytes = runCatching {
                resolver.openTypedAssetFileDescriptor(uri, mime, null)?.use { afd ->
                    afd.createInputStream().use { it.readBytes() }
                }
            }.getOrNull()
            if (virtualBytes != null && virtualBytes.isNotEmpty()) return virtualBytes
        }

        val pfdBytes = runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { it.readBytes() }
            }
        }.getOrNull()
        if (pfdBytes != null && pfdBytes.isNotEmpty()) return pfdBytes

        error("Could not read selected file. Please save the statement to Downloads and try again.")
    }

    fun isLegacyXls(rawBytes: ByteArray): Boolean =
        rawBytes.size >= 4 &&
            rawBytes[0] == 0xD0.toByte() &&
            rawBytes[1] == 0xCF.toByte() &&
            rawBytes[2] == 0x11.toByte() &&
            rawBytes[3] == 0xE0.toByte()

    fun isZipXlsx(rawBytes: ByteArray): Boolean =
        rawBytes.size >= 4 &&
            rawBytes[0] == 0x50.toByte() &&
            rawBytes[1] == 0x4B.toByte()

    fun isPdf(rawBytes: ByteArray): Boolean {
        if (rawBytes.size < 5) return false
        val header = String(rawBytes, 0, minOf(rawBytes.size, 64), Charsets.ISO_8859_1)
        return header.contains("%PDF-")
    }

    fun isImageBytes(rawBytes: ByteArray): Boolean {
        if (rawBytes.size < 8) return false
        // PNG: 89 50 4E 47
        val isPng = rawBytes[0] == 0x89.toByte() && rawBytes[1] == 0x50.toByte() &&
            rawBytes[2] == 0x4E.toByte() && rawBytes[3] == 0x47.toByte()
        // JPEG: FF D8 FF
        val isJpeg = rawBytes[0] == 0xFF.toByte() && rawBytes[1] == 0xD8.toByte() &&
            rawBytes[2] == 0xFF.toByte()
        // WEBP: RIFF....WEBP
        val isWebp = rawBytes.size >= 12 &&
            String(rawBytes, 0, 4, Charsets.ISO_8859_1) == "RIFF" &&
            String(rawBytes, 8, 4, Charsets.ISO_8859_1) == "WEBP"
        return isPng || isJpeg || isWebp
    }

    fun decodeUtfText(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charset.forName("UTF-16LE"))
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charset.forName("UTF-16BE"))
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        return utf8.removePrefix("\uFEFF")
    }

    // ==================== XLSX READER ====================

    fun parseXlsxSheets(bytes: ByteArray): List<List<List<String>>> {
        var sharedStringsXml: ByteArray? = null
        val worksheetEntries = mutableListOf<Pair<String, ByteArray>>()

        ZipInputStream(BufferedInputStream(ByteArrayInputStream(bytes))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/').removePrefix("./").trimStart('/').lowercase(Locale.US)
                when {
                    name == "xl/sharedstrings.xml" -> sharedStringsXml = zis.readBytes()
                    name.startsWith("xl/worksheets/") && name.endsWith(".xml") -> {
                        worksheetEntries.add(name to zis.readBytes())
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (worksheetEntries.isEmpty()) {
            error("Could not locate worksheet data inside Excel (.xlsx) statement.")
        }

        val orderedSheets = worksheetEntries.sortedWith(
            compareBy<Pair<String, ByteArray>> { (name, _) ->
                Regex("""sheet(\d+)\.xml$""").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
            }.thenBy { it.first }
        )

        val sharedStrings = sharedStringsXml?.let { parseSharedStrings(ByteArrayInputStream(it)) } ?: emptyList()
        return orderedSheets.map { (_, sheetBytes) ->
            parseWorksheetRows(ByteArrayInputStream(sheetBytes), sharedStrings)
        }
    }

    private fun createSaxParser(): javax.xml.parsers.SAXParser {
        return runCatching {
            SAXParserFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }.newSAXParser()
        }.getOrElse {
            SAXParserFactory.newInstance().newSAXParser()
        }
    }

    private fun getAttr(attributes: Attributes?, target: String): String {
        if (attributes == null) return ""
        for (i in 0 until attributes.length) {
            val rawName = attributes.getQName(i).takeIf { !it.isNullOrEmpty() } ?: attributes.getLocalName(i)
            if (localName(rawName) == target) {
                return attributes.getValue(i).orEmpty()
            }
        }
        return attributes.getValue(target).orEmpty()
    }

    private fun parseSharedStrings(stream: InputStream): List<String> {
        val list = mutableListOf<String>()
        createSaxParser().parse(stream, object : DefaultHandler() {
            private var inSi = false
            private var inT = false
            private var inRPh = false
            private val current = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                when (localName(qName?.ifEmpty { localName } ?: localName)) {
                    "si" -> {
                        inSi = true
                        inRPh = false
                        current.setLength(0)
                    }
                    "rph" -> if (inSi) inRPh = true
                    "t" -> if (inSi && !inRPh) inT = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inSi && inT && !inRPh) {
                    current.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (localName(qName?.ifEmpty { localName } ?: localName)) {
                    "t" -> inT = false
                    "rph" -> inRPh = false
                    "si" -> {
                        list.add(current.toString().trim())
                        inSi = false
                        inRPh = false
                    }
                }
            }
        })
        return list
    }

    private fun parseWorksheetRows(stream: InputStream, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        createSaxParser().parse(stream, object : DefaultHandler() {
            private var currentRow = mutableListOf<String>()
            private var cellType = ""
            private var cellColIndex = -1
            private var inValue = false
            private var inInlineText = false
            private var inFormula = false
            private var inRPh = false
            private val cellText = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                when (localName(qName?.ifEmpty { localName } ?: localName)) {
                    "row" -> currentRow = mutableListOf()
                    "c" -> {
                        cellType = getAttr(attributes, "t")
                        val ref = getAttr(attributes, "r")
                        cellColIndex = columnRefToIndex(ref, currentRow.size)
                        cellText.setLength(0)
                        inValue = false
                        inInlineText = false
                        inFormula = false
                        inRPh = false
                    }
                    "f" -> inFormula = true
                    "rph" -> inRPh = true
                    "v" -> inValue = true
                    "t" -> if (!inRPh) inInlineText = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (!inFormula && !inRPh && (inValue || inInlineText)) {
                    cellText.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (localName(qName?.ifEmpty { localName } ?: localName)) {
                    "f" -> inFormula = false
                    "rph" -> inRPh = false
                    "v" -> inValue = false
                    "t" -> inInlineText = false
                    "c" -> {
                        val raw = cellText.toString().trim()
                        val resolved = when (cellType) {
                            "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                            "b" -> if (raw == "1") "TRUE" else "FALSE"
                            else -> raw
                        }
                        if (cellColIndex >= 0) {
                            while (currentRow.size <= cellColIndex) {
                                currentRow.add("")
                            }
                            currentRow[cellColIndex] = resolved.trim()
                        }
                        cellColIndex = -1
                        cellType = ""
                    }
                    "row" -> {
                        if (currentRow.any { it.isNotBlank() }) {
                            rows.add(currentRow.toList())
                        }
                    }
                }
            }
        })
        return rows
    }

    private fun columnRefToIndex(ref: String, fallback: Int): Int {
        val letters = ref.takeWhile { it.isLetter() }.uppercase(Locale.US)
        if (letters.isEmpty()) return fallback
        var col = 0
        for (ch in letters) {
            col = col * 26 + (ch - 'A' + 1)
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun localName(rawName: String?): String {
        val s = rawName ?: return ""
        val idx = s.lastIndexOf(':')
        return if (idx >= 0) s.substring(idx + 1).lowercase(Locale.US) else s.lowercase(Locale.US)
    }

    // ==================== PURE-KOTLIN PDF TEXT EXTRACTOR ====================

    fun extractTextFromPdfBytes(pdfBytes: ByteArray): PdfTextExtractionResult {
        val rawLatin = String(pdfBytes, Charsets.ISO_8859_1)
        if (rawLatin.contains("/Encrypt ") || rawLatin.contains("/Encrypt\n") || rawLatin.contains("/Encrypt/") || rawLatin.contains("/Encrypt\r")) {
            return PdfTextExtractionResult.PasswordProtected
        }

        // Strategy 1: Structured /Type/Page + /ToUnicode CMap + 2D CTM coordinate line reconstruction
        // Handles modern CID/Identity-H subsetted PDFs (e.g., official Google Pay statements, Razorpay/bank PDFs).
        val structured = runCatching { extractStructuredPagesWithCmaps(pdfBytes, rawLatin) }.getOrNull()
        if (structured != null) {
            val structuredText = structured.first
                .replace(Regex("""[ \t]{2,}"""), " ")
                .replace(Regex("""\n{3,}"""), "\n\n")
                .trim()
            val readableLetters = structuredText.count { it.isLetterOrDigit() }
            if (readableLetters >= 24 && structuredText.contains('\n')) {
                return PdfTextExtractionResult.ExtractedText(structuredText, structured.second)
            }
        }

        // Strategy 2: Linear content-stream fallback (simple PDFs without /Type/Page or /ToUnicode maps)
        val extractedChunks = StringBuilder()
        var streamCount = 0
        var searchIdx = 0

        while (searchIdx < rawLatin.length) {
            val streamTagIdx = rawLatin.indexOf("stream", searchIdx)
            if (streamTagIdx < 0) break

            // Ensure "stream" is a standalone keyword, not "endstream" or "/FlateDecode"
            val beforeOk = streamTagIdx == 0 || !rawLatin[streamTagIdx - 1].isLetterOrDigit()
            var dataStart = streamTagIdx + 6
            if (!beforeOk || dataStart >= rawLatin.length) {
                searchIdx = dataStart
                continue
            }
            if (rawLatin[dataStart] == '\r' && dataStart + 1 < rawLatin.length && rawLatin[dataStart + 1] == '\n') {
                dataStart += 2
            } else if (rawLatin[dataStart] == '\n' || rawLatin[dataStart] == '\r') {
                dataStart += 1
            } else {
                searchIdx = dataStart
                continue
            }

            val endStreamIdx = rawLatin.indexOf("endstream", dataStart)
            if (endStreamIdx < 0) break
            streamCount++

            val headerLookback = rawLatin.substring(maxOf(0, streamTagIdx - 220), streamTagIdx)
            val isImageOrFontStream = headerLookback.contains("/Subtype /Image") ||
                headerLookback.contains("/Subtype/Image") ||
                headerLookback.contains("/Length1")

            if (!isImageOrFontStream) {
                var dataEnd = endStreamIdx
                while (dataEnd > dataStart && (pdfBytes[dataEnd - 1] == '\n'.code.toByte() || pdfBytes[dataEnd - 1] == '\r'.code.toByte())) {
                    dataEnd--
                }
                val sliceLen = (dataEnd - dataStart).coerceAtLeast(0)
                if (sliceLen in 8..2_500_000) {
                    val streamBytes = pdfBytes.copyOfRange(dataStart, dataStart + sliceLen)
                    val decoded = inflateSafe(streamBytes) ?: streamBytes
                    val contentStr = String(decoded, Charsets.ISO_8859_1)
                    if (contentStr.contains("BT") && (contentStr.contains("Tj") || contentStr.contains("TJ"))) {
                        val pageText = parsePdfContentStreamText(contentStr)
                        if (pageText.isNotBlank()) {
                            extractedChunks.append(pageText).append('\n')
                        }
                    }
                }
            }
            searchIdx = endStreamIdx + 9
        }

        val combined = extractedChunks.toString()
            .replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()

        val readableLetters = combined.count { it.isLetterOrDigit() }
        return if (readableLetters >= 24 && combined.contains('\n')) {
            PdfTextExtractionResult.ExtractedText(combined, streamCount)
        } else {
            PdfTextExtractionResult.NeedsOcr(
                "PDF uses custom font encoding or scanned pages ($streamCount streams) — rendering pages with OCR."
            )
        }
    }

    private data class PdfCmap(
        val map: Map<Int, String>,
        val codeByteLength: Int
    )

    private data class PositionedText(
        val y: Double,
        val x: Double,
        val text: String
    )

    private fun extractStructuredPagesWithCmaps(pdfBytes: ByteArray, rawLatin: String): Pair<String, Int>? {
        val objects = indexPdfIndirectObjects(rawLatin)
        if (objects.isEmpty()) return null

        val fontCmaps = mutableMapOf<Int, PdfCmap>()
        val globalFontNameToCmap = mutableMapOf<String, PdfCmap>()
        var streamObjCount = 0

        val toUnicodeRefRegex = Regex("""/ToUnicode\s+(\d+)\s+\d+\s+R""")
        val fontNameRegex = Regex("""/Name\s*/([A-Za-z0-9_+.-]+)""")

        for ((oid, range) in objects) {
            val objText = rawLatin.substring(range.first, range.last + 1)
            if (objText.contains("stream")) streamObjCount++
            val cmapMatch = toUnicodeRefRegex.find(objText) ?: continue
            val cmapOid = cmapMatch.groupValues[1].toIntOrNull() ?: continue
            val cmapRange = objects[cmapOid] ?: continue
            val cmapBytes = getDecompressedObjectStream(pdfBytes, rawLatin, cmapRange) ?: continue
            val cmap = parseToUnicodeCMap(String(cmapBytes, Charsets.ISO_8859_1))
            if (cmap.map.isNotEmpty()) {
                fontCmaps[oid] = cmap
                fontNameRegex.find(objText)?.groupValues?.get(1)?.let { name ->
                    globalFontNameToCmap[name] = cmap
                }
            }
        }

        // Collect page objects in tree order when /Pages /Kids is resolvable, else ascending obj id
        val pageOids = collectOrderedPageIds(rawLatin, objects)
        if (pageOids.isEmpty()) return null

        val refPairRegex = Regex("""/([A-Za-z0-9_+.-]+)\s+(\d+)\s+\d+\s+R""")
        val singleContentsRegex = Regex("""/Contents\s+(\d+)\s+\d+\s+R""")
        val arrayContentsRegex = Regex("""/Contents\s*\[([^\]]*)\]""")
        val indirectRefRegex = Regex("""(\d+)\s+\d+\s+R""")
        val fontDictRefRegex = Regex("""/Font\s+(\d+)\s+\d+\s+R""")
        val resourcesRefRegex = Regex("""/Resources\s+(\d+)\s+\d+\s+R""")
        val parentRefRegex = Regex("""/Parent\s+(\d+)\s+\d+\s+R""")

        fun collectFontMap(pageObjText: String): Map<String, PdfCmap> {
            val fmap = mutableMapOf<String, PdfCmap>()
            // 1. Direct references inside page dictionary
            for (m in refPairRegex.findAll(pageObjText)) {
                val alias = m.groupValues[1]
                val targetOid = m.groupValues[2].toIntOrNull() ?: continue
                fontCmaps[targetOid]?.let { fmap[alias] = it }
            }
            // 2. Indirect /Resources or /Font dictionary references
            val resOid = resourcesRefRegex.find(pageObjText)?.groupValues?.get(1)?.toIntOrNull()
            if (resOid != null) {
                val resRange = objects[resOid]
                if (resRange != null) {
                    val resText = rawLatin.substring(resRange.first, resRange.last + 1)
                    for (m in refPairRegex.findAll(resText)) {
                        val alias = m.groupValues[1]
                        val targetOid = m.groupValues[2].toIntOrNull() ?: continue
                        fontCmaps[targetOid]?.let { fmap.putIfAbsent(alias, it) }
                    }
                    val fontDictOid = fontDictRefRegex.find(resText)?.groupValues?.get(1)?.toIntOrNull()
                    if (fontDictOid != null) {
                        objects[fontDictOid]?.let { fdRange ->
                            val fdText = rawLatin.substring(fdRange.first, fdRange.last + 1)
                            for (m in refPairRegex.findAll(fdText)) {
                                val alias = m.groupValues[1]
                                val targetOid = m.groupValues[2].toIntOrNull() ?: continue
                                fontCmaps[targetOid]?.let { fmap.putIfAbsent(alias, it) }
                            }
                        }
                    }
                }
            }
            val directFontDictOid = fontDictRefRegex.find(pageObjText)?.groupValues?.get(1)?.toIntOrNull()
            if (directFontDictOid != null) {
                objects[directFontDictOid]?.let { fdRange ->
                    val fdText = rawLatin.substring(fdRange.first, fdRange.last + 1)
                    for (m in refPairRegex.findAll(fdText)) {
                        val alias = m.groupValues[1]
                        val targetOid = m.groupValues[2].toIntOrNull() ?: continue
                        fontCmaps[targetOid]?.let { fmap.putIfAbsent(alias, it) }
                    }
                }
            }
            // 3. Inherited /Parent resources if page still lacks font entries
            if (fmap.isEmpty()) {
                var parentOid = parentRefRegex.find(pageObjText)?.groupValues?.get(1)?.toIntOrNull()
                var hops = 0
                while (parentOid != null && hops < 4) {
                    val pRange = objects[parentOid] ?: break
                    val pText = rawLatin.substring(pRange.first, pRange.last + 1)
                    for (m in refPairRegex.findAll(pText)) {
                        val alias = m.groupValues[1]
                        val targetOid = m.groupValues[2].toIntOrNull() ?: continue
                        fontCmaps[targetOid]?.let { fmap.putIfAbsent(alias, it) }
                    }
                    parentOid = parentRefRegex.find(pText)?.groupValues?.get(1)?.toIntOrNull()
                    hops++
                }
            }
            // 4. Fallback to global /Name mappings
            for ((k, v) in globalFontNameToCmap) {
                fmap.putIfAbsent(k, v)
            }
            return fmap
        }

        val allLines = mutableListOf<String>()
        var hasCmapDecodedAny = false

        for (pid in pageOids) {
            val pRange = objects[pid] ?: continue
            val pText = rawLatin.substring(pRange.first, pRange.last + 1)
            val fmap = collectFontMap(pText)

            val contentOids = mutableListOf<Int>()
            val single = singleContentsRegex.find(pText)?.groupValues?.get(1)?.toIntOrNull()
            if (single != null) {
                contentOids.add(single)
            } else {
                arrayContentsRegex.find(pText)?.groupValues?.get(1)?.let { arr ->
                    for (m in indirectRefRegex.findAll(arr)) {
                        m.groupValues[1].toIntOrNull()?.let { contentOids.add(it) }
                    }
                }
            }

            val pageTokens = mutableListOf<PositionedText>()
            for (cid in contentOids) {
                val cRange = objects[cid] ?: continue
                val cBytes = getDecompressedObjectStream(pdfBytes, rawLatin, cRange) ?: continue
                val cStr = String(cBytes, Charsets.ISO_8859_1)
                if (!cStr.contains("BT")) continue
                val (tokens, usedCmap) = parseContentStreamPositioned(cStr, fmap)
                if (usedCmap) hasCmapDecodedAny = true
                pageTokens.addAll(tokens)
            }

            if (pageTokens.isNotEmpty()) {
                pageTokens.sortWith(compareByDescending<PositionedText> { it.y }.thenBy { it.x })
                val rows = mutableListOf<Pair<Double, MutableList<PositionedText>>>()
                for (tok in pageTokens) {
                    val last = rows.lastOrNull()
                    if (last != null && kotlin.math.abs(last.first - tok.y) <= 3.5) {
                        last.second.add(tok)
                    } else {
                        rows.add(tok.y to mutableListOf(tok))
                    }
                }
                for ((_, rowItems) in rows) {
                    rowItems.sortBy { it.x }
                    val line = rowItems.joinToString(" ") { it.text.trim() }
                        .replace(Regex("""[ \t]{2,}"""), " ")
                        .trim()
                    if (line.isNotEmpty()) {
                        allLines.add(line)
                    }
                }
            }
        }

        if (allLines.isEmpty()) return null
        // Only trust structured output over linear fallback if CMaps were used or lines look clean/readable
        val joined = allLines.joinToString("\n")
        return if (hasCmapDecodedAny || joined.count { it.isLetterOrDigit() } >= 24) {
            joined to streamObjCount
        } else {
            null
        }
    }

    private fun indexPdfIndirectObjects(rawLatin: String): Map<Int, IntRange> {
        val objects = LinkedHashMap<Int, IntRange>()
        val n = rawLatin.length
        var i = 0
        while (i < n) {
            val objPos = rawLatin.indexOf("obj", i)
            if (objPos < 0) break

            // Verify boundary after "obj"
            val afterPos = objPos + 3
            val afterOk = afterPos >= n || rawLatin[afterPos].isWhitespace() ||
                rawLatin[afterPos] in charArrayOf('<', '[', '/', '(', '%')
            if (!afterOk) {
                i = afterPos
                continue
            }

            // Walk backwards from objPos to confirm "<oid> <gen> obj"
            var p = objPos - 1
            while (p >= 0 && rawLatin[p].isWhitespace()) p--
            val genEnd = p + 1
            while (p >= 0 && rawLatin[p].isDigit()) p--
            val genStart = p + 1
            if (genStart >= genEnd) {
                i = afterPos
                continue
            }
            if (p < 0 || !rawLatin[p].isWhitespace()) {
                i = afterPos
                continue
            }
            while (p >= 0 && rawLatin[p].isWhitespace()) p--
            val oidEnd = p + 1
            while (p >= 0 && rawLatin[p].isDigit()) p--
            val oidStart = p + 1
            if (oidStart >= oidEnd) {
                i = afterPos
                continue
            }
            val beforeOidOk = p < 0 || rawLatin[p].isWhitespace() || rawLatin[p] in charArrayOf('\r', '\n', ']', '>', ')')
            if (!beforeOidOk) {
                i = afterPos
                continue
            }

            val oid = rawLatin.substring(oidStart, oidEnd).toIntOrNull()
            val bodyStart = afterPos
            val endObjPos = findMatchingEndObj(rawLatin, bodyStart)
            if (oid != null && endObjPos > bodyStart) {
                objects[oid] = bodyStart until endObjPos
                i = endObjPos + 6
            } else {
                i = afterPos
            }
        }
        return objects
    }

    private fun findMatchingEndObj(rawLatin: String, bodyStart: Int): Int {
        val n = rawLatin.length
        val nextEndObj = rawLatin.indexOf("endobj", bodyStart)
        if (nextEndObj < 0) return -1
        val nextStream = rawLatin.indexOf("stream", bodyStart)
        if (nextStream in bodyStart until nextEndObj) {
            val prevOk = nextStream == bodyStart || !rawLatin[nextStream - 1].isLetterOrDigit()
            val afterIdx = nextStream + 6
            val isRealStream = prevOk && afterIdx < n && (rawLatin[afterIdx] == '\n' || rawLatin[afterIdx] == '\r')
            if (isRealStream) {
                val dictPrefix = rawLatin.substring(bodyStart, nextStream)
                val directLen = Regex("""/Length\s+(\d+)(?!\s+\d+\s+R)""").find(dictPrefix)?.groupValues?.get(1)?.toIntOrNull()
                var dataStart = afterIdx
                if (rawLatin[dataStart] == '\r' && dataStart + 1 < n && rawLatin[dataStart + 1] == '\n') dataStart += 2
                else dataStart += 1
                val searchFrom = if (directLen != null && directLen in 0..10_000_000 && dataStart + directLen < n) {
                    dataStart + directLen
                } else {
                    dataStart
                }
                val endStreamIdx = rawLatin.indexOf("endstream", searchFrom)
                if (endStreamIdx >= 0) {
                    return rawLatin.indexOf("endobj", endStreamIdx + 9)
                }
            }
        }
        return nextEndObj
    }

    private fun collectOrderedPageIds(rawLatin: String, objects: Map<Int, IntRange>): List<Int> {
        val pageTypeRegex = Regex("""/Type\s*/Page(?![A-Za-z])""")
        val pagesTypeRegex = Regex("""/Type\s*/Pages\b""")
        val kidsRegex = Regex("""/Kids\s*\[([^\]]*)\]""")
        val refRegex = Regex("""(\d+)\s+\d+\s+R""")
        val catalogPagesRegex = Regex("""/Pages\s+(\d+)\s+\d+\s+R""")

        val rootPagesOid = objects.entries.firstOrNull { (_, range) ->
            val txt = rawLatin.substring(range.first, range.last + 1)
            txt.contains("/Type") && txt.contains("/Catalog")
        }?.let { (_, range) ->
            val txt = rawLatin.substring(range.first, range.last + 1)
            catalogPagesRegex.find(txt)?.groupValues?.get(1)?.toIntOrNull()
        }

        val ordered = mutableListOf<Int>()
        val visited = mutableSetOf<Int>()
        fun walk(oid: Int) {
            if (!visited.add(oid)) return
            val range = objects[oid] ?: return
            val txt = rawLatin.substring(range.first, range.last + 1)
            if (pagesTypeRegex.containsMatchIn(txt)) {
                val kids = kidsRegex.find(txt)?.groupValues?.get(1).orEmpty()
                for (m in refRegex.findAll(kids)) {
                    m.groupValues[1].toIntOrNull()?.let { walk(it) }
                }
            } else if (pageTypeRegex.containsMatchIn(txt)) {
                ordered.add(oid)
            }
        }

        if (rootPagesOid != null) {
            walk(rootPagesOid)
        }
        if (ordered.isNotEmpty()) return ordered

        for ((oid, range) in objects.toSortedMap()) {
            val txt = rawLatin.substring(range.first, range.last + 1)
            if (pageTypeRegex.containsMatchIn(txt)) {
                ordered.add(oid)
            }
        }
        return ordered
    }

    private fun getDecompressedObjectStream(pdfBytes: ByteArray, rawLatin: String, objRange: IntRange): ByteArray? {
        val objText = rawLatin.substring(objRange.first, objRange.last + 1)
        val streamRel = objText.indexOf("stream")
        if (streamRel < 0) return null
        val beforeOk = streamRel == 0 || !objText[streamRel - 1].isLetterOrDigit()
        if (!beforeOk) return null
        var dataStartRel = streamRel + 6
        if (dataStartRel >= objText.length) return null
        if (objText[dataStartRel] == '\r' && dataStartRel + 1 < objText.length && objText[dataStartRel + 1] == '\n') {
            dataStartRel += 2
        } else if (objText[dataStartRel] == '\n' || objText[dataStartRel] == '\r') {
            dataStartRel += 1
        } else {
            return null
        }

        val header = objText.substring(0, streamRel)
        val directLen = Regex("""/Length\s+(\d+)(?!\s+\d+\s+R)""").find(header)?.groupValues?.get(1)?.toIntOrNull()
        val dataStartAbs = objRange.first + dataStartRel
        val searchEndFrom = if (directLen != null && directLen in 0..10_000_000 && dataStartRel + directLen <= objText.length) {
            dataStartRel + directLen
        } else {
            dataStartRel
        }
        val endStreamRel = objText.indexOf("endstream", searchEndFrom)
        if (endStreamRel < 0) return null
        var dataEndAbs = objRange.first + endStreamRel
        while (dataEndAbs > dataStartAbs && (pdfBytes[dataEndAbs - 1] == '\n'.code.toByte() || pdfBytes[dataEndAbs - 1] == '\r'.code.toByte())) {
            dataEndAbs--
        }
        val sliceLen = (dataEndAbs - dataStartAbs).coerceAtLeast(0)
        if (sliceLen <= 0 || sliceLen > 5_000_000) return null
        val rawStream = pdfBytes.copyOfRange(dataStartAbs, dataEndAbs)
        return if (header.contains("FlateDecode")) {
            inflateSafe(rawStream) ?: inflateSafeRaw(rawStream) ?: rawStream
        } else {
            rawStream
        }
    }

    private fun parseToUnicodeCMap(cmapText: String): PdfCmap {
        val map = mutableMapOf<Int, String>()
        var byteLen = 1

        val bfcharBlockRegex = Regex("""beginbfchar(.*?)endbfchar""", RegexOption.DOT_MATCHES_ALL)
        val bfcharPairRegex = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""")
        for (blk in bfcharBlockRegex.findAll(cmapText)) {
            for (pair in bfcharPairRegex.findAll(blk.groupValues[1])) {
                val srcHex = pair.groupValues[1]
                val dstHex = pair.groupValues[2]
                if (srcHex.length >= 4) byteLen = 2
                val srcCode = srcHex.toIntOrNull(16) ?: continue
                map[srcCode] = decodeUtf16BeHex(dstHex)
            }
        }

        val bfrangeBlockRegex = Regex("""beginbfrange(.*?)endbfrange""", RegexOption.DOT_MATCHES_ALL)
        val bfrangeEntryRegex = Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*(?:<([0-9A-Fa-f]+)>|\[([^\]]*)\])""", RegexOption.DOT_MATCHES_ALL)
        val hexTokenRegex = Regex("""<([0-9A-Fa-f]+)>""")
        for (blk in bfrangeBlockRegex.findAll(cmapText)) {
            for (m in bfrangeEntryRegex.findAll(blk.groupValues[1])) {
                val s1Hex = m.groupValues[1]
                val s2Hex = m.groupValues[2]
                if (s1Hex.length >= 4) byteLen = 2
                val s1 = s1Hex.toIntOrNull(16) ?: continue
                val s2 = s2Hex.toIntOrNull(16) ?: continue
                if (s2 < s1 || s2 - s1 > 10_000) continue
                val directDst = m.groupValues[3]
                val arrayDst = m.groupValues[4]
                if (directDst.isNotEmpty()) {
                    val dstStart = directDst.toLongOrNull(16) ?: continue
                    for (offset in 0..(s2 - s1)) {
                        val cp = dstStart + offset
                        val str = if (cp in 0..0xFFFF) cp.toInt().toChar().toString()
                        else if (cp <= 0x10FFFF) String(Character.toChars(cp.toInt()))
                        else ""
                        if (str.isNotEmpty()) map[s1 + offset] = str
                    }
                } else if (arrayDst.isNotEmpty()) {
                    var offset = 0
                    for (h in hexTokenRegex.findAll(arrayDst)) {
                        if (s1 + offset <= s2) {
                            map[s1 + offset] = decodeUtf16BeHex(h.groupValues[1])
                        }
                        offset++
                    }
                }
            }
        }
        return PdfCmap(map, byteLen)
    }

    private fun decodeUtf16BeHex(hex: String): String {
        val clean = hex.filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
        if (clean.isEmpty()) return ""
        val padded = if (clean.length % 2 != 0) "${clean}0" else clean
        val bytes = ByteArray(padded.length / 2) { idx ->
            padded.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
        return if (bytes.size >= 2 && bytes.size % 2 == 0) {
            String(bytes, Charset.forName("UTF-16BE"))
        } else {
            String(bytes, Charsets.ISO_8859_1)
        }
    }

    private fun decodeContentBytes(bytes: ByteArray, cmap: PdfCmap?): String {
        if (cmap != null && cmap.map.isNotEmpty()) {
            val sb = StringBuilder()
            if (cmap.codeByteLength == 2 && bytes.size % 2 == 0) {
                var idx = 0
                while (idx < bytes.size) {
                    val code = ((bytes[idx].toInt() and 0xFF) shl 8) or (bytes[idx + 1].toInt() and 0xFF)
                    cmap.map[code]?.let { sb.append(it) }
                    idx += 2
                }
            } else {
                for (b in bytes) {
                    val code = b.toInt() and 0xFF
                    sb.append(cmap.map[code] ?: if (code >= 32) code.toChar().toString() else "")
                }
            }
            return sb.toString()
        }
        return when {
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, Charset.forName("UTF-16BE"))
            bytes.size >= 2 && bytes.size % 2 == 0 && bytes[0] == 0.toByte() ->
                String(bytes, Charset.forName("UTF-16BE"))
            else -> String(bytes, Charsets.ISO_8859_1)
        }.filter { it.code >= 32 }
    }

    private fun multiplyMatrix(m1: DoubleArray, m2: DoubleArray): DoubleArray {
        val a1 = m1[0]; val b1 = m1[1]; val c1 = m1[2]; val d1 = m1[3]; val e1 = m1[4]; val f1 = m1[5]
        val a2 = m2[0]; val b2 = m2[1]; val c2 = m2[2]; val d2 = m2[3]; val e2 = m2[4]; val f2 = m2[5]
        return doubleArrayOf(
            a1 * a2 + b1 * c2,
            a1 * b2 + b1 * d2,
            c1 * a2 + d1 * c2,
            c1 * b2 + d1 * d2,
            e1 * a2 + f1 * c2 + e2,
            e1 * b2 + f1 * d2 + f2
        )
    }

    private fun parseContentStreamPositioned(
        content: String,
        fontMap: Map<String, PdfCmap>
    ): Pair<List<PositionedText>, Boolean> {
        val tokens = mutableListOf<PositionedText>()
        var ctm = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        val stack = ArrayDeque<DoubleArray>()
        var tm = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        var tlm = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        var leading = 0.0
        var curCmap: PdfCmap? = null
        var usedCmap = false

        val operandNums = mutableListOf<Double>()
        var lastFontName: String? = null
        var inArray = false
        val pendingStrings = mutableListOf<ByteArray>()

        val n = content.length
        var i = 0
        while (i < n) {
            val ch = content[i]
            when {
                ch.isWhitespace() -> i++
                ch == '%' -> {
                    while (i < n && content[i] != '\n' && content[i] != '\r') i++
                }
                ch == '[' -> {
                    inArray = true
                    pendingStrings.clear()
                    i++
                }
                ch == ']' -> {
                    inArray = false
                    i++
                }
                ch == '<' && i + 1 < n && content[i + 1] == '<' -> {
                    i += 2
                }
                ch == '>' && i + 1 < n && content[i + 1] == '>' -> {
                    i += 2
                }
                ch == '<' -> {
                    val closeIdx = content.indexOf('>', i + 1)
                    if (closeIdx < 0) {
                        i++
                    } else {
                        val hex = content.substring(i + 1, closeIdx)
                            .filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
                        val padded = if (hex.length % 2 != 0) "${hex}0" else hex
                        val bytes = ByteArray(padded.length / 2) { p ->
                            padded.substring(p * 2, p * 2 + 2).toInt(16).toByte()
                        }
                        if (!inArray) pendingStrings.clear()
                        pendingStrings.add(bytes)
                        i = closeIdx + 1
                    }
                }
                ch == '(' -> {
                    val out = java.io.ByteArrayOutputStream()
                    var idx = i + 1
                    var depth = 1
                    while (idx < n && depth > 0) {
                        val c = content[idx]
                        when {
                            c == '\\' && idx + 1 < n -> {
                                val nxt = content[idx + 1]
                                when (nxt) {
                                    'n' -> out.write('\n'.code)
                                    'r' -> out.write('\r'.code)
                                    't' -> out.write('\t'.code)
                                    'b' -> out.write(8)
                                    'f' -> out.write(12)
                                    '(', ')', '\\' -> out.write(nxt.code)
                                    '\n' -> Unit
                                    '\r' -> if (idx + 2 < n && content[idx + 2] == '\n') idx++
                                    in '0'..'7' -> {
                                        val octEnd = minOf(idx + 4, n)
                                        val oct = content.substring(idx + 1, octEnd).takeWhile { it in '0'..'7' }
                                        oct.toIntOrNull(8)?.let { out.write(it and 0xFF) }
                                        idx += oct.length - 1
                                    }
                                    else -> out.write(nxt.code)
                                }
                                idx += 2
                            }
                            c == '(' -> {
                                depth++
                                out.write(c.code)
                                idx++
                            }
                            c == ')' -> {
                                depth--
                                if (depth > 0) out.write(c.code)
                                idx++
                            }
                            else -> {
                                out.write(c.code and 0xFF)
                                idx++
                            }
                        }
                    }
                    if (!inArray) pendingStrings.clear()
                    pendingStrings.add(out.toByteArray())
                    i = idx
                }
                ch == '/' -> {
                    var idx = i + 1
                    while (idx < n && !content[idx].isWhitespace() && content[idx] !in charArrayOf('/', '<', '>', '[', ']', '(', ')', '%')) {
                        idx++
                    }
                    lastFontName = content.substring(i + 1, idx)
                    i = idx
                }
                ch.isDigit() || ch == '-' || ch == '+' || ch == '.' -> {
                    var idx = i + 1
                    while (idx < n && (content[idx].isDigit() || content[idx] == '.')) idx++
                    if (!inArray) {
                        content.substring(i, idx).toDoubleOrNull()?.let { operandNums.add(it) }
                    }
                    i = idx
                }
                ch == '\'' || ch == '"' -> {
                    tlm = multiplyMatrix(doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, -leading), tlm)
                    tm = tlm.copyOf()
                    if (pendingStrings.isNotEmpty()) {
                        if (curCmap != null) usedCmap = true
                        val txt = pendingStrings.joinToString("") { decodeContentBytes(it, curCmap) }
                        if (txt.isNotBlank()) {
                            val trm = multiplyMatrix(tm, ctm)
                            tokens.add(PositionedText(y = trm[5], x = trm[4], text = txt))
                        }
                        pendingStrings.clear()
                    }
                    operandNums.clear()
                    i++
                }
                ch.isLetter() || ch == '*' -> {
                    var idx = i + 1
                    while (idx < n && (content[idx].isLetterOrDigit() || content[idx] == '*')) idx++
                    val op = content.substring(i, idx)
                    when (op) {
                        "q" -> stack.addLast(ctm.copyOf())
                        "Q" -> if (stack.isNotEmpty()) ctm = stack.removeLast()
                        "cm" -> if (operandNums.size >= 6) {
                            val s = operandNums.size - 6
                            val m = doubleArrayOf(
                                operandNums[s], operandNums[s + 1], operandNums[s + 2],
                                operandNums[s + 3], operandNums[s + 4], operandNums[s + 5]
                            )
                            ctm = multiplyMatrix(m, ctm)
                        }
                        "BT" -> {
                            tm = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
                            tlm = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
                        }
                        "Tf" -> {
                            if (lastFontName != null) {
                                curCmap = fontMap[lastFontName]
                            }
                        }
                        "TL" -> operandNums.lastOrNull()?.let { leading = it }
                        "Tm" -> if (operandNums.size >= 6) {
                            val s = operandNums.size - 6
                            tm = doubleArrayOf(
                                operandNums[s], operandNums[s + 1], operandNums[s + 2],
                                operandNums[s + 3], operandNums[s + 4], operandNums[s + 5]
                            )
                            tlm = tm.copyOf()
                        }
                        "Td" -> if (operandNums.size >= 2) {
                            val tx = operandNums[operandNums.size - 2]
                            val ty = operandNums[operandNums.size - 1]
                            tlm = multiplyMatrix(doubleArrayOf(1.0, 0.0, 0.0, 1.0, tx, ty), tlm)
                            tm = tlm.copyOf()
                        }
                        "TD" -> if (operandNums.size >= 2) {
                            val tx = operandNums[operandNums.size - 2]
                            val ty = operandNums[operandNums.size - 1]
                            leading = -ty
                            tlm = multiplyMatrix(doubleArrayOf(1.0, 0.0, 0.0, 1.0, tx, ty), tlm)
                            tm = tlm.copyOf()
                        }
                        "T*" -> {
                            tlm = multiplyMatrix(doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, -leading), tlm)
                            tm = tlm.copyOf()
                        }
                        "TJ", "Tj" -> if (pendingStrings.isNotEmpty()) {
                            if (curCmap != null) usedCmap = true
                            val txt = pendingStrings.joinToString("") { decodeContentBytes(it, curCmap) }
                            if (txt.isNotBlank()) {
                                val trm = multiplyMatrix(tm, ctm)
                                tokens.add(PositionedText(y = trm[5], x = trm[4], text = txt))
                            }
                            pendingStrings.clear()
                        }
                    }
                    operandNums.clear()
                    i = idx
                }
                else -> i++
            }
        }
        return tokens to usedCmap
    }

    private fun inflateSafeRaw(compressed: ByteArray): ByteArray? {
        return runCatching {
            val inflater = Inflater(true)
            try {
                inflater.setInput(compressed)
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (!inflater.finished() && total < 4_000_000) {
                    val count = inflater.inflate(buf)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        out.write(buf, 0, count)
                        total += count
                    }
                }
                val res = out.toByteArray()
                if (res.isNotEmpty()) res else null
            } finally {
                inflater.end()
            }
        }.getOrNull()
    }

    private fun inflateSafe(compressed: ByteArray): ByteArray? {
        return runCatching {
            val inflater = Inflater()
            try {
                inflater.setInput(compressed)
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (!inflater.finished() && total < 4_000_000) {
                    val count = inflater.inflate(buf)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        out.write(buf, 0, count)
                        total += count
                    }
                }
                val res = out.toByteArray()
                if (res.isNotEmpty()) res else null
            } finally {
                inflater.end()
            }
        }.getOrNull()
    }

    private fun parsePdfContentStreamText(content: String): String {
        val sb = StringBuilder()
        var i = 0
        val n = content.length
        var inArray = false

        fun readLiteralString(startIdx: Int): Pair<String, Int> {
            val out = StringBuilder()
            var idx = startIdx + 1
            var depth = 1
            while (idx < n && depth > 0) {
                val c = content[idx]
                when {
                    c == '\\' && idx + 1 < n -> {
                        val next = content[idx + 1]
                        when (next) {
                            'n' -> out.append('\n')
                            'r' -> out.append(' ')
                            't' -> out.append('\t')
                            '(', ')', '\\' -> out.append(next)
                            in '0'..'7' -> {
                                val octEnd = minOf(idx + 4, n)
                                val oct = content.substring(idx + 1, octEnd).takeWhile { it in '0'..'7' }
                                val code = oct.toIntOrNull(8)
                                if (code != null && code in 32..255) out.append(code.toChar())
                                idx += oct.length
                            }
                            else -> out.append(next)
                        }
                        idx += 2
                    }
                    c == '(' -> {
                        depth++
                        out.append(c)
                        idx++
                    }
                    c == ')' -> {
                        depth--
                        if (depth > 0) out.append(c)
                        idx++
                    }
                    else -> {
                        if (c.code in 32..126 || c.code >= 160) out.append(c)
                        idx++
                    }
                }
            }
            return out.toString() to idx
        }

        fun readHexString(startIdx: Int): Pair<String, Int> {
            val closeIdx = content.indexOf('>', startIdx + 1)
            if (closeIdx < 0) return "" to (startIdx + 1)
            val hex = content.substring(startIdx + 1, closeIdx).filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
            val padded = if (hex.length % 2 != 0) "${hex}0" else hex
            val bytes = ByteArray(padded.length / 2) { p ->
                padded.substring(p * 2, p * 2 + 2).toInt(16).toByte()
            }
            val decoded = when {
                bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                    String(bytes, 2, bytes.size - 2, Charset.forName("UTF-16BE"))
                bytes.size >= 2 && bytes.size % 2 == 0 && bytes[0] == 0.toByte() ->
                    String(bytes, Charset.forName("UTF-16BE"))
                else -> String(bytes, Charsets.ISO_8859_1)
            }.filter { it.code >= 32 }
            return decoded to (closeIdx + 1)
        }

        var lastTokenWasText = false
        while (i < n) {
            val ch = content[i]
            when {
                ch == '(' -> {
                    val (str, nextIdx) = readLiteralString(i)
                    if (str.isNotEmpty()) {
                        if (lastTokenWasText && !inArray && sb.isNotEmpty() && !sb.endsWith("\n") && !sb.endsWith(" ")) {
                            sb.append(' ')
                        }
                        sb.append(str)
                        lastTokenWasText = true
                    }
                    i = nextIdx
                }
                ch == '<' && (i + 1 >= n || content[i + 1] != '<') -> {
                    val (str, nextIdx) = readHexString(i)
                    if (str.isNotEmpty()) {
                        if (lastTokenWasText && !inArray && sb.isNotEmpty() && !sb.endsWith("\n") && !sb.endsWith(" ")) {
                            sb.append(' ')
                        }
                        sb.append(str)
                        lastTokenWasText = true
                    }
                    i = nextIdx
                }
                ch == '[' -> {
                    inArray = true
                    i++
                }
                ch == ']' -> {
                    inArray = false
                    i++
                }
                ch == 'T' && i + 1 < n && (content[i + 1] == 'd' || content[i + 1] == 'D' || content[i + 1] == '*' || content[i + 1] == 'm') -> {
                    // Check if previous numeric Y-shift is significant (newline) or small horizontal move (space)
                    if (content[i + 1] == '*') {
                        if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append('\n')
                    } else {
                        val lookback = content.substring(maxOf(0, i - 28), i).trim()
                        val nums = Regex("""(-?\d+(?:\.\d+)?)""").findAll(lookback).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
                        val dy = if (content[i + 1] == 'm') nums.lastOrNull() ?: 0.0 else nums.lastOrNull() ?: 0.0
                        if (kotlin.math.abs(dy) >= 4.0) {
                            if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append('\n')
                        } else if (sb.isNotEmpty() && !sb.endsWith(" ") && !sb.endsWith("\n")) {
                            sb.append(' ')
                        }
                    }
                    lastTokenWasText = false
                    i += 2
                }
                ch == '\'' || ch == '"' -> {
                    if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append('\n')
                    lastTokenWasText = false
                    i++
                }
                else -> i++
            }
        }
        return sb.toString()
    }

    // ==================== ANDROID PDFRENDERER + ML KIT OCR ====================

    suspend fun extractTextFromPdfUriWithOcr(context: Context, uri: Uri, maxPages: Int = 40): Result<String> {
        return runCatching {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                ?: error("Could not open PDF file descriptor.")
            val pageTexts = mutableListOf<String>()
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                pfd.use { descriptor ->
                    val renderer = try {
                        PdfRenderer(descriptor)
                    } catch (_: SecurityException) {
                        error("This PDF is password-protected. Please unlock it (Print -> Save as PDF without password) or upload CSV / Excel (.xlsx) / GPay screenshot.")
                    }
                    renderer.use { pdf ->
                        val pagesToScan = minOf(pdf.pageCount, maxPages)
                        for (pageIdx in 0 until pagesToScan) {
                            pdf.openPage(pageIdx).use { page ->
                                val scale = minOf(2.0f, 2000f / maxOf(page.width, page.height).coerceAtLeast(1))
                                val bmpW = (page.width * scale).toInt().coerceIn(400, 2200)
                                val bmpH = (page.height * scale).toInt().coerceIn(400, 2800)
                                val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                                try {
                                    bitmap.eraseColor(Color.WHITE)
                                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    val text = recognizeBitmapText(recognizer, bitmap)
                                    if (text.isNotBlank()) {
                                        pageTexts.add(text)
                                    }
                                } finally {
                                    bitmap.recycle()
                                }
                            }
                        }
                    }
                }
            } finally {
                runCatching { recognizer.close() }
            }
            val joined = pageTexts.joinToString("\n").trim()
            if (joined.isBlank()) {
                error("Could not read any transaction lines from this PDF. Try uploading a CSV, Excel (.xlsx), or clearer screenshot.")
            }
            joined
        }
    }

    suspend fun extractTextFromImageUriWithOcr(context: Context, uri: Uri): Result<String> {
        return runCatching {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val inputImage = InputImage.fromFilePath(context, uri)
                val recognized = recognizeInputImageText(recognizer, inputImage).trim()
                if (recognized.isBlank()) {
                    error("No readable transaction text detected in this image. Try a clearer GPay or Bank statement screenshot.")
                }
                recognized
            } finally {
                runCatching { recognizer.close() }
            }
        }
    }

    private suspend fun recognizeBitmapText(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        bitmap: Bitmap
    ): String {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        return recognizeInputImageText(recognizer, inputImage)
    }

    private suspend fun recognizeInputImageText(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        inputImage: InputImage
    ): String = suspendCancellableCoroutine { cont ->
        recognizer.process(inputImage)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result.text.orEmpty())
            }
            .addOnFailureListener { err ->
                if (cont.isActive) cont.resumeWithException(err)
            }
    }
}
