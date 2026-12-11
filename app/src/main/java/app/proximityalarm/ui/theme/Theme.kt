package app.proximityalarm.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Design system: transit signage. The app is used on buses and trains, often half-asleep, so it borrows the
 * calm teal of route maps for everything routine and saves one loud colour, signal amber, for the moment
 * that matters: approaching and ringing. The single typographic flourish is the big tabular "distance to go"
 * readout, like a departure board; everything else stays quiet.
 *
 *   Route teal     #0E5C63  primary, map radius, active states
 *   Signal amber   #F2A900  approaching / ringing only
 *   Asphalt        #141B1D  dark surfaces, ringing screen
 *   Platform white #F4F7F7  light background
 *   Slate          #4F6366  secondary text
 */
private val RouteTeal = Color(0xFF0E5C63)
private val RouteTealLight = Color(0xFF7FCFD6)
private val SignalAmber = Color(0xFFF2A900)
private val Asphalt = Color(0xFF141B1D)
private val PlatformWhite = Color(0xFFF4F7F7)
private val Slate = Color(0xFF4F6366)

private val LightColors = lightColorScheme(
    primary = RouteTeal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEDEF),
    onPrimaryContainer = Color(0xFF00363A),
    secondary = Slate,
    secondaryContainer = Color(0xFFDDE6E7),
    onSecondaryContainer = Color(0xFF1B2B2D),
    tertiary = Color(0xFF7A5400),
    tertiaryContainer = Color(0xFFFFE3A6),
    onTertiaryContainer = Color(0xFF2A1A00),
    background = PlatformWhite,
    surface = PlatformWhite,
    surfaceVariant = Color(0xFFE3EAEB),
    onSurfaceVariant = Slate,
    surfaceContainerLow = Color(0xFFEDF2F2),
    surfaceContainer = Color(0xFFE7EEEE),
)

private val DarkColors = darkColorScheme(
    primary = RouteTealLight,
    onPrimary = Color(0xFF00363A),
    primaryContainer = Color(0xFF0B4A50),
    onPrimaryContainer = Color(0xFFCDEDEF),
    secondary = Color(0xFFB4C8CA),
    secondaryContainer = Color(0xFF2D3E40),
    tertiary = SignalAmber,
    tertiaryContainer = Color(0xFF5C3F00),
    onTertiaryContainer = Color(0xFFFFE3A6),
    background = Asphalt,
    surface = Asphalt,
    surfaceVariant = Color(0xFF2A3335),
    onSurfaceVariant = Color(0xFFB4C1C3),
    surfaceContainerLow = Color(0xFF1A2224),
    surfaceContainer = Color(0xFF1F2729),
)

/** The ringing screen is always dark with amber, regardless of system theme: maximum contrast when woken. */
object AlarmPalette {
    val background = Asphalt
    val signal = SignalAmber
    val onBackground = Color(0xFFF2F6F7)
    val onBackgroundMuted = Color(0xFFAFC0C3)
}

object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp
}

/** Shape hierarchy: small for chips, medium for list cards, large for the bottom panel over the map. */
private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
)

/** Departure-board style numbers: tabular figures so the distance does not jitter as it counts down. */
val DistanceReadout = TextStyle(
    fontSize = 52.sp,
    lineHeight = 56.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = (-0.5).sp,
    fontFeatureSettings = "tnum",
)

@Composable
fun ProximityAlarmTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        shapes = AppShapes,
        typography = Typography(),
        content = content,
    )
}
