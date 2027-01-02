// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.location

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/** Web Mercator 瓦片投影与视口瓦片计算：纯函数，不依赖 Android 运行时。 */
object TileMath {
    const val TILE_PX = 256.0

    data class TileKey(val z: Int, val x: Int, val y: Int) {
        val cacheKey: String get() = "$z/$x/$y"
    }

    fun mercator(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
        val n = 2.0.pow(zoom)
        val latRad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        val x = (lon + 180.0) / 360.0 * n
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / Math.PI) / 2.0 * n
        return x to y
    }

    fun visibleTiles(
        centerX: Double,
        centerY: Double,
        widthPx: Int,
        heightPx: Int,
        z: Int,
        maxTile: Int,
    ): List<TileKey> {
        val left = centerX - widthPx / (2 * TILE_PX)
        val right = centerX + widthPx / (2 * TILE_PX)
        val top = centerY - heightPx / (2 * TILE_PX)
        val bottom = centerY + heightPx / (2 * TILE_PX)
        val result = mutableListOf<TileKey>()
        for (x in floor(left).toInt()..floor(right).toInt()) {
            for (y in floor(top).toInt()..floor(bottom).toInt()) {
                if (x in 0 until maxTile && y in 0 until maxTile) result.add(TileKey(z, x, y))
            }
        }
        return result
    }
}
