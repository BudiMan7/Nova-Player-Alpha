package app.nova.player.platform

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import app.nova.player.playback.PlayerController
import app.nova.player.playback.PlayerControllerProvider
import app.nova.player.playback.SessionSnapshot
import app.nova.player.playback.SessionState
import app.nova.player.playback.sessionSnapshot
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while a video is open (screen off, app in the background) and shows
 * the notification and lock screen controls. It owns no playback state: everything it shows is
 * derived from [PlayerController], and every button calls the player.
 *
 * The service stays in the foreground for the whole session, paused or not. Leaving the
 * foreground while paused would make Android 12+ refuse to promote it again from the background.
 */
class PlaybackService : Service() {
    private val player: PlayerController get() = (application as PlayerControllerProvider).playerController
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var session: MediaSession

    private var shown: SessionSnapshot? = null
    private var shownAtMs = 0L
    private var noisyRegistered = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && player.ui.value.isPlaying) player.pause()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NotificationFactory.ensureChannel(this)
        session = MediaSession(this, "NOVA Player").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { player.play() }
                override fun onPause() { player.pause() }
                override fun onSkipToNext() { player.next() }
                override fun onSkipToPrevious() { player.previous() }
                override fun onSeekTo(pos: Long) { player.seekTo(pos) }
                override fun onStop() { player.stop() }
            })
            setSessionActivity(NotificationFactory.openPlayerIntent(this@PlaybackService))
            isActive = true
        }
        registerReceiver(noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        noisyRegistered = true
        scope.launch { player.ui.collect { refresh() } }
        scope.launch { player.position.collect { resyncPosition() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            NotificationFactory.ACTION_PLAY_PAUSE -> player.togglePause()
            NotificationFactory.ACTION_NEXT -> player.next()
            NotificationFactory.ACTION_PREVIOUS -> player.previous()
            NotificationFactory.ACTION_CLOSE -> player.stop()
        }
        // Whoever started us with startForegroundService() expects this within a few seconds.
        val snapshot = currentSnapshot()
        enterForeground(NotificationFactory.build(this, session.sessionToken, snapshot))
        if (snapshot == null) {
            stopSelf()
        } else {
            publish(snapshot)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        if (noisyRegistered) unregisterReceiver(noisyReceiver)
        session.isActive = false
        session.release()
        super.onDestroy()
    }

    private fun currentSnapshot() = sessionSnapshot(player.ui.value, player.position.value)

    private fun refresh() {
        val snapshot = currentSnapshot() ?: return // the host stops this service when the session ends
        if (shown?.sameDisplayAs(snapshot) == true) return
        publish(snapshot)
    }

    private fun publish(snapshot: SessionSnapshot) {
        shown = snapshot
        shownAtMs = SystemClock.elapsedRealtime()
        updateSession(snapshot)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NotificationFactory.NOTIFICATION_ID, NotificationFactory.build(this, session.sessionToken, snapshot))
    }

    /** After a seek the system's extrapolated position is wrong; tell it the real one. */
    private fun resyncPosition() {
        val last = shown ?: return
        val now = currentSnapshot() ?: return
        val elapsed = SystemClock.elapsedRealtime() - shownAtMs
        val expected = last.positionMs + if (last.isPlaying) (elapsed * last.speed).toLong() else 0L
        if (abs(now.positionMs - expected) > DRIFT_TOLERANCE_MS) {
            shown = now
            shownAtMs = SystemClock.elapsedRealtime()
            updateSession(now)
        }
    }

    private fun updateSession(snapshot: SessionSnapshot) {
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, snapshot.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, snapshot.subtitle)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, snapshot.durationMs)
                .build(),
        )
        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP
        if (snapshot.canNext) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        if (snapshot.canPrevious) actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        val code = when (snapshot.state) {
            SessionState.PLAYING -> PlaybackState.STATE_PLAYING
            SessionState.PAUSED -> PlaybackState.STATE_PAUSED
            SessionState.BUFFERING -> PlaybackState.STATE_BUFFERING
            SessionState.ERROR -> PlaybackState.STATE_ERROR
        }
        val speed = if (snapshot.isPlaying) snapshot.speed else 0f
        session.setPlaybackState(
            PlaybackState.Builder().setActions(actions).setState(code, snapshot.positionMs, speed, SystemClock.elapsedRealtime()).build(),
        )
    }

    private fun enterForeground(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NotificationFactory.NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NotificationFactory.NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // Refused by the system (for example a restricted background start); playback goes on.
        }
    }

    private companion object {
        const val DRIFT_TOLERANCE_MS = 2_000L
    }
}
