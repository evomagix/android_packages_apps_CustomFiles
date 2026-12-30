/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.vault

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.Environment
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.customos.files.data.FileEngine
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

data class VaultEntry(
    val id: String,
    val originalName: String,
    val originalDir: String,
    val sizeBytes: Long,
    val addedAt: Long,
)

/**
 * Hardware-backed AES-256-GCM Private Vault stored in app-private filesDir/vault/.
 * Uses Android Keystore AES-256-GCM key with random 12-byte IV per encrypted blob.
 */
object PrivateVault {

    private const val KEY_ALIAS = "CustomFilesVaultAes256Key"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LEN = 12
    private const val TAG_BITS = 128

    private fun vaultDir(context: Context): File = File(context.filesDir, "vault").apply { mkdirs() }
    private fun indexFile(context: Context): File = File(vaultDir(context), "index.enc")
    private fun blobFile(context: Context, id: String): File = File(vaultDir(context), "$id.enc")

    fun authenticate(
        context: Context,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        val prompt = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(
            CancellationSignal(),
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            }
        )
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return gen.generateKey()
    }

    private fun encryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val enc = cipher.doFinal(plain)
        return ByteArray(iv.size + enc.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(enc, 0, this, iv.size, enc.size)
        }
    }

    private fun decryptBytes(blob: ByteArray): ByteArray {
        require(blob.size > IV_LEN) { "Corrupt vault blob" }
        val iv = blob.copyOfRange(0, IV_LEN)
        val body = blob.copyOfRange(IV_LEN, blob.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(body)
    }

    fun listEntries(context: Context): List<VaultEntry> {
        val idx = indexFile(context)
        if (!idx.exists()) return emptyList()
        return runCatching {
            val plain = String(decryptBytes(idx.readBytes()), Charsets.UTF_8)
            val arr = JSONArray(plain)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        VaultEntry(
                            id = o.getString("id"),
                            originalName = o.getString("name"),
                            originalDir = o.optString("dir", ""),
                            sizeBytes = o.optLong("size", 0L),
                            addedAt = o.optLong("added", 0L),
                        )
                    )
                }
            }.sortedByDescending { it.addedAt }
        }.getOrDefault(emptyList())
    }

    private fun saveEntries(context: Context, entries: List<VaultEntry>) {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("name", e.originalName)
                    put("dir", e.originalDir)
                    put("size", e.sizeBytes)
                    put("added", e.addedAt)
                }
            )
        }
        indexFile(context).writeBytes(encryptBytes(arr.toString().toByteArray(Charsets.UTF_8)))
    }

    fun lockFile(context: Context, source: File, deleteOriginal: Boolean): VaultEntry {
        require(source.exists() && source.isFile) { "Source must be an existing file" }
        val id = UUID.randomUUID().toString()
        val dest = blobFile(context, id)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv

        FileOutputStream(dest).use { fos ->
            fos.write(iv)
            FileInputStream(source).use { fis ->
                val buf = ByteArray(65536)
                while (true) {
                    val n = fis.read(buf)
                    if (n <= 0) break
                    val out = cipher.update(buf, 0, n)
                    if (out != null && out.isNotEmpty()) fos.write(out)
                }
                val fin = cipher.doFinal()
                if (fin != null && fin.isNotEmpty()) fos.write(fin)
            }
        }

        val entry = VaultEntry(
            id = id,
            originalName = source.name,
            originalDir = source.parent ?: "",
            sizeBytes = source.length(),
            addedAt = System.currentTimeMillis(),
        )
        saveEntries(context, listEntries(context) + entry)
        if (deleteOriginal) {
            source.delete()
        }
        return entry
    }

    fun decryptToFile(context: Context, entry: VaultEntry, target: File): File {
        val src = blobFile(context, entry.id)
        target.parentFile?.mkdirs()
        FileInputStream(src).use { fis ->
            val iv = ByteArray(IV_LEN)
            require(fis.read(iv) == IV_LEN) { "Invalid IV" }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
            FileOutputStream(target).use { fos ->
                val buf = ByteArray(65536)
                while (true) {
                    val n = fis.read(buf)
                    if (n <= 0) break
                    val out = cipher.update(buf, 0, n)
                    if (out != null && out.isNotEmpty()) fos.write(out)
                }
                val fin = cipher.doFinal()
                if (fin != null && fin.isNotEmpty()) fos.write(fin)
            }
        }
        return target
    }

    fun restoreEntry(context: Context, entry: VaultEntry, removeFromVault: Boolean): File {
        val dir = File(entry.originalDir).takeIf { entry.originalDir.isNotBlank() && it.exists() }
            ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val out = FileEngine.uniqueTarget(dir, entry.originalName)
        decryptToFile(context, entry, out)
        if (removeFromVault) {
            deleteEntry(context, entry)
        }
        return out
    }

    fun deleteEntry(context: Context, entry: VaultEntry) {
        blobFile(context, entry.id).delete()
        saveEntries(context, listEntries(context).filter { it.id != entry.id })
    }
}
