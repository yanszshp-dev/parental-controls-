package com.example.data

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class HashedPassword(
    val hashBase64: String,
    val saltBase64: String
)

object SecurityUtils {
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private val secureRandom = SecureRandom()

    fun hashPassword(password: String): HashedPassword {
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val derived = pbkdf2(password.toCharArray(), salt)
        return HashedPassword(
            hashBase64 = Base64.encodeToString(derived, Base64.NO_WRAP),
            saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        )
    }

    fun verifyPassword(password: String, expectedHashBase64: String, saltBase64: String): Boolean {
        return try {
            val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
            val expected = Base64.decode(expectedHashBase64, Base64.NO_WRAP)
            val candidate = pbkdf2(password.toCharArray(), salt)
            MessageDigest.isEqual(candidate, expected)
        } catch (_: Exception) {
            false
        }
    }

    private fun pbkdf2(chars: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(chars, salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun generate12DigitPairingCode(): String {
        val sb = StringBuilder(12)
        repeat(12) {
            sb.append(secureRandom.nextInt(10))
        }
        return sb.toString()
    }

    fun normalizePairingCode(input: String): String =
        input.filter { it.isDigit() }.take(12)

    fun formatPairingCode(code: String): String {
        val digits = normalizePairingCode(code)
        return digits.chunked(4).joinToString(" - ")
    }

    fun isValidPairingCode(code: String): Boolean =
        code.length == 12 && code.all { it.isDigit() }

    fun normalizeUsername(raw: String): String =
        raw.trim().lowercase().replace(Regex("[^a-z0-9_.]"), "")

    fun isValidUsername(username: String): Boolean =
        username.length in 3..32 && username.matches(Regex("^[a-z0-9_.]+$"))
}
