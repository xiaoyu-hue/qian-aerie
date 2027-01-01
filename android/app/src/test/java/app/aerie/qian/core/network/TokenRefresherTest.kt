// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenRefresherTest {
    @Test
    fun `刷新成功则更新令牌并返回新值`() {
        var stored = "old"
        var refreshedWith: String? = null
        val refresher = TokenRefreshCoordinator(
            currentToken = { stored },
            updateToken = { stored = it },
            refreshCall = { old ->
                refreshedWith = old
                "new"
            },
        )
        assertEquals("new", refresher.newTokenFor("old"))
        assertEquals("old", refreshedWith)
        assertEquals("new", stored)
    }

    @Test
    fun `其他线程已刷新过则直接复用不再请求`() {
        var stored = "fresh"
        var calls = 0
        val refresher = TokenRefreshCoordinator(
            currentToken = { stored },
            updateToken = { stored = it },
            refreshCall = {
                calls++
                null
            },
        )
        assertEquals("fresh", refresher.newTokenFor("stale"))
        assertEquals(0, calls)
    }

    @Test
    fun `刷新失败返回null且不改本机令牌`() {
        var stored = "old"
        val refresher = TokenRefreshCoordinator(
            currentToken = { stored },
            updateToken = { stored = it },
            refreshCall = { null },
        )
        assertNull(refresher.newTokenFor("old"))
        assertEquals("old", stored)
    }

    @Test
    fun `仅401且未超重试上限才重试`() {
        val refresher = TokenRefreshCoordinator({ "old" }, {}, { null })
        assertTrue(refresher.shouldRetry(401, 0))
        assertTrue(refresher.shouldRetry(401, 1))
        assertFalse(refresher.shouldRetry(401, 2))
        assertFalse(refresher.shouldRetry(403, 0))
        assertFalse(refresher.shouldRetry(500, 0))
    }

    @Test
    fun `刷新响应解析`() {
        assertEquals("t123", extractToken("""{"token":"t123"}"""))
        assertNull(extractToken("""{"token":""}"""))
        assertNull(extractToken("""{"error":"x"}"""))
        assertNull(extractToken("not-json"))
    }
}
