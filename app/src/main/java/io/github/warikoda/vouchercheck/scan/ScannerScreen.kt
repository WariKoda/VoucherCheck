// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.scan

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.warikoda.vouchercheck.R
import io.github.warikoda.vouchercheck.card.BarcodeParser
import io.github.warikoda.vouchercheck.card.CardData
import io.github.warikoda.vouchercheck.card.CardValidationResult
import io.github.warikoda.vouchercheck.card.NumberFormat
import io.github.warikoda.vouchercheck.ocr.PinRoiMapper
import io.github.warikoda.vouchercheck.ocr.TesseractPinOcrEngine
import io.github.warikoda.vouchercheck.provider.ProviderConfig
import io.github.warikoda.vouchercheck.provider.RelativeRect
import io.github.warikoda.vouchercheck.provider.ScanLayoutSpec
import io.github.warikoda.vouchercheck.result.BalanceResult
import io.github.warikoda.vouchercheck.result.CardFingerprint
import io.github.warikoda.vouchercheck.result.SessionTally
import io.github.warikoda.vouchercheck.ui.ResultFormatting
import java.util.concurrent.Executors
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class OcrStatus { OFF, UNAVAILABLE, STARTING, WAITING_FOR_BARCODE, READING, SUGGESTED, MANUAL }

/**
 * Screen 2. Everything entered or scanned here lives in `remember` state, never in saved instance
 * state, so card numbers and PINs vanish with the composition.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerScreen(
    provider: ProviderConfig,
    autoPinOcrEnabled: Boolean,
    tally: SessionTally,
    onCaptured: (CardData) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    var cameraGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var permissionDenied by remember { mutableStateOf(false) }
    var manualMode by remember { mutableStateOf(false) }
    var cameraFailed by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    var scannedRaw by remember { mutableStateOf<String?>(null) }
    var manualPart1 by remember { mutableStateOf("") }
    var manualPart2 by remember { mutableStateOf("") }
    var scanFailure by remember { mutableStateOf<ScanFailureKind?>(null) }
    var pinState by remember(provider.id) { mutableStateOf(provider.pinLength?.let { PinEntryState.empty(it) }) }

    var engine by remember { mutableStateOf<TesseractPinOcrEngine?>(null) }
    var ocrFailed by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraGranted = granted
        if (!granted) {
            permissionDenied = true
            manualMode = true
        }
    }

    val wantsOcr = autoPinOcrEnabled && provider.requiresPin && provider.scanLayout != ScanLayoutSpec.NONE
    DisposableEffect(wantsOcr) {
        if (!wantsOcr) return@DisposableEffect onDispose {}
        var disposed = false
        val job = scope.launch {
            val created = try {
                withContext(Dispatchers.IO) {
                    val built = TesseractPinOcrEngine.create(context)
                    if (!coroutineContext.isActive) {
                        built.close()
                        null
                    } else {
                        built
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } catch (e: LinkageError) {
                null
            }
            if (disposed) {
                created?.close()
            } else if (created == null) {
                ocrFailed = true
            } else {
                engine = created
            }
        }
        onDispose {
            disposed = true
            job.cancel()
            engine?.close()
            engine = null
        }
    }

    val guide = if (provider.scanLayout == ScanLayoutSpec.FREE_CROP) {
        provider.scanLayout.pinRegion?.let { region ->
            viewSize.takeIf { it.width > 0 && it.height > 0 }?.let {
                ViewGuide(PinRoiMapper.regionInFrame(PinRoiMapper.cardFrameInView(it.width, it.height), region), it.width, it.height)
            }
        }
    } else null
    val currentGuide by rememberUpdatedState(guide)

    fun confirmHaptic() {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        view.performHapticFeedback(constant)
    }

    fun handle(event: ScanEvent) {
        when (event) {
            is ScanEvent.BarcodeStable -> {
                if (manualMode) return
                if (event.raw != scannedRaw) {
                    scannedRaw = event.raw
                    pinState = provider.pinLength?.let { PinEntryState.empty(it) }
                    confirmHaptic()
                }
                scanFailure = null
            }
            is ScanEvent.PinRead -> pinState = pinState?.applySuggestion(event.candidate.digits)
            is ScanEvent.Failure -> scanFailure = event.kind
        }
    }

    val analyzer = remember(provider.id, autoPinOcrEnabled) {
        try {
            BarcodeFrameAnalyzer(
                provider = provider,
                autoPinOcrEnabled = autoPinOcrEnabled,
                ocrEngine = { engine },
                viewGuide = { currentGuide },
                onEvent = { event -> mainExecutor.execute { handle(event) } },
            )
        } catch (e: Exception) {
            null
        } catch (e: LinkageError) {
            null
        }
    }
    LaunchedEffect(analyzer, pinState?.edited) { analyzer?.pinReadingWanted = pinState?.edited != true }

    val cameraActive = cameraGranted && !manualMode && !cameraFailed && analyzer != null
    val effectiveRaw = when {
        manualMode -> manualPart1 + manualPart2
        else -> scannedRaw.orEmpty()
    }
    val validation = BarcodeParser.parse(provider.id, effectiveRaw, pinState?.pin)
    val card = (validation as? CardValidationResult.Valid)?.card?.takeIf { !provider.requiresPin || it.pin != null }
    // The PIN is irrelevant for spotting a duplicate, so the number is probed on its own.
    val alreadyChecked = (BarcodeNumberProbe.probe(provider, effectiveRaw) as? NumberProbeResult.Valid)?.number?.let {
        tally.findByFingerprint(CardFingerprint.of(provider.id, it.number))
    }

    fun enterManualMode() {
        val probed = scannedRaw?.let { BarcodeNumberProbe.probe(provider, it) as? NumberProbeResult.Valid }
        manualPart1 = probed?.number?.part1.orEmpty()
        manualPart2 = probed?.number?.part2.orEmpty()
        manualMode = true
    }

    fun leaveManualMode() {
        if (!cameraGranted) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
            return
        }
        scannedRaw = null
        analyzer?.reset()
        cameraFailed = false
        manualMode = false
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(provider.displayName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.scanner_back))
                    }
                },
                actions = {
                    TextButton(onClick = { if (manualMode) leaveManualMode() else enterManualMode() }) {
                        Text(stringResource(if (manualMode) R.string.scanner_use_camera else R.string.scanner_enter_manually))
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Button(
                    onClick = { card?.let(onCaptured) },
                    enabled = card != null,
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .fillMaxWidth()
                        .height(56.dp),
                ) {
                    Text(stringResource(R.string.scanner_check_balance), style = MaterialTheme.typography.titleMedium)
                }
            }
        },
    ) { innerPadding ->
        Column(
            Modifier
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when {
                cameraActive -> CameraSection(
                    provider = provider,
                    analyzer = checkNotNull(analyzer),
                    torchOn = torchOn,
                    hasFlash = hasFlash,
                    onTorchChange = { torchOn = it },
                    onFlashAvailable = { hasFlash = it },
                    onSize = { viewSize = it },
                    onCameraError = { cameraFailed = true },
                )
                !cameraGranted && !permissionDenied && !manualMode -> PermissionPanel(
                    onAllow = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onManual = { enterManualMode() },
                )
                else -> {
                    val message = when {
                        permissionDenied -> R.string.scanner_permission_denied
                        cameraFailed || analyzer == null -> R.string.scanner_camera_error
                        else -> null
                    }
                    if (message != null) Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (manualMode) {
                ManualNumberEntry(
                    provider = provider,
                    part1 = manualPart1,
                    part2 = manualPart2,
                    onChange = { p1, p2 -> manualPart1 = p1; manualPart2 = p2 },
                )
            } else if (cameraActive) {
                BarcodeStatusCard(
                    provider = provider,
                    scannedRaw = scannedRaw,
                    failure = scanFailure,
                    onEditConfirmed = { scannedRaw = it },
                )
            }

            if (alreadyChecked != null) DuplicateCardWarning(alreadyChecked)

            val pin = pinState
            if (pin != null) {
                PinSection(
                    state = pin,
                    status = ocrStatus(provider, autoPinOcrEnabled, ocrFailed, pin, engine != null, cameraActive, scannedRaw != null),
                    onChange = { pinState = it },
                )
            }
        }
    }
}

private fun ocrStatus(
    provider: ProviderConfig,
    autoPinOcrEnabled: Boolean,
    ocrFailed: Boolean,
    pin: PinEntryState,
    engineReady: Boolean,
    cameraActive: Boolean,
    barcodeLocked: Boolean,
): OcrStatus = when {
    !autoPinOcrEnabled || provider.scanLayout == ScanLayoutSpec.NONE -> OcrStatus.OFF
    ocrFailed -> OcrStatus.UNAVAILABLE
    pin.edited || !cameraActive -> OcrStatus.MANUAL
    pin.suggested -> OcrStatus.SUGGESTED
    !engineReady -> OcrStatus.STARTING
    !barcodeLocked -> OcrStatus.WAITING_FOR_BARCODE
    else -> OcrStatus.READING
}

@Composable
private fun PermissionPanel(onAllow: () -> Unit, onManual: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.scanner_permission_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.scanner_permission_rationale), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAllow) { Text(stringResource(R.string.scanner_permission_allow)) }
                TextButton(onClick = onManual) { Text(stringResource(R.string.scanner_enter_manually)) }
            }
        }
    }
}

@Composable
private fun CameraSection(
    provider: ProviderConfig,
    analyzer: BarcodeFrameAnalyzer,
    torchOn: Boolean,
    hasFlash: Boolean,
    onTorchChange: (Boolean) -> Unit,
    onFlashAvailable: (Boolean) -> Unit,
    onSize: (IntSize) -> Unit,
    onCameraError: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(16.dp))
                .onSizeChanged(onSize),
        ) {
            CameraPreview(
                analyzer = analyzer,
                torchOn = torchOn,
                onFlashAvailable = onFlashAvailable,
                onCameraError = onCameraError,
                modifier = Modifier.fillMaxSize(),
            )
            ScanOverlay(provider.scanLayout, Modifier.fillMaxSize())
            if (hasFlash) {
                FilterChip(
                    selected = torchOn,
                    onClick = { onTorchChange(!torchOn) },
                    label = { Text(stringResource(R.string.scanner_torch)) },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                )
            }
        }
        Text(
            stringResource(
                when (provider.scanLayout) {
                    ScanLayoutSpec.ABOVE_BARCODE_RIGHT -> R.string.scanner_hint_above_barcode_right
                    ScanLayoutSpec.BELOW_BARCODE -> R.string.scanner_hint_below_barcode
                    ScanLayoutSpec.FREE_CROP -> R.string.scanner_hint_free_crop
                    ScanLayoutSpec.NONE -> R.string.scanner_hint_barcode_only
                },
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun CameraPreview(
    analyzer: BarcodeFrameAnalyzer,
    torchOn: Boolean,
    onFlashAvailable: (Boolean) -> Unit,
    onCameraError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var camera by remember { mutableStateOf<Camera?>(null) }

    DisposableEffect(lifecycleOwner, analyzer) {
        var disposed = false
        val executor = Executors.newSingleThreadExecutor()
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var cameraProvider: ProcessCameraProvider? = null
        providerFuture.addListener({
            if (disposed) return@addListener
            try {
                val bound = providerFuture.get()
                if (disposed) return@addListener
                cameraProvider = bound
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    android.util.Size(ANALYSIS_WIDTH, ANALYSIS_HEIGHT),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                                ),
                            )
                            .build(),
                    )
                    .build()
                    .also { it.setAnalyzer(executor, analyzer) }
                bound.unbindAll()
                val bundle = bound.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                camera = bundle
                onFlashAvailable(bundle.cameraInfo.hasFlashUnit())
            } catch (e: Exception) {
                onCameraError()
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed = true
            providerFuture.cancel(false)
            cameraProvider?.unbindAll()
            camera = null
            executor.shutdown()
        }
    }
    LaunchedEffect(camera, torchOn) { camera?.cameraControl?.enableTorch(torchOn) }

    AndroidView(factory = { previewView }, modifier = modifier)
}

@Composable
private fun ScanOverlay(layout: ScanLayoutSpec, modifier: Modifier = Modifier) {
    val frameColor = Color.White
    val barcodeColor = MaterialTheme.colorScheme.primary
    val pinColor = MaterialTheme.colorScheme.tertiary
    Canvas(modifier) {
        val frame = PinRoiMapper.cardFrameInView(size.width.toInt(), size.height.toInt())
        fun rect(r: RelativeRect) = Pair(
            Offset(r.left * size.width, r.top * size.height),
            Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height),
        )

        val (frameTopLeft, frameSize) = rect(frame)
        drawRoundRect(frameColor, frameTopLeft, frameSize, CornerRadius(16.dp.toPx()), style = Stroke(2.dp.toPx()))

        val dashes = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
        val (barcodeTopLeft, barcodeSize) = rect(PinRoiMapper.regionInFrame(frame, layout.barcodeRegion))
        drawRoundRect(barcodeColor, barcodeTopLeft, barcodeSize, CornerRadius(8.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = dashes))
        layout.pinRegion?.let {
            val (pinTopLeft, pinSize) = rect(PinRoiMapper.regionInFrame(frame, it))
            drawRoundRect(pinColor, pinTopLeft, pinSize, CornerRadius(8.dp.toPx()), style = Stroke(3.dp.toPx(), pathEffect = dashes))
        }
    }
}

@Composable
private fun BarcodeStatusCard(
    provider: ProviderConfig,
    scannedRaw: String?,
    failure: ScanFailureKind?,
    onEditConfirmed: (String) -> Unit,
) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val locked = scannedRaw?.let { BarcodeNumberProbe.probe(provider, it) as? NumberProbeResult.Valid }
            if (locked == null) {
                Text(stringResource(R.string.scanner_barcode_prompt), style = MaterialTheme.typography.bodyLarge)
            } else {
                Text(stringResource(R.string.scanner_barcode_locked), style = MaterialTheme.typography.labelLarge)
                Text(
                    stringResource(R.string.scanner_card_masked, locked.number.maskedNumber),
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
            if (scannedRaw != null && provider.confirmScannedNumber && provider.numberFormat !is NumberFormat.FixedPrefixSplit) {
                ManualNumberEntry(
                    provider = provider,
                    part1 = scannedRaw,
                    part2 = "",
                    onChange = { p1, _ -> onEditConfirmed(p1) },
                    singleFieldLabel = stringResource(R.string.scanner_confirm_number_label),
                )
            }
            if (failure != null) {
                Text(
                    stringResource(R.string.scanner_scan_failure),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun DuplicateCardWarning(previous: BalanceResult) {
    val locale = LocalConfiguration.current.locales[0]
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.scanner_duplicate_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.scanner_duplicate_body, previous.maskedNumber, ResultFormatting.balance(previous, locale)),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun PinSection(state: PinEntryState, status: OcrStatus, onChange: (PinEntryState) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.scanner_pin_title), style = MaterialTheme.typography.titleMedium)
        OcrStatusPill(status)
        DigitPad(state, onStateChange = onChange)
        Text(stringResource(R.string.scanner_pin_tap_hint), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun OcrStatusPill(status: OcrStatus) {
    val (label, container, content) = when (status) {
        OcrStatus.OFF -> Triple(R.string.scanner_ocr_off, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant)
        OcrStatus.UNAVAILABLE -> Triple(R.string.scanner_ocr_unavailable, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
        OcrStatus.STARTING -> Triple(R.string.scanner_ocr_starting, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        OcrStatus.WAITING_FOR_BARCODE -> Triple(R.string.scanner_ocr_waiting, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        OcrStatus.READING -> Triple(R.string.scanner_ocr_reading, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        OcrStatus.SUGGESTED -> Triple(R.string.scanner_ocr_suggested, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        OcrStatus.MANUAL -> Triple(R.string.scanner_ocr_manual, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.size(8.dp), shape = CircleShape, color = content) {}
            Text(stringResource(label), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
}

private const val ANALYSIS_WIDTH = 1920
private const val ANALYSIS_HEIGHT = 1080
