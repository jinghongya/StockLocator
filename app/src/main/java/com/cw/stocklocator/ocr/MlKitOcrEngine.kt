package com.cw.stocklocator.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 端侧离线中文 OCR（ML Kit bundled 模型，PRD：断网 100% 可用，零 API Key）。
 * 输出按文本块分组，每块一行，便于前缀规则引擎归类。
 */
class MlKitOcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    suspend fun recognizeLines(bitmap: Bitmap): List<String> = suspendCancellableCoroutine { cont ->
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { text ->
                val lines = ArrayList<String>(text.textBlocks.size)
                for (block in text.textBlocks) {
                    for (line in block.lines) {
                        val t = line.text.trim()
                        if (t.isNotEmpty()) lines.add(t)
                    }
                }
                if (cont.isActive) cont.resume(lines)
            }
            .addOnFailureListener { e ->
                if (cont.isActive) cont.resumeWithException(e)
            }
    }

    suspend fun recognize(bitmap: Bitmap): LabelResult {
        val lines = recognizeLines(bitmap)
        return LabelParser.parse(lines).copy(source = LabelResult.Source.MLKIT)
    }

    fun close() {
        recognizer.close()
    }
}
