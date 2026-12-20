package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.localAuthStore: DataStore<Preferences> by preferencesDataStore(
    name = "jagaanak_accounts"
)

data class LocalAccount(
    val username: String,
    val displayName: String,
    val passwordHash: String,
    val passwordSalt: String,
    val role: AppRole = AppRole.UNSET,
    val activeChildCode: String = ""
) {
    fun toUserProfile(uid: String = "local:$username"): UserProfile = UserProfile(
        id = uid,
        userId = uid,
        username = username,
        displayName = displayName,
        passwordHash = passwordHash,
        passwordSalt = passwordSalt,
        role = role.wire,
        activeChildCode = activeChildCode
    )
}

class LocalAccountRepository(private val context: Context) {

    private object Keys {
        val ACCOUNTS_JSON = stringPreferencesKey("accounts_json")
        val CURRENT_USERNAME = stringPreferencesKey("current_username")
    }

    val accountsFlow: Flow<List<LocalAccount>> = context.localAuthStore.data.map { prefs ->
        decodeAccounts(prefs[Keys.ACCOUNTS_JSON].orEmpty())
    }

    val currentUsernameFlow: Flow<String?> = context.localAuthStore.data.map { prefs ->
        prefs[Keys.CURRENT_USERNAME]?.takeIf { it.isNotBlank() }
    }

    suspend fun register(
        rawUsername: String,
        displayName: String,
        password: String
    ): Result<LocalAccount> {
        val username = SecurityUtils.normalizeUsername(rawUsername)
        if (!SecurityUtils.isValidUsername(username)) {
            return Result.failure(
                IllegalArgumentException("Username harus 3–32 karakter (huruf kecil, angka, titik, atau _).")
            )
        }
        val cleanName = displayName.trim().take(60)
        if (cleanName.isEmpty()) {
            return Result.failure(IllegalArgumentException("Nama lengkap wajib diisi."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Password minimal 6 karakter."))
        }

        var outcome: Result<LocalAccount> = Result.failure(IllegalStateException("Gagal menyimpan akun."))
        context.localAuthStore.edit { prefs ->
            val list = decodeAccounts(prefs[Keys.ACCOUNTS_JSON].orEmpty()).toMutableList()
            if (list.any { it.username == username }) {
                outcome = Result.failure(
                    IllegalArgumentException("Username \"$username\" sudah terdaftar. Silakan masuk atau pilih username lain.")
                )
                return@edit
            }
            val hashed = SecurityUtils.hashPassword(password)
            val created = LocalAccount(
                username = username,
                displayName = cleanName,
                passwordHash = hashed.hashBase64,
                passwordSalt = hashed.saltBase64,
                role = AppRole.UNSET,
                activeChildCode = ""
            )
            list.add(created)
            prefs[Keys.ACCOUNTS_JSON] = encodeAccounts(list)
            prefs[Keys.CURRENT_USERNAME] = username
            outcome = Result.success(created)
        }
        return outcome
    }

    suspend fun login(rawUsername: String, password: String): Result<LocalAccount> {
        val username = SecurityUtils.normalizeUsername(rawUsername)
        if (username.isEmpty() || password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Username dan password wajib diisi."))
        }
        var outcome: Result<LocalAccount> = Result.failure(
            IllegalArgumentException("Akun belum terdaftar. Silakan daftar terlebih dahulu.")
        )
        context.localAuthStore.edit { prefs ->
            val list = decodeAccounts(prefs[Keys.ACCOUNTS_JSON].orEmpty())
            val found = list.firstOrNull { it.username == username }
            if (found == null) {
                outcome = Result.failure(
                    IllegalArgumentException("Username \"$username\" belum terdaftar. Klik \"Daftar dulu\".")
                )
                return@edit
            }
            val ok = SecurityUtils.verifyPassword(password, found.passwordHash, found.passwordSalt)
            if (!ok) {
                outcome = Result.failure(IllegalArgumentException("Password salah. Silakan coba lagi."))
                return@edit
            }
            prefs[Keys.CURRENT_USERNAME] = username
            outcome = Result.success(found)
        }
        return outcome
    }

    suspend fun updateRoleAndCode(username: String, role: AppRole, code: String) {
        context.localAuthStore.edit { prefs ->
            val list = decodeAccounts(prefs[Keys.ACCOUNTS_JSON].orEmpty()).map { acc ->
                if (acc.username == username) acc.copy(role = role, activeChildCode = code) else acc
            }
            prefs[Keys.ACCOUNTS_JSON] = encodeAccounts(list)
        }
    }

    suspend fun logout() {
        context.localAuthStore.edit { prefs ->
            prefs.remove(Keys.CURRENT_USERNAME)
        }
    }

    private fun decodeAccounts(raw: String): List<LocalAccount> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val u = obj.optString("username", "")
                    val h = obj.optString("passwordHash", "")
                    val s = obj.optString("passwordSalt", "")
                    if (u.isNotBlank() && h.isNotBlank() && s.isNotBlank()) {
                        add(
                            LocalAccount(
                                username = u,
                                displayName = obj.optString("displayName", u),
                                passwordHash = h,
                                passwordSalt = s,
                                role = AppRole.fromWire(obj.optString("role")),
                                activeChildCode = obj.optString("activeChildCode", "")
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeAccounts(list: List<LocalAccount>): String {
        val arr = JSONArray()
        list.forEach { acc ->
            arr.put(
                JSONObject().apply {
                    put("username", acc.username)
                    put("displayName", acc.displayName)
                    put("passwordHash", acc.passwordHash)
                    put("passwordSalt", acc.passwordSalt)
                    put("role", acc.role.wire)
                    put("activeChildCode", acc.activeChildCode)
                }
            )
        }
        return arr.toString()
    }
}
