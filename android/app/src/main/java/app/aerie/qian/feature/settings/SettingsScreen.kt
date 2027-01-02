// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.settings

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import app.aerie.qian.BuildConfig
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieSpacing
import app.aerie.qian.core.designsystem.component.AerieSectionTitle
import app.aerie.qian.core.displayMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(container: AppContainer, onSignedOut: () -> Unit, onUnpaired: () -> Unit = {}) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var signingOut by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var newPhrase by remember { mutableStateOf("") }
    var backupMessage by remember { mutableStateOf("") }
    val themeOptions = listOf(
        "system" to R.string.settings_theme_system,
        "light" to R.string.settings_theme_light,
        "dark" to R.string.settings_theme_dark,
    )
    val receiptsToggleDesc = stringResource(R.string.settings_read_receipts_toggle)
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = AerieSpacing.lg),
    ) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(vertical = AerieSpacing.md))
        if (BuildConfig.DEBUG) {
            var seedState by remember { mutableStateOf("") }
            val seeding = stringResource(R.string.settings_debug_seeding)
            AerieSectionTitle(stringResource(R.string.settings_debug_tools))
            TextButton(onClick = {
                if (seedState == seeding) return@TextButton
                seedState = seeding
                scope.launch {
                    val count = withContext(Dispatchers.IO) {
                        runCatching { container.debugTools.seedAlbum(context, container) }.getOrDefault(0)
                    }
                    seedState = if (count > 0) resources.getString(R.string.settings_debug_seed_done, count)
                    else resources.getString(R.string.settings_debug_seed_failed)
                }
            }) { Text(stringResource(R.string.settings_debug_seed)) }
            if (seedState.isNotEmpty()) {
                Text(seedState, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(AerieSpacing.sm))
        }
        AerieSectionTitle(stringResource(R.string.settings_account_section))
        Surface(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(AerieSpacing.lg)) {
                Text(stringResource(R.string.settings_email, container.email), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(AerieSpacing.sm))
                Text(
                    stringResource(
                        if (container.recoveryBackedUp) R.string.settings_recovery_backed_up
                        else R.string.settings_recovery_not_backed_up,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (container.recoveryBackedUp) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(AerieSpacing.sm))
                TextButton(onClick = {
                    backupMessage = resources.getString(R.string.settings_recovery_generating)
                    scope.launch {
                        runCatching {
                            val phrase = container.auth.createRecoveryPhrase()
                            container.recovery.backup(phrase)
                            newPhrase = phrase
                            backupMessage = resources.getString(R.string.settings_recovery_uploaded)
                        }.onFailure { backupMessage = it.displayMessage(context) }
                    }
                }) { Text(stringResource(R.string.settings_recovery_rebackup)) }
                if (backupMessage.isNotEmpty()) {
                    Text(backupMessage, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (newPhrase.isNotEmpty()) {
                    Text(newPhrase, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = AerieSpacing.sm))
                    TextButton(onClick = { newPhrase = ""; backupMessage = "" }) { Text(stringResource(R.string.settings_recovery_saved)) }
                }
            }
        }
        AerieSectionTitle(stringResource(R.string.settings_preferences_section))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_read_receipts), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(
                checked = container.readReceipts,
                onCheckedChange = { container.readReceipts = it },
                modifier = Modifier.semantics { contentDescription = receiptsToggleDesc },
            )
        }
        Spacer(Modifier.height(AerieSpacing.sm))
        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyMedium)
        Row(modifier = Modifier.fillMaxWidth()) {
            themeOptions.forEach { (value, labelRes) ->
                FilterChip(
                    selected = container.theme == value,
                    onClick = { container.updateTheme(value) },
                    label = { Text(stringResource(labelRes)) },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(AerieSpacing.sm))
            }
        }
        AerieSectionTitle(stringResource(R.string.settings_encryption_section))
        Text(
            stringResource(R.string.settings_encryption_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(AerieSpacing.lg))
        Text(stringResource(R.string.settings_hidden_note),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DataAndRelationshipSection(container, onUnpaired = onUnpaired, onWiped = onSignedOut)
        Spacer(Modifier.height(AerieSpacing.lg))
        SecuritySection(container.appLock)
        Spacer(Modifier.height(AerieSpacing.lg))
        TextButton(onClick = { confirmSignOut = true }, enabled = !signingOut) {
            Text(stringResource(if (signingOut) R.string.settings_signing_out else R.string.settings_sign_out))
        }
        Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(AerieSpacing.xl))
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(R.string.settings_sign_out)) },
            text = { Text(stringResource(R.string.settings_sign_out_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    signingOut = true
                    scope.launch {
                        container.logout()
                        signingOut = false
                        onSignedOut()
                    }
                }) { Text(stringResource(R.string.settings_sign_out_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
