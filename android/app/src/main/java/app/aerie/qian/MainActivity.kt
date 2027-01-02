// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.fragment.app.FragmentActivity
import app.aerie.qian.core.designsystem.AerieTheme
import app.aerie.qian.core.security.IntegrityCheck
import app.aerie.qian.ui.AerieShell

class MainActivity : FragmentActivity() {
    private val container get() = (application as AerieApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (!IntegrityCheck.verify(this)) {
            android.util.Log.e("AerieSecurity", "signature_check_failed")
            finishAffinity()
            return
        }
        applyRecentTasksMask()
        setContent {
            val dark = when (container.theme) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            AerieTheme(darkTheme = dark) {
                AerieShell(container)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyRecentTasksMask()
    }

    override fun onStop() {
        container.appLock.onBackgrounded()
        super.onStop()
    }

    /** 最近任务遮罩：开启后任务切换预览不显示本应用内容。 */
    private fun applyRecentTasksMask() {
        if (container.appLock.recentTasksMask) {
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
