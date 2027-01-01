// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.media

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** 拍照临时文件：
 *  - 创建 captures/capture_<ts>.jpg 并返回 FileProvider URI；
 *  - 发送成功或取消后调用 clearTemps 删除临时文件，避免明文照片长期驻留。
 */
object Capture {
    fun newUri(context: Context): Uri {
        val dir = File(context.filesDir, "captures").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }

    fun clearTemps(context: Context) {
        runCatching {
            File(context.filesDir, "captures").listFiles()?.forEach { it.delete() }
        }
    }
}
