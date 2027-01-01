// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import org.junit.Assert.assertEquals
import org.junit.Test

class JsonErrorTest {
    @Test
    fun unified_code_message_shape_reads_message() {
        assertEquals(
            "会话无效或已过期",
            Json.errorMessage("{\"code\":\"unauthorized\",\"message\":\"会话无效或已过期\"}"),
        )
    }

    @Test
    fun legacy_detail_shape_reads_detail_instead_of_raw_json() {
        assertEquals("需要 Bearer 令牌", Json.errorMessage("{\"detail\":\"需要 Bearer 令牌\"}"))
    }

    @Test
    fun non_json_body_falls_back_to_raw_text() {
        assertEquals("Bad Gateway", Json.errorMessage("Bad Gateway"))
    }

    @Test
    fun json_without_known_fields_falls_back_to_raw_text() {
        assertEquals("{\"error\":\"x\"}", Json.errorMessage("{\"error\":\"x\"}"))
    }
}
