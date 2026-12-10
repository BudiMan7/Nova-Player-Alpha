package app.nova.player.mpv

import android.view.Surface

/** Callbacks from the libmpv event thread. They arrive on a thread that is NOT the engine thread. */
interface MpvEventListener {
    /** Property changed to "unavailable" (no value). */
    fun onProperty(name: String)
    fun onProperty(name: String, value: Boolean)
    fun onProperty(name: String, value: Long)
    fun onProperty(name: String, value: Double)
    fun onProperty(name: String, value: String)

    /** `mpv_event_id` of an event without payload that NOVA cares about. */
    fun onEvent(eventId: Int)
    fun onEndFile(reason: Int, error: Int)
    fun onLog(prefix: String, level: Int, text: String)
}

/**
 * Thin, synchronous seam over libmpv. Every method returns the raw mpv error code (0 = success,
 * negative = error) instead of throwing. Implementations are NOT thread-safe: the engine calls
 * them from one dedicated thread only.
 */
interface MpvBackend {
    var listener: MpvEventListener?

    /** Null if the native libraries loaded; otherwise why they did not. */
    fun nativeLoadError(): String?

    fun create(): Int
    fun setOption(name: String, value: String): Int
    fun init(): Int
    fun observe(name: String, format: Int): Int
    fun command(args: List<String>): Int

    fun setPropertyString(name: String, value: String): Int
    fun setPropertyBoolean(name: String, value: Boolean): Int
    fun getPropertyString(name: String): String?
    fun getPropertyBoolean(name: String): Boolean?
    fun getPropertyInt(name: String): Int?

    fun attachSurface(surface: Surface): Int
    fun detachSurface(): Int

    fun errorString(code: Int): String

    /** Blocks until libmpv's event thread has stopped. Never call from a listener callback. */
    fun destroy()
}
