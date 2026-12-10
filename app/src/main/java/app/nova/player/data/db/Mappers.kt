package app.nova.player.data.db

import app.nova.player.domain.VideoItem
import app.nova.player.domain.VideoSource

private fun sourceOf(name: String): VideoSource = VideoSource.values().firstOrNull { it.name == name } ?: VideoSource.MEDIASTORE

fun VideoItem.toHistory(positionMs: Long, lastPlayedAt: Long) = HistoryEntity(
    videoId = id, uri = uri, title = title, fileName = fileName, durationMs = durationMs, sizeBytes = sizeBytes,
    dateAddedSec = dateAddedSec, width = width, height = height, folderKey = folderKey, folderName = folderName,
    folderPath = folderPath, source = source.name, positionMs = positionMs, lastPlayedAt = lastPlayedAt,
)

fun HistoryEntity.toVideo() = VideoItem(
    id = videoId, uri = uri, title = title, fileName = fileName, durationMs = durationMs, sizeBytes = sizeBytes,
    dateAddedSec = dateAddedSec, width = width, height = height, folderKey = folderKey, folderName = folderName,
    folderPath = folderPath, source = sourceOf(source),
)

fun VideoItem.toPlaylistItem(playlistId: Long, sortOrder: Int) = PlaylistItemEntity(
    id = 0, playlistId = playlistId, sortOrder = sortOrder, videoId = id, uri = uri, title = title, fileName = fileName,
    durationMs = durationMs, sizeBytes = sizeBytes, dateAddedSec = dateAddedSec, width = width, height = height,
    folderKey = folderKey, folderName = folderName, folderPath = folderPath, source = source.name,
)

fun PlaylistItemEntity.toVideo() = VideoItem(
    id = videoId, uri = uri, title = title, fileName = fileName, durationMs = durationMs, sizeBytes = sizeBytes,
    dateAddedSec = dateAddedSec, width = width, height = height, folderKey = folderKey, folderName = folderName,
    folderPath = folderPath, source = sourceOf(source),
)
