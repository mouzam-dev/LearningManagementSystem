package com.mujassir.daura.core.data.family

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** Keeps the key that lets this device into the family: a parent's `p_…` or a child's device's `d_…`. */
interface KeyVault {
    /** null: there is none, or it can no longer be read, as after a backup is put on another phone. */
    fun read(): String?
    fun write(key: String)
    fun delete()
}

/**
 * The key, encrypted with one that never leaves the phone's secure hardware. No unlock is asked for: the sync also runs
 * in the background. The file is left out of backups (`data_extraction_rules.xml`).
 */
@Singleton
class DeviceKeyVault @Inject constructor(@ApplicationContext private val context: Context) : KeyVault {
    private val file by lazy { context.getSharedPreferences("family-key", Context.MODE_PRIVATE) }

    override fun read(): String? {
        val kept = file.getString(ENTRY, null) ?: return null
        return runCatching {
            val bytes = Base64.decode(kept, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, secret(make = false)!!, GCMParameterSpec(128, bytes, 0, NONCE))
            cipher.doFinal(bytes, NONCE, bytes.size - NONCE).decodeToString()
        }.onFailure { Log.w("Daura", "The family key could not be read", it) }.getOrNull()
    }

    override fun write(key: String) {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, secret(make = true)!!)
        file.edit(commit = true) { putString(ENTRY, Base64.encodeToString(cipher.iv + cipher.doFinal(key.encodeToByteArray()), Base64.NO_WRAP)) }
    }

    override fun delete() {
        file.edit(commit = true) { remove(ENTRY) }
        runCatching { store().deleteEntry(ALIAS) }
    }

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun secret(make: Boolean): SecretKey? {
        (store().getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!make) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }

    private companion object {
        const val ENTRY = "key"
        const val ALIAS = "daura-family"
        const val CIPHER = "AES/GCM/NoPadding"
        const val NONCE = 12
    }
}
