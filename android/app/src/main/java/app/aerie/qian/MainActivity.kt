package app.aerie.qian

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.aerie.qian.core.designsystem.AerieTheme
import app.aerie.qian.ui.AerieShell

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as AerieApp).container
        setContent {
            AerieTheme {
                AerieShell(container)
            }
        }
    }
}
