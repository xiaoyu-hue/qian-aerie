// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieSpacing
import app.aerie.qian.core.storage.AnniversaryItem
import app.aerie.qian.domain.usecase.AnniversaryUseCase
import java.time.LocalDate

/** 首页「即将到来的纪念日」：列表展示 + 添加/删除，数据只存本机。 */
@Composable
fun AnniversarySection(anniversary: AnniversaryUseCase) {
    var items by remember { mutableStateOf(anniversary.load()) }
    var showEditor by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<AnniversaryItem?>(null) }

    if (items.isEmpty()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.anniversary_empty_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(AerieSpacing.xs))
            Text(stringResource(R.string.anniversary_empty_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(AerieSpacing.md))
            OutlinedButton(onClick = { showEditor = true }) { Text(stringResource(R.string.anniversary_add)) }
        }
        if (showEditor) {
            AnniversaryEditorDialog(onDismiss = { showEditor = false }) { name, date ->
                anniversary.add(name, date.year, date.monthValue, date.dayOfMonth)
                items = anniversary.load()
                showEditor = false
            }
        }
        return
    }

    val today = LocalDate.now()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(AerieSpacing.lg), verticalArrangement = Arrangement.spacedBy(AerieSpacing.md)) {
            sortedOccurrences(items, today).take(3).forEach { occ ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(occ.item.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            stringResource(
                                R.string.anniversary_date,
                                occ.nextDate.year,
                                occ.nextDate.monthValue,
                                occ.nextDate.dayOfMonth,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        if (occ.nextDate == today) stringResource(R.string.anniversary_today)
                        else stringResource(R.string.anniversary_days_left, occ.daysUntil),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(onClick = { pendingDelete = occ.item }) { Text(stringResource(R.string.action_delete)) }
                }
            }
            if (items.size > 3) {
                Text(
                    stringResource(R.string.anniversary_more_count, items.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = { showEditor = true }) { Text(stringResource(R.string.anniversary_add_another)) }
        }
    }

    if (showEditor) {
        AnniversaryEditorDialog(onDismiss = { showEditor = false }) { name, date ->
            anniversary.add(name, date.year, date.monthValue, date.dayOfMonth)
            items = anniversary.load()
            showEditor = false
        }
    }
    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.anniversary_delete_title)) },
            text = { Text(stringResource(R.string.anniversary_delete_message, item.name)) },
            confirmButton = {
                TextButton(onClick = {
                    anniversary.remove(item.id)
                    items = anniversary.load()
                    pendingDelete = null
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun AnniversaryEditorDialog(onDismiss: () -> Unit, onAdd: (String, LocalDate) -> Unit) {
    var name by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val nameError = stringResource(R.string.anniversary_error_name)
    val dateError = stringResource(R.string.anniversary_error_date)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.anniversary_editor_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AerieSpacing.sm)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.anniversary_name_label)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it; error = "" },
                    label = { Text(stringResource(R.string.anniversary_date_label)) },
                    singleLine = true,
                    isError = error.isNotEmpty(),
                    supportingText = if (error.isEmpty()) null else ({ Text(error) }),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val date = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
                when {
                    name.isBlank() -> error = nameError
                    date == null -> error = dateError
                    else -> onAdd(name, date)
                }
            }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
