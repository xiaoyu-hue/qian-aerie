// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.backup

import app.aerie.qian.core.crypto.Bip39Words
import app.aerie.qian.core.crypto.RecoveryPhrase
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 备份包流式读取器：逐个返回明文条目，调用 finish() 才验证 GCM 校验标记。
 * 导入时须先把全部条目读完且验证通过，再向本机写入，防止篡改包造成半写入。
 */
class BackupReader(input: InputStream, phrase: String) {
    private val plain: BackupFormat.DecryptingStream
    private var currentRemaining = 0L
    private var finished = false

    init {
        require(RecoveryPhrase.isValid(phrase, Bip39Words.words)) { "恢复密钥不正确" }
        val header = BackupFormat.readFully(input, BackupFormat.HEADER_BYTES)
        require(String(header.copyOfRange(0, 8), Charsets.US_ASCII) == BackupFormat.MAGIC) {
            "不是栖安加密备份文件"
        }
        require(header[8].toInt() == BackupFormat.VERSION) { "不支持的备份文件版本" }
        val iv = header.copyOfRange(9, 9 + BackupFormat.IV_BYTES)
        val payloadLen = ByteBuffer.wrap(header, 9 + BackupFormat.IV_BYTES, 8).long
        require(payloadLen in 0..BackupFormat.MAX_PAYLOAD) { "备份文件格式不正确" }
        val key = SecretKeySpec(RecoveryPhrase.toSeed(phrase), "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
        plain = BackupFormat.DecryptingStream(input, cipher, payloadLen)
    }

    /** 读取下一个条目；必须先把上一个条目读完，返回 null 表示条目结束。 */
    fun next(): RawEntry? {
        require(currentRemaining == 0L) { "备份条目尚未读完" }
        require(!finished) { "备份已结束" }
        val head = BackupFormat.readOrNull(plain, 4) ?: return null
        val nameLen = ByteBuffer.wrap(head).int
        require(nameLen in 1..BackupFormat.MAX_NAME) { "备份文件条目异常" }
        val name = String(BackupFormat.readFully(plain, nameLen), Charsets.UTF_8)
        val size = ByteBuffer.wrap(BackupFormat.readFully(plain, 8)).long
        require(size in 0..BackupFormat.MAX_ENTRY) { "备份文件条目异常" }
        currentRemaining = size
        return RawEntry(name, size, plain) { currentRemaining -= it }
    }

    /** 验证 GCM 标记并核对清单、照片数；返回清单。 */
    fun finish(manifest: BackupFormat.Manifest?, mediaCount: Int): BackupFormat.Manifest {
        require(currentRemaining == 0L) { "备份条目尚未读完" }
        require(!finished) { "备份已结束" }
        finished = true
        plain.verifyTag()
        val result = manifest ?: throw IllegalArgumentException("备份文件缺少清单")
        require(mediaCount == result.media) { "备份照片数与清单不一致" }
        return result
    }

    /** 单个备份条目；copyTo / bytes / discard 均完整消费该条目。 */
    class RawEntry internal constructor(
        val name: String,
        val size: Long,
        private val plain: InputStream,
        private val onConsumed: (Long) -> Unit,
    ) {
        fun copyTo(out: OutputStream) {
            var left = size
            val scratch = ByteArray(BackupFormat.CHUNK)
            while (left > 0) {
                val n = plain.read(scratch, 0, minOf(left, scratch.size.toLong()).toInt())
                if (n <= 0) throw IOException("备份文件不完整")
                out.write(scratch, 0, n)
                left -= n
            }
            onConsumed(size)
        }

        fun discard() = copyTo(DiscardSink)

        fun bytes(): ByteArray {
            require(size <= BackupFormat.MAX_TEXT_ENTRY) { "备份文本条目过大" }
            val out = ByteArrayOutputStream(size.toInt())
            copyTo(out)
            return out.toByteArray()
        }

        private object DiscardSink : OutputStream() {
            override fun write(b: Int) = Unit
            override fun write(b: ByteArray, off: Int, len: Int) = Unit
        }
    }
}
