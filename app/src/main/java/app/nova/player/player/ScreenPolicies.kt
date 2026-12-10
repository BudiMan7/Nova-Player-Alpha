package app.nova.player.player

import app.nova.player.settings.OrientationMode

enum class ScreenOrientation { LANDSCAPE, PORTRAIT, SENSOR }

object OrientationPolicy {
    /** [width] / [height] of the video; 0 when not known yet (then the phone's rotation decides). */
    fun choose(mode: OrientationMode, width: Int, height: Int): ScreenOrientation = when (mode) {
        OrientationMode.SENSOR -> ScreenOrientation.SENSOR
        OrientationMode.LANDSCAPE -> ScreenOrientation.LANDSCAPE
        OrientationMode.VIDEO -> when {
            width <= 0 || height <= 0 -> ScreenOrientation.SENSOR
            height > width -> ScreenOrientation.PORTRAIT
            else -> ScreenOrientation.LANDSCAPE
        }
    }
}

object PipPolicy {
    /** Android refuses ratios outside roughly 1:2.39 .. 2.39:1; stay inside them. */
    const val MIN_RATIO = 0.42
    const val MAX_RATIO = 2.39

    /** Width and height for the PiP window's aspect ratio. Unknown size = 16:9. */
    fun ratio(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 16 to 9
        val r = width.toDouble() / height
        return when {
            r < MIN_RATIO -> 42 to 100
            r > MAX_RATIO -> 239 to 100
            else -> width to height
        }
    }

    /** Auto-enter only while a video actually plays; paused or finished videos stay put. */
    fun shouldEnterOnLeave(enabledInSettings: Boolean, playing: Boolean, supported: Boolean): Boolean =
        enabledInSettings && playing && supported
}
