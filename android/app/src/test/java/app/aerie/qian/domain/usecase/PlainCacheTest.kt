// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlainCacheTest {
    @Test
    fun same_aad_and_ciphertext_hit_cache() {
        val cache = PlainCache(maxEntries = 2, maxChars = 100)
        val key = plainCacheKey("v1|pair|a|text|m1", "cipher-1")
        cache.put(key, "你好")
        assertEquals("你好", cache.get(plainCacheKey("v1|pair|a|text|m1", "cipher-1")))
    }

    @Test
    fun different_ciphertext_with_same_ids_misses_cache() {
        val k1 = plainCacheKey("v1|pair|a|text|m1", "cipher-1")
        val k2 = plainCacheKey("v1|pair|a|text|m1", "cipher-2")
        assertNotEquals(k1, k2)
    }

    @Test
    fun different_sender_or_pair_misses_cache() {
        val mine = plainCacheKey("v1|pair|a|text|m1", "cipher")
        val peer = plainCacheKey("v1|pair|b|text|m1", "cipher")
        val otherPair = plainCacheKey("v1|pair2|a|text|m1", "cipher")
        assertNotEquals(mine, peer)
        assertNotEquals(mine, otherPair)
    }

    @Test
    fun evicts_least_recently_used_entry_beyond_entry_limit() {
        val cache = PlainCache(maxEntries = 2, maxChars = 100)
        cache.put("a", "1")
        cache.put("b", "2")
        assertEquals("1", cache.get("a"))
        cache.put("c", "3")
        assertEquals(2, cache.size())
        assertNull(cache.get("b"))
        assertEquals("1", cache.get("a"))
        assertEquals("3", cache.get("c"))
    }

    @Test
    fun evicts_when_total_chars_exceed_limit() {
        val cache = PlainCache(maxEntries = 10, maxChars = 5)
        cache.put("a", "1234")
        cache.put("b", "5678")
        assertEquals(1, cache.size())
        assertNull(cache.get("a"))
        assertEquals("5678", cache.get("b"))
    }

    @Test
    fun clear_removes_every_entry() {
        val cache = PlainCache(maxEntries = 5, maxChars = 100)
        cache.put("a", "1")
        cache.put("b", "2")
        cache.clear()
        assertEquals(0, cache.size())
        assertNull(cache.get("a"))
    }
}
