// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.debug

import android.content.Context
import android.net.Uri
import app.aerie.qian.AppContainer
import okhttp3.Interceptor
import java.io.File

/**
 * 调试工具接缝：全部实现位于 debug 源集（`RealDebugTools`），
 * main 源集只保留本接口与 [DisabledDebugTools]，Release 构建不包含
 * 抓包拦截器、相册种子与测试图片等任何调试代码（配合 R8 剪枝）。
 */
interface DebugTools {
    /** 返回 HTTP 报文记录拦截器；Release 返回 null。 */
    fun captureInterceptor(captureFile: File?): Interceptor?

    /** 向相册注入测试照片，返回条数；Release 返回 0。 */
    fun seedAlbum(context: Context, container: AppContainer): Int

    /** 返回内置测试图片的本地 Uri（不存在时为 null）；Release 返回 null。 */
    fun pickDebugImage(context: Context): Uri?
}

/** Release 默认实现：一切调试能力不可用。 */
object DisabledDebugTools : DebugTools {
    override fun captureInterceptor(captureFile: File?): Interceptor? = null
    override fun seedAlbum(context: Context, container: AppContainer): Int = 0
    override fun pickDebugImage(context: Context): Uri? = null
}
