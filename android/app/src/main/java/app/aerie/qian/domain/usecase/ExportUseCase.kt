// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.backup.BackupFormat
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.storage.AlbumStore
import app.aerie.qian.core.storage.AnniversaryStore
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.serializeEnvelope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream

/** 导出双人加密备份：消息信封密文、本机照片、收藏/隐藏标记、纪念日，整体以恢复密钥加密。 */
class ExportUseCase(
    private val store: EnvelopeStore,
    private val albumStore: AlbumStore,
    private val anniversaryStore: AnniversaryStore,
    private val mediaStore: MediaStore,
    private val vault: KeyStoreVault,
    private val appVersion: String,
) {
    suspend fun export(out: OutputStream, phrase: String) = withContext(Dispatchers.IO) {
        val entries = ArrayList<BackupFormat.Entry>()
        val envelopes = store.load()
        val envelopeBytes = JSONArray().apply {
            envelopes.forEach { put(serializeEnvelope(it)) }
        }.toString().toByteArray(Charsets.UTF_8)
        entries.add(byteEntry("envelopes.json", envelopeBytes))

        val anniversaries = anniversaryStore.load()
        val anniversaryBytes = JSONArray().apply {
            anniversaries.forEach { a ->
                put(
                    JSONObject()
                        .put("id", a.id)
                        .put("name", a.name)
                        .put("year", a.year)
                        .put("month", a.month)
                        .put("day", a.day),
                )
            }
        }.toString().toByteArray(Charsets.UTF_8)
        entries.add(byteEntry("anniversaries.json", anniversaryBytes))

        val favorites = albumStore.favorites().sorted()
        val hidden = albumStore.hidden().sorted()
        val albumBytes = JSONObject()
            .put("favorites", JSONArray(favorites))
            .put("hidden", JSONArray(hidden))
            .toString().toByteArray(Charsets.UTF_8)
        entries.add(byteEntry("album.json", albumBytes))

        val media = mediaStore.cachedFiles()
        media.forEach { (id, file) ->
            entries.add(
                BackupFormat.Entry("${BackupFormat.MEDIA_PREFIX}$id.jpg", file.length()) { sink ->
                    file.inputStream().use { it.copyTo(sink) }
                },
            )
        }

        val manifest = BackupFormat.Manifest(
            createdAt = System.currentTimeMillis(),
            appVersion = appVersion,
            publicKeyB64 = IdentityKey.toBase64(vault.loadOrCreate().publicKey),
            envelopes = envelopes.size,
            media = media.size,
            favorites = favorites.size,
            hidden = hidden.size,
            anniversaries = anniversaries.size,
        )
        BackupFormat.write(out, phrase, manifest, entries)
    }

    private fun byteEntry(name: String, bytes: ByteArray) =
        BackupFormat.Entry(name, bytes.size.toLong()) { it.write(bytes) }
}
