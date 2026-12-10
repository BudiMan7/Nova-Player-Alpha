package app.nova.player.domain

import kotlin.random.Random

enum class RepeatMode { OFF, ALL, ONE }

/** An immutable list of videos with a current position. */
data class PlayQueue(
    val items: List<VideoItem>,
    val index: Int = 0,
    val repeat: RepeatMode = RepeatMode.OFF,
) {
    init {
        require(items.isNotEmpty()) { "queue must not be empty" }
        require(index in items.indices) { "index $index outside 0..${items.lastIndex}" }
    }

    val current: VideoItem get() = items[index]
    val hasNext: Boolean get() = index < items.lastIndex || repeat == RepeatMode.ALL
    val hasPrevious: Boolean get() = index > 0 || repeat == RepeatMode.ALL

    /** The user pressed "next". */
    fun nextManual(): PlayQueue? = when {
        index < items.lastIndex -> copy(index = index + 1)
        repeat == RepeatMode.ALL -> copy(index = 0)
        else -> null
    }

    fun previousManual(): PlayQueue? = when {
        index > 0 -> copy(index = index - 1)
        repeat == RepeatMode.ALL -> copy(index = items.lastIndex)
        else -> null
    }

    /** The current video reached its end. Null means the queue is finished. */
    fun nextOnEnd(): PlayQueue? = if (repeat == RepeatMode.ONE) this else nextManual()

    fun withRepeat(mode: RepeatMode): PlayQueue = copy(repeat = mode)

    fun withIndex(newIndex: Int): PlayQueue = copy(index = newIndex.coerceIn(items.indices))

    companion object {
        fun of(items: List<VideoItem>, startIndex: Int = 0, repeat: RepeatMode = RepeatMode.OFF): PlayQueue =
            PlayQueue(items, startIndex.coerceIn(items.indices), repeat)

        fun single(item: VideoItem): PlayQueue = PlayQueue(listOf(item))

        /** Random order that starts with [first] (or with a random item when it is null). */
        fun shuffled(items: List<VideoItem>, first: VideoItem? = null, random: Random = Random.Default): PlayQueue {
            val rest = items.filter { it != first }.shuffled(random)
            val ordered = if (first != null && first in items) listOf(first) + rest else items.shuffled(random)
            return PlayQueue(ordered, 0)
        }
    }
}
