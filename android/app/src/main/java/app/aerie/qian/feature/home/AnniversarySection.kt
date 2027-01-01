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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.aerie.qian.core.storage.AnniversaryItem
import app.aerie.qian.core.storage.AnniversaryStore
import java.time.LocalDate

/** 首页「即将到来的纪念日」：列表展示 + 添加/删除，数据只存本机。 */
@Composable
fun AnniversarySection(store: AnniversaryStore) {
    var items by remember { mutableStateOf(store.load()) }
    var showEditor by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<AnniversaryItem?>(null) }

    if (items.isEmpty()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text("还没有纪念日", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            Text("在一起的日子、生日都值得纪念", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { showEditor = true }) { Text("添加一个") }
        }
        if (showEditor) {
            AnniversaryEditorDialog(onDismiss = { showEditor = false }) { name, date ->
                store.add(name, date.year, date.monthValue, date.dayOfMonth)
                items = store.load()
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
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            sortedOccurrences(items, today).take(3).forEach { occ ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(occ.item.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "${occ.nextDate.year} 年 ${occ.nextDate.monthValue} 月 ${occ.nextDate.dayOfMonth} 日",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        countdownLabel(occ, today),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(onClick = { pendingDelete = occ.item }) { Text("删除") }
                }
            }
            if (items.size > 3) {
                Text("共 ${items.size} 个，显示最近 3 个", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = { showEditor = true }) { Text("再添加一个") }
        }
    }

    if (showEditor) {
        AnniversaryEditorDialog(onDismiss = { showEditor = false }) { name, date ->
            store.add(name, date.year, date.monthValue, date.dayOfMonth)
            items = store.load()
            showEditor = false
        }
    }
    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除纪念日") },
            text = { Text("确定删除「${item.name}」吗？只影响本机显示。") },
            confirmButton = {
                TextButton(onClick = {
                    store.remove(item.id)
                    items = store.load()
                    pendingDelete = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun AnniversaryEditorDialog(onDismiss: () -> Unit, onAdd: (String, LocalDate) -> Unit) {
    var name by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加纪念日") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称（如：在一起）") }, singleLine = true)
                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it; error = "" },
                    label = { Text("日期（格式 2027-01-01）") },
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
                    name.isBlank() -> error = "请填写名称"
                    date == null -> error = "日期格式应为 2027-01-01"
                    else -> onAdd(name, date)
                }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
