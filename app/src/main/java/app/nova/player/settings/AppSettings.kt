package app.nova.player.settings

import app.nova.player.domain.SortSpec
import app.nova.player.playback.AspectMode

/** libmpv's video output driver. `gpu-next` is the newer libplacebo renderer (experimental here). */
enum class VideoOutput(val mpv: String) { GPU("gpu"), GPU_NEXT("gpu-next") }

/** Which hardware decoder mpv may use (`hwdec`). Software is `no`. */
enum class DecoderMode(val mpv: String) {
    HARDWARE("mediacodec,mediacodec-copy"),
    HARDWARE_COPY("mediacodec-copy"),
    SOFTWARE("no"),
}

/** Predefined mpv profiles for the `gpu` video output. */
enum class QualityPreset(val mpvProfile: String?) {
    FAST("fast"),
    BALANCED(null),
    HIGH("high-quality"),
}

enum class ToneMapping(val mpv: String) {
    AUTO("auto"),
    MOBIUS("mobius"),
    HABLE("hable"),
    BT2390("bt.2390"),
    REINHARD("reinhard"),
    CLIP("clip"),
}

/** When to use precise (non-keyframe) seeks; maps to `hr-seek`. */
enum class SeekMode(val mpv: String) { BALANCED("default"), PRECISE("yes"), FAST("no") }

enum class AudioChannels(val mpv: String) { AUTO("auto-safe"), STEREO("stereo") }

/** Loudness normalization through an FFmpeg audio filter (`lavfi`). */
enum class Normalization(val mpvFilter: String) {
    OFF(""),
    DYNAMIC("lavfi=dynaudnorm"),
    EBU_R128("lavfi=loudnorm"),
}

enum class SubtitleFont(val mpv: String) { SANS("sans-serif"), SERIF("serif"), MONO("monospace") }

/** Colors are written to mpv as `r/g/b` fractions. */
enum class SubtitleColor(val mpv: String, val rgb: Int) {
    WHITE("1.0/1.0/1.0", 0xFFFFFF),
    YELLOW("1.0/1.0/0.0", 0xFFFF00),
    CYAN("0.0/1.0/1.0", 0x00FFFF),
    GREEN("0.0/1.0/0.0", 0x00FF00),
}

/** Outline thickness in mpv's scaled pixels (`sub-outline-size`). */
enum class SubtitleOutline(val size: Float) { OFF(0f), THIN(1.0f), NORMAL(1.65f), THICK(2.5f), HEAVY(3.5f) }

/** Shadow offset in mpv's scaled pixels (`sub-shadow-offset`). */
enum class SubtitleShadow(val offset: Float) { OFF(0f), LIGHT(1.0f), STRONG(2.0f) }

enum class OrientationMode {
    /** Landscape for landscape videos, portrait for portrait videos. */
    VIDEO,

    /** Follows the phone's rotation. */
    SENSOR,

    /** Always landscape. */
    LANDSCAPE,
}

enum class LibraryLayout { GRID, LIST }

/**
 * Everything the user can change. One immutable object; the UI edits copies of it and the
 * repository stores it. Defaults are what a fresh install uses.
 */
data class AppSettings(
    // ---- Playback ----
    val resumePlayback: Boolean = true,
    val autoPlayNext: Boolean = true,
    val seekStepSec: Int = 10,
    val seekMode: SeekMode = SeekMode.BALANCED,
    val bufferMb: Int = 64,
    val backgroundPlayback: Boolean = false,
    val pictureInPicture: Boolean = true,
    val orientation: OrientationMode = OrientationMode.VIDEO,

    // ---- Video ----
    val videoOutput: VideoOutput = VideoOutput.GPU,
    val decoder: DecoderMode = DecoderMode.HARDWARE,
    val quality: QualityPreset = QualityPreset.BALANCED,
    val deband: Boolean = false,
    val toneMapping: ToneMapping = ToneMapping.AUTO,
    val fastDecode: Boolean = false,
    val defaultAspect: AspectMode = AspectMode.FIT,

    // ---- Audio ----
    val audioChannels: AudioChannels = AudioChannels.AUTO,
    val normalization: Normalization = Normalization.OFF,
    val pitchCorrection: Boolean = true,
    /** Comma-separated language codes tried in order (empty = the file's default track). */
    val audioLanguages: String = "",

    // ---- Subtitles ----
    val subtitleScale: Float = 1.0f,
    val subtitleColor: SubtitleColor = SubtitleColor.WHITE,
    val subtitleOutline: SubtitleOutline = SubtitleOutline.NORMAL,
    val subtitleShadow: SubtitleShadow = SubtitleShadow.OFF,
    val subtitleBold: Boolean = false,
    val subtitlePosition: Int = 100,
    val subtitleFont: SubtitleFont = SubtitleFont.SANS,
    /** Apply the settings above to styled (ASS/SSA) subtitles too. */
    val subtitleForceStyle: Boolean = false,
    val subtitleLanguages: String = "",

    // ---- Gestures ----
    val gestureSeek: Boolean = true,
    val gestureBrightness: Boolean = true,
    val gestureVolume: Boolean = true,
    val doubleTapSeek: Boolean = true,

    // ---- Library ----
    val showThumbnails: Boolean = true,
    val libraryLayout: LibraryLayout = LibraryLayout.GRID,
    val sort: SortSpec = SortSpec.Default,
) {
    companion object {
        val SEEK_STEPS = listOf(5, 10, 15, 30)
        val BUFFER_SIZES_MB = listOf(32, 64, 128, 256)
        const val SUBTITLE_SCALE_MIN = 0.5f
        const val SUBTITLE_SCALE_MAX = 2.0f
        const val SUBTITLE_POSITION_MIN = 60
        const val SUBTITLE_POSITION_MAX = 110
    }
}
