package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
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
import com.example.ui.components.UpiPaymentGuideCard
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

private data class InstalledUpiApp(
    val packageName: String,
    val label: String
)

private val PREFERRED_UPI_PACKAGES = listOf(
    "com.google.android.apps.nbu.paisa.user",
    "com.phonepe.app",
    "net.one97.paytm",
    "in.org.npci.upiapp",
    "in.amazon.mShop.android.shopping",
    "com.dreamplug.androidapp"
)

private fun queryInstalledUpiApps(context: Context): List<InstalledUpiApp> {
    return runCatching {
        val pm = context.packageManager
        val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay?pa=probe@upi&pn=Probe&cu=INR"))
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(probeIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(probeIntent, 0)
        }
        resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg).ifBlank { pkg }
                InstalledUpiApp(packageName = pkg, label = label)
            }
            .distinctBy { it.packageName }
            .sortedBy { app ->
                val idx = PREFERRED_UPI_PACKAGES.indexOf(app.packageName)
                if (idx >= 0) idx else PREFERRED_UPI_PACKAGES.size
            }
    }.getOrDefault(emptyList())
}

private fun copyUpiAndOpenApp(
    context: Context,
    upiId: String,
    preferredPackage: String?,
    onShowMessage: (String) -> Unit
) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("UPI ID", upiId))
    }
    val pm = context.packageManager
    val targetPkg = preferredPackage?.takeIf { pkg ->
        runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
    } ?: PREFERRED_UPI_PACKAGES.firstOrNull { pkg ->
        runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
    }
    if (targetPkg != null) {
        val launched = runCatching {
            val launchIntent = pm.getLaunchIntentForPackage(targetPkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } ?: error("No launch intent")
            context.startActivity(launchIntent)
        }.isSuccess
        if (launched) {
            onShowMessage("Copied $upiId — paste or scan QR inside the app to pay")
            return
        }
    }
    onShowMessage("Copied $upiId — open Google Pay or PhonePe to paste and pay")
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
    var upiPaymentError by remember { mutableStateOf<String?>(null) }
    var showUpiAppPicker by remember { mutableStateOf(false) }
    var pendingUpiLaunchUri by remember { mutableStateOf<Uri?>(null) }
    val installedUpiApps = remember(context) { queryInstalledUpiApps(context) }

    val upiPayLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val draftToUse = pendingUpiDraft
        pendingUpiDraft = null
        val extras = result.data?.extras
        val response = result.data?.getStringExtra("response")
            ?: extras?.getString("response")
        val statusExtra = result.data?.getStringExtra("Status")
            ?: result.data?.getStringExtra("status")
            ?: extras?.getString("txnStatus")
        when (ContraPaiseEngine.parseUpiPaymentStatus(response, statusExtra)) {
            ContraPaiseEngine.UpiPaymentOutcome.SUCCESS -> {
                upiPaymentError = null
                onShowMessage("UPI payment succeeded — review and save your expense")
                if (draftToUse != null) onUseDraftForRecording(draftToUse)
            }
            ContraPaiseEngine.UpiPaymentOutcome.PENDING -> {
                upiPaymentError = "UPI payment is pending verification. Check your UPI app before saving."
                onShowMessage("UPI payment is pending — verify in your UPI app before recording")
            }
            ContraPaiseEngine.UpiPaymentOutcome.FAILURE -> {
                val msg = ContraPaiseEngine.describeUpiFailure(response, statusExtra)
                upiPaymentError = msg
                onShowMessage(msg)
            }
            ContraPaiseEngine.UpiPaymentOutcome.CANCELLED -> {
                val msg = ContraPaiseEngine.describeUpiFailure(response, statusExtra)
                upiPaymentError = msg
                onShowMessage("Payment cancelled or blocked — use Copy ID & Open App below")
            }
        }
    }

    val launchUpiUriWithPackage: (Uri, ScannedExpenseDraft, String?) -> Unit = { uri, draftForResult, targetPkg ->
        try {
            upiPaymentError = null
            pendingUpiDraft = draftForResult
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                if (!targetPkg.isNullOrBlank()) setPackage(targetPkg)
            }
            upiPayLauncher.launch(intent)
        } catch (_: Exception) {
            pendingUpiDraft = null
            val msg = "Could not open the selected UPI app. Tap Copy ID & Open App to pay directly inside GPay or PhonePe."
            upiPaymentError = msg
            onShowMessage(msg)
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
        upiPaymentError = null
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
                        .heightIn(max = 520.dp)
                        .testTag("scanned_result_card")
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp),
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
                            val isMerchantQr = remember(draft.rawUpiUri, draft.payeeUpiId) {
                                ContraPaiseEngine.isMerchantOrSignedQr(draft.rawUpiUri, draft.payeeUpiId)
                            }
                            if (upiPaymentError != null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("scan_upi_error_banner")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = upiPaymentError.orEmpty(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                            UpiPaymentGuideCard(
                                isMerchantQr = isMerchantQr,
                                initiallyExpanded = isMerchantQr && upiPaymentError == null,
                                testTag = "scan_upi_guide_card"
                            )

                            val triggerDirectUpiLink: (Uri) -> Unit = { uri ->
                                when {
                                    installedUpiApps.isEmpty() -> {
                                        val msg = "No UPI app detected on this device. Tap Copy UPI ID to pay manually or record expense."
                                        upiPaymentError = msg
                                        onShowMessage(msg)
                                    }
                                    installedUpiApps.size == 1 -> {
                                        // Avoid pinning setPackage when only one app exists; GPay rejects some package-locked third-party intents.
                                        launchUpiUriWithPackage(uri, finalDraft, null)
                                    }
                                    else -> {
                                        pendingUpiLaunchUri = uri
                                        pendingUpiDraft = finalDraft
                                        showUpiAppPicker = true
                                    }
                                }
                            }

                            val copyAndOpenLabel = installedUpiApps.firstOrNull()?.let { "Copy ID & Open ${it.label}" }
                                ?: "Copy UPI ID to Pay"

                            if (isMerchantQr) {
                                Button(
                                    onClick = {
                                        copyUpiAndOpenApp(
                                            context = context,
                                            upiId = draft.payeeUpiId,
                                            preferredPackage = installedUpiApps.firstOrNull()?.packageName,
                                            onShowMessage = onShowMessage
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("scan_copy_and_open_upi_button")
                                ) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(copyAndOpenLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                if (!draft.receiptPath.isNullOrBlank()) {
                                    FilledTonalButton(
                                        onClick = {
                                            val shared = ReceiptAttachmentStore.shareReceipt(context, draft.receiptPath, draft.title)
                                            if (!shared) {
                                                onShowMessage("Could not share QR image — tap Copy ID & Open App instead")
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("scan_share_qr_image_button")
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Share QR Image to UPI App", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        val amt = resolvedPaise
                                        if (amt == null || amt <= 0L) {
                                            onShowMessage("Enter an amount to try a direct UPI link")
                                        } else {
                                            ContraPaiseEngine.buildUpiPaymentUriFromScannedQr(
                                                rawUpiUri = draft.rawUpiUri,
                                                payeeUpiId = draft.payeeUpiId,
                                                payeeName = draft.title,
                                                amountPaise = amt,
                                                transactionNote = draft.note ?: "Expense payment"
                                            ).onSuccess(triggerDirectUpiLink)
                                                .onFailure { err ->
                                                    val msg = err.localizedMessage ?: "Invalid UPI QR details"
                                                    upiPaymentError = msg
                                                    onShowMessage(msg)
                                                }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("scan_pay_upi_and_record_button")
                                ) {
                                    Icon(Icons.Default.CurrencyRupee, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Try Direct UPI Link", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                if (!draft.rawUpiUri.isNullOrBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            ContraPaiseEngine.buildOriginalQrUri(draft.rawUpiUri)
                                                .onSuccess(triggerDirectUpiLink)
                                                .onFailure {
                                                    onShowMessage("Original QR could not be opened — use Copy ID & Open App")
                                                }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("scan_open_original_qr_button")
                                    ) {
                                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Open Original QR in App", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            } else {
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
                                            ).onSuccess(triggerDirectUpiLink)
                                                .onFailure { err ->
                                                    val msg = err.localizedMessage ?: "Invalid UPI QR details"
                                                    upiPaymentError = msg
                                                    onShowMessage(msg)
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

                                if (!draft.receiptPath.isNullOrBlank()) {
                                    FilledTonalButton(
                                        onClick = {
                                            val shared = ReceiptAttachmentStore.shareReceipt(context, draft.receiptPath, draft.title)
                                            if (!shared) {
                                                onShowMessage("Could not share QR image — tap Copy ID & Open App instead")
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("scan_share_qr_image_button")
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Share QR Image to UPI App", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                if (!draft.rawUpiUri.isNullOrBlank() && upiPaymentError != null) {
                                    OutlinedButton(
                                        onClick = {
                                            ContraPaiseEngine.buildOriginalQrUri(draft.rawUpiUri)
                                                .onSuccess(triggerDirectUpiLink)
                                                .onFailure {
                                                    onShowMessage("Original QR could not be opened — use Copy ID & Open App")
                                                }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("scan_open_original_qr_button")
                                    ) {
                                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Open Original QR in App", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        copyUpiAndOpenApp(
                                            context = context,
                                            upiId = draft.payeeUpiId,
                                            preferredPackage = installedUpiApps.firstOrNull()?.packageName,
                                            onShowMessage = onShowMessage
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("scan_copy_and_open_upi_button")
                                ) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(copyAndOpenLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    detectedDraft = null
                                    upiPaymentError = null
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

        if (showUpiAppPicker && pendingUpiLaunchUri != null && pendingUpiDraft != null) {
            val uriToLaunch = pendingUpiLaunchUri!!
            val draftToLaunch = pendingUpiDraft!!
            AlertDialog(
                onDismissRequest = { showUpiAppPicker = false },
                title = { Text("Choose UPI App") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Select an app to try paying directly. If GPay, PhonePe, or Paytm blocks the link under NPCI rules, use Let Android Choose or Copy ID & Open Manually.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        installedUpiApps.forEach { app ->
                            Button(
                                onClick = {
                                    showUpiAppPicker = false
                                    launchUpiUriWithPackage(uriToLaunch, draftToLaunch, app.packageName)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("upi_picker_app_${app.packageName}")
                            ) {
                                Icon(Icons.Default.CurrencyRupee, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Pay with ${app.label}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                showUpiAppPicker = false
                                launchUpiUriWithPackage(uriToLaunch, draftToLaunch, null)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("upi_picker_system_chooser")
                        ) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Let Android Choose (No App Lock)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (!draftToLaunch.payeeUpiId.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    showUpiAppPicker = false
                                    copyUpiAndOpenApp(
                                        context = context,
                                        upiId = draftToLaunch.payeeUpiId,
                                        preferredPackage = installedUpiApps.firstOrNull()?.packageName,
                                        onShowMessage = onShowMessage
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("upi_picker_copy_and_open")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Copy ID & Open Manually")
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(
                        onClick = { showUpiAppPicker = false },
                        modifier = Modifier.testTag("upi_picker_cancel")
                    ) {
                        Text("Cancel")
                    }
                }
            )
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
