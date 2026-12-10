package app.nova.player.mpv

/**
 * Options applied before `mpv_initialize`. Defaults follow upstream mpv-android's Android
 * configuration; they are a starting point that still has to be verified on a real device.
 * Everything here is "start-up only": changing it means creating a new native player, which the
 * PlayerController does the next time a video is opened.
 */
data class MpvEngineConfig(
    /** `gpu` is the conservative choice; `gpu-next` is an experiment. */
    val vo: String = "gpu",
    val hwdec: String = "mediacodec,mediacodec-copy",
    val hwdecCodecs: String = "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1",
    val ao: String = "audiotrack,opensles",
    /** A predefined mpv profile (`fast` / `high-quality`), applied before the other options. */
    val profile: String? = null,
    /** Bytes the demuxer may read ahead / keep behind the playback position. Null = mpv default. */
    val demuxerMaxBytes: Long? = null,
    val demuxerMaxBackBytes: Long? = null,
    /** Directory holding `fonts.conf` (libass finds the Android system fonts through it). */
    val configDir: String? = null,
    /** Directory for the GPU shader cache; avoids recompiling shaders on every start. */
    val cacheDir: String? = null,
    /** Extra raw options, applied last. Only for experiments; names are not verified. */
    val extraOptions: Map<String, String> = emptyMap(),
) {
    /** Options in the order they are applied. */
    fun preInitOptions(): List<Pair<String, String>> = buildList {
        // A profile is a bundle of option values, so it goes first and the explicit options win.
        if (profile != null) add(MpvOpt.PROFILE to profile)
        add(MpvOpt.VO to vo)
        add(MpvOpt.GPU_CONTEXT to "android")
        add(MpvOpt.OPENGL_ES to "yes")
        add(MpvOpt.HWDEC to hwdec)
        add(MpvOpt.HWDEC_CODECS to hwdecCodecs)
        add(MpvOpt.AO to ao)
        add(MpvOpt.AUDIO_SET_MEDIA_ROLE to "yes")
        // Keep the last frame on screen at end of file instead of idling (eof-reached turns true).
        add(MpvOpt.KEEP_OPEN to "yes")
        // A video-less window would fail before a Surface exists; enabled when one attaches.
        add(MpvOpt.FORCE_WINDOW to "no")
        add(MpvOpt.IDLE to "yes")
        if (demuxerMaxBytes != null) add(MpvOpt.DEMUXER_MAX_BYTES to demuxerMaxBytes.toString())
        if (demuxerMaxBackBytes != null) add(MpvOpt.DEMUXER_MAX_BACK_BYTES to demuxerMaxBackBytes.toString())
        if (configDir != null) {
            add(MpvOpt.CONFIG to "yes")
            add(MpvOpt.CONFIG_DIR to configDir)
        }
        if (cacheDir != null) {
            add(MpvOpt.GPU_SHADER_CACHE_DIR to cacheDir)
            add(MpvOpt.ICC_CACHE_DIR to cacheDir)
        }
        addAll(extraOptions.toList())
    }
}
