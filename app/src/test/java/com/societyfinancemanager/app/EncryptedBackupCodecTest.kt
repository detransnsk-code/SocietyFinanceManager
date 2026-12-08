package com.societyfinancemanager.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.fail
import org.junit.Test

class EncryptedBackupCodecTest {
    private val password = "VeryStrongBackupPassphrase2026".toCharArray()

    @Test
    fun encryptsAndDecryptsPayload() {
        val plain = "Society Finance Manager backup • ₹ मराठी".toByteArray(Charsets.UTF_8)
        val encrypted = EncryptedBackupCodec.encrypt(plain, password.copyOf())
        assertNotEquals(String(plain, Charsets.UTF_8), String(encrypted, Charsets.UTF_8))
        assertArrayEquals(plain, EncryptedBackupCodec.decrypt(encrypted, password.copyOf()))
    }

    @Test
    fun randomSaltAndIvProduceDifferentCiphertext() {
        val plain = ByteArray(128) { it.toByte() }
        val first = EncryptedBackupCodec.encrypt(plain, password.copyOf())
        val second = EncryptedBackupCodec.encrypt(plain, password.copyOf())
        assertNotEquals(first.toList(), second.toList())
    }

    @Test
    fun rejectsWrongPassword() {
        val encrypted = EncryptedBackupCodec.encrypt(byteArrayOf(1, 2, 3), password.copyOf())
        try {
            EncryptedBackupCodec.decrypt(encrypted, "WrongBackupPassword2026".toCharArray())
            fail("Expected authentication failure.")
        } catch (expected: IllegalArgumentException) {
            // Wrong password must never return unauthenticated plaintext.
        }
    }

    @Test
    fun rejectsTamperedCiphertext() {
        val encrypted = EncryptedBackupCodec.encrypt(byteArrayOf(4, 5, 6), password.copyOf())
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
        try {
            EncryptedBackupCodec.decrypt(encrypted, password.copyOf())
            fail("Expected authentication failure.")
        } catch (expected: IllegalArgumentException) {
            // GCM authentication tag catches tampering.
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsShortPassword() {
        EncryptedBackupCodec.encrypt(byteArrayOf(1), "short".toCharArray())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownBackupHeader() {
        EncryptedBackupCodec.decrypt(ByteArray(80), password.copyOf())
    }
}