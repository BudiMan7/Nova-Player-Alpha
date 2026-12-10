package app.nova.player.player

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class GestureKind { NONE, SEEK, BRIGHTNESS, VOLUME, IGNORED }

/** Which of the touch gestures the user allows (settings). */
data class GestureAllowed(val seek: Boolean, val brightness: Boolean, val volume: Boolean)

/**
 * Turns the finger movement of one drag into one kind of gesture. The direction is decided once,
 * after the finger moved past the touch slop: mostly sideways = seek, mostly vertical = brightness
 * on the left half of the screen and volume on the right half.
 */
class DragTracker(
    private val widthPx: Float,
    private val heightPx: Float,
    private val startX: Float,
    private val allowed: GestureAllowed,
    private val slopPx: Float = 24f,
) {
    var kind: GestureKind = GestureKind.NONE
        private set
    private var dx = 0f
    private var dy = 0f

    /** Adds finger movement; returns true when the gesture is active (not ignored, not undecided). */
    fun onDrag(deltaX: Float, deltaY: Float): Boolean {
        dx += deltaX
        dy += deltaY
        if (kind == GestureKind.NONE && max(abs(dx), abs(dy)) >= slopPx) {
            val horizontal = abs(dx) > abs(dy)
            kind = when {
                horizontal -> if (allowed.seek) GestureKind.SEEK else GestureKind.IGNORED
                startX < widthPx / 2 -> if (allowed.brightness) GestureKind.BRIGHTNESS else GestureKind.IGNORED
                else -> if (allowed.volume) GestureKind.VOLUME else GestureKind.IGNORED
            }
        }
        return kind == GestureKind.SEEK || kind == GestureKind.BRIGHTNESS || kind == GestureKind.VOLUME
    }

    /** Seconds to jump for the sideways movement so far: a swipe over the whole width is [SECONDS_PER_SCREEN]. */
    fun seekDeltaSec(): Int = if (kind == GestureKind.SEEK) (dx / widthPx * SECONDS_PER_SCREEN).roundToInt() else 0

    /** Brightness or volume change as a fraction of the full range; swiping up is positive. */
    fun levelDelta(): Float = if (kind == GestureKind.BRIGHTNESS || kind == GestureKind.VOLUME) -dy / (heightPx * LEVEL_TRAVEL) else 0f

    companion object {
        const val SECONDS_PER_SCREEN = 120
        /** Moving over this share of the screen height covers the full range. */
        const val LEVEL_TRAVEL = 0.8f
    }
}

object GestureLogic {
    /** The target of a seek gesture, kept inside the video. Unknown duration (0) only limits the start. */
    fun seekTarget(positionMs: Long, deltaSec: Int, durationMs: Long): Long {
        val target = positionMs + deltaSec * 1000L
        return if (durationMs > 0) target.coerceIn(0, durationMs) else max(0, target)
    }

    /** "+0:23" / "-1:05" for the seek preview. */
    fun signedTime(deltaSec: Int): String {
        val a = abs(deltaSec)
        val body = "${a / 60}:${(a % 60).toString().padStart(2, '0')}"
        return if (deltaSec < 0) "-$body" else "+$body"
    }

    fun clampLevel(value: Float, min: Float = 0f, max: Float = 1f): Float = min(max, max(min, value))

    /** Which part of the screen a double tap hit: -1 left (back), 0 middle (pause), +1 right (forward). */
    fun doubleTapZone(x: Float, width: Float): Int = when {
        width <= 0f -> 0
        x < width * 0.35f -> -1
        x > width * 0.65f -> 1
        else -> 0
    }
}
