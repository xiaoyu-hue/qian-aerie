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
}
