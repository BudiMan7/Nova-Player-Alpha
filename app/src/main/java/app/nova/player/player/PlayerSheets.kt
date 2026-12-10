@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.nova.player.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nova.player.R
import app.nova.player.playback.AspectMode
import app.nova.player.playback.PlayerController
import app.nova.player.ui.TrackLabels
import app.nova.player.ui.common.LocalContainer
import app.nova.player.ui.common.NovaIcon
import java.util.Locale
import kotlin.math.roundToInt

enum class PlayerSheet { AUDIO, SUBTITLES, SPEED, ASPECT }

private val SPEED_PRESETS = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0)

private val ASPECT_LABELS = listOf(
    AspectMode.FIT to "Fit (whole picture)",
    AspectMode.FILL to "Fill (crop the edges)",
    AspectMode.STRETCH to "Stretch",
    AspectMode.RATIO_16_9 to "16:9",
    AspectMode.RATIO_4_3 to "4:3",
    AspectMode.RATIO_21_9 to "21:9",
)

@Composable
fun PlayerSheets(sheet: PlayerSheet, onDismiss: () -> Unit) {
    val player = LocalContainer.current.player
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            when (sheet) {
                PlayerSheet.AUDIO -> AudioSheet(player)
                PlayerSheet.SUBTITLES -> SubtitleSheet(player)
                PlayerSheet.SPEED -> SpeedSheet(player)
                PlayerSheet.ASPECT -> AspectSheet(player, onDismiss)
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun DelayRow(label: String, seconds: Double, onChange: (Double) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        TextButton(onClick = { onChange(roundTenth(seconds - 0.1)) }) { Text("-0.1 s") }
        Text(String.format(Locale.ROOT, "%+.1f s", seconds), Modifier.width(64.dp), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { onChange(roundTenth(seconds + 0.1)) }) { Text("+0.1 s") }
    }
}

private fun roundTenth(v: Double): Double = (v * 10).roundToInt() / 10.0

@Composable
private fun ColumnScope.AudioSheet(player: PlayerController) {
    val ui by player.ui.collectAsStateWithLifecycle()
    val tracks = ui.tracks.audio
    SheetTitle("Audio")
    if (tracks.isEmpty()) {
        Text("This video has no audio tracks.", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(tracks.size) { i ->
                val track = tracks[i]
                ChoiceRow(TrackLabels.audio(track, i), track.isSelected) { player.selectAudioTrack(track.id) }
            }
        }
    }
    DelayRow("Audio delay", ui.audioDelaySec) { player.setAudioDelay(it) }
}

@Composable
private fun ColumnScope.SubtitleSheet(player: PlayerController) {
    val ui by player.ui.collectAsStateWithLifecycle()
    val tracks = ui.tracks.subtitles
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) player.addSubtitleFile(uri.toString())
    }
    SheetTitle("Subtitles")
    LazyColumn(Modifier.weight(1f, fill = false)) {
        item { ChoiceRow("Off", tracks.none { it.isSelected }) { player.selectSubtitleTrack(null) } }
        items(tracks.size) { i ->
            val track = tracks[i]
            ChoiceRow(TrackLabels.subtitle(track, i), track.isSelected) { player.selectSubtitleTrack(track.id) }
        }
    }
    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
        NovaIcon(R.drawable.ic_add, null, Modifier.padding(end = 8.dp))
        Text("Add a subtitle file")
    }
    DelayRow("Subtitle delay", ui.subtitleDelaySec) { player.setSubtitleDelay(it) }
}

@Composable
private fun ColumnScope.SpeedSheet(player: PlayerController) {
    val ui by player.ui.collectAsStateWithLifecycle()
    SheetTitle("Speed  ${speedText(ui.speed)}")
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (preset in SPEED_PRESETS) {
            FilterChip(selected = ui.speed == preset, onClick = { player.setSpeed(preset) }, label = { Text(speedText(preset)) })
        }
    }
    var drag by remember { mutableStateOf<Float?>(null) }
    Slider(
        value = drag ?: ui.speed.toFloat().coerceIn(PlayerController.MIN_SPEED.toFloat(), PlayerController.MAX_SPEED.toFloat()),
        onValueChange = { drag = it },
        onValueChangeFinished = {
            drag?.let { player.setSpeed((it * 20).roundToInt() / 20.0) }
            drag = null
        },
        valueRange = PlayerController.MIN_SPEED.toFloat()..PlayerController.MAX_SPEED.toFloat(),
        modifier = Modifier.padding(horizontal = 24.dp),
    )
}

private fun speedText(speed: Double): String = String.format(Locale.ROOT, "%sx", ((speed * 100).roundToInt() / 100.0).toString().removeSuffix(".0"))

@Composable
private fun ColumnScope.AspectSheet(player: PlayerController, onDismiss: () -> Unit) {
    val ui by player.ui.collectAsStateWithLifecycle()
    SheetTitle("Picture size")
    for ((mode, label) in ASPECT_LABELS) {
        ChoiceRow(label, ui.aspect == mode) {
            player.setAspect(mode)
            onDismiss()
        }
    }
}
