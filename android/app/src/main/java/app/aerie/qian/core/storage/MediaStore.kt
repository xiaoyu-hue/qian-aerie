// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import java.io.File

/** 本地已解密图片缓存，仅存于 Android 应用沙箱内，不写入公开相册。 */
class MediaStore(context: Context) {
    private val dir = File(context.filesDir, "media").apply { mkdirs() }

    fun file(mediaId: String): File = File(dir, "$mediaId.jpg")

    fun put(mediaId: String, bytes: ByteArray) {
        val tmp = File(dir, "$mediaId.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file(mediaId))) {
            file(mediaId).writeBytes(bytes)
            tmp.delete()
        }
    }

    fun get(mediaId: String): ByteArray? = file(mediaId).takeIf { it.isFile }?.readBytes()

    fun has(mediaId: String): Boolean = file(mediaId).isFile

    fun delete(mediaId: String) {
        file(mediaId).delete()
    }

    fun fileCount(): Int = dir.list()?.size ?: 0

    /** 待上传密文的暂存位：与明文缓存同目录、不同后缀，仅应用沙箱可见。 */
    fun rawFile(key: String): File = File(dir, "$key.bin")

    fun putRaw(key: String, bytes: ByteArray) {
        val tmp = File(dir, "$key.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(rawFile(key))) {
            rawFile(key).writeBytes(bytes)
            tmp.delete()
        }
    }

    fun getRaw(key: String): ByteArray? = rawFile(key).takeIf { it.isFile }?.readBytes()

    fun deleteRaw(key: String) {
        rawFile(key).delete()
    }

    /** 退出登录时清空所有本机明文图片与暂存密文。 */
    fun clearAll() {
        dir.listFiles()?.forEach { it.delete() }
    }
}
