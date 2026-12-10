package app.nova.player.settings

import app.nova.player.mpv.MpvEngineConfig
import app.nova.player.mpv.MpvOpt
import java.util.Locale

/** App-private folders libmpv needs (see [MpvEngineConfig.configDir] and `cacheDir`). */
data class MpvPaths(val configDir: String, val cacheDir: String)

/**
 * The single place where [AppSettings] become libmpv options. Two kinds exist:
 *
 *  * [engineConfig]: options that must be set before the player is created. Changing one means
 *    a new native player, which happens the next time a video is opened.
 *  * [liveProperties]: options mpv accepts while running; the controller sends them after start
 *    and again whenever they change.
 *
 * Every name comes from `MpvNames.kt` and every value is exported by the host tests so that
 * tools/verify_mpv_values.py can compare it with the mpv manual.
 */
object MpvSettingsMapper {
    private const val MIB = 1024L * 1024L

    /** The highest volume the boost slider can reach; also written to `volume-max`. */
    const val VOLUME_MAX_PERCENT = 200

    fun engineConfig(s: AppSettings, paths: MpvPaths? = null): MpvEngineConfig = MpvEngineConfig(
        vo = s.videoOutput.mpv,
        hwdec = s.decoder.mpv,
        profile = s.quality.mpvProfile,
        demuxerMaxBytes = s.bufferMb * MIB,
        demuxerMaxBackBytes = s.bufferMb * MIB / 2,
        configDir = paths?.configDir,
        cacheDir = paths?.cacheDir,
    )

    /** Ordered name to value pairs; the order is stable so that diffs are cheap and tests simple. */
    fun liveProperties(s: AppSettings): Map<String, String> = linkedMapOf(
        // video
        MpvOpt.DEBAND to yesNo(s.deband),
        MpvOpt.TONE_MAPPING to s.toneMapping.mpv,
        MpvOpt.VD_LAVC_FAST to yesNo(s.fastDecode),
        MpvOpt.VD_LAVC_SKIPLOOPFILTER to if (s.fastDecode) "nonref" else "default",
        // audio
        MpvOpt.AUDIO_CHANNELS to s.audioChannels.mpv,
        MpvOpt.AF to s.normalization.mpvFilter,
        MpvOpt.AUDIO_PITCH_CORRECTION to yesNo(s.pitchCorrection),
        MpvOpt.VOLUME_MAX to VOLUME_MAX_PERCENT.toString(),
        MpvOpt.ALANG to s.audioLanguages,
        // seeking
        MpvOpt.HR_SEEK to s.seekMode.mpv,
        // subtitles
        MpvOpt.SLANG to s.subtitleLanguages,
        MpvOpt.SUB_SCALE to number(s.subtitleScale, 2),
        MpvOpt.SUB_COLOR to s.subtitleColor.mpv,
        MpvOpt.SUB_OUTLINE_SIZE to number(s.subtitleOutline.size, 2),
        MpvOpt.SUB_SHADOW_OFFSET to number(s.subtitleShadow.offset, 1),
        MpvOpt.SUB_BOLD to yesNo(s.subtitleBold),
        MpvOpt.SUB_POS to s.subtitlePosition.toString(),
        MpvOpt.SUB_FONT to s.subtitleFont.mpv,
        MpvOpt.SUB_ASS_OVERRIDE to if (s.subtitleForceStyle) "force" else "scale",
    )

    /** The properties whose value differs from what was applied before (everything if [applied] is null). */
    fun changed(applied: Map<String, String>?, next: Map<String, String>): List<Pair<String, String>> =
        next.filter { (name, value) -> applied?.get(name) != value }.toList()

    private fun yesNo(v: Boolean) = if (v) "yes" else "no"

    private fun number(v: Float, decimals: Int) = String.format(Locale.ROOT, "%.${decimals}f", v)
}
