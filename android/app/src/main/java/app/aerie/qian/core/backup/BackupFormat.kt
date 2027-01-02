// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.backup

import app.aerie.qian.core.crypto.Bip39Words
import app.aerie.qian.core.crypto.RecoveryPhrase
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 加密备份包格式（.aeriebackup）：
 * AERIEBK1(8) | version(1) | iv(12) | payloadLen(8) | 密文(payloadLen) | GCM tag(16)
 * 明文为若干条目：nameLen(4) | name(UTF-8) | dataLen(8) | data；内容整体用恢复密钥 24 词派生的
 * AES-256-GCM 密钥加密（与恢复密钥备份同一套 BIP39 PBKDF2-HMAC-SHA512 派生）。
 */
object BackupFormat {
    const val MAGIC = "AERIEBK1"
    const val VERSION = 1
    const val MANIFEST_NAME = "manifest.json"
    const val MEDIA_PREFIX = "media/"
    private const val IV_BYTES = 12
    private const val TAG_BYTES = 16
    private const val HEADER_BYTES = 8 + 1 + IV_BYTES + 8
    private const val CHUNK = 16 * 1024
    private const val MAX_NAME = 256
    private const val MAX_MANIFEST = 64 * 1024

    data class Manifest(
        val createdAt: Long,
        val appVersion: String,
        val publicKeyB64: String,
        val envelopes: Int,
        val media: Int,
        val favorites: Int,
        val hidden: Int,
        val anniversaries: Int,
    )

    class Entry(val name: String, val size: Long, val write: (OutputStream) -> Unit)

    fun write(out: OutputStream, phrase: String, manifest: Manifest, entries: List<Entry>) {
        require(RecoveryPhrase.isValid(phrase, Bip39Words.words)) { "恢复密钥不正确" }
        val key = SecretKeySpec(RecoveryPhrase.toSeed(phrase), "AES")
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val manifestBytes = manifestToJson(manifest).toString().toByteArray(Charsets.UTF_8)
        val all = entries + Entry(MANIFEST_NAME, manifestBytes.size.toLong()) { it.write(manifestBytes) }
        val payloadLen = all.sumOf { 4L + it.name.toByteArray(Charsets.UTF_8).size + 8L + it.size }
        out.write(MAGIC.toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(VERSION.toByte()))
        out.write(iv)
        out.write(ByteBuffer.allocate(8).putLong(payloadLen).array())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
        val sink = CipherSink(out, cipher)
        all.forEach { entry ->
            val name = entry.name.toByteArray(Charsets.UTF_8)
            sink.write(ByteBuffer.allocate(4).putInt(name.size).array())
            sink.write(name)
            sink.write(ByteBuffer.allocate(8).putLong(entry.size).array())
            entry.write(sink)
        }
        out.write(cipher.doFinal())
        out.flush()
    }

    /** 读回整个备份包并验证 GCM 校验标记；口令错误、文件被改或结构不完整都会抛异常。 */
    fun verify(input: InputStream, phrase: String): Manifest {
        require(RecoveryPhrase.isValid(phrase, Bip39Words.words)) { "恢复密钥不正确" }
        val header = readFully(input, HEADER_BYTES)
        require(String(header.copyOfRange(0, 8), Charsets.US_ASCII) == MAGIC) { "不是栖安加密备份文件" }
        require(header[8].toInt() == VERSION) { "不支持的备份文件版本" }
        val iv = header.copyOfRange(9, 9 + IV_BYTES)
        val payloadLen = ByteBuffer.wrap(header, 9 + IV_BYTES, 8).long
        require(payloadLen >= 0) { "备份文件格式不正确" }
        val key = SecretKeySpec(RecoveryPhrase.toSeed(phrase), "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
        val plain = DecryptingStream(input, cipher, payloadLen)
        var manifest: Manifest? = null
        var mediaCount = 0
        while (true) {
            val head = readOrNull(plain, 4) ?: break
            val nameLen = ByteBuffer.wrap(head).int
            require(nameLen in 1..MAX_NAME) { "备份文件条目异常" }
            val name = String(readFully(plain, nameLen), Charsets.UTF_8)
            val size = ByteBuffer.wrap(readFully(plain, 8)).long
            require(size >= 0) { "备份文件条目异常" }
            if (name == MANIFEST_NAME) {
                require(size <= MAX_MANIFEST) { "备份清单过大" }
                manifest = manifestFromJson(String(readFully(plain, size.toInt()), Charsets.UTF_8))
            } else {
                skipFully(plain, size)
                if (name.startsWith(MEDIA_PREFIX)) mediaCount++
            }
        }
        plain.verifyTag()
        val result = manifest ?: throw IllegalArgumentException("备份文件缺少清单")
        require(mediaCount == result.media) { "备份照片数与清单不一致" }
        return result
    }

    private fun manifestToJson(m: Manifest) = JSONObject().apply {
        put("format", VERSION)
        put("created_at", m.createdAt)
        put("app_version", m.appVersion)
        put("public_key", m.publicKeyB64)
        put("envelopes", m.envelopes)
        put("media", m.media)
        put("favorites", m.favorites)
        put("hidden", m.hidden)
        put("anniversaries", m.anniversaries)
    }

    private fun manifestFromJson(text: String): Manifest {
        val o = JSONObject(text)
        require(o.optInt("format", 0) == VERSION) { "不支持的备份清单版本" }
        return Manifest(
            createdAt = o.getLong("created_at"),
            appVersion = o.getString("app_version"),
            publicKeyB64 = o.getString("public_key"),
            envelopes = o.getInt("envelopes"),
            media = o.getInt("media"),
            favorites = o.getInt("favorites"),
            hidden = o.getInt("hidden"),
            anniversaries = o.getInt("anniversaries"),
        )
    }

    private fun readOrNull(input: InputStream, count: Int): ByteArray? {
        val first = input.read()
        if (first < 0) return null
        val buffer = ByteArray(count)
        buffer[0] = first.toByte()
        readInto(input, buffer, 1, count - 1)
        return buffer
    }

    private fun readFully(input: InputStream, count: Int): ByteArray {
        val buffer = ByteArray(count)
        readInto(input, buffer, 0, count)
        return buffer
    }

    private fun readInto(input: InputStream, buffer: ByteArray, offset: Int, count: Int) {
        var done = 0
        while (done < count) {
            val n = input.read(buffer, offset + done, count - done)
            if (n <= 0) throw IOException("备份文件不完整")
            done += n
        }
    }

    private fun skipFully(input: InputStream, count: Long) {
        var left = count
        val scratch = ByteArray(CHUNK)
        while (left > 0) {
            val n = input.read(scratch, 0, minOf(left, scratch.size.toLong()).toInt())
            if (n <= 0) throw IOException("备份文件不完整")
            left -= n
        }
    }

    private class CipherSink(private val out: OutputStream, private val cipher: Cipher) : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            val encrypted = cipher.update(b, off, len)
            if (encrypted != null && encrypted.isNotEmpty()) out.write(encrypted)
        }

        override fun close() = Unit
    }

    /** 流式解密：按 payloadLen 读取密文并输出明文，最后读 16 字节校验标记并验证。 */
    private class DecryptingStream(
        private val input: InputStream,
        private val cipher: Cipher,
        private var remaining: Long,
    ) : InputStream() {
        private var buffer = ByteArray(0)
        private var pos = 0
        private var finalized = false

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos >= buffer.size) {
                if (remaining > 0) {
                    val chunk = ByteArray(minOf(CHUNK.toLong(), remaining).toInt())
                    val n = input.read(chunk)
                    if (n <= 0) throw IOException("备份文件不完整")
                    remaining -= n
                    buffer = cipher.update(chunk, 0, n) ?: ByteArray(0)
                    pos = 0
                } else if (!finalized) {
                    finalized = true
                    val tag = readFully(input, TAG_BYTES)
                    buffer = cipher.doFinal(tag) ?: ByteArray(0)
                    pos = 0
                } else {
                    return -1
                }
            }
            val n = minOf(len, buffer.size - pos)
            System.arraycopy(buffer, pos, b, off, n)
            pos += n
            return n
        }

        fun verifyTag() {
            val scratch = ByteArray(CHUNK)
            while (read(scratch, 0, scratch.size) > 0) Unit
            if (!finalized) throw IOException("备份文件不完整")
        }
    }
}
