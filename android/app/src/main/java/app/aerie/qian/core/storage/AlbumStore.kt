// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import org.json.JSONArray
import java.io.File

/** 相册的收藏与隐藏标记，只存 mediaId，不含图片或明文。 */
class AlbumStore(context: Context) {
    private val favoritesFile = File(context.filesDir, "favorites.json")
    private val hiddenFile = File(context.filesDir, "hidden.json")
    private val lock = Any()

    fun favorites(): Set<String> = synchronized(lock) { read(favoritesFile) }

    fun toggleFavorite(mediaId: String): Set<String> = synchronized(lock) { toggle(favoritesFile, mediaId) }

    fun hidden(): Set<String> = synchronized(lock) { read(hiddenFile) }

    fun toggleHidden(mediaId: String): Set<String> = synchronized(lock) { toggle(hiddenFile, mediaId) }

    fun clear() = synchronized(lock) {
        favoritesFile.delete()
        hiddenFile.delete()
    }

    private fun read(file: File): Set<String> {
        if (!file.isFile) return emptySet()
        val array = runCatching { JSONArray(file.readText(Charsets.UTF_8)) }.getOrElse {
            // 文件损坏时改名保留现场并返回空集，避免相册入口崩溃
            file.renameTo(File(file.parentFile, file.name + ".bad"))
            return emptySet()
        }
        return runCatching {
            (0 until array.length()).map { array.getString(it) }.toSet()
        }.getOrElse {
            file.renameTo(File(file.parentFile, file.name + ".bad"))
            emptySet()
        }
    }

    private fun toggle(file: File, mediaId: String): Set<String> {
        val current = read(file).toMutableSet()
        if (!current.add(mediaId)) current.remove(mediaId)
        val array = JSONArray()
        current.sorted().forEach { array.put(it) }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(array.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(array.toString(), Charsets.UTF_8)
            tmp.delete()
        }
        return current
    }
}
