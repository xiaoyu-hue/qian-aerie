// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.widgets

import android.content.Context
import androidx.glance.appwidget.updateAll

/** 关键事件（收发消息、退出登录）后主动刷新三个小组件，避免只能等 30 分钟周期刷新。 */
suspend fun refreshWidgets(context: Context) {
    runCatching { DaysTogetherWidget().updateAll(context) }
    runCatching { PeerStatusWidget().updateAll(context) }
    runCatching { QuickHeartWidget().updateAll(context) }
}
