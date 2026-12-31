// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import app.aerie.qian.core.designsystem.AerieTheme
import app.aerie.qian.core.security.IntegrityCheck
import app.aerie.qian.ui.AerieShell

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (!IntegrityCheck.verify(this)) {
            android.util.Log.e("AerieSecurity", "signature_check_failed")
            finishAffinity()
            return
        }
        val container = (application as AerieApp).container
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
}
