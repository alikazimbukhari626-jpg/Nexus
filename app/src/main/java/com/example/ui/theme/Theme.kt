package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.data.model.ThemePreference

private val NexusDarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = DeepSpaceBlack,
    primaryContainer = DeepNavyElevated,
    onPrimaryContainer = ElectricCyan,
    secondary = ElectricCyan,
    onSecondary = DeepSpaceBlack,
    secondaryContainer = DeepNavyContainer,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = CobaltAccent,
    onTertiary = TextPrimaryDark,
    background = DeepSpaceBlack,
    onBackground = TextPrimaryDark,
    surface = DeepNavySurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = DeepNavyContainer,
    onSurfaceVariant = TextSecondaryDark,
    outline = SpaceBorderDark,
    error = AlertCrimson,
    onError = TextPrimaryDark,
)

private val NexusLightColorScheme = lightColorScheme(
    primary = DeepCobaltPrimary,
    onPrimary = PureWhiteCard,
    primaryContainer = SkyContainer,
    onPrimaryContainer = DeepCobaltPrimary,
    secondary = CrispCyanSecondary,
    onSecondary = PureWhiteCard,
    secondaryContainer = SkyContainer,
    onSecondaryContainer = TextPrimaryLight,
    tertiary = CobaltAccent,
    onTertiary = PureWhiteCard,
    background = IceSurface,
    onBackground = TextPrimaryLight,
    surface = PureWhiteCard,
    onSurface = TextPrimaryLight,
    surfaceVariant = SkyContainer,
    onSurfaceVariant = TextSecondaryLight,
    outline = SpaceBorderLight,
    error = AlertCrimson,
    onError = PureWhiteCard,
)

val NexusShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun NexusMapsTheme(
    themePreference: ThemePreference = ThemePreference.DARK,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themePreference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) NexusDarkColorScheme else NexusLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NexusTypography,
        shapes = NexusShapes,
        content = content,
    )
}
