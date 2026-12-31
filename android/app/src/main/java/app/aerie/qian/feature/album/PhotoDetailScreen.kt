// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.album

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.aerie.qian.AppContainer
import app.aerie.qian.core.media.MediaExporter

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PhotoDetailScreen(
    container: AppContainer,
    mediaId: String,
    onBack: () -> Unit,
    sharedScope: SharedTransitionScope? = null,
    animScope: AnimatedVisibilityScope? = null,
) {
    val context = LocalContext.current
    var favorite by remember(mediaId) { mutableStateOf(container.album.isFavorite(mediaId)) }
    var message by remember { mutableStateOf("") }
    val file = container.album.file(mediaId)

    Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) { Text("返回") }
            Text(
                "时刻详情",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                container.album.toggleFavorite(mediaId)
                favorite = !favorite
            }) { Text(if (favorite) "已收藏" else "收藏") }
        }
        if (file != null) {
            SharedPhotoImage(
                mediaId = mediaId,
                file = file,
                sharedScope = sharedScope,
                animScope = animScope,
                contentScale = ContentScale.Fit,
                contentDescription = "共同照片",
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("图片暂不可用", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            TextButton(onClick = {
                val target = container.album.file(mediaId)
                message = if (target != null && MediaExporter.export(context, target)) {
                    "已保存到系统相册"
                } else "保存失败，请重试"
            }) { Text("导出到相册") }
            TextButton(onClick = {
                container.album.toggleHidden(mediaId)
                onBack()
            }) { Text("隐藏这张") }
        }
        if (message.isNotEmpty()) {
            Text(
                message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}
