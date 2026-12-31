// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactionTest {
    @Test
    fun password_is_redacted_from_login_body() {
        val body = """{"email":"a@example.com","password":"hunter2"}"""
        val out = redactSensitive(body)
        assertFalse(out.contains("hunter2"))
        assertTrue(out.contains("\"password\":\"***\""))
        assertTrue(out.contains("a@example.com"))
    }

    @Test
    fun token_and_refresh_token_are_redacted() {
        val body = """{"token":"abc.def","refresh_token":"xyz","nested":{"token":"inner"}}"""
        val out = redactSensitive(body)
        assertFalse(out.contains("abc.def"))
        assertFalse(out.contains("xyz"))
        assertFalse(out.contains("inner"))
        assertEquals(3, Regex("\\*\\*\\*").findAll(out).count())
    }

    @Test
    fun escaped_quote_in_password_is_handled() {
        val body = """{"password":"pa\"ss","email":"a@b.c"}"""
        val out = redactSensitive(body)
        assertFalse(out.contains("pa\\\"ss"))
        assertTrue(out.contains("\"email\":\"a@b.c\""))
    }

    @Test
    fun plain_text_and_empty_string_are_unchanged() {
        assertEquals("", redactSensitive(""))
        assertEquals("{\"kind\":\"text\"}", redactSensitive("{\"kind\":\"text\"}"))
    }
}
