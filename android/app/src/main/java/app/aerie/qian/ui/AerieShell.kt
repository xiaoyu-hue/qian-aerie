// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.aerie.qian.R
import app.aerie.qian.AppContainer
import app.aerie.qian.domain.usecase.ALBUM_PAGE_SIZE
import app.aerie.qian.domain.usecase.AlbumFilter
import app.aerie.qian.feature.album.AlbumScreen
import app.aerie.qian.feature.album.PhotoDetailScreen
import app.aerie.qian.feature.auth.AuthScreen
import app.aerie.qian.feature.chat.ChatScreen
import app.aerie.qian.core.location.LocationPermissions
import app.aerie.qian.feature.home.HomeScreen
import app.aerie.qian.feature.location.LocationDetailScreen
import app.aerie.qian.feature.pairing.PairingScreen
import app.aerie.qian.feature.security.LockScreen
import app.aerie.qian.feature.settings.SettingsScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Tabs = listOf(
    R.string.tab_home,
    R.string.chat_title,
    R.string.album_title,
    R.string.settings_title,
)
private val TabIcons = listOf(
    R.drawable.ic_tab_home,
    R.drawable.ic_tab_chat,
    R.drawable.ic_tab_album,
    R.drawable.ic_tab_settings,
)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AerieShell(container: AppContainer) {
    val locked by container.appLock.locked.collectAsState()
    if (locked) {
        LockScreen(container.appLock)
        return
    }
    var authenticated by remember { mutableStateOf(container.signedIn) }
    var paired by remember { mutableStateOf(container.paired) }
    var selected by rememberSaveable { mutableIntStateOf(1) }
    var openPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var openLocation by rememberSaveable { mutableStateOf(false) }
    var albumFilter by rememberSaveable { mutableStateOf(AlbumFilter.ALL) }
    // 相册滚动位置与分页计数提升到 Shell：进入照片详情时相册离开组合，返回后仍停在原位置
    val albumGridState = rememberLazyGridState()
    var albumShownCount by rememberSaveable { mutableIntStateOf(ALBUM_PAGE_SIZE) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // 权限授予、回到前台与免打扰时段切换时同步前台服务，保证采集状态与开关一致
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                container.syncLocationService(LocationPermissions.granted(context))
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            container.syncLocationService(LocationPermissions.granted(context))
        }
    }

    if (!authenticated) {
        AuthScreen(container) { authenticated = true }
        return
    }
    if (!paired) {
        PairingScreen(container) { paired = true }
        return
    }

    // 系统返回键：照片详情回到相册，其他 Tab 回到「我们」，不再直接退出应用
    BackHandler(enabled = openLocation) { openLocation = false }
    BackHandler(enabled = openPhoto != null) { openPhoto = null }
    BackHandler(enabled = openPhoto == null && selected != 0) { selected = 0 }

    SharedTransitionLayout {
        AnimatedContent(
            targetState = if (openLocation) "location" else openPhoto,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "photo-transition",
        ) { route ->
            if (route == "location") {
                LocationDetailScreen(container, onBack = { openLocation = false })
            } else if (route != null) {
                val photoId = route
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
                        Tabs.forEachIndexed { index, labelRes ->
                            NavigationBarItem(
                                selected = selected == index,
                                onClick = { selected = index },
                                icon = { Icon(painterResource(TabIcons[index]), contentDescription = null) },
                                label = { Text(stringResource(labelRes)) },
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
                                onOpenLocation = { openLocation = true },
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
                                openLocation = false
                            }, onUnpaired = {
                                paired = false
                                openPhoto = null
                                openLocation = false
                            })
                        }
                    }
                }
            }
        }
    }
}
