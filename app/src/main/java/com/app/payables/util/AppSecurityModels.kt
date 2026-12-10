package com.app.payables.util

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class AppLockMethod(val storageKey: String) {
    None("none"),
    Biometrics("biometrics"),
    Pin("pin"),
    Password("password"),
    Pattern("pattern"),
    ;

    val isCustomCredential: Boolean
        get() = (this == Pin) || (this == Password) || (this == Pattern)

    companion object {
        fun fromStorageKey(key: String?): AppLockMethod =
            entries.firstOrNull { it.storageKey == key } ?: None
    }
}

enum class AppLockTimeout(
    val storageKey: String,
    val delayMs: Long,
) {
    Immediate("immediate", 0L),
    ThirtySeconds("30s", 30_000L),
    OneMinute("1m", 60_000L),
    FiveMinutes("5m", 300_000L),
    ;

    companion object {
        fun fromStorageKey(key: String?): AppLockTimeout =
            entries.firstOrNull { it.storageKey == key } ?: Immediate
    }
}

object SecurityCredentialHasher {
    private const val SALT_BYTES = 16
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"

    private val secureRandom = SecureRandom()

    fun generateSalt(): ByteArray = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)

    /** Returns Pair(hashBase64, saltBase64). */
    fun hashCredential(raw: String, salt: ByteArray = generateSalt()): Pair<String, String> {
        val hash = deriveKey(raw, salt)
        val encoder = Base64.getEncoder()
        return encoder.encodeToString(hash) to encoder.encodeToString(salt)
    }

    fun verifyCredential(raw: String, expectedHashBase64: String, saltBase64: String): Boolean =
        raw.isNotEmpty() &&
            expectedHashBase64.isNotBlank() &&
            saltBase64.isNotBlank() &&
            runCatching {
                val decoder = Base64.getDecoder()
                val expectedHash = decoder.decode(expectedHashBase64)
                val salt = decoder.decode(saltBase64)
                val actualHash = deriveKey(raw, salt)
                MessageDigest.isEqual(expectedHash, actualHash)
            }.getOrDefault(defaultValue = false)

    private fun deriveKey(raw: String, salt: ByteArray): ByteArray {
        val chars = raw.toCharArray()
        val spec = PBEKeySpec(chars, salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    fun isValidPin(pin: String): Boolean =
        (pin.length in (4..8)) && pin.all(Char::isDigit)

    fun isValidPassword(password: String): Boolean =
        (password.length in (4..64)) && password.isNotBlank()

    fun isValidPattern(nodes: List<Int>): Boolean =
        (nodes.size in (4..9)) &&
            nodes.all { it in (0..8) } &&
            (nodes.distinct().size == nodes.size)

    fun serializePattern(nodes: List<Int>): String = nodes.joinToString("-")

    /**
     * Expands a drag segment on a 3x3 pattern grid (indices 0..8), automatically inserting any
     * unvisited intermediate collinear dot (for example, 0 -> 2 includes 1; 0 -> 8 includes 4).
     */
    fun expandPatternSegment(from: Int, to: Int, visited: Set<Int>): List<Int> {
        if ((from !in (0..8)) || (to !in (0..8)) || (from == to)) return emptyList()
        val fromRow = from / 3
        val fromCol = from % 3
        val toRow = to / 3
        val toCol = to % 3
        val result = ArrayList<Int>(2)
        if ((((fromRow + toRow) % 2) == 0) && (((fromCol + toCol) % 2) == 0)) {
            val midRow = (fromRow + toRow) / 2
            val midCol = (fromCol + toCol) / 2
            val mid = (midRow * 3) + midCol
            if ((mid != from) && (mid != to) && (mid !in visited)) {
                result.add(mid)
            }
        }
        if (to !in visited) {
            result.add(to)
        }
        return result
    }
}
