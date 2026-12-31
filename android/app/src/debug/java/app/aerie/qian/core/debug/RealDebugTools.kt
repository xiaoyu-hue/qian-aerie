// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.debug

import android.content.Context
import android.net.Uri
import app.aerie.qian.AppContainer
import app.aerie.qian.core.network.NetworkCapture
import app.aerie.qian.feature.album.DebugAlbumSeeder
import okhttp3.Interceptor
import java.io.File

/** Debug 源集实现：仅 Debug 构建参与编译，Release 构建不包含本类。 */
class RealDebugTools : DebugTools {
    override fun captureInterceptor(captureFile: File?): Interceptor? =
        captureFile?.let { NetworkCapture(it) }

    override fun seedAlbum(context: Context, container: AppContainer): Int =
        DebugAlbumSeeder.seed(context, container)

    override fun pickDebugImage(context: Context): Uri? {
        val file = File(context.filesDir, "e2e_test.jpg")
        if (!file.exists()) {
            runCatching {
                context.assets.open("e2e_test.jpg").use { input ->
                    file.outputStream().use { input.copyTo(it) }
                }
            }
        }
        return if (file.exists()) Uri.fromFile(file) else null
    }
}
