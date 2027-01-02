// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.designsystem

import androidx.compose.ui.unit.dp

/** 4 dp 基准网格的间距令牌，档位与 docs/DESIGN_SYSTEM.md 第 5 节一致。 */
object AerieSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/** 触控目标等非间距的尺寸令牌（≥ 48 dp 可点区域，见设计系统第 5 节）。 */
object AerieSizes {
    val TouchTarget = 48.dp
}
