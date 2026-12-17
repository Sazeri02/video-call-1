package app.didar.ui.theme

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
import app.didar.R

val Brand = Color(0xFF0E7C66)
val BrandDark = Color(0xFF0A3B33)
val Accent = Color(0xFF25C28F)
val Danger = Color(0xFFE5484D)
val CallBg = Color(0xFF0B1F1C)

val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_bold, FontWeight.SemiBold),
)

private fun Typography.withFont(f: FontFamily): Typography {
    fun TextStyle.f() = copy(fontFamily = f)
    return copy(
        displayLarge = displayLarge.f(), displayMedium = displayMedium.f(), displaySmall = displaySmall.f(),
        headlineLarge = headlineLarge.f(), headlineMedium = headlineMedium.f(), headlineSmall = headlineSmall.f(),
        titleLarge = titleLarge.f(), titleMedium = titleMedium.f(), titleSmall = titleSmall.f(),
        bodyLarge = bodyLarge.f(), bodyMedium = bodyMedium.f(), bodySmall = bodySmall.f(),
        labelLarge = labelLarge.f(), labelMedium = labelMedium.f(), labelSmall = labelSmall.f(),
    )
}

private val Light = lightColorScheme(
    primary = Brand, onPrimary = Color.White,
    primaryContainer = Color(0xFFD5F2EA), onPrimaryContainer = BrandDark,
    secondary = Accent, onSecondary = Color.White,
    background = Color(0xFFF4F7F6), surface = Color.White,
    surfaceVariant = Color(0xFFE7EFEC), onSurfaceVariant = Color(0xFF52615D),
    error = Danger,
)

private val Dark = darkColorScheme(
    primary = Accent, onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF0F4D40), onPrimaryContainer = Color(0xFFCDF5E8),
    secondary = Accent,
    background = Color(0xFF0C1514), surface = Color(0xFF121D1B),
    surfaceVariant = Color(0xFF1D2B28), onSurfaceVariant = Color(0xFFA9BAB5),
    error = Danger,
)

/** App theme: Persian font everywhere and right-to-left layout, regardless of the phone's language. */
@Composable
fun DidarTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            typography = Typography().withFont(Vazirmatn),
            content = content,
        )
    }
}
