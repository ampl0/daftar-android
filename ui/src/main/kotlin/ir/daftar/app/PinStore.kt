package ir.daftar.app

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * A local PIN, stored only as a salted SHA-256 hash. It guards the UI, not the
 * database: the database itself is encrypted with a key held in the Android
 * Keystore, so a wrong PIN can never decrypt anything.
 */
object PinStore {

    fun hash(pin: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return salt.toHex() + ":" + digest(salt, pin).toHex()
    }

    fun verify(pin: String, stored: String?): Boolean {
        if (stored.isNullOrBlank()) return false
        val parts = stored.split(":")
        if (parts.size != 2) return false
        val salt = parts[0].hexToBytes() ?: return false
        return digest(salt, pin).toHex() == parts[1]
    }

    private fun digest(salt: ByteArray, pin: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(pin.toByteArray())
        repeat(20_000) { md.update(md.digest()) }
        return md.digest()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray? {
        if (length % 2 != 0) return null
        return runCatching {
            ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }.getOrNull()
    }
}
