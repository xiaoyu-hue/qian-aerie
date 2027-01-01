// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import java.security.MessageDigest

/** 已解密明文缓存上限：条数与字符总量（约 8 MB UTF-16）。 */
internal const val MAX_PLAIN_CACHE_ENTRIES = 500
internal const val MAX_PLAIN_CACHE_CHARS = 4_000_000

/**
 * 缓存键 = AAD + 密文 SHA-256。AAD 已含 pairId/senderId/kind/clientMsgId，
 * 密文摘要保证同一键下不会拿旧明文顶替新密文（例如配对端撞 client_msg_id）。
 */
internal fun plainCacheKey(aad: String, encoded: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(encoded.toByteArray(Charsets.UTF_8))
    val hex = buildString(digest.size * 2) {
        for (b in digest) {
            val v = b.toInt() and 0xFF
            append(HEX[v ushr 4])
            append(HEX[v and 0x0F])
        }
    }
    return "$aad|$hex"
}

private const val HEX = "0123456789abcdef"

/** 线程安全的 LRU 明文缓存：按访问顺序淘汰，支持整体清空（退出登录/重新配对）。 */
internal class PlainCache(
    private val maxEntries: Int = MAX_PLAIN_CACHE_ENTRIES,
    private val maxChars: Int = MAX_PLAIN_CACHE_CHARS,
) {
    private val map = LinkedHashMap<String, String>(16, 0.75f, true)
    private var chars = 0

    @Synchronized
    fun get(key: String): String? = map[key]

    @Synchronized
    fun put(key: String, value: String) {
        map.remove(key)?.let { chars -= it.length }
        map[key] = value
        chars += value.length
        val iterator = map.entries.iterator()
        while (iterator.hasNext() && (map.size > maxEntries || chars > maxChars)) {
            val entry = iterator.next()
            iterator.remove()
            chars -= entry.value.length
        }
    }

    @Synchronized
    fun clear() {
        map.clear()
        chars = 0
    }

    @Synchronized
    fun size(): Int = map.size
}
