// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object RecoveryPhrase {
    const val WordCount = 24
    private const val Salt = "mnemonic"
    private const val Iterations = 2048
    private const val SeedBytes = 32

    fun generate(wordList: List<String>): String {
        require(wordList.size == 2048) { "BIP39 词表必须为 2048 词" }
        val entropy = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return entropyToPhrase(entropy, wordList)
    }

    fun isValid(phrase: String, wordList: List<String>): Boolean {
        if (wordList.size != 2048) return false
        val words = phrase.trim().split(Regex("\\s+"))
        if (words.size != WordCount) return false
        val indices = words.map { wordList.indexOf(it) }
        if (indices.any { it < 0 }) return false
        val bits = indices.flatMap { index -> (10 downTo 0).map { (index shr it) and 1 } }
        val entropyBits = bits.take(256)
        val checksumBits = bits.drop(256)
        val entropy = ByteArray(32)
        entropyBits.forEachIndexed { i, bit ->
            if (bit == 1) entropy[i / 8] = (entropy[i / 8].toInt() or (1 shl (7 - (i % 8)))).toByte()
        }
        val expected = MessageDigest.getInstance("SHA-256").digest(entropy).first()
        val expectedBits = (7 downTo 0).map { (expected.toInt() shr it) and 1 }
        return checksumBits == expectedBits
    }

    fun toSeed(phrase: String): ByteArray {
        val spec = PBEKeySpec(
            phrase.trim().lowercase().toCharArray(),
            Salt.toByteArray(Charsets.UTF_8),
            Iterations,
            SeedBytes * 8,
        )
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512")
            .generateSecret(spec)
            .encoded
            .copyOf(SeedBytes)
    }

    private fun entropyToPhrase(entropy: ByteArray, wordList: List<String>): String {
        val checksum = MessageDigest.getInstance("SHA-256").digest(entropy).first()
        val bits = toBits(entropy) + toBits(byteArrayOf(checksum))
        return (0 until WordCount).joinToString(" ") { i ->
            wordList[chunk(bits, i * 11, 11)]
        }
    }

    private fun toBits(data: ByteArray): List<Int> =
        data.flatMap { byte -> (7 downTo 0).map { (byte.toInt() shr it) and 1 } }

    private fun chunk(bits: List<Int>, start: Int, size: Int): Int =
        (start until start + size).fold(0) { acc, i -> (acc shl 1) or bits[i] }
}
