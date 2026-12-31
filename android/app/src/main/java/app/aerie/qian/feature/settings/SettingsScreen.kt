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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.aerie.qian.AppContainer
import app.aerie.qian.BuildConfig
import app.aerie.qian.core.displayMessage
import app.aerie.qian.core.designsystem.component.AerieSectionTitle
import app.aerie.qian.feature.album.DebugAlbumSeeder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(container: AppContainer, onSignedOut: () -> Unit) {
    val scope = rememberCoroutineScope()
    var signingOut by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var newPhrase by remember { mutableStateOf("") }
    var backupMessage by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
    ) {
        Text("我的", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(vertical = 12.dp))
        if (BuildConfig.DEBUG) {
            val context = LocalContext.current
            var seedState by remember { mutableStateOf("") }
            AerieSectionTitle("测试工具")
            TextButton(onClick = {
                if (seedState == "生成中…") return@TextButton
                seedState = "生成中…"
                scope.launch {
                    val count = withContext(Dispatchers.IO) {
                        runCatching { DebugAlbumSeeder.seed(context, container) }
                            .onFailure { android.util.Log.w("AeriePerf", "album_seed_failed", it) }
                            .getOrDefault(0)
                    }
                    seedState = if (count > 0) "已生成 $count 张测试照片" else "生成失败"
                }
            }) { Text("生成 2000 张测试照片") }
            if (seedState.isNotEmpty()) {
                Text(seedState, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(8.dp))
        }
        AerieSectionTitle("账号与配对")
        Surface(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("邮箱：${container.prefs.email}", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (container.prefs.recoveryBackedUp) "恢复密钥：已备份" else "恢复密钥：尚未备份，换机将无法找回历史",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (container.prefs.recoveryBackedUp) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = {
                    backupMessage = "生成中…"
                    scope.launch {
                        runCatching {
                            val phrase = container.auth.createRecoveryPhrase()
                            container.recovery.backup(phrase)
                            newPhrase = phrase
                            backupMessage = "新备份已上传。请离线抄写下面 24 个词，不要截图存云端。"
                        }.onFailure { backupMessage = it.displayMessage() }
                    }
                }) { Text("重新备份恢复密钥") }
                if (backupMessage.isNotEmpty()) {
                    Text(backupMessage, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (newPhrase.isNotEmpty()) {
                    Text(newPhrase, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 8.dp))
                    TextButton(onClick = { newPhrase = ""; backupMessage = "" }) { Text("我已抄写并离线保存") }
                }
            }
        }
        AerieSectionTitle("偏好")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("已读回执", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(
                checked = container.prefs.readReceipts,
                onCheckedChange = { container.prefs.readReceipts = it },
                modifier = Modifier.semantics { contentDescription = "已读回执开关" },
            )
        }
        Spacer(Modifier.height(8.dp))
        Text("主题", style = MaterialTheme.typography.bodyMedium)
        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (value, label) ->
                FilterChip(
                    selected = container.theme == value,
                    onClick = { container.updateTheme(value) },
                    label = { Text(label) },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
            }
        }
        AerieSectionTitle("加密边界")
        Text(
            "消息正文与照片在手机上加密后再上传，服务器只保存密文，无法读取内容。" +
                "账号、配对关系、密文大小与连接时间仍需服务端处理；恢复密钥只由你们自己保管，丢失后无法找回历史。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Text("已隐藏的照片可在「时刻 → 已隐藏」中恢复显示。仅本机隐藏，对方设备不受影响。",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = { confirmSignOut = true }, enabled = !signingOut) {
            Text(if (signingOut) "正在退出…" else "退出登录")
        }
        Text("版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("退出登录") },
            text = { Text("将撤销当前会话并清除本机消息缓存、相册、待发消息与本机照片；身份密钥保留在本机。确定退出？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    signingOut = true
                    scope.launch {
                        container.logout()
                        signingOut = false
                        onSignedOut()
                    }
                }) { Text("退出") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text("取消") }
            },
        )
    }
}
