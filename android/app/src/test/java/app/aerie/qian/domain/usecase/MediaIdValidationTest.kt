// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.storage.isValidMediaId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaIdValidationTest {
    @Test
    fun accepts_server_sha256_and_uuid_ids() {
        assertTrue(isValidMediaId("a".repeat(64)))
        assertTrue(isValidMediaId("550e8400-e29b-41d4-a716-446655440000"))
        assertTrue(isValidMediaId("c550e8400e29b41d4a716446655440000"))
    }

    @Test
    fun rejects_path_traversal_and_separators() {
        assertFalse(isValidMediaId("../secret"))
        assertFalse(isValidMediaId("..\\secret"))
        assertFalse(isValidMediaId("a/b"))
        assertFalse(isValidMediaId("a.b"))
        assertFalse(isValidMediaId(""))
        assertFalse(isValidMediaId("a".repeat(65)))
    }
}
