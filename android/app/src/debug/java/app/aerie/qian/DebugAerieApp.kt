// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian

import app.aerie.qian.core.debug.RealDebugTools

/** Debug 变体入口：注入真实调试工具（抓包、相册种子、测试图片）。Release 不含此类。 */
class DebugAerieApp : AerieApp() {
    override fun createContainer(): AppContainer = AppContainer(this, RealDebugTools())
}
