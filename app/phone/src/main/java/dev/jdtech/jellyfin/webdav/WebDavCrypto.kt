package dev.jdtech.jellyfin.webdav

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WebDavCryptoException(message: String, cause: Throwable? = null) : Exception(message, cause)

object WebDavCrypto {
    private val MAGIC = "FDV1".toByteArray(Charsets.US_ASCII)
    private const val VERSION: Byte = 1
    private const val SALT_SIZE = 16
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 10_000
    private const val KEY_LENGTH_BITS = 256
    private const val HEADER_SIZE = 4 + 1 + SALT_SIZE + IV_SIZE

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val LOCAL_KEY_ALIAS = "findroid_webdav_local_key"

    private val secureRandom = SecureRandom()

    fun encryptRemote(plainBytes: ByteArray, passphrase: String): ByteArray {
        if (passphrase.isEmpty()) {
            throw WebDavCryptoException("加密口令不能为空")
        }
        val salt = ByteArray(SALT_SIZE).also(secureRandom::nextBytes)
        val iv = ByteArray(IV_SIZE).also(secureRandom::nextBytes)
        val key = deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val cipherBytes = cipher.doFinal(plainBytes)

        val out = ByteArray(HEADER_SIZE + cipherBytes.size)
        var offset = 0
        System.arraycopy(MAGIC, 0, out, offset, MAGIC.size)
        offset += MAGIC.size
        out[offset] = VERSION
        offset += 1
        System.arraycopy(salt, 0, out, offset, SALT_SIZE)
        offset += SALT_SIZE
        System.arraycopy(iv, 0, out, offset, IV_SIZE)
        offset += IV_SIZE
        System.arraycopy(cipherBytes, 0, out, offset, cipherBytes.size)
        return out
    }

    fun decryptRemote(encodedBytes: ByteArray, passphrase: String): ByteArray {
        if (passphrase.isEmpty()) {
            throw WebDavCryptoException("加密口令不能为空")
        }
        if (encodedBytes.size <= HEADER_SIZE) {
            throw WebDavCryptoException("远端加密文件格式无效或已损坏")
        }
        for (i in MAGIC.indices) {
            if (encodedBytes[i] != MAGIC[i]) {
                throw WebDavCryptoException("远端文件不是有效的加密格式（FDV1）")
            }
        }
        val version = encodedBytes[MAGIC.size]
        if (version != VERSION) {
            throw WebDavCryptoException("不支持的加密版本：$version")
        }

        val salt = encodedBytes.copyOfRange(5, 5 + SALT_SIZE)
        val iv = encodedBytes.copyOfRange(5 + SALT_SIZE, HEADER_SIZE)
        val cipherBytes = encodedBytes.copyOfRange(HEADER_SIZE, encodedBytes.size)
        val key = deriveKey(passphrase, salt)

        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(cipherBytes)
        } catch (e: AEADBadTagException) {
            throw WebDavCryptoException("解密失败：加密口令不正确或文件已损坏", e)
        } catch (e: Exception) {
            throw WebDavCryptoException("解密失败：${e.message ?: "未知错误"}", e)
        }
    }

    fun encryptLocal(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return try {
            val key = getOrCreateLocalKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + cipherBytes.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
            Base64.getEncoder().encodeToString(combined)
        } catch (_: Exception) {
            ""
        }
    }

    fun decryptLocal(encoded: String): String {
        if (encoded.isEmpty()) return ""
        return try {
            val combined = Base64.getDecoder().decode(encoded)
            if (combined.size < 2) return ""
            val ivSize = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivSize) return ""
            val iv = combined.copyOfRange(1, 1 + ivSize)
            val cipherBytes = combined.copyOfRange(1 + ivSize, combined.size)
            val key = getOrCreateLocalKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun getOrCreateLocalKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(LOCAL_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec =
            KeyGenParameterSpec.Builder(
                    LOCAL_KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
