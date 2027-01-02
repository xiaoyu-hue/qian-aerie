// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import org.json.JSONArray
import java.io.File

/**
 * 相册的收藏与隐藏标记（SQLite 表 album_flags），只存 mediaId，不含图片或明文。
 * 旧版 favorites.json / hidden.json 首次打开时迁入并改名 .migrated。
 */
class AlbumStore(
    context: Context,
    private val db: AerieDatabase = AerieDatabase(context),
) {
    private val filesDir = context.applicationContext.filesDir
    private val lock = Any()

    init {
        synchronized(lock) {
            migrateFile("favorites.json", "favorite")
            migrateFile("hidden.json", "hidden")
        }
    }

    fun favorites(): Set<String> = synchronized(lock) { read("favorite") }

    fun toggleFavorite(mediaId: String): Set<String> = synchronized(lock) { toggle("favorite", mediaId) }

    fun hidden(): Set<String> = synchronized(lock) { read("hidden") }

    fun toggleHidden(mediaId: String): Set<String> = synchronized(lock) { toggle("hidden", mediaId) }

    /** 导入备份的收藏/隐藏标记：只新增，不覆盖本机已有状态；返回新增的收藏数与隐藏数。 */
    fun importFlags(favorites: Set<String>, hidden: Set<String>): Pair<Int, Int> = synchronized(lock) {
        val favBefore = read("favorite").size
        val hidBefore = read("hidden").size
        db.writableDatabase.transaction {
            (favorites.map { "favorite" to it } + hidden.map { "hidden" to it }).forEach { (kind, id) ->
                val values = ContentValues().apply {
                    put("kind", kind)
                    put("media_id", id)
                }
                insertWithOnConflict(
                    "album_flags",
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_IGNORE,
                )
            }
        }
        (read("favorite").size - favBefore) to (read("hidden").size - hidBefore)
    }

    fun clear() = synchronized(lock) {
        db.writableDatabase.delete("album_flags", null, null)
        listOf("favorites.json", "hidden.json").forEach { name ->
            listOf("", ".bad", ".migrated", ".tmp").forEach { suffix ->
                File(filesDir, "$name$suffix").delete()
            }
        }
    }

    private fun read(kind: String): Set<String> {
        val result = mutableSetOf<String>()
        db.readableDatabase.rawQuery(
            "SELECT media_id FROM album_flags WHERE kind=? ORDER BY media_id",
            arrayOf(kind),
        ).use { c ->
            while (c.moveToNext()) result.add(c.getString(0))
        }
        return result
    }

    private fun toggle(kind: String, mediaId: String): Set<String> {
        val writable = db.writableDatabase
        val exists = writable.rawQuery(
            "SELECT 1 FROM album_flags WHERE kind=? AND media_id=?",
            arrayOf(kind, mediaId),
        ).use { it.moveToFirst() }
        if (exists) {
            writable.delete("album_flags", "kind=? AND media_id=?", arrayOf(kind, mediaId))
        } else {
            val values = ContentValues().apply {
                put("kind", kind)
                put("media_id", mediaId)
            }
            writable.insertWithOnConflict(
                "album_flags",
                null,
                values,
                SQLiteDatabase.CONFLICT_IGNORE,
            )
        }
        return read(kind)
    }

    private fun migrateFile(name: String, kind: String) {
        val file = File(filesDir, name)
        if (!file.exists()) return
        val array = runCatching { JSONArray(file.readText(Charsets.UTF_8)) }.getOrNull()
        if (array == null) {
            file.renameTo(File(filesDir, "$name.bad"))
            return
        }
        db.writableDatabase.transaction {
            (0 until array.length()).forEach { i ->
                val mediaId = runCatching { array.getString(i) }.getOrNull() ?: return@forEach
                val values = ContentValues().apply {
                    put("kind", kind)
                    put("media_id", mediaId)
                }
                insertWithOnConflict(
                    "album_flags",
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_IGNORE,
                )
            }
        }
        file.renameTo(File(filesDir, "$name.migrated"))
    }
}
