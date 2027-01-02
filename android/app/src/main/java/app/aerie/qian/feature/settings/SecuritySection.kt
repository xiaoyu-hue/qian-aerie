// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.component.AerieSectionTitle
import app.aerie.qian.core.security.AppLock

/** 设置页「安全」分组：应用锁（PIN + 生物识别）与最近任务遮罩。 */
@Composable
fun SecuritySection(appLock: AppLock) {
    var showPinDialog by rememberSaveable { mutableStateOf(false) }

    AerieSectionTitle(stringResource(R.string.security_section))
    SettingSwitchRow(
        title = stringResource(R.string.app_lock),
        note = stringResource(R.string.app_lock_note),
        checked = appLock.enabled,
        onChanged = { on ->
            if (on) {
                showPinDialog = true
            } else {
                appLock.enabled = false
            }
        },
    )
    if (appLock.enabled) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { showPinDialog = true }) {
                Text(stringResource(R.string.app_lock_modify_pin))
            }
        }
    }
    SettingSwitchRow(
        title = stringResource(R.string.recent_tasks_mask),
        note = stringResource(R.string.recent_tasks_mask_note),
        checked = appLock.recentTasksMask,
        onChanged = { appLock.recentTasksMask = it },
    )
    if (showPinDialog) {
        PinSetupDialog(
            appLock = appLock,
            onDismiss = { showPinDialog = false },
            onSaved = { showPinDialog = false },
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    note: String,
    checked: Boolean,
    onChanged: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChanged)
    }
}

@Composable
private fun PinSetupDialog(appLock: AppLock, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var pin by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_lock_pin_prompt)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.app_lock_pin_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value ->
                        invalid = false
                        if (value.length <= 6 && value.all { it.isDigit() }) pin = value
                    },
                    isError = invalid,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.padding(top = 12.dp),
                )
                if (invalid) {
                    Text(
                        stringResource(R.string.app_lock_pin_invalid),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = pin.length >= 4,
                onClick = {
                    if (appLock.setPin(pin)) {
                        appLock.enabled = true
                        appLock.unlock()
                        onSaved()
                    } else {
                        invalid = true
                    }
                },
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
