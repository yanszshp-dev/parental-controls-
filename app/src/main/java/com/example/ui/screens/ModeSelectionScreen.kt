package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.SupervisorAccount
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SecurityUtils
import com.example.data.UserProfile
import com.example.ui.theme.JetBrainsMono

@Composable
fun ModeSelectionScreen(
    profile: UserProfile?,
    savedPairingCode: String,
    isCloudConnected: Boolean = true,
    cloudEmail: String = "",
    isCloudLoading: Boolean = false,
    onConnectCloud: () -> Unit = {},
    isBusy: Boolean,
    errorBanner: String?,
    onPairParent: (code12Digits: String, childName: String) -> Unit,
    onOpenSavedParent: () -> Unit,
    onEnterChildMode: (childName: String, forceNewCode: Boolean) -> Unit,
    onLogoutAccount: () -> Unit
) {
    var codeInput by remember { mutableStateOf("") }
    var childNameInput by remember { mutableStateOf("HP Anak") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 580.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Halo, ${profile?.displayName ?: "Pengguna"}",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "@${profile?.username ?: "-"} • Pilih peran perangkat ini",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onLogoutAccount,
                    modifier = Modifier.testTag("mode_sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = "Keluar akun"
                    )
                }
            }

            // Mode Lokal Ready Banner (Google Cloud Sync is strictly optional)
            Surface(
                color = if (isCloudConnected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isCloudConnected) "Cloud Sync Aktif" else "Mode Lokal Langsung Aktif",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isCloudConnected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = if (isCloudConnected) {
                                cloudEmail.ifBlank { "Pairing real-time antar HP siap digunakan." }
                            } else {
                                "Berjalan penuh tanpa login Google. Opsional: hubungkan Google hanya jika ingin sinkronisasi real-time ke HP lain."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!isCloudConnected) {
                        OutlinedButton(
                            onClick = onConnectCloud,
                            enabled = !isCloudLoading,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(48.dp).testTag("connect_cloud_google_button")
                        ) {
                            if (isCloudLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Cloud")
                            }
                        }
                    }
                }
            }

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
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Card 1: Parent Mode with 12-Digit Pairing Code Input
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.SupervisorAccount,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mode Orang Tua",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Masukkan kode 12 digit dari HP anak untuk mulai memantau.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { raw ->
                            codeInput = SecurityUtils.normalizePairingCode(raw)
                        },
                        label = { Text("Kode Pairing 12 Digit") },
                        placeholder = { Text("Contoh: 482910375612") },
                        leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = {
                            Text(
                                text = "${codeInput.length}/12 digit • ${SecurityUtils.formatPairingCode(codeInput).ifEmpty { "---- - ---- - ----" }}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono)
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("pairing_code_input")
                    )

                    OutlinedTextField(
                        value = childNameInput,
                        onValueChange = { childNameInput = it.take(40) },
                        label = { Text("Nama Perangkat Anak") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("parent_child_name_input")
                    )

                    Button(
                        onClick = { onPairParent(codeInput, childNameInput) },
                        enabled = !isBusy && codeInput.length == 12,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("connect_pairing_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Hubungkan Kode 12 Digit")
                        }
                    }

                    if (SecurityUtils.isValidPairingCode(savedPairingCode)) {
                        OutlinedButton(
                            onClick = onOpenSavedParent,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("open_saved_parent_button")
                        ) {
                            Text("Lanjutkan ke ${SecurityUtils.formatPairingCode(savedPairingCode)}")
                        }
                    }
                }
            }

            // Card 2: Child Mode Generator
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_child_shield_1797750622429),
                        contentDescription = "Ilustrasi perangkat anak terlindungi",
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(18.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChildCare,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Mode Anak",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Aktifkan pada perangkat anak untuk membuat kode pairing 12 digit, membatasi layar, berbagi GPS, kamera auto-flash, TTS & rekam suara.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onEnterChildMode(childNameInput, false) },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp).testTag("enter_child_mode_button")
                            ) {
                                Text("Aktifkan Mode Anak")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = "Tips pengujian 1 perangkat: aktifkan Mode Anak untuk membuat kode 12 digit, salin kodenya, lalu buka Mode Orang Tua dengan akun Google yang sama.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
