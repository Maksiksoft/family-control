package ru.family.control.core.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SecureStorage @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs = context.getSharedPreferences("secure_control_v1", Context.MODE_PRIVATE)
    private val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun getOrCreateDatabasePassphrase(): ByteArray {
        val existing = prefs.getString(PREF_DB_PASSPHRASE, null)
        if (existing != null) {
            val envelope = Base64.decode(existing, Base64.NO_WRAP)
            val iv = envelope.copyOfRange(0, 12)
            val encrypted = envelope.copyOfRange(12, envelope.size)
            val cipher = Cipher.getInstance(AES_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            return cipher.doFinal(encrypted)
        }

        val passphrase = ByteArray(32).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(passphrase)
        val envelope = iv + encrypted
        prefs.edit().putString(PREF_DB_PASSPHRASE, Base64.encodeToString(envelope, Base64.NO_WRAP)).commit()
        return passphrase
    }

    fun putEncrypted(key: String, plaintext: String) {
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val envelope = cipher.iv + encrypted
        prefs.edit().putString(key, Base64.encodeToString(envelope, Base64.NO_WRAP)).commit()
    }

    fun getEncrypted(key: String): String? {
        val encoded = prefs.getString(key, null) ?: return null
        val envelope = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, envelope.copyOfRange(0, 12)))
        val decrypted = cipher.doFinal(envelope.copyOfRange(12, envelope.size))
        return String(decrypted, Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_ALIAS = "family_control_master_key"
        private const val PREF_DB_PASSPHRASE = "encrypted_db_passphrase"
    }
}
