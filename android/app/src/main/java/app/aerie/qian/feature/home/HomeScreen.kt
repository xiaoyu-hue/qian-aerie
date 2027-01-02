// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import app.aerie.qian.core.designsystem.component.AerieSectionTitle
import app.aerie.qian.core.displayMessage
import app.aerie.qian.core.location.LocationPermissions
import app.aerie.qian.core.location.LocationSampler
import app.aerie.qian.core.location.PresencePayload
import app.aerie.qian.data.OutboxWorker
import app.aerie.qian.feature.widgets.daysTogether
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenChat: () -> Unit,
    onOpenAlbum: () -> Unit,
    onOpenLocation: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var captureUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var message by remember { mutableStateOf("") }
    var presence by remember { mutableStateOf<PresencePayload?>(null) }
    var paused by remember { mutableStateOf(container.location.paused) }
    val permissionOk = LocationPermissions.granted(context)
    LaunchedEffect(Unit) {
        presence = withContext(Dispatchers.IO) {
            runCatching { container.location.peerPresence() }.getOrNull()
        }
    }
    fun syncLocation(state: String = "") {
        container.syncLocationService(permissionOk)
        if (state.isNotEmpty()) scope.launch(Dispatchers.IO) {
            runCatching { container.location.sendState(state) }
        }
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) captureUri?.let { uri ->
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val tagged = container.location.tagPhotos && LocationSampler.currentOnce(context) != null
                        container.media.sendImage(uri, tagged)
                        app.aerie.qian.core.media.Capture.clearTemps(context)
                        val delivered = container.message.flushOutbox()
                        if (!delivered) OutboxWorker.schedule(context)
                    }
                }.onSuccess { onOpenChat() }.onFailure { message = it.displayMessage(context) }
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

    // 与桌面小组件共用同一自然日口径（按当地日期），避免跨午夜/时区两处差一天
    val days = daysTogether(container.pairedSince, System.currentTimeMillis(), ZoneId.systemDefault())

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = AerieSpacing.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = AerieSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.brand_name), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            AeriePill(stringResource(R.string.home_privacy_pill))
        }
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(AerieSpacing.lg)) {
                Text(
                    stringResource(R.string.home_days_together, days),
                    style = MaterialTheme.typography.headlineMedium
                        .copy(fontFeatureSettings = app.aerie.qian.core.designsystem.TNUM),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(AerieSpacing.sm))
                Text(
                    stringResource(R.string.home_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.height(AerieSpacing.md))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(AerieSpacing.lg)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.location_peer_status),
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    AeriePill(stringResource(R.string.home_privacy_pill))
                }
                Spacer(Modifier.height(AerieSpacing.xs))
                if (!permissionOk) {
                    Text(stringResource(R.string.location_permission_denied),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                } else {
                    val p = presence
                    Text(
                        when {
                            p == null -> stringResource(R.string.location_peer_no_data)
                            p.state == PresencePayload.PAUSED -> stringResource(R.string.location_peer_paused)
                            p.state == PresencePayload.PERMISSION_OFF -> stringResource(R.string.location_permission_denied)
                            else -> p.label
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (p != null && p.state == PresencePayload.SHARING) {
                        val updated = if (p.recordedAt > 0L) Instant.ofEpochMilli(p.recordedAt)
                            .atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm")) else ""
                        val meta = buildList {
                            if (updated.isNotEmpty()) add(stringResource(R.string.location_peer_updated, updated))
                            if (p.batteryPct >= 0) add(stringResource(R.string.location_peer_battery, p.batteryPct))
                        }.joinToString(" · ")
                        if (meta.isNotEmpty()) {
                            Text(meta, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(AerieSpacing.sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onOpenLocation, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.location_open_detail))
                    }
                    Spacer(Modifier.width(AerieSpacing.sm))
                    TextButton(onClick = {
                        paused = !paused
                        container.location.paused = paused
                        syncLocation(if (paused) PresencePayload.PAUSED else PresencePayload.SHARING)
                    }) {
                        Text(stringResource(if (paused) R.string.location_resume else R.string.location_pause))
                    }
                }
            }
        }
        Spacer(Modifier.height(AerieSpacing.xl))
        Row(modifier = Modifier.fillMaxWidth()) {
            Button(onClick = onOpenChat, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.home_open_chat))
            }
            Spacer(Modifier.width(AerieSpacing.sm))
            OutlinedButton(onClick = { launchCamera() }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.home_take_photo))
            }
            Spacer(Modifier.width(AerieSpacing.sm))
            OutlinedButton(onClick = onOpenAlbum, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.home_open_album))
            }
        }
        if (message.isNotEmpty()) {
            Spacer(Modifier.height(AerieSpacing.sm))
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
        }
        AerieSectionTitle(stringResource(R.string.home_anniversaries_title))
        AnniversarySection(container.anniversary)
    }
}
