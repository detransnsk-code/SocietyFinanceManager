package com.societyfinancemanager.app

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-encrypted backup payload codec.
 *
 * This encrypts backup bytes only. It does NOT encrypt the live SQLite database.
 * File selection, atomic restore, backup rotation and UI confirmation are separate
 * responsibilities and must be completed before this can be called a full backup system.
 */
internal object EncryptedBackupCodec {
    private val MAGIC = byteArrayOf(0x53, 0x46, 0x4D, 0x42, 0x4B, 0x50, 0x31, 0x00) // SFMBKP1
    private const val VERSION = 1
    private const val ITERATIONS = 310_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val MIN_PASSWORD_LENGTH = 12
    private const val MAX_PAYLOAD_BYTES = 256 * 1024 * 1024

    fun encrypt(plainBytes: ByteArray, password: CharArray): ByteArray {
        require(plainBytes.size <= MAX_PAYLOAD_BYTES) { "Backup is too large." }
        require(password.size >= MIN_PASSWORD_LENGTH) { "Use a backup password of at least 12 characters." }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(password, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(MAGIC + byteArrayOf(VERSION.toByte()))
            val encrypted = cipher.doFinal(plainBytes)
            ByteBuffer.allocate(MAGIC.size + 1 + 4 + SALT_BYTES + IV_BYTES + encrypted.size).apply {
                put(MAGIC)
                put(VERSION.toByte())
                putInt(ITERATIONS)
                put(salt)
                put(iv)
                put(encrypted)
            }.array()
        } finally {
            password.fill('\u0000')
        }
    }

    fun decrypt(envelope: ByteArray, password: CharArray): ByteArray {
        require(envelope.size >= MAGIC.size + 1 + 4 + SALT_BYTES + IV_BYTES + 16) {
            "Backup file is incomplete or invalid."
        }
        require(envelope.size <= MAX_PAYLOAD_BYTES + 128) { "Backup file is too large." }
        val buffer = ByteBuffer.wrap(envelope)
        val magic = ByteArray(MAGIC.size).also(buffer::get)
        require(magic.contentEquals(MAGIC)) { "This is not a Society Finance Manager backup." }
        val version = buffer.get().toInt() and 0xFF
        require(version == VERSION) { "This backup version is not supported." }
        val iterations = buffer.int
        require(iterations in 100_000..1_000_000) { "Backup security parameters are invalid." }
        val salt = ByteArray(SALT_BYTES).also(buffer::get)
        val iv = ByteArray(IV_BYTES).also(buffer::get)
        val encrypted = ByteArray(buffer.remaining()).also(buffer::get)
        require(password.size >= MIN_PASSWORD_LENGTH) { "Enter the backup password (at least 12 characters)." }
        val key = deriveKey(password, salt, iterations)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(MAGIC + byteArrayOf(VERSION.toByte()))
            cipher.doFinal(encrypted)
        } catch (error: AEADBadTagException) {
            throw IllegalArgumentException("Backup password is incorrect or the backup has been modified.", error)
        } finally {
            password.fill('\u0000')
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int = ITERATIONS): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        return try {
            val encoded = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            try { SecretKeySpec(encoded, "AES") } finally { encoded.fill(0) }
        } finally {
            spec.clearPassword()
        }
    }
}