// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.graphics.scale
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

    private data class Orientation(val rotation: Int = 0, val flipX: Boolean = false)

    fun compress(context: Context, uri: Uri): CompressedImage {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取图片尺寸" }
        val orientation = readOrientation(context, uri)
        val swapped = orientation.rotation == 90 || orientation.rotation == 270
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
        val normalized = normalize(decoded, orientation)
        val bitmap = if (normalized.width != targetWidth || normalized.height != targetHeight) {
            normalized.scale(targetWidth, targetHeight)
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
        require(result.size <= MaxCipherBytes) { "图片过大，压缩后仍超过 2 MB，请换一张" }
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

    private fun normalize(bitmap: Bitmap, orientation: Orientation): Bitmap {
        if (orientation.rotation == 0 && !orientation.flipX) return bitmap
        val matrix = Matrix().apply {
            postRotate(orientation.rotation.toFloat())
            if (orientation.flipX) postScale(-1f, 1f)
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun readOrientation(context: Context, uri: Uri): Orientation = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            when (ExifInterface(input).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> Orientation(90, false)
                ExifInterface.ORIENTATION_ROTATE_180 -> Orientation(180, false)
                ExifInterface.ORIENTATION_ROTATE_270 -> Orientation(270, false)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> Orientation(0, true)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> Orientation(180, true)
                ExifInterface.ORIENTATION_TRANSPOSE -> Orientation(90, true)
                ExifInterface.ORIENTATION_TRANSVERSE -> Orientation(270, true)
                else -> Orientation()
            }
        }
    }.getOrNull() ?: Orientation()
}
