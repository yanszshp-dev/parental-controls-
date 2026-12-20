package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActivityLog
import com.example.data.AppRole
import com.example.data.CameraLens
import com.example.data.LocalAccount
import com.example.data.LocalAccountRepository
import com.example.data.LocalAppPrefs
import com.example.data.LocalPreferencesRepository
import com.example.data.LogEventType
import com.example.data.PairedDevice
import com.example.data.SecurityUtils
import com.example.data.UiState
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class StandaloneSessionViewModel(
    private val accountRepo: LocalAccountRepository,
    private val localPrefs: LocalPreferencesRepository
) : ViewModel() {

    val accounts: StateFlow<List<LocalAccount>> = accountRepo.accountsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val currentAccount: StateFlow<LocalAccount?> = accountRepo.currentUsernameFlow
        .map { uname -> if (uname == null) null else accounts.value.firstOrNull { it.username == uname } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val prefsState: StateFlow<LocalAppPrefs> = localPrefs.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LocalAppPrefs())

    private val _loggedInAccount = MutableStateFlow<LocalAccount?>(null)
    val loggedInAccount: StateFlow<LocalAccount?> = _loggedInAccount.asStateFlow()

    private val _screenRoute = MutableStateFlow(AppScreenRoute.MODE_SELECT)
    val screenRoute: StateFlow<AppScreenRoute> = _screenRoute.asStateFlow()

    private val _pairingCode = MutableStateFlow("")
    val pairingCode: StateFlow<String> = _pairingCode.asStateFlow()

    private val _localDevice = MutableStateFlow<PairedDevice?>(null)
    val localDeviceState: StateFlow<UiState<PairedDevice?>> = _localDevice
        .map<PairedDevice?, UiState<PairedDevice?>> { UiState.Success(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(null))

    private val _localLogs = MutableStateFlow<List<ActivityLog>>(emptyList())
    val localLogsState: StateFlow<UiState<List<ActivityLog>>> = _localLogs
        .map<List<ActivityLog>, UiState<List<ActivityLog>>> { UiState.Success(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(emptyList()))

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _feedback = MutableStateFlow<String?>(null)
    val feedback: StateFlow<String?> = _feedback.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init {
        viewModelScope.launch {
            localPrefs.prefsFlow.collect { prefs ->
                if (_pairingCode.value.isEmpty() && SecurityUtils.isValidPairingCode(prefs.lastPairingCode)) {
                    _pairingCode.value = prefs.lastPairingCode
                }
            }
        }
        viewModelScope.launch {
            accountRepo.accountsFlow.collect { list ->
                val cur = _loggedInAccount.value
                if (cur != null) {
                    list.firstOrNull { it.username == cur.username }?.let { _loggedInAccount.value = it }
                }
            }
        }
    }

    fun clearMessages() {
        _feedback.value = null
        _error.value = null
    }

    fun register(username: String, displayName: String, password: String) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            val res = accountRepo.register(username, displayName, password)
            _busy.value = false
            res.onSuccess { account ->
                _loggedInAccount.value = account
                _screenRoute.value = AppScreenRoute.MODE_SELECT
                _feedback.value = "Akun @${account.username} berhasil didaftarkan!"
            }.onFailure {
                _error.value = it.localizedMessage ?: "Gagal mendaftarkan akun."
            }
        }
    }

    fun login(username: String, password: String) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            val res = accountRepo.login(username, password)
            _busy.value = false
            res.onSuccess { account ->
                _loggedInAccount.value = account
                if (SecurityUtils.isValidPairingCode(account.activeChildCode)) {
                    _pairingCode.value = account.activeChildCode
                }
                _screenRoute.value = AppScreenRoute.MODE_SELECT
                _feedback.value = null
            }.onFailure {
                _error.value = it.localizedMessage ?: "Username atau password salah."
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            accountRepo.logout()
            _loggedInAccount.value = null
            _screenRoute.value = AppScreenRoute.MODE_SELECT
            clearMessages()
        }
    }

    fun verifyParentPassword(username: String, password: String): Boolean {
        val acc = _loggedInAccount.value ?: return false
        return SecurityUtils.normalizeUsername(username) == acc.username &&
            SecurityUtils.verifyPassword(password, acc.passwordHash, acc.passwordSalt)
    }

    fun navigateTo(route: AppScreenRoute) {
        _screenRoute.value = route
    }

    fun setLocalError(msg: String) {
        _error.value = msg
    }

    fun enterChildMode(childName: String, forceNew: Boolean) {
        viewModelScope.launch {
            val cleanName = childName.trim().ifBlank { "HP Anak" }.take(40)
            val code = _pairingCode.value.takeIf { !forceNew && SecurityUtils.isValidPairingCode(it) }
                ?: SecurityUtils.generate12DigitPairingCode()
            _pairingCode.value = code
            localPrefs.savePairingCode(code)
            localPrefs.saveChildDeviceName(cleanName)
            _loggedInAccount.value?.let { accountRepo.updateRoleAndCode(it.username, AppRole.CHILD, code) }
            if (_localDevice.value == null || _localDevice.value?.id != code) {
                _localDevice.value = PairedDevice(
                    id = code,
                    childUid = "local",
                    parentUid = "local",
                    paired = true,
                    childName = cleanName
                )
            }
            addLog(
                code,
                LogEventType.PAIRING,
                "Mode Anak Aktif",
                "Kode pairing 12 digit siap: ${SecurityUtils.formatPairingCode(code)}"
            )
            _screenRoute.value = AppScreenRoute.CHILD_MONITOR
        }
    }

    fun enterParentModeWithCode(rawCode: String, childName: String) {
        val code = SecurityUtils.normalizePairingCode(rawCode)
        if (!SecurityUtils.isValidPairingCode(code)) {
            _error.value = "Kode pairing harus tepat 12 digit angka."
            return
        }
        val cleanName = childName.trim().ifBlank { "HP Anak" }.take(40)
        val existing = _localDevice.value
        if (existing != null && existing.id == code) {
            _localDevice.value = existing.copy(childName = cleanName, paired = true)
        } else {
            _localDevice.value = PairedDevice(
                id = code,
                childUid = "local",
                parentUid = "local",
                paired = true,
                childName = cleanName
            )
        }
        _pairingCode.value = code
        viewModelScope.launch {
            localPrefs.savePairingCode(code)
            _loggedInAccount.value?.let { accountRepo.updateRoleAndCode(it.username, AppRole.PARENT, code) }
        }
        addLog(
            code,
            LogEventType.PAIRING,
            "Pairing Lokal Aktif",
            "Terhubung dalam mode lokal. Hubungkan Google untuk sinkronisasi real-time antar HP."
        )
        _screenRoute.value = AppScreenRoute.PARENT_DASHBOARD
    }

    fun openSavedParentDashboard() {
        val code = _pairingCode.value.ifBlank { SecurityUtils.generate12DigitPairingCode() }
        if (_localDevice.value == null) {
            _localDevice.value = PairedDevice(id = code, paired = true, childName = prefsState.value.childDeviceName)
        }
        _pairingCode.value = code
        _screenRoute.value = AppScreenRoute.PARENT_DASHBOARD
    }

    fun unpair() {
        _pairingCode.value = ""
        _localDevice.value = null
        viewModelScope.launch { localPrefs.savePairingCode("") }
        _screenRoute.value = AppScreenRoute.MODE_SELECT
    }

    fun updateDevice(transform: (PairedDevice) -> PairedDevice) {
        val current = _localDevice.value ?: PairedDevice(
            id = _pairingCode.value,
            paired = true,
            childName = prefsState.value.childDeviceName
        )
        _localDevice.value = transform(current)
    }

    fun setDailyLimit(minutes: Int) {
        val clamped = minutes.coerceIn(15, 720).toLong()
        updateDevice { it.copy(dailyLimitMinutes = clamped) }
        addLog(_pairingCode.value, LogEventType.SCREEN_LIMIT, "Batas Waktu Diperbarui", "$clamped menit per hari.")
        _feedback.value = "Batas waktu layar diatur ke $clamped menit."
    }

    fun toggleLock(locked: Boolean) {
        updateDevice { it.copy(screenLocked = locked) }
        addLog(
            _pairingCode.value,
            if (locked) LogEventType.LOCK else LogEventType.UNLOCK,
            if (locked) "Layar Dikunci" else "Kunci Dibuka",
            if (locked) "Mode kunci layar diaktifkan." else "Perangkat dapat digunakan kembali."
        )
        _feedback.value = if (locked) "Perangkat dikunci." else "Kunci layar dibuka."
    }

    fun setCameraFacing(lens: CameraLens) {
        updateDevice { it.copy(cameraFacing = lens.wire) }
        _feedback.value = "Lensa kamera diubah ke ${lens.label}."
    }

    fun setFlashAuto(enabled: Boolean) {
        updateDevice { it.copy(flashAutoMode = enabled) }
        addLog(
            _pairingCode.value,
            LogEventType.CAMERA_FLASH,
            if (enabled) "Auto-Flash Aktif" else "Auto-Flash Nonaktif",
            if (enabled) "Flash menyala otomatis saat tempat gelap." else "Flash otomatis dimatikan."
        )
    }

    fun requestSnapshot(nonce: Long) {
        updateDevice { it.copy(pendingCameraSnapshot = true, pendingSnapshotNonce = nonce + 1L) }
        _feedback.value = "Permintaan foto dicatat. Aktifkan Mode Anak untuk mengambil foto."
    }

    fun sendTts(msg: String, nonce: Long) {
        val clean = msg.trim().take(300)
        if (clean.isEmpty()) return
        updateDevice { it.copy(pendingTtsMessage = clean, pendingTtsNonce = nonce + 1L) }
        addLog(_pairingCode.value, LogEventType.TTS, "Pesan TTS Dikirim", clean)
        _feedback.value = "Pesan suara disiapkan. Gunakan \"Uji di Sini\" atau Mode Anak untuk memutar."
    }

    fun setAudioRecording(recording: Boolean) {
        updateDevice { it.copy(audioRecording = recording) }
        addLog(
            _pairingCode.value,
            LogEventType.AUDIO_RECORD,
            if (recording) "Rekam Suara Dimulai" else "Rekam Suara Dihentikan",
            if (recording) "Perekaman lokal aktif di Mode Anak." else "Perekaman selesai disimpan lokal."
        )
    }

    suspend fun incrementLocalMinute(): Int = localPrefs.incrementLocalUsageMinute()

    fun addLog(code: String, type: LogEventType, title: String, detail: String) {
        val entry = ActivityLog(
            id = UUID.randomUUID().toString(),
            userId = _loggedInAccount.value?.username ?: "local",
            deviceCode = code,
            eventType = type.wire,
            title = title,
            detail = detail,
            createdAt = Timestamp.now(),
            updatedAt = Timestamp.now()
        )
        _localLogs.value = listOf(entry) + _localLogs.value.take(99)
    }
}
