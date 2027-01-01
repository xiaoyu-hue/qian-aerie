// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

data class ChatMessage(
    val key: String,
    val text: String,
    val outgoing: Boolean,
    val time: Long,
    val status: String = "sent",
    val kind: String = "text",
    val mediaId: String = "",
    val recalled: Boolean = false,
    val read: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
    /** 服务端幂等键；key 是带发送者的复合键，网络请求与本地队列仍用原始 clientMsgId。 */
    val clientMsgId: String = key,
)

/** 单条明文上限：低于服务端 4 MB 密文上限（HPKE 与 Base64 会带来额外开销）。 */
const val MAX_TEXT_BYTES = 2 * 1024 * 1024

/**
 * 消息复合键：服务端只保证 (sender_id, client_msg_id) 唯一，配对端可以复用我方 client_msg_id。
 * 带发送者前缀后，列表 key、撤回与已读匹配都不会跨发送方串消息。
 */
fun messageKey(senderId: String, clientMsgId: String): String = "$senderId:$clientMsgId"

/** 已读回执只采纳对方发来的：回执里的 up_to_id 指向我方消息，匹配键带我方 accountId。 */
fun receiptKey(receiptSenderId: String, myAccountId: String, upToId: String): String? =
    if (receiptSenderId.isEmpty() || receiptSenderId == myAccountId || upToId.isEmpty()) {
        null
    } else {
        messageKey(myAccountId, upToId)
    }

/** 撤回键与消息键同构：只有撤回发送者自己的消息才会命中。 */
fun recallKey(recallSenderId: String, targetMsgId: String): String? =
    if (recallSenderId.isEmpty() || targetMsgId.isEmpty()) null else messageKey(recallSenderId, targetMsgId)

/** 回执上界：up_to_id 指向的那条消息之前（含）的我方消息都标记已读；纯函数便于单测。 */
fun applyReceipts(
    messages: List<ChatMessage>,
    recalled: Set<String>,
    readUpToIds: Set<String>,
): List<ChatMessage> {
    val cutoff = messages.filter { it.key in readUpToIds }.maxOfOrNull { it.time }
    return messages.map { msg ->
        val marked = if (msg.key in recalled) msg.copy(text = "", recalled = true) else msg
        val read = marked.outgoing &&
            (marked.key in readUpToIds || (cutoff != null && marked.time <= cutoff))
        if (read) marked.copy(read = true) else marked
    }
}

internal enum class SendOutcome { SENT, RETRY, PERMANENT }

internal class PermanentFailure : Exception()

internal fun isPermanentHttp(code: Int): Boolean =
    code in 400..499 && code != 401 && code != 408 && code != 429
