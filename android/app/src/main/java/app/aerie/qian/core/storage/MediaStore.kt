// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import java.io.File

/** 媒体标识来自对端信封元数据，仅允许安全字符集防止路径穿越。 */
internal fun isValidMediaId(mediaId: String): Boolean = SAFE_MEDIA_ID.matches(mediaId)

private val SAFE_MEDIA_ID = Regex("^[A-Za-z0-9_-]{1,64}$")

/** 本地已解密图片缓存，仅存于 Android 应用沙箱内，不写入公开相册。 */
class MediaStore(context: Context) {
    private val dir = File(context.filesDir, "media").apply { mkdirs() }

    fun isValidId(mediaId: String): Boolean = isValidMediaId(mediaId)

    private fun checkedId(id: String): String {
        require(isValidId(id)) { "媒体标识格式不正确" }
        return id
    }

    fun file(mediaId: String): File = File(dir, "${checkedId(mediaId)}.jpg")

    fun put(mediaId: String, bytes: ByteArray) {
        val tmp = File(dir, "${checkedId(mediaId)}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file(mediaId))) {
            file(mediaId).writeBytes(bytes)
            tmp.delete()
        }
    }

    fun get(mediaId: String): ByteArray? =
        if (!isValidId(mediaId)) null else file(mediaId).takeIf { it.isFile }?.readBytes()

    fun has(mediaId: String): Boolean = isValidId(mediaId) && file(mediaId).isFile

    fun delete(mediaId: String) {
        if (isValidId(mediaId)) file(mediaId).delete()
    }

    /** 上传成功后把明文从本地临时 id 改名为服务端 media id，避免保留两份明文副本。 */
    fun rename(fromId: String, toId: String): Boolean {
        if (!isValidId(fromId) || !isValidId(toId)) return false
        val from = file(fromId)
        if (!from.isFile) return false
        val to = file(toId)
        if (to.exists()) to.delete()
        if (from.renameTo(to)) return true
        return runCatching {
            to.writeBytes(from.readBytes())
            from.delete()
            true
        }.getOrDefault(false)
    }

    fun fileCount(): Int = dir.list()?.size ?: 0

    /** 本机已缓存的明文照片（mediaId 到文件），按 id 排序；供加密备份导出枚举。 */
    fun cachedFiles(): List<Pair<String, File>> =
        dir.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".jpg") }
            .mapNotNull { f ->
                val id = f.name.removeSuffix(".jpg")
                if (isValidId(id)) id to f else null
            }
            .sortedBy { it.first }

    /** 备份导入的暂存位：完整校验 GCM 后才提交为明文照片，失败不留下半成品。 */
    fun stageFile(mediaId: String): File = File(dir, "${checkedId(mediaId)}.stage").also { it.delete() }

    /** 提交暂存照片；本机已有同 id 照片时不覆盖，直接删除暂存文件。 */
    fun commitStage(mediaId: String, staged: File): Boolean {
        val target = file(mediaId)
        if (target.exists()) {
            staged.delete()
            return false
        }
        if (staged.renameTo(target)) return true
        return runCatching {
            target.writeBytes(staged.readBytes())
            staged.delete()
            true
        }.getOrDefault(false)
    }

    fun clearStages() {
        dir.listFiles()?.filter { it.name.endsWith(".stage") }?.forEach { it.delete() }
    }

    /** 待上传密文的暂存位：与明文缓存同目录、不同后缀，仅应用沙箱可见。 */
    fun rawFile(key: String): File = File(dir, "${checkedRawKey(key)}.bin")

    fun putRaw(key: String, bytes: ByteArray) {
        val tmp = File(dir, "${checkedRawKey(key)}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(rawFile(key))) {
            rawFile(key).writeBytes(bytes)
            tmp.delete()
        }
    }

    fun getRaw(key: String): ByteArray? =
        if (!SAFE_KEY.matches(key)) null else rawFile(key).takeIf { it.isFile }?.readBytes()

    fun deleteRaw(key: String) {
        if (SAFE_KEY.matches(key)) rawFile(key).delete()
    }

    private fun checkedRawKey(key: String): String {
        require(SAFE_KEY.matches(key)) { "暂存标识格式不正确" }
        return key
    }

    /** 退出登录时清空所有本机明文图片与暂存密文。 */
    fun clearAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private companion object {
        val SAFE_KEY = Regex("^[A-Za-z0-9_-]{1,64}$")
    }
}
