package app.nova.player.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.session.MediaSession
import android.os.Build
import app.nova.player.R
import app.nova.player.playback.SessionSnapshot
import app.nova.player.player.PlayerActivity

object NotificationFactory {
    const val CHANNEL_ID = "playback"
    const val NOTIFICATION_ID = 1

    const val ACTION_PREVIOUS = "app.nova.player.action.PREVIOUS"
    const val ACTION_PLAY_PAUSE = "app.nova.player.action.PLAY_PAUSE"
    const val ACTION_NEXT = "app.nova.player.action.NEXT"
    const val ACTION_CLOSE = "app.nova.player.action.CLOSE"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_playback), NotificationManager.IMPORTANCE_LOW)
        channel.setShowBadge(false)
        channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        manager.createNotificationChannel(channel)
    }

    fun openPlayerIntent(context: Context): PendingIntent {
        val intent = Intent(context, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun serviceAction(context: Context, action: String): PendingIntent {
        val intent = Intent(context, PlaybackService::class.java).setAction(action)
        return PendingIntent.getService(context, action.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(context: Context, icon: Int, title: Int, action: String): Notification.Action =
        Notification.Action.Builder(Icon.createWithResource(context, icon), context.getString(title), serviceAction(context, action)).build()

    /** [snapshot] is null only for the placeholder shown while the service starts. */
    fun build(context: Context, token: MediaSession.Token, snapshot: SessionSnapshot?): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context).setPriority(Notification.PRIORITY_LOW)
        }
        builder
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(snapshot?.title ?: context.getString(R.string.app_name))
            .setContentText(snapshot?.subtitle)
            .setContentIntent(openPlayerIntent(context))
            .setDeleteIntent(serviceAction(context, ACTION_CLOSE))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
        if (snapshot != null) {
            builder.addAction(action(context, R.drawable.ic_skip_previous, R.string.action_previous, ACTION_PREVIOUS))
            if (snapshot.isPlaying) {
                builder.addAction(action(context, R.drawable.ic_pause, R.string.action_pause, ACTION_PLAY_PAUSE))
            } else {
                builder.addAction(action(context, R.drawable.ic_play_arrow, R.string.action_play, ACTION_PLAY_PAUSE))
            }
            builder.addAction(action(context, R.drawable.ic_skip_next, R.string.action_next, ACTION_NEXT))
            builder.addAction(action(context, R.drawable.ic_close, R.string.action_close, ACTION_CLOSE))
            builder.setStyle(Notification.MediaStyle().setMediaSession(token).setShowActionsInCompactView(0, 1, 2))
            builder.setOngoing(snapshot.isPlaying)
        }
        return builder.build()
    }
}
