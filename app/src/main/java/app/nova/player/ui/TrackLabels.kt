package app.nova.player.ui

import app.nova.player.playback.TrackInfo

/** Readable names for the tracks of a file. */
object TrackLabels {
    private val LANGUAGES = mapOf(
        "eng" to "English", "ind" to "Indonesian", "jpn" to "Japanese", "kor" to "Korean", "chi" to "Chinese", "zho" to "Chinese",
        "spa" to "Spanish", "fra" to "French", "fre" to "French", "deu" to "German", "ger" to "German", "ara" to "Arabic",
        "hin" to "Hindi", "tha" to "Thai", "vie" to "Vietnamese", "por" to "Portuguese", "rus" to "Russian", "ita" to "Italian",
        "tur" to "Turkish", "msa" to "Malay", "may" to "Malay", "nld" to "Dutch", "dut" to "Dutch", "pol" to "Polish",
        "und" to "Unknown", "mul" to "Multiple",
    )

    fun language(code: String?): String? {
        val c = code?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return LANGUAGES[c] ?: c.uppercase()
    }

    fun channels(n: Int?): String? = when (n) {
        null, 0 -> null
        1 -> "Mono"
        2 -> "Stereo"
        6 -> "5.1"
        8 -> "7.1"
        else -> "$n ch"
    }

    /** "English - AC3 - 5.1"; falls back to "Track 2". The file's own title is appended when it adds something. */
    fun audio(track: TrackInfo, position: Int): String {
        val parts = listOfNotNull(language(track.language), track.codec?.uppercase(), channels(track.channels))
        return withTitle(parts.ifEmpty { listOf("Track ${position + 1}") }, track)
    }

    fun subtitle(track: TrackInfo, position: Int): String {
        val parts = buildList {
            language(track.language)?.let { add(it) }
            track.codec?.uppercase()?.let { add(it) }
            if (track.isForced) add("Forced")
            if (track.isExternal) add("External")
        }
        return withTitle(parts.ifEmpty { listOf("Subtitle ${position + 1}") }, track)
    }

    private fun withTitle(parts: List<String>, track: TrackInfo): String {
        val title = track.title?.trim()?.takeIf { it.isNotEmpty() && parts.none { p -> p.equals(it, ignoreCase = true) } }
        return (parts + listOfNotNull(title)).joinToString(" · ")
    }
}
