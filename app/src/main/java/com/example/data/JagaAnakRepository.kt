package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class JagaAnakRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Pengguna harus masuk dengan Google terlebih dahulu.")

    // --- User Profile (Username + Salted PBKDF2 Password) ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) null
                else snapshot.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == userId) {
                    handleFirestoreError(firestoreError ?: error, OperationType.GET, "users/$userId")
                }
                throw error
            }

    suspend fun createUserProfile(
        username: String,
        displayName: String,
        password: String,
        initialRole: AppRole = AppRole.UNSET
    ): Result<UserProfile> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val normalizedUser = SecurityUtils.normalizeUsername(username)
            require(SecurityUtils.isValidUsername(normalizedUser)) {
                "Username harus 3–32 karakter (huruf kecil, angka, titik, atau garis bawah)."
            }
            val cleanDisplay = displayName.trim().take(60)
            require(cleanDisplay.isNotEmpty()) { "Nama lengkap tidak boleh kosong." }
            require(password.length >= 6) { "Password minimal 6 karakter." }

            val hashed = SecurityUtils.hashPassword(password)
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "username" to normalizedUser,
                "displayName" to cleanDisplay,
                "passwordHash" to hashed.hashBase64,
                "passwordSalt" to hashed.saltBase64,
                "role" to initialRole.wire,
                "activeChildCode" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            val created = UserProfile(
                id = uid,
                userId = uid,
                username = normalizedUser,
                displayName = cleanDisplay,
                passwordHash = hashed.hashBase64,
                passwordSalt = hashed.saltBase64,
                role = initialRole.wire,
                activeChildCode = ""
            )
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createUserProfileFromHash(
        username: String,
        displayName: String,
        passwordHash: String,
        passwordSalt: String
    ): Result<UserProfile> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val normalizedUser = SecurityUtils.normalizeUsername(username)
            require(SecurityUtils.isValidUsername(normalizedUser))
            val cleanDisplay = displayName.trim().ifBlank { normalizedUser }.take(60)
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "username" to normalizedUser,
                "displayName" to cleanDisplay,
                "passwordHash" to passwordHash,
                "passwordSalt" to passwordSalt,
                "role" to AppRole.UNSET.wire,
                "activeChildCode" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(
                UserProfile(
                    id = uid,
                    userId = uid,
                    username = normalizedUser,
                    displayName = cleanDisplay,
                    passwordHash = passwordHash,
                    passwordSalt = passwordSalt,
                    role = AppRole.UNSET.wire,
                    activeChildCode = ""
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateUserRoleAndCode(role: AppRole, activeChildCode: String): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            require(activeChildCode.isEmpty() || SecurityUtils.isValidPairingCode(activeChildCode)) {
                "Kode pairing harus 12 digit angka."
            }
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "role" to role.wire,
                    "activeChildCode" to activeChildCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun changeParentPassword(newPassword: String): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            require(newPassword.length >= 6) { "Password baru minimal 6 karakter." }
            val hashed = SecurityUtils.hashPassword(newPassword)
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "passwordHash" to hashed.hashBase64,
                    "passwordSalt" to hashed.saltBase64,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- Devices (12-Digit Pairing Code) ---

    fun observeDevice(pairingCode: String): Flow<PairedDevice?> = flow {
        val uid = requireUserId()
        require(SecurityUtils.isValidPairingCode(pairingCode)) { "Kode pairing tidak valid." }
        val path = "devices/$pairingCode"
        emitAll(
            db.collection("devices").document(pairingCode)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        PairedDevice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureChildDeviceSlot(pairingCode: String, childName: String): Result<Unit> {
        val docPath = "devices/$pairingCode"
        return try {
            val uid = requireUserId()
            require(SecurityUtils.isValidPairingCode(pairingCode)) { "Kode pairing harus 12 digit angka." }
            val cleanName = childName.trim().ifBlank { "Perangkat Anak" }.take(40)
            val docRef = db.collection("devices").document(pairingCode)
            val existing = try {
                docRef.get().await()
            } catch (_: Exception) {
                null
            }
            if (existing == null || !existing.exists()) {
                val payload = mapOf(
                    "childUid" to uid,
                    "parentUid" to "",
                    "paired" to false,
                    "childName" to cleanName,
                    "dailyLimitMinutes" to 120L,
                    "usedMinutesToday" to 0L,
                    "screenLocked" to false,
                    "latitude" to 0.0,
                    "longitude" to 0.0,
                    "locationAccuracy" to 0.0,
                    "lightLux" to 120.0,
                    "flashEnabled" to false,
                    "flashAutoMode" to true,
                    "cameraFacing" to CameraLens.BACK.wire,
                    "cameraActive" to false,
                    "audioRecording" to false,
                    "audioDurationSec" to 0L,
                    "lastAudioLevelDb" to -40.0,
                    "pendingTtsMessage" to "",
                    "pendingTtsNonce" to 0L,
                    "pendingCameraSnapshot" to false,
                    "pendingSnapshotNonce" to 0L,
                    "snapshotBase64" to "",
                    "snapshotFacing" to CameraLens.BACK.wire,
                    "snapshotFlashUsed" to false,
                    "snapshotLux" to 0.0,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun claimPairingCode(rawCode: String, childNameOverride: String): Result<String> {
        val code = SecurityUtils.normalizePairingCode(rawCode)
        val docPath = "devices/$code"
        return try {
            val uid = requireUserId()
            require(SecurityUtils.isValidPairingCode(code)) {
                "Masukkan tepat 12 digit kode pairing dari perangkat anak."
            }
            val docRef = db.collection("devices").document(code)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                return Result.failure(
                    IllegalArgumentException("Kode 12 digit tidak ditemukan. Pastikan Mode Anak aktif di perangkat anak.")
                )
            }
            val device = snapshot.toObject(
                PairedDevice::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("Data perangkat tidak dapat dibaca."))

            if (device.paired && device.parentUid.isNotEmpty() && device.parentUid != uid) {
                return Result.failure(
                    IllegalStateException("Kode ini sudah terhubung dengan akun orang tua lain.")
                )
            }

            if (!device.paired || device.parentUid.isEmpty()) {
                val cleanName = childNameOverride.trim().ifBlank { device.childName }.take(40)
                docRef.update(
                    mapOf(
                        "parentUid" to uid,
                        "paired" to true,
                        "childName" to cleanName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            updateUserRoleAndCode(AppRole.PARENT, code)
            addLog(
                deviceCode = code,
                eventType = LogEventType.PAIRING,
                title = "Perangkat Anak Terhubung",
                detail = "Pairing 12 digit (${SecurityUtils.formatPairingCode(code)}) berhasil."
            )
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun unpairDevice(pairingCode: String): Result<Unit> {
        val docPath = "devices/$pairingCode"
        return try {
            requireUserId()
            require(SecurityUtils.isValidPairingCode(pairingCode))
            db.collection("devices").document(pairingCode).update(
                mapOf(
                    "paired" to false,
                    "parentUid" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            updateUserRoleAndCode(AppRole.PARENT, "")
            addLog(
                deviceCode = pairingCode,
                eventType = LogEventType.PAIRING,
                title = "Pairing Diputuskan",
                detail = "Hubungan dengan kode ${SecurityUtils.formatPairingCode(pairingCode)} dihentikan."
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- Parent Remote Control Commands ---

    suspend fun updateParentControl(
        pairingCode: String,
        fields: Map<String, Any>
    ): Result<Unit> {
        val docPath = "devices/$pairingCode"
        return try {
            requireUserId()
            require(SecurityUtils.isValidPairingCode(pairingCode))
            val sanitized = HashMap<String, Any>(fields)
            sanitized["updatedAt"] = FieldValue.serverTimestamp()
            db.collection("devices").document(pairingCode).update(sanitized).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- Child Device Telemetry & Snapshot Reporting ---

    suspend fun updateChildTelemetry(
        pairingCode: String,
        fields: Map<String, Any>
    ): Result<Unit> {
        val docPath = "devices/$pairingCode"
        return try {
            requireUserId()
            require(SecurityUtils.isValidPairingCode(pairingCode))
            val sanitized = HashMap<String, Any>(fields)
            sanitized["updatedAt"] = FieldValue.serverTimestamp()
            db.collection("devices").document(pairingCode).update(sanitized).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- Activity Logs Subcollection (/users/{userId}/logs) ---

    fun observeLogs(userId: String): Flow<List<ActivityLog>> =
        db.collection("users").document(userId).collection("logs")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    ActivityLog::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == userId) {
                    handleFirestoreError(
                        firestoreError ?: error,
                        OperationType.LIST,
                        "users/$userId/logs"
                    )
                }
                throw error
            }

    suspend fun addLog(
        deviceCode: String,
        eventType: LogEventType,
        title: String,
        detail: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated/logs"
        return try {
            val uid = requireUserId()
            val safeCode = if (SecurityUtils.isValidPairingCode(deviceCode)) deviceCode else ""
            val docRef = db.collection("users").document(uid).collection("logs").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "deviceCode" to safeCode,
                "eventType" to eventType.wire,
                "title" to title.trim().take(100).ifBlank { eventType.label },
                "detail" to detail.trim().take(300),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }
}
