// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.location

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.aerie.qian.AppContainer
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieSpacing
import app.aerie.qian.core.designsystem.component.AeriePill
import app.aerie.qian.core.location.LocationPermissions
import app.aerie.qian.core.location.PresencePayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 位置详情页：显示对方最新加密状态与可配置底图的地图；瓦片服务不可用时摘要仍可用。 */
@Composable
fun LocationDetailScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    var payload by remember { mutableStateOf<PresencePayload?>(null) }
    var zoom by remember { mutableIntStateOf(13) }
    var tileFailed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        payload = withContext(Dispatchers.IO) { runCatching { container.location.peerPresence() }.getOrNull() }
    }

    val permissionOk = LocationPermissions.granted(context)
    val tileTemplate = container.location.tileTemplate
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = AerieSpacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButtonBack(onBack)
            Text(
                stringResource(R.string.location_detail_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(AerieSpacing.md))
        if (!permissionOk) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.location_permission_denied),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(AerieSpacing.md),
                )
            }
            Spacer(Modifier.height(AerieSpacing.md))
        }
        val current = payload
        if (current == null) {
            Text(stringResource(R.string.location_peer_no_data), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(current.label.ifBlank { stringResource(R.string.location_peer_no_data) },
                style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            AeriePill(
                stringResource(
                    if (current.precise) R.string.location_peer_precise
                    else R.string.location_peer_approximate,
                ),
            )
        }
        Spacer(Modifier.height(AerieSpacing.xs))
        val updated = if (current.recordedAt > 0L) {
            Instant.ofEpochMilli(current.recordedAt).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("HH:mm"))
        } else ""
        val meta = buildList {
            if (updated.isNotEmpty()) add(stringResource(R.string.location_peer_updated, updated))
            if (current.batteryPct >= 0) add(stringResource(R.string.location_peer_battery, current.batteryPct))
        }.joinToString(" · ")
        if (meta.isNotEmpty()) {
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(AerieSpacing.md))
        if (current.lat != null && current.lon != null) {
            Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(280.dp)) {
                TileMap(
                    lat = current.lat,
                    lon = current.lon,
                    precise = current.precise,
                    zoom = zoom,
                    tileTemplate = tileTemplate,
                    onTileFailed = { tileFailed = true },
                )
            }
            Spacer(Modifier.height(AerieSpacing.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { zoom = (zoom - 1).coerceIn(3, 18) }) {
                    Text(stringResource(R.string.location_map_zoom_out))
                }
                Spacer(Modifier.width(AerieSpacing.sm))
                Text("$zoom", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                Button(onClick = { zoom = (zoom + 1).coerceIn(3, 18) }) {
                    Text(stringResource(R.string.location_map_zoom_in))
                }
            }
        }
        if (tileTemplate.isBlank()) {
            Spacer(Modifier.height(AerieSpacing.sm))
            Text(stringResource(R.string.location_map_unconfigured_note),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (tileFailed) {
            Spacer(Modifier.height(AerieSpacing.sm))
            Text(stringResource(R.string.location_map_tile_failed),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun TextButtonBack(onBack: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onBack) {
        Text(stringResource(R.string.action_back))
    }
}
