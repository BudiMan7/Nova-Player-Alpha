@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.nova.player.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nova.player.BuildConfig
import app.nova.player.R
import app.nova.player.app.AppContainer
import app.nova.player.mpv.MpvLogLevel
import app.nova.player.playback.formatTime
import app.nova.player.ui.common.LocalContainer
import app.nova.player.ui.common.NovaIcon

/** Plain text on purpose: the user copies it into a bug report. */
suspend fun buildReport(container: AppContainer): String = buildString {
    val ui = container.player.ui.value
    val pos = container.player.position.value
    appendLine("NOVA report")
    appendLine("version: ${BuildConfig.VERSION_NAME}")
    appendLine("device : ${Build.MANUFACTURER} ${Build.MODEL}")
    appendLine("android: ${Build.VERSION.RELEASE} (sdk ${Build.VERSION.SDK_INT})")
    appendLine("abis   : ${Build.SUPPORTED_ABIS.joinToString()}")
    appendLine("phase  : ${ui.phase}  paused=${ui.paused}")
    appendLine("time   : ${formatTime(pos.positionSec)} / ${formatTime(pos.durationSec)}")
    ui.error?.let { appendLine("error  : ${it.message} ${it.detail.orEmpty()}") }
    appendLine()
    val entries = container.player.diagnostics()
    if (entries.isEmpty()) appendLine("(player not running: open a video first, then come back)")
    for (e in entries) appendLine("%-18s %s".format(e.label, e.value ?: "n/a"))
    appendLine()
    val all = container.player.logs
    appendLine("-- decoder lines (hwdec / mediacodec / vd) --")
    for (l in all.filter { Regex("hwdec|mediacodec|vd|ffmpeg", RegexOption.IGNORE_CASE).containsMatchIn(it.prefix + it.text) }.takeLast(25)) {
        appendLine("[${MpvLogLevel.label(l.level)}] ${l.prefix}: ${l.text}")
    }
    appendLine()
    appendLine("-- mpv log (last 25) --")
    for (l in all.takeLast(25)) appendLine("[${MpvLogLevel.label(l.level)}] ${l.prefix}: ${l.text}")
}

@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    var report by remember { mutableStateOf("Loading...") }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        report = try {
            buildReport(container)
        } catch (e: Exception) {
            "Could not build the report: ${e.message ?: e.javaClass.simpleName}"
        }
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Diagnostics") },
            navigationIcon = { IconButton(onClick = onBack) { NovaIcon(R.drawable.ic_arrow_back, "Back") } },
            actions = {
                IconButton(onClick = { reload++ }) { NovaIcon(R.drawable.ic_refresh, "Refresh") }
                IconButton(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("NOVA report", report))
                }) { NovaIcon(R.drawable.ic_content_copy, "Copy report") }
            },
        )
    }) { padding ->
        Text(
            report, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp,
            modifier = Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        )
    }
}

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("About and licenses") },
            navigationIcon = { IconButton(onClick = onBack) { NovaIcon(R.drawable.ic_arrow_back, "Back") } },
        )
    }) { padding ->
        Text(
            LICENSE_TEXT, fontSize = 13.sp, lineHeight = 19.sp,
            modifier = Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        )
    }
}

private val LICENSE_TEXT = """
NOVA Player ${BuildConfig.VERSION_NAME}

NOVA plays video with libmpv. It has no ads, no account and no internet permission.

Included software:
- mpv (GPL-2.0-or-later build)
- FFmpeg (GPL build)
- libplacebo, libass, dav1d, FriBidi, HarfBuzz, FreeType and other libraries in the mpv build, each under its own open-source license (LGPL, BSD, ISC and similar)
- AndroidX, Jetpack Compose, Room, DataStore, Kotlin and kotlinx.coroutines (Apache-2.0)
- Material Design icons by Google (Apache-2.0)

Because the build contains GPL code, NOVA as a whole is distributed under the GPL. The source code and the exact versions are in the project's NOTICE file.
""".trimIndent()
