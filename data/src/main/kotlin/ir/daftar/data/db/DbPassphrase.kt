package ir.daftar.data.db

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The SQLCipher passphrase is random per install and wrapped by an Android
 * Keystore key that never leaves the device. Nothing is ever sent anywhere.
 */
object DbPassphrase {

    private const val TAG = "DbPassphrase"
    private const val PREFS = "daftar_secure"
    private const val KEY_WRAPPED = "db_passphrase_wrapped"
    private const val KEY_IV = "db_passphrase_iv"
    private const val KEY_ALIAS = "daftar-db-wrap"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"

    /** True when the passphrase is hardware-backed; false when the keystore was unavailable. */
    @Volatile
    var hardwareBacked: Boolean = false
        private set

    fun getOrCreate(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_WRAPPED, null)
        val ivStored = prefs.getString(KEY_IV, null)

        if (stored != null && ivStored != null) {
            // Fallback installs (Keystore unavailable) store the raw key with an empty
            // IV. The old code treated that as a wrapped key, failed to unwrap it on the
            // next launch, and threw — making the app permanently unusable after first run.
            if (ivStored.isEmpty()) {
                hardwareBacked = false
                return runCatching { Base64.getDecoder().decode(stored) }
                    .getOrElse { throw IllegalStateException("stored database key is corrupted") }
            }
            val unwrapped = runCatching {
                unwrap(
                    Base64.getDecoder().decode(stored),
                    Base64.getDecoder().decode(ivStored),
                )
            }.getOrNull()
            if (unwrapped != null) {
                hardwareBacked = true
                return unwrapped
            }
            // Keystore entry was lost (device reset / key invalidated): a fresh database
            // key would make the old file unreadable, so surface it instead of silently
            // creating an empty ledger.
            throw IllegalStateException("encrypted database key is no longer available")
        }

        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val wrapped = runCatching { wrap(fresh) }.getOrNull()
        if (wrapped != null) {
            prefs.edit()
                .putString(KEY_WRAPPED, Base64.getEncoder().encodeToString(wrapped.first))
                .putString(KEY_IV, Base64.getEncoder().encodeToString(wrapped.second))
                .apply()
            hardwareBacked = true
        } else {
            hardwareBacked = false
            Log.w(TAG, "Keystore unavailable; falling back to a file-stored key")
            prefs.edit()
                .putString(KEY_WRAPPED, Base64.getEncoder().encodeToString(fresh))
                .putString(KEY_IV, "")
                .apply()
        }
        return fresh
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun secretKey(): SecretKey {
        val store = keyStore()
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun wrap(plain: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return cipher.doFinal(plain) to cipher.iv
    }

    private fun unwrap(payload: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(payload)
    }
}
