package com.roamcinema.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class CredentialUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * 凭据（含 API Token、SMB 账号）只保存在手机应用私有目录里，用 Android Keystore 中的不可导出 AES 密钥加密。
 * 不参与系统云备份；不出现在明文 SharedPreferences、日志或任何交付文件里。
 */
class CredentialStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): ConnectionSettings? {
        val encoded = prefs.getString(KEY_PAYLOAD, null) ?: return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= IV_BYTES) throw CredentialUnavailableException("本机凭据格式无法识别。")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, existingKey(), GCMParameterSpec(TAG_BITS, combined, 0, IV_BYTES))
            val plain = cipher.doFinal(combined, IV_BYTES, combined.size - IV_BYTES)
            json.decodeFromString<ConnectionSettings>(plain.toString(Charsets.UTF_8))
        } catch (e: CredentialUnavailableException) {
            throw e
        } catch (e: Exception) {
            throw CredentialUnavailableException("无法解密本机保存的连接设置，请重新填写并保存。", e)
        }
    }

    fun save(settings: ConnectionSettings) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(json.encodeToString(settings).toByteArray(Charsets.UTF_8))
        val combined = cipher.iv + encrypted
        val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
        check(prefs.edit().putString(KEY_PAYLOAD, encoded).commit()) { "无法把加密后的连接设置写入手机存储。" }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey =
        (keyStore().getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
            ?: throw CredentialUnavailableException("本机加密密钥不存在，请重新填写并保存。")

    private fun getOrCreateKey(): SecretKey {
        val store = keyStore()
        (store.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFS_NAME = "roam_secure"
        const val KEY_PAYLOAD = "connection_payload_v1"
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "roam_credentials_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
