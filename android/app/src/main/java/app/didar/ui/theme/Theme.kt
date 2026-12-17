package app.didar.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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
import app.didar.R

// ---- Brand ------------------------------------------------------------------
val Brand = Color(0xFF0A7A63)
val BrandDark = Color(0xFF06372E)
val BrandDeep = Color(0xFF041F1A)
val Accent = Color(0xFF1DB88A)

// ---- Semantic ---------------------------------------------------------------
val Online = Color(0xFF22B573)
val Danger = Color(0xFFE5484D)
val Warning = Color(0xFFF5A524)

// ---- Call surfaces (always dark) --------------------------------------------
val CallBg = Color(0xFF0B1211)
val CallBgTop = Color(0xFF14302A)
val CallGlass = Color(0xFF1A2422)

val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_bold, FontWeight.SemiBold),
)

private fun didarTypography(): Typography {
    val base = Typography()
    fun TextStyle.f(size: Int? = null, weight: FontWeight? = null, line: Int? = null) = copy(
        fontFamily = Vazirmatn,
        fontSize = size?.sp ?: fontSize,
        fontWeight = weight ?: fontWeight,
        lineHeight = line?.sp ?: lineHeight,
        letterSpacing = 0.sp, // Persian script must not be letter-spaced.
    )
    return base.copy(
        displayLarge = base.displayLarge.f(), displayMedium = base.displayMedium.f(), displaySmall = base.displaySmall.f(),
        headlineLarge = base.headlineLarge.f(weight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.f(26, FontWeight.Bold, 38),
        headlineSmall = base.headlineSmall.f(22, FontWeight.Bold, 34),
        titleLarge = base.titleLarge.f(20, FontWeight.Bold, 30),
        titleMedium = base.titleMedium.f(16, FontWeight.Bold, 26),
        titleSmall = base.titleSmall.f(14, FontWeight.Medium, 22),
        bodyLarge = base.bodyLarge.f(16, line = 26),
        bodyMedium = base.bodyMedium.f(14, line = 23),
        bodySmall = base.bodySmall.f(12, line = 20),
        labelLarge = base.labelLarge.f(14, FontWeight.Medium, 20),
        labelMedium = base.labelMedium.f(12, FontWeight.Medium, 18),
        labelSmall = base.labelSmall.f(11, FontWeight.Medium, 16),
    )
}

private val DidarShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val Light = lightColorScheme(
    primary = Brand, onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEFE3), onPrimaryContainer = Color(0xFF00382B),
    inversePrimary = Color(0xFF6FDAB6),
    secondary = Color(0xFF4A635A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE9E3), onSecondaryContainer = Color(0xFF162D25),
    tertiary = Color(0xFF3B6377), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD6EBF7), onTertiaryContainer = Color(0xFF0E2E3D),
    background = Color(0xFFF6F8F7), onBackground = Color(0xFF151C1A),
    surface = Color(0xFFF6F8F7), onSurface = Color(0xFF151C1A),
    surfaceVariant = Color(0xFFE2E8E5), onSurfaceVariant = Color(0xFF59655F),
    surfaceTint = Brand,
    surfaceBright = Color(0xFFFFFFFF), surfaceDim = Color(0xFFD7DDDA),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F4F2),
    surfaceContainer = Color(0xFFEAEFEC),
    surfaceContainerHigh = Color(0xFFE4EAE7),
    surfaceContainerHighest = Color(0xFFDEE4E1),
    inverseSurface = Color(0xFF2A3230), inverseOnSurface = Color(0xFFEDF2EF),
    outline = Color(0xFF85928C), outlineVariant = Color(0xFFD5DDD9),
    error = Danger, onError = Color.White,
    errorContainer = Color(0xFFFDE2E1), onErrorContainer = Color(0xFF5F1114),
    scrim = Color.Black,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF5ED3AC), onPrimary = Color(0xFF00382B),
    primaryContainer = Color(0xFF0D4F40), onPrimaryContainer = Color(0xFFC0F1DE),
    inversePrimary = Brand,
    secondary = Color(0xFFB1CCC1), onSecondary = Color(0xFF1D352D),
    secondaryContainer = Color(0xFF2A3E37), onSecondaryContainer = Color(0xFFCDE8DC),
    tertiary = Color(0xFFA3CDE2), onTertiary = Color(0xFF053547),
    tertiaryContainer = Color(0xFF234B5E), onTertiaryContainer = Color(0xFFC6E7F8),
    background = Color(0xFF0D1312), onBackground = Color(0xFFDFE5E2),
    surface = Color(0xFF0D1312), onSurface = Color(0xFFDFE5E2),
    surfaceVariant = Color(0xFF29322F), onSurfaceVariant = Color(0xFFA6B2AD),
    surfaceTint = Color(0xFF5ED3AC),
    surfaceBright = Color(0xFF323B38), surfaceDim = Color(0xFF0D1312),
    surfaceContainerLowest = Color(0xFF080D0C),
    surfaceContainerLow = Color(0xFF141B19),
    surfaceContainer = Color(0xFF18201E),
    surfaceContainerHigh = Color(0xFF212A28),
    surfaceContainerHighest = Color(0xFF2B3532),
    inverseSurface = Color(0xFFDFE5E2), inverseOnSurface = Color(0xFF2A3230),
    outline = Color(0xFF707D78), outlineVariant = Color(0xFF2E3835),
    error = Color(0xFFFF8A80), onError = Color(0xFF5F1114),
    errorContainer = Color(0xFF7A1F22), onErrorContainer = Color(0xFFFFDAD7),
    scrim = Color.Black,
)

/** App theme: Persian font everywhere and right-to-left layout, regardless of the phone's language. */
@Composable
fun DidarTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            typography = didarTypography(),
            shapes = DidarShapes,
            content = content,
        )
    }
}
