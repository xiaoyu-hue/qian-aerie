// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

data class CompressedImage(val bytes: ByteArray, val width: Int, val height: Int)

/** 压缩到长边 ≤1600 px、JPEG 质量 82，并确保密文不超过 2 MB。 */
object ImageCompressor {
    private const val MaxEdge = 1600
    private const val Quality = 82
    private const val MaxCipherBytes = 2 * 1024 * 1024 - 16

    fun compress(context: Context, uri: Uri): CompressedImage {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取图片尺寸" }
        val rotation = readRotation(context, uri)
        val swapped = rotation == 90 || rotation == 270
        val srcWidth = if (swapped) bounds.outHeight else bounds.outWidth
        val srcHeight = if (swapped) bounds.outWidth else bounds.outHeight
        val scale = min(1.0, MaxEdge.toDouble() / max(srcWidth, srcHeight))
        val targetWidth = max(1, (srcWidth * scale).toInt())
        val targetHeight = max(1, (srcHeight * scale).toInt())

        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateSampleSize(srcWidth, srcHeight, targetWidth, targetHeight)
        }
        val decoded = context.contentResolver.openInputStream(uri).use { input ->
            BitmapFactory.decodeStream(input, null, options)
        } ?: throw IllegalArgumentException("无法解码图片")
        val normalized = normalize(decoded, rotation)
        val bitmap = if (normalized.width != targetWidth || normalized.height != targetHeight) {
            Bitmap.createScaledBitmap(normalized, targetWidth, targetHeight, true)
        } else normalized

        var quality = Quality
        var result = encode(bitmap, quality)
        while (result.size > MaxCipherBytes && quality > 40) {
            quality -= 10
            result = encode(bitmap, quality)
        }
        val width = bitmap.width
        val height = bitmap.height
        if (normalized != bitmap) normalized.recycle()
        if (bitmap != normalized) bitmap.recycle()
        return CompressedImage(result, width, height)
    }

    private fun encode(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    private fun calculateSampleSize(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Int {
        var sample = 1
        while (srcW / (sample * 2) >= dstW && srcH / (sample * 2) >= dstH) sample *= 2
        return sample
    }

    private fun normalize(bitmap: Bitmap, rotation: Int): Bitmap {
        if (rotation == 0) return bitmap
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun readRotation(context: Context, uri: Uri): Int = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            when (ExifInterface(input).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        }
    }.getOrNull() ?: 0
}
