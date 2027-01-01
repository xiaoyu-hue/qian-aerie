// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.album

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.aerie.qian.AppContainer
import app.aerie.qian.core.media.MediaExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var hidden by remember(mediaId) { mutableStateOf(container.album.isHidden(mediaId)) }
    var message by remember { mutableStateOf("") }
    val file = container.album.file(mediaId)
    val scope = rememberCoroutineScope()

    fun doExport() {
        val target = container.album.file(mediaId)
        if (target == null) {
            message = "保存失败：请检查存储权限或剩余空间"
            return
        }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                kotlin.runCatching { MediaExporter.export(context, target) }.getOrDefault(false)
            }
            message = if (ok) "已保存到系统相册" else "保存失败：请检查存储权限或剩余空间"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) doExport() else message = "需要存储权限才能导出到系统相册"
    }

    Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
        Row(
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
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            TextButton(onClick = {
                val legacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                val missing = legacy && ContextCompat.checkSelfPermission(
                    context, Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
                if (missing) {
                    permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    doExport()
                }
            }) { Text("导出到相册") }
            TextButton(onClick = {
                container.album.toggleHidden(mediaId)
                hidden = !hidden
                message = if (hidden) {
                    "已隐藏：仅本机不显示，对方仍可见；可在「时刻 → 已隐藏」中恢复"
                } else {
                    "已取消隐藏，照片恢复显示"
                }
            }) { Text(if (hidden) "取消隐藏" else "隐藏这张") }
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
