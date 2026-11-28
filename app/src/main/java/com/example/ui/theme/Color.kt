package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class AccentColorScheme(
    val key: String,
    val label: String,
    val previewLight: Color,
    val previewDark: Color,
    val previewContainerLight: Color,
    val previewContainerDark: Color
) {
    CHOCOLATE(
        key = "CHOCOLATE",
        label = "Chocolate",
        previewLight = Color(0xFF6D4433),
        previewDark = Color(0xFFE4BFA9),
        previewContainerLight = Color(0xFFF6DDD2),
        previewContainerDark = Color(0xFF5B3627)
    ),
    OCEAN(
        key = "OCEAN",
        label = "Ocean",
        previewLight = Color(0xFF1D5B8A),
        previewDark = Color(0xFF9CCBFF),
        previewContainerLight = Color(0xFFD3E4FF),
        previewContainerDark = Color(0xFF004877)
    ),
    FOREST(
        key = "FOREST",
        label = "Forest",
        previewLight = Color(0xFF2B6A4A),
        previewDark = Color(0xFF93D6B0),
        previewContainerLight = Color(0xFFB4F1CB),
        previewContainerDark = Color(0xFF0F5134)
    ),
    AMETHYST(
        key = "AMETHYST",
        label = "Amethyst",
        previewLight = Color(0xFF6750A4),
        previewDark = Color(0xFFD0BCFF),
        previewContainerLight = Color(0xFFEADDFF),
        previewContainerDark = Color(0xFF4F378B)
    ),
    SUNSET(
        key = "SUNSET",
        label = "Sunset",
        previewLight = Color(0xFF9C4234),
        previewDark = Color(0xFFFFB4A8),
        previewContainerLight = Color(0xFFFFDAD4),
        previewContainerDark = Color(0xFF7D2B1F)
    ),
    MONOCHROME(
        key = "MONOCHROME",
        label = "Slate",
        previewLight = Color(0xFF3E434A),
        previewDark = Color(0xFFC8CDD4),
        previewContainerLight = Color(0xFFE1E5EB),
        previewContainerDark = Color(0xFF444A52)
    );

    companion object {
        fun fromKey(key: String?): AccentColorScheme {
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: CHOCOLATE
        }
    }
}

// ── Chocolate Brown Default Palette (Light) ──────────────────────────────────
val ChocolatePrimaryLight = Color(0xFF6D4433)
val ChocolateOnPrimaryLight = Color(0xFFFFFFFF)
val ChocolatePrimaryContainerLight = Color(0xFFF6DDD2)
val ChocolateOnPrimaryContainerLight = Color(0xFF29140C)

val ChocolateSecondaryLight = Color(0xFF74584C)
val ChocolateOnSecondaryLight = Color(0xFFFFFFFF)
val ChocolateSecondaryContainerLight = Color(0xFFEEE0D9)
val ChocolateOnSecondaryContainerLight = Color(0xFF2B170E)

val ChocolateTertiaryLight = Color(0xFF6B5D3F)
val ChocolateOnTertiaryLight = Color(0xFFFFFFFF)
val ChocolateTertiaryContainerLight = Color(0xFFF4E1BC)
val ChocolateOnTertiaryContainerLight = Color(0xFF241B05)

val ChocolateErrorLight = Color(0xFFB3261E)
val ChocolateOnErrorLight = Color(0xFFFFFFFF)
val ChocolateErrorContainerLight = Color(0xFFF9DEDC)
val ChocolateOnErrorContainerLight = Color(0xFF410E0B)

val ChocolateBackgroundLight = Color(0xFFFBF8F6)
val ChocolateOnBackgroundLight = Color(0xFF201A17)
val ChocolateSurfaceLight = Color(0xFFFBF8F6)
val ChocolateOnSurfaceLight = Color(0xFF201A17)
val ChocolateSurfaceVariantLight = Color(0xFFECE2DC)
val ChocolateOnSurfaceVariantLight = Color(0xFF53443E)

val ChocolateSurfaceContainerLowestLight = Color(0xFFFFFFFF)
val ChocolateSurfaceContainerLowLight = Color(0xFFF5EFEA)
val ChocolateSurfaceContainerLight = Color(0xFFEFE7E2)
val ChocolateSurfaceContainerHighLight = Color(0xFFE9E0DA)
val ChocolateSurfaceContainerHighestLight = Color(0xFFE2D8D2)

val ChocolateOutlineLight = Color(0xFF85736C)
val ChocolateOutlineVariantLight = Color(0xFFD8C8C0)
val ChocolateInverseSurfaceLight = Color(0xFF352F2C)
val ChocolateInverseOnSurfaceLight = Color(0xFFFAEEE9)
val ChocolateInversePrimaryLight = Color(0xFFE4BFA9)

// ── Chocolate Brown Default Palette (Dark) ───────────────────────────────────
val ChocolatePrimaryDark = Color(0xFFE4BFA9)
val ChocolateOnPrimaryDark = Color(0xFF422114)
val ChocolatePrimaryContainerDark = Color(0xFF5B3627)
val ChocolateOnPrimaryContainerDark = Color(0xFFF9E0D4)

val ChocolateSecondaryDark = Color(0xFFD7C0B5)
val ChocolateOnSecondaryDark = Color(0xFF3C2921)
val ChocolateSecondaryContainerDark = Color(0xFF533F36)
val ChocolateOnSecondaryContainerDark = Color(0xFFF4DDD2)

val ChocolateTertiaryDark = Color(0xFFD7C5A0)
val ChocolateOnTertiaryDark = Color(0xFF3A2F15)
val ChocolateTertiaryContainerDark = Color(0xFF524529)
val ChocolateOnTertiaryContainerDark = Color(0xFFF4E1BC)

val ChocolateErrorDark = Color(0xFFF2B8B5)
val ChocolateOnErrorDark = Color(0xFF601410)
val ChocolateErrorContainerDark = Color(0xFF8C1D18)
val ChocolateOnErrorContainerDark = Color(0xFFF9DEDC)

val ChocolateBackgroundDark = Color(0xFF15110F)
val ChocolateOnBackgroundDark = Color(0xFFEFE6E1)
val ChocolateSurfaceDark = Color(0xFF15110F)
val ChocolateOnSurfaceDark = Color(0xFFEFE6E1)
val ChocolateSurfaceVariantDark = Color(0xFF322925)
val ChocolateOnSurfaceVariantDark = Color(0xFFC8B7AF)

val ChocolateSurfaceContainerLowestDark = Color(0xFF100C0B)
val ChocolateSurfaceContainerLowDark = Color(0xFF1D1715)
val ChocolateSurfaceContainerDark = Color(0xFF231D1A)
val ChocolateSurfaceContainerHighDark = Color(0xFF2D2622)
val ChocolateSurfaceContainerHighestDark = Color(0xFF38302C)

val ChocolateOutlineDark = Color(0xFF938179)
val ChocolateOutlineVariantDark = Color(0xFF4A3D37)
val ChocolateInverseSurfaceDark = Color(0xFFEFE6E1)
val ChocolateInverseOnSurfaceDark = Color(0xFF332D2A)
val ChocolateInversePrimaryDark = Color(0xFF6D4433)

// ── Semantic Extended Colors (Light & Dark) ──────────────────────────────────
@Immutable
data class ExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color
)

val LightExtendedColors = ExtendedColors(
    success = Color(0xFF2D6A4F),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFD8F3E5),
    onSuccessContainer = Color(0xFF0E3825),
    warning = Color(0xFF8C5A1E),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFBE6CC),
    onWarningContainer = Color(0xFF3B2203)
)

val DarkExtendedColors = ExtendedColors(
    success = Color(0xFF8FD4A4),
    onSuccess = Color(0xFF0B3820),
    successContainer = Color(0xFF1E3F2C),
    onSuccessContainer = Color(0xFFC8EED4),
    warning = Color(0xFFE6BE84),
    onWarning = Color(0xFF422B09),
    warningContainer = Color(0xFF4B3314),
    onWarningContainer = Color(0xFFFCE4C4)
)
