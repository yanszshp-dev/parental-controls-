package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.jagaAnakDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "jagaanak_prefs"
)

data class LocalAppPrefs(
    val lastPairingCode: String = "",
    val childDeviceName: String = "Perangkat Anak",
    val localUsageDate: String = "",
    val localUsageMinutes: Int = 0,
    val lastSpokenNonce: Long = 0L,
    val lastSnapshotNonce: Long = 0L,
    val lastPreferredRole: AppRole = AppRole.UNSET
)

class LocalPreferencesRepository(private val context: Context) {

    private object Keys {
        val LAST_PAIRING_CODE = stringPreferencesKey("last_pairing_code")
        val CHILD_DEVICE_NAME = stringPreferencesKey("child_device_name")
        val LOCAL_USAGE_DATE = stringPreferencesKey("local_usage_date")
        val LOCAL_USAGE_MINUTES = intPreferencesKey("local_usage_minutes")
        val LAST_SPOKEN_NONCE = stringPreferencesKey("last_spoken_nonce")
        val LAST_SNAPSHOT_NONCE = stringPreferencesKey("last_snapshot_nonce")
        val LAST_PREFERRED_ROLE = stringPreferencesKey("last_preferred_role")
    }

    val prefsFlow: Flow<LocalAppPrefs> = context.jagaAnakDataStore.data.map { prefs ->
        val today = currentDayKey()
        val storedDay = prefs[Keys.LOCAL_USAGE_DATE] ?: ""
        LocalAppPrefs(
            lastPairingCode = prefs[Keys.LAST_PAIRING_CODE] ?: "",
            childDeviceName = prefs[Keys.CHILD_DEVICE_NAME] ?: "Perangkat Anak",
            localUsageDate = today,
            localUsageMinutes = if (storedDay == today) prefs[Keys.LOCAL_USAGE_MINUTES] ?: 0 else 0,
            lastSpokenNonce = prefs[Keys.LAST_SPOKEN_NONCE]?.toLongOrNull() ?: 0L,
            lastSnapshotNonce = prefs[Keys.LAST_SNAPSHOT_NONCE]?.toLongOrNull() ?: 0L,
            lastPreferredRole = AppRole.fromWire(prefs[Keys.LAST_PREFERRED_ROLE])
        )
    }

    suspend fun savePairingCode(code: String) {
        context.jagaAnakDataStore.edit { it[Keys.LAST_PAIRING_CODE] = code }
    }

    suspend fun saveChildDeviceName(name: String) {
        context.jagaAnakDataStore.edit { it[Keys.CHILD_DEVICE_NAME] = name.take(40) }
    }

    suspend fun saveLastRole(role: AppRole) {
        context.jagaAnakDataStore.edit { it[Keys.LAST_PREFERRED_ROLE] = role.wire }
    }

    suspend fun incrementLocalUsageMinute(): Int {
        var result = 0
        val today = currentDayKey()
        context.jagaAnakDataStore.edit { prefs ->
            val current = if (prefs[Keys.LOCAL_USAGE_DATE] == today) {
                prefs[Keys.LOCAL_USAGE_MINUTES] ?: 0
            } else 0
            result = (current + 1).coerceAtMost(1440)
            prefs[Keys.LOCAL_USAGE_DATE] = today
            prefs[Keys.LOCAL_USAGE_MINUTES] = result
        }
        return result
    }

    suspend fun markTtsSpoken(nonce: Long) {
        context.jagaAnakDataStore.edit { it[Keys.LAST_SPOKEN_NONCE] = nonce.toString() }
    }

    suspend fun markSnapshotCaptured(nonce: Long) {
        context.jagaAnakDataStore.edit { it[Keys.LAST_SNAPSHOT_NONCE] = nonce.toString() }
    }

    private fun currentDayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
