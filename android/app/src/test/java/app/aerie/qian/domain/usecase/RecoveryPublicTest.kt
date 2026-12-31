// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.IdentityKey
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryPublicTest {
    @Test
    fun matching_public_key_is_accepted() {
        val pair = IdentityKey.generate()
        assertTrue(
            RecoveryUseCase.matchesExpectedPublic(
                pair.privateKey,
                IdentityKey.toBase64(pair.publicKey),
            ),
        )
    }

    @Test
    fun other_public_key_is_rejected() {
        val pair = IdentityKey.generate()
        val other = IdentityKey.generate()
        assertFalse(
            RecoveryUseCase.matchesExpectedPublic(
                pair.privateKey,
                IdentityKey.toBase64(other.publicKey),
            ),
        )
    }

    @Test
    fun malformed_public_key_is_rejected_without_throwing() {
        val pair = IdentityKey.generate()
        assertFalse(RecoveryUseCase.matchesExpectedPublic(pair.privateKey, "not-base64!!"))
        assertFalse(RecoveryUseCase.matchesExpectedPublic(ByteArray(3), IdentityKey.toBase64(pair.publicKey)))
    }
}
