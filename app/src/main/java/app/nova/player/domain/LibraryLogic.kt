package app.nova.player.domain

import java.text.Normalizer

/** Case-insensitive "natural" order: "Episode 2" sorts before "Episode 10". */
object NaturalOrder : Comparator<String> {
    private fun isAsciiDigit(c: Char) = c in '0'..'9'

    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (isAsciiDigit(ca) && isAsciiDigit(cb)) {
                var ie = i
                while (ie < a.length && isAsciiDigit(a[ie])) ie++
                var je = j
                while (je < b.length && isAsciiDigit(b[je])) je++
                val na = a.substring(i, ie).trimStart('0')
                val nb = b.substring(j, je).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return c
                i = ie
                j = je
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        val rest = (a.length - i) - (b.length - j)
        return if (rest != 0) rest else a.compareTo(b)
    }
}

enum class SortKey { TITLE, DATE_ADDED, DURATION, SIZE }

data class SortSpec(val key: SortKey = SortKey.DATE_ADDED, val ascending: Boolean = false) {
    fun encode(): String = "${key.name}:${if (ascending) "asc" else "desc"}"

    companion object {
        val Default = SortSpec()

        fun decode(text: String?): SortSpec {
            val parts = text?.split(':') ?: return Default
            if (parts.size != 2) return Default
            val key = SortKey.values().firstOrNull { it.name == parts[0] } ?: return Default
            return when (parts[1]) {
                "asc" -> SortSpec(key, true)
                "desc" -> SortSpec(key, false)
                else -> Default
            }
        }
    }
}

object LibraryLogic {
    fun sort(videos: List<VideoItem>, spec: SortSpec): List<VideoItem> {
        val byTitle = Comparator<VideoItem> { a, b -> NaturalOrder.compare(a.title, b.title) }
        val primary: Comparator<VideoItem> = when (spec.key) {
            SortKey.TITLE -> byTitle
            SortKey.DATE_ADDED -> compareBy<VideoItem> { it.dateAddedSec }.thenComparing(byTitle)
            SortKey.DURATION -> compareBy<VideoItem> { it.durationMs }.thenComparing(byTitle)
            SortKey.SIZE -> compareBy<VideoItem> { it.sizeBytes }.thenComparing(byTitle)
        }
        return videos.sortedWith(if (spec.ascending) primary else primary.reversed())
    }

    /** Lower-case, accent-free text for searching. */
    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()

    /** Every word of [query] must occur in the title or the folder name (any order). */
    fun search(videos: List<VideoItem>, query: String): List<VideoItem> {
        val tokens = normalize(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return videos
        return videos.filter { video ->
            val haystack = normalize(video.title + " " + video.folderName)
            tokens.all { haystack.contains(it) }
        }
    }

    fun folders(videos: List<VideoItem>): List<FolderItem> =
        videos.groupBy { it.folderKey }
            .map { (key, items) ->
                val newest = items.maxByOrNull { it.dateAddedSec }
                FolderItem(
                    key = key,
                    name = items.first().folderName,
                    path = items.first().folderPath,
                    videoCount = items.size,
                    totalSizeBytes = items.sumOf { it.sizeBytes },
                    latestDateAddedSec = newest?.dateAddedSec ?: 0,
                    coverUri = newest?.uri,
                )
            }
            .sortedWith { a, b -> NaturalOrder.compare(a.name, b.name) }

    fun inFolder(videos: List<VideoItem>, folderKey: String): List<VideoItem> =
        videos.filter { it.folderKey == folderKey }
}
