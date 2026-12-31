package com.example.walkrun.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The user's own Gemini key. It is encrypted with a key that never leaves the secure storage of the phone, and it is kept in
 * the folder that Android and the Drive backup of the app do not copy. A new phone needs the key to be entered again.
 */
object GeminiKey {
    /** [paid]: the user said that the project of the key has billing. Then Google does not use what is sent to improve its products. */
    data class Saved(val key: String, val paid: Boolean)

    interface Vault {
        fun seal(plain: ByteArray): ByteArray
        fun open(sealed: ByteArray): ByteArray
    }

    /** Replaced in tests, where there is no secure storage. */
    internal var vault: Vault = Keystore

    private fun file(context: Context) = File(context.noBackupFilesDir, "gemini.key")

    /** False = this phone could not encrypt it, and then it is not saved at all. */
    fun save(context: Context, saved: Saved): Boolean =
        runCatching { file(context).writeBytes(vault.seal("${if (saved.paid) "1" else "0"}${saved.key}".toByteArray())) }.isSuccess

    fun load(context: Context): Saved? = runCatching {
        val f = file(context)
        if (!f.exists()) return null
        val s = vault.open(f.readBytes()).decodeToString()
        Saved(s.drop(1), s[0] == '1').takeIf { it.key.isNotEmpty() }
    }.getOrNull()

    fun clear(context: Context) {
        file(context).delete()
    }

    private object Keystore : Vault {
        private const val STORE = "AndroidKeyStore"
        private const val ALIAS = "gemini_key"
        private const val MODE = "AES/GCM/NoPadding"
        private const val IV = 12

        private fun key(): SecretKey {
            (KeyStore.getInstance(STORE).apply { load(null) }.getKey(ALIAS, null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
                init(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
                )
            }.generateKey()
        }

        override fun seal(plain: ByteArray): ByteArray {
            val c = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, key()) }
            return c.iv + c.doFinal(plain)
        }

        override fun open(sealed: ByteArray): ByteArray =
            Cipher.getInstance(MODE).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, IV)) }.doFinal(sealed, IV, sealed.size - IV)
    }
}
