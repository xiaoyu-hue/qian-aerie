// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.pairing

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aerie.qian.AppContainer
import app.aerie.qian.core.crypto.PairingVerifier
import kotlinx.coroutines.launch

private enum class Step { CHOOSE, CREATE, JOIN, EMOJI, RECOVERY, RESTORE }

@Composable
fun PairingScreen(container: AppContainer, onPaired: () -> Unit) {
    var step by remember { mutableStateOf(Step.CHOOSE) }
    var code by remember { mutableStateOf("") }
    var emojis by remember { mutableStateOf(emptyList<String>()) }
    var phrase by remember { mutableStateOf("") }
    var agree by remember { mutableStateOf(false) }
    var checkWords by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun run(block: suspend () -> Unit) {
        error = ""
        scope.launch { runCatching { block() }.onFailure { error = it.message.orEmpty() } }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("栖安", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text("只需要配对一次", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))

        when (step) {
            Step.CHOOSE -> {
                Button(onClick = {
                    run { code = container.pair.createCode(); step = Step.CREATE }
                }, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(999.dp)) {
                    Text("创建配对码")
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = { step = Step.JOIN }, modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(999.dp)) {
                    Text("输入对方的配对码")
                }
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { step = Step.RESTORE }) {
                    Text("已有 24 词恢复密钥？恢复身份与历史")
                }
            }
            Step.CREATE -> {
                Text("把 6 位配对码告诉对方", style = MaterialTheme.typography.bodyMedium)
                Text(code, style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = {
                    run { emojis = container.pair.emojisFromPeer(); step = Step.EMOJI }
                }, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(999.dp)) {
                    Text("对方已输入，去核对")
                }
            }
            Step.JOIN -> {
                OutlinedTextField(value = code, onValueChange = { code = it.take(6) },
                    label = { Text("6 位配对码") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                Button(onClick = {
                    run { emojis = container.pair.join(code.trim()); step = Step.EMOJI }
                }, enabled = code.length == 6, modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(999.dp)) {
                    Text("加入并核对")
                }
            }
            Step.EMOJI -> {
                Text("核对这 5 个表情", style = MaterialTheme.typography.titleMedium)
                Text("两边看到的表情必须一模一样，用来防止有人中途替换密钥",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Text(PairingVerifier.format(emojis), style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(16.dp))
                RowCheckbox("我看到的与对方一致", agree) { agree = it }
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    run {
                        if (!container.pair.confirm(agree)) {
                            require(container.pair.awaitPair()) { "等待对方确认超时，请重试" }
                        }
                        phrase = container.auth.createRecoveryPhrase()
                        step = Step.RECOVERY
                    }
                }, enabled = agree, modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(999.dp)) {
                    Text("确认配对")
                }
            }
            Step.RECOVERY -> {
                Text("保存你的恢复密钥", style = MaterialTheme.typography.titleMedium)
                Text("换手机或重装时，只有这 24 个词能找回历史。请离线抄写，不要截图存云端。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(phrase, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(12.dp))
                val words = phrase.split(" ")
                Spacer(Modifier.height(8.dp))
                Text("请输入第 3、9、17 个词，用空格隔开", style = MaterialTheme.typography.labelMedium)
                OutlinedTextField(value = checkWords, onValueChange = { checkWords = it },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    val expected = listOf(words[2], words[8], words[16]).joinToString(" ")
                    if (checkWords.trim() == expected) {
                        run {
                            container.recovery.backup(phrase)
                            container.pair.restorePairedState()
                            onPaired()
                        }
                    } else error = "三个词不匹配，请对照上面再核对一次"
                }, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(999.dp)) {
                    Text("我已保存并备份，进入应用")
                }
            }
            Step.RESTORE -> {
                Text("用恢复密钥找回身份", style = MaterialTheme.typography.titleMedium)
                Text("输入离线保存的 24 个词，用空格隔开。恢复会替换本设备当前的未配对身份，随后自动拉取历史密文。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(value = checkWords, onValueChange = { checkWords = it },
                    label = { Text("24 词恢复密钥") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    run {
                        container.recovery.restore(checkWords.trim())
                        require(container.pair.restorePairedState()) { "云端没有可恢复的配对关系" }
                        onPaired()
                    }
                }, enabled = checkWords.trim().split(Regex("\\s+")).size == 24,
                    modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(999.dp)) {
                    Text("恢复并进入")
                }
            }
        }
        if (error.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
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
