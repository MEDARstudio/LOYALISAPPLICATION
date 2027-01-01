package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import com.example.util.BarcodeHelper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.data.model.Voucher
import com.example.data.model.VoucherItem
import com.example.ui.components.LoyalisBarcodeView
import com.example.ui.components.NationalTransferDialog
import com.example.ui.components.OfficialReceiptModal
import com.example.ui.components.PickupCinDialog
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.NationalPurple
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDarkest
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.SafetyOrange
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.VoucherViewModel
import com.example.util.Formatters
import com.example.util.LoyalisBarcodeSecurity

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TrackingScannerScreen(
    viewModel: VoucherViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val config by viewModel.agencyConfig.collectAsState()
    val allVouchers by viewModel.rawVouchers.collectAsState()
    val scannedVoucher by viewModel.scannedVoucher.collectAsState()
    val scanError by viewModel.scanErrorMessage.collectAsState()
    val scanNotice by viewModel.scanSuccessNotice.collectAsState()
    val isVerified by viewModel.isBarcodeVerified.collectAsState()

    var manualTrackingInput by remember { mutableStateOf("") }
    var showReceiptModal by remember { mutableStateOf(false) }
    var showPickupCinDialog by remember { mutableStateOf(false) }
    var showNationalTransferDialog by remember { mutableStateOf(false) }
    var pickupCinDefaultDeliver by remember { mutableStateOf(true) }
    val savedCarriers by viewModel.savedCarriers.collectAsState()
    val allCities by viewModel.allCities.collectAsState()
    val currentSession by viewModel.currentSession.collectAsState()

    // Photo picker for decoding barcodes from saved photos/gallery
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream)
                    if (bitmap != null) {
                        val decoded = BarcodeHelper.decodeFromBitmap(bitmap)
                        if (!decoded.isNullOrBlank()) {
                            val tracking = BarcodeHelper.extractTrackingNumber(decoded)
                            manualTrackingInput = tracking
                            viewModel.scanBarcodePayload(tracking)
                        } else {
                            viewModel.scanBarcodePayload(uri.lastPathSegment ?: "")
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    // Camera permission check
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("tracking_scanner_screen"),
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.QrCode, contentDescription = null, tint = SafetyOrange)
                        Text(
                            text = "Scanner QR Code Loyalis",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (scannedVoucher != null) {
                        IconButton(onClick = { viewModel.clearScannedVoucher() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Réinitialiser", tint = SafetyOrange)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianCard)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianDarkest),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
            // Proprietary Security Notice Banner
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = ObsidianElevated),
                shape = RoundedCornerShape(12.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ObsidianSurface))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(SafetyOrange.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Protocole de Scan Sécurisé Exclusif",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Ce scanner décode uniquement les codes-barres officiels de l'application Loyalis Trans et rejette tout code externe.",
                            fontSize = 10.sp,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Scanner Viewport Box (with CameraX Preview & Animated Laser)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(ObsidianSurface))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Viseur Caméra en Direct",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = TextPrimary
                        )

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (hasCameraPermission) EmeraldSuccess.copy(alpha = 0.15f) else AmberWarning.copy(alpha = 0.15f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (hasCameraPermission) "Caméra Prête" else "Permission Requise",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (hasCameraPermission) EmeraldSuccess else AmberWarning
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Viewfinder Screen
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
                            .border(2.dp, ObsidianSurface, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (hasCameraPermission) {
                            // CameraX Live Feed with Real-Time Barcode Analyzer
                            AndroidView(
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
                                            val imageAnalysis = ImageAnalysis.Builder()
                                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                                .build()
                                                .also { analysis ->
                                                    analysis.setAnalyzer(ContextCompat.getMainExecutor(ctx)) { imageProxy ->
                                                        try {
                                                            if (scannedVoucher == null) {
                                                                val decodedText = BarcodeHelper.decodeFromImageProxy(imageProxy)
                                                                if (!decodedText.isNullOrBlank()) {
                                                                    val tracking = BarcodeHelper.extractTrackingNumber(decodedText)
                                                                    manualTrackingInput = tracking
                                                                    viewModel.scanBarcodePayload(tracking)
                                                                }
                                                            }
                                                        } catch (_: Exception) {
                                                        } finally {
                                                            imageProxy.close()
                                                        }
                                                    }
                                                }
                                            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                                            cameraProvider.unbindAll()
                                            cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageAnalysis)
                                        } catch (_: Exception) {
                                            // Handled gracefully in mock / container environments
                                        }
                                    }, ContextCompat.getMainExecutor(ctx))
                                    previewView
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Animated Laser Reticle Overlay
                        ScannerOverlay(isActive = scannedVoucher == null)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Photo Gallery Barcode Scanner Button
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scan_from_photo_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Scanner le code-barres depuis une Photo / Galerie", fontSize = 12.sp, color = TextPrimary)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Quick Search by Number or Scanned Code
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = manualTrackingInput,
                            onValueChange = { manualTrackingInput = it },
                            placeholder = { Text("Scanner ou saisir N° bon...", fontSize = 12.sp, color = TextSecondary) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("scan_input_field"),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = ObsidianDarkest,
                                unfocusedContainerColor = ObsidianDarkest,
                                focusedBorderColor = SafetyOrange,
                                unfocusedBorderColor = ObsidianSurface,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )

                        Button(
                            onClick = {
                                if (manualTrackingInput.isNotBlank()) {
                                    viewModel.scanBarcodePayload(manualTrackingInput.trim())
                                }
                            },
                            modifier = Modifier.testTag("scan_submit_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = "Scanner")
                        }
                    }

                    // Test Barcode Quick Action Chips (Debug builds only — hidden in production)
                    if (BuildConfig.DEBUG && allVouchers.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Tester le scan instantané d'un bon :",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                allVouchers.take(4).forEach { voucher ->
                                    Surface(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                // Generate exact proprietary payload and scan it!
                                                val payload = LoyalisBarcodeSecurity.encodeBarcodePayload(voucher.trackingNumber)
                                                manualTrackingInput = voucher.trackingNumber
                                                viewModel.scanBarcodePayload(payload)
                                            }
                                            .testTag("test_scan_chip_${voucher.trackingNumber}"),
                                        color = ObsidianElevated,
                                        shape = RoundedCornerShape(8.dp),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, ObsidianSurface)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(12.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Bon #${voucher.trackingNumber}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary
                                            )
                                        }
                                    }
                                }

                                // Foreign barcode test chip (to demonstrate that non-Loyalis barcodes are rejected!)
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            viewModel.scanBarcodePayload("EAN13:6191234567890")
                                        }
                                        .testTag("test_foreign_scan_chip"),
                                    color = RoseDanger.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, RoseDanger.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Warning, contentDescription = null, tint = RoseDanger, modifier = Modifier.size(12.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Tester code externe (rejet)",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = RoseDanger
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Error alert if invalid / foreign barcode
            if (scanError != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scan_error_card"),
                    colors = CardDefaults.cardColors(containerColor = RoseDanger.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(12.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(RoseDanger.copy(alpha = 0.4f)))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = RoseDanger, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Scan non reconnu ou non autorisé",
                                color = RoseDanger,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = scanError ?: "",
                                color = TextPrimary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Success notice if barcode verified
            if (scanNotice != null && scannedVoucher != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scan_success_card"),
                    colors = CardDefaults.cardColors(containerColor = EmeraldSuccess.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(12.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(EmeraldSuccess.copy(alpha = 0.4f)))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Code-Barres Authentifié avec Succès !",
                                color = EmeraldSuccess,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Bon officiel Loyalis Trans détecté automatiquement.",
                                color = TextPrimary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // SCANNED VOUCHER AUTO-DISPLAY & INTERACTIVE STATUS CHANGER
            // Requirement: "quand je scanne le code a barre il me donne automatique le bon si je veux le voire ou changer son statut"
            if (scannedVoucher != null) {
                val voucher = scannedVoucher!!

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scanned_voucher_card"),
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(16.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SafetyOrange.copy(alpha = 0.5f)))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        // Header with Tracking & Verified Badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Bon N° ${voucher.trackingNumber}",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 18.sp,
                                        color = SafetyOrange
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    text = "Créé le ${Formatters.formatDate(voucher.createdAt)}",
                                    fontSize = 10.sp,
                                    color = TextSecondary
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(EmeraldSuccess.copy(alpha = 0.18f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = voucher.status.replace("_", " "),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Black,
                                    color = EmeraldSuccess
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Real Code 128 Barcode Display
                        LoyalisBarcodeView(
                            trackingNumber = voucher.trackingNumber,
                            height = 48.dp,
                            showDetails = false
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = ObsidianSurface)
                        Spacer(modifier = Modifier.height(12.dp))

                        // Itinerary: Departure ➔ Destination
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianDarkest)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("VILLE DE DÉPART", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                Text(voucher.departureCity, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            }
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = SafetyOrange, modifier = Modifier.size(18.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text("DESTINATION", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                                Text(voucher.destinationCity, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SafetyOrange)
                            }
                        }



                        Spacer(modifier = Modifier.height(12.dp))

                        // Sender & Recipient with Quick Call Buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Sender Box
                            Card(
                                modifier = Modifier.weight(1f),
                                colors = CardDefaults.cardColors(containerColor = ObsidianDarkest),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("EXPÉDITEUR", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SafetyOrange)
                                    Text(voucher.senderName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${voucher.senderPhone}"))
                                                context.startActivity(intent)
                                            },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Phone, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(12.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(voucher.senderPhone, fontSize = 11.sp, color = EmeraldSuccess, maxLines = 1)
                                    }
                                }
                            }

                            // Recipient Box
                            Card(
                                modifier = Modifier.weight(1f),
                                colors = CardDefaults.cardColors(containerColor = ObsidianDarkest),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("DESTINATAIRE", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SafetyOrange)
                                    Text(voucher.recipientName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${voucher.recipientPhone}"))
                                                context.startActivity(intent)
                                            },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Phone, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(12.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(voucher.recipientPhone, fontSize = 11.sp, color = EmeraldSuccess, maxLines = 1)
                                    }
                                }
                            }
                        }

                        // Remarque & Consigne Spéciale (Affichage percutant)
                        if (voucher.remarks.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(AmberWarning.copy(alpha = 0.16f))
                                    .border(1.5.dp, AmberWarning, RoundedCornerShape(10.dp))
                                    .padding(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(AmberWarning.copy(alpha = 0.25f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PushPin,
                                            contentDescription = null,
                                            tint = AmberWarning,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "REMARQUE / CONSIGNE PARTICULIÈRE :",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Black,
                                            color = AmberWarning
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = voucher.remarks,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        val canSeeScannedAmounts = viewModel.canViewVoucherAmounts(voucher)
                        // Articles & Financial Info
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Colis & Poids", fontSize = 10.sp, color = TextSecondary)
                                Text("${voucher.totalColis} colis • ${voucher.totalWeightKg} kg", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                            }
                            if (canSeeScannedAmounts) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Montant Total", fontSize = 10.sp, color = TextSecondary)
                                    Text(
                                        text = Formatters.formatCurrency(voucher.totalPrice, voucher.currency),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Black,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Statut Paiement: ${Voucher.normalizePaymentStatus(voucher.paymentStatus)}", fontSize = 11.sp, color = TextSecondary)
                            if (canSeeScannedAmounts) {
                                if (voucher.hasRemainingBalance) {
                                    Text("Reste: ${Formatters.formatCurrency(voucher.remainingAmountEur, voucher.currency)}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = RoseDanger)
                                } else {
                                    Text("Soldé (0 ${voucher.displayCurrency})", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = EmeraldSuccess)
                                }
                            }
                        }

                        // Parcel Details (single global voucher status only)
                        val luggageItems = voucher.items
                        if (luggageItems.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Détail des colis :",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextSecondary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ObsidianDarkest)
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                luggageItems.forEach { itm ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = itm.description.ifBlank { "Colis standard" },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (canSeeScannedAmounts) "${itm.weightKg} kg • ${Formatters.formatCurrency(itm.price, voucher.currency)}" else "${itm.weightKg} kg",
                                            fontSize = 10.5.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = ObsidianSurface)
                        Spacer(modifier = Modifier.height(12.dp))

                        // Visual Stepper
                        Text(
                            text = "Acheminement du Colis :",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TrackingStepper(status = voucher.status)

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = ObsidianSurface)
                        Spacer(modifier = Modifier.height(12.dp))

                        // INTERACTIVE STATUS CHANGER
                        // Requirement: "changer son statut"
                        Text(
                            text = "Changer le Statut du Bon Immédiatement :",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = SafetyOrange
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusQuickButton(
                                label = "En attente",
                                isActive = voucher.status == "EN_ATTENTE",
                                activeColor = AmberWarning,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.updateVoucherStatus(voucher, "EN_ATTENTE") }
                            )

                            StatusQuickButton(
                                label = "En transit",
                                isActive = voucher.status == "EN_TRANSIT",
                                activeColor = SafetyOrange,
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.updateVoucherStatus(voucher, "EN_TRANSIT") }
                            )

                            StatusQuickButton(
                                label = "En agence",
                                isActive = Voucher.normalizeStatus(voucher.status) == "ARRIVE_AGENCE",
                                activeColor = Color(0xFF38BDF8),
                                modifier = Modifier.weight(1f),
                                onClick = { viewModel.updateVoucherStatus(voucher, "ARRIVE_AGENCE") }
                            )

                            StatusQuickButton(
                                label = "Livré",
                                isActive = Voucher.normalizeStatus(voucher.status) == "LIVRE",
                                activeColor = EmeraldSuccess,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    pickupCinDefaultDeliver = true
                                    showPickupCinDialog = true
                                }
                            )
                        }

                        if (!voucher.isPaid && viewModel.canEditVoucher(voucher)) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Mettre à jour le Paiement (bon non payé) :",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldSuccess
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatusQuickButton(
                                    label = "Payé",
                                    isActive = false,
                                    activeColor = EmeraldSuccess,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        viewModel.updateVoucherStatusAndPayment(
                                            voucher = voucher,
                                            newStatus = voucher.status,
                                            newPaymentStatus = "PAYE",
                                            newAdvanceAmount = voucher.totalPrice,
                                            updatePayment = true
                                        )
                                    }
                                )
                                StatusQuickButton(
                                    label = "Non payé",
                                    isActive = Voucher.normalizePaymentStatus(voucher.paymentStatus) == "NON_PAYE",
                                    activeColor = RoseDanger,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        viewModel.updateVoucherStatusAndPayment(
                                            voucher = voucher,
                                            newStatus = voucher.status,
                                            newPaymentStatus = "NON_PAYE",
                                            newAdvanceAmount = 0.0,
                                            updatePayment = true
                                        )
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // CIN au retrait (affichage + saisie / modification directe)
                        Surface(
                            onClick = {
                                pickupCinDefaultDeliver = Voucher.normalizeStatus(voucher.status) != "LIVRE"
                                showPickupCinDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (voucher.pickupCin.isNotBlank()) EmeraldSuccess.copy(alpha = 0.14f) else ObsidianDarkest,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (voucher.pickupCin.isNotBlank()) EmeraldSuccess.copy(alpha = 0.5f) else ObsidianSurface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("scanner_pickup_cin_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (voucher.pickupCin.isNotBlank()) "CIN Retrait enregistrée" else "Récupération du colis (CIN)",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (voucher.pickupCin.isNotBlank()) EmeraldSuccess else TextSecondary
                                    )
                                    Text(
                                        text = if (voucher.pickupCin.isNotBlank()) voucher.pickupCin else "Appuyez pour saisir la CIN du client au retrait",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = if (voucher.pickupCin.isNotBlank()) "Modifier" else "Saisir CIN",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (voucher.pickupCin.isNotBlank()) EmeraldSuccess else SafetyOrange
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Transport Externe National (Étape 2 — accessible même si le bon a été créé par un autre USER)
                        Surface(
                            onClick = { showNationalTransferDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            color = if (voucher.hasNationalTransfer) NationalPurple.copy(alpha = 0.16f) else ObsidianDarkest,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (voucher.hasNationalTransfer) NationalPurple.copy(alpha = 0.65f) else NationalPurple.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("scanner_national_transfer_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LocalShipping,
                                        contentDescription = null,
                                        tint = NationalPurple,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = if (voucher.hasNationalTransfer) {
                                                "Transport National • ${voucher.nationalTransferId.ifBlank { "Assigné" }}"
                                            } else {
                                                "Transport Externe National (Étape 2)"
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = NationalPurple
                                        )
                                        Text(
                                            text = if (voucher.hasNationalTransfer) {
                                                "${voucher.nationalCarrierName} → ${voucher.nationalDestinationCity.ifBlank { voucher.destinationCity }}"
                                            } else {
                                                "Ajouter transporteur & prix transfert (sans modifier le bon)"
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = if (voucher.hasNationalTransfer) "Voir" else "Ajouter",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NationalPurple
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Requirement: "si je veux le voire" -> Voir le Bon complet Button
                        Button(
                            onClick = { showReceiptModal = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("view_full_voucher_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = SafetyOrange),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Visibility, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Voir le Bon Complet & Reçu Officiel", fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Reset / Scan Next button
                        OutlinedButton(
                            onClick = {
                                manualTrackingInput = ""
                                viewModel.clearScannedVoucher()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scanner un Autre Bon", color = TextPrimary)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(36.dp))
            }
        }
    }

    if (showPickupCinDialog && scannedVoucher != null) {
        val currentScanned = scannedVoucher!!
        PickupCinDialog(
            voucher = currentScanned,
            defaultMarkDelivered = pickupCinDefaultDeliver,
            onDismiss = { showPickupCinDialog = false },
            onConfirm = { pickupCin, markDelivered ->
                viewModel.confirmPickupWithCin(currentScanned, pickupCin, markDelivered)
                showPickupCinDialog = false
            }
        )
    }

    if (showReceiptModal && scannedVoucher != null) {
        val currentScanned = scannedVoucher!!
        OfficialReceiptModal(
            voucher = currentScanned,
            config = config,
            onDismiss = { showReceiptModal = false },
            onUpdatePhotos = { bonReelUri, casePhotosJson ->
                viewModel.updateVoucherPhotos(currentScanned, bonReelUri, casePhotosJson)
            },
            onSavePickupCin = if (viewModel.canUpdateStatusOrPickupCin(currentScanned)) {
                { pickupCin, markDelivered ->
                    viewModel.confirmPickupWithCin(currentScanned, pickupCin, markDelivered)
                }
            } else null,
            onAssignNationalTransfer = { showNationalTransferDialog = true },
            canSeeAmounts = viewModel.canViewVoucherAmounts(currentScanned)
        )
    }

    if (showNationalTransferDialog && scannedVoucher != null) {
        val currentScanned = scannedVoucher!!
        val carrierNames = remember(savedCarriers) {
            savedCarriers.map { it.name.trim() }.filter { it.isNotBlank() }.distinct().sorted()
        }
        val cityNames = remember(allCities) {
            (allCities.map { it.name.trim() } + Voucher.MOROCCAN_CITIES_PRESET)
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
        }
        NationalTransferDialog(
            voucher = currentScanned,
            carrierSuggestions = carrierNames,
            citySuggestions = cityNames,
            canEditLocked = currentSession?.isAdmin == true,
            onDismiss = { showNationalTransferDialog = false },
            onConfirm = { carrier, dest, cost, notes ->
                viewModel.assignNationalTransferToVoucher(
                    voucher = currentScanned,
                    carrierName = carrier,
                    destinationCity = dest,
                    transferCostEur = cost,
                    notes = notes
                ) { ok ->
                    if (ok) showNationalTransferDialog = false
                }
            }
        )
    }
}

@Composable
private fun StatusQuickButton(
    label: String,
    isActive: Boolean,
    activeColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    if (isActive) {
        Button(
            onClick = onClick,
            modifier = modifier.heightIn(min = 40.dp),
            colors = ButtonDefaults.buttonColors(containerColor = activeColor),
            shape = RoundedCornerShape(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                Spacer(modifier = Modifier.width(2.dp))
                Text(label, fontSize = 10.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.heightIn(min = 40.dp),
            shape = RoundedCornerShape(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Text(label, fontSize = 10.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ScannerOverlay(isActive: Boolean) {
    val infiniteTransition = rememberInfiniteTransition(label = "scanner_laser")
    val laserYPercent by infiniteTransition.animateFloat(
        initialValue = 0.1f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_y"
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        // Reticle Corner Brackets
        Box(
            modifier = Modifier
                .size(width = 240.dp, height = 140.dp)
                .border(2.dp, SafetyOrange.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
        )

        // Moving Laser Beam Canvas
        if (isActive) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val laserY = size.height * laserYPercent
                val startX = size.width * 0.15f
                val endX = size.width * 0.85f

                drawLine(
                    color = SafetyOrange,
                    start = Offset(startX, laserY),
                    end = Offset(endX, laserY),
                    strokeWidth = 3.dp.toPx()
                )

                // Laser glow gradient
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            SafetyOrange.copy(alpha = 0.25f),
                            Color.Transparent
                        ),
                        startY = laserY - 14.dp.toPx(),
                        endY = laserY
                    ),
                    topLeft = Offset(startX, laserY - 14.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(endX - startX, 14.dp.toPx())
                )
            }
        }

        // Hint text under reticle
        Text(
            text = "Alignez le code-barres du bon dans le cadre",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.85f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
        )
    }
}

@Composable
private fun TrackingStepper(status: String) {
    val steps = listOf(
        "EN_ATTENTE" to "Enregistré en agence",
        "EN_TRANSIT" to "En route / Car",
        "ARRIVE_AGENCE" to "Arrivé en agence de destination",
        "LIVRE" to "Livré / Retiré par le destinataire"
    )

    val currentIndex = when (status) {
        "EN_ATTENTE" -> 0
        "EN_TRANSIT" -> 1
        "ARRIVE_AGENCE" -> 2
        "LIVRE" -> 3
        else -> 0
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        steps.forEachIndexed { index, (_, label) ->
            val isPassed = index <= currentIndex
            val isCurrent = index == currentIndex

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (isPassed) EmeraldSuccess else ObsidianSurface),
                    contentAlignment = Alignment.Center
                ) {
                    if (isPassed) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    } else {
                        Text("${index + 1}", fontSize = 10.sp, color = TextSecondary)
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        color = if (isPassed) TextPrimary else TextSecondary
                    )
                }
            }
        }
    }
}
