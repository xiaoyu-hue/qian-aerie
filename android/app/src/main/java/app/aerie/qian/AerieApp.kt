// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian

import android.app.Application
import app.aerie.qian.data.OutboxWorker

class AerieApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        if (container.prefs.token.isNotEmpty() && container.outbox.all().isNotEmpty()) {
            OutboxWorker.schedule(this)
        }
    }
}
