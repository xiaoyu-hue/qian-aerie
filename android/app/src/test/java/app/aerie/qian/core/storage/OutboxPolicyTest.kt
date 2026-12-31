// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import app.aerie.qian.domain.usecase.isPermanentHttp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutboxPolicyTest {
    @Test
    fun client_errors_are_permanent_except_auth_timeout_and_rate_limit() {
        assertTrue(isPermanentHttp(400))
        assertTrue(isPermanentHttp(413))
        assertTrue(isPermanentHttp(422))
        assertFalse(isPermanentHttp(401))
        assertFalse(isPermanentHttp(408))
        assertFalse(isPermanentHttp(429))
    }

    @Test
    fun server_errors_are_retryable() {
        assertFalse(isPermanentHttp(500))
        assertFalse(isPermanentHttp(503))
        assertFalse(isPermanentHttp(0))
    }

    @Test
    fun backoff_grows_and_caps_at_one_minute() {
        assertEquals(2_000L, retryDelayMs(1))
        assertEquals(4_000L, retryDelayMs(2))
        assertEquals(60_000L, retryDelayMs(6))
        assertEquals(60_000L, retryDelayMs(20))
    }
}
