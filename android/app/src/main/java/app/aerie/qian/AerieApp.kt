// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian

import android.app.Application
import app.aerie.qian.core.security.CrashLog
import app.aerie.qian.data.OutboxWorker

open class AerieApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this, BuildConfig.VERSION_NAME)
        container = createContainer()
        if (container.prefs.token.isNotEmpty() && container.outbox.all().isNotEmpty()) {
            OutboxWorker.schedule(this)
        }
    }

    /** Debug 变体覆写以注入调试工具；Release 使用默认（无调试能力）实现。 */
    protected open fun createContainer(): AppContainer = AppContainer(this)
}
