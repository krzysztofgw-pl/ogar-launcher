package com.kgwlabs.ogar.claude

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val CIPHER = "AES/GCM/NoPadding"
private const val IV_BYTES = 12
private const val TAG_BITS = 128
private const val ALIAS = "claude-api-key"

/** Keeps the API key in a file that can be read only with a [secret] from this phone's Android Keystore. */
class KeyVault(file: File, private val secret: () -> SecretKey = ::keystoreSecret) {
    private val file = AtomicFile(file)

    /** Null also when the saved key can no longer be decrypted. The user then has to enter it again. */
    fun read(): String? = try {
        val saved = file.readFully()
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(TAG_BITS, saved, 0, IV_BYTES))
        cipher.doFinal(saved, IV_BYTES, saved.size - IV_BYTES).decodeToString()
    } catch (_: FileNotFoundException) {
        null
    } catch (e: IOException) {
        unreadable(e)
    } catch (e: GeneralSecurityException) {
        unreadable(e)
    } catch (e: IllegalArgumentException) {
        unreadable(e)
    }

    private fun unreadable(e: Exception): String? {
        Log.w("Ogar", "Cannot read the saved API key", e)
        return null
    }

    @Throws(IOException::class, GeneralSecurityException::class)
    fun write(key: String) {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        val encrypted = cipher.iv + cipher.doFinal(key.encodeToByteArray())
        val stream = file.startWrite()
        try {
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (e: IOException) {
            file.failWrite(stream)
            throw e
        }
    }

    fun delete() = file.delete()
}

private fun keystoreSecret(): SecretKey {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    generator.init(
        KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build(),
    )
    return generator.generateKey()
}
