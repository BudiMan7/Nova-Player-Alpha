package app.nova.player.playback

enum class TrackType { VIDEO, AUDIO, SUBTITLE }

/** One audio, video or subtitle track of the open file, as reported by the player. */
data class TrackInfo(
    /** The id mpv uses for `aid` / `sid` (unique inside one type only). */
    val id: Int,
    val type: TrackType,
    val title: String? = null,
    /** Language code as stored in the file (`eng`, `ind`, ...), if any. */
    val language: String? = null,
    val codec: String? = null,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val isExternal: Boolean = false,
    val isSelected: Boolean = false,
    /** Cover art or a single picture instead of moving video. */
    val isImage: Boolean = false,
    val channels: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
)

data class TrackList(val tracks: List<TrackInfo> = emptyList()) {
    val video: List<TrackInfo> get() = tracks.filter { it.type == TrackType.VIDEO }
    val audio: List<TrackInfo> get() = tracks.filter { it.type == TrackType.AUDIO }
    val subtitles: List<TrackInfo> get() = tracks.filter { it.type == TrackType.SUBTITLE }

    val selectedAudio: TrackInfo? get() = audio.firstOrNull { it.isSelected }
    val selectedSubtitle: TrackInfo? get() = subtitles.firstOrNull { it.isSelected }

    /** False for audio-only files (cover art does not count as video). */
    val hasMovingVideo: Boolean get() = video.any { !it.isImage }

    companion object {
        val EMPTY = TrackList()
    }
}

/** How the picture is fitted into the screen. */
enum class AspectMode { FIT, FILL, STRETCH, RATIO_16_9, RATIO_4_3, RATIO_21_9 }
