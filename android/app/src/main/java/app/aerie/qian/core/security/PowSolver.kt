// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.security

import org.json.JSONObject
import java.security.MessageDigest
import java.util.Base64

/**
 * ALTCHA v2 协议（SHA-256 迭代派生）的工作量证明求解器。
 *
 * 协议：password = nonce || uint32_be(counter)；derived = 迭代 SHA-256(cost 次)；
 * 找到使 derived 前缀匹配 keyPrefix 的最小 counter 后，返回 base64(JSON(challenge, solution))。
 */
object PowSolver {
    private const val MAX_COUNTER = 5_000_000

    fun solve(challengeJson: String, timeoutMs: Long = 15_000L): String? = runCatching {
        solveOrThrow(JSONObject(challengeJson), timeoutMs)
    }.getOrNull()

    private fun solveOrThrow(challenge: JSONObject, timeoutMs: Long): String? {
        val params = challenge.getJSONObject("parameters")
        if (params.getString("algorithm").uppercase() != "SHA-256") return null
        val cost = params.getInt("cost").coerceAtLeast(1)
        val keyLength = params.optInt("keyLength", 32).coerceIn(1, 64)
        val prefix = hexToBytes(params.getString("keyPrefix").lowercase())
        if (prefix.isEmpty()) return null
        val nonce = hexToBytes(params.getString("nonce"))
        val salt = hexToBytes(params.getString("salt"))
        val digest = MessageDigest.getInstance("SHA-256")
        val password = ByteArray(nonce.size + 4)
        nonce.copyInto(password)
        val started = System.nanoTime()

        for (counter in 0..MAX_COUNTER) {
            if (counter and 0xff == 0 && started.elapsedMs() > timeoutMs) return null
            password[nonce.size] = (counter ushr 24).toByte()
            password[nonce.size + 1] = (counter ushr 16).toByte()
            password[nonce.size + 2] = (counter ushr 8).toByte()
            password[nonce.size + 3] = counter.toByte()
            val derived = derive(digest, salt, password, cost, keyLength)
            if (matches(derived, prefix)) {
                val solution = JSONObject()
                    .put("counter", counter)
                    .put("derivedKey", bytesToHex(derived))
                    .put("time", started.elapsedMs().toDouble())
                val payload = JSONObject()
                    .put("challenge", challenge)
                    .put("solution", solution)
                return Base64.getEncoder().encodeToString(payload.toString().toByteArray(Charsets.UTF_8))
            }
        }
        return null
    }

    private fun derive(
        digest: MessageDigest,
        salt: ByteArray,
        password: ByteArray,
        cost: Int,
        keyLength: Int,
    ): ByteArray {
        val initial = ByteArray(salt.size + password.size)
        salt.copyInto(initial)
        password.copyInto(initial, salt.size)
        var out = digest.digest(initial)
        repeat(cost - 1) { out = digest.digest(out) }
        return if (out.size >= keyLength) out.copyOf(keyLength) else out
    }

    private fun matches(derived: ByteArray, prefix: ByteArray): Boolean {
        if (prefix.size > derived.size) return false
        for (i in prefix.indices) {
            if (derived[i] != prefix[i]) return false
        }
        return true
    }

    private fun Long.elapsedMs(): Long = (System.nanoTime() - this) / 1_000_000

    private fun hexToBytes(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "hex 长度非法" }
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append(String.format("%02x", b))
        return sb.toString()
    }
}
