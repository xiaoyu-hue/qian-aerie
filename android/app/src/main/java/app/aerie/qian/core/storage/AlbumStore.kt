// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import org.json.JSONArray
import java.io.File

/** 相册的收藏与隐藏标记，只存 mediaId，不含图片或明文。 */
class AlbumStore(context: Context) {
    private val favoritesFile = File(context.filesDir, "favorites.json")
    private val hiddenFile = File(context.filesDir, "hidden.json")

    fun favorites(): Set<String> = read(favoritesFile)

    fun toggleFavorite(mediaId: String): Set<String> = toggle(favoritesFile, mediaId)

    fun hidden(): Set<String> = read(hiddenFile)

    fun toggleHidden(mediaId: String): Set<String> = toggle(hiddenFile, mediaId)

    private fun read(file: File): Set<String> {
        if (!file.isFile) return emptySet()
        val array = JSONArray(file.readText(Charsets.UTF_8))
        return (0 until array.length()).map { array.getString(it) }.toSet()
    }

    private fun toggle(file: File, mediaId: String): Set<String> {
        val current = read(file).toMutableSet()
        if (!current.add(mediaId)) current.remove(mediaId)
        val array = JSONArray()
        current.sorted().forEach { array.put(it) }
        file.writeText(array.toString(), Charsets.UTF_8)
        return current
    }
}
