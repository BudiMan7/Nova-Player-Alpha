package app.nova.player.mpv

import app.nova.player.playback.TrackInfo
import app.nova.player.playback.TrackList
import app.nova.player.playback.TrackType

/** Read access to mpv properties; `null` means the property is unavailable. */
interface PropertyReader {
    fun string(name: String): String?
    fun int(name: String): Int?
    fun bool(name: String): Boolean?
}

/** Builds a [TrackList] from the `track-list/...` properties. */
object TrackParser {
    /** A file with more tracks than this is broken or hostile; the rest is ignored. */
    const val MAX_TRACKS = 64

    fun parse(reader: PropertyReader): TrackList {
        val count = reader.int(MpvProp.TRACK_LIST_COUNT) ?: return TrackList.EMPTY
        val tracks = ArrayList<TrackInfo>()
        for (n in 0 until count.coerceIn(0, MAX_TRACKS)) {
            fun s(field: String) = reader.string(MpvTrackField.property(n, field))?.takeIf { it.isNotBlank() }
            fun b(field: String) = reader.bool(MpvTrackField.property(n, field)) == true
            fun i(field: String) = reader.int(MpvTrackField.property(n, field))

            val type = when (s(MpvTrackField.TYPE)) {
                "video" -> TrackType.VIDEO
                "audio" -> TrackType.AUDIO
                "sub" -> TrackType.SUBTITLE
                else -> continue
            }
            val id = i(MpvTrackField.ID) ?: continue
            tracks += TrackInfo(
                id = id,
                type = type,
                title = s(MpvTrackField.TITLE),
                language = s(MpvTrackField.LANG),
                codec = s(MpvTrackField.CODEC),
                isDefault = b(MpvTrackField.DEFAULT),
                isForced = b(MpvTrackField.FORCED),
                isExternal = b(MpvTrackField.EXTERNAL),
                isSelected = b(MpvTrackField.SELECTED),
                isImage = b(MpvTrackField.IMAGE) || b(MpvTrackField.ALBUMART),
                channels = i(MpvTrackField.CHANNELS)?.takeIf { it > 0 },
                width = i(MpvTrackField.WIDTH)?.takeIf { it > 0 },
                height = i(MpvTrackField.HEIGHT)?.takeIf { it > 0 },
            )
        }
        return TrackList(tracks)
    }
}
