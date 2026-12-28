package app.aerie.qian.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import app.aerie.qian.AppContainer
import app.aerie.qian.feature.auth.AuthScreen
import app.aerie.qian.feature.chat.ChatScreen
import app.aerie.qian.feature.pairing.PairingScreen

private val Tabs = listOf("我们", "消息", "时刻", "我的")

@Composable
fun AerieShell(container: AppContainer) {
    var authenticated by remember { mutableStateOf(container.prefs.token.isNotEmpty()) }
    var paired by remember { mutableStateOf(container.prefs.pairId.isNotEmpty()) }
    var selected by remember { mutableIntStateOf(1) }

    if (!authenticated) {
        AuthScreen(container) { authenticated = true }
        return
    }
    if (!paired) {
        PairingScreen(container) { paired = true }
        return
    }

    Scaffold(bottomBar = {
        NavigationBar {
            Tabs.forEachIndexed { index, label ->
                NavigationBarItem(
                    selected = selected == index,
                    onClick = { selected = index },
                    icon = { Text("·") },
                    label = { Text(label) },
                )
            }
        }
    }) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (selected) {
                1 -> ChatScreen(container)
                else -> PlaceholderScreen(Tabs[selected])
            }
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text("将在后续阶段实现", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
