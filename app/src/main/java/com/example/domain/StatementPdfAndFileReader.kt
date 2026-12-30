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
        if (rawLatin.contains("/Encrypt ") || rawLatin.contains("/Encrypt\n") || rawLatin.contains("/Encrypt/")) {
            return PdfTextExtractionResult.PasswordProtected
        }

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
                    val decoded = if (headerLookback.contains("FlateDecode")) {
                        inflateSafe(streamBytes) ?: streamBytes
                    } else {
                        inflateSafe(streamBytes) ?: streamBytes
                    }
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

    suspend fun extractTextFromPdfUriWithOcr(context: Context, uri: Uri, maxPages: Int = 15): Result<String> {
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
