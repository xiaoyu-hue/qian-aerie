// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.security

import android.content.Context
import java.io.File

/**
 * 崩溃日志脱敏：仅本机落盘，不上传、不记录异常 message（可能含邮件正文、密文或恢复密钥）。
 * 只写版本、线程名、异常类名与有限栈帧，并对 URL、邮箱、令牌与长编码串做替换。
 */
object CrashLog {
    const val FILE_NAME = "crash-redacted.txt"
    private const val MAX_CHARS = 16 * 1024
    private const val MAX_FRAMES = 20
    private val URL = Regex("https?://[^\\s\"'<>]+")
    private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val TOKEN = Regex(
        "(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|Bearer\\s+[A-Za-z0-9._~+/-]+=*)",
    )
    private val LONG_BLOB = Regex("[A-Za-z0-9+/=_-]{40,}")

    /** 纯函数：把可能出现在崩溃上下文中的敏感片段替换为占位符。 */
    fun redact(text: String): String {
        var out = text
        out = URL.replace(out, "[REDACTED_URL]")
        out = EMAIL.replace(out, "[REDACTED_EMAIL]")
        out = TOKEN.replace(out, "[REDACTED_TOKEN]")
        out = LONG_BLOB.replace(out, "[REDACTED_DATA]")
        return out
    }

    /** 组装不含 exception message 的脱敏报告；调用者还需保证长度有界。 */
    fun format(version: String, thread: Thread, error: Throwable): String {
        val lines = ArrayList<String>(MAX_FRAMES + 4)
        lines.add("version=$version")
        lines.add("thread=${redact(thread.name)}")
        lines.add("exception=${redact(error.javaClass.name)}")
        error.stackTrace.take(MAX_FRAMES).forEach { frame ->
            lines.add(
                "at ${redact(frame.className)}.${redact(frame.methodName)}" +
                    "(${redact(frame.fileName ?: "unknown")}:${frame.lineNumber})",
            )
        }
        return lines.joinToString("\n").take(MAX_CHARS)
    }

    /** 安装默认崩溃处理器；写入失败也不影响原有崩溃流程。 */
    fun install(context: Context, version: String) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val dir = context.applicationContext.filesDir
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(dir, version, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun write(dir: File, version: String, thread: Thread, error: Throwable): File {
        val file = File(dir, FILE_NAME)
        file.writeText(format(version, thread, error), Charsets.UTF_8)
        return file
    }
}
