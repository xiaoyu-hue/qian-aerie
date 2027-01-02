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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import app.aerie.qian.AppContainer
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieSpacing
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
    val resources = LocalResources.current
    var favorite by remember(mediaId) { mutableStateOf(container.album.isFavorite(mediaId)) }
    var hidden by remember(mediaId) { mutableStateOf(container.album.isHidden(mediaId)) }
    var message by remember { mutableStateOf("") }
    val file = container.album.file(mediaId)
    val scope = rememberCoroutineScope()
    val exportFailed = stringResource(R.string.photo_export_failed)
    val photoDescription = stringResource(R.string.album_photo_description)

    fun doExport() {
        val target = container.album.file(mediaId)
        if (target == null) {
            message = exportFailed
            return
        }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                kotlin.runCatching { MediaExporter.export(context, target) }.getOrDefault(false)
            }
            message = if (ok) resources.getString(R.string.photo_export_saved) else exportFailed
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) doExport() else message = resources.getString(R.string.photo_export_need_permission)
    }

    Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = AerieSpacing.sm, vertical = AerieSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
            Text(
                stringResource(R.string.photo_detail_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                container.album.toggleFavorite(mediaId)
                favorite = !favorite
            }) { Text(stringResource(if (favorite) R.string.photo_favorited else R.string.photo_favorite)) }
        }
        if (file != null) {
            SharedPhotoImage(
                mediaId = mediaId,
                file = file,
                sharedScope = sharedScope,
                animScope = animScope,
                contentScale = ContentScale.Fit,
                contentDescription = photoDescription,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.photo_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = AerieSpacing.md, vertical = AerieSpacing.sm),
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
            }) { Text(stringResource(R.string.photo_export)) }
            TextButton(onClick = {
                container.album.toggleHidden(mediaId)
                hidden = !hidden
                message = resources.getString(
                    if (hidden) R.string.photo_hidden_message else R.string.photo_unhidden_message
                )
            }) { Text(stringResource(if (hidden) R.string.photo_unhide else R.string.photo_hide)) }
        }
        if (message.isNotEmpty()) {
            Text(
                message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = AerieSpacing.lg, vertical = AerieSpacing.xs),
            )
        }
    }
}
