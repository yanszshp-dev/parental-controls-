package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActivityLog
import com.example.data.AppRole
import com.example.data.CameraLens
import com.example.data.JagaAnakRepository
import com.example.data.LocalAppPrefs
import com.example.data.LocalPreferencesRepository
import com.example.data.LogEventType
import com.example.data.PairedDevice
import com.example.data.SecurityUtils
import com.example.data.UiState
import com.example.data.UserProfile
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppScreenRoute {
    CREDENTIAL_LOGIN,
    MODE_SELECT,
    PARENT_DASHBOARD,
    CHILD_MONITOR
}

class JagaAnakViewModel(
    private val repository: JagaAnakRepository,
    private val localPrefs: LocalPreferencesRepository,
    val currentUserId: String
) : ViewModel() {

    val prefsState: StateFlow<LocalAppPrefs> = localPrefs.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LocalAppPrefs())

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(UiState.Error((fsError ?: error).localizedMessage ?: "Gagal memuat profil pengguna."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _activePairingCode = MutableStateFlow("")
    val activePairingCode: StateFlow<String> = _activePairingCode.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val deviceState: StateFlow<UiState<PairedDevice?>> = _activePairingCode
        .flatMapLatest { code ->
            if (!SecurityUtils.isValidPairingCode(code)) {
                flowOf(UiState.Success(null))
            } else {
                repository.observeDevice(code)
                    .map<PairedDevice?, UiState<PairedDevice?>> { UiState.Success(it) }
                    .catch { error ->
                        val fsError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsError == null && error is CancellationException) throw error
                        emit(
                            UiState.Error(
                                (fsError ?: error).localizedMessage ?: "Gagal memantau perangkat anak."
                            )
                        )
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(null))

    val logsState: StateFlow<UiState<List<ActivityLog>>> = repository.observeLogs(currentUserId)
        .map<List<ActivityLog>, UiState<List<ActivityLog>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(UiState.Error((fsError ?: error).localizedMessage ?: "Gagal memuat log aktivitas."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _screenRoute = MutableStateFlow(AppScreenRoute.CREDENTIAL_LOGIN)
    val screenRoute: StateFlow<AppScreenRoute> = _screenRoute.asStateFlow()

    private val _isCredentialsUnlocked = MutableStateFlow(false)
    val isCredentialsUnlocked: StateFlow<Boolean> = _isCredentialsUnlocked.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    init {
        viewModelScope.launch {
            localPrefs.prefsFlow.collect { prefs ->
                if (_activePairingCode.value.isEmpty() && SecurityUtils.isValidPairingCode(prefs.lastPairingCode)) {
                    _activePairingCode.value = prefs.lastPairingCode
                }
            }
        }
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
        _errorBanner.value = null
    }

    fun navigateTo(route: AppScreenRoute) {
        _screenRoute.value = route
    }

    fun markUnlockedWithLocalProfile(profile: UserProfile?) {
        _isCredentialsUnlocked.value = true
        if (profile != null && SecurityUtils.isValidPairingCode(profile.activeChildCode)) {
            _activePairingCode.value = profile.activeChildCode
        }
        _screenRoute.value = AppScreenRoute.MODE_SELECT
    }

    fun ensureCloudProfileFromLocal(
        localUsername: String,
        localDisplayName: String,
        localPasswordHash: String,
        localPasswordSalt: String,
        existingCloudProfile: UserProfile?
    ) {
        if (existingCloudProfile != null) {
            markUnlockedWithLocalProfile(existingCloudProfile)
            return
        }
        viewModelScope.launch {
            _busy.value = true
            val res = repository.createUserProfileFromHash(
                username = localUsername,
                displayName = localDisplayName,
                passwordHash = localPasswordHash,
                passwordSalt = localPasswordSalt
            )
            _busy.value = false
            res.onSuccess {
                markUnlockedWithLocalProfile(it)
                _feedbackMessage.value = "Akun cloud berhasil terhubung!"
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Gagal menyinkronkan profil ke cloud."
            }
        }
    }

    fun registerCredentials(username: String, displayName: String, password: String) {
        viewModelScope.launch {
            _busy.value = true
            _errorBanner.value = null
            val result = repository.createUserProfile(username, displayName, password, AppRole.UNSET)
            _busy.value = false
            result.onSuccess {
                _isCredentialsUnlocked.value = true
                _screenRoute.value = AppScreenRoute.MODE_SELECT
                _feedbackMessage.value = "Akun berhasil dibuat. Pilih Mode Orang Tua atau Mode Anak."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Gagal membuat akun."
            }
        }
    }

    fun loginCredentials(username: String, password: String, profile: UserProfile): Boolean {
        val normalized = SecurityUtils.normalizeUsername(username)
        if (normalized != profile.username) {
            _errorBanner.value = "Username tidak cocok dengan akun terdaftar."
            return false
        }
        val ok = SecurityUtils.verifyPassword(password, profile.passwordHash, profile.passwordSalt)
        if (!ok) {
            _errorBanner.value = "Password salah. Silakan coba lagi."
            return false
        }
        _errorBanner.value = null
        _isCredentialsUnlocked.value = true
        if (SecurityUtils.isValidPairingCode(profile.activeChildCode)) {
            _activePairingCode.value = profile.activeChildCode
        }
        _screenRoute.value = when (AppRole.fromWire(profile.role)) {
            AppRole.PARENT -> if (SecurityUtils.isValidPairingCode(profile.activeChildCode)) {
                AppScreenRoute.PARENT_DASHBOARD
            } else {
                AppScreenRoute.MODE_SELECT
            }
            AppRole.CHILD -> AppScreenRoute.CHILD_MONITOR
            AppRole.UNSET -> AppScreenRoute.MODE_SELECT
        }
        return true
    }

    fun verifyParentPassword(username: String, password: String, profile: UserProfile?): Boolean {
        if (profile == null) return false
        val normalized = SecurityUtils.normalizeUsername(username)
        return normalized == profile.username &&
            SecurityUtils.verifyPassword(password, profile.passwordHash, profile.passwordSalt)
    }

    fun enterParentModeWithCode(rawCode: String, childName: String) {
        val code = SecurityUtils.normalizePairingCode(rawCode)
        if (!SecurityUtils.isValidPairingCode(code)) {
            _errorBanner.value = "Kode pairing harus tepat 12 digit angka."
            return
        }
        viewModelScope.launch {
            _busy.value = true
            _errorBanner.value = null
            val result = repository.claimPairingCode(code, childName)
            _busy.value = false
            result.onSuccess { pairedCode ->
                localPrefs.savePairingCode(pairedCode)
                localPrefs.saveLastRole(AppRole.PARENT)
                _activePairingCode.value = pairedCode
                _screenRoute.value = AppScreenRoute.PARENT_DASHBOARD
                _feedbackMessage.value = "Berhasil terhubung ke kode ${SecurityUtils.formatPairingCode(pairedCode)}!"
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Gagal menghubungkan kode pairing."
            }
        }
    }

    fun openExistingParentDashboard(profile: UserProfile?) {
        val saved = profile?.activeChildCode?.takeIf { SecurityUtils.isValidPairingCode(it) }
            ?: prefsState.value.lastPairingCode.takeIf { SecurityUtils.isValidPairingCode(it) }
            ?: ""
        if (saved.isNotEmpty()) {
            _activePairingCode.value = saved
        }
        viewModelScope.launch {
            repository.updateUserRoleAndCode(AppRole.PARENT, saved)
            localPrefs.saveLastRole(AppRole.PARENT)
        }
        _screenRoute.value = AppScreenRoute.PARENT_DASHBOARD
    }

    fun enterChildMode(childName: String, forceNewCode: Boolean = false) {
        viewModelScope.launch {
            _busy.value = true
            _errorBanner.value = null
            val cleanName = childName.trim().ifBlank { prefsState.value.childDeviceName }.take(40)
            val existingCode = _activePairingCode.value.takeIf {
                !forceNewCode && SecurityUtils.isValidPairingCode(it)
            } ?: prefsState.value.lastPairingCode.takeIf {
                !forceNewCode && SecurityUtils.isValidPairingCode(it)
            }
            val code = existingCode ?: SecurityUtils.generate12DigitPairingCode()
            val createResult = repository.ensureChildDeviceSlot(code, cleanName)
            _busy.value = false
            createResult.onSuccess {
                localPrefs.savePairingCode(code)
                localPrefs.saveChildDeviceName(cleanName)
                localPrefs.saveLastRole(AppRole.CHILD)
                _activePairingCode.value = code
                repository.updateUserRoleAndCode(AppRole.CHILD, code)
                _screenRoute.value = AppScreenRoute.CHILD_MONITOR
                _feedbackMessage.value = "Mode Anak aktif. Bagikan kode 12 digit ke perangkat orang tua."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Gagal menyiapkan Mode Anak."
            }
        }
    }

    fun unpairCurrentDevice() {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) {
            _screenRoute.value = AppScreenRoute.MODE_SELECT
            return
        }
        viewModelScope.launch {
            _busy.value = true
            val res = repository.unpairDevice(code)
            _busy.value = false
            res.onSuccess {
                _activePairingCode.value = ""
                localPrefs.savePairingCode("")
                _screenRoute.value = AppScreenRoute.MODE_SELECT
                _feedbackMessage.value = "Perangkat telah diputuskan."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Gagal memutuskan pairing."
            }
        }
    }

    // --- Parent Remote Control Actions ---

    fun setDailyLimit(minutes: Int) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        val clamped = minutes.coerceIn(15, 720).toLong()
        viewModelScope.launch {
            repository.updateParentControl(code, mapOf("dailyLimitMinutes" to clamped))
                .onSuccess {
                    repository.addLog(
                        code,
                        LogEventType.SCREEN_LIMIT,
                        "Batas Waktu Diperbarui",
                        "Batas harian diubah menjadi $clamped menit."
                    )
                    _feedbackMessage.value = "Batas waktu layar diatur ke $clamped menit."
                }
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Gagal memperbarui batas waktu." }
        }
    }

    fun toggleScreenLock(locked: Boolean) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        viewModelScope.launch {
            repository.updateParentControl(code, mapOf("screenLocked" to locked))
                .onSuccess {
                    repository.addLog(
                        code,
                        if (locked) LogEventType.LOCK else LogEventType.UNLOCK,
                        if (locked) "Layar Anak Dikunci" else "Kunci Layar Dibuka",
                        if (locked) "Perintah kunci layar jarak jauh dikirim." else "Perangkat anak dapat digunakan kembali."
                    )
                    _feedbackMessage.value = if (locked) "Perangkat anak dikunci." else "Kunci layar dibuka."
                }
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Gagal mengubah status kunci." }
        }
    }

    fun setRemoteCameraFacing(lens: CameraLens) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        viewModelScope.launch {
            repository.updateParentControl(code, mapOf("cameraFacing" to lens.wire))
                .onSuccess {
                    _feedbackMessage.value = "Kamera dialihkan ke lensa ${lens.label}."
                }
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Gagal mengganti lensa." }
        }
    }

    fun setRemoteFlashAutoMode(enabled: Boolean) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        viewModelScope.launch {
            repository.updateParentControl(code, mapOf("flashAutoMode" to enabled))
                .onSuccess {
                    repository.addLog(
                        code,
                        LogEventType.CAMERA_FLASH,
                        if (enabled) "Auto-Flash Aktif" else "Auto-Flash Nonaktif",
                        if (enabled) "Flash otomatis menyala saat ruangan gelap." else "Mode flash otomatis dimatikan."
                    )
                }
        }
    }

    fun setRemoteCameraActive(active: Boolean) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        viewModelScope.launch {
            repository.updateParentControl(code, mapOf("cameraActive" to active))
        }
    }

    fun requestCameraSnapshot(currentNonce: Long) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        viewModelScope.launch {
            repository.updateParentControl(
                code,
                mapOf(
                    "pendingCameraSnapshot" to true,
                    "pendingSnapshotNonce" to (currentNonce + 1L),
                    "cameraActive" to true
                )
            ).onSuccess {
                repository.addLog(
                    code,
                    LogEventType.CAMERA_FLASH,
                    "Permintaan Foto Kamera",
                    "Meminta tangkapan kamera terbaru dengan auto-flash."
                )
                _feedbackMessage.value = "Permintaan foto dikirim ke perangkat anak."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Gagal meminta foto kamera."
            }
        }
    }

    fun sendTtsToChild(message: String, currentNonce: Long) {
        val code = _activePairingCode.value
        val clean = message.trim().take(300)
        if (!SecurityUtils.isValidPairingCode(code) || clean.isEmpty()) return
        viewModelScope.launch {
            repository.updateParentControl(
                code,
                mapOf(
                    "pendingTtsMessage" to clean,
                    "pendingTtsNonce" to (currentNonce + 1L)
                )
            ).onSuccess {
                repository.addLog(
                    code,
                    LogEventType.TTS,
                    "Pesan Suara (TTS) Dikirim",
                    clean
                )
                _feedbackMessage.value = "Pesan suara dikirim untuk dibacakan di HP anak."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Gagal mengirim pesan TTS."
            }
        }
    }

    fun setRemoteAudioRecording(recording: Boolean) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        viewModelScope.launch {
            repository.updateParentControl(code, mapOf("audioRecording" to recording))
                .onSuccess {
                    repository.addLog(
                        code,
                        LogEventType.AUDIO_RECORD,
                        if (recording) "Rekam Suara Dimulai" else "Rekam Suara Dihentikan",
                        if (recording) "Memulai perekaman suara sekitar anak." else "Perekaman dihentikan dan disimpan lokal."
                    )
                    _feedbackMessage.value = if (recording) "Perekaman suara dimulai." else "Perekaman suara dihentikan."
                }
                .onFailure { _errorBanner.value = it.localizedMessage ?: "Gagal mengontrol perekam suara." }
        }
    }

    // --- Child Device Telemetry Reporters ---

    fun reportChildLocation(lat: Double, lng: Double, accuracy: Double) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        viewModelScope.launch {
            repository.updateChildTelemetry(
                code,
                mapOf(
                    "latitude" to lat.coerceIn(-90.0, 90.0),
                    "longitude" to lng.coerceIn(-180.0, 180.0),
                    "locationAccuracy" to accuracy.coerceIn(0.0, 50_000.0),
                    "locationUpdatedAt" to FieldValue.serverTimestamp()
                )
            )
        }
    }

    fun reportChildLightAndFlash(lux: Double, flashOn: Boolean, facing: CameraLens, active: Boolean) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        viewModelScope.launch {
            repository.updateChildTelemetry(
                code,
                mapOf(
                    "lightLux" to lux.coerceIn(0.0, 200_000.0),
                    "flashEnabled" to flashOn,
                    "cameraFacing" to facing.wire,
                    "cameraActive" to active
                )
            )
        }
    }

    fun reportChildSnapshot(
        base64: String,
        facing: CameraLens,
        flashUsed: Boolean,
        lux: Double,
        nonce: Long
    ) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        val safeBase64 = if (base64.length <= 120_000) base64 else ""
        viewModelScope.launch {
            localPrefs.markSnapshotCaptured(nonce)
            repository.updateChildTelemetry(
                code,
                mapOf(
                    "snapshotBase64" to safeBase64,
                    "snapshotFacing" to facing.wire,
                    "snapshotFlashUsed" to flashUsed,
                    "snapshotLux" to lux.coerceIn(0.0, 200_000.0),
                    "pendingCameraSnapshot" to false
                )
            )
            repository.addLog(
                code,
                LogEventType.CAMERA_FLASH,
                "Snapshot Kamera Terkirim",
                "Lensa ${facing.label}, cahaya ${lux.toInt()} lux${if (flashUsed) " (Flash Otomatis Aktif)" else ""}."
            )
        }
    }

    fun acknowledgeTts(nonce: Long, message: String) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        viewModelScope.launch {
            localPrefs.markTtsSpoken(nonce)
            repository.updateChildTelemetry(code, mapOf("pendingTtsMessage" to ""))
            repository.addLog(
                code,
                LogEventType.TTS,
                "TTS Dibacakan",
                message.take(200)
            )
        }
    }

    fun reportAudioStatus(recording: Boolean, durationSec: Long, dbLevel: Double) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        viewModelScope.launch {
            repository.updateChildTelemetry(
                code,
                mapOf(
                    "audioRecording" to recording,
                    "audioDurationSec" to durationSec.coerceIn(0L, 86400L),
                    "lastAudioLevelDb" to dbLevel.coerceIn(-120.0, 140.0)
                )
            )
        }
    }

    fun reportScreenTimeMinutes(minutes: Int) {
        val code = _activePairingCode.value
        if (!SecurityUtils.isValidPairingCode(code)) return
        viewModelScope.launch {
            repository.updateChildTelemetry(
                code,
                mapOf("usedMinutesToday" to minutes.coerceIn(0, 1440).toLong())
            )
        }
    }

    suspend fun incrementLocalMinute(): Int = localPrefs.incrementLocalUsageMinute()

    fun addLocalEventLog(type: LogEventType, title: String, detail: String) {
        viewModelScope.launch {
            repository.addLog(_activePairingCode.value, type, title, detail)
        }
    }

    fun unlockExitChildModeToModeSelect() {
        _screenRoute.value = AppScreenRoute.MODE_SELECT
    }

    fun changePassword(newPassword: String) {
        viewModelScope.launch {
            _busy.value = true
            val res = repository.changeParentPassword(newPassword)
            _busy.value = false
            res.onSuccess {
                _feedbackMessage.value = "Password orang tua berhasil diperbarui."
            }.onFailure {
                _errorBanner.value = it.localizedMessage ?: "Gagal memperbarui password."
            }
        }
    }
}
