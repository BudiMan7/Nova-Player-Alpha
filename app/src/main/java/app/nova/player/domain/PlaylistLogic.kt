package app.nova.player.domain

object PlaylistLogic {
    const val DEFAULT_NAME = "New playlist"
    const val MAX_NAME_LENGTH = 60

    /** Videos that are not in the playlist yet, in the given order and without repeats. */
    fun newVideos(existingIds: Set<String>, candidates: List<VideoItem>): List<VideoItem> {
        val seen = existingIds.toMutableSet()
        return candidates.filter { seen.add(it.id) }
    }

    /** The order after moving the entry at [from] so that it ends up at index [to]. */
    fun <T> move(items: List<T>, from: Int, to: Int): List<T> {
        if (from !in items.indices || to !in items.indices || from == to) return items
        val result = items.toMutableList()
        result.add(to, result.removeAt(from))
        return result
    }

    /** Trims, shortens, and adds " (2)", " (3)" ... when the name is already used (ignoring case). */
    fun uniqueName(requested: String, existing: Collection<String>): String {
        val base = requested.trim().take(MAX_NAME_LENGTH).ifBlank { DEFAULT_NAME }
        val taken = existing.map { it.lowercase() }.toSet()
        if (base.lowercase() !in taken) return base
        var n = 2
        while ("$base ($n)".lowercase() in taken) n++
        return "$base ($n)"
    }
}
