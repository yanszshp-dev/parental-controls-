package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Base64
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CameraLens
import com.example.data.LogEventType
import com.example.data.PairedDevice
import com.example.data.SecurityUtils
import com.example.data.UiState
import com.example.hardware.AudioRecorderManager
import com.example.hardware.LocationTracker
import com.example.hardware.SavedAudioClip
import com.example.hardware.ScreenTimeAccessibilityService
import com.example.hardware.ScreenTimeHelper
import com.example.ui.components.ParentUnlockDialog
import com.example.ui.components.PermissionDisclosureCard
import com.example.ui.components.ScreenTimeGauge
import com.example.ui.components.StatusPill
import com.example.ui.components.formatDurationSeconds
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.Executors

@Composable
fun ChildMonitorScreen(
    pairingCode: String,
    deviceState: UiState<PairedDevice?>,
    lastSpokenNonce: Long,
    lastSnapshotNonce: Long,
    localUsageMinutes: Int,
    audioManager: AudioRecorderManager,
    localClips: List<SavedAudioClip>,
    playingClipPath: String?,
    onSpeakTts: (String) -> Unit,
    onAckTts: (nonce: Long, message: String) -> Unit,
    onReportLocation: (lat: Double, lng: Double, accuracy: Double) -> Unit,
    onReportLightAndFlash: (lux: Double, flashOn: Boolean, facing: CameraLens, active: Boolean) -> Unit,
    onReportSnapshot: (base64: String, facing: CameraLens, flashUsed: Boolean, lux: Double, nonce: Long) -> Unit,
    onReportAudioStatus: (recording: Boolean, durationSec: Long, dbLevel: Double) -> Unit,
    onReportScreenTime: (Int) -> Unit,
    onIncrementLocalMinute: suspend () -> Int,
    onLogEvent: (LogEventType, String, String) -> Unit,
    onVerifyParentCredentials: (username: String, password: String) -> Boolean,
    onUnlockAndExit: () -> Unit,
    onTogglePlayClip: (SavedAudioClip) -> Unit,
    onDeleteClip: (SavedAudioClip) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val device = (deviceState as? UiState.Success)?.data

    var showExitUnlockDialog by remember { mutableStateOf(false) }
    BackHandler { showExitUnlockDialog = true }

    // Runtime permission state
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasLocationPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasUsageAccess by remember { mutableStateOf(ScreenTimeHelper.hasUsageAccess(context)) }
    val accessibilityConnected by ScreenTimeAccessibilityService.isConnected.collectAsStateWithLifecycle()
    val foregroundPkg by ScreenTimeAccessibilityService.foregroundPackage.collectAsStateWithLifecycle()
    val hasAccessibility = accessibilityConnected || ScreenTimeAccessibilityService.isServiceEnabled(context)

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCameraPerm = it
    }
    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasAudioPerm = it
    }
    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasLocationPerm = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    // Hardware states
    var localLens by remember { mutableStateOf(CameraLens.BACK) }
    var currentLux by remember { mutableDoubleStateOf(120.0) }
    var frameLuma by remember { mutableDoubleStateOf(120.0) }
    var hasHardwareLightSensor by remember { mutableStateOf(false) }
    var flashActive by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var isRecordingLocal by remember { mutableStateOf(false) }
    var recordDurationSec by remember { mutableLongStateOf(0L) }
    var currentDb by remember { mutableDoubleStateOf(-60.0) }
    var lastHandledTtsNonce by remember(lastSpokenNonce) { mutableLongStateOf(lastSpokenNonce) }
    var lastHandledSnapNonce by remember(lastSnapshotNonce) { mutableLongStateOf(lastSnapshotNonce) }
    var lastCoords by remember { mutableStateOf("Belum ada lokasi") }

    val autoFlashEnabled = device?.flashAutoMode ?: true
    val effectiveLens = CameraLens.fromWire(device?.cameraFacing ?: localLens.wire)

    LaunchedEffect(device?.cameraFacing) {
        if (device != null) {
            localLens = CameraLens.fromWire(device.cameraFacing)
        }
    }

    // 1. Ambient Light Sensor (Sensor.TYPE_LIGHT)
    DisposableEffect(context) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val lightSensor = sm.getDefaultSensor(Sensor.TYPE_LIGHT)
        hasHardwareLightSensor = lightSensor != null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val value = event?.values?.firstOrNull() ?: return
                currentLux = value.toDouble()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        if (lightSensor != null) {
            sm.registerListener(listener, lightSensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
        onDispose {
            sm.unregisterListener(listener)
        }
    }

    // Compute effective darkness with hysteresis (real lux + camera Y-plane luma)
    val effectiveLux = if (hasHardwareLightSensor) currentLux else (frameLuma * 1.1)
    LaunchedEffect(effectiveLux, frameLuma, autoFlashEnabled, localLens, boundCamera) {
        val isDark = if (flashActive) {
            effectiveLux < 45.0 || frameLuma < 85.0
        } else {
            effectiveLux < 20.0 || frameLuma < 52.0
        }
        val shouldTurnOn = autoFlashEnabled && isDark && hasCameraPerm
        if (shouldTurnOn != flashActive) {
            flashActive = shouldTurnOn
            try {
                if (localLens == CameraLens.BACK && boundCamera?.cameraInfo?.hasFlashUnit() == true) {
                    boundCamera?.cameraControl?.enableTorch(shouldTurnOn)
                } else {
                    boundCamera?.cameraControl?.enableTorch(false)
                }
            } catch (e: Exception) {
                Log.w("ChildCamera", "Torch toggle failed: ${e.message}")
            }
            if (shouldTurnOn) {
                onLogEvent(
                    LogEventType.CAMERA_FLASH,
                    "Auto-Flash Menyala",
                    "Lingkungan gelap (${effectiveLux.toInt()} lux) terdeteksi pada kamera ${localLens.label}."
                )
            }
        }
    }

    // Periodic light/flash telemetry to Firestore
    LaunchedEffect(pairingCode, hasCameraPerm) {
        while (true) {
            if (SecurityUtils.isValidPairingCode(pairingCode)) {
                onReportLightAndFlash(effectiveLux, flashActive, localLens, hasCameraPerm)
            }
            delay(10_000L)
        }
    }

    // 2. Real GPS Location Updates
    val locationTracker = remember(context) { LocationTracker(context) }
    DisposableEffect(hasLocationPerm, pairingCode) {
        if (hasLocationPerm && SecurityUtils.isValidPairingCode(pairingCode)) {
            locationTracker.startUpdates(intervalMillis = 15_000L) { reading ->
                lastCoords = String.format(
                    Locale.US,
                    "%.5f, %.5f (±%dm)",
                    reading.latitude,
                    reading.longitude,
                    reading.accuracyMeters.toInt()
                )
                onReportLocation(reading.latitude, reading.longitude, reading.accuracyMeters)
            }
        }
        onDispose { locationTracker.stopUpdates() }
    }

    // 3. Screen-Time Usage Tracking (UsageStatsManager + local fallback ticker)
    LaunchedEffect(pairingCode) {
        while (true) {
            hasUsageAccess = ScreenTimeHelper.hasUsageAccess(context)
            val systemMins = ScreenTimeHelper.queryTodayUsageMinutes(context)
            val reported = systemMins ?: onIncrementLocalMinute()
            onReportScreenTime(reported)
            delay(60_000L)
        }
    }

    // 4. Remote TTS Command Receiver
    LaunchedEffect(device?.pendingTtsNonce, device?.pendingTtsMessage) {
        val msg = device?.pendingTtsMessage.orEmpty()
        val nonce = device?.pendingTtsNonce ?: 0L
        if (msg.isNotBlank() && nonce > lastHandledTtsNonce) {
            lastHandledTtsNonce = nonce
            onSpeakTts(msg)
            onAckTts(nonce, msg)
        }
    }

    // 5. Remote Camera Snapshot Receiver
    val captureExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { captureExecutor.shutdown() } }

    LaunchedEffect(device?.pendingCameraSnapshot, device?.pendingSnapshotNonce, imageCapture) {
        val requested = device?.pendingCameraSnapshot == true
        val nonce = device?.pendingSnapshotNonce ?: 0L
        val ic = imageCapture
        if (requested && nonce > lastHandledSnapNonce && ic != null && hasCameraPerm) {
            lastHandledSnapNonce = nonce
            ic.takePicture(
                captureExecutor,
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        val b64 = imageProxyToBase64(image)
                        image.close()
                        onReportSnapshot(b64, localLens, flashActive, effectiveLux, nonce)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        Log.w("ChildCamera", "Snapshot error: ${exception.message}")
                        onReportSnapshot("", localLens, flashActive, effectiveLux, nonce)
                    }
                }
            )
        }
    }

    // 6. Remote Audio Recording Trigger
    LaunchedEffect(device?.audioRecording, hasAudioPerm) {
        val wantRecord = device?.audioRecording == true
        if (wantRecord && hasAudioPerm && !isRecordingLocal) {
            if (audioManager.startRecording()) {
                isRecordingLocal = true
                recordDurationSec = 0L
            }
        } else if (!wantRecord && isRecordingLocal) {
            audioManager.stopRecording()
            isRecordingLocal = false
            onReportAudioStatus(false, recordDurationSec, -60.0)
        }
    }

    LaunchedEffect(isRecordingLocal) {
        while (isRecordingLocal) {
            delay(1_000L)
            recordDurationSec += 1L
            currentDb = audioManager.sampleLevelDb()
            if (recordDurationSec % 3L == 0L) {
                onReportAudioStatus(true, recordDurationSec, currentDb)
            }
        }
    }

    // Check screen lock condition
    val usedMins = device?.usedMinutesToday ?: localUsageMinutes.toLong()
    val limitMins = device?.dailyLimitMinutes ?: 120L
    val isLockedOut = (device?.screenLocked == true) || (usedMins >= limitMins)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text("Mode Anak Aktif", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                        Text(
                            text = if (device?.paired == true) "Terhubung ke orang tua" else "Menunggu pairing orang tua",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = { showExitUnlockDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(48.dp).testTag("child_exit_button")
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Keluar")
                }
            }

            // 12-Digit Pairing Code Banner
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "KODE PAIRING 12 DIGIT",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                    )
                    Text(
                        text = SecurityUtils.formatPairingCode(pairingCode),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onPrimary,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            label = if (device?.paired == true) "Sudah Paired" else "Siap Dipair",
                            containerColor = Color.White.copy(alpha = 0.2f),
                            contentColor = Color.White,
                            dotColor = if (device?.paired == true) Color(0xFF4CD3B8) else Color(0xFFF5B257)
                        )
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Kode Pairing", pairingCode))
                                Toast.makeText(context, "Kode 12 digit disalin!", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("copy_pairing_code_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Salin kode pairing 12 digit",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            // CameraX Live Preview + Auto-Flash
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Kamera ${localLens.label} + Auto-Flash", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Cahaya: ${effectiveLux.toInt()} lux • Luma: ${frameLuma.toInt()}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            label = if (flashActive) "FLASH ON" else "AUTO",
                            containerColor = if (flashActive) MaterialTheme.colorScheme.tertiaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (flashActive) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (hasCameraPerm) {
                        var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

                        LaunchedEffect(previewViewRef, effectiveLens, hasCameraPerm, lifecycleOwner) {
                            val pv = previewViewRef ?: return@LaunchedEffect
                            if (!hasCameraPerm) return@LaunchedEffect
                            val providerFuture = ProcessCameraProvider.getInstance(context)
                            providerFuture.addListener({
                                val provider = providerFuture.get()
                                val preview = Preview.Builder().build().also {
                                    it.setSurfaceProvider(pv.surfaceProvider)
                                }
                                val analysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                    .also { ia ->
                                        ia.setAnalyzer(captureExecutor) { proxy ->
                                            frameLuma = computeAverageLuma(proxy)
                                            proxy.close()
                                        }
                                    }
                                val cap = ImageCapture.Builder()
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                    .build()
                                imageCapture = cap
                                val selector = if (effectiveLens == CameraLens.FRONT) {
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                } else {
                                    CameraSelector.DEFAULT_BACK_CAMERA
                                }
                                try {
                                    provider.unbindAll()
                                    boundCamera = provider.bindToLifecycle(
                                        lifecycleOwner,
                                        selector,
                                        preview,
                                        analysis,
                                        cap
                                    )
                                } catch (e: Exception) {
                                    Log.e("ChildCamera", "Bind camera failed", e)
                                }
                            }, ContextCompat.getMainExecutor(context))
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .border(
                                    width = if (flashActive && localLens == CameraLens.FRONT) 12.dp else 1.dp,
                                    color = if (flashActive && localLens == CameraLens.FRONT) Color.White
                                    else MaterialTheme.colorScheme.outline,
                                    shape = RoundedCornerShape(18.dp)
                                )
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    PreviewView(ctx).also { previewViewRef = it }
                                },
                                modifier = Modifier.fillMaxSize()
                            )

                            if (flashActive) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.92f),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (localLens == CameraLens.BACK) Icons.Rounded.FlashOn else Icons.Rounded.FlashAuto,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = if (localLens == CameraLens.BACK) "LED Flash Otomatis Aktif"
                                            else "Flash Layar Aktif (Gelap)",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val next = if (localLens == CameraLens.BACK) CameraLens.FRONT else CameraLens.BACK
                                    localLens = next
                                    onReportLightAndFlash(effectiveLux, flashActive, next, hasCameraPerm)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("child_switch_lens_button")
                            ) {
                                Icon(Icons.Rounded.Cameraswitch, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Ganti Lensa")
                            }
                            Button(
                                onClick = {
                                    val ic = imageCapture ?: return@Button
                                    ic.takePicture(
                                        captureExecutor,
                                        object : ImageCapture.OnImageCapturedCallback() {
                                            override fun onCaptureSuccess(image: ImageProxy) {
                                                val b64 = imageProxyToBase64(image)
                                                image.close()
                                                onReportSnapshot(b64, localLens, flashActive, effectiveLux, lastHandledSnapNonce + 1L)
                                            }
                                        }
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("child_send_snapshot_button")
                            ) {
                                Text("Kirim Foto")
                            }
                        }
                    } else {
                        PermissionDisclosureCard(
                            title = "Izin Kamera",
                            description = "Digunakan untuk pemantauan depan/belakang dengan auto-flash saat ruangan gelap.",
                            granted = false,
                            buttonLabel = "Izinkan",
                            onAction = { cameraLauncher.launch(Manifest.permission.CAMERA) },
                            testTag = "grant_camera_button"
                        )
                    }
                }
            }

            // Screen Time + GPS Row
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ScreenTimeGauge(
                        usedMinutes = usedMins,
                        limitMinutes = limitMins,
                        locked = isLockedOut,
                        size = 116.dp
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Waktu Layar & GPS", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Lokasi: $lastCoords",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!hasUsageAccess) {
                            OutlinedButton(
                                onClick = { ScreenTimeHelper.openUsageAccessSettings(context) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(48.dp).testTag("open_usage_settings_button")
                            ) {
                                Text("Aktifkan Akses Waktu Layar", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            // Quick Local Audio & TTS Controls + Permissions
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Suara, TTS & Izin Sensor", style = MaterialTheme.typography.titleMedium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSpeakTts("Halo, perangkat anak terhubung dengan shhsecret.") },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("child_test_tts_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Uji TTS")
                        }
                        Button(
                            onClick = {
                                if (!hasAudioPerm) {
                                    audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else if (isRecordingLocal) {
                                    audioManager.stopRecording()
                                    isRecordingLocal = false
                                    onReportAudioStatus(false, recordDurationSec, -60.0)
                                } else if (audioManager.startRecording()) {
                                    isRecordingLocal = true
                                    recordDurationSec = 0L
                                }
                            },
                            colors = if (isRecordingLocal) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            else ButtonDefaults.buttonColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("child_record_audio_button")
                        ) {
                            Icon(
                                imageVector = if (isRecordingLocal) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isRecordingLocal) formatDurationSeconds(recordDurationSec) else "Rekam Audio")
                        }
                    }

                    PermissionDisclosureCard(
                        title = "Izin Lokasi GPS",
                        description = "Berbagi posisi perangkat anak saat aplikasi aktif.",
                        granted = hasLocationPerm,
                        buttonLabel = "Izinkan",
                        onAction = {
                            locationLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        },
                        testTag = "grant_location_button"
                    )

                    PermissionDisclosureCard(
                        title = "Izin Mikrofon",
                        description = "Merekam suara sekitar saat diminta orang tua.",
                        granted = hasAudioPerm,
                        buttonLabel = "Izinkan",
                        onAction = { audioLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        testTag = "grant_audio_button"
                    )

                    PermissionDisclosureCard(
                        title = "Aksesibilitas Waktu Layar",
                        description = if (hasAccessibility && foregroundPkg.isNotBlank()) {
                            "Aktif • Memantau aplikasi aktif: $foregroundPkg (tidak membaca isi layar/pesan)."
                        } else {
                            "Opsional: deteksi nama aplikasi aktif untuk batas waktu layar tanpa membaca isi layar, pesan, atau kata sandi."
                        },
                        granted = hasAccessibility,
                        buttonLabel = "Aktifkan",
                        onAction = { ScreenTimeAccessibilityService.openAccessibilitySettings(context) },
                        testTag = "grant_accessibility_button"
                    )

                    if (localClips.isNotEmpty()) {
                        Text("Rekaman Tersimpan (${localClips.size})", style = MaterialTheme.typography.labelLarge)
                        localClips.take(3).forEach { clip ->
                            AudioClipRow(
                                clip = clip,
                                isPlaying = playingClipPath == clip.filePath,
                                onTogglePlay = { onTogglePlayClip(clip) },
                                onDelete = { onDeleteClip(clip) }
                            )
                        }
                    }
                }
            }
        }

        // Full-Screen Screen-Time Lock Overlay
        if (isLockedOut) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.96f))
                    .padding(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.size(84.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Layar Terkunci",
                                tint = Color.White,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                    Text(
                        text = "Waktu Layar Habis",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (device?.screenLocked == true) {
                            "Perangkat sedang dikunci jarak jauh oleh orang tua."
                        } else {
                            "Penggunaan hari ini telah mencapai batas ${limitMins} menit. Saatnya beristirahat!"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = { showExitUnlockDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(52.dp).testTag("locked_overlay_unlock_button")
                    ) {
                        Text("Buka dengan Akun Orang Tua")
                    }
                }
            }
        }
    }

    if (showExitUnlockDialog) {
        ParentUnlockDialog(
            title = "Verifikasi Orang Tua",
            description = "Masukkan username dan password orang tua untuk keluar dari Mode Anak atau membuka kunci layar.",
            onDismiss = { showExitUnlockDialog = false },
            onVerify = { u, p ->
                val ok = onVerifyParentCredentials(u, p)
                if (ok) {
                    showExitUnlockDialog = false
                    onUnlockAndExit()
                }
                ok
            }
        )
    }
}

private fun computeAverageLuma(image: ImageProxy): Double {
    val buffer = image.planes.firstOrNull()?.buffer ?: return 120.0
    val data = ByteArray(buffer.remaining())
    buffer.get(data)
    if (data.isEmpty()) return 120.0
    var sum = 0L
    val step = (data.size / 1000).coerceAtLeast(1)
    var count = 0
    var i = 0
    while (i < data.size) {
        sum += (data[i].toInt() and 0xFF)
        count++
        i += step
    }
    return if (count == 0) 120.0 else sum.toDouble() / count.toDouble()
}

private fun imageProxyToBase64(image: ImageProxy): String {
    return try {
        val plane = image.planes.firstOrNull() ?: return ""
        val bytes = ByteArray(plane.buffer.remaining())
        plane.buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return ""
        val rotated = if (image.imageInfo.rotationDegrees != 0) {
            val matrix = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        } else raw
        val targetWidth = 320
        val targetHeight = (rotated.height * (targetWidth.toFloat() / rotated.width)).toInt().coerceAtLeast(180)
        val scaled = Bitmap.createScaledBitmap(rotated, targetWidth, targetHeight, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 60, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    } catch (_: Exception) {
        ""
    }
}
