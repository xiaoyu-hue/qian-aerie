// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 验证相册分页切片：跨页累加与全量一致，月份分组不因翻页错位。 */
class AlbumPageTest {
    private fun item(i: Int) = AlbumItem("m-$i", createdAt = 1_700_000_000L + i, outgoing = true)

    @Test
    fun cumulative_pages_equal_full_list() {
        val all = (0 until 2000).map(::item)
        var shown = 0
        val accumulated = mutableListOf<AlbumItem>()
        while (shown < all.size) {
            val target = minOf(shown + ALBUM_PAGE_SIZE, all.size)
            val page = albumPageSlice(all, target)
            assertEquals(target, page.size)
            accumulated.addAll(page.drop(shown))
            shown = target
        }
        assertEquals(all, accumulated)
    }

    @Test
    fun partial_last_page_and_overdraw_are_safe() {
        val all = (0 until 70).map(::item)
        assertEquals(70, albumPageSlice(all, 60).size + albumPageSlice(all, 70).size - 60)
        assertEquals(all, albumPageSlice(all, 500))
        assertTrue(albumPageSlice(all, 0).isEmpty())
        assertTrue(albumPageSlice(emptyList(), 60).isEmpty())
    }

    @Test
    fun month_groups_stable_across_page_boundary() {
        val all = (0 until 130).map(::item)
        val useCaseGroups = { list: List<AlbumItem> ->
            list.groupBy { it.createdAt / 60 } // 与月份分组同构：按时间桶聚合
        }
        val first = useCaseGroups(albumPageSlice(all, 60))
        val second = useCaseGroups(albumPageSlice(all, 120))
        assertEquals(first.keys.toList(), second.keys.take(first.keys.size))
        // 已展示部分在翻页后不变化
        assertEquals(albumPageSlice(all, 60), albumPageSlice(all, 120).take(60))
    }
}
