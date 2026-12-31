// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
