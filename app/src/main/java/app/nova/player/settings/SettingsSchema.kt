package app.nova.player.settings

import app.nova.player.playback.AspectMode
import kotlin.math.roundToInt

enum class SettingsSection(val title: String, val blurb: String) {
    PLAYBACK("Playback", "Resume, skipping, background and picture-in-picture"),
    VIDEO("Video", "Decoder, renderer and picture quality"),
    AUDIO("Audio", "Channels, normalization and languages"),
    SUBTITLES("Subtitles", "Size, color, outline and position"),
    GESTURES("Gestures", "Touch controls in the player"),
    LIBRARY("Library", "Thumbnails and layout"),
}

/** When a change takes effect. Only [NEXT_VIDEO] shows a hint in the UI. */
enum class Applies(val hint: String?) {
    NOW(null),
    NEXT_VIDEO("Applies to the next video you open"),

    /** Read by the app whenever it needs the value; not an mpv setting. */
    APP(null),
}

data class ChoiceOption(val id: String, val label: String, val detail: String? = null)

/**
 * One row of the settings screen. The UI is generated from these, and the host tests check that
 * each spec really reads and writes [AppSettings] and that its [applies] claim matches what the
 * [MpvSettingsMapper] does with it.
 */
sealed class SettingSpec(
    val id: String,
    val section: SettingsSection,
    val title: String,
    val summary: String?,
    val applies: Applies,
    /** Shown with a warning badge; the behavior has not been verified on a device. */
    val experimental: Boolean,
)

class ToggleSpec(
    id: String, section: SettingsSection, title: String, summary: String?, applies: Applies,
    val get: (AppSettings) -> Boolean,
    val set: (AppSettings, Boolean) -> AppSettings,
    experimental: Boolean = false,
) : SettingSpec(id, section, title, summary, applies, experimental)

class ChoiceSpec(
    id: String, section: SettingsSection, title: String, summary: String?, applies: Applies,
    val options: List<ChoiceOption>,
    val current: (AppSettings) -> String,
    val select: (AppSettings, String) -> AppSettings,
    experimental: Boolean = false,
) : SettingSpec(id, section, title, summary, applies, experimental) {
    fun labelOf(settings: AppSettings): String =
        options.firstOrNull { it.id == current(settings) }?.label ?: current(settings)
}

class SliderSpec(
    id: String, section: SettingsSection, title: String, summary: String?, applies: Applies,
    val min: Float, val max: Float, val step: Float,
    val get: (AppSettings) -> Float,
    val set: (AppSettings, Float) -> AppSettings,
    val format: (Float) -> String,
    experimental: Boolean = false,
) : SettingSpec(id, section, title, summary, applies, experimental) {
    /** Number of slider positions between [min] and [max], as Compose's `steps` argument wants. */
    val steps: Int get() = ((max - min) / step).roundToInt() - 1
}

object SettingsSchema {
    private val languageOptions = listOf(
        ChoiceOption("", "Automatic", "Use the file's default track"),
        ChoiceOption("eng", "English"),
        ChoiceOption("ind", "Indonesian"),
        ChoiceOption("jpn", "Japanese"),
        ChoiceOption("kor", "Korean"),
        ChoiceOption("chi,zho", "Chinese"),
        ChoiceOption("spa", "Spanish"),
        ChoiceOption("fra,fre", "French"),
        ChoiceOption("deu,ger", "German"),
        ChoiceOption("ara", "Arabic"),
        ChoiceOption("hin", "Hindi"),
        ChoiceOption("tha", "Thai"),
        ChoiceOption("vie", "Vietnamese"),
        ChoiceOption("por", "Portuguese"),
        ChoiceOption("rus", "Russian"),
    )

    val all: List<SettingSpec> = listOf(
        // ---------------------------------------------------------------- playback
        ToggleSpec("resume", SettingsSection.PLAYBACK, "Resume playback", "Continue from where you stopped",
            Applies.APP, { it.resumePlayback }, { s, v -> s.copy(resumePlayback = v) }),
        ToggleSpec("auto_next", SettingsSection.PLAYBACK, "Play next automatically", "Next video in the folder or playlist",
            Applies.APP, { it.autoPlayNext }, { s, v -> s.copy(autoPlayNext = v) }),
        ChoiceSpec("seek_step", SettingsSection.PLAYBACK, "Skip interval", "Double-tap and the skip buttons",
            Applies.APP,
            AppSettings.SEEK_STEPS.map { ChoiceOption(it.toString(), "$it seconds") },
            { it.seekStepSec.toString() }, { s, id -> s.copy(seekStepSec = id.toIntOrNull() ?: s.seekStepSec) }),
        ChoiceSpec("seek_mode", SettingsSection.PLAYBACK, "Seek precision", null, Applies.NOW,
            listOf(
                ChoiceOption(SeekMode.BALANCED.name, "Balanced", "Exact on the seek bar, quick for skips"),
                ChoiceOption(SeekMode.PRECISE.name, "Precise", "Always exact; slower on heavy videos"),
                ChoiceOption(SeekMode.FAST.name, "Fast", "Jump to the nearest keyframe"),
            ),
            { it.seekMode.name }, { s, id -> s.copy(seekMode = SeekMode.values().firstOrNull { it.name == id } ?: s.seekMode) }),
        ChoiceSpec("buffer", SettingsSection.PLAYBACK, "Read-ahead buffer", "How much of the file is read in advance",
            Applies.NEXT_VIDEO,
            AppSettings.BUFFER_SIZES_MB.map { ChoiceOption(it.toString(), "$it MB") },
            { it.bufferMb.toString() }, { s, id -> s.copy(bufferMb = id.toIntOrNull() ?: s.bufferMb) }),
        ToggleSpec("background", SettingsSection.PLAYBACK, "Keep playing in the background",
            "Sound continues when you leave the app, with a notification",
            Applies.APP, { it.backgroundPlayback }, { s, v -> s.copy(backgroundPlayback = v) }),
        ToggleSpec("pip", SettingsSection.PLAYBACK, "Picture-in-picture", "Shrink the video into a small window when you leave the app",
            Applies.APP, { it.pictureInPicture }, { s, v -> s.copy(pictureInPicture = v) }),
        ChoiceSpec("orientation", SettingsSection.PLAYBACK, "Screen orientation", null, Applies.APP,
            listOf(
                ChoiceOption(OrientationMode.VIDEO.name, "Match the video"),
                ChoiceOption(OrientationMode.SENSOR.name, "Follow phone rotation"),
                ChoiceOption(OrientationMode.LANDSCAPE.name, "Always landscape"),
            ),
            { it.orientation.name }, { s, id -> s.copy(orientation = OrientationMode.values().firstOrNull { it.name == id } ?: s.orientation) }),

        // ---------------------------------------------------------------- video
        ChoiceSpec("decoder", SettingsSection.VIDEO, "Hardware decoding",
            "If the phone cannot decode a video in hardware, the player uses the CPU instead",
            Applies.NEXT_VIDEO,
            listOf(
                ChoiceOption(DecoderMode.HARDWARE.name, "Hardware (automatic)", "MediaCodec, direct or copy-back"),
                ChoiceOption(DecoderMode.HARDWARE_COPY.name, "Hardware, copy-back", "Frames are copied back to the CPU"),
                ChoiceOption(DecoderMode.SOFTWARE.name, "Software only", "CPU decoding"),
            ),
            { it.decoder.name }, { s, id -> s.copy(decoder = DecoderMode.values().firstOrNull { it.name == id } ?: s.decoder) }),
        ChoiceSpec("renderer", SettingsSection.VIDEO, "Video renderer", "Switch back to the standard one if the picture stays black",
            Applies.NEXT_VIDEO,
            listOf(
                ChoiceOption(VideoOutput.GPU.name, "Standard (gpu)"),
                ChoiceOption(VideoOutput.GPU_NEXT.name, "Experimental (gpu-next)", "Newer renderer; not tested on a phone yet"),
            ),
            { it.videoOutput.name }, { s, id -> s.copy(videoOutput = VideoOutput.values().firstOrNull { it.name == id } ?: s.videoOutput) },
            experimental = true),
        ChoiceSpec("quality", SettingsSection.VIDEO, "Scaling quality", "Which mpv rendering profile to use",
            Applies.NEXT_VIDEO,
            listOf(
                ChoiceOption(QualityPreset.FAST.name, "Fast", "Lightest on the GPU"),
                ChoiceOption(QualityPreset.BALANCED.name, "Balanced", "mpv's default settings"),
                ChoiceOption(QualityPreset.HIGH.name, "High", "Best picture; needs a powerful GPU"),
            ),
            { it.quality.name }, { s, id -> s.copy(quality = QualityPreset.values().firstOrNull { it.name == id } ?: s.quality) },
            experimental = true),
        ToggleSpec("deband", SettingsSection.VIDEO, "Reduce color banding", "Smooths gradients; costs some GPU power",
            Applies.NOW, { it.deband }, { s, v -> s.copy(deband = v) }),
        ChoiceSpec("tone_mapping", SettingsSection.VIDEO, "HDR tone mapping", "How HDR videos are converted for the screen",
            Applies.NOW,
            listOf(
                ChoiceOption(ToneMapping.AUTO.name, "Automatic"),
                ChoiceOption(ToneMapping.MOBIUS.name, "Mobius", "Keeps colors accurate"),
                ChoiceOption(ToneMapping.HABLE.name, "Hable", "Keeps bright detail"),
                ChoiceOption(ToneMapping.BT2390.name, "BT.2390"),
                ChoiceOption(ToneMapping.REINHARD.name, "Reinhard"),
                ChoiceOption(ToneMapping.CLIP.name, "Clip", "Cuts off bright areas"),
            ),
            { it.toneMapping.name }, { s, id -> s.copy(toneMapping = ToneMapping.values().firstOrNull { it.name == id } ?: s.toneMapping) }),
        ToggleSpec("fast_decode", SettingsSection.VIDEO, "Faster software decoding",
            "Skips some quality steps when the CPU decodes H.264 or HEVC",
            Applies.NEXT_VIDEO, { it.fastDecode }, { s, v -> s.copy(fastDecode = v) }),
        ChoiceSpec("default_aspect", SettingsSection.VIDEO, "Default picture size", "Used when a video starts",
            Applies.APP,
            listOf(
                ChoiceOption(AspectMode.FIT.name, "Fit"),
                ChoiceOption(AspectMode.FILL.name, "Fill (crops the edges)"),
                ChoiceOption(AspectMode.STRETCH.name, "Stretch"),
                ChoiceOption(AspectMode.RATIO_16_9.name, "16:9"),
                ChoiceOption(AspectMode.RATIO_4_3.name, "4:3"),
                ChoiceOption(AspectMode.RATIO_21_9.name, "21:9"),
            ),
            { it.defaultAspect.name }, { s, id -> s.copy(defaultAspect = AspectMode.values().firstOrNull { it.name == id } ?: s.defaultAspect) }),

        // ---------------------------------------------------------------- audio
        ChoiceSpec("audio_channels", SettingsSection.AUDIO, "Audio channels", null, Applies.NEXT_VIDEO,
            listOf(
                ChoiceOption(AudioChannels.AUTO.name, "Automatic", "Use the phone's preferred layout"),
                ChoiceOption(AudioChannels.STEREO.name, "Stereo downmix"),
            ),
            { it.audioChannels.name }, { s, id -> s.copy(audioChannels = AudioChannels.values().firstOrNull { it.name == id } ?: s.audioChannels) }),
        ChoiceSpec("normalization", SettingsSection.AUDIO, "Volume normalization", "Evens out loud and quiet parts",
            Applies.NOW,
            listOf(
                ChoiceOption(Normalization.OFF.name, "Off"),
                ChoiceOption(Normalization.DYNAMIC.name, "Dynamic", "Adapts continuously"),
                ChoiceOption(Normalization.EBU_R128.name, "EBU R128", "Loudness standard"),
            ),
            { it.normalization.name }, { s, id -> s.copy(normalization = Normalization.values().firstOrNull { it.name == id } ?: s.normalization) }),
        ToggleSpec("pitch", SettingsSection.AUDIO, "Keep pitch at other speeds", "Avoids chipmunk voices when speeding up",
            Applies.NOW, { it.pitchCorrection }, { s, v -> s.copy(pitchCorrection = v) }),
        ChoiceSpec("audio_language", SettingsSection.AUDIO, "Preferred audio language", "Picked when the video has several audio tracks",
            Applies.NEXT_VIDEO, languageOptions,
            { it.audioLanguages }, { s, id -> s.copy(audioLanguages = id) }),

        // ---------------------------------------------------------------- subtitles
        ChoiceSpec("subtitle_language", SettingsSection.SUBTITLES, "Preferred subtitle language", "Picked when the video has several subtitle tracks",
            Applies.NEXT_VIDEO, languageOptions,
            { it.subtitleLanguages }, { s, id -> s.copy(subtitleLanguages = id) }),
        SliderSpec("subtitle_size", SettingsSection.SUBTITLES, "Size", null, Applies.NOW,
            AppSettings.SUBTITLE_SCALE_MIN, AppSettings.SUBTITLE_SCALE_MAX, 0.1f,
            { it.subtitleScale }, { s, v -> s.copy(subtitleScale = v.coerceIn(AppSettings.SUBTITLE_SCALE_MIN, AppSettings.SUBTITLE_SCALE_MAX)) },
            { "${(it * 100).roundToInt()}%" }),
        ChoiceSpec("subtitle_color", SettingsSection.SUBTITLES, "Color", null, Applies.NOW,
            listOf(
                ChoiceOption(SubtitleColor.WHITE.name, "White"),
                ChoiceOption(SubtitleColor.YELLOW.name, "Yellow"),
                ChoiceOption(SubtitleColor.CYAN.name, "Cyan"),
                ChoiceOption(SubtitleColor.GREEN.name, "Green"),
            ),
            { it.subtitleColor.name }, { s, id -> s.copy(subtitleColor = SubtitleColor.values().firstOrNull { it.name == id } ?: s.subtitleColor) }),
        ChoiceSpec("subtitle_outline", SettingsSection.SUBTITLES, "Outline", null, Applies.NOW,
            listOf(
                ChoiceOption(SubtitleOutline.OFF.name, "None"),
                ChoiceOption(SubtitleOutline.THIN.name, "Thin"),
                ChoiceOption(SubtitleOutline.NORMAL.name, "Normal"),
                ChoiceOption(SubtitleOutline.THICK.name, "Thick"),
                ChoiceOption(SubtitleOutline.HEAVY.name, "Heavy"),
            ),
            { it.subtitleOutline.name }, { s, id -> s.copy(subtitleOutline = SubtitleOutline.values().firstOrNull { it.name == id } ?: s.subtitleOutline) }),
        ChoiceSpec("subtitle_shadow", SettingsSection.SUBTITLES, "Shadow", null, Applies.NOW,
            listOf(
                ChoiceOption(SubtitleShadow.OFF.name, "None"),
                ChoiceOption(SubtitleShadow.LIGHT.name, "Light"),
                ChoiceOption(SubtitleShadow.STRONG.name, "Strong"),
            ),
            { it.subtitleShadow.name }, { s, id -> s.copy(subtitleShadow = SubtitleShadow.values().firstOrNull { it.name == id } ?: s.subtitleShadow) }),
        ToggleSpec("subtitle_bold", SettingsSection.SUBTITLES, "Bold text", null, Applies.NOW,
            { it.subtitleBold }, { s, v -> s.copy(subtitleBold = v) }),
        SliderSpec("subtitle_position", SettingsSection.SUBTITLES, "Vertical position", "Lower numbers move subtitles up", Applies.NOW,
            AppSettings.SUBTITLE_POSITION_MIN.toFloat(), AppSettings.SUBTITLE_POSITION_MAX.toFloat(), 5f,
            { it.subtitlePosition.toFloat() },
            { s, v -> s.copy(subtitlePosition = v.roundToInt().coerceIn(AppSettings.SUBTITLE_POSITION_MIN, AppSettings.SUBTITLE_POSITION_MAX)) },
            { it.roundToInt().toString() }),
        ChoiceSpec("subtitle_font", SettingsSection.SUBTITLES, "Font", "For subtitles that do not set their own font", Applies.NOW,
            listOf(
                ChoiceOption(SubtitleFont.SANS.name, "Sans-serif"),
                ChoiceOption(SubtitleFont.SERIF.name, "Serif"),
                ChoiceOption(SubtitleFont.MONO.name, "Monospace"),
            ),
            { it.subtitleFont.name }, { s, id -> s.copy(subtitleFont = SubtitleFont.values().firstOrNull { it.name == id } ?: s.subtitleFont) }),
        ToggleSpec("subtitle_force", SettingsSection.SUBTITLES, "Apply my style to styled subtitles",
            "Overrides fonts and colors of ASS/SSA subtitles; fancy typesetting can break",
            Applies.NOW, { it.subtitleForceStyle }, { s, v -> s.copy(subtitleForceStyle = v) }),

        // ---------------------------------------------------------------- gestures
        ToggleSpec("gesture_seek", SettingsSection.GESTURES, "Swipe to seek", "Drag left or right",
            Applies.APP, { it.gestureSeek }, { s, v -> s.copy(gestureSeek = v) }),
        ToggleSpec("gesture_brightness", SettingsSection.GESTURES, "Swipe for brightness", "Drag up or down on the left half",
            Applies.APP, { it.gestureBrightness }, { s, v -> s.copy(gestureBrightness = v) }),
        ToggleSpec("gesture_volume", SettingsSection.GESTURES, "Swipe for volume", "Drag up or down on the right half",
            Applies.APP, { it.gestureVolume }, { s, v -> s.copy(gestureVolume = v) }),
        ToggleSpec("double_tap", SettingsSection.GESTURES, "Double-tap to skip", "Left side back, right side forward",
            Applies.APP, { it.doubleTapSeek }, { s, v -> s.copy(doubleTapSeek = v) }),

        // ---------------------------------------------------------------- library
        ToggleSpec("thumbnails", SettingsSection.LIBRARY, "Show thumbnails", "Turn off to save memory and battery",
            Applies.APP, { it.showThumbnails }, { s, v -> s.copy(showThumbnails = v) }),
        ChoiceSpec("layout", SettingsSection.LIBRARY, "Layout", null, Applies.APP,
            listOf(
                ChoiceOption(LibraryLayout.GRID.name, "Grid"),
                ChoiceOption(LibraryLayout.LIST.name, "List"),
            ),
            { it.libraryLayout.name }, { s, id -> s.copy(libraryLayout = LibraryLayout.values().firstOrNull { it.name == id } ?: s.libraryLayout) }),
    )

    fun inSection(section: SettingsSection): List<SettingSpec> = all.filter { it.section == section }
}
