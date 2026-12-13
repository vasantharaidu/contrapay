package com.example.data

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Cryptographic & identity verification helper for the ContraPay Admin Portal.
 *
 * Security design:
 * - Zero hardcoded passwords or PINs anywhere in source code.
 * - Requires a Firebase-authenticated Google account matching ADMIN_EMAIL
 *   (independently enforced server-side in Firestore rules via email + email_verified).
 * - Admin passcode is salted with 128 bits of CSPRNG entropy and hashed using iterated SHA-256,
 *   stored in Firestore `/adminConfig/primary`, and compared in constant time.
 */
object AdminAuthHelper {
    const val ADMIN_EMAIL: String = "vasantharaidu@gmail.com"
    const val MIN_PASSCODE_LENGTH: Int = 6
    private const val HASH_ITERATIONS: Int = 10_000

    fun isAdminEmail(email: String?): Boolean {
        val normalized = email?.trim()?.lowercase() ?: return false
        return normalized == ADMIN_EMAIL
    }

    fun generateSaltHex(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hashPasscode(saltHex: String, passcode: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var current = "$saltHex:$passcode".toByteArray(Charsets.UTF_8)
        repeat(HASH_ITERATIONS) {
            digest.reset()
            current = digest.digest(current)
        }
        return current.joinToString("") { "%02x".format(it) }
    }

    fun verifyPasscode(saltHex: String, expectedHashHex: String, candidatePasscode: String): Boolean {
        if (saltHex.length !in 16..64 || expectedHashHex.length != 64) return false
        val computed = hashPasscode(saltHex, candidatePasscode)
        return MessageDigest.isEqual(
            computed.lowercase().toByteArray(Charsets.US_ASCII),
            expectedHashHex.lowercase().toByteArray(Charsets.US_ASCII)
        )
    }
}
