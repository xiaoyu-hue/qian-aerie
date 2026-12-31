// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.aerie.qian.AppContainer
import app.aerie.qian.feature.album.AlbumScreen
import app.aerie.qian.feature.album.PhotoDetailScreen
import app.aerie.qian.feature.auth.AuthScreen
import app.aerie.qian.feature.chat.ChatScreen
import app.aerie.qian.feature.home.HomeScreen
import app.aerie.qian.feature.pairing.PairingScreen
import app.aerie.qian.feature.settings.SettingsScreen
import app.aerie.qian.domain.usecase.ALBUM_PAGE_SIZE
import kotlinx.coroutines.launch

private val Tabs = listOf("我们", "消息", "时刻", "我的")

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AerieShell(container: AppContainer) {
    var authenticated by remember { mutableStateOf(container.prefs.token.isNotEmpty()) }
    var paired by remember { mutableStateOf(container.prefs.pairId.isNotEmpty()) }
    var selected by remember { mutableIntStateOf(1) }
    var openPhoto by remember { mutableStateOf<String?>(null) }
    var albumFilter by remember { mutableStateOf(app.aerie.qian.domain.usecase.AlbumFilter.ALL) }
    // 相册滚动位置与分页计数提升到 Shell：进入照片详情时相册离开组合，返回后仍停在原位置
    val albumGridState = rememberLazyGridState()
    var albumShownCount by remember { mutableIntStateOf(ALBUM_PAGE_SIZE) }
    val scope = rememberCoroutineScope()

    if (!authenticated) {
        AuthScreen(container) { authenticated = true }
        return
    }
    if (!paired) {
        PairingScreen(container) { paired = true }
        return
    }

    SharedTransitionLayout {
        AnimatedContent(
            targetState = openPhoto,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "photo-transition",
        ) { photoId ->
            if (photoId != null) {
                PhotoDetailScreen(
                    container,
                    photoId,
                    onBack = { openPhoto = null },
                    sharedScope = this@SharedTransitionLayout,
                    animScope = this@AnimatedContent,
                )
            } else {
                Scaffold(bottomBar = {
                    NavigationBar {
                        Tabs.forEachIndexed { index, label ->
                            NavigationBarItem(
                                selected = selected == index,
                                onClick = { selected = index },
                                icon = { Text("·") },
                                label = { Text(label) },
                            )
                        }
                    }
                }) { padding ->
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.fillMaxSize().padding(padding),
                    ) {
                    when (selected) {
                        0 -> HomeScreen(
                            container,
                            onOpenChat = { selected = 1 },
                            onOpenAlbum = { selected = 2 },
                            onTakePhoto = { selected = 1 },
                        )
                        1 -> ChatScreen(container)
                        2 -> AlbumScreen(
                            container,
                            sharedScope = this@SharedTransitionLayout,
                            animScope = this@AnimatedContent,
                            filter = albumFilter,
                            onFilterChange = {
                                albumFilter = it
                                albumShownCount = ALBUM_PAGE_SIZE
                                scope.launch { albumGridState.scrollToItem(0) }
                            },
                            gridState = albumGridState,
                            shownCount = albumShownCount,
                            onShownCountChange = { albumShownCount = it },
                            onOpenPhoto = { openPhoto = it },
                        )
                        3 -> SettingsScreen(container, onSignedOut = {
                            authenticated = false
                            paired = false
                            selected = 1
                            openPhoto = null
                        })
                    }
                    }
                }
            }
        }
    }
}
