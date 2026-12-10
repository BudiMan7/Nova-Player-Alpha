package app.nova.player.player

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.nova.player.app.AppContainer
import app.nova.player.app.NovaApplication
import app.nova.player.platform.Permissions
import app.nova.player.playback.PlayerController
import app.nova.player.settings.OrientationMode
import app.nova.player.ui.common.LocalContainer
import app.nova.player.ui.theme.NovaTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The full-screen player. The player itself lives in [PlayerController] (process-wide), so this
 * screen can come and go, rotate, or shrink to picture-in-picture without touching playback.
 */
class PlayerActivity : ComponentActivity() {
    private lateinit var container: AppContainer
    private lateinit var player: PlayerController
    private lateinit var pip: PipHelper

    private var inPip by mutableStateOf(false)
    private var hadItem = false

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* the media notification just stays hidden if refused */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = (application as NovaApplication).container
        player = container.player
        pip = PipHelper(this, player)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        handleIntent(intent)
        // Started from an old notification with nothing playing: close again if no video shows up soon.
        lifecycleScope.launch {
            kotlinx.coroutines.delay(1500)
            if (!hadItem && player.ui.value.item == null) finish()
        }
        if (savedInstanceState == null) askForNotificationsOnce()

        setContent {
            CompositionLocalProvider(LocalContainer provides container) {
                NovaTheme {
                    PlayerScreen(
                        host = PlayerHost(
                            surface = { PlayerSurfaceView(this, player) },
                            brightness = ::currentBrightness,
                            setBrightness = ::applyBrightness,
                            volume = ::currentVolume,
                            setVolume = ::applyVolume,
                            pipSupported = pip.supported,
                            enterPip = ::enterPip,
                            inPip = inPip,
                            close = { player.stop(); finish() },
                            back = ::finish,
                        ),
                    )
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                launch { watchSession() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { watchScreenFlags() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** "Open with NOVA" from another app: play that video. Anything else just shows the running session. */
    private fun handleIntent(intent: Intent?) {
        val view = intent?.takeIf { it.action == Intent.ACTION_VIEW } ?: return
        val uri = view.data ?: return
        // The same intent is delivered again after a rotation or process restore; open it only once.
        if (view.getBooleanExtra(EXTRA_HANDLED, false)) return
        view.putExtra(EXTRA_HANDLED, true)
        player.open(ExternalVideo.fromUri(contentResolver, uri))
    }

    private fun askForNotificationsOnce() {
        val prefs = getSharedPreferences("nova_ui", Context.MODE_PRIVATE)
        if (Permissions.needsNotificationPermission(this) && !prefs.getBoolean("asked_notifications", false)) {
            prefs.edit().putBoolean("asked_notifications", true).apply()
            notificationPermission.launch(Permissions.NOTIFICATIONS)
        }
    }

    /** Closes this screen when the playback session ends (stop button in the notification, end of queue). */
    private suspend fun watchSession() {
        player.ui.collect { ui ->
            if (ui.item != null) hadItem = true else if (hadItem) finish()
        }
    }

    /** Orientation, keep-screen-on and the PiP buttons follow the player's state. */
    private suspend fun watchScreenFlags() {
        combine(player.ui, container.settings.settings) { ui, s -> ui to s }.collect { (ui, s) ->
            val item = ui.item
            if (item != null && !inPip) {
                requestedOrientation = when (OrientationPolicy.choose(s.orientation, item.width, item.height)) {
                    ScreenOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    ScreenOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    ScreenOrientation.SENSOR -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                }
            }
            if (ui.isPlaying) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (inPip && item != null) pip.update(item.width, item.height, ui.isPlaying, ui.hasPrevious, ui.hasNext)
        }
    }

    // ------------------------------------------------------------------ system bars

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    // ------------------------------------------------------------------ brightness and volume

    /** 0..1; the window's own value if the user changed it, otherwise the system setting. */
    private fun currentBrightness(): Float {
        val own = window.attributes.screenBrightness
        if (own >= 0f) return own
        return try {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        } catch (e: Settings.SettingNotFoundException) {
            0.5f
        }
    }

    private fun applyBrightness(level: Float) {
        window.attributes = window.attributes.apply { screenBrightness = level.coerceIn(0.01f, 1f) }
    }

    private val audio get() = getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun currentVolume(): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    private fun applyVolume(level: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level.coerceIn(0f, 1f) * max).toInt(), 0)
        } catch (e: SecurityException) {
            // Some phones refuse while "Do not disturb" is on; the hardware keys still work.
        }
    }

    // ------------------------------------------------------------------ picture-in-picture

    private fun enterPip() {
        val ui = player.ui.value
        val item = ui.item ?: return
        pip.enter(item.width, item.height, ui.isPlaying, ui.hasPrevious, ui.hasNext)
    }

    /** Leaving with Home while a video plays shrinks it into a window (if allowed in settings). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val playing = player.ui.value.isPlaying
        if (PipPolicy.shouldEnterOnLeave(container.settings.settings.value.pictureInPicture, playing, pip.supported)) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            pip.register()
        } else {
            pip.unregister()
            // Closed with the window's X button: the activity is no longer visible, only created.
            // Expanded again: it is started. (This rule is from Android's PiP guidance; not yet
            // confirmed on the target phone.)
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                player.stop()
                finish()
            }
        }
    }

    // ------------------------------------------------------------------ leaving the screen

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !inPip && !container.settings.settings.value.backgroundPlayback) {
            player.pause()
        }
    }

    override fun onDestroy() {
        pip.unregister()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_HANDLED = "app.nova.player.HANDLED"
    }
}
