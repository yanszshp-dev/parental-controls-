package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AppRole(val wire: String) {
    UNSET("UNSET"),
    PARENT("PARENT"),
    CHILD("CHILD");

    companion object {
        fun fromWire(raw: String?): AppRole =
            entries.firstOrNull { it.wire == raw } ?: UNSET
    }
}

enum class CameraLens(val wire: String, val label: String) {
    BACK("BACK", "Belakang"),
    FRONT("FRONT", "Depan");

    companion object {
        fun fromWire(raw: String?): CameraLens =
            entries.firstOrNull { it.wire == raw } ?: BACK
    }
}

enum class LogEventType(val wire: String, val label: String) {
    PAIRING("PAIRING", "Pairing"),
    SCREEN_LIMIT("SCREEN_LIMIT", "Waktu Layar"),
    CAMERA_FLASH("CAMERA_FLASH", "Kamera & Flash"),
    TTS("TTS", "Text-to-Speech"),
    AUDIO_RECORD("AUDIO_RECORD", "Rekam Suara"),
    LOCATION("LOCATION", "Lokasi"),
    LOCK("LOCK", "Kunci"),
    UNLOCK("UNLOCK", "Buka Kunci");

    companion object {
        fun fromWire(raw: String?): LogEventType =
            entries.firstOrNull { it.wire == raw } ?: PAIRING
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val passwordHash: String = "",
    val passwordSalt: String = "",
    val role: String = AppRole.UNSET.wire,
    val activeChildCode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PairedDevice(
    @DocumentId val id: String = "",
    val childUid: String = "",
    val parentUid: String = "",
    val paired: Boolean = false,
    val childName: String = "Perangkat Anak",
    val dailyLimitMinutes: Long = 120L,
    val usedMinutesToday: Long = 0L,
    val screenLocked: Boolean = false,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val locationAccuracy: Double = 0.0,
    @ServerTimestamp val locationUpdatedAt: Timestamp? = null,
    val lightLux: Double = 120.0,
    val flashEnabled: Boolean = false,
    val flashAutoMode: Boolean = true,
    val cameraFacing: String = CameraLens.BACK.wire,
    val cameraActive: Boolean = false,
    val audioRecording: Boolean = false,
    val audioDurationSec: Long = 0L,
    val lastAudioLevelDb: Double = -40.0,
    val pendingTtsMessage: String = "",
    val pendingTtsNonce: Long = 0L,
    val pendingCameraSnapshot: Boolean = false,
    val pendingSnapshotNonce: Long = 0L,
    val snapshotBase64: String = "",
    val snapshotFacing: String = CameraLens.BACK.wire,
    val snapshotFlashUsed: Boolean = false,
    val snapshotLux: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val isDarkEnvironment: Boolean
        get() = lightLux < 20.0
}

@Keep
@IgnoreExtraProperties
data class ActivityLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceCode: String = "",
    val eventType: String = LogEventType.PAIRING.wire,
    val title: String = "",
    val detail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
