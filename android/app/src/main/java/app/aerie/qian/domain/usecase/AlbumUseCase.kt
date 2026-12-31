package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.media.MediaMetadata
import app.aerie.qian.core.storage.AlbumStore
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.Preferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AlbumFilter { ALL, FAVORITE }

data class AlbumItem(
    val mediaId: String,
    val createdAt: Long,
    val outgoing: Boolean,
)

class AlbumUseCase(
    private val prefs: Preferences,
    private val vault: KeyStoreVault,
    private val store: EnvelopeStore,
    private val mediaStore: MediaStore,
    private val albumStore: AlbumStore,
) {
    private val monthFormatter = SimpleDateFormat("yyyy年M月", Locale.CHINA)

    fun items(filter: AlbumFilter): List<AlbumItem> {
        val identity = vault.loadOrCreate()
        val favorites = albumStore.favorites()
        val hidden = albumStore.hidden()
        return store.load().filter { it.kind == "media" }
            .mapNotNull { item ->
                val enc = if (item.senderId == prefs.accountId) item.selfCiphertextB64 else item.ciphertextB64
                val plain = MediaMetadata.decrypt(enc, item.aad, identity) ?: return@mapNotNull null
                val mediaId = MediaMetadata.mediaIdOf(plain) ?: return@mapNotNull null
                if (mediaId in hidden) return@mapNotNull null
                if (filter == AlbumFilter.FAVORITE && mediaId !in favorites) return@mapNotNull null
                if (!mediaStore.has(mediaId)) return@mapNotNull null
                AlbumItem(mediaId, item.createdAt, item.senderId == prefs.accountId)
            }
            .distinctBy { it.mediaId }
            .sortedByDescending { it.createdAt }
    }

    fun monthGroups(items: List<AlbumItem>): List<Pair<String, List<AlbumItem>>> =
        items.groupBy { monthFormatter.format(Date(it.createdAt)) }.toList()

    fun isFavorite(mediaId: String): Boolean = mediaId in albumStore.favorites()

    fun toggleFavorite(mediaId: String) {
        albumStore.toggleFavorite(mediaId)
    }

    fun toggleHidden(mediaId: String) {
        albumStore.toggleHidden(mediaId)
    }

    fun file(mediaId: String) = mediaStore.file(mediaId).takeIf { it.isFile }
}
