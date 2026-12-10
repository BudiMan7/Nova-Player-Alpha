package app.nova.player.data.repo

import app.nova.player.data.db.HistoryDao
import app.nova.player.data.db.toHistory
import app.nova.player.data.db.toVideo
import app.nova.player.domain.ResumePolicy
import app.nova.player.domain.VideoItem
import app.nova.player.playback.ResumeEntry
import app.nova.player.playback.ResumeStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class HistoryEntry(
    val item: VideoItem,
    val positionMs: Long,
    val durationMs: Long,
    val lastPlayedAt: Long,
) {
    private val decision get() = ResumePolicy.decide(positionMs, durationMs.takeIf { it > 0 } ?: item.durationMs)
    val progress: Float get() = decision.progress
    val completed: Boolean get() = decision.completed

    /** Worth offering under "continue watching". */
    val inProgress: Boolean get() = !completed && positionMs >= ResumePolicy.MIN_RESUME_MS
}

class HistoryRepository(
    private val dao: HistoryDao,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : ResumeStore {
    fun recent(limit: Int = 50): Flow<List<HistoryEntry>> = dao.recent(limit).map { rows ->
        rows.map { HistoryEntry(it.toVideo(), it.positionMs, it.durationMs, it.lastPlayedAt) }
    }

    /** Watched fraction (0..1) per video id, only for videos that have been started. */
    fun progressById(): Flow<Map<String, Float>> = dao.progress().map { rows ->
        rows.mapNotNull { r ->
            val d = ResumePolicy.decide(r.positionMs, r.durationMs)
            if (r.positionMs >= ResumePolicy.MIN_RESUME_MS || d.completed) r.videoId to (if (d.completed) 1f else d.progress) else null
        }.toMap()
    }

    override suspend fun find(videoId: String): ResumeEntry? =
        dao.find(videoId)?.let { ResumeEntry(it.positionMs, it.durationMs) }

    override suspend fun record(item: VideoItem, positionMs: Long, durationMs: Long) {
        dao.upsert(item.toHistory(positionMs, clock()).copy(durationMs = durationMs.takeIf { it > 0 } ?: item.durationMs))
    }

    suspend fun remove(videoId: String) = dao.delete(videoId)

    suspend fun clear() = dao.clear()
}
