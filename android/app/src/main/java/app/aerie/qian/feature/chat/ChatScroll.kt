// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.chat

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import app.aerie.qian.domain.usecase.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** 当前列表是否停在底部（空列表视为底部）。 */
fun LazyListState.isAtBottom(): Boolean {
    val info = layoutInfo
    if (info.totalItemsCount == 0) return true
    return (info.visibleItemsInfo.lastOrNull()?.index ?: -1) >= info.totalItemsCount - 1
}

/** 滚到最后一项（消息数 + 日期分组数）。 */
fun scrollToLatest(scope: CoroutineScope, listState: LazyListState, messages: List<ChatMessage>) {
    if (messages.isEmpty()) return
    val days = messages.map { dayLabel(it.time) }.distinct().size
    scope.launch { listState.scrollToItem(messages.size + days - 1) }
}

/**
 * 滚动锚定：用户停在底部时，新消息上屏自动滚到最新一条；
 * 用户上翻查看历史时 prevBottom 为 false，不被新消息打断。
 * 用「上一次布局时是否在底部」判断，避免新消息撑高内容后误判为已离开底部。
 */
@Composable
fun rememberChatBottomStick(listState: LazyListState) {
    LaunchedEffect(listState) {
        var prevCount = 0
        var prevBottom = true
        snapshotFlow {
            val info = listState.layoutInfo
            info.totalItemsCount to (info.visibleItemsInfo.lastOrNull()?.index ?: -1)
        }.collect { (count, last) ->
            val countChanged = count != prevCount
            if (countChanged && prevBottom && count > 0) {
                listState.animateScrollToItem(count - 1)
            }
            // 滚动后布局稳定时会再发一次同 count 的事件，重新按真实位置判定底部
            if (!countChanged || !prevBottom) {
                prevBottom = last >= count - 1
            }
            android.util.Log.i("AerieList", "count=$count last=$last bottom=$prevBottom")
            prevCount = count
        }
    }
}
