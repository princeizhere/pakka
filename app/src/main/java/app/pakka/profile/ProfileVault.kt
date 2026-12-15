package app.pakka.profile

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import app.pakka.core.slip.Profile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The user's name and account number, encrypted on the phone.
 *
 * AES-256-GCM with a key that lives in the Android Keystore (hardware-backed where the phone has
 * it) and only works for 60 s after the user proves it's them with a fingerprint, face or screen
 * lock. The ciphertext sits in app-private storage, which is excluded from backups. For two fields,
 * this gives the same protection as an encrypted database with far less code.
 */
class ProfileVault(private val context: Context) {

    class NeedsAuth : Exception("Unlock needed")

    private val file get() = File(context.filesDir, "profile.bin")

    fun exists() = file.exists()

    /** A key that needs user authentication can only be created when the phone has a screen lock. */
    fun deviceSecure(): Boolean = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    /** Throws [NeedsAuth] if the user hasn't authenticated in the last minute. */
    fun save(p: Profile) {
        val cipher = Cipher.getInstance(TRANSFORM)
        try {
            cipher.init(Cipher.ENCRYPT_MODE, key())
        } catch (e: UserNotAuthenticatedException) { throw NeedsAuth() }
        val plain = "${p.name}\n${p.account}".toByteArray(Charsets.UTF_8)
        val ct = cipher.doFinal(plain)
        plain.fill(0)
        file.writeBytes(byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + ct)
    }

    /** Throws [NeedsAuth] if the user hasn't authenticated in the last minute. */
    fun load(): Profile? {
        if (!exists()) return null
        val bytes = file.readBytes()
        val ivLen = bytes[0].toInt()
        val iv = bytes.copyOfRange(1, 1 + ivLen)
        val cipher = Cipher.getInstance(TRANSFORM)
        try {
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        } catch (e: UserNotAuthenticatedException) { throw NeedsAuth() }
        val parts = cipher.doFinal(bytes, 1 + ivLen, bytes.size - 1 - ivLen).toString(Charsets.UTF_8).split('\n', limit = 2)
        return if (parts.size == 2) Profile(parts[0], parts[1]) else null
    }

    fun delete() {
        file.delete()
        runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(ALIAS) }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(AUTH_SECONDS, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                } else {
                    @Suppress("DEPRECATION") setUserAuthenticationValidityDurationSeconds(AUTH_SECONDS)
                }
            }
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "pakka.profile.v1"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val AUTH_SECONDS = 60
    }
}
