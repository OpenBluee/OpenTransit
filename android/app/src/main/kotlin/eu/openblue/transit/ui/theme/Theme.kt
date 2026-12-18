package eu.openblue.transit.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object WebColors {
    val MainBg = Color(0xFF0F0F11)
    val Surface1 = Color(0xFF161619)
    val Surface2 = Color(0xFF1F1F24)
    val Surface3 = Color(0xFF2A2A31)
    val Border = Color(0xFF2A2A31)
    val BorderStrong = Color(0xFF3E3E47)
    val TextPrimary = Color(0xFFF3F3F5)
    val TextSecondary = Color(0xFFA9A9B3)
    val TextTertiary = Color(0xFF7C7C87)
    val Accent = Color(0xFF0044FF)
    val AccentBg = Color(0x290044FF)
    val AccentBorder = Color(0x880044FF)
    val AccentLight = Color(0xFF5C8DFF)
    // OpenBlue 100%-chroma Spectrum Palette
    val ObRed = Color(0xFFFF002B)
    val ObRedBright = Color(0xFFFF4D6A)
    val ObOrange = Color(0xFFFF5514)
    val ObYellow = Color(0xFFFFD000)
    val ObLime = Color(0xFF77FF00)
    val ObGreen = Color(0xFF00FF66)
    val ObGreenBright = Color(0xFF4DFF94)
    val ObCyan = Color(0xFF00F0FF)
    val ObSky = Color(0xFF008CFF)
    val ObBlue = Color(0xFF0044FF)
    val ObIndigo = Color(0xFF5500FF)
    val ObPurple = Color(0xFFBB00FF)
    val ObPink = Color(0xFFFF0088)

    val Orange = ObOrange
    val OrangeLight = Color(0xFFFF7A45)
    val OrangeBg = Color(0x29FF5514)
    val OrangeBorder = Color(0x88FF5514)
    val OrangeInk = Color(0xFF101012)
    val Success = ObGreen
    val PlatformBg = ObOrange
    val PlatformFg = Color(0xFF101012)
    val DangerBg = ObRed
    val DangerBorder = ObRed
    val DangerText = Color(0xFFFFFFFF)
    val SummaryBg = ObBlue
    val SummaryBorder = ObBlue
    val WheelchairBlue = ObSky

    // System pill colors in OpenBlue Spectrum
    val IredoBg = ObBlue
    val IredoFg = Color(0xFFFFFFFF)
    val PidBg = ObRed
    val PidFg = Color(0xFFFFFFFF)
    val PidBorder = ObRed
    val IdsJmkBg = ObGreen
    val IdsJmkFg = Color(0xFF101012)
    val IdsJmkBorder = ObGreen
    val IdolBg = ObOrange
    val IdolFg = Color(0xFF101012)
    val IdolBorder = ObOrange
    val CdBg = ObSky
    val CdFg = Color(0xFFFFFFFF)
    val RjBg = ObYellow
    val RjFg = Color(0xFF101012)
}

private val AppDarkColorScheme = darkColorScheme(
    primary = WebColors.Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0A1D52),
    onPrimaryContainer = WebColors.AccentLight,
    secondary = WebColors.Orange,
    onSecondary = WebColors.OrangeInk,
    background = WebColors.MainBg,
    onBackground = WebColors.TextPrimary,
    surface = WebColors.Surface1,
    onSurface = WebColors.TextPrimary,
    surfaceVariant = WebColors.Surface2,
    onSurfaceVariant = WebColors.TextSecondary,
    outline = WebColors.Border,
    error = Color(0xFFEF4444),
    onError = Color.White
)

@Composable
fun OpenTransitTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AppDarkColorScheme,
        typography = Typography,
        content = content
    )
}
