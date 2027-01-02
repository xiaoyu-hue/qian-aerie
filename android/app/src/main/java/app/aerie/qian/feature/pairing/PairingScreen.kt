// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.pairing

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aerie.qian.AppContainer
import app.aerie.qian.R
import app.aerie.qian.core.crypto.PairingVerifier
import app.aerie.qian.core.designsystem.AerieSizes
import app.aerie.qian.core.designsystem.AerieSpacing
import app.aerie.qian.core.displayMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private enum class Step { CHOOSE, CREATE, JOIN, EMOJI, RECOVERY, RESTORE }

@Composable
fun PairingScreen(container: AppContainer, onPaired: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(Step.CHOOSE) }
    var code by rememberSaveable { mutableStateOf("") }
    var emojis by remember { mutableStateOf(emptyList<String>()) }
    var phrase by remember { mutableStateOf("") }
    var agree by rememberSaveable { mutableStateOf(false) }
    var checkWords by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var timedOut by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // 系统返回键回到上一步，而不是直接退出应用；已进入恢复密钥页（已配对）不响应返回
    BackHandler(enabled = step != Step.CHOOSE && step != Step.RECOVERY) {
        when (step) {
            Step.JOIN, Step.RESTORE -> {
                step = Step.CHOOSE
                error = ""
            }
            Step.CREATE, Step.EMOJI -> {
                scope.launch { runCatching { container.pair.cancelPending() } }
                agree = false
                emojis = emptyList()
                step = Step.CHOOSE
                error = ""
            }
            else -> Unit
        }
    }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        error = ""
        busy = true
        scope.launch {
            runCatching { block() }.onFailure { error = it.displayMessage(context) }
            busy = false
        }
    }

    // 创建方等待对方输入配对码：每 2 秒自动拉一次对方公钥，成功即进入表情核对
    LaunchedEffect(step, code) {
        if (step != Step.CREATE) return@LaunchedEffect
        while (isActive) {
            val result = runCatching { container.pair.emojisFromPeer() }
            if (result.isSuccess) {
                emojis = result.getOrDefault(emptyList())
                agree = false
                step = Step.EMOJI
                return@LaunchedEffect
            }
            delay(2000)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = AerieSpacing.lg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.brand_name), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.pairing_subtitle), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(AerieSpacing.xl))

        when (step) {
            Step.CHOOSE -> {
                Button(onClick = {
                    run { code = container.pair.createCode(); step = Step.CREATE }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(AerieSizes.TouchTarget), shape = RoundedCornerShape(999.dp)) {
                    Text(stringResource(R.string.pairing_create_code))
                }
                Spacer(Modifier.height(AerieSpacing.md))
                Button(onClick = { step = Step.JOIN; error = "" }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(AerieSizes.TouchTarget), shape = RoundedCornerShape(999.dp)) {
                    Text(stringResource(R.string.pairing_join_input))
                }
                Spacer(Modifier.height(AerieSpacing.md))
                TextButton(onClick = { step = Step.RESTORE; error = "" }) {
                    Text(stringResource(R.string.pairing_restore_link))
                }
            }
            Step.CREATE -> {
                Text(stringResource(R.string.pairing_share_code), style = MaterialTheme.typography.bodyMedium)
                Text(code, style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(AerieSpacing.sm))
                Text(stringResource(R.string.pairing_waiting_peer), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(AerieSpacing.lg))
                Button(onClick = {
                    run { emojis = container.pair.emojisFromPeer(); agree = false; step = Step.EMOJI }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(AerieSizes.TouchTarget), shape = RoundedCornerShape(999.dp)) {
                    Text(stringResource(R.string.pairing_peer_entered))
                }
                Spacer(Modifier.height(AerieSpacing.sm))
                TextButton(onClick = {
                    run { code = container.pair.createCode() }
                }, enabled = !busy) { Text(stringResource(R.string.pairing_regenerate)) }
                TextButton(onClick = {
                    run { container.pair.cancelPending(); code = ""; step = Step.CHOOSE }
                }, enabled = !busy) { Text(stringResource(R.string.action_cancel)) }
            }
            Step.JOIN -> {
                OutlinedTextField(value = code, onValueChange = { code = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(R.string.pairing_code_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(AerieSpacing.lg))
                Button(onClick = {
                    run { emojis = container.pair.join(code.trim()); agree = false; step = Step.EMOJI }
                }, enabled = code.length == 6 && !busy, modifier = Modifier.fillMaxWidth().height(AerieSizes.TouchTarget),
                    shape = RoundedCornerShape(999.dp)) {
                    Text(stringResource(R.string.pairing_join_confirm))
                }
                TextButton(onClick = { step = Step.CHOOSE; error = ""; code = "" }) { Text(stringResource(R.string.action_back)) }
            }
            Step.EMOJI -> {
                Text(stringResource(R.string.pairing_verify_title, PairingVerifier.COUNT), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.pairing_verify_subtitle),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.height(AerieSpacing.lg))
                Text(PairingVerifier.format(emojis), style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(AerieSpacing.lg))
                RowCheckbox(stringResource(R.string.pairing_agree_checkbox), agree) { agree = it }
                Spacer(Modifier.height(AerieSpacing.md))
                Button(onClick = {
                    timedOut = false
                    run {
                        if (!container.pair.confirm(agree)) {
                            if (!container.pair.awaitPair()) {
                                timedOut = true
                                throw IllegalStateException(resources.getString(R.string.pairing_timeout_error))
                            }
                        }
                        phrase = container.auth.createRecoveryPhrase()
                        step = Step.RECOVERY
                    }
                }, enabled = agree && !busy, modifier = Modifier.fillMaxWidth().height(AerieSizes.TouchTarget),
                    shape = RoundedCornerShape(999.dp)) {
                    Text(stringResource(if (timedOut) R.string.pairing_continue else R.string.pairing_confirm))
                }
                TextButton(onClick = {
                    run {
                        container.pair.cancelPending()
                        agree = false
                        emojis = emptyList()
                        step = Step.CHOOSE
                    }
                }, enabled = !busy) { Text(stringResource(R.string.pairing_cancel)) }
            }
            Step.RECOVERY -> {
                Text(stringResource(R.string.pairing_recovery_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.pairing_recovery_note),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.height(AerieSpacing.md))
                Text(phrase, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(AerieSpacing.md))
                val words = phrase.split(" ")
                Spacer(Modifier.height(AerieSpacing.sm))
                Text(stringResource(R.string.pairing_recovery_check_prompt), style = MaterialTheme.typography.labelMedium)
                OutlinedTextField(value = checkWords, onValueChange = { checkWords = it },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(AerieSpacing.md))
                Button(onClick = {
                    val expected = listOf(words[2], words[8], words[16]).joinToString(" ")
                    if (checkWords.trim() == expected) {
                        run {
                            container.recovery.backup(phrase)
                            container.pair.restorePairedState()
                            onPaired()
                        }
                    } else error = resources.getString(R.string.pairing_recovery_words_mismatch)
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(AerieSizes.TouchTarget), shape = RoundedCornerShape(999.dp)) {
                    Text(stringResource(R.string.pairing_recovery_done))
                }
            }
            Step.RESTORE -> {
                Text(stringResource(R.string.pairing_restore_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.pairing_restore_note),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.height(AerieSpacing.lg))
                OutlinedTextField(value = checkWords, onValueChange = { checkWords = it },
                    label = { Text(stringResource(R.string.pairing_restore_label)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(AerieSpacing.md))
                Button(onClick = {
                    run {
                        container.recovery.restore(checkWords.trim())
                        require(container.pair.restorePairedState()) { resources.getString(R.string.pairing_no_cloud_pair) }
                        onPaired()
                    }
                }, enabled = checkWords.trim().split(Regex("\\s+")).size == 24 && !busy,
                    modifier = Modifier.fillMaxWidth().height(AerieSizes.TouchTarget), shape = RoundedCornerShape(999.dp)) {
                    Text(stringResource(R.string.pairing_restore_submit))
                }
                TextButton(onClick = { step = Step.CHOOSE; error = "" }) { Text(stringResource(R.string.action_back)) }
            }
        }
        if (error.isNotEmpty()) {
            Spacer(Modifier.height(AerieSpacing.md))
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun RowCheckbox(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
