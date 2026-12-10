package app.nova.player.player

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import androidx.core.content.ContextCompat
import app.nova.player.R
import app.nova.player.playback.PlayerController

/**
 * Picture-in-picture for [PlayerActivity]. Needs Android 8 (API 26); on older versions every call
 * does nothing and [supported] is false. The PiP window's play/pause and skip buttons arrive as
 * broadcasts that only this app can send.
 */
@SuppressLint("NewApi") // every use is behind [supported], which checks the Android version
class PipHelper(private val activity: Activity, private val player: PlayerController) {
    val supported: Boolean =
        Build.VERSION.SDK_INT >= 26 && activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private var receiver: BroadcastReceiver? = null

    fun enter(width: Int, height: Int, playing: Boolean, hasPrevious: Boolean, hasNext: Boolean): Boolean {
        if (!supported) return false
        return try {
            activity.enterPictureInPictureMode(params(width, height, playing, hasPrevious, hasNext))
        } catch (e: IllegalStateException) {
            false // the system refused (for example PiP turned off for this app in system settings)
        }
    }

    fun update(width: Int, height: Int, playing: Boolean, hasPrevious: Boolean, hasNext: Boolean) {
        if (!supported) return
        try {
            activity.setPictureInPictureParams(params(width, height, playing, hasPrevious, hasNext))
        } catch (e: IllegalStateException) {
        }
    }

    /** Starts listening for the PiP window's buttons. Safe to call twice. */
    fun register() {
        if (!supported || receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    ACTION_PREVIOUS -> player.previous()
                    ACTION_NEXT -> player.next()
                    ACTION_TOGGLE -> player.togglePause()
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_PREVIOUS)
            addAction(ACTION_NEXT)
            addAction(ACTION_TOGGLE)
        }
        ContextCompat.registerReceiver(activity, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiver = r
    }

    fun unregister() {
        receiver?.let {
            try {
                activity.unregisterReceiver(it)
            } catch (e: IllegalArgumentException) {
            }
        }
        receiver = null
    }

    private fun params(width: Int, height: Int, playing: Boolean, hasPrevious: Boolean, hasNext: Boolean): PictureInPictureParams {
        val (w, h) = PipPolicy.ratio(width, height)
        val actions = buildList {
            if (hasPrevious) add(action(R.drawable.ic_skip_previous, "Previous", ACTION_PREVIOUS, 1))
            add(
                if (playing) action(R.drawable.ic_pause, "Pause", ACTION_TOGGLE, 2)
                else action(R.drawable.ic_play_arrow, "Play", ACTION_TOGGLE, 2),
            )
            if (hasNext) add(action(R.drawable.ic_skip_next, "Next", ACTION_NEXT, 3))
        }
        return PictureInPictureParams.Builder().setAspectRatio(Rational(w, h)).setActions(actions).build()
    }

    private fun action(icon: Int, title: String, action: String, requestCode: Int): RemoteAction {
        val intent = PendingIntent.getBroadcast(
            activity, requestCode, Intent(action).setPackage(activity.packageName), PendingIntent.FLAG_IMMUTABLE,
        )
        return RemoteAction(Icon.createWithResource(activity, icon), title, title, intent)
    }

    private companion object {
        const val ACTION_PREVIOUS = "app.nova.player.pip.PREVIOUS"
        const val ACTION_NEXT = "app.nova.player.pip.NEXT"
        const val ACTION_TOGGLE = "app.nova.player.pip.TOGGLE"
    }
}
