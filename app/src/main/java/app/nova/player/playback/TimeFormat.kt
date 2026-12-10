package app.nova.player.playback

import java.util.Locale

/** `m:ss` or `h:mm:ss`; `--:--` when the value is unknown or not a finite number. */
fun formatTime(seconds: Double?): String {
    if (seconds == null || seconds.isNaN() || seconds.isInfinite() || seconds < 0) return "--:--"
    val total = seconds.toLong()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}
