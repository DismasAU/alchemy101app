package io.github.dismasau.alchemy101.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

val Gold = Color(0xFFE8B84A)
val Teal = Color(0xFF6FD3C1)
val Blue = Color(0xFF7FB2F0)
val Rose = Color(0xFFE58FA6)

/** Fixed colours for the four tracked numbers, used on every screen. */
object MacroColors {
    val energy = Gold
    val protein = Teal
    val carbs = Blue
    val fat = Rose
}

private val Colors = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF231A00),
    primaryContainer = Color(0xFF4A3A0E),
    onPrimaryContainer = Color(0xFFFFE2A0),
    secondary = Teal,
    onSecondary = Color(0xFF00201B),
    secondaryContainer = Color(0xFF123F38),
    onSecondaryContainer = Color(0xFFB5F0E4),
    tertiary = Blue,
    onTertiary = Color(0xFF05213F),
    background = Color(0xFF0F1013),
    onBackground = Color(0xFFE6E6EA),
    surface = Color(0xFF0F1013),
    onSurface = Color(0xFFE6E6EA),
    surfaceVariant = Color(0xFF25272D),
    onSurfaceVariant = Color(0xFFB4B6BF),
    surfaceContainerLowest = Color(0xFF0B0C0E),
    surfaceContainerLow = Color(0xFF15171B),
    surfaceContainer = Color(0xFF191B20),
    surfaceContainerHigh = Color(0xFF1F2227),
    surfaceContainerHighest = Color(0xFF272A30),
    outline = Color(0xFF5A5D66),
    outlineVariant = Color(0xFF33363D),
)

/** Softer corners than the Material defaults, on everything from text fields to cards. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

/** Digits of equal width, so numbers line up in lists and do not jitter as they change. */
private fun TextStyle.numeric(weight: FontWeight? = null) =
    copy(fontFeatureSettings = "tnum", fontWeight = weight ?: fontWeight)

private val AppTypography = Typography().run {
    copy(
        displaySmall = displaySmall.numeric(FontWeight.SemiBold),
        headlineMedium = headlineMedium.numeric(FontWeight.SemiBold),
        headlineSmall = headlineSmall.numeric(FontWeight.SemiBold),
        titleLarge = titleLarge.numeric(FontWeight.SemiBold),
        titleMedium = titleMedium.numeric(FontWeight.SemiBold),
        titleSmall = titleSmall.numeric(FontWeight.SemiBold),
        bodyLarge = bodyLarge.numeric(),
        bodyMedium = bodyMedium.numeric(),
        bodySmall = bodySmall.numeric(),
        labelLarge = labelLarge.numeric(),
        labelMedium = labelMedium.numeric(),
        labelSmall = labelSmall.numeric(),
    )
}

/** Dark only, by design. */
@Composable
fun AlchemyTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, shapes = AppShapes, typography = AppTypography, content = content)
}
