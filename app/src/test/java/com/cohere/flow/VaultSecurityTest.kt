package com.cohere.flow

import com.cohere.flow.data.DictationEntryEntity
import com.cohere.flow.security.VaultCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class VaultSecurityTest {

    private fun testKey(): SecretKey {
        val gen = KeyGenerator.getInstance("AES")
        gen.init(256)
        return gen.generateKey()
    }

    @Test
    fun aes256GcmStringEncryptionRoundTripAndRandomIv() {
        val key = testKey()
        val vault = VaultCrypto { key }
        val secretThought = "Confidential architecture thoughts & API plan — Great Zimbabwe 2026"

        val c1 = vault.encryptString(secretThought)
        val c2 = vault.encryptString(secretThought)

        assertTrue(vault.isEncryptedString(c1))
        assertTrue(c1.startsWith("v1:"))
        assertNotEquals("Same plaintext must produce distinct ciphertexts (random 96-bit IV)", c1, c2)
        assertFalse("Ciphertext must not leak plaintext", c1.contains("Confidential"))
        assertEquals(secretThought, vault.decryptString(c1))
        assertEquals(secretThought, vault.decryptString(c2))
    }

    @Test
    fun legacyPlaintextPassthroughAndEmptyHandling() {
        val key = testKey()
        val vault = VaultCrypto { key }

        assertEquals("", vault.encryptString(""))
        assertEquals("", vault.decryptString(""))
        assertEquals("Legacy unencrypted row", vault.decryptString("Legacy unencrypted row"))
    }

    @Test
    fun encryptedAudioFileRoundTripAndTamperRejection() {
        val key = testKey()
        val vault = VaultCrypto { key }
        val dir = Files.createTempDirectory("cohere_vault_test").toFile()
        try {
            val fakeWav = ByteArray(4096) { i -> ((i * 31) % 251).toByte() }
            val encFile = File(dir, "clip.wav.enc")

            vault.encryptToFile(fakeWav, encFile)
            val rawOnDisk = encFile.readBytes()

            assertEquals('C'.code.toByte(), rawOnDisk[0])
            assertEquals('H'.code.toByte(), rawOnDisk[1])
            assertEquals('V'.code.toByte(), rawOnDisk[2])
            assertEquals('1'.code.toByte(), rawOnDisk[3])
            assertArrayEquals(fakeWav, vault.readDecryptedFileBytes(encFile))

            // Ephemeral playback decryption roundtrip
            val tmpPlay = vault.decryptToEphemeralCacheFile(encFile, dir)
            assertTrue(tmpPlay.exists())
            assertArrayEquals(fakeWav, tmpPlay.readBytes())

            // Secure zero-shred deletes file cleanly
            vault.secureShredFile(tmpPlay)
            assertFalse(tmpPlay.exists())

            // Flip 1 byte in ciphertext -> GCM authentication tag MUST reject tampering!
            rawOnDisk[rawOnDisk.size - 10] = (rawOnDisk[rawOnDisk.size - 10].toInt() xor 0xFF).toByte()
            encFile.writeBytes(rawOnDisk)

            var tamperedRejected = false
            try {
                vault.readDecryptedFileBytes(encFile)
            } catch (_: AEADBadTagException) {
                tamperedRejected = true
            }
            assertTrue("Tampered .wav.enc must fail AES-GCM authentication", tamperedRejected)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun dictationEntityEncryptDecryptRoundTrip() {
        val key = testKey()
        val vault = VaultCrypto { key }
        val original = DictationEntryEntity(
            id = 42L,
            rawTranscript = "uh private thought about the launch",
            finalText = "Private thought about the launch.",
            wordCount = 5,
            audioDurationMs = 2400L,
            latencyMs = 190L,
            modelId = "nano_q4",
            languageCode = "en",
            transcriptMode = "clean",
            appliedStyle = "auto",
            targetAppPackage = "com.samsung.android.app.notes",
            targetAppLabel = "Notes",
            wordTimestampsJson = "[{\"w\":\"Private\",\"s\":0.0,\"e\":0.4}]"
        )

        val encrypted = original.encryptedWith(vault)
        assertTrue(vault.isEncryptedString(encrypted.rawTranscript))
        assertTrue(vault.isEncryptedString(encrypted.finalText))
        assertTrue(vault.isEncryptedString(encrypted.wordTimestampsJson))
        assertFalse(encrypted.finalText.contains("Private"))

        val decrypted = encrypted.decryptedWith(vault)
        assertEquals(original.rawTranscript, decrypted.rawTranscript)
        assertEquals(original.finalText, decrypted.finalText)
        assertEquals(original.wordTimestampsJson, decrypted.wordTimestampsJson)
    }
}
