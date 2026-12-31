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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.aerie.qian.AppContainer
import app.aerie.qian.core.designsystem.component.AerieSectionTitle

@Composable
fun SettingsScreen(container: AppContainer, onSignedOut: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
    ) {
        Text("我的", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(vertical = 12.dp))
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
                    selected = container.prefs.theme == value,
                    onClick = { container.prefs.theme = value },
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
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = {
            container.prefs.clearSession()
            container.prefs.lastReadMsgId = ""
            onSignedOut()
        }) { Text("退出登录") }
    }
}
