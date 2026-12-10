@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.nova.player.player

import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nova.player.R
import app.nova.player.domain.RepeatMode
import app.nova.player.playback.PlaybackPhase
import app.nova.player.playback.formatTime
import app.nova.player.ui.common.LocalContainer
import app.nova.player.ui.common.NovaIcon
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** What the activity offers to the screen: window-level things a Composable cannot reach itself. */
class PlayerHost(
    val surface: () -> View,
    val brightness: () -> Float,
    val setBrightness: (Float) -> Unit,
    val volume: () -> Float,
    val setVolume: (Float) -> Unit,
    val pipSupported: Boolean,
    val enterPip: () -> Unit,
    val inPip: Boolean,
    val close: () -> Unit,
    val back: () -> Unit,
)

private data class Hud(val icon: Int?, val text: String)

private val SCRIM_TOP = Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent))
private val SCRIM_BOTTOM = Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))
private const val HIDE_AFTER_MS = 3500L

@Composable
fun PlayerScreen(host: PlayerHost) {
    val container = LocalContainer.current
    val player = container.player
    val ui by player.ui.collectAsStateWithLifecycle()
    val pos by player.position.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()

    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<PlayerSheet?>(null) }
    var hud by remember { mutableStateOf<Hud?>(null) }
    var scrub by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(controls, ui.isPlaying, sheet, scrub) {
        if (controls && ui.isPlaying && sheet == null && scrub == null) {
            delay(HIDE_AFTER_MS)
            controls = false
        }
    }
    LaunchedEffect(hud) {
        if (hud != null) {
            delay(900)
            hud = null
        }
    }
    LaunchedEffect(ui.message) {
        if (ui.message != null) {
            delay(3000)
            player.clearMessage()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { host.surface() }, modifier = Modifier.fillMaxSize())

        // Touch layer: tap shows/hides the controls, double tap skips or pauses, drags seek / dim / change volume.
        Box(
            Modifier.fillMaxSize()
                .pointerInput(locked, settings.doubleTapSeek, settings.seekStepSec) {
                    detectTapGestures(
                        onTap = { controls = !controls },
                        onDoubleTap = { at: Offset ->
                            if (!locked) {
                                val step = settings.seekStepSec
                                val zone = GestureLogic.doubleTapZone(at.x, size.width.toFloat())
                                if (zone == 0) {
                                    player.togglePause()
                                } else if (settings.doubleTapSeek) {
                                    player.seekBy(zone * step.toDouble())
                                    hud = if (zone < 0) Hud(R.drawable.ic_fast_rewind, "-${step}s") else Hud(R.drawable.ic_fast_forward, "+${step}s")
                                }
                            }
                        },
                    )
                }
                .pointerInput(locked, settings.gestureSeek, settings.gestureBrightness, settings.gestureVolume) {
                    if (locked) return@pointerInput
                    var tracker: DragTracker? = null
                    var startMs = 0L
                    var startLevel = 0f
                    var target = -1L
                    detectDragGestures(
                        onDragStart = { at: Offset ->
                            tracker = DragTracker(
                                widthPx = size.width.toFloat(), heightPx = size.height.toFloat(), startX = at.x,
                                allowed = GestureAllowed(settings.gestureSeek, settings.gestureBrightness, settings.gestureVolume),
                            )
                            startMs = player.position.value.positionMs
                            startLevel = if (at.x < size.width / 2f) host.brightness() else host.volume()
                            target = -1L
                        },
                        onDrag = { change, amount ->
                            val t = tracker
                            if (t != null) {
                                if (t.onDrag(amount.x, amount.y)) change.consume()
                                when (t.kind) {
                                    GestureKind.SEEK -> {
                                        val delta = t.seekDeltaSec()
                                        target = GestureLogic.seekTarget(startMs, delta, player.position.value.durationMs)
                                        hud = Hud(null, "${GestureLogic.signedTime(delta)}   ${formatTime(target / 1000.0)}")
                                    }
                                    GestureKind.BRIGHTNESS -> {
                                        val level = GestureLogic.clampLevel(startLevel + t.levelDelta())
                                        host.setBrightness(level)
                                        hud = Hud(R.drawable.ic_brightness, "${(level * 100).roundToInt()}%")
                                    }
                                    GestureKind.VOLUME -> {
                                        val level = GestureLogic.clampLevel(startLevel + t.levelDelta())
                                        host.setVolume(level)
                                        hud = Hud(R.drawable.ic_volume_up, "${(level * 100).roundToInt()}%")
                                    }
                                    else -> {}
                                }
                            }
                        },
                        onDragEnd = {
                            if (tracker?.kind == GestureKind.SEEK && target >= 0) player.seekTo(target)
                            tracker = null
                        },
                        onDragCancel = { tracker = null },
                    )
                },
        )

        if (!host.inPip) {
            if (ui.buffering || ui.phase == PlaybackPhase.LOADING) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            }

            AnimatedVisibility(visible = controls && !locked, enter = fadeIn(), exit = fadeOut()) {
                Controls(
                    host = host,
                    title = ui.item?.title.orEmpty(),
                    scrub = scrub,
                    onScrub = { scrub = it },
                    onScrubDone = {
                        scrub?.let { player.seekTo((it * pos.durationMs).toLong()) }
                        scrub = null
                    },
                    onLock = { locked = true; controls = false },
                    onSheet = { sheet = it },
                    pictureInPicture = host.pipSupported && settings.pictureInPicture,
                )
            }

            AnimatedVisibility(visible = locked && controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.CenterStart)) {
                IconButton(
                    onClick = { locked = false },
                    modifier = Modifier.safeDrawingPadding().padding(16.dp).clip(CircleShape).background(Color(0x99000000)),
                ) { NovaIcon(R.drawable.ic_lock, "Unlock", tint = Color.White) }
            }

            hud?.let { HudBubble(it, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 24.dp)) }

            ui.message?.let {
                Text(
                    it, color = Color.White, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 96.dp)
                        .clip(RoundedCornerShape(8.dp)).background(Color(0xCC000000)).padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }

            if (ui.phase == PlaybackPhase.ERROR) {
                Column(
                    Modifier.align(Alignment.Center).padding(32.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xE6000000)).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    NovaIcon(R.drawable.ic_warning, null, Modifier.size(36.dp), MaterialTheme.colorScheme.error)
                    Spacer(Modifier.size(8.dp))
                    Text("This video cannot be played", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(ui.error?.message, ui.error?.detail).joinToString("\n"),
                        color = Color(0xFFCCCCCC), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { player.playIndex(ui.queueIndex) }) { Text("Try again") }
                        if (ui.hasNext) OutlinedButton(onClick = { player.next() }) { Text("Next") }
                        OutlinedButton(onClick = host.close) { Text("Close") }
                    }
                }
            } else if (ui.phase == PlaybackPhase.ENDED && !ui.hasNext) {
                Button(onClick = { player.playIndex(ui.queueIndex) }, modifier = Modifier.align(Alignment.Center)) { Text("Play again") }
            }
        }
    }

    sheet?.let { PlayerSheets(it, onDismiss = { sheet = null }) }
}

@Composable
private fun HudBubble(hud: Hud, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xB3000000)).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        hud.icon?.let {
            NovaIcon(it, null, Modifier.size(22.dp), Color.White)
            Spacer(Modifier.width(8.dp))
        }
        Text(hud.text, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Controls(
    host: PlayerHost,
    title: String,
    scrub: Float?,
    onScrub: (Float) -> Unit,
    onScrubDone: () -> Unit,
    onLock: () -> Unit,
    onSheet: (PlayerSheet) -> Unit,
    pictureInPicture: Boolean,
) {
    val container = LocalContainer.current
    val player = container.player
    val ui by player.ui.collectAsStateWithLifecycle()
    val pos by player.position.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        // Top bar
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().background(SCRIM_TOP).safeDrawingPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = host.back) { NovaIcon(R.drawable.ic_arrow_back, "Back", tint = Color.White) }
            Text(title, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (pictureInPicture) {
                IconButton(onClick = host.enterPip) { NovaIcon(R.drawable.ic_picture_in_picture, "Picture in picture", tint = Color.White) }
            }
            IconButton(onClick = { onSheet(PlayerSheet.ASPECT) }) { NovaIcon(R.drawable.ic_aspect_ratio, "Picture size", tint = Color.White) }
        }

        // Center buttons
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            IconButton(onClick = { player.previous() }, enabled = ui.hasPrevious || pos.positionSec > 3.0) {
                NovaIcon(R.drawable.ic_skip_previous, "Previous", Modifier.size(36.dp), Color.White)
            }
            IconButton(
                onClick = { player.togglePause() },
                modifier = Modifier.size(72.dp).clip(CircleShape).background(Color(0x66000000)),
            ) {
                NovaIcon(if (ui.paused) R.drawable.ic_play_arrow else R.drawable.ic_pause, if (ui.paused) "Play" else "Pause", Modifier.size(44.dp), Color.White)
            }
            IconButton(onClick = { player.next() }, enabled = ui.hasNext) {
                NovaIcon(R.drawable.ic_skip_next, "Next", Modifier.size(36.dp), if (ui.hasNext) Color.White else Color(0x66FFFFFF))
            }
        }

        // Bottom bar
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(SCRIM_BOTTOM).safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val shown = scrub?.let { it * pos.durationSec.orZero() } ?: pos.positionSec
                Text(formatTime(shown), color = Color.White, style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = scrub ?: pos.fraction,
                    onValueChange = onScrub,
                    onValueChangeFinished = onScrubDone,
                    enabled = pos.durationMs > 0,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text(formatTime(pos.durationSec), color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = onLock) { NovaIcon(R.drawable.ic_lock_open, "Lock controls", tint = Color.White) }
                IconButton(onClick = { onSheet(PlayerSheet.SUBTITLES) }) {
                    NovaIcon(R.drawable.ic_subtitles, "Subtitles", tint = if (ui.tracks.selectedSubtitle != null) MaterialTheme.colorScheme.primary else Color.White)
                }
                IconButton(onClick = { onSheet(PlayerSheet.AUDIO) }) { NovaIcon(R.drawable.ic_audiotrack, "Audio track", tint = Color.White) }
                IconButton(onClick = { onSheet(PlayerSheet.SPEED) }) {
                    NovaIcon(R.drawable.ic_speed, "Speed", tint = if (ui.speed != 1.0) MaterialTheme.colorScheme.primary else Color.White)
                }
                IconButton(onClick = { player.cycleRepeat() }) {
                    NovaIcon(
                        if (ui.repeat == RepeatMode.ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                        "Repeat", tint = if (ui.repeat == RepeatMode.OFF) Color.White else MaterialTheme.colorScheme.primary,
                    )
                }
                if (ui.queueSize > 1) {
                    IconButton(onClick = { player.setShuffle(!ui.shuffle) }) {
                        NovaIcon(R.drawable.ic_shuffle, "Shuffle", tint = if (ui.shuffle) MaterialTheme.colorScheme.primary else Color.White)
                    }
                }
            }
        }
    }
}

private fun Double?.orZero(): Double = this ?: 0.0
