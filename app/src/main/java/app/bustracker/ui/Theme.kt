package app.bustracker.ui

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = Color(0xFF1565C0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E6FA),
    onPrimaryContainer = Color(0xFF0B2E57),
    background = Color(0xFFF6F7F9),
    surface = Color.White,
    surfaceVariant = Color(0xFFEDEFF3)
)

/** True black background so OLED pixels switch off. Cards are a hair lighter so they stay readable. */
private val AmoledColors = darkColorScheme(
    primary = Color(0xFF8AB4F8),
    onPrimary = Color(0xFF00255A),
    primaryContainer = Color(0xFF1B3A66),
    onPrimaryContainer = Color(0xFFD6E6FA),
    secondary = Color(0xFF8AB4F8),
    background = Color.Black,
    onBackground = Color(0xFFEAEAEA),
    surface = Color(0xFF0E0E0E),
    onSurface = Color(0xFFEAEAEA),
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = Color(0xFFB8B8B8),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF0E0E0E),
    surfaceContainerHigh = Color(0xFF161616),
    surfaceContainerHighest = Color(0xFF1E1E1E),
    outline = Color(0xFF6A6A6A),
    outlineVariant = Color(0xFF333333)
)

/** Light by default; [amoled] switches to the pure-black dark theme. */
@Composable
fun BusTrackerTheme(amoled: Boolean = false, content: @Composable () -> Unit) {
    val colors = if (amoled) AmoledColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = colors.background.toArgb()
                window.navigationBarColor = colors.background.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !amoled
                controller.isAppearanceLightNavigationBars = !amoled
            }
        }
    }
    MaterialTheme(colorScheme = colors, content = content)
}
