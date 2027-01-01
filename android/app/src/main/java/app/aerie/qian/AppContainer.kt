// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.aerie.qian.core.crypto.Bip39Words
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.debug.DebugTools
import app.aerie.qian.core.debug.DisabledDebugTools
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.storage.AlbumStore
import app.aerie.qian.core.storage.AnniversaryStore
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.Outbox
import app.aerie.qian.core.storage.Preferences
import app.aerie.qian.domain.usecase.AlbumUseCase
import app.aerie.qian.domain.usecase.AuthUseCase
import app.aerie.qian.domain.usecase.MediaMessageUseCase
import app.aerie.qian.domain.usecase.MessageUseCase
import app.aerie.qian.domain.usecase.PairUseCase
import app.aerie.qian.domain.usecase.RecoveryUseCase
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

    /** 主题切换的 Compose 状态：设置页写入后立即重组换肤并持久化。 */
    var theme by mutableStateOf(prefs.theme)
        private set

    fun updateTheme(value: String) {
        prefs.theme = value
        theme = value
    }

    /** 调用服务端撤销会话（失败也继续），并清理当前账号在本机的全部数据。 */
    suspend fun logout() {
        runCatching { client.api().logout() }
        clearLocalAccount()
        runCatching { app.aerie.qian.feature.widgets.refreshWidgets(appContext) }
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
