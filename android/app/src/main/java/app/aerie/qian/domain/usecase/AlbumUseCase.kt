// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.media.MediaMetadata
import app.aerie.qian.core.storage.AlbumStore
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.Preferences
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

enum class AlbumFilter { ALL, FAVORITE, HIDDEN, LOCATION }

/** 单页数量：相册超过一页时滚动到底部附近再解密并渲染下一页。 */
const val ALBUM_PAGE_SIZE = 60

data class AlbumItem(
    val mediaId: String,
    val createdAt: Long,
    val outgoing: Boolean,
    val hasLocation: Boolean = false,
)

/** 分页切片：取前 shownCount 张；纯函数，便于单测验证跨页分组稳定。 */
fun albumPageSlice(items: List<AlbumItem>, shownCount: Int): List<AlbumItem> =
    items.take(shownCount.coerceAtLeast(0))

class AlbumUseCase(
    private val prefs: Preferences,
    private val vault: KeyStoreVault,
    private val store: EnvelopeStore,
    private val mediaStore: MediaStore,
    private val albumStore: AlbumStore,
) {
    private data class CacheKey(
        val filter: AlbumFilter,
        val envelopeCount: Int,
        val lastEnvelopeId: Long,
        val favorites: Set<String>,
        val hidden: Set<String>,
        val mediaFiles: Int,
    )

    private var cachedKey: CacheKey? = null
    private var cachedItems: List<AlbumItem> = emptyList()

    fun items(filter: AlbumFilter): List<AlbumItem> {
        val envelopes = store.load()
        val favorites = albumStore.favorites()
        val hidden = albumStore.hidden()
        val key = CacheKey(
            filter,
            envelopes.size,
            envelopes.lastOrNull()?.id ?: 0L,
            favorites,
            hidden,
            mediaStore.fileCount(),
        )
        if (key == cachedKey) return cachedItems
        val identity = vault.loadOrCreate()
        val result = envelopes.filter { it.kind == "media" }
            .mapNotNull { item ->
                val enc = if (item.senderId == prefs.accountId) item.selfCiphertextB64 else item.ciphertextB64
                val plain = MediaMetadata.decrypt(enc, item.aad, identity) ?: return@mapNotNull null
                val mediaId = MediaMetadata.mediaIdOf(plain) ?: return@mapNotNull null
                val hasLocation = runCatching { JSONObject(plain).optBoolean("has_location", false) }.getOrDefault(false)
                if (filter == AlbumFilter.LOCATION && !hasLocation) return@mapNotNull null
                if (filter == AlbumFilter.HIDDEN) {
                    if (mediaId !in hidden) return@mapNotNull null
                } else {
                    if (mediaId in hidden) return@mapNotNull null
                    if (filter == AlbumFilter.FAVORITE && mediaId !in favorites) return@mapNotNull null
                }
                if (!mediaStore.has(mediaId)) return@mapNotNull null
                AlbumItem(mediaId, item.createdAt, item.senderId == prefs.accountId, hasLocation)
            }
            .distinctBy { it.mediaId }
            .sortedByDescending { it.createdAt }
        cachedKey = key
        cachedItems = result
        return result
    }

    fun monthGroups(items: List<AlbumItem>): List<Pair<String, List<AlbumItem>>> =
        // createdAt 是服务端秒级时间戳，java.time 需要毫秒
        items.groupBy { monthLabel(it.createdAt * 1000) }.toList()

    fun isFavorite(mediaId: String): Boolean = mediaId in albumStore.favorites()

    fun isHidden(mediaId: String): Boolean = mediaId in albumStore.hidden()

    fun toggleFavorite(mediaId: String) {
        albumStore.toggleFavorite(mediaId)
    }

    fun toggleHidden(mediaId: String) {
        albumStore.toggleHidden(mediaId)
    }

    fun file(mediaId: String) =
        if (!mediaStore.isValidId(mediaId)) null else mediaStore.file(mediaId).takeIf { it.isFile }

    /** 月份分组标题：线程安全（java.time），不共享 SimpleDateFormat。 */
    private fun monthLabel(timeMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val date = Instant.ofEpochMilli(timeMs).atZone(zone).toLocalDate()
        return "${date.year}年${date.monthValue}月"
    }
}
