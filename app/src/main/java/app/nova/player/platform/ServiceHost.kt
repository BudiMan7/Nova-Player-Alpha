package app.nova.player.platform

import android.content.Context
import android.content.Intent
import android.os.Build
import app.nova.player.playback.PlaybackHost

/** Runs the media service (notification, lock screen controls) for as long as a video is open. */
class ServiceHost(context: Context) : PlaybackHost {
    private val context = context.applicationContext

    override fun onSessionStarted() {
        val intent = Intent(context, PlaybackService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent) else context.startService(intent)
        } catch (_: Exception) {
            // Android may refuse a foreground service start from the background. The video still
            // plays; only the notification is missing.
        }
    }

    override fun onSessionEnded() {
        context.stopService(Intent(context, PlaybackService::class.java))
    }
}
