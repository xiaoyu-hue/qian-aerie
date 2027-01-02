// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** 崩溃日志脱敏：敏感片段替换、异常 message 不落盘与文件长度有界。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrashLogTest {
    @Test
    fun redact_replaces_urls_emails_tokens_and_long_blobs() {
        val fakeToken = "Bearer " + "z".repeat(26) + " " + "ghp_" + "q".repeat(26)
        val input = "visit https://aerie.example/k?m=secret mail me@aerie.example " +
            "$fakeToken cipher=A1B2C3D4E5F6G7H8I9J0A1B2C3D4E5F6G7H8I9J0"
        val out = CrashLog.redact(input)
        assertFalse(out.contains("secret"))
        assertFalse(out.contains("me@aerie.example"))
        assertFalse(out.contains("z".repeat(26)))
        assertFalse(out.contains("q".repeat(26)))
        assertFalse(out.contains("A1B2C3D4E5F6G7H8I9J0"))
        assertTrue(out.contains("[REDACTED_URL]"))
        assertTrue(out.contains("[REDACTED_EMAIL]"))
        assertTrue(out.contains("[REDACTED_TOKEN]"))
        assertTrue(out.contains("[REDACTED_DATA]"))
    }

    @Test
    fun written_report_omits_exception_message_and_sanitizes_thread_name() {
        val dir = File(RuntimeEnvironment.getApplication().filesDir, "crash-test")
        dir.mkdirs()
        val thread = Thread({}, "worker me@aerie.example")
        val error = IllegalStateException("私密消息内容 https://aerie.example/secret")
        val file = CrashLog.write(dir, "1.5.0", thread, error)
        val text = file.readText(Charsets.UTF_8)
        assertTrue(text.contains("version=1.5.0"))
        assertTrue(text.contains("exception=java.lang.IllegalStateException"))
        assertTrue(text.contains("[REDACTED_EMAIL]"))
        assertFalse(text.contains("私密消息内容"))
        assertFalse(text.contains("aerie.example/secret"))
        assertFalse(text.contains("me@aerie.example"))
        assertEquals(CrashLog.FILE_NAME, file.name)
        dir.deleteRecursively()
    }

    @Test
    fun deep_stack_trace_is_bounded() {
        val error = RuntimeException("boom")
        val text = CrashLog.format("1.5.0", Thread.currentThread(), error)
        assertTrue(text.length <= 16 * 1024)
        assertTrue(text.count { it == '\n' } <= 23)
    }
}
