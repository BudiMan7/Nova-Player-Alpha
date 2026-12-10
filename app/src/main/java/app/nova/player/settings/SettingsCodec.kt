package app.nova.player.settings

import app.nova.player.domain.SortSpec
import app.nova.player.playback.AspectMode
import java.util.Locale

/**
 * Turns [AppSettings] into a flat string map (what DataStore keeps) and back. Decoding never
 * fails: a missing, renamed or damaged entry falls back to the default of that one setting.
 */
object SettingsCodec {
    object Key {
        const val RESUME = "resume_playback"
        const val AUTO_NEXT = "auto_play_next"
        const val SEEK_STEP = "seek_step_sec"
        const val SEEK_MODE = "seek_mode"
        const val BUFFER = "buffer_mb"
        const val BACKGROUND = "background_playback"
        const val PIP = "picture_in_picture"
        const val ORIENTATION = "orientation"
        const val VIDEO_OUTPUT = "video_output"
        const val DECODER = "decoder"
        const val QUALITY = "quality"
        const val DEBAND = "deband"
        const val TONE_MAPPING = "tone_mapping"
        const val FAST_DECODE = "fast_decode"
        const val DEFAULT_ASPECT = "default_aspect"
        const val AUDIO_CHANNELS = "audio_channels"
        const val NORMALIZATION = "normalization"
        const val PITCH = "pitch_correction"
        const val AUDIO_LANGS = "audio_languages"
        const val SUB_SCALE = "subtitle_scale"
        const val SUB_COLOR = "subtitle_color"
        const val SUB_OUTLINE = "subtitle_outline"
        const val SUB_SHADOW = "subtitle_shadow"
        const val SUB_BOLD = "subtitle_bold"
        const val SUB_POS = "subtitle_position"
        const val SUB_FONT = "subtitle_font"
        const val SUB_FORCE = "subtitle_force_style"
        const val SUB_LANGS = "subtitle_languages"
        const val GESTURE_SEEK = "gesture_seek"
        const val GESTURE_BRIGHTNESS = "gesture_brightness"
        const val GESTURE_VOLUME = "gesture_volume"
        const val DOUBLE_TAP = "double_tap_seek"
        const val THUMBNAILS = "show_thumbnails"
        const val LAYOUT = "library_layout"
        const val SORT = "library_sort"
    }

    fun encode(s: AppSettings): Map<String, String> = linkedMapOf(
        Key.RESUME to s.resumePlayback.toString(),
        Key.AUTO_NEXT to s.autoPlayNext.toString(),
        Key.SEEK_STEP to s.seekStepSec.toString(),
        Key.SEEK_MODE to s.seekMode.name,
        Key.BUFFER to s.bufferMb.toString(),
        Key.BACKGROUND to s.backgroundPlayback.toString(),
        Key.PIP to s.pictureInPicture.toString(),
        Key.ORIENTATION to s.orientation.name,
        Key.VIDEO_OUTPUT to s.videoOutput.name,
        Key.DECODER to s.decoder.name,
        Key.QUALITY to s.quality.name,
        Key.DEBAND to s.deband.toString(),
        Key.TONE_MAPPING to s.toneMapping.name,
        Key.FAST_DECODE to s.fastDecode.toString(),
        Key.DEFAULT_ASPECT to s.defaultAspect.name,
        Key.AUDIO_CHANNELS to s.audioChannels.name,
        Key.NORMALIZATION to s.normalization.name,
        Key.PITCH to s.pitchCorrection.toString(),
        Key.AUDIO_LANGS to s.audioLanguages,
        Key.SUB_SCALE to float(s.subtitleScale),
        Key.SUB_COLOR to s.subtitleColor.name,
        Key.SUB_OUTLINE to s.subtitleOutline.name,
        Key.SUB_SHADOW to s.subtitleShadow.name,
        Key.SUB_BOLD to s.subtitleBold.toString(),
        Key.SUB_POS to s.subtitlePosition.toString(),
        Key.SUB_FONT to s.subtitleFont.name,
        Key.SUB_FORCE to s.subtitleForceStyle.toString(),
        Key.SUB_LANGS to s.subtitleLanguages,
        Key.GESTURE_SEEK to s.gestureSeek.toString(),
        Key.GESTURE_BRIGHTNESS to s.gestureBrightness.toString(),
        Key.GESTURE_VOLUME to s.gestureVolume.toString(),
        Key.DOUBLE_TAP to s.doubleTapSeek.toString(),
        Key.THUMBNAILS to s.showThumbnails.toString(),
        Key.LAYOUT to s.libraryLayout.name,
        Key.SORT to s.sort.encode(),
    )

    fun decode(map: Map<String, String>): AppSettings {
        val d = AppSettings()
        return AppSettings(
            resumePlayback = bool(map[Key.RESUME], d.resumePlayback),
            autoPlayNext = bool(map[Key.AUTO_NEXT], d.autoPlayNext),
            seekStepSec = oneOf(map[Key.SEEK_STEP]?.toIntOrNull(), AppSettings.SEEK_STEPS, d.seekStepSec),
            seekMode = enum(map[Key.SEEK_MODE], d.seekMode),
            bufferMb = oneOf(map[Key.BUFFER]?.toIntOrNull(), AppSettings.BUFFER_SIZES_MB, d.bufferMb),
            backgroundPlayback = bool(map[Key.BACKGROUND], d.backgroundPlayback),
            pictureInPicture = bool(map[Key.PIP], d.pictureInPicture),
            orientation = enum(map[Key.ORIENTATION], d.orientation),
            videoOutput = enum(map[Key.VIDEO_OUTPUT], d.videoOutput),
            decoder = enum(map[Key.DECODER], d.decoder),
            quality = enum(map[Key.QUALITY], d.quality),
            deband = bool(map[Key.DEBAND], d.deband),
            toneMapping = enum(map[Key.TONE_MAPPING], d.toneMapping),
            fastDecode = bool(map[Key.FAST_DECODE], d.fastDecode),
            defaultAspect = enum<AspectMode>(map[Key.DEFAULT_ASPECT], d.defaultAspect),
            audioChannels = enum(map[Key.AUDIO_CHANNELS], d.audioChannels),
            normalization = enum(map[Key.NORMALIZATION], d.normalization),
            pitchCorrection = bool(map[Key.PITCH], d.pitchCorrection),
            audioLanguages = languages(map[Key.AUDIO_LANGS]),
            subtitleScale = clamp(
                map[Key.SUB_SCALE]?.toFloatOrNull(),
                AppSettings.SUBTITLE_SCALE_MIN, AppSettings.SUBTITLE_SCALE_MAX, d.subtitleScale,
            ),
            subtitleColor = enum(map[Key.SUB_COLOR], d.subtitleColor),
            subtitleOutline = enum(map[Key.SUB_OUTLINE], d.subtitleOutline),
            subtitleShadow = enum(map[Key.SUB_SHADOW], d.subtitleShadow),
            subtitleBold = bool(map[Key.SUB_BOLD], d.subtitleBold),
            subtitlePosition = (map[Key.SUB_POS]?.toIntOrNull() ?: d.subtitlePosition)
                .coerceIn(AppSettings.SUBTITLE_POSITION_MIN, AppSettings.SUBTITLE_POSITION_MAX),
            subtitleFont = enum(map[Key.SUB_FONT], d.subtitleFont),
            subtitleForceStyle = bool(map[Key.SUB_FORCE], d.subtitleForceStyle),
            subtitleLanguages = languages(map[Key.SUB_LANGS]),
            gestureSeek = bool(map[Key.GESTURE_SEEK], d.gestureSeek),
            gestureBrightness = bool(map[Key.GESTURE_BRIGHTNESS], d.gestureBrightness),
            gestureVolume = bool(map[Key.GESTURE_VOLUME], d.gestureVolume),
            doubleTapSeek = bool(map[Key.DOUBLE_TAP], d.doubleTapSeek),
            showThumbnails = bool(map[Key.THUMBNAILS], d.showThumbnails),
            libraryLayout = enum(map[Key.LAYOUT], d.libraryLayout),
            sort = SortSpec.decode(map[Key.SORT]),
        )
    }

    private fun bool(raw: String?, default: Boolean): Boolean = when (raw) {
        "true" -> true
        "false" -> false
        else -> default
    }

    private inline fun <reified E : Enum<E>> enum(raw: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == raw } ?: default

    private fun oneOf(value: Int?, allowed: List<Int>, default: Int): Int =
        if (value != null && value in allowed) value else default

    private fun clamp(value: Float?, min: Float, max: Float, default: Float): Float =
        if (value == null || value.isNaN() || value.isInfinite()) default else value.coerceIn(min, max)

    /** Language lists are stored as lower-case codes separated by commas; anything else is dropped. */
    private fun languages(raw: String?): String = raw.orEmpty()
        .split(',')
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.length in 2..3 && it.all { c -> c in 'a'..'z' } }
        .distinct()
        .joinToString(",")

    private fun float(v: Float): String = String.format(Locale.ROOT, "%.2f", v)
}
