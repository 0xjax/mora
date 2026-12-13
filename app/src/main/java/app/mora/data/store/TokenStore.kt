package app.mora.data.store

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 欧路 OpenAPI Token 的 Keystore AES-GCM 加密存储（沿用 missu CredentialStore 方案）。
 *
 * NOTE: 密钥不可导出，随应用卸载销毁；`AndroidManifest` 已关闭 allowBackup，避免密文随备份外泄。
 */
class TokenStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun saveToken(token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) {
            clear()
            return
        }
        val encrypted = encrypt(trimmed) ?: return
        prefs.edit { putString(KEY_TOKEN, encrypted) }
    }

    fun loadToken(): String? {
        val stored = prefs.getString(KEY_TOKEN, null) ?: return null
        // NOTE: Token 只在内存短暂存在，禁止写入日志。
        return decrypt(stored)?.takeIf { it.isNotBlank() }
    }

    /** 轻量检查是否存有密文，避免在 UI 组合首帧同步触发 Android Keystore Binder 解密。 */
    fun hasStoredToken(): Boolean = !prefs.getString(KEY_TOKEN, null).isNullOrBlank()

    fun hasToken(): Boolean = !loadToken().isNullOrBlank()

    fun clear() {
        prefs.edit { remove(KEY_TOKEN) }
    }

    private fun encrypt(plain: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        Base64.encodeToString(iv + encrypted, Base64.NO_WRAP)
    }.getOrNull()

    private fun decrypt(stored: String): String? = runCatching {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val iv = bytes.copyOfRange(0, IV_SIZE)
        val encrypted = bytes.copyOfRange(IV_SIZE, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }.getOrNull()

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFS = "mora:tokens"
        const val KEY_TOKEN = "eudic_token"
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "mora.eudic.token"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_BITS = 128
    }
}
