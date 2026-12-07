package com.cw.stocklocator.data.prefs

import android.content.Context

import com.cw.stocklocator.ocr.DeepSeekOcrEngine
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

enum class OcrMode { MLKIT, GEMINI }

data class AppSettings(
    val ocrMode: OcrMode = OcrMode.MLKIT,
    val geminiKey: String = "",
    val geminiBaseUrl: String = DEFAULT_BASE_URL,
    val autoFocusKeyboard: Boolean = true,
    val haptics: Boolean = true
) {
    companion object {
        val DEFAULT_BASE_URL: String = DeepSeekOcrEngine.DEFAULT_BASE_URL
    }
}

/** 设置持久化；云端 API Key 用 Android Keystore AES-GCM 加密后落盘（PRD：本地加密存储）。 */
class SettingsStore(private val context: Context) {

    private object Keys {
        val OCR_MODE = stringPreferencesKey("ocr_mode")
        val GEMINI_KEY_ENC = stringPreferencesKey("gemini_key_enc")
        val GEMINI_BASE_URL = stringPreferencesKey("gemini_base_url")
        val AUTO_FOCUS = booleanPreferencesKey("auto_focus_keyboard")
        val HAPTICS = booleanPreferencesKey("haptics")

        val UPDATED_AT = longPreferencesKey("data_updated_at")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { p ->
        AppSettings(
            ocrMode = if (p[Keys.OCR_MODE] == OcrMode.GEMINI.name) OcrMode.GEMINI else OcrMode.MLKIT,
            geminiKey = Crypto.decrypt(p[Keys.GEMINI_KEY_ENC].orEmpty())
                .ifBlank { DeepSeekOcrEngine.BUILT_IN_KEY },
            geminiBaseUrl = normalizeBaseUrl(p[Keys.GEMINI_BASE_URL]),
            autoFocusKeyboard = p[Keys.AUTO_FOCUS] ?: true,
            haptics = p[Keys.HAPTICS] ?: true
        )
    }

    /**
     * 旧版把 Gemini 域名存进了 DataStore，切到 DeepSeek 后必须换掉，否则云端识标会打到 Google。
     * 空串或残留的 Google 域名一律回落内置默认，用户自填的其它域名保持不动。
     */
    private fun normalizeBaseUrl(stored: String?): String {
        val value = stored?.trim().orEmpty()
        if (value.isEmpty() || value.contains("generativelanguage.googleapis.com")) {
            return AppSettings.DEFAULT_BASE_URL
        }
        return value
    }

    val dataUpdatedAt: Flow<Long> = context.settingsDataStore.data.map { it[Keys.UPDATED_AT] ?: 0L }

    suspend fun setOcrMode(mode: OcrMode) = context.settingsDataStore.edit { it[Keys.OCR_MODE] = mode.name }

    suspend fun setGeminiKey(raw: String) = context.settingsDataStore.edit {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) it.remove(Keys.GEMINI_KEY_ENC)
        else it[Keys.GEMINI_KEY_ENC] = Crypto.encrypt(trimmed)
    }

    suspend fun setGeminiBaseUrl(url: String) = context.settingsDataStore.edit {
        it[Keys.GEMINI_BASE_URL] = url.trim().ifEmpty { AppSettings.DEFAULT_BASE_URL }
    }

    suspend fun setAutoFocusKeyboard(enabled: Boolean) =
        context.settingsDataStore.edit { it[Keys.AUTO_FOCUS] = enabled }

    suspend fun setHaptics(enabled: Boolean) =
        context.settingsDataStore.edit { it[Keys.HAPTICS] = enabled }

    suspend fun setDataUpdatedAt(ts: Long) =
        context.settingsDataStore.edit { it[Keys.UPDATED_AT] = ts }
}

/** Android Keystore 支撑的 AES/GCM 字符串加密（失败时降级明文，保证不阻断主流程）。 */
object Crypto {

    private const val ALIAS = "stock_locator_settings_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LEN = 12
    private const val TAG_BITS = 128

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        gen.init(
            android.security.keystore.KeyGenParameterSpec.Builder(
                ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                    android.security.keystore.KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val out = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        Base64.encodeToString(cipher.iv + out, Base64.NO_WRAP)
    } catch (t: Throwable) {
        plain
    }

    fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            if (bytes.size <= IV_LEN) return stored
            val iv = bytes.copyOfRange(0, IV_LEN)
            val body = bytes.copyOfRange(IV_LEN, bytes.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (t: Throwable) {
            stored
        }
    }
}
