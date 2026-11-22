package com.louay.storepos.data.cloud

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cloud backup encryption (v1.3-dev.5): AES-256-GCM over the backup JSON,
 * the key derived from the owner's cloud password with PBKDF2-HmacSHA256.
 *
 * File format (`.spcb`): MAGIC "SPCB1" (5 bytes) ‖ salt (16 bytes) ‖
 * IV (12 bytes) ‖ GCM ciphertext+tag. The salt travels INSIDE the file so
 * a NEW phone can re-derive the key from the password alone — the device
 * never stores the password, only (for unattended uploads) the derived
 * key + its salt in the app-private preferences.
 */
object CloudCrypto {

    val MAGIC = byteArrayOf('S'.code.toByte(), 'P'.code.toByte(), 'C'.code.toByte(), 'B'.code.toByte(), '1'.code.toByte())

    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val PBKDF2_ITERATIONS = 120_000
    private const val GCM_TAG_BITS = 128

    /** Thrown when decryption fails authentication — wrong password (or a damaged file). */
    class WrongPasswordException : Exception("كلمة المرور غير صحيحة")

    fun isCloudBackup(bytes: ByteArray): Boolean =
        bytes.size > MAGIC.size && MAGIC.indices.all { bytes[it] == MAGIC[it] }

    /** Generates a fresh random salt, Base64 (NO_WRAP). */
    fun newSaltB64(): String {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        return Base64.encodeToString(salt, Base64.NO_WRAP)
    }

    /** Derives the AES key from [password] + [saltB64]; returns the raw key bytes. */
    fun deriveKey(password: String, saltB64: String): ByteArray {
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun keyToB64(key: ByteArray): String = Base64.encodeToString(key, Base64.NO_WRAP)

    fun keyFromB64(keyB64: String): ByteArray = Base64.decode(keyB64, Base64.NO_WRAP)

    /** Encrypts [plain] with a raw [key] and the given [saltB64] (embedded in the output). */
    fun encrypt(plain: ByteArray, key: ByteArray, saltB64: String): ByteArray {
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        require(salt.size == SALT_BYTES) { "salt must be $SALT_BYTES bytes" }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val body = cipher.doFinal(plain)
        return MAGIC + salt + iv + body
    }

    /** The salt embedded in an `.spcb` file, Base64 — lets a new phone re-derive the key. */
    fun embeddedSaltB64(bytes: ByteArray): String {
        require(isCloudBackup(bytes) && bytes.size > MAGIC.size + SALT_BYTES) { "ليس ملف نسخة سحابية" }
        val salt = bytes.copyOfRange(MAGIC.size, MAGIC.size + SALT_BYTES)
        return Base64.encodeToString(salt, Base64.NO_WRAP)
    }

    /**
     * Decrypts an `.spcb` file with a raw [key]. The caller supplies the
     * key matching the file's embedded salt (derived from the password,
     * or the device-stored key when the salt is this device's).
     */
    fun decrypt(bytes: ByteArray, key: ByteArray): ByteArray {
        require(isCloudBackup(bytes) && bytes.size > MAGIC.size + SALT_BYTES + IV_BYTES) {
            "ليس ملف نسخة سحابية"
        }
        val ivStart = MAGIC.size + SALT_BYTES
        val iv = bytes.copyOfRange(ivStart, ivStart + IV_BYTES)
        val body = bytes.copyOfRange(ivStart + IV_BYTES, bytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        return try {
            cipher.doFinal(body)
        } catch (e: AEADBadTagException) {
            throw WrongPasswordException()
        }
    }

    /** Convenience: decrypt with a password (derives from the file's embedded salt). */
    fun decryptWithPassword(bytes: ByteArray, password: String): ByteArray =
        decrypt(bytes, deriveKey(password, embeddedSaltB64(bytes)))
}
