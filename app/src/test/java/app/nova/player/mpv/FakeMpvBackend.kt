package app.nova.player.mpv

import android.view.Surface

/** Scriptable [MpvBackend] that records every call, for engine unit tests. */
class FakeMpvBackend : MpvBackend {
    override var listener: MpvEventListener? = null

    val calls = mutableListOf<String>()
    val options = linkedMapOf<String, String>()
    val properties = mutableMapOf<String, String>()
    val intProperties = mutableMapOf<String, Int>()
    val boolProperties = mutableMapOf<String, Boolean>()
    val observed = mutableListOf<Pair<String, Int>>()

    var loadError: String? = null
    var createResult = 0
    var initResult = 0
    var attachResult = 0
    var detachResult = 0
    var commandResult = 0
    var rejectOption: String? = null

    /** Number of `vo-configured` reads that still answer true before it flips to false. */
    var voConfiguredReads = 0
    var neverUnconfigureVo = false
    var destroyed = false

    private var voReads = 0

    override fun nativeLoadError() = loadError

    override fun create(): Int { calls += "create"; return createResult }

    override fun setOption(name: String, value: String): Int {
        calls += "option:$name=$value"
        if (name == rejectOption) return MpvErrorCode.OPTION_NOT_FOUND
        options[name] = value
        return 0
    }

    override fun init(): Int { calls += "init"; return initResult }

    override fun observe(name: String, format: Int): Int {
        calls += "observe:$name"
        observed += name to format
        return 0
    }

    override fun command(args: List<String>): Int { calls += "cmd:" + args.joinToString(" "); return commandResult }

    /** Property names whose `set` is refused (returns an mpv error). */
    val rejectProperties = mutableSetOf<String>()

    override fun setPropertyString(name: String, value: String): Int {
        calls += "set:$name=$value"
        if (name in rejectProperties) return MpvErrorCode.PROPERTY_ERROR
        properties[name] = value
        return 0
    }

    override fun setPropertyBoolean(name: String, value: Boolean): Int {
        calls += "setbool:$name=$value"
        boolProperties[name] = value
        return 0
    }

    val intReads = mutableListOf<String>()

    override fun getPropertyInt(name: String): Int? {
        intReads += name
        return intProperties[name]
    }

    override fun getPropertyString(name: String): String? = properties[name]

    override fun getPropertyBoolean(name: String): Boolean? {
        calls += "getbool:$name"
        if (name != MpvProp.VO_CONFIGURED) return boolProperties[name]
        if (neverUnconfigureVo) return true
        return voReads++ < voConfiguredReads
    }

    override fun attachSurface(surface: Surface): Int { calls += "attach"; return attachResult }
    override fun detachSurface(): Int { calls += "detach"; return detachResult }

    override fun errorString(code: Int): String = "fake error $code"

    override fun destroy() { calls += "destroy"; destroyed = true; listener = null }
}
