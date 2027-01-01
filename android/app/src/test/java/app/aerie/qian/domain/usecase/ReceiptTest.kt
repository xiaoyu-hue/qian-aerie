// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptTest {
    private fun msg(
        key: String,
        outgoing: Boolean,
        time: Long,
        text: String = "hi",
    ) = ChatMessage(key, text, outgoing, time)

    @Test
    fun batch_receipt_marks_every_outgoing_message_up_to_cutoff() {
        val messages = listOf(
            msg("a", true, 100),
            msg("b", true, 200),
            msg("c", true, 300),
        )
        val result = applyReceipts(messages, emptySet(), setOf("c"))
        assertTrue(result.all { it.read })
    }

    @Test
    fun peer_message_can_be_receipt_cutoff() {
        val messages = listOf(
            msg("a", true, 100),
            msg("b", true, 150),
            msg("p", false, 200),
            msg("late", true, 300),
        )
        val result = applyReceipts(messages, emptySet(), setOf("p"))
        assertTrue(result[0].read)
        assertTrue(result[1].read)
        assertFalse(result[2].read)
        assertFalse(result[3].read)
    }

    @Test
    fun peer_messages_are_never_marked_read() {
        val messages = listOf(msg("p", false, 100))
        assertFalse(applyReceipts(messages, emptySet(), setOf("p")).single().read)
    }

    @Test
    fun recall_clears_text_and_keeps_marker() {
        val messages = listOf(msg("m", true, 100, "secret"))
        val result = applyReceipts(messages, setOf("m"), emptySet()).single()
        assertTrue(result.recalled)
        assertEquals("", result.text)
    }

    @Test
    fun earlier_receipt_does_not_mark_later_message() {
        val messages = listOf(msg("a", true, 100), msg("b", true, 200))
        val result = applyReceipts(messages, emptySet(), setOf("a"))
        assertTrue(result[0].read)
        assertFalse(result[1].read)
    }

    @Test
    fun my_own_read_receipt_never_marks_my_messages_read() {
        assertNull(receiptKey(receiptSenderId = "me", myAccountId = "me", upToId = "peer-1"))
    }

    @Test
    fun peer_read_receipt_matches_my_message_key_only() {
        val myKey = receiptKey(receiptSenderId = "peer", myAccountId = "me", upToId = "m1")
        assertEquals(messageKey("me", "m1"), myKey)
        val result = applyReceipts(
            listOf(
                ChatMessage(messageKey("me", "m1"), "hi", true, 100),
                ChatMessage(messageKey("peer", "m1"), "same id", false, 150),
                ChatMessage(messageKey("me", "m2"), "later", true, 300),
            ),
            emptySet(),
            setOf(myKey!!),
        )
        assertTrue(result[0].read)
        assertFalse(result[1].read)
        assertFalse(result[2].read)
    }

    @Test
    fun recall_only_matches_message_from_same_sender() {
        val recall = recallKey("peer", "m1")!!
        val messages = listOf(
            ChatMessage(messageKey("me", "m1"), "mine", true, 100),
            ChatMessage(messageKey("peer", "m1"), "theirs", false, 150),
        )
        val result = applyReceipts(messages, setOf(recall), emptySet())
        assertEquals("mine", result[0].text)
        assertFalse(result[0].recalled)
        assertTrue(result[1].recalled)
        assertEquals("", result[1].text)
    }

    @Test
    fun same_client_msg_id_from_two_senders_produces_distinct_keys() {
        assertNotEquals(messageKey("me", "dup"), messageKey("peer", "dup"))
    }
}
