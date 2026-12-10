package app.nova.player.mpv

import android.content.Context
import android.util.Log
import android.view.Surface

/**
 * JNI entry points of libplayer.so (see app/src/main/jni). The native side looks this class up
 * by name and calls the static callbacks below, so renaming anything here requires the matching
 * change in jni_utils.cpp (and the ProGuard keep rule).
 *
 * Only [NativeMpvBackend] should use this object. libmpv is a process-wide singleton here
 * (one global mpv handle), so there can be only one native player at a time.
 */
object MpvLib {
    private const val TAG = "NovaMpv"

    /** Null when both libraries loaded, otherwise the reason. */
    @JvmStatic
    val loadError: String? = loadNativeLibraries()

    private fun loadNativeLibraries(): String? {
        return try {
            // libplayer links against libmpv and the FFmpeg libs, which sit next to it in the APK.
            System.loadLibrary("mpv")
            System.loadLibrary("player")
            null
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "native libraries could not be loaded", e)
            e.message ?: "UnsatisfiedLinkError"
        }
    }

    /** Receiver of the native callbacks. Set by [NativeMpvBackend]. */
    @Volatile
    @JvmStatic
    var listener: MpvEventListener? = null

    // ---- native methods (implemented in app/src/main/jni) ----
    @JvmStatic external fun create(appContext: Context): Int
    @JvmStatic external fun init(): Int
    @JvmStatic external fun destroy()
    @JvmStatic external fun command(args: Array<String>): Int
    @JvmStatic external fun errorString(code: Int): String

    @JvmStatic external fun setOptionString(option: String, value: String): Int
    @JvmStatic external fun getPropertyBoolean(property: String): Boolean?
    @JvmStatic external fun setPropertyBoolean(property: String, value: Boolean): Int
    @JvmStatic external fun getPropertyString(property: String): String?
    @JvmStatic external fun setPropertyString(property: String, value: String): Int
    @JvmStatic external fun observeProperty(property: String, format: Int): Int

    @JvmStatic external fun attachSurface(surface: Surface): Int
    @JvmStatic external fun detachSurface(): Int

    // Implemented natively (property.cpp). The Double setters are not used yet.
    @JvmStatic external fun getPropertyInt(property: String): Int?
    @JvmStatic external fun setPropertyInt(property: String, value: Int): Int
    @JvmStatic external fun getPropertyDouble(property: String): Double?
    @JvmStatic external fun setPropertyDouble(property: String, value: Double): Int

    // ---- callbacks invoked from the libmpv event thread ----
    @JvmStatic fun eventProperty(name: String) {
        listener?.onProperty(name)
    }

    @JvmStatic fun eventProperty(name: String, value: Boolean) {
        listener?.onProperty(name, value)
    }

    @JvmStatic fun eventProperty(name: String, value: Long) {
        listener?.onProperty(name, value)
    }

    @JvmStatic fun eventProperty(name: String, value: Double) {
        listener?.onProperty(name, value)
    }

    @JvmStatic fun eventProperty(name: String, value: String) {
        listener?.onProperty(name, value)
    }

    @JvmStatic fun event(eventId: Int) {
        listener?.onEvent(eventId)
    }

    @JvmStatic fun eventEndFile(reason: Int, error: Int) {
        listener?.onEndFile(reason, error)
    }

    @JvmStatic fun logMessage(prefix: String, level: Int, text: String) {
        listener?.onLog(prefix, level, text)
    }
}
