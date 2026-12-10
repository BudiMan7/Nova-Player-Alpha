@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.nova.player.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.nova.player.BuildConfig
import app.nova.player.R
import app.nova.player.app.AppContainer
import app.nova.player.settings.AppSettings
import app.nova.player.settings.Applies
import app.nova.player.settings.ChoiceSpec
import app.nova.player.settings.SettingSpec
import app.nova.player.settings.SettingsSchema
import app.nova.player.settings.SettingsSection
import app.nova.player.settings.SliderSpec
import app.nova.player.settings.ToggleSpec
import app.nova.player.ui.common.ConfirmDialog
import app.nova.player.ui.common.LocalContainer
import app.nova.player.ui.common.NovaIcon
import app.nova.player.ui.common.containerFactory
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    fun change(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { container.settings.update(transform) }
    }

    fun reset() {
        viewModelScope.launch { container.settings.reset() }
    }
}

@Composable
fun SettingsScreen(onOpenDiagnostics: () -> Unit, onOpenLicenses: () -> Unit) {
    val container = LocalContainer.current
    val vm: SettingsViewModel = viewModel(factory = containerFactory(container) { SettingsViewModel(it) })
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf<ChoiceSpec?>(null) }

    if (confirmReset) {
        ConfirmDialog("Reset all settings?", "Every setting goes back to its default. Videos and playlists are not touched.", "Reset", onConfirm = {
            confirmReset = false
            vm.reset()
        }, onDismiss = { confirmReset = false })
    }
    choosing?.let { spec ->
        ChoiceDialog(spec, settings, onPick = { id ->
            choosing = null
            vm.change { spec.select(it, id) }
        }, onDismiss = { choosing = null })
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            for (section in SettingsSection.entries) {
                item(key = "h-${section.name}") { SectionHeader(section) }
                val specs = SettingsSchema.inSection(section)
                items(specs.size, key = { "s-${specs[it].id}" }) { i ->
                    SettingRow(specs[i], settings, onChange = vm::change, onChoose = { choosing = it })
                }
            }
            item(key = "h-about") {
                Text("More", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp))
            }
            item(key = "diag") { LinkRow(R.drawable.ic_bug_report, "Diagnostics", "Player details and log, to copy into a bug report", onOpenDiagnostics) }
            item(key = "licenses") { LinkRow(R.drawable.ic_info, "About and licenses", "NOVA ${BuildConfig.VERSION_NAME}", onOpenLicenses) }
            item(key = "reset") { LinkRow(R.drawable.ic_refresh, "Reset all settings", null) { confirmReset = true } }
            item(key = "end") { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SectionHeader(section: SettingsSection) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp)) {
        Text(section.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(section.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Title(spec: SettingSpec) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(spec.title, style = MaterialTheme.typography.bodyLarge)
        if (spec.experimental) {
            Spacer(Modifier.width(8.dp))
            Text(
                "Experimental", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun Summary(spec: SettingSpec, extra: String? = null) {
    val parts = listOfNotNull(extra, spec.summary, spec.applies.takeIf { it == Applies.NEXT_VIDEO }?.hint)
    if (parts.isNotEmpty()) {
        Text(parts.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingRow(spec: SettingSpec, settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit, onChoose: (ChoiceSpec) -> Unit) {
    when (spec) {
        is ToggleSpec -> Row(
            Modifier.fillMaxWidth().clickable { onChange { spec.set(it, !spec.get(it)) } }.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) { Title(spec); Summary(spec) }
            Spacer(Modifier.width(12.dp))
            Switch(checked = spec.get(settings), onCheckedChange = { value -> onChange { spec.set(it, value) } })
        }
        is ChoiceSpec -> Column(Modifier.fillMaxWidth().clickable { onChoose(spec) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Title(spec)
            Text(spec.labelOf(settings), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
            Summary(spec)
        }
        is SliderSpec -> Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            // While dragging, the thumb follows the finger; the setting is saved once, when the finger lifts.
            var drag by remember(spec.id) { mutableStateOf<Float?>(null) }
            val shown = drag ?: spec.get(settings)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Title(spec); Summary(spec) }
                Text(spec.format(shown), color = MaterialTheme.colorScheme.secondary)
            }
            Slider(
                value = shown,
                onValueChange = { drag = it },
                onValueChangeFinished = {
                    drag?.let { value -> onChange { it2 -> spec.set(it2, value) } }
                    drag = null
                },
                valueRange = spec.min..spec.max,
                steps = spec.steps.coerceAtLeast(0),
            )
        }
    }
}

@Composable
private fun ChoiceDialog(spec: ChoiceSpec, settings: AppSettings, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val current = spec.current(settings)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(spec.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (option in spec.options) {
                    Row(Modifier.fillMaxWidth().clickable { onPick(option.id) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = option.id == current, onClick = { onPick(option.id) })
                        Column(Modifier.padding(start = 4.dp)) {
                            Text(option.label)
                            option.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LinkRow(icon: Int, title: String, summary: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        NovaIcon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
