// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import app.aerie.qian.AppContainer
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieSpacing
import app.aerie.qian.core.designsystem.component.AerieSectionTitle
import app.aerie.qian.core.displayMessage
import kotlinx.coroutines.launch

/** 设置页「数据与关系」分组：导出加密备份、解除配对与彻底清除。 */
@Composable
fun DataAndRelationshipSection(
    container: AppContainer,
    onUnpaired: () -> Unit,
    onWiped: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var showUnpair by remember { mutableStateOf(false) }
    var showWipe by remember { mutableStateOf(false) }

    AerieSectionTitle(stringResource(R.string.settings_data_section))
    BackupExportSection(container)
    BackupImportSection(container)
    TextButton(onClick = { showUnpair = true }, enabled = !busy) {
        Text(stringResource(R.string.settings_unpair))
    }
    TextButton(
        onClick = { showWipe = true },
        enabled = !busy,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) {
        Text(stringResource(R.string.settings_wipe))
    }
    if (busy) {
        Text(
            stringResource(R.string.common_loading),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (message.isNotEmpty()) {
        Text(
            message,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(AerieSpacing.sm))

    if (showUnpair) {
        AlertDialog(
            onDismissRequest = { if (!busy) showUnpair = false },
            title = { Text(stringResource(R.string.settings_unpair)) },
            text = { Text(stringResource(R.string.settings_unpair_note)) },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    message = ""
                    scope.launch {
                        val ok = runCatching { container.dissolvePair() }.getOrElse {
                            message = it.displayMessage(context)
                            false
                        }
                        busy = false
                        if (ok) {
                            showUnpair = false
                            onUnpaired()
                        } else if (message.isEmpty()) {
                            message = resources.getString(R.string.settings_unpair_failed)
                        }
                    }
                }) { Text(stringResource(R.string.settings_unpair_confirm)) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { showUnpair = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showWipe) {
        WipeDialog(
            container = container,
            busy = busy,
            onDismiss = { if (!busy) showWipe = false },
            onConfirm = {
                busy = true
                message = ""
                scope.launch {
                    val ok = runCatching { container.wipeAccount() }.getOrElse {
                        message = it.displayMessage(context)
                        false
                    }
                    busy = false
                    if (ok) {
                        showWipe = false
                        onWiped()
                    } else if (message.isEmpty()) {
                        message = resources.getString(R.string.settings_wipe_failed)
                    }
                }
            },
        )
    }
}

@Composable
private fun WipeDialog(
    container: AppContainer,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val summary = remember { container.wipeSummary() }
    val expected = stringResource(R.string.settings_wipe_phrase)
    var phrase by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.settings_wipe)) },
        text = {
            Column {
                Text(
                    stringResource(
                        R.string.settings_wipe_summary,
                        summary.messages,
                        summary.photos,
                        summary.anniversaries,
                    ),
                )
                Spacer(Modifier.height(AerieSpacing.sm))
                Text(
                    stringResource(R.string.settings_wipe_note),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(AerieSpacing.sm))
                OutlinedTextField(
                    value = phrase,
                    onValueChange = { phrase = it },
                    label = { Text(stringResource(R.string.settings_wipe_input_label, expected)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && phrase.trim() == expected,
                onClick = onConfirm,
            ) { Text(stringResource(R.string.settings_wipe_confirm)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
