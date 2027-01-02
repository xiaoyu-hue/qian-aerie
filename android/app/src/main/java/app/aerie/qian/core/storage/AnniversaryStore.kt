// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class AnniversaryItem(
    val id: Long,
    val name: String,
    val year: Int,
    val month: Int,
    val day: Int,
)

/** 纪念日本地存储：JSON 文件 + 原子替换，与信封缓存同一套写法。 */
class AnniversaryStore(context: Context) {
    private val file = File(context.filesDir, "anniversaries.json")
    private val lock = Any()

    fun load(): List<AnniversaryItem> = synchronized(lock) {
        if (!file.exists()) return@synchronized emptyList()
        val array = runCatching { JSONArray(file.readText(Charsets.UTF_8)) }.getOrElse {
            file.renameTo(File(file.parentFile, "anniversaries.json.bad"))
            return@synchronized emptyList()
        }
        (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                AnniversaryItem(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    year = o.getInt("year"),
                    month = o.getInt("month"),
                    day = o.getInt("day"),
                )
            }.getOrNull()
        }
    }

    fun add(name: String, year: Int, month: Int, day: Int): AnniversaryItem = synchronized(lock) {
        val nextId = (load().maxOfOrNull { it.id } ?: 0L) + 1
        val item = AnniversaryItem(nextId, name.trim(), year, month, day)
        writeAll(load() + item)
        item
    }

    fun remove(id: Long) = synchronized(lock) {
        writeAll(load().filterNot { it.id == id })
    }

    /** 导入备份的纪念日：按 id 去重，本机已有条目优先保留。 */
    fun importItems(incoming: List<AnniversaryItem>): Int = synchronized(lock) {
        val current = load()
        val known = current.map { it.id }.toSet()
        val added = incoming.filter { it.id !in known && it.month in 1..12 && it.day in 1..31 }
        if (added.isNotEmpty()) writeAll(current + added)
        added.size
    }

    fun clear() = synchronized(lock) {
        file.delete()
        File(file.parentFile, "anniversaries.json.tmp").delete()
        File(file.parentFile, "anniversaries.json.bad").delete()
    }

    private fun writeAll(all: List<AnniversaryItem>) {
        val array = JSONArray()
        all.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("year", it.year)
                    .put("month", it.month)
                    .put("day", it.day),
            )
        }
        val tmp = File(file.parentFile, "anniversaries.json.tmp")
        tmp.writeText(array.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(array.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }
}
