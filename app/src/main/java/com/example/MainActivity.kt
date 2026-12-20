package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOutGoogle
import com.example.data.JagaAnakRepository
import com.example.data.LocalAccount
import com.example.data.LocalAccountRepository
import com.example.data.LocalPreferencesRepository
import com.example.data.UiState
import com.example.hardware.AudioRecorderManager
import com.example.hardware.TtsManager
import com.example.ui.AppScreenRoute
import com.example.ui.JagaAnakViewModel
import com.example.ui.StandaloneSessionViewModel
import com.example.ui.screens.ChildMonitorScreen
import com.example.ui.screens.CredentialsAuthScreen
import com.example.ui.screens.ModeSelectionScreen
import com.example.ui.screens.ParentDashboardScreen
import com.example.ui.theme.JagaAnakTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            JagaAnakTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    JagaAnakRootNavigation()
                }
            }
        }
    }
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
private fun JagaAnakRootNavigation(auth: FirebaseAuth = Firebase.auth) {
    val standaloneVm: StandaloneSessionViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                StandaloneSessionViewModel(
                    accountRepo = LocalAccountRepository(app.applicationContext),
                    localPrefs = LocalPreferencesRepository(app.applicationContext)
                )
            }
        }
    )

    val loggedInLocal by standaloneVm.loggedInAccount.collectAsStateWithLifecycle()
    val accounts by standaloneVm.accounts.collectAsStateWithLifecycle()
    val busy by standaloneVm.busy.collectAsStateWithLifecycle()
    val error by standaloneVm.error.collectAsStateWithLifecycle()
    val firebaseUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    // Primary launch screen is ALWAYS Username & Password Login (with "Belum punya akun? Daftar dulu")
    val localAccount = loggedInLocal
    if (localAccount == null) {
        CredentialsAuthScreen(
            hasRegisteredAccounts = accounts.isNotEmpty(),
            isBusy = busy,
            errorBanner = error,
            onRegister = { u, display, p -> standaloneVm.register(u, display, p) },
            onLogin = { u, p -> standaloneVm.login(u, p) },
            onClearError = { standaloneVm.clearMessages() }
        )
    } else if (firebaseUser != null) {
        // Cloud Sync Connected (Google Auth + Firestore real-time cross-device pairing)
        key(firebaseUser!!.uid) {
            CloudSyncedAppHost(
                currentUserId = firebaseUser!!.uid,
                googleEmail = firebaseUser!!.email.orEmpty(),
                localAccount = localAccount,
                onLogoutAll = { standaloneVm.logout() }
            )
        }
    } else {
        // Standalone Local Mode (Full features work immediately; optional Google button activates cloud sync)
        LocalStandaloneAppHost(
            vm = standaloneVm,
            localAccount = localAccount
        )
    }
}

@Composable
private fun LocalStandaloneAppHost(
    vm: StandaloneSessionViewModel,
    localAccount: LocalAccount
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val ttsManager = remember(context) { TtsManager(context.applicationContext) }
    val audioManager = remember(context) { AudioRecorderManager(context.applicationContext) }
    DisposableEffect(Unit) {
        onDispose {
            ttsManager.release()
            audioManager.release()
        }
    }

    var isCloudConnecting by remember { mutableStateOf(false) }

    val route by vm.screenRoute.collectAsStateWithLifecycle()
    val pairingCode by vm.pairingCode.collectAsStateWithLifecycle()
    val deviceState by vm.localDeviceState.collectAsStateWithLifecycle()
    val logsState by vm.localLogsState.collectAsStateWithLifecycle()
    val prefs by vm.prefsState.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val feedback by vm.feedback.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val localClips by audioManager.clips.collectAsStateWithLifecycle()
    val playingPath by audioManager.playingPath.collectAsStateWithLifecycle()

    val connectCloud: () -> Unit = {
        isCloudConnecting = true
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { isCloudConnecting = false },
            onAuthError = { msg ->
                isCloudConnecting = false
                vm.setLocalError(msg)
            },
            scope = scope,
            onAuthCancelled = { isCloudConnecting = false }
        )
    }

    when (route) {
        AppScreenRoute.CREDENTIAL_LOGIN,
        AppScreenRoute.MODE_SELECT -> {
            ModeSelectionScreen(
                profile = localAccount.toUserProfile(),
                savedPairingCode = localAccount.activeChildCode.ifBlank { prefs.lastPairingCode },
                isCloudConnected = false,
                isCloudLoading = isCloudConnecting,
                onConnectCloud = connectCloud,
                isBusy = busy,
                errorBanner = error,
                onPairParent = { code, name -> vm.enterParentModeWithCode(code, name) },
                onOpenSavedParent = { vm.openSavedParentDashboard() },
                onEnterChildMode = { name, forceNew -> vm.enterChildMode(name, forceNew) },
                onLogoutAccount = {
                    audioManager.release()
                    ttsManager.stop()
                    vm.logout()
                }
            )
        }

        AppScreenRoute.PARENT_DASHBOARD -> {
            ParentDashboardScreen(
                pairingCode = pairingCode,
                deviceState = deviceState,
                logsState = logsState,
                localClips = localClips,
                playingClipPath = playingPath,
                feedbackMessage = feedback,
                errorBanner = error,
                onBackToModes = { vm.navigateTo(AppScreenRoute.MODE_SELECT) },
                onUnpair = { vm.unpair() },
                onSetDailyLimit = { vm.setDailyLimit(it) },
                onToggleLock = { vm.toggleLock(it) },
                onSetCameraFacing = { vm.setCameraFacing(it) },
                onSetFlashAuto = { vm.setFlashAuto(it) },
                onRequestSnapshot = { vm.requestSnapshot(it) },
                onSendTts = { msg, nonce -> vm.sendTts(msg, nonce) },
                onTestLocalTts = { msg -> ttsManager.speak(msg) },
                onSetRemoteAudioRecording = { vm.setAudioRecording(it) },
                onTogglePlayClip = { audioManager.togglePlay(it) },
                onDeleteClip = { audioManager.deleteClip(it) },
                onClearBanner = { vm.clearMessages() }
            )
        }

        AppScreenRoute.CHILD_MONITOR -> {
            ChildMonitorScreen(
                pairingCode = pairingCode,
                deviceState = deviceState,
                lastSpokenNonce = prefs.lastSpokenNonce,
                lastSnapshotNonce = prefs.lastSnapshotNonce,
                localUsageMinutes = prefs.localUsageMinutes,
                audioManager = audioManager,
                localClips = localClips,
                playingClipPath = playingPath,
                onSpeakTts = { ttsManager.speak(it) },
                onAckTts = { _, msg ->
                    vm.updateDevice { it.copy(pendingTtsMessage = "") }
                    vm.addLog(pairingCode, com.example.data.LogEventType.TTS, "TTS Dibacakan", msg)
                },
                onReportLocation = { lat, lng, acc ->
                    vm.updateDevice {
                        it.copy(latitude = lat, longitude = lng, locationAccuracy = acc)
                    }
                },
                onReportLightAndFlash = { lux, flash, lens, active ->
                    vm.updateDevice {
                        it.copy(
                            lightLux = lux,
                            flashEnabled = flash,
                            cameraFacing = lens.wire,
                            cameraActive = active
                        )
                    }
                },
                onReportSnapshot = { b64, lens, flash, lux, _ ->
                    vm.updateDevice {
                        it.copy(
                            snapshotBase64 = b64,
                            snapshotFacing = lens.wire,
                            snapshotFlashUsed = flash,
                            snapshotLux = lux,
                            pendingCameraSnapshot = false
                        )
                    }
                },
                onReportAudioStatus = { rec, sec, db ->
                    vm.updateDevice {
                        it.copy(audioRecording = rec, audioDurationSec = sec, lastAudioLevelDb = db)
                    }
                },
                onReportScreenTime = { mins ->
                    vm.updateDevice { it.copy(usedMinutesToday = mins.toLong()) }
                },
                onIncrementLocalMinute = { vm.incrementLocalMinute() },
                onLogEvent = { type, title, detail -> vm.addLog(pairingCode, type, title, detail) },
                onVerifyParentCredentials = { u, p -> vm.verifyParentPassword(u, p) },
                onUnlockAndExit = { vm.navigateTo(AppScreenRoute.MODE_SELECT) },
                onTogglePlayClip = { audioManager.togglePlay(it) },
                onDeleteClip = { audioManager.deleteClip(it) }
            )
        }
    }
}

@Composable
private fun CloudSyncedAppHost(
    currentUserId: String,
    googleEmail: String,
    localAccount: LocalAccount,
    onLogoutAll: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: JagaAnakViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                JagaAnakViewModel(
                    repository = JagaAnakRepository(db),
                    localPrefs = LocalPreferencesRepository(app.applicationContext),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val ttsManager = remember(context) { TtsManager(context.applicationContext) }
    val audioManager = remember(context) { AudioRecorderManager(context.applicationContext) }

    DisposableEffect(Unit) {
        onDispose {
            ttsManager.release()
            audioManager.release()
        }
    }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val deviceState by viewModel.deviceState.collectAsStateWithLifecycle()
    val logsState by viewModel.logsState.collectAsStateWithLifecycle()
    val prefs by viewModel.prefsState.collectAsStateWithLifecycle()
    val pairingCode by viewModel.activePairingCode.collectAsStateWithLifecycle()
    val route by viewModel.screenRoute.collectAsStateWithLifecycle()
    val unlocked by viewModel.isCredentialsUnlocked.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()
    val localClips by audioManager.clips.collectAsStateWithLifecycle()
    val playingPath by audioManager.playingPath.collectAsStateWithLifecycle()

    if (profileState is UiState.Loading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val cloudProfile = (profileState as? UiState.Success)?.data
    val effectiveProfile = cloudProfile ?: localAccount.toUserProfile(currentUserId)

    // Seamlessly bridge locally verified username/password account into Firestore once cloud connects
    LaunchedEffect(profileState, unlocked) {
        if (!unlocked && profileState is UiState.Success) {
            viewModel.ensureCloudProfileFromLocal(
                localUsername = localAccount.username,
                localDisplayName = localAccount.displayName,
                localPasswordHash = localAccount.passwordHash,
                localPasswordSalt = localAccount.passwordSalt,
                existingCloudProfile = cloudProfile
            )
        }
    }

    val doLogout: () -> Unit = {
        audioManager.release()
        ttsManager.stop()
        signOutGoogle(credentialManager, scope) {
            onLogoutAll()
        }
    }

    when (route) {
        AppScreenRoute.CREDENTIAL_LOGIN,
        AppScreenRoute.MODE_SELECT -> {
            ModeSelectionScreen(
                profile = effectiveProfile,
                savedPairingCode = effectiveProfile.activeChildCode.ifBlank { prefs.lastPairingCode },
                isCloudConnected = true,
                cloudEmail = googleEmail,
                isBusy = busy,
                errorBanner = errorBanner,
                onPairParent = { code, name -> viewModel.enterParentModeWithCode(code, name) },
                onOpenSavedParent = { viewModel.openExistingParentDashboard(cloudProfile) },
                onEnterChildMode = { name, forceNew -> viewModel.enterChildMode(name, forceNew) },
                onLogoutAccount = doLogout
            )
        }

        AppScreenRoute.PARENT_DASHBOARD -> {
            ParentDashboardScreen(
                pairingCode = pairingCode,
                deviceState = deviceState,
                logsState = logsState,
                localClips = localClips,
                playingClipPath = playingPath,
                feedbackMessage = feedback,
                errorBanner = errorBanner,
                onBackToModes = { viewModel.navigateTo(AppScreenRoute.MODE_SELECT) },
                onUnpair = { viewModel.unpairCurrentDevice() },
                onSetDailyLimit = { viewModel.setDailyLimit(it) },
                onToggleLock = { viewModel.toggleScreenLock(it) },
                onSetCameraFacing = { viewModel.setRemoteCameraFacing(it) },
                onSetFlashAuto = { viewModel.setRemoteFlashAutoMode(it) },
                onRequestSnapshot = { viewModel.requestCameraSnapshot(it) },
                onSendTts = { msg, nonce -> viewModel.sendTtsToChild(msg, nonce) },
                onTestLocalTts = { msg -> ttsManager.speak(msg) },
                onSetRemoteAudioRecording = { viewModel.setRemoteAudioRecording(it) },
                onTogglePlayClip = { audioManager.togglePlay(it) },
                onDeleteClip = { audioManager.deleteClip(it) },
                onClearBanner = { viewModel.clearFeedback() }
            )
        }

        AppScreenRoute.CHILD_MONITOR -> {
            ChildMonitorScreen(
                pairingCode = pairingCode,
                deviceState = deviceState,
                lastSpokenNonce = prefs.lastSpokenNonce,
                lastSnapshotNonce = prefs.lastSnapshotNonce,
                localUsageMinutes = prefs.localUsageMinutes,
                audioManager = audioManager,
                localClips = localClips,
                playingClipPath = playingPath,
                onSpeakTts = { ttsManager.speak(it) },
                onAckTts = { nonce, msg -> viewModel.acknowledgeTts(nonce, msg) },
                onReportLocation = { lat, lng, acc -> viewModel.reportChildLocation(lat, lng, acc) },
                onReportLightAndFlash = { lux, flash, lens, active ->
                    viewModel.reportChildLightAndFlash(lux, flash, lens, active)
                },
                onReportSnapshot = { b64, lens, flash, lux, nonce ->
                    viewModel.reportChildSnapshot(b64, lens, flash, lux, nonce)
                },
                onReportAudioStatus = { rec, sec, db -> viewModel.reportAudioStatus(rec, sec, db) },
                onReportScreenTime = { viewModel.reportScreenTimeMinutes(it) },
                onIncrementLocalMinute = { viewModel.incrementLocalMinute() },
                onLogEvent = { type, title, detail -> viewModel.addLocalEventLog(type, title, detail) },
                onVerifyParentCredentials = { u, p ->
                    viewModel.verifyParentPassword(u, p, effectiveProfile)
                },
                onUnlockAndExit = { viewModel.unlockExitChildModeToModeSelect() },
                onTogglePlayClip = { audioManager.togglePlay(it) },
                onDeleteClip = { audioManager.deleteClip(it) }
            )
        }
    }
}
