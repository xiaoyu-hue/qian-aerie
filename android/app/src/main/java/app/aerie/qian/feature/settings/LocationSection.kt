// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.aerie.qian.AppContainer
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieSpacing
import app.aerie.qian.core.designsystem.component.AerieSectionTitle
import app.aerie.qian.core.location.LocationCodec
import app.aerie.qian.core.location.LocationPermissions
import app.aerie.qian.core.location.PresencePayload
import app.aerie.qian.core.location.QuietHours
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 设置页「位置共享」分组：共享开关、一键暂停、免打扰、精确授权、拍照标记与瓦片服务配置。 */
@Composable
fun LocationSection(container: AppContainer) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val location = container.location
    var template by remember { mutableStateOf(location.tileTemplate) }
    var templateError by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            location.enabled = true
            container.syncLocationService(true)
            status = ""
        } else {
            status = resources.getString(R.string.location_permission_note)
        }
    }

    fun sync(notifyState: String = "") {
        container.syncLocationService(LocationPermissions.granted(context))
        if (notifyState.isNotEmpty()) {
            scope.launch(Dispatchers.IO) { runCatching { location.sendState(notifyState) } }
        }
    }

    AerieSectionTitle(stringResource(R.string.location_section))
    Surface(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(AerieSpacing.lg)) {
            ToggleRow(
                label = stringResource(R.string.location_sharing),
                checked = location.enabled,
                desc = stringResource(R.string.location_sharing_note),
            ) { want ->
                if (want) {
                    if (LocationPermissions.granted(context)) {
                        location.enabled = true
                        sync()
                    } else {
                        permissionLauncher.launch(LocationPermissions.REQUIRED)
                    }
                } else {
                    location.enabled = false
                    sync(PresencePayload.PAUSED)
                }
            }
            Spacer(Modifier.height(AerieSpacing.sm))
            Text(stringResource(R.string.location_sharing_note),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(AerieSpacing.md))
            if (location.enabled) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(if (location.paused) R.string.location_paused_now else R.string.location_pause),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                    )
                    Button(onClick = {
                        location.paused = !location.paused
                        sync(if (location.paused) PresencePayload.PAUSED else PresencePayload.SHARING)
                    }) {
                        Text(stringResource(if (location.paused) R.string.location_resume else R.string.location_pause))
                    }
                }
                Spacer(Modifier.height(AerieSpacing.md))
            }
            if (location.inQuietHours()) {
                Text(stringResource(R.string.location_quiet_now),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(AerieSpacing.sm))
            }
            ToggleRow(
                label = stringResource(R.string.location_quiet_hours),
                checked = location.quietEnabled,
                desc = stringResource(R.string.location_quiet_note),
            ) { want ->
                location.quietEnabled = want
                sync()
            }
            Text(stringResource(R.string.location_quiet_note),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (location.quietEnabled) {
                Spacer(Modifier.height(AerieSpacing.xs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.location_quiet_start), modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        location.quietStartMinute = (location.quietStartMinute + 30) % 1440
                        sync()
                    }) { Text(QuietHours.format(location.quietStartMinute)) }
                    Spacer(Modifier.width(AerieSpacing.sm))
                    Text(stringResource(R.string.location_quiet_end), modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        location.quietEndMinute = (location.quietEndMinute + 30) % 1440
                        sync()
                    }) { Text(QuietHours.format(location.quietEndMinute)) }
                }
            }
            Spacer(Modifier.height(AerieSpacing.sm))
            ToggleRow(
                label = stringResource(R.string.location_precise),
                checked = location.preciseAllowed,
                desc = stringResource(R.string.location_precise_note),
            ) { location.preciseAllowed = it }
            Text(stringResource(R.string.location_precise_note),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(AerieSpacing.sm))
            ToggleRow(
                label = stringResource(R.string.location_tag_photos),
                checked = location.tagPhotos,
                desc = stringResource(R.string.location_tag_photos_note),
            ) { location.tagPhotos = it }
            Text(stringResource(R.string.location_tag_photos_note),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(AerieSpacing.md))
            Text(stringResource(R.string.location_tile_template), style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = template,
                onValueChange = { template = it; templateError = false },
                singleLine = true,
                isError = templateError,
                placeholder = { Text("{z}/{x}/{y}") },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = {
                    if (template.isBlank() || LocationCodec.validTileTemplate(template)) {
                        runCatching { location.tileTemplate = template }.onFailure { templateError = true }
                        templateError = template.isNotBlank() && !LocationCodec.validTileTemplate(template)
                    } else templateError = true
                }) { Text(stringResource(R.string.action_save)) }
                Spacer(Modifier.width(AerieSpacing.sm))
                OutlinedButton(onClick = { template = ""; location.tileTemplate = ""; templateError = false }) {
                    Text(stringResource(R.string.location_tile_template_clear))
                }
            }
            if (templateError) {
                Text(stringResource(R.string.location_tile_template_invalid),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
            Text(stringResource(R.string.location_tile_template_note),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (status.isNotEmpty()) {
                Spacer(Modifier.height(AerieSpacing.sm))
                Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
    Spacer(Modifier.height(AerieSpacing.md))
    PlacesSection(container)
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, desc: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = desc })
    }
}
