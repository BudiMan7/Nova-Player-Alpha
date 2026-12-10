package app.nova.player.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import app.nova.player.app.NovaApplication
import app.nova.player.ui.common.LocalContainer
import app.nova.player.ui.theme.NovaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is dark only, so the system bar icons must be light whatever the phone's own theme is.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val container = (application as NovaApplication).container
        setContent {
            CompositionLocalProvider(LocalContainer provides container) {
                NovaTheme {
                    Surface(Modifier.fillMaxSize()) { MainScreen() }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // The user may have changed the permission in system settings.
        (application as NovaApplication).container.refreshAccess()
    }
}
