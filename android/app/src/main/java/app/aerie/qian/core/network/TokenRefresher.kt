// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import org.json.JSONObject

/**
 * 会话令牌自动刷新的决策逻辑，独立于 OkHttp 以便 JVM 单元测试。
 * 约定：401 时先比对当前令牌——若已被其他并发请求刷新过，直接复用新令牌，
 * 否则调用一次刷新接口；刷新失败返回 null，调用方不得重试。
 */
class TokenRefreshCoordinator(
    private val currentToken: () -> String,
    private val updateToken: (String) -> Unit,
    private val refreshCall: (oldToken: String) -> String?,
) {
    private val lock = Any()

    /** 为失败的请求算出应使用的令牌；null 表示无法恢复，上层放弃重试。 */
    fun newTokenFor(failedToken: String?): String? = synchronized(lock) {
        val current = currentToken()
        if (current.isNotEmpty() && current != failedToken) return current
        val fresh = refreshCall(failedToken ?: current) ?: return null
        updateToken(fresh)
        fresh
    }

    /** 重试上限：原始请求 + 一次刷新重试。 */
    fun shouldRetry(code: Int, priorResponses: Int): Boolean =
        code == 401 && priorResponses < 2
}

/** 从刷新响应 JSON 中取新令牌；格式异常返回 null。 */
fun extractToken(json: String): String? = try {
    JSONObject(json).optString("token").takeIf { it.isNotEmpty() }
} catch (_: Exception) {
    null
}
