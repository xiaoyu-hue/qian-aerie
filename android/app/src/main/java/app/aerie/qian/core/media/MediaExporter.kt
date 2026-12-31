// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** 用户主动导出单张照片到系统相册；导出内容为已解密图片。 */
object MediaExporter {
    fun export(context: Context, file: File): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            exportViaMediaStore(context, file)
        } else {
            exportLegacy(context, file)
        }
    }.getOrDefault(false)

    private fun exportViaMediaStore(context: Context, file: File): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "aerie_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Aerie")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return false
        return try {
            val ok = context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(file.readBytes())
                true
            } ?: false
            if (!ok) context.contentResolver.delete(uri, null, null)
            ok
        } catch (error: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw error
        }
    }

    /** Android 8.0–9：需要 WRITE_EXTERNAL_STORAGE 权限（清单 maxSdkVersion=28，界面按需申请）。 */
    @Suppress("DEPRECATION")
    private fun exportLegacy(context: Context, file: File): Boolean {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "Aerie",
        )
        if (!dir.exists() && !dir.mkdirs()) return false
        val target = File(dir, "aerie_${System.currentTimeMillis()}.jpg")
        target.writeBytes(file.readBytes())
        MediaScannerConnection.scanFile(
            context,
            arrayOf(target.absolutePath),
            arrayOf("image/jpeg"),
            null,
        )
        return true
    }
}
