package app.nova.player.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val NovaViolet = Color(0xFF8B7CFF)
val NovaCyan = Color(0xFF5CE1E6)
val NovaBlack = Color(0xFF0B0B10)

/** Cinematic and quiet: near-black surfaces, one violet accent, a cyan secondary. Dark only. */
private val NovaColors = darkColorScheme(
    primary = NovaViolet,
    onPrimary = Color(0xFF14102E),
    primaryContainer = Color(0xFF2A2458),
    onPrimaryContainer = Color(0xFFE4DFFF),
    secondary = NovaCyan,
    onSecondary = Color(0xFF00363A),
    background = NovaBlack,
    onBackground = Color(0xFFE8E8F0),
    surface = Color(0xFF12121A),
    onSurface = Color(0xFFE8E8F0),
    surfaceVariant = Color(0xFF1B1B26),
    onSurfaceVariant = Color(0xFFA9A9BC),
    outline = Color(0xFF3A3A4D),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3A0000),
)

@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = NovaColors, content = content)
}
