// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.IdentityKeyPair
import app.aerie.qian.core.storage.Outbox
import app.aerie.qian.core.storage.OutboxItem
import org.json.JSONObject

/** 把发件箱中尚未落入信封表的条目投影为聊天消息（待上传图片、待发送文字与媒体）。 */
internal fun appendOutbox(
    outbox: Outbox,
    myAccountId: String,
    identity: IdentityKeyPair,
    result: MutableList<ChatMessage>,
    decrypt: (String, String) -> String?,
) {
    val now = System.currentTimeMillis()
    outbox.all().forEach { item ->
        val key = messageKey(myAccountId, item.clientMsgId)
        // 待上传图片：密钥元数据还没生成，用 clientMsgId 作为本地展示键
        if (item.kind == "media_upload") {
            result.add(
                ChatMessage(
                    key, "", true, now, statusOf(item, now), "media", item.clientMsgId,
                    width = item.width, height = item.height, clientMsgId = item.clientMsgId,
                )
            )
            return@forEach
        }
        // 已读/撤回回执在发件箱里排队时不是聊天气泡，不能按正文渲染
        if (item.kind != "text" && item.kind != "media") return@forEach
        val plain = decrypt(item.selfCiphertextB64, item.aad) ?: return@forEach
        if (result.any { it.key == key }) return@forEach
        val text = if (item.kind == "media") "" else plain
        val mediaId = if (item.kind == "media") {
            runCatching { JSONObject(plain).getString("media_id") }.getOrDefault("")
        } else ""
        result.add(
            ChatMessage(
                key, text, true, now,
                statusOf(item, now), item.kind, mediaId,
                clientMsgId = item.clientMsgId,
            )
        )
    }
}

private fun statusOf(item: OutboxItem, now: Long): String =
    if (item.permanent || (item.attempts > 0 && item.nextRetryAt > now)) "failed" else "sending"
