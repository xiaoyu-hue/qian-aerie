// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 完整性自检的指纹归一化与比对逻辑测试（不触达 PackageManager）。 */
class IntegrityCheckTest {
    // docs/RELEASE_SIGNING.md 记录的正式证书指纹（带冒号大写形式）
    private val documented =
        "90:03:A3:29:2B:16:90:AC:00:A7:65:37:50:25:94:FB:A4:50:F7:08:37:72:9A:7D:B7:C9:5E:22:55:E2:B2:F8"

    @Test
    fun embedded_fingerprint_matches_documented_value() {
        assertEquals(
            "9003a3292b1690ac00a76537502594fba450f70837729a7db7c95e2255e2b2f8",
            IntegrityCheck.RELEASE_CERT_SHA256,
        )
        assertEquals(IntegrityCheck.normalize(documented), IntegrityCheck.RELEASE_CERT_SHA256)
    }

    @Test
    fun normalize_strips_colons_spaces_and_uppercase() {
        assertEquals("00aabb", IntegrityCheck.normalize("00:AA:BB"))
        assertEquals("00aabb", IntegrityCheck.normalize("00 aa bb"))
        assertEquals("00aabb", IntegrityCheck.normalize("00AaBb"))
    }

    @Test
    fun trusted_match_is_format_insensitive() {
        assertTrue(IntegrityCheck.isTrusted(documented, setOf(IntegrityCheck.RELEASE_CERT_SHA256)))
        assertTrue(
            IntegrityCheck.isTrusted(
                " " + IntegrityCheck.RELEASE_CERT_SHA256.uppercase() + " ",
                setOf(documented),
            ),
        )
    }

    @Test
    fun unknown_or_null_fingerprint_is_rejected() {
        assertFalse(IntegrityCheck.isTrusted(null, setOf(IntegrityCheck.RELEASE_CERT_SHA256)))
        assertFalse(
            IntegrityCheck.isTrusted(
                "0".repeat(64),
                setOf(IntegrityCheck.RELEASE_CERT_SHA256),
            ),
        )
        assertFalse(IntegrityCheck.isTrusted(documented, emptySet()))
    }

    @Test
    fun embedded_fingerprint_is_64_hex_characters() {
        assertTrue(IntegrityCheck.RELEASE_CERT_SHA256.matches(Regex("^[0-9a-f]{64}$")))
    }
}
