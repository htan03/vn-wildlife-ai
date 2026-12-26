package org.vnwildlife.vn_wildlife_frontend

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class AuthSessionStorage(context: Context) {
    // File mã hóa không đi vào bản sao lưu Android. Khóa nằm trong Android Keystore.
    private val file = AtomicFile(File(context.noBackupFilesDir, "wildlife_auth_session"))
    private val alias = "vn_wildlife.auth_session.v1"

    fun read(): String? {
        val bytes = try {
            file.readFully()
        } catch (_: java.io.FileNotFoundException) {
            return null
        }
        if (bytes.size < 29 || bytes[0] != 1.toByte()) {
            clear()
            return null
        }
        val key = keyStore().getKey(alias, null) as? SecretKey
        if (key == null) {
            clear()
            return null
        }
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 1, 12))
            cipher.doFinal(bytes, 13, bytes.size - 13).toString(Charsets.UTF_8)
        } catch (_: java.security.GeneralSecurityException) {
            clear()
            null
        }
    }

    fun write(value: String) {
        val key = keyStore().getKey(alias, null) as? SecretKey ?: createKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == 12)
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val stream = file.startWrite()
        try {
            stream.write(byteArrayOf(1))
            stream.write(cipher.iv)
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    fun clear() = file.delete()

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun createKey(): SecretKey = KeyGenerator.getInstance(
        KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
    ).run {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        generateKey()
    }
}
