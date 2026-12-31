package app.aerie.qian.feature.chat

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow

/**
 * 滚动锚定：用户停在底部时，新消息上屏自动滚到最新一条；
 * 用户上翻查看历史时 stickToBottom 变为 false，不被新消息打断。
 */
@Composable
fun rememberChatBottomStick(listState: LazyListState, updateKey: Int) {
    var stickToBottom by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.canScrollForward }.collect { stickToBottom = !it }
    }
    LaunchedEffect(updateKey) {
        val total = listState.layoutInfo.totalItemsCount
        if (stickToBottom && total > 0) listState.animateScrollToItem(total - 1)
    }
}
