package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val ChocolateLightColorScheme = lightColorScheme(
    primary = ChocolatePrimaryLight,
    onPrimary = ChocolateOnPrimaryLight,
    primaryContainer = ChocolatePrimaryContainerLight,
    onPrimaryContainer = ChocolateOnPrimaryContainerLight,
    secondary = ChocolateSecondaryLight,
    onSecondary = ChocolateOnSecondaryLight,
    secondaryContainer = ChocolateSecondaryContainerLight,
    onSecondaryContainer = ChocolateOnSecondaryContainerLight,
    tertiary = ChocolateTertiaryLight,
    onTertiary = ChocolateOnTertiaryLight,
    tertiaryContainer = ChocolateTertiaryContainerLight,
    onTertiaryContainer = ChocolateOnTertiaryContainerLight,
    error = ChocolateErrorLight,
    onError = ChocolateOnErrorLight,
    errorContainer = ChocolateErrorContainerLight,
    onErrorContainer = ChocolateOnErrorContainerLight,
    background = ChocolateBackgroundLight,
    onBackground = ChocolateOnBackgroundLight,
    surface = ChocolateSurfaceLight,
    onSurface = ChocolateOnSurfaceLight,
    surfaceVariant = ChocolateSurfaceVariantLight,
    onSurfaceVariant = ChocolateOnSurfaceVariantLight,
    surfaceContainerLowest = ChocolateSurfaceContainerLowestLight,
    surfaceContainerLow = ChocolateSurfaceContainerLowLight,
    surfaceContainer = ChocolateSurfaceContainerLight,
    surfaceContainerHigh = ChocolateSurfaceContainerHighLight,
    surfaceContainerHighest = ChocolateSurfaceContainerHighestLight,
    outline = ChocolateOutlineLight,
    outlineVariant = ChocolateOutlineVariantLight,
    inverseSurface = ChocolateInverseSurfaceLight,
    inverseOnSurface = ChocolateInverseOnSurfaceLight,
    inversePrimary = ChocolateInversePrimaryLight
)

private val ChocolateDarkColorScheme = darkColorScheme(
    primary = ChocolatePrimaryDark,
    onPrimary = ChocolateOnPrimaryDark,
    primaryContainer = ChocolatePrimaryContainerDark,
    onPrimaryContainer = ChocolateOnPrimaryContainerDark,
    secondary = ChocolateSecondaryDark,
    onSecondary = ChocolateOnSecondaryDark,
    secondaryContainer = ChocolateSecondaryContainerDark,
    onSecondaryContainer = ChocolateOnSecondaryContainerDark,
    tertiary = ChocolateTertiaryDark,
    onTertiary = ChocolateOnTertiaryDark,
    tertiaryContainer = ChocolateTertiaryContainerDark,
    onTertiaryContainer = ChocolateOnTertiaryContainerDark,
    error = ChocolateErrorDark,
    onError = ChocolateOnErrorDark,
    errorContainer = ChocolateErrorContainerDark,
    onErrorContainer = ChocolateOnErrorContainerDark,
    background = ChocolateBackgroundDark,
    onBackground = ChocolateOnBackgroundDark,
    surface = ChocolateSurfaceDark,
    onSurface = ChocolateOnSurfaceDark,
    surfaceVariant = ChocolateSurfaceVariantDark,
    onSurfaceVariant = ChocolateOnSurfaceVariantDark,
    surfaceContainerLowest = ChocolateSurfaceContainerLowestDark,
    surfaceContainerLow = ChocolateSurfaceContainerLowDark,
    surfaceContainer = ChocolateSurfaceContainerDark,
    surfaceContainerHigh = ChocolateSurfaceContainerHighDark,
    surfaceContainerHighest = ChocolateSurfaceContainerHighestDark,
    outline = ChocolateOutlineDark,
    outlineVariant = ChocolateOutlineVariantDark,
    inverseSurface = ChocolateInverseSurfaceDark,
    inverseOnSurface = ChocolateInverseOnSurfaceDark,
    inversePrimary = ChocolateInversePrimaryDark
)

private val OceanLightColorScheme = lightColorScheme(
    primary = Color(0xFF1D5B8A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E4FF),
    onPrimaryContainer = Color(0xFF001C37),
    secondary = Color(0xFF4F6072),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD3E4F9),
    onSecondaryContainer = Color(0xFF0B1D2C),
    tertiary = Color(0xFF3E6373),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC2E8FB),
    onTertiaryContainer = Color(0xFF001F29),
    error = ChocolateErrorLight,
    onError = ChocolateOnErrorLight,
    errorContainer = ChocolateErrorContainerLight,
    onErrorContainer = ChocolateOnErrorContainerLight,
    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF181C20),
    surface = Color(0xFFF7F9FC),
    onSurface = Color(0xFF181C20),
    surfaceVariant = Color(0xFFDFE3EB),
    onSurfaceVariant = Color(0xFF43474E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F4F9),
    surfaceContainer = Color(0xFFEBEFF5),
    surfaceContainerHigh = Color(0xFFE5E9F0),
    surfaceContainerHighest = Color(0xFFDFE4EC),
    outline = Color(0xFF73777F),
    outlineVariant = Color(0xFFC3C7CF),
    inverseSurface = Color(0xFF2D3135),
    inverseOnSurface = Color(0xFFEEF1F6),
    inversePrimary = Color(0xFF9CCBFF)
)

private val OceanDarkColorScheme = darkColorScheme(
    primary = Color(0xFF9CCBFF),
    onPrimary = Color(0xFF003258),
    primaryContainer = Color(0xFF004877),
    onPrimaryContainer = Color(0xFFD3E4FF),
    secondary = Color(0xFFB7C8DD),
    onSecondary = Color(0xFF223242),
    secondaryContainer = Color(0xFF38485A),
    onSecondaryContainer = Color(0xFFD3E4F9),
    tertiary = Color(0xFFA6CCDF),
    onTertiary = Color(0xFF0A3544),
    tertiaryContainer = Color(0xFF254B5B),
    onTertiaryContainer = Color(0xFFC2E8FB),
    error = ChocolateErrorDark,
    onError = ChocolateOnErrorDark,
    errorContainer = ChocolateErrorContainerDark,
    onErrorContainer = ChocolateOnErrorContainerDark,
    background = Color(0xFF0F1419),
    onBackground = Color(0xFFE1E6EC),
    surface = Color(0xFF0F1419),
    onSurface = Color(0xFFE1E6EC),
    surfaceVariant = Color(0xFF242C34),
    onSurfaceVariant = Color(0xFFB8C1CC),
    surfaceContainerLowest = Color(0xFF0A0E12),
    surfaceContainerLow = Color(0xFF161C22),
    surfaceContainer = Color(0xFF1C232A),
    surfaceContainerHigh = Color(0xFF242D36),
    surfaceContainerHighest = Color(0xFF2E3843),
    outline = Color(0xFF88929E),
    outlineVariant = Color(0xFF3B4550),
    inverseSurface = Color(0xFFE1E6EC),
    inverseOnSurface = Color(0xFF2B3137),
    inversePrimary = Color(0xFF1D5B8A)
)

private val ForestLightColorScheme = lightColorScheme(
    primary = Color(0xFF2B6A4A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB4F1CB),
    onPrimaryContainer = Color(0xFF002112),
    secondary = Color(0xFF4E6356),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD0E8D7),
    onSecondaryContainer = Color(0xFF0B1F15),
    tertiary = Color(0xFF3D6472),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC1E9FA),
    onTertiaryContainer = Color(0xFF001F29),
    error = ChocolateErrorLight,
    onError = ChocolateOnErrorLight,
    errorContainer = ChocolateErrorContainerLight,
    onErrorContainer = ChocolateOnErrorContainerLight,
    background = Color(0xFFF6FAF6),
    onBackground = Color(0xFF171D19),
    surface = Color(0xFFF6FAF6),
    onSurface = Color(0xFF171D19),
    surfaceVariant = Color(0xFFDCE5DD),
    onSurfaceVariant = Color(0xFF414942),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F5F0),
    surfaceContainer = Color(0xFFEAEFEA),
    surfaceContainerHigh = Color(0xFFE4EAE4),
    surfaceContainerHighest = Color(0xFFDEE4DF),
    outline = Color(0xFF717972),
    outlineVariant = Color(0xFFC0C9C1),
    inverseSurface = Color(0xFF2C322E),
    inverseOnSurface = Color(0xFFEDF2ED),
    inversePrimary = Color(0xFF93D6B0)
)

private val ForestDarkColorScheme = darkColorScheme(
    primary = Color(0xFF93D6B0),
    onPrimary = Color(0xFF003921),
    primaryContainer = Color(0xFF0F5134),
    onPrimaryContainer = Color(0xFFB4F1CB),
    secondary = Color(0xFFB4CCBC),
    onSecondary = Color(0xFF203529),
    secondaryContainer = Color(0xFF374B3F),
    onSecondaryContainer = Color(0xFFD0E8D7),
    tertiary = Color(0xFFA5CDDD),
    onTertiary = Color(0xFF073542),
    tertiaryContainer = Color(0xFF244C5A),
    onTertiaryContainer = Color(0xFFC1E9FA),
    error = ChocolateErrorDark,
    onError = ChocolateOnErrorDark,
    errorContainer = ChocolateErrorContainerDark,
    onErrorContainer = ChocolateOnErrorContainerDark,
    background = Color(0xFF0F1511),
    onBackground = Color(0xFFE0E7E1),
    surface = Color(0xFF0F1511),
    onSurface = Color(0xFFE0E7E1),
    surfaceVariant = Color(0xFF252E28),
    onSurfaceVariant = Color(0xFFB9C4BC),
    surfaceContainerLowest = Color(0xFF0A0F0C),
    surfaceContainerLow = Color(0xFF161D19),
    surfaceContainer = Color(0xFF1C241F),
    surfaceContainerHigh = Color(0xFF252F29),
    surfaceContainerHighest = Color(0xFF2F3A33),
    outline = Color(0xFF88938B),
    outlineVariant = Color(0xFF3B473F),
    inverseSurface = Color(0xFFE0E7E1),
    inverseOnSurface = Color(0xFF2B322D),
    inversePrimary = Color(0xFF2B6A4A)
)

private val AmethystLightColorScheme = lightColorScheme(
    primary = Color(0xFF6750A4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF21005D),
    secondary = Color(0xFF625B71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8DEF8),
    onSecondaryContainer = Color(0xFF1D192B),
    tertiary = Color(0xFF7D5260),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD8E4),
    onTertiaryContainer = Color(0xFF31111D),
    error = ChocolateErrorLight,
    onError = ChocolateOnErrorLight,
    errorContainer = ChocolateErrorContainerLight,
    onErrorContainer = ChocolateOnErrorContainerLight,
    background = Color(0xFFFAF8FF),
    onBackground = Color(0xFF1C1B20),
    surface = Color(0xFFFAF8FF),
    onSurface = Color(0xFF1C1B20),
    surfaceVariant = Color(0xFFE7E0EC),
    onSurfaceVariant = Color(0xFF49454F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F1FA),
    surfaceContainer = Color(0xFFEEEBF5),
    surfaceContainerHigh = Color(0xFFE8E4F0),
    surfaceContainerHighest = Color(0xFFE2DFEA),
    outline = Color(0xFF79747E),
    outlineVariant = Color(0xFFCAC4D0),
    inverseSurface = Color(0xFF313036),
    inverseOnSurface = Color(0xFFF3EFFA),
    inversePrimary = Color(0xFFD0BCFF)
)

private val AmethystDarkColorScheme = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC),
    onSecondary = Color(0xFF332D41),
    secondaryContainer = Color(0xFF4A4458),
    onSecondaryContainer = Color(0xFFE8DEF8),
    tertiary = Color(0xFFEFB8C8),
    onTertiary = Color(0xFF492532),
    tertiaryContainer = Color(0xFF633B48),
    onTertiaryContainer = Color(0xFFFFD8E4),
    error = ChocolateErrorDark,
    onError = ChocolateOnErrorDark,
    errorContainer = ChocolateErrorContainerDark,
    onErrorContainer = ChocolateOnErrorContainerDark,
    background = Color(0xFF141218),
    onBackground = Color(0xFFE6E1EC),
    surface = Color(0xFF141218),
    onSurface = Color(0xFFE6E1EC),
    surfaceVariant = Color(0xFF2B2733),
    onSurfaceVariant = Color(0xFFC5BDD0),
    surfaceContainerLowest = Color(0xFF0E0D12),
    surfaceContainerLow = Color(0xFF1B1922),
    surfaceContainer = Color(0xFF221F2A),
    surfaceContainerHigh = Color(0xFF2B2835),
    surfaceContainerHighest = Color(0xFF363240),
    outline = Color(0xFF938B9E),
    outlineVariant = Color(0xFF484252),
    inverseSurface = Color(0xFFE6E1EC),
    inverseOnSurface = Color(0xFF302E36),
    inversePrimary = Color(0xFF6750A4)
)

private val SunsetLightColorScheme = lightColorScheme(
    primary = Color(0xFF9C4234),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDAD4),
    onPrimaryContainer = Color(0xFF3F0500),
    secondary = Color(0xFF775651),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDAD4),
    onSecondaryContainer = Color(0xFF2C1512),
    tertiary = Color(0xFF715C2E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFEDFA6),
    onTertiaryContainer = Color(0xFF261900),
    error = ChocolateErrorLight,
    onError = ChocolateOnErrorLight,
    errorContainer = ChocolateErrorContainerLight,
    onErrorContainer = ChocolateOnErrorContainerLight,
    background = Color(0xFFFFF8F6),
    onBackground = Color(0xFF231918),
    surface = Color(0xFFFFF8F6),
    onSurface = Color(0xFF231918),
    surfaceVariant = Color(0xFFF5DDD9),
    onSurfaceVariant = Color(0xFF534341),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFDF1EE),
    surfaceContainer = Color(0xFFF7EBE8),
    surfaceContainerHigh = Color(0xFFF1E5E2),
    surfaceContainerHighest = Color(0xFFEBDEDB),
    outline = Color(0xFF857370),
    outlineVariant = Color(0xFFD8C2BE),
    inverseSurface = Color(0xFF392E2C),
    inverseOnSurface = Color(0xFFFFEDEA),
    inversePrimary = Color(0xFFFFB4A8)
)

private val SunsetDarkColorScheme = darkColorScheme(
    primary = Color(0xFFFFB4A8),
    onPrimary = Color(0xFF5F150B),
    primaryContainer = Color(0xFF7D2B1F),
    onPrimaryContainer = Color(0xFFFFDAD4),
    secondary = Color(0xFFE7BDB6),
    onSecondary = Color(0xFF442925),
    secondaryContainer = Color(0xFF5D3F3B),
    onSecondaryContainer = Color(0xFFFFDAD4),
    tertiary = Color(0xFFE0C38C),
    onTertiary = Color(0xFF3F2E04),
    tertiaryContainer = Color(0xFF574419),
    onTertiaryContainer = Color(0xFFFEDFA6),
    error = ChocolateErrorDark,
    onError = ChocolateOnErrorDark,
    errorContainer = ChocolateErrorContainerDark,
    onErrorContainer = ChocolateOnErrorContainerDark,
    background = Color(0xFF181110),
    onBackground = Color(0xFFF1E0DD),
    surface = Color(0xFF181110),
    onSurface = Color(0xFFF1E0DD),
    surfaceVariant = Color(0xFF332624),
    onSurfaceVariant = Color(0xFFD1BDB9),
    surfaceContainerLowest = Color(0xFF120C0B),
    surfaceContainerLow = Color(0xFF201817),
    surfaceContainer = Color(0xFF271E1D),
    surfaceContainerHigh = Color(0xFF322826),
    surfaceContainerHighest = Color(0xFF3D3230),
    outline = Color(0xFF9B8784),
    outlineVariant = Color(0xFF503F3D),
    inverseSurface = Color(0xFFF1E0DD),
    inverseOnSurface = Color(0xFF362D2B),
    inversePrimary = Color(0xFF9C4234)
)

private val MonochromeLightColorScheme = lightColorScheme(
    primary = Color(0xFF3E434A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE1E5EB),
    onPrimaryContainer = Color(0xFF14181C),
    secondary = Color(0xFF575D66),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5E8EE),
    onSecondaryContainer = Color(0xFF1B1F24),
    tertiary = Color(0xFF636870),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEAECEF),
    onTertiaryContainer = Color(0xFF1E2126),
    error = ChocolateErrorLight,
    onError = ChocolateOnErrorLight,
    errorContainer = ChocolateErrorContainerLight,
    onErrorContainer = ChocolateOnErrorContainerLight,
    background = Color(0xFFF8F9FA),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFF8F9FA),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFE4E6EA),
    onSurfaceVariant = Color(0xFF484C52),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F4F6),
    surfaceContainer = Color(0xFFECEEF1),
    surfaceContainerHigh = Color(0xFFE6E8EC),
    surfaceContainerHighest = Color(0xFFE0E3E8),
    outline = Color(0xFF767B82),
    outlineVariant = Color(0xFFC7CCD2),
    inverseSurface = Color(0xFF2F3134),
    inverseOnSurface = Color(0xFFF0F2F5),
    inversePrimary = Color(0xFFC8CDD4)
)

private val MonochromeDarkColorScheme = darkColorScheme(
    primary = Color(0xFFC8CDD4),
    onPrimary = Color(0xFF1D2126),
    primaryContainer = Color(0xFF444A52),
    onPrimaryContainer = Color(0xFFECEFF3),
    secondary = Color(0xFFB8BDC5),
    onSecondary = Color(0xFF272B30),
    secondaryContainer = Color(0xFF3C4148),
    onSecondaryContainer = Color(0xFFE4E7EC),
    tertiary = Color(0xFFAEB3BB),
    onTertiary = Color(0xFF2A2E33),
    tertiaryContainer = Color(0xFF40454C),
    onTertiaryContainer = Color(0xFFE4E7EC),
    error = ChocolateErrorDark,
    onError = ChocolateOnErrorDark,
    errorContainer = ChocolateErrorContainerDark,
    onErrorContainer = ChocolateOnErrorContainerDark,
    background = Color(0xFF111214),
    onBackground = Color(0xFFE6E8EC),
    surface = Color(0xFF111214),
    onSurface = Color(0xFFE6E8EC),
    surfaceVariant = Color(0xFF26292E),
    onSurfaceVariant = Color(0xFFB9BEC6),
    surfaceContainerLowest = Color(0xFF0B0C0E),
    surfaceContainerLow = Color(0xFF181A1D),
    surfaceContainer = Color(0xFF1F2226),
    surfaceContainerHigh = Color(0xFF282C31),
    surfaceContainerHighest = Color(0xFF33373D),
    outline = Color(0xFF8A9099),
    outlineVariant = Color(0xFF40454C),
    inverseSurface = Color(0xFFE6E8EC),
    inverseOnSurface = Color(0xFF2C2F33),
    inversePrimary = Color(0xFF3E434A)
)

private fun customColorSchemeFor(accentScheme: AccentColorScheme, darkTheme: Boolean): ColorScheme {
    return when (accentScheme) {
        AccentColorScheme.CHOCOLATE -> if (darkTheme) ChocolateDarkColorScheme else ChocolateLightColorScheme
        AccentColorScheme.OCEAN -> if (darkTheme) OceanDarkColorScheme else OceanLightColorScheme
        AccentColorScheme.FOREST -> if (darkTheme) ForestDarkColorScheme else ForestLightColorScheme
        AccentColorScheme.AMETHYST -> if (darkTheme) AmethystDarkColorScheme else AmethystLightColorScheme
        AccentColorScheme.SUNSET -> if (darkTheme) SunsetDarkColorScheme else SunsetLightColorScheme
        AccentColorScheme.MONOCHROME -> if (darkTheme) MonochromeDarkColorScheme else MonochromeLightColorScheme
    }
}

val CrossBoardShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }

object CrossBoardTheme {
    val extendedColors: ExtendedColors
        @Composable
        get() = LocalExtendedColors.current
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    accentScheme: AccentColorScheme = AccentColorScheme.CHOCOLATE,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    // Read LocalConfiguration so wallpaper/system palette updates recompose dynamic colors immediately
    val uiMode = LocalConfiguration.current.uiMode
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            // Re-evaluate against live system Monet resources when uiMode/config changes
            @Suppress("UNUSED_EXPRESSION")
            uiMode
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> customColorSchemeFor(accentScheme, darkTheme)
    }

    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = CrossBoardShapes,
            content = content
        )
    }
}
