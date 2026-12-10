package app.nova.player.domain

import app.nova.player.playback.formatTime
import java.util.Locale

object Formatters {
    /** 1536 -> "1.5 KB", 1.4 GiB -> "1.4 GB" (1024 based, one decimal from KB up). */
    fun bytes(size: Long): String {
        if (size < 0) return "--"
        if (size < 1024) return "$size B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = size.toDouble()
        var unit = -1
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return String.format(Locale.ROOT, "%.1f %s", value, units[unit])
    }

    /** Milliseconds as m:ss or h:mm:ss; "--:--" for unknown (0 or negative). */
    fun duration(ms: Long): String = if (ms <= 0) "--:--" else formatTime(ms / 1000.0)

    /** "1080p - 1:32:10 - 1.4 GB" with unknown parts left out. */
    fun videoSubtitle(video: VideoItem): String =
        listOfNotNull(
            video.resolutionLabel,
            if (video.durationMs > 0) duration(video.durationMs) else null,
            if (video.sizeBytes > 0) bytes(video.sizeBytes) else null,
        ).joinToString("  ·  ")
}
