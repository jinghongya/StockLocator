package com.cw.stocklocator.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** 拍照结果预处理：方向校正 + 长边压缩（PRD M3：压缩至长边 1024、JPEG 质量 80）。 */
object ImagePreprocessor {

    const val MAX_SIDE = 1024
    const val JPEG_QUALITY = 80

    fun decodeAndOrient(bytes: ByteArray, rotationDegrees: Int = 0): Bitmap? {
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        if (rotationDegrees == 0) return raw
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    }

    fun scaleToMaxSide(bitmap: Bitmap, maxSide: Int = MAX_SIDE): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val ratio = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    fun toJpeg(bitmap: Bitmap, quality: Int = JPEG_QUALITY): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    /** 按取景框比例做中心裁剪（裁剪框固定居中）。 */
    fun centerCrop(bitmap: Bitmap, widthRatio: Float, heightRatio: Float): Bitmap {
        val w = (bitmap.width * widthRatio.coerceIn(0.2f, 1f)).toInt()
        val h = (bitmap.height * heightRatio.coerceIn(0.2f, 1f)).toInt()
        val x = ((bitmap.width - w) / 2).coerceAtLeast(0)
        val y = ((bitmap.height - h) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(bitmap, x, y, w, h)
    }
}
