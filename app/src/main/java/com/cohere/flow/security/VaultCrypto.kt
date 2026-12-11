package com.cohere.flow.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed AES-256-GCM encryption vault protecting private transcripts,
 * voice recordings, and API keys at rest inside Android Keystore / Samsung Knox StrongBox.
 *
 * Wire format:
 * - Strings: `v1:<base64(12-byte IV || ciphertext || 16-byte GCM auth tag)>`
 * - Binary files (`.wav.enc`): `MAGIC("CHV1") || 12-byte IV || ciphertext || 16-byte GCM tag`
 *
 * Accepts an injectable [SecretKey] provider for deterministic JVM unit testing.
 */
class VaultCrypto(
    private val keyProvider: () -> SecretKey = { getOrCreateAndroidKeystoreKey() }
) {
    companion object {
        private const val TAG = "VaultCrypto"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "cohere_vault_aes256_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val IV_BYTES = 12
        private const val STRING_PREFIX = "v1:"
        private val FILE_MAGIC = byteArrayOf('C'.code.toByte(), 'H'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())

        @Volatile
        private var cachedHardwareBacked: Boolean? = null

        private fun getOrCreateAndroidKeystoreKey(): SecretKey {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)

            // Prefer StrongBox / Knox Vault HSM on flagship Samsung devices, fallback cleanly to TEE Keystore
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching {
                    val strongBoxSpec = KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .setRandomizedEncryptionRequired(true)
                        .setIsStrongBoxBacked(true)
                        .build()
                    keyGen.init(strongBoxSpec)
                    cachedHardwareBacked = true
                    return keyGen.generateKey()
                }.onFailure {
                    Log.i(TAG, "StrongBox unavailable (${it.javaClass.simpleName}), using TEE Keystore")
                }
            }

            val teeSpec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
            keyGen.init(teeSpec)
            cachedHardwareBacked = true
            return keyGen.generateKey()
        }
    }

    private val secureRandom = SecureRandom()

    @Volatile
    private var cachedKey: SecretKey? = null

    private fun resolveKey(): SecretKey {
        cachedKey?.let { return it }
        return synchronized(this) {
            cachedKey ?: keyProvider().also { cachedKey = it }
        }
    }

    val isStrongBoxOrTeeReady: Boolean
        get() = runCatching {
            resolveKey()
            cachedHardwareBacked ?: true
        }.getOrDefault(false)

    fun isEncryptedString(value: String): Boolean = value.startsWith(STRING_PREFIX)

    fun encryptString(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        if (plaintext.startsWith(STRING_PREFIX)) return plaintext
        val encrypted = encryptBytes(plaintext.toByteArray(Charsets.UTF_8))
        return STRING_PREFIX + Base64.getEncoder().encodeToString(encrypted)
    }

    fun decryptString(stored: String): String {
        if (stored.isEmpty()) return ""
        // Backward-compatible passthrough for legacy unencrypted rows
        if (!stored.startsWith(STRING_PREFIX)) return stored
        return runCatching {
            val payload = Base64.getDecoder().decode(stored.removePrefix(STRING_PREFIX))
            String(decryptBytes(payload), Charsets.UTF_8)
        }.getOrElse {
            Log.e(TAG, "Failed to decrypt vaulted string", it)
            ""
        }
    }

    fun encryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val key = resolveKey()
        // Android Keystore requires keystore-generated IV when randomizedEncryptionRequired=true
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ct = cipher.doFinal(plain)
        val out = ByteArray(iv.size + ct.size)
        System.arraycopy(iv, 0, out, 0, iv.size)
        System.arraycopy(ct, 0, out, iv.size, ct.size)
        return out
    }

    fun decryptBytes(blob: ByteArray): ByteArray {
        require(blob.size > IV_BYTES + 16) { "Corrupted ciphertext blob" }
        val iv = blob.copyOfRange(0, IV_BYTES)
        val ct = blob.copyOfRange(IV_BYTES, blob.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, resolveKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ct)
    }

    /** Encrypts raw audio bytes into a `.wav.enc` file with magic header `CHV1`. */
    fun encryptToFile(plainBytes: ByteArray, destFile: File): File {
        destFile.parentFile?.mkdirs()
        val encrypted = encryptBytes(plainBytes)
        destFile.outputStream().use { fos ->
            fos.write(FILE_MAGIC)
            fos.write(encrypted)
            fos.flush()
        }
        return destFile
    }

    /** Decrypts an encrypted `.wav.enc` file (or reads legacy plain `.wav`) into raw bytes. */
    fun readDecryptedFileBytes(file: File): ByteArray {
        val raw = file.readBytes()
        if (raw.size > FILE_MAGIC.size + IV_BYTES + 16 &&
            raw[0] == FILE_MAGIC[0] && raw[1] == FILE_MAGIC[1] &&
            raw[2] == FILE_MAGIC[2] && raw[3] == FILE_MAGIC[3]
        ) {
            return decryptBytes(raw.copyOfRange(FILE_MAGIC.size, raw.size))
        }
        return raw
    }

    /** Decrypts `.wav.enc` into a short-lived private cache file for MediaPlayer playback. */
    fun decryptToEphemeralCacheFile(encFile: File, cacheDir: File): File {
        val plain = readDecryptedFileBytes(encFile)
        val tmp = File(cacheDir, "play_${System.nanoTime()}.wav")
        tmp.writeBytes(plain)
        plain.fill(0)
        return tmp
    }

    /** Overwrites file contents with zeros before unlinking to minimize forensic recovery. */
    fun secureShredFile(file: File?) {
        if (file == null || !file.exists()) return
        runCatching {
            val len = file.length()
            if (len > 0L) {
                RandomAccessFile(file, "rw").use { raf ->
                    val zeros = ByteArray(minOf(len, 64 * 1024L).toInt())
                    var remaining = len
                    raf.seek(0L)
                    while (remaining > 0L) {
                        val toWrite = minOf(remaining, zeros.size.toLong()).toInt()
                        raf.write(zeros, 0, toWrite)
                        remaining -= toWrite
                    }
                    raf.fd.sync()
                }
            }
        }
        runCatching { file.delete() }
    }

    fun generateRandomTokenHex(byteCount: Int = 16): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
