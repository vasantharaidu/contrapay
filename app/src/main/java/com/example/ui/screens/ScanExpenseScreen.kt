package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import com.example.data.LedgerCategory
import com.example.data.ReceiptAttachmentStore
import com.example.data.WalletType
import java.io.File
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.domain.ContraPaiseEngine
import com.example.domain.ScanExpenseParser
import com.example.domain.ScanSource
import com.example.domain.ScannedExpenseDraft
import com.example.ui.components.BadgeTone
import com.example.ui.components.ContraCard
import com.example.ui.components.SemanticStatusPill
import com.example.ui.theme.LocalContraSurfaceTokens
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private enum class ScanMode(val label: String) {
    UPI_QR("UPI QR"),
    RECEIPT_OCR("Receipt / Bill")
}

@OptIn(ExperimentalGetImage::class)
@Composable
fun ScanExpenseScreen(
    onBack: () -> Unit,
    onUseDraftForRecording: (ScannedExpenseDraft) -> Unit,
    onShowMessage: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tokens = LocalContraSurfaceTokens.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var scanModeIndex by remember { mutableIntStateOf(0) }
    val scanMode = if (scanModeIndex == 0) ScanMode.UPI_QR else ScanMode.RECEIPT_OCR
    var isTorchOn by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var statusHint by remember { mutableStateOf("Point camera at any Indian UPI QR code") }
    var detectedDraft by remember { mutableStateOf<ScannedExpenseDraft?>(null) }
    var pendingUpiDraft by remember { mutableStateOf<ScannedExpenseDraft?>(null) }
    var editableAmountInput by remember { mutableStateOf("") }

    val upiPayLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val draftToUse = pendingUpiDraft
        pendingUpiDraft = null
        val response = result.data?.getStringExtra("response")
        val statusExtra = result.data?.getStringExtra("Status")
        when (ContraPaiseEngine.parseUpiPaymentStatus(response, statusExtra)) {
            ContraPaiseEngine.UpiPaymentOutcome.SUCCESS -> {
                onShowMessage("UPI payment succeeded — review and save your expense")
                if (draftToUse != null) onUseDraftForRecording(draftToUse)
            }
            ContraPaiseEngine.UpiPaymentOutcome.PENDING -> {
                onShowMessage("UPI payment is pending — verify in your UPI app before recording")
            }
            ContraPaiseEngine.UpiPaymentOutcome.FAILURE -> {
                onShowMessage("UPI app declined the payment. Some merchant QRs block third-party launches — tap Copy UPI ID or scan directly in GPay.")
            }
            ContraPaiseEngine.UpiPaymentOutcome.CANCELLED -> {
                onShowMessage("Payment cancelled or blocked by UPI app. Tap Copy UPI ID to pay directly inside GPay.")
            }
        }
    }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    val scanLock = remember { AtomicBoolean(false) }

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
        )
    }
    val textRecognizer = remember {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                cameraRef?.cameraControl?.enableTorch(false)
            } catch (_: Exception) {
            }
            try {
                barcodeScanner.close()
                textRecognizer.close()
                cameraExecutor.shutdown()
            } catch (_: Exception) {
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            onShowMessage("Camera denied — you can still scan receipts or QR screenshots from Photos")
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(scanMode) {
        if (detectedDraft == null) {
            statusHint = if (scanMode == ScanMode.UPI_QR) {
                "Point camera at any Indian UPI QR code"
            } else {
                "Frame a paper bill or receipt and tap Scan Receipt"
            }
        }
    }

    val applyDetectedDraft: (ScannedExpenseDraft) -> Unit = { draft ->
        detectedDraft = draft
        editableAmountInput = draft.amountPaise?.let { paise ->
            "${paise / 100L}.${(paise % 100L).toString().padStart(2, '0')}"
        } ?: ""
        isProcessing = false
    }

    // Zero-permission Android Photo Picker (Play Policy compliant) for UPI QR or Receipt screenshots
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isProcessing = true
        scanLock.set(true)
        statusHint = "Saving bill photo & reading text..."
        try {
            val savedReceiptPath = ReceiptAttachmentStore.saveFromUri(context, uri)
            val inputImage = InputImage.fromFilePath(context, uri)
            barcodeScanner.process(inputImage)
                .addOnSuccessListener { barcodes ->
                    val upiDraft = barcodes.firstNotNullOfOrNull { barcode ->
                        barcode.rawValue?.let { ScanExpenseParser.parseUpiQr(it, ScanSource.GALLERY_QR) }
                    }
                    if (upiDraft != null) {
                        applyDetectedDraft(upiDraft.copy(receiptPath = savedReceiptPath))
                    } else {
                        // Fall back to ML Kit OCR text recognition for paper bills or UPI screenshots
                        textRecognizer.process(inputImage)
                            .addOnSuccessListener { visionText ->
                                val raw = visionText.text.trim()
                                if (raw.isBlank()) {
                                    // Still allow attaching handwritten/low-contrast bill photo
                                    applyDetectedDraft(
                                        ScannedExpenseDraft(
                                            title = "Attached Bill Receipt",
                                            amountPaise = null,
                                            category = LedgerCategory.OTHER,
                                            preferredWalletType = WalletType.UPI,
                                            note = "Bill photo attached",
                                            source = ScanSource.GALLERY_RECEIPT,
                                            receiptPath = savedReceiptPath
                                        )
                                    )
                                    onShowMessage("Bill attached! Enter the amount manually if handwritten.")
                                } else {
                                    applyDetectedDraft(
                                        ScanExpenseParser.parseReceiptOcrText(raw, ScanSource.GALLERY_RECEIPT)
                                            .copy(receiptPath = savedReceiptPath)
                                    )
                                }
                            }
                            .addOnFailureListener { err ->
                                if (savedReceiptPath != null) {
                                    applyDetectedDraft(
                                        ScannedExpenseDraft(
                                            title = "Attached Bill Receipt",
                                            amountPaise = null,
                                            category = LedgerCategory.OTHER,
                                            preferredWalletType = WalletType.UPI,
                                            note = "Bill photo attached",
                                            source = ScanSource.GALLERY_RECEIPT,
                                            receiptPath = savedReceiptPath
                                        )
                                    )
                                } else {
                                    isProcessing = false
                                    scanLock.set(false)
                                    onShowMessage(err.localizedMessage ?: "Failed to read receipt text")
                                }
                            }
                    }
                }
                .addOnFailureListener { err ->
                    isProcessing = false
                    scanLock.set(false)
                    onShowMessage(err.localizedMessage ?: "Failed to analyze photo")
                }
        } catch (e: Exception) {
            isProcessing = false
            scanLock.set(false)
            onShowMessage(e.localizedMessage ?: "Could not open selected image")
        }
    }

    val launchGalleryPicker = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val captureReceiptFromCamera = {
        val capture = imageCaptureRef
        if (capture == null) {
            onShowMessage("Camera is still initializing...")
        } else if (!isProcessing) {
            isProcessing = true
            scanLock.set(true)
            statusHint = "Capturing & scanning bill photo..."
            val tmpDir = File(context.cacheDir, "camera_tmp").apply { if (!exists()) mkdirs() }
            val tempCaptureFile = File(tmpDir, "scan_${System.currentTimeMillis()}.jpg")
            val outputOptions = ImageCapture.OutputFileOptions.Builder(tempCaptureFile).build()
            capture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        val savedPath = ReceiptAttachmentStore.saveFromFile(context, tempCaptureFile)
                        runCatching { tempCaptureFile.delete() }
                        val targetFile = savedPath?.let { File(it) }
                        if (targetFile == null || !targetFile.exists()) {
                            isProcessing = false
                            scanLock.set(false)
                            onShowMessage("Could not save captured bill photo")
                            return
                        }
                        try {
                            val inputImage = InputImage.fromFilePath(context, Uri.fromFile(targetFile))
                            textRecognizer.process(inputImage)
                                .addOnSuccessListener { visionText ->
                                    val raw = visionText.text.trim()
                                    if (raw.isBlank()) {
                                        applyDetectedDraft(
                                            ScannedExpenseDraft(
                                                title = "Scanned Bill Receipt",
                                                amountPaise = null,
                                                category = LedgerCategory.OTHER,
                                                preferredWalletType = WalletType.UPI,
                                                note = "Bill photo attached",
                                                source = ScanSource.RECEIPT_OCR,
                                                receiptPath = savedPath
                                            )
                                        )
                                        onShowMessage("Bill photo captured & attached — enter amount below.")
                                    } else {
                                        applyDetectedDraft(
                                            ScanExpenseParser.parseReceiptOcrText(raw, ScanSource.RECEIPT_OCR)
                                                .copy(receiptPath = savedPath)
                                        )
                                    }
                                }
                                .addOnFailureListener {
                                    applyDetectedDraft(
                                        ScannedExpenseDraft(
                                            title = "Scanned Bill Receipt",
                                            amountPaise = null,
                                            category = LedgerCategory.OTHER,
                                            preferredWalletType = WalletType.UPI,
                                            note = "Bill photo attached",
                                            source = ScanSource.RECEIPT_OCR,
                                            receiptPath = savedPath
                                        )
                                    )
                                }
                        } catch (e: Exception) {
                            isProcessing = false
                            scanLock.set(false)
                            onShowMessage(e.localizedMessage ?: "Receipt scan failed")
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        runCatching { tempCaptureFile.delete() }
                        isProcessing = false
                        scanLock.set(false)
                        onShowMessage(exception.localizedMessage ?: "Capture failed")
                    }
                }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (hasCameraPermission) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        try {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val imageCapture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .build()
                            imageCaptureRef = imageCapture

                            val imageAnalysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()

                            imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                if (scanModeIndex != 0 || scanLock.get()) {
                                    imageProxy.close()
                                    return@setAnalyzer
                                }
                                val mediaImage = imageProxy.image
                                if (mediaImage == null) {
                                    imageProxy.close()
                                    return@setAnalyzer
                                }
                                val inputImage = InputImage.fromMediaImage(
                                    mediaImage,
                                    imageProxy.imageInfo.rotationDegrees
                                )
                                barcodeScanner.process(inputImage)
                                    .addOnSuccessListener { barcodes ->
                                        if (barcodes.isEmpty() || scanLock.get()) return@addOnSuccessListener
                                        val raw = barcodes.firstNotNullOfOrNull { it.rawValue } ?: return@addOnSuccessListener
                                        val parsed = ScanExpenseParser.parseUpiQr(raw, ScanSource.UPI_QR)
                                        if (parsed != null) {
                                            if (scanLock.compareAndSet(false, true)) {
                                                ContextCompat.getMainExecutor(ctx).execute {
                                                    applyDetectedDraft(parsed)
                                                }
                                            }
                                        } else {
                                            ContextCompat.getMainExecutor(ctx).execute {
                                                statusHint = "Non-UPI QR detected — point at a UPI QR or switch to Receipt / Bill"
                                            }
                                        }
                                    }
                                    .addOnCompleteListener {
                                        imageProxy.close()
                                    }
                            }

                            cameraProvider.unbindAll()
                            cameraRef = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageCapture,
                                imageAnalysis
                            )
                        } catch (e: Exception) {
                            Log.e("ScanExpense", "CameraX bind failed", e)
                            onShowMessage("Camera unavailable — use Pick Photo / Screenshot instead")
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                }
            )

            // Crisp viewfinder reticle overlay
            if (detectedDraft == null) {
                ScanReticleOverlay(
                    isReceiptMode = scanMode == ScanMode.RECEIPT_OCR,
                    accentColor = MaterialTheme.colorScheme.primary
                )
            }
        } else {
            // Permission denied / camera unavailable graceful fallback
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                ContraCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Text("Camera Access Needed for Live Scan", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Grant Camera permission to scan UPI QR codes and paper receipts live, or pick any receipt or UPI screenshot from your gallery without permissions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("grant_camera_permission_button")
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Enable Camera")
                        }
                        OutlinedButton(
                            onClick = launchGalleryPicker,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("permission_fallback_pick_photo")
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Pick Receipt / QR Photo")
                        }
                    }
                }
            }
        }

        // Top Bar Overlay (Back, Mode Switcher, Torch)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("scan_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = "Scan & Record",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f)
                ) {
                    IconButton(
                        onClick = {
                            val next = !isTorchOn
                            isTorchOn = next
                            cameraRef?.cameraControl?.enableTorch(next)
                        },
                        enabled = hasCameraPermission,
                        modifier = Modifier.testTag("scan_torch_button")
                    ) {
                        Icon(
                            imageVector = if (isTorchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                            contentDescription = if (isTorchOn) "Turn flash off" else "Turn flash on",
                            tint = if (isTorchOn) Color(0xFFFFD54F) else Color.White
                        )
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ScanMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = scanModeIndex == idx,
                        onClick = {
                            scanModeIndex = idx
                            detectedDraft = null
                            scanLock.set(false)
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = ScanMode.entries.size),
                        modifier = Modifier.testTag("scan_mode_${mode.name.lowercase()}")
                    ) {
                        Text(mode.label, maxLines = 1)
                    }
                }
            }
        }

        // Bottom Controls OR Scanned Expense Confirmation Card
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val draft = detectedDraft
            if (draft != null) {
                val resolvedPaise = ContraPaiseEngine.parseInrToPaise(editableAmountInput) ?: draft.amountPaise
                val finalDraft = draft.copy(amountPaise = resolvedPaise)

                Surface(
                    shape = RoundedCornerShape(tokens.cornerRadius),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(tokens.borderWidth, tokens.cardBorder),
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scanned_result_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SemanticStatusPill(
                                label = draft.source.badgeLabel,
                                tone = BadgeTone.RECEIVABLE,
                                icon = Icons.Default.CheckCircle
                            )
                            SemanticStatusPill(
                                label = draft.category.displayName,
                                tone = BadgeTone.CONTRA
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = draft.title,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!draft.payeeUpiId.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "UPI ID: ${draft.payeeUpiId}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("UPI ID", draft.payeeUpiId))
                                            onShowMessage("Copied ${draft.payeeUpiId} — paste in GPay to pay directly")
                                        },
                                        modifier = Modifier.testTag("scan_copy_upi_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = "Copy UPI ID",
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            if (!draft.receiptPath.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                SemanticStatusPill(
                                    label = "Bill Photo Attached",
                                    tone = BadgeTone.RECEIVABLE,
                                    icon = Icons.Default.Receipt
                                )
                            }
                        }

                        OutlinedTextField(
                            value = editableAmountInput,
                            onValueChange = { input ->
                                editableAmountInput = input.filter { it.isDigit() || it == '.' }
                            },
                            label = {
                                Text(
                                    if (draft.amountPaise != null) "Detected Amount (INR ₹)" else "Enter Amount (INR ₹)"
                                )
                            },
                            placeholder = { Text("e.g. 250.00") },
                            leadingIcon = {
                                Icon(Icons.Default.CurrencyRupee, contentDescription = null)
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("scanned_amount_input")
                        )

                        if (!draft.payeeUpiId.isNullOrBlank()) {
                            Button(
                                onClick = {
                                    val amt = resolvedPaise
                                    if (amt == null || amt <= 0L) {
                                        onShowMessage("Enter an amount to pay via UPI")
                                    } else {
                                        ContraPaiseEngine.buildUpiPaymentUriFromScannedQr(
                                            rawUpiUri = draft.rawUpiUri,
                                            payeeUpiId = draft.payeeUpiId,
                                            payeeName = draft.title,
                                            amountPaise = amt,
                                            transactionNote = draft.note ?: "Expense payment"
                                        ).onSuccess { uri ->
                                            try {
                                                pendingUpiDraft = finalDraft
                                                val intent = Intent(Intent.ACTION_VIEW, uri)
                                                upiPayLauncher.launch(intent)
                                            } catch (_: Exception) {
                                                pendingUpiDraft = null
                                                onShowMessage("No UPI app detected — copy the UPI ID or record expense manually")
                                            }
                                        }.onFailure { err ->
                                            onShowMessage(err.localizedMessage ?: "Invalid UPI QR details")
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("scan_pay_upi_and_record_button")
                            ) {
                                Icon(Icons.Default.CurrencyRupee, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pay via UPI & Record Expense")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    detectedDraft = null
                                    scanLock.set(false)
                                    statusHint = if (scanMode == ScanMode.UPI_QR) {
                                        "Point camera at any Indian UPI QR code"
                                    } else {
                                        "Frame a paper bill or receipt and tap Scan Receipt"
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("scan_again_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Scan Again", maxLines = 1)
                            }
                            if (draft.payeeUpiId.isNullOrBlank()) {
                                Button(
                                    onClick = { onUseDraftForRecording(finalDraft) },
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .height(48.dp)
                                        .testTag("scan_record_expense_button")
                                ) {
                                    Text("Record Expense", maxLines = 1)
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = { onUseDraftForRecording(finalDraft) },
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .height(48.dp)
                                        .testTag("scan_record_expense_button")
                                ) {
                                    Text("Record Only", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isProcessing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        }
                        Text(
                            text = statusHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = launchGalleryPicker,
                        enabled = !isProcessing,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("scan_pick_photo_button")
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick Photo / QR", maxLines = 1)
                    }

                    if (scanMode == ScanMode.RECEIPT_OCR && hasCameraPermission) {
                        Button(
                            onClick = captureReceiptFromCamera,
                            enabled = !isProcessing,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("scan_capture_receipt_button")
                        ) {
                            Icon(Icons.Default.Receipt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan Receipt", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanReticleOverlay(
    isReceiptMode: Boolean,
    accentColor: Color
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val frameWidth = if (isReceiptMode) size.width * 0.84f else size.width * 0.68f
        val frameHeight = if (isReceiptMode) size.height * 0.44f else frameWidth
        val left = (size.width - frameWidth) / 2f
        val top = (size.height - frameHeight) / 2f - 24.dp.toPx()
        val cornerRadius = 20.dp.toPx()

        // Subtle scrim border around viewfinder
        drawRoundRect(
            color = Color.White.copy(alpha = 0.85f),
            topLeft = Offset(left, top),
            size = Size(frameWidth, frameHeight),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            style = Stroke(width = 2.dp.toPx())
        )
        drawRoundRect(
            color = accentColor.copy(alpha = 0.25f),
            topLeft = Offset(left - 3.dp.toPx(), top - 3.dp.toPx()),
            size = Size(frameWidth + 6.dp.toPx(), frameHeight + 6.dp.toPx()),
            cornerRadius = CornerRadius(cornerRadius + 2.dp.toPx(), cornerRadius + 2.dp.toPx()),
            style = Stroke(width = 3.dp.toPx())
        )
    }
}
