package app.nova.player.mpv

import android.content.Context
import android.view.Surface

/** [MpvBackend] backed by the real libmpv through [MpvLib]. */
class NativeMpvBackend(context: Context) : MpvBackend {
    private val appContext: Context = context.applicationContext

    override var listener: MpvEventListener? = null
        set(value) {
            field = value
            MpvLib.listener = value
        }

    override fun nativeLoadError(): String? = MpvLib.loadError

    override fun create(): Int {
        if (MpvLib.loadError != null) return NovaErrorCode.NATIVE_UNAVAILABLE
        return try {
            MpvLib.create(appContext)
        } catch (e: UnsatisfiedLinkError) {
            NovaErrorCode.NATIVE_UNAVAILABLE
        }
    }

    override fun setOption(name: String, value: String): Int = MpvLib.setOptionString(name, value)
    override fun init(): Int = MpvLib.init()
    override fun observe(name: String, format: Int): Int = MpvLib.observeProperty(name, format)
    override fun command(args: List<String>): Int = MpvLib.command(args.toTypedArray())

    override fun setPropertyString(name: String, value: String): Int =
        MpvLib.setPropertyString(name, value)

    override fun setPropertyBoolean(name: String, value: Boolean): Int =
        MpvLib.setPropertyBoolean(name, value)

    override fun getPropertyString(name: String): String? = MpvLib.getPropertyString(name)
    override fun getPropertyBoolean(name: String): Boolean? = MpvLib.getPropertyBoolean(name)
    override fun getPropertyInt(name: String): Int? = MpvLib.getPropertyInt(name)

    override fun attachSurface(surface: Surface): Int = MpvLib.attachSurface(surface)
    override fun detachSurface(): Int = MpvLib.detachSurface()

    override fun errorString(code: Int): String = MpvLib.errorString(code)

    override fun destroy() {
        MpvLib.destroy()
        listener = null
    }
}
