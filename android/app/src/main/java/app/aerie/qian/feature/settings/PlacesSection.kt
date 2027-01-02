// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.settings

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
import app.aerie.qian.AppContainer
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieSpacing
import app.aerie.qian.core.designsystem.component.AerieSectionTitle
import app.aerie.qian.core.location.LocationSampler
import app.aerie.qian.core.location.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 常用地点仅存本机：命中后以地点名称替代坐标文字摘要，坐标不额外落盘。 */
@Composable
internal fun PlacesSection(container: AppContainer) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val location = container.location
    var places by remember { mutableStateOf(location.places()) }
    var name by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }

    fun refresh() { places = location.places() }

    AerieSectionTitle(stringResource(R.string.location_places))
    Surface(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(AerieSpacing.lg)) {
            Text(stringResource(R.string.location_places_note),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(AerieSpacing.sm))
            if (places.isEmpty()) {
                Text(stringResource(R.string.location_no_places), style = MaterialTheme.typography.bodyMedium)
            }
            places.forEach { place ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(place.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        location.savePlaces(places.filter { it.name != place.name })
                        refresh()
                    }) { Text(stringResource(R.string.action_delete)) }
                }
            }
            Spacer(Modifier.height(AerieSpacing.sm))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.location_place_name)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = {
                    if (places.size >= 12) {
                        status = resources.getString(R.string.location_place_limit)
                        return@Button
                    }
                    val label = name.trim()
                    if (label.isEmpty()) return@Button
                    scope.launch(Dispatchers.IO) {
                        val fix = LocationSampler.currentOnce(context)
                        withContext(Dispatchers.Main) {
                            if (fix == null) {
                                status = resources.getString(R.string.location_place_no_fix)
                            } else {
                                location.savePlaces(location.places() + Place(label, fix.lat, fix.lon))
                                name = ""
                                status = ""
                                refresh()
                            }
                        }
                    }
                }) { Text(stringResource(R.string.location_add_place)) }
                Spacer(Modifier.width(AerieSpacing.sm))
                OutlinedButton(onClick = {
                    scope.launch(Dispatchers.IO) {
                        val fix = LocationSampler.currentOnce(context)
                        withContext(Dispatchers.Main) {
                            status = if (fix == null) resources.getString(R.string.location_place_no_fix) else ""
                        }
                    }
                }) { Text(stringResource(R.string.location_use_current)) }
            }
            if (status.isNotEmpty()) {
                Spacer(Modifier.height(AerieSpacing.sm))
                Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
