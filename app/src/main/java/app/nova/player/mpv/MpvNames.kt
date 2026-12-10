package app.nova.player.mpv

// Every mpv option, property and command name NOVA uses lives here, so that
// tools/verify_mpv_names.py can check each one against the mpv manual of the pinned version.
// Do not write mpv names as string literals anywhere else.
//
// The *values* NOVA assigns (e.g. hwdec=mediacodec-copy) are checked separately: the host tests
// export every name=value pair the settings mapper can produce and tools/verify_mpv_values.py
// compares them with the manual.

/** Options (`--name`). They can also be read and written as properties of the same name. */
object MpvOpt {
    const val VO = "vo"
    const val GPU_CONTEXT = "gpu-context"
    const val OPENGL_ES = "opengl-es"
    const val HWDEC = "hwdec"
    const val HWDEC_CODECS = "hwdec-codecs"
    const val AO = "ao"
    const val AUDIO_SET_MEDIA_ROLE = "audio-set-media-role"
    const val IDLE = "idle"
    const val KEEP_OPEN = "keep-open"
    const val FORCE_WINDOW = "force-window"

    // start-up environment
    const val PROFILE = "profile"
    const val CONFIG = "config"
    const val CONFIG_DIR = "config-dir"
    const val GPU_SHADER_CACHE_DIR = "gpu-shader-cache-dir"
    const val ICC_CACHE_DIR = "icc-cache-dir"
    const val DEMUXER_MAX_BYTES = "demuxer-max-bytes"
    const val DEMUXER_MAX_BACK_BYTES = "demuxer-max-back-bytes"

    // video
    const val DEBAND = "deband"
    const val TONE_MAPPING = "tone-mapping"
    const val VD_LAVC_FAST = "vd-lavc-fast"
    const val VD_LAVC_SKIPLOOPFILTER = "vd-lavc-skiploopfilter"
    const val KEEPASPECT = "keepaspect"
    const val PANSCAN = "panscan"
    const val VIDEO_ASPECT_OVERRIDE = "video-aspect-override"

    // audio
    const val VOLUME_MAX = "volume-max"
    const val AUDIO_CHANNELS = "audio-channels"
    const val AUDIO_PITCH_CORRECTION = "audio-pitch-correction"
    const val ALANG = "alang"
    const val AF = "af"

    // seeking
    const val HR_SEEK = "hr-seek"

    // subtitles
    const val SLANG = "slang"
    const val SUB_SCALE = "sub-scale"
    const val SUB_POS = "sub-pos"
    const val SUB_COLOR = "sub-color"
    const val SUB_OUTLINE_COLOR = "sub-outline-color"
    const val SUB_OUTLINE_SIZE = "sub-outline-size"
    const val SUB_SHADOW_OFFSET = "sub-shadow-offset"
    const val SUB_BOLD = "sub-bold"
    const val SUB_FONT = "sub-font"
    const val SUB_ASS_OVERRIDE = "sub-ass-override"
}

object MpvProp {
    // playback state
    const val TIME_POS = "time-pos"
    const val DURATION = "duration"
    const val PAUSE = "pause"
    const val PAUSED_FOR_CACHE = "paused-for-cache"
    const val EOF_REACHED = "eof-reached"
    const val MEDIA_TITLE = "media-title"

    // things the player UI changes during playback (all are options, too)
    const val SPEED = "speed"
    const val VOLUME = "volume"
    const val AID = "aid"
    const val SID = "sid"
    const val SUB_DELAY = "sub-delay"
    const val AUDIO_DELAY = "audio-delay"
    const val LOOP_FILE = "loop-file"

    // tracks
    const val TRACK_LIST = "track-list"
    const val TRACK_LIST_COUNT = "track-list/count"

    // surface handling
    const val VO_CONFIGURED = "vo-configured"
    const val ANDROID_SURFACE_SIZE = "android-surface-size"

    // diagnostics
    const val MPV_VERSION = "mpv-version"
    const val FFMPEG_VERSION = "ffmpeg-version"
    const val FILE_FORMAT = "file-format"
    const val HWDEC_CURRENT = "hwdec-current"
    const val CURRENT_VO = "current-vo"
    const val CURRENT_AO = "current-ao"
    const val VIDEO_CODEC = "current-tracks/video/codec"
    const val AUDIO_CODEC = "current-tracks/audio/codec"
    const val DWIDTH = "dwidth"
    const val DHEIGHT = "dheight"
    const val CONTAINER_FPS = "container-fps"
    const val ESTIMATED_VF_FPS = "estimated-vf-fps"
    const val FRAME_DROP_COUNT = "frame-drop-count"
    const val DECODER_FRAME_DROP_COUNT = "decoder-frame-drop-count"
}

/** Fields of one `track-list/N/<field>` entry. */
object MpvTrackField {
    const val ID = "id"
    const val TYPE = "type"
    const val TITLE = "title"
    const val LANG = "lang"
    const val CODEC = "codec"
    const val DEFAULT = "default"
    const val FORCED = "forced"
    const val EXTERNAL = "external"
    const val SELECTED = "selected"
    const val IMAGE = "image"
    const val ALBUMART = "albumart"
    const val CHANNELS = "demux-channel-count"
    const val WIDTH = "demux-w"
    const val HEIGHT = "demux-h"

    fun property(index: Int, field: String): String = "track-list/$index/$field"
}

object MpvCmd {
    const val LOADFILE = "loadfile"
    const val SEEK = "seek"
    const val STOP = "stop"
    const val SUB_ADD = "sub-add"
}
