package com.cw.stocklocator.ocr

import android.graphics.Bitmap
import com.cw.stocklocator.data.prefs.AppSettings
import com.cw.stocklocator.data.prefs.OcrMode

/**
 * 识标调度：按设置选择引擎，云端失败/超时/断网自动降级到端侧离线 OCR（PRD M3）。
 */
class OcrCoordinator {

    private val mlkit = MlKitOcrEngine()
    private val cloud = DeepSeekOcrEngine()

    data class Outcome(
        val result: LabelResult,
        val degraded: Boolean,
        val degradeReason: String = ""
    )

    suspend fun recognize(bitmap: Bitmap, settings: AppSettings): Outcome {
        if (settings.ocrMode == OcrMode.GEMINI && settings.geminiKey.isNotBlank()) {
            val attempt = runCatching {
                cloud.recognize(bitmap, settings.geminiKey, settings.geminiBaseUrl)
            }
            attempt.getOrNull()?.let { return Outcome(it, degraded = false) }
            val reason = attempt.exceptionOrNull()?.message ?: "网络不佳"
            val local = mlkit.recognize(bitmap)
            return Outcome(local, degraded = true, degradeReason = reason)
        }
        return Outcome(mlkit.recognize(bitmap), degraded = false)
    }

    suspend fun testGemini(apiKey: String, baseUrl: String): Result<String> =
        cloud.testConnection(apiKey, baseUrl)

    fun close() = mlkit.close()
}
