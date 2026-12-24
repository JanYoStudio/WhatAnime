package pw.janyo.whatanime.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import pw.janyo.whatanime.Configure

const val TabularFiguresFeature = "tnum"
val TextStyle.tabularNumbers: TextStyle get() = copy(fontFeatureSettings = TabularFiguresFeature)

val LightColorScheme = lightColorScheme(
    primary = Color(0xFF00695F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE2F3EC),
    onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF4A635E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD5EAE3),
    onSecondaryContainer = Color(0xFF07201C),
    tertiary = Color(0xFF3E6278),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC2E7FF),
    onTertiaryContainer = Color(0xFF001E2E),
    background = Color(0xFFF8FBF7),
    onBackground = Color(0xFF142523),
    surface = Color(0xFFF8FBF7),
    onSurface = Color(0xFF142523),
    surfaceVariant = Color(0xFFE4EEE9),
    onSurfaceVariant = Color(0xFF4A605B),
    surfaceTint = Color(0xFF00695F),
    outline = Color(0xFF6F847F),
    outlineVariant = Color(0xFFDCE7E2),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F7F4),
    surfaceContainer = Color(0xFFECF3EF),
    surfaceContainerHigh = Color(0xFFE6EFEA),
    surfaceContainerHighest = Color(0xFFDFE9E4),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF293230),
    inverseOnSurface = Color(0xFFEBF3EF),
    inversePrimary = Color(0xFF76D8C5),
    scrim = Color(0xFF000000),
)

val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF76D8C5),
    onPrimary = Color(0xFF07302A),
    primaryContainer = Color(0xFF1E2E2B),
    onPrimaryContainer = Color(0xFFE8F1EF),
    secondary = Color(0xFFB0CCC5),
    onSecondary = Color(0xFF1C3530),
    secondaryContainer = Color(0xFF243B37),
    onSecondaryContainer = Color(0xFFDCEFE9),
    tertiary = Color(0xFFA7CBE3),
    onTertiary = Color(0xFF0A3448),
    tertiaryContainer = Color(0xFF254B60),
    onTertiaryContainer = Color(0xFFC2E7FF),
    background = Color(0xFF111618),
    onBackground = Color(0xFFE8F1EF),
    surface = Color(0xFF111618),
    onSurface = Color(0xFFE8F1EF),
    surfaceVariant = Color(0xFF222C2F),
    onSurfaceVariant = Color(0xFF9EB2AE),
    surfaceTint = Color(0xFF76D8C5),
    outline = Color(0xFF6E817D),
    outlineVariant = Color(0xFF242E31),
    surfaceContainerLowest = Color(0xFF0C1012),
    surfaceContainerLow = Color(0xFF171E21),
    surfaceContainer = Color(0xFF1B2326),
    surfaceContainerHigh = Color(0xFF212B2E),
    surfaceContainerHighest = Color(0xFF293538),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE0E9E7),
    inverseOnSurface = Color(0xFF252E30),
    inversePrimary = Color(0xFF00695F),
    scrim = Color(0xFF000000),
)

private val appShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val appTypography = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun appBarColors() = TopAppBarDefaults.topAppBarColors(
    containerColor = MaterialTheme.colorScheme.surface,
    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
)

@Composable
expect fun getColorScheme(): ColorScheme

@Composable
fun WhatAnimeTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        typography = appTypography,
        shapes = appShapes,
        colorScheme = getColorScheme(),
        content = content,
    )
}

object Theme {
    val nightMode = MutableStateFlow(Configure.nightMode)
}
