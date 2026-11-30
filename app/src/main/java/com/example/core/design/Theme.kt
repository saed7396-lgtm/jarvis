package com.example.core.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class HudThemeMode(val displayName: String) {
    ARC_CYAN("Arc Cyan HUD"),
    STARK_GOLD("Stark Gold HUD"),
    COBALT_TACTICAL("Cobalt Tactical HUD")
}

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun JarvisTheme(
    themeMode: HudThemeMode = HudThemeMode.ARC_CYAN,
    content: @Composable () -> Unit
) {
    val colorScheme = when (themeMode) {
        HudThemeMode.ARC_CYAN -> darkColorScheme(
            primary = CyanPrimary,
            onPrimary = HudObsidian,
            primaryContainer = CyanContainer,
            onPrimaryContainer = HudTextPrimary,
            secondary = CyanSecondary,
            onSecondary = HudObsidian,
            secondaryContainer = HudPanelElevated,
            onSecondaryContainer = HudTextPrimary,
            tertiary = CyanTertiary,
            background = HudObsidian,
            onBackground = HudTextPrimary,
            surface = HudDeepSpace,
            onSurface = HudTextPrimary,
            surfaceVariant = HudPanelSurface,
            onSurfaceVariant = HudTextSecondary,
            outline = HudDivider,
            error = HudCrimsonError,
            onError = Color.White
        )

        HudThemeMode.STARK_GOLD -> darkColorScheme(
            primary = StarkGoldPrimary,
            onPrimary = HudObsidian,
            primaryContainer = StarkGoldContainer,
            onPrimaryContainer = HudTextPrimary,
            secondary = StarkGoldSecondary,
            onSecondary = HudObsidian,
            secondaryContainer = HudPanelElevated,
            onSecondaryContainer = HudTextPrimary,
            tertiary = StarkGoldTertiary,
            background = HudObsidian,
            onBackground = HudTextPrimary,
            surface = HudDeepSpace,
            onSurface = HudTextPrimary,
            surfaceVariant = HudPanelSurface,
            onSurfaceVariant = HudTextSecondary,
            outline = Color(0xFF5A3D12),
            error = HudCrimsonError,
            onError = Color.White
        )

        HudThemeMode.COBALT_TACTICAL -> darkColorScheme(
            primary = CobaltPrimary,
            onPrimary = Color.White,
            primaryContainer = CobaltContainer,
            onPrimaryContainer = HudTextPrimary,
            secondary = CobaltSecondary,
            onSecondary = HudObsidian,
            secondaryContainer = HudPanelElevated,
            onSecondaryContainer = HudTextPrimary,
            tertiary = CobaltTertiary,
            background = HudObsidian,
            onBackground = HudTextPrimary,
            surface = HudDeepSpace,
            onSurface = HudTextPrimary,
            surfaceVariant = HudPanelSurface,
            onSurfaceVariant = HudTextSecondary,
            outline = HudDivider,
            error = HudCrimsonError,
            onError = Color.White
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = JarvisTypography,
        shapes = JarvisShapes,
        content = content
    )
}
