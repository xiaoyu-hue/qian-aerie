// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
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
import app.aerie.qian.core.crypto.Bip39Words
import app.aerie.qian.core.crypto.RecoveryPhrase
import app.aerie.qian.core.designsystem.AerieSpacing
import app.aerie.qian.core.displayMessage
import kotlinx.coroutines.launch

/** 「导入加密备份」入口：输入恢复密钥 24 词，选择 .aeriebackup 后先校验再合并。 */
@Composable
fun BackupImportSection(container: AppContainer) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var showDialog by remember { mutableStateOf(false) }
    var phrase by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val entered = phrase
            importing = true
            result = ""
            scope.launch {
                val outcome = runCatching { container.importBackup(uri, entered.trim()) }
                result = outcome.fold(
                    onSuccess = {
                        resources.getString(
                            R.string.settings_import_done,
                            it.envelopes,
                            it.media,
                            it.anniversaries,
                        )
                    },
                    onFailure = {
                        resources.getString(R.string.settings_import_failed, it.displayMessage(context))
                    },
                )
                importing = false
                if (outcome.isSuccess) {
                    phrase = ""
                    showDialog = false
                }
            }
        }
    }

    TextButton(enabled = !importing, onClick = {
        showDialog = true
        result = ""
    }) { Text(stringResource(R.string.settings_import_backup)) }
    if (result.isNotEmpty()) {
        Text(
            result,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (showDialog) {
        val valid = RecoveryPhrase.isValid(phrase.trim(), Bip39Words.words)
        AlertDialog(
            onDismissRequest = { if (!importing) showDialog = false },
            title = { Text(stringResource(R.string.settings_import_backup)) },
            text = {
                Column {
                    Text(stringResource(R.string.settings_import_note))
                    Spacer(Modifier.height(AerieSpacing.sm))
                    OutlinedTextField(
                        value = phrase,
                        onValueChange = { phrase = it },
                        label = { Text(stringResource(R.string.settings_export_phrase_label)) },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = {
                            if (phrase.isNotBlank() && !valid) {
                                Text(stringResource(R.string.settings_export_phrase_invalid))
                            }
                        },
                    )
                    if (importing) {
                        Spacer(Modifier.height(AerieSpacing.sm))
                        Text(
                            stringResource(R.string.settings_import_working),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = valid && !importing,
                    onClick = { launcher.launch(arrayOf("*/*")) },
                ) { Text(stringResource(R.string.settings_import_choose)) }
            },
            dismissButton = {
                TextButton(enabled = !importing, onClick = { showDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
