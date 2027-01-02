// Copyright 2027 xiaoyu-hue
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.aerie.qian.AppContainer
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieSpacing
import app.aerie.qian.core.designsystem.TNUM
import app.aerie.qian.core.displayMessage
import app.aerie.qian.data.OutboxWorker
import app.aerie.qian.domain.usecase.ALBUM_PAGE_SIZE
import app.aerie.qian.domain.usecase.AlbumFilter
import app.aerie.qian.domain.usecase.AlbumItem
import app.aerie.qian.domain.usecase.albumPageSlice
import kotlinx.coroutines.Dispatchers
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
    // 相册条目（含 2000 张时的元数据解密）放到后台线程；筛选切换时保留旧列表，避免整屏闪烁
    var items by remember { mutableStateOf<List<AlbumItem>?>(null) }
    LaunchedEffect(filter, refresh) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching { container.album.items(filter) }.getOrDefault(emptyList())
        }
        items = loaded
    }
    // 进入相册主动补拉新信封并下载缺失媒体的明文缓存
    LaunchedEffect(Unit) {
        val synced = withContext(Dispatchers.IO) {
            runCatching {
                container.message.flushOutbox()
                val list = container.message.pull()
                list.filter { it.kind == "media" && it.mediaId.isNotEmpty() && !container.hasLocalMedia(it.mediaId) }
                    .forEach { item -> runCatching { container.media.ensureMedia(item.mediaId) } }
            }
        }
        if (synced.isSuccess) refresh++
    }
    var captureUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val scope = rememberCoroutineScope()
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) captureUri?.let { uri ->
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        container.media.sendImage(uri)
                        app.aerie.qian.core.media.Capture.clearTemps(context)
                        val delivered = container.message.flushOutbox()
                        if (!delivered) OutboxWorker.schedule(context)
                    }
                }.onFailure { sendError = it.displayMessage(context) }
                refresh++
            }
        } else {
            app.aerie.qian.core.media.Capture.clearTemps(context)
        }
    }
    fun launchCamera() {
        val uri = app.aerie.qian.core.media.Capture.newUri(context)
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
                modifier = Modifier.padding(horizontal = AerieSpacing.lg),
            )
        }
        val loaded = items
        if (loaded == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(top = AerieSpacing.xxl),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.common_loading),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            return@Column
        }
        if (loaded.isEmpty()) {
            AlbumEmptyState(filter, onTakePhoto = ::launchCamera)
            return@Column
        }
        AlbumGrid(container, loaded, shownCount, gridState, sharedScope, animScope, onOpenPhoto) {
            onShownCountChange(shownCount + ALBUM_PAGE_SIZE)
        }
    }
}

@Composable
private fun AlbumHeader(filter: AlbumFilter, onSelect: (AlbumFilter) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AerieSpacing.lg, vertical = AerieSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.album_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        FilterChip(
            selected = filter == AlbumFilter.ALL,
            onClick = { onSelect(AlbumFilter.ALL) },
            label = { Text(stringResource(R.string.album_filter_all)) },
        )
        Spacer(Modifier.width(AerieSpacing.sm))
        FilterChip(
            selected = filter == AlbumFilter.FAVORITE,
            onClick = { onSelect(AlbumFilter.FAVORITE) },
            label = { Text(stringResource(R.string.album_filter_favorite)) },
        )
        Spacer(Modifier.width(AerieSpacing.sm))
        FilterChip(
            selected = filter == AlbumFilter.LOCATION,
            onClick = { onSelect(AlbumFilter.LOCATION) },
            label = { Text(stringResource(R.string.album_filter_location)) },
        )
        Spacer(Modifier.width(AerieSpacing.sm))
        FilterChip(
            selected = filter == AlbumFilter.HIDDEN,
            onClick = { onSelect(AlbumFilter.HIDDEN) },
            label = { Text(stringResource(R.string.album_filter_hidden)) },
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
            stringResource(
                when (filter) {
                    AlbumFilter.FAVORITE -> R.string.album_empty_favorite
                    AlbumFilter.HIDDEN -> R.string.album_empty_hidden
                    AlbumFilter.LOCATION -> R.string.album_empty_location
                    AlbumFilter.ALL -> R.string.album_empty_all
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(AerieSpacing.lg))
        Button(onClick = onTakePhoto, shape = RoundedCornerShape(999.dp)) {
            Text(stringResource(R.string.album_take_first))
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AlbumGrid(
    container: AppContainer,
    items: List<AlbumItem>,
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
    val visible = remember(items, shownCount) { albumPageSlice(items, shownCount) }
    val groups = remember(visible) { container.album.monthGroups(visible) }
    val photoDescription = stringResource(R.string.album_photo_description)
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = AerieSpacing.md, vertical = AerieSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(AerieSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(AerieSpacing.sm),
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
                    modifier = Modifier.padding(vertical = AerieSpacing.md, horizontal = AerieSpacing.xs),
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
                    contentDescription = photoDescription,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clickable { onOpenPhoto(photo.mediaId) },
                )
            }
        }
    }
}
