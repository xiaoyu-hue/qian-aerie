// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.album

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import java.io.File

/**
 * 相册网格与详情页共用的图片位：两处用同一个 key 参与 sharedElement 转场；
 * 任一侧拿不到转场作用域时退化为普通图片，不影响功能。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SharedPhotoImage(
    mediaId: String,
    file: File?,
    sharedScope: SharedTransitionScope?,
    animScope: AnimatedVisibilityScope?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale,
    contentDescription: String,
) {
    val element = if (sharedScope != null && animScope != null) {
        with(sharedScope) {
            Modifier.sharedElement(
                rememberSharedContentState(key = "photo-$mediaId"),
                animatedVisibilityScope = animScope,
            )
        }
    } else {
        Modifier
    }
    AsyncImage(
        model = file,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier.then(element),
    )
}
