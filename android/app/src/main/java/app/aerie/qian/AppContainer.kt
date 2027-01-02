// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.aerie.qian.core.backup.BackupFormat
import app.aerie.qian.core.crypto.Bip39Words
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.debug.DebugTools
import app.aerie.qian.core.location.LocationShareService
import app.aerie.qian.core.debug.DisabledDebugTools
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.network.EventStream
import app.aerie.qian.core.security.AppLock
import app.aerie.qian.core.storage.AlbumStore
import app.aerie.qian.core.storage.AnniversaryStore
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.Outbox
import app.aerie.qian.core.storage.Preferences
import app.aerie.qian.domain.usecase.AlbumUseCase
import app.aerie.qian.domain.usecase.AnniversaryUseCase
import app.aerie.qian.domain.usecase.AuthUseCase
import app.aerie.qian.domain.usecase.LocationUseCase
import app.aerie.qian.domain.usecase.ExportUseCase
import app.aerie.qian.domain.usecase.ImportUseCase
import app.aerie.qian.domain.usecase.MediaMessageUseCase
import app.aerie.qian.domain.usecase.MessageUseCase
import app.aerie.qian.domain.usecase.PairUseCase
import app.aerie.qian.domain.usecase.RecoveryUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class AppContainer(context: Context, val debugTools: DebugTools = DisabledDebugTools) {
    private val appContext = context.applicationContext
    val vault = KeyStoreVault(appContext)
    val prefs = Preferences(appContext, vault)
    val store = EnvelopeStore(appContext)
    val outbox = Outbox(appContext, vault)
    val albumStore = AlbumStore(appContext)
    val anniversaryStore = AnniversaryStore(appContext)
    val mediaStore = MediaStore(appContext)
    // Debug 构建记录应用层 HTTP 报文供自动验收检索；拦截器实现在 debug 源集，Release 不包含
    val client = AerieClient(
        prefs,
        debugTools.captureInterceptor(
            if (BuildConfig.DEBUG) File(appContext.filesDir, "network_capture.jsonl") else null
        ),
    )
    val auth = AuthUseCase(prefs, client, vault)
    val pair = PairUseCase(prefs, client, vault)
    val recovery = RecoveryUseCase(prefs, client, vault)
    val message = MessageUseCase(prefs, client, vault, store, outbox, mediaStore)
    val media = MediaMessageUseCase(appContext, prefs, client, vault, store, outbox, mediaStore)
    val album = AlbumUseCase(prefs, vault, store, mediaStore, albumStore)
    val anniversary = AnniversaryUseCase(anniversaryStore)
    val exporter = ExportUseCase(
        store, albumStore, anniversaryStore, mediaStore, vault, BuildConfig.VERSION_NAME,
    )
    val importer = ImportUseCase(store, albumStore, anniversaryStore, mediaStore, vault)
    val appLock = AppLock(prefs, vault)
    val location = LocationUseCase(prefs, client, vault)

    // 页面层门面：界面只读这些状态与用例，不直接接触 prefs / outbox / client 等存储与网络对象
    val signedIn: Boolean get() = prefs.token.isNotEmpty()
    val paired: Boolean get() = prefs.pairId.isNotEmpty()
    val pairedSince: Long get() = prefs.pairedSince
    val serverUrl: String get() = prefs.serverUrl
    val email: String get() = prefs.email
    val recoveryBackedUp: Boolean get() = prefs.recoveryBackedUp

    var readReceipts: Boolean
        get() = prefs.readReceipts
        set(value) { prefs.readReceipts = value }

    var chatDraft: String
        get() = prefs.chatDraft
        set(value) { prefs.chatDraft = value }

    var lastReadMsgId: String
        get() = prefs.lastReadMsgId
        set(value) { prefs.lastReadMsgId = value }

    fun hasLocalMedia(mediaId: String): Boolean = mediaStore.has(mediaId)

    fun eventStream(onData: (String) -> Unit, onConnected: (Boolean) -> Unit) =
        EventStream(client, onData, onConnected)

    /** 主题切换的 Compose 状态：设置页写入后立即重组换肤并持久化。 */
    var theme by mutableStateOf(prefs.theme)
        private set

    fun updateTheme(value: String) {
        prefs.theme = value
        theme = value
    }

    /** 按共享开关、配对、免打扰与权限状态同步前台服务。 */
    fun syncLocationService(permissionGranted: Boolean) {
        LocationShareService.sync(appContext, location.shouldRun(permissionGranted))
    }

    /** 调用服务端撤销会话（失败也继续），并清理当前账号在本机的全部数据。 */
    suspend fun logout() {
        runCatching { client.api().logout() }
        clearLocalAccount()
        runCatching { app.aerie.qian.feature.widgets.refreshWidgets(appContext) }
    }

    /** 当前将数据清单：彻底清除前向用户展示会被删除的条目数量。 */
    fun wipeSummary(): WipeSummary {
        val envelopes = store.load()
        return WipeSummary(
            messages = envelopes.count { it.kind == "text" || it.kind == "media" },
            photos = envelopes.count { it.kind == "media" },
            anniversaries = anniversary.load().size,
        )
    }

    /** 解除配对：服务端解绑成功后清本地配对状态、发件箱与明文缓存；历史密文按设计留在本地。 */
    suspend fun dissolvePair(): Boolean {
        val response = client.api().dissolvePair()
        if (!response.isSuccessful) return false
        prefs.clearPairing()
        outbox.clear()
        message.clearCache()
        runCatching { app.aerie.qian.feature.widgets.refreshWidgets(appContext) }
        return true
    }

    /** 彻底清除：先清云端密文（失败则不动本机），成功后清空本机全部数据并回到登录页。 */
    suspend fun wipeAccount(): Boolean {
        val response = client.api().wipeAccountData()
        if (!response.isSuccessful) return false
        LocationShareService.sync(appContext, false)
        clearLocalAccount()
        return true
    }

    /** 导出加密备份到用户所选位置，并立刻读回校验（GCM 标记、清单与照片数一致）。 */
    suspend fun exportBackup(uri: Uri, phrase: String): BackupFormat.Manifest =
        withContext(Dispatchers.IO) {
            val output = appContext.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("无法写入所选位置")
            output.use { exporter.export(it, phrase) }
            val input = appContext.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("无法读取刚写入的备份")
            input.use { BackupFormat.verify(it, phrase) }
        }

    /** 导入加密备份：先验证 GCM 与身份公钥，再合并到本机；验证失败不改动任何数据。 */
    suspend fun importBackup(uri: Uri, phrase: String): ImportUseCase.Summary =
        withContext(Dispatchers.IO) {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("无法读取所选备份文件")
            input.use { importer.import(it, phrase) }
        }

    fun clearLocalAccount() {
        prefs.clearSession()
        store.clear()
        outbox.clear()
        albumStore.clear()
        anniversaryStore.clear()
        mediaStore.clearAll()
        message.clearCache()
        runCatching {
            File(appContext.filesDir, "captures").listFiles()?.forEach { it.delete() }
        }
        runCatching { File(appContext.filesDir, "network_capture.jsonl").delete() }
    }

    init {
        Bip39Words.load(appContext)
        if (prefs.pairId.isNotEmpty() && prefs.pairedSince == 0L) {
            prefs.pairedSince = System.currentTimeMillis()
        }
    }
}

/** 彻底清除前展示的本机条目计数。 */
data class WipeSummary(val messages: Int, val photos: Int, val anniversaries: Int)
