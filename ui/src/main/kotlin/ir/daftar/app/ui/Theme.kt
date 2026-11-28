package ir.daftar.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.daftar.app.R

private val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn, FontWeight.Normal),
    Font(R.font.vazirmatn, FontWeight.Medium),
    Font(R.font.vazirmatn, FontWeight.Bold),
)

val Ink = Color(0xFF1D2422)
val Leaf = Color(0xFF2F6B57)
val LeafSoft = Color(0xFFD8E7E0)
val Clay = Color(0xFFB4593B)
val Sand = Color(0xFFF7F6F2)
val Night = Color(0xFF111614)
val NightCard = Color(0xFF1A211E)
val Mint = Color(0xFF8FCBB2)
val Amber = Color(0xFFD9A44B)

private val LightColors = lightColorScheme(
    primary = Leaf,
    onPrimary = Color.White,
    primaryContainer = LeafSoft,
    onPrimaryContainer = Color(0xFF0E2A21),
    secondary = Color(0xFF6B7F76),
    onSecondary = Color.White,
    background = Sand,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEEECE5),
    onSurfaceVariant = Color(0xFF525C58),
    error = Clay,
    onError = Color.White,
    outline = Color(0xFFC9C6BC),
)

private val DarkColors = darkColorScheme(
    primary = Mint,
    onPrimary = Color(0xFF06231A),
    primaryContainer = Color(0xFF264A3E),
    onPrimaryContainer = Color(0xFFD5EFE3),
    secondary = Color(0xFF9EB4AA),
    onSecondary = Color(0xFF10201A),
    background = Night,
    onBackground = Color(0xFFE7E9E4),
    surface = NightCard,
    onSurface = Color(0xFFE7E9E4),
    surfaceVariant = Color(0xFF2A322E),
    onSurfaceVariant = Color(0xFFB9C3BE),
    error = Color(0xFFE28C6F),
    onError = Color(0xFF2A0F05),
    outline = Color(0xFF46524C),
)

private fun typography(): Typography {
    val base = Typography()
    fun style(size: Int, weight: FontWeight, line: Int) = TextStyle(
        fontFamily = Vazirmatn,
        fontSize = size.sp,
        lineHeight = line.sp,
        fontWeight = weight,
    )
    return base.copy(
        displaySmall = style(30, FontWeight.Bold, 42),
        headlineMedium = style(24, FontWeight.Bold, 34),
        headlineSmall = style(21, FontWeight.Bold, 30),
        titleLarge = style(19, FontWeight.Bold, 28),
        titleMedium = style(16, FontWeight.Medium, 24),
        titleSmall = style(14, FontWeight.Medium, 22),
        bodyLarge = style(16, FontWeight.Normal, 26),
        bodyMedium = style(14, FontWeight.Normal, 23),
        bodySmall = style(12, FontWeight.Normal, 20),
        labelLarge = style(14, FontWeight.Medium, 20),
        labelMedium = style(12, FontWeight.Medium, 18),
        labelSmall = style(11, FontWeight.Normal, 16),
    )
}

@Composable
fun DaftarTheme(
    darkThemePreference: String,
    content: @Composable () -> Unit,
) {
    val dark = when (darkThemePreference) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = typography(),
        shapes = MaterialTheme.shapes.copy(
            extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
            small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            large = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
        ),
        content = {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)
        },
    )
}
