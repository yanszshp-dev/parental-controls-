package com.example.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.example.R
import com.example.data.ActivityLog
import com.example.data.CameraLens
import com.example.data.PairedDevice
import com.example.data.SecurityUtils
import com.example.data.UiState
import com.example.hardware.SavedAudioClip
import com.example.ui.components.LocationRadarCard
import com.example.ui.components.ScreenTimeGauge
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimestampId
import com.example.ui.theme.JetBrainsMono
import java.util.Locale
import kotlin.math.roundToInt

private enum class ParentTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    OVERVIEW("Ringkasan", Icons.Rounded.Home, Icons.Outlined.Home),
    CAMERA("Kamera", Icons.Rounded.CameraAlt, Icons.Outlined.CameraAlt),
    LOCATION("Lokasi", Icons.Rounded.LocationOn, Icons.Outlined.LocationOn),
    AUDIO("Suara", Icons.Rounded.Mic, Icons.Outlined.Mic),
    LOGS("Log", Icons.Rounded.History, Icons.Outlined.History)
}

@Composable
fun ParentDashboardScreen(
    pairingCode: String,
    deviceState: UiState<PairedDevice?>,
    logsState: UiState<List<ActivityLog>>,
    localClips: List<SavedAudioClip>,
    playingClipPath: String?,
    feedbackMessage: String?,
    errorBanner: String?,
    onBackToModes: () -> Unit,
    onUnpair: () -> Unit,
    onSetDailyLimit: (Int) -> Unit,
    onToggleLock: (Boolean) -> Unit,
    onSetCameraFacing: (CameraLens) -> Unit,
    onSetFlashAuto: (Boolean) -> Unit,
    onRequestSnapshot: (Long) -> Unit,
    onSendTts: (String, Long) -> Unit,
    onTestLocalTts: (String) -> Unit,
    onSetRemoteAudioRecording: (Boolean) -> Unit,
    onTogglePlayClip: (SavedAudioClip) -> Unit,
    onDeleteClip: (SavedAudioClip) -> Unit,
    onClearBanner: () -> Unit
) {
    BackHandler { onBackToModes() }
    var selectedTab by remember { mutableIntStateOf(0) }
    val currentTab = ParentTab.entries[selectedTab]
    val device = (deviceState as? UiState.Success)?.data

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        ParentTab.entries.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx; onClearBanner() },
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTab == idx) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("parent_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        ParentTab.entries.forEachIndexed { idx, tab ->
                            NavigationRailItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx; onClearBanner() },
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTab == idx) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("parent_rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Top Header Bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(
                                    onClick = onBackToModes,
                                    modifier = Modifier.testTag("parent_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Kembali ke pilih mode"
                                    )
                                }
                                Column {
                                    Text(
                                        text = device?.childName ?: "Dasbor Orang Tua",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = if (SecurityUtils.isValidPairingCode(pairingCode)) {
                                            "Kode: ${SecurityUtils.formatPairingCode(pairingCode)}"
                                        } else "Belum terhubung",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (SecurityUtils.isValidPairingCode(pairingCode)) {
                                StatusPill(
                                    label = if (device?.paired == true) "Terhubung" else "Menunggu",
                                    containerColor = if (device?.paired == true) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = if (device?.paired == true) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }

                        // Feedback or Error banners
                        if (errorBanner != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorBanner,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        } else if (feedbackMessage != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = feedbackMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        if (deviceState is UiState.Error) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = deviceState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }

                        when (currentTab) {
                            ParentTab.OVERVIEW -> ParentOverviewTab(
                                device = device,
                                pairingCode = pairingCode,
                                onSetDailyLimit = onSetDailyLimit,
                                onToggleLock = onToggleLock,
                                onUnpair = onUnpair
                            )
                            ParentTab.CAMERA -> ParentCameraTab(
                                device = device,
                                onSetCameraFacing = onSetCameraFacing,
                                onSetFlashAuto = onSetFlashAuto,
                                onRequestSnapshot = onRequestSnapshot
                            )
                            ParentTab.LOCATION -> ParentLocationTab(device = device)
                            ParentTab.AUDIO -> ParentAudioAndTtsTab(
                                device = device,
                                localClips = localClips,
                                playingClipPath = playingClipPath,
                                onSendTts = onSendTts,
                                onTestLocalTts = onTestLocalTts,
                                onSetRemoteAudioRecording = onSetRemoteAudioRecording,
                                onTogglePlayClip = onTogglePlayClip,
                                onDeleteClip = onDeleteClip
                            )
                            ParentTab.LOGS -> ParentLogsTab(logsState = logsState)
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParentOverviewTab(
    device: PairedDevice?,
    pairingCode: String,
    onSetDailyLimit: (Int) -> Unit,
    onToggleLock: (Boolean) -> Unit,
    onUnpair: () -> Unit
) {
    val limit = device?.dailyLimitMinutes ?: 120L
    val used = device?.usedMinutesToday ?: 0L
    val locked = device?.screenLocked ?: false
    var sliderValue by remember(limit) { mutableFloatStateOf(limit.toFloat()) }

    // Hero Banner Card
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(126.dp)
            .clip(RoundedCornerShape(22.dp))
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_parent_banner_1797750622321),
            contentDescription = "Latar perlindungan shhsecret",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = Color(0xFF4CD3B8),
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (locked) "Layar Sedang Dikunci" else "Perlindungan Aktif",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Kode Pairing: ${SecurityUtils.formatPairingCode(pairingCode)}",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                    color = Color(0xFFD6F2EB)
                )
                Text(
                    text = "Cahaya sekitar: ${device?.lightLux?.toInt() ?: 0} lux • Auto-Flash ${if (device?.flashAutoMode == true) "Aktif" else "Nonaktif"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }
    }

    // Screen Time Gauge Card
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Batas Waktu Layar Harian", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${sliderValue.roundToInt()} menit",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            ScreenTimeGauge(
                usedMinutes = used,
                limitMinutes = limit,
                locked = locked
            )

            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { onSetDailyLimit(sliderValue.roundToInt()) },
                valueRange = 15f..480f,
                steps = 30,
                modifier = Modifier.fillMaxWidth().testTag("screen_limit_slider")
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(30, 60, 120, 180, 240).forEach { preset ->
                    FilterChip(
                        selected = limit.toInt() == preset,
                        onClick = {
                            sliderValue = preset.toFloat()
                            onSetDailyLimit(preset)
                        },
                        label = { Text("${preset}m") },
                        modifier = Modifier.testTag("limit_preset_$preset")
                    )
                }
            }

            Button(
                onClick = { onToggleLock(!locked) },
                enabled = device != null,
                colors = if (locked) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                else ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("remote_lock_toggle_button")
            ) {
                Icon(
                    imageVector = if (locked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(if (locked) "Buka Kunci Layar Anak" else "Kunci Layar Anak Sekarang")
            }
        }
    }

    OutlinedButton(
        onClick = onUnpair,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("unpair_device_button")
    ) {
        Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Putuskan Pairing 12 Digit")
    }
}

@Composable
private fun ParentCameraTab(
    device: PairedDevice?,
    onSetCameraFacing: (CameraLens) -> Unit,
    onSetFlashAuto: (Boolean) -> Unit,
    onRequestSnapshot: (Long) -> Unit
) {
    val activeLens = CameraLens.fromWire(device?.cameraFacing)
    val autoFlash = device?.flashAutoMode ?: true
    val lux = device?.lightLux ?: 0.0
    val isDark = lux < 20.0
    val snapshotBitmap = remember(device?.snapshotBase64) {
        val raw = device?.snapshotBase64.orEmpty()
        if (raw.isBlank()) null
        else try {
            val bytes = Base64.decode(raw, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Pemantauan Kamera", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Cahaya: ${lux.toInt()} lux • ${if (isDark) "Ruangan Gelap" else "Cahaya Cukup"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isDark) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    label = if (device?.flashEnabled == true) "Flash NYALA" else "Flash MATI",
                    containerColor = if (device?.flashEnabled == true) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (device?.flashEnabled == true) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Snapshot Viewer
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (snapshotBitmap != null) {
                    Image(
                        bitmap = snapshotBitmap.asImageBitmap(),
                        contentDescription = "Tangkapan kamera terbaru dari perangkat anak",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusPill(
                            label = "Kamera ${CameraLens.fromWire(device?.snapshotFacing).label}",
                            containerColor = Color.Black.copy(alpha = 0.65f),
                            contentColor = Color.White,
                            dotColor = Color(0xFF4CD3B8)
                        )
                        if (device?.snapshotFlashUsed == true) {
                            StatusPill(
                                label = "Auto-Flash Aktif",
                                containerColor = Color(0xFFD97F13).copy(alpha = 0.9f),
                                contentColor = Color.White,
                                dotColor = Color.White
                            )
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "Belum ada foto snapshot terbaru. Tekan tombol di bawah saat Mode Anak aktif untuk mengambil tangkapan kamera.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Lens Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CameraLens.entries.forEach { lens ->
                    val selected = activeLens == lens
                    OutlinedButton(
                        onClick = { onSetCameraFacing(lens) },
                        enabled = device != null,
                        shape = RoundedCornerShape(12.dp),
                        colors = if (selected) ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) else ButtonDefaults.outlinedButtonColors(),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("lens_${lens.name.lowercase()}_button")
                    ) {
                        Icon(Icons.Rounded.Cameraswitch, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Kamera ${lens.label}")
                    }
                }
            }

            // Auto Flash Toggle
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (autoFlash) Icons.Rounded.FlashAuto else Icons.Rounded.FlashOn,
                        contentDescription = null,
                        tint = if (autoFlash) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Flash di Tempat Gelap", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "LED belakang (atau layar depan) menyala otomatis saat < 20 lux.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoFlash,
                        onCheckedChange = onSetFlashAuto,
                        enabled = device != null,
                        modifier = Modifier.testTag("auto_flash_switch")
                    )
                }
            }

            Button(
                onClick = { onRequestSnapshot(device?.pendingSnapshotNonce ?: 0L) },
                enabled = device != null,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("request_snapshot_button")
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (device?.pendingCameraSnapshot == true) "Menunggu Kamera Anak..."
                    else "Ambil Foto Sekarang"
                )
            }
        }
    }
}

@Composable
private fun ParentLocationTab(device: PairedDevice?) {
    val context = LocalContext.current
    val lat = device?.latitude ?: 0.0
    val lng = device?.longitude ?: 0.0
    val accuracy = device?.locationAccuracy ?: 0.0
    val hasCoords = lat != 0.0 || lng != 0.0

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Lokasi Anak Saat Ini", style = MaterialTheme.typography.titleMedium)
                StatusPill(
                    label = if (hasCoords) "GPS Aktif" else "Menunggu GPS",
                    containerColor = if (hasCoords) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (hasCoords) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LocationRadarCard(
                latitude = lat,
                longitude = lng,
                accuracyMeters = accuracy
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Latitude", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (hasCoords) String.format(Locale.US, "%.6f", lat) else "-",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Longitude", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (hasCoords) String.format(Locale.US, "%.6f", lng) else "-",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono)
                        )
                    }
                }
            }

            Text(
                text = "Pembaruan terakhir: ${formatTimestampId(device?.locationUpdatedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = {
                    val uri = "geo:$lat,$lng?q=$lat,$lng(${device?.childName ?: "Lokasi Anak"})".toUri()
                    val intent = Intent(Intent.ACTION_VIEW, uri)
                    try {
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        val fallback = Intent(
                            Intent.ACTION_VIEW,
                            "https://maps.google.com/?q=$lat,$lng".toUri()
                        )
                        context.startActivity(fallback)
                    }
                },
                enabled = hasCoords,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("open_maps_button")
            ) {
                Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Buka di Google Maps")
            }
        }
    }
}
