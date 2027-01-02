// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.location

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.aerie.qian.core.location.LocationCodec
import app.aerie.qian.core.location.TileMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private const val TILE_PX = TileMath.TILE_PX
private val tileCache = LruCache<String, okhttp3.ResponseBody>(96)
private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()

private suspend fun loadTile(url: String, key: String): androidx.compose.ui.graphics.ImageBitmap? =
    withContext(Dispatchers.IO) {
        val body = synchronized(tileCache) { tileCache.get(key) } ?: runCatching {
            val response = http.newCall(Request.Builder().url(url).build()).execute()
            if (!response.isSuccessful) {
                response.close()
                return@runCatching null
            }
            val body: okhttp3.ResponseBody = response.body ?: return@runCatching null
            synchronized(tileCache) { tileCache.put(key, body) }
            body
        }.getOrNull() ?: return@withContext null
        runCatching {
            body.byteStream().use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull()
    }

/**
 * 自绘瓦片地图：瓦片模板由用户配置（默认空则只画坐标网格），不内置任何地图服务域名或密钥。
 * 无底图、瓦片加载失败或离线时仍显示位置标记，不影响位置摘要。
 */
@Composable
internal fun TileMap(
    lat: Double,
    lon: Double,
    precise: Boolean,
    zoom: Int,
    tileTemplate: String,
    height: Dp = 260.dp,
    onTileFailed: () -> Unit = {},
) {
    val density = LocalDensity.current
    val widthPx = with(density) { 340.dp.toPx() }.toInt()
    val heightPx = with(density) { height.toPx() }.toInt()
    val z = zoom.coerceIn(3, 18)
    val maxTile = 1 shl z
    val center = TileMath.mercator(lat, lon, z)
    val template = tileTemplate.takeIf { LocationCodec.validTileTemplate(it) }.orEmpty()
    var tiles by remember(template, z, widthPx, heightPx, lat, lon) {
        mutableStateOf<Map<String, androidx.compose.ui.graphics.ImageBitmap>>(emptyMap())
    }

    LaunchedEffect(template, z, center.first, center.second, widthPx, heightPx) {
        if (template.isBlank()) return@LaunchedEffect
        val keys = TileMath.visibleTiles(center.first, center.second, widthPx, heightPx, z, maxTile)
        val loaded = keys.associate { key ->
            val url = LocationCodec.tileUrl(template, key.z, key.x, key.y)
            key.cacheKey to loadTile(url, key.cacheKey)
        }.filterValues { it != null }
            .mapValues { it.value!! }
        tiles = loaded
        if (loaded.size < keys.size) onTileFailed()
    }

    val grid = MaterialTheme.colorScheme.outlineVariant
    val marker = MaterialTheme.colorScheme.primary
    val area = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    Canvas(modifier = Modifier.fillMaxWidth().height(height)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        tiles.forEach { (key, bitmap) ->
            val parts = key.split("/")
            val tx = parts[1].toInt()
            val ty = parts[2].toInt()
            val left = cx + ((tx - center.first) * TILE_PX).toFloat()
            val top = cy + ((ty - center.second) * TILE_PX).toFloat()
            drawImage(bitmap, topLeft = Offset(left, top))
        }
        // 网格兜底：无底图或瓦片缺失时仍可见经纬参考
        for (i in -2..2) {
            val step = TILE_PX.toFloat() / 2f
            drawLine(grid, Offset(cx + i * step, 0f), Offset(cx + i * step, size.height), 1f)
            drawLine(grid, Offset(0f, cy + i * step), Offset(size.width, cy + i * step), 1f)
        }
        if (!precise) {
            // 粗化半径按 500 米换算为当前缩放级别的像素
            val metersPerTile = 40_075_016.0 / maxTile
            val radiusPx = (500.0 / metersPerTile * TILE_PX).toFloat().coerceIn(14f, 90f)
            drawCircle(area, radius = radiusPx, center = Offset(cx, cy))
        }
        drawCircle(Color.White, radius = 10f, center = Offset(cx, cy))
        drawCircle(marker, radius = 7f, center = Offset(cx, cy))
    }
}
