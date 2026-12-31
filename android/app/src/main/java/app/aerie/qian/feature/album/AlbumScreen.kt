// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.album

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.aerie.qian.AppContainer
import app.aerie.qian.core.designsystem.TNUM
import app.aerie.qian.data.OutboxWorker
import app.aerie.qian.domain.usecase.ALBUM_PAGE_SIZE
import app.aerie.qian.domain.usecase.AlbumFilter
import app.aerie.qian.domain.usecase.albumPageSlice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AlbumScreen(
    container: AppContainer,
    sharedScope: SharedTransitionScope?,
    animScope: AnimatedVisibilityScope?,
    filter: AlbumFilter,
    onFilterChange: (AlbumFilter) -> Unit,
    gridState: LazyGridState,
    shownCount: Int,
    onShownCountChange: (Int) -> Unit,
    onOpenPhoto: (String) -> Unit,
) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var sendError by remember { mutableStateOf("") }
    // 相册条目（含 2000 张时的元数据解密）放到后台线程，避免首屏卡顿；null 表示加载中
    val itemsState by androidx.compose.runtime.produceState<List<app.aerie.qian.domain.usecase.AlbumItem>?>(
        initialValue = null,
        filter,
        refresh,
    ) {
        val started = android.os.SystemClock.elapsedRealtime()
        val loaded = withContext(Dispatchers.IO) { container.album.items(filter) }
        android.util.Log.i(
            "AeriePerf",
            "album_items count=${loaded.size} cost=${android.os.SystemClock.elapsedRealtime() - started}ms",
        )
        value = loaded
    }
    val items = itemsState
    var captureUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val scope = rememberCoroutineScope()
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) captureUri?.let { uri ->
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        container.media.sendImage(uri)
                        val delivered = container.message.flushOutbox()
                        if (!delivered) OutboxWorker.schedule(context)
                    }
                }.onFailure { sendError = it.message.orEmpty() }
                refresh++
            }
        }
    }
    fun launchCamera() {
        val dir = java.io.File(context.filesDir, "captures").apply { mkdirs() }
        val file = java.io.File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            context.packageName + ".files",
            file,
        )
        captureUri = uri
        takePicture.launch(uri)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AlbumHeader(filter, onSelect = onFilterChange)
        if (sendError.isNotEmpty()) {
            Text(
                sendError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (items == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(top = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "加载中…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            return@Column
        }
        if (items.isEmpty()) {
            AlbumEmptyState(filter, onTakePhoto = ::launchCamera)
            return@Column
        }
        AlbumGrid(container, items, shownCount, gridState, sharedScope, animScope, onOpenPhoto) {
            onShownCountChange(shownCount + ALBUM_PAGE_SIZE)
        }
    }
}

@Composable
private fun AlbumHeader(filter: AlbumFilter, onSelect: (AlbumFilter) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("时刻", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        FilterChip(
            selected = filter == AlbumFilter.ALL,
            onClick = { onSelect(AlbumFilter.ALL) },
            label = { Text("全部") },
        )
        Spacer(Modifier.width(8.dp))
        FilterChip(
            selected = filter == AlbumFilter.FAVORITE,
            onClick = { onSelect(AlbumFilter.FAVORITE) },
            label = { Text("收藏") },
        )
    }
}

@Composable
private fun AlbumEmptyState(filter: AlbumFilter, onTakePhoto: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (filter == AlbumFilter.FAVORITE) "还没有收藏的照片" else "还没有共同照片",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onTakePhoto, shape = RoundedCornerShape(999.dp)) {
            Text("拍第一张")
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AlbumGrid(
    container: AppContainer,
    items: List<app.aerie.qian.domain.usecase.AlbumItem>,
    shownCount: Int,
    gridState: LazyGridState,
    sharedScope: SharedTransitionScope?,
    animScope: AnimatedVisibilityScope?,
    onOpenPhoto: (String) -> Unit,
    onLoadMore: () -> Unit,
) {
    // LaunchedEffect 的闭包只在创建时取值：用 rememberUpdatedState 保证读到最新分页计数与回调
    val currentShownCount by rememberUpdatedState(shownCount)
    val currentLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(gridState, items.size) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .collect { last ->
                if (last != null && last >= currentShownCount - 8 && currentShownCount < items.size) {
                    currentLoadMore()
                }
            }
    }
    LaunchedEffect(shownCount) { android.util.Log.i("AeriePerf", "album_shown=$shownCount") }
    LaunchedEffect(gridState) {
        snapshotFlow {
            gridState.firstVisibleItemIndex to (gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1)
        }
            .distinctUntilChanged()
            .collect { (first, last) ->
                android.util.Log.i("AeriePerf", "album_first_visible=$first album_last_visible=$last")
            }
    }
    val visible = remember(items, shownCount) { albumPageSlice(items, shownCount) }
    val groups = remember(visible) { container.album.monthGroups(visible) }
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        groups.forEach { (month, monthItems) ->
            items(
                listOf(month),
                key = { "month-$it" },
                span = { GridItemSpan(2) },
            ) { label ->
                // 月份标题用等宽数字（tnum），翻月时数字宽度不跳变
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TNUM),
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                )
            }
            items(monthItems, key = { it.mediaId }) { photo ->
                val file = container.album.file(photo.mediaId)
                SharedPhotoImage(
                    mediaId = photo.mediaId,
                    file = file,
                    sharedScope = sharedScope,
                    animScope = animScope,
                    contentScale = ContentScale.Crop,
                    contentDescription = "共同照片",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clickable { onOpenPhoto(photo.mediaId) },
                )
            }
        }
    }
}
