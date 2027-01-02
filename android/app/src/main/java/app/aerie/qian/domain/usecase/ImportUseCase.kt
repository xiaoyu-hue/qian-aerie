// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.backup.BackupFormat
import app.aerie.qian.core.backup.BackupReader
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.storage.AlbumStore
import app.aerie.qian.core.storage.AnniversaryItem
import app.aerie.qian.core.storage.AnniversaryStore
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.StoredEnvelope
import app.aerie.qian.core.storage.parseEnvelope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream

/**
 * 导入双人加密备份：先完整流式解密并验证 GCM 标记与身份公钥，再合并本机数据。
 * 合并而非覆盖：按 client_msg_id、id 与 mediaId 去重，本机既有照片与纪念日不被改写。
 */
class ImportUseCase(
    private val store: EnvelopeStore,
    private val albumStore: AlbumStore,
    private val anniversaryStore: AnniversaryStore,
    private val mediaStore: MediaStore,
    private val vault: KeyStoreVault,
) {
    data class Summary(
        val envelopes: Int,
        val media: Int,
        val favorites: Int,
        val hidden: Int,
        val anniversaries: Int,
    )

    private data class Staged(
        val manifest: BackupFormat.Manifest,
        val envelopes: List<StoredEnvelope>,
        val anniversaries: List<AnniversaryItem>,
        val favorites: Set<String>,
        val hidden: Set<String>,
        val media: List<Pair<String, File>>,
    )

    suspend fun import(input: InputStream, phrase: String): Summary = withContext(Dispatchers.IO) {
        val staged = stage(input, phrase)
        val expectedPublic = IdentityKey.toBase64(vault.loadOrCreate().publicKey)
        require(staged.manifest.publicKeyB64 == expectedPublic) {
            "备份包与当前身份不匹配，请先恢复同一恢复密钥对应的身份"
        }
        try {
            val flags = albumStore.importFlags(staged.favorites, staged.hidden)
            Summary(
                envelopes = store.mergeMissing(staged.envelopes),
                media = staged.media.count { (id, file) -> mediaStore.commitStage(id, file) },
                favorites = flags.first,
                hidden = flags.second,
                anniversaries = anniversaryStore.importItems(staged.anniversaries),
            )
        } finally {
            mediaStore.clearStages()
        }
    }

    /** 全量读取、解析并校验 GCM；任何异常都清理暂存照片，不触碰本机数据库。 */
    private fun stage(input: InputStream, phrase: String): Staged {
        val reader = BackupReader(input, phrase)
        var manifest: BackupFormat.Manifest? = null
        val envelopes = mutableListOf<StoredEnvelope>()
        val anniversaries = mutableListOf<AnniversaryItem>()
        val favorites = mutableSetOf<String>()
        val hidden = mutableSetOf<String>()
        val media = mutableListOf<Pair<String, File>>()
        try {
            while (true) {
                val entry = reader.next() ?: break
                when {
                    entry.name == BackupFormat.MANIFEST_NAME -> {
                        require(entry.size <= BackupFormat.MAX_MANIFEST) { "备份清单过大" }
                        manifest = BackupFormat.manifestFromJson(String(entry.bytes(), Charsets.UTF_8))
                    }
                    entry.name == "envelopes.json" -> parseEnvelopes(entry.bytes(), envelopes)
                    entry.name == "anniversaries.json" -> parseAnniversaries(entry.bytes(), anniversaries)
                    entry.name == "album.json" -> parseAlbum(entry.bytes(), favorites, hidden)
                    entry.name.startsWith(BackupFormat.MEDIA_PREFIX) -> {
                        val id = entry.name.removePrefix(BackupFormat.MEDIA_PREFIX).removeSuffix(".jpg")
                        require(mediaStore.isValidId(id)) { "备份照片标识异常" }
                        val file = mediaStore.stageFile(id)
                        entry.copyTo(file.outputStream())
                        media.add(id to file)
                    }
                    else -> entry.discard()
                }
            }
            val result = manifest ?: throw IllegalArgumentException("备份文件缺少清单")
            reader.finish(result, media.size)
            require(envelopes.size == result.envelopes) { "备份消息数与清单不一致" }
            require(anniversaries.size == result.anniversaries) { "备份纪念日数与清单不一致" }
            require(favorites.size == result.favorites && hidden.size == result.hidden) {
                "备份相册标记数与清单不一致"
            }
            return Staged(result, envelopes, anniversaries, favorites, hidden, media)
        } catch (t: Throwable) {
            media.forEach { (_, file) -> file.delete() }
            throw t
        }
    }

    private fun parseEnvelopes(bytes: ByteArray, out: MutableList<StoredEnvelope>) {
        val array = JSONArray(String(bytes, Charsets.UTF_8))
        (0 until array.length()).forEach { i ->
            out.add(parseEnvelope(array.getJSONObject(i)))
        }
    }

    private fun parseAnniversaries(bytes: ByteArray, out: MutableList<AnniversaryItem>) {
        val array = JSONArray(String(bytes, Charsets.UTF_8))
        (0 until array.length()).forEach { i ->
            val o = array.getJSONObject(i)
            out.add(
                AnniversaryItem(
                    id = o.getLong("id"),
                    name = o.getString("name"),
                    year = o.getInt("year"),
                    month = o.getInt("month"),
                    day = o.getInt("day"),
                ),
            )
        }
    }

    private fun parseAlbum(bytes: ByteArray, favorites: MutableSet<String>, hidden: MutableSet<String>) {
        val obj = JSONObject(String(bytes, Charsets.UTF_8))
        val fav = obj.getJSONArray("favorites")
        (0 until fav.length()).forEach { i -> favorites.add(fav.getString(i)) }
        val hid = obj.getJSONArray("hidden")
        (0 until hid.length()).forEach { i -> hidden.add(hid.getString(i)) }
    }
}
