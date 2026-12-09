package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val SururuLightScheme = lightColorScheme(
    primary = LagoonPrimaryLight,
    onPrimary = LagoonOnPrimaryLight,
    primaryContainer = LagoonPrimaryContainerLight,
    onPrimaryContainer = LagoonOnPrimaryContainerLight,
    secondary = LagoonSecondaryLight,
    onSecondary = LagoonOnSecondaryLight,
    secondaryContainer = LagoonSecondaryContainerLight,
    onSecondaryContainer = LagoonOnSecondaryContainerLight,
    tertiary = AmberTertiaryLight,
    onTertiary = AmberOnTertiaryLight,
    tertiaryContainer = AmberTertiaryContainerLight,
    onTertiaryContainer = AmberOnTertiaryContainerLight,
    background = SurfaceLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceContainerLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    outline = OutlineLight,
    outlineVariant = OutlineLight.copy(alpha = 0.6f)
)

private val SururuDarkScheme = darkColorScheme(
    primary = LagoonPrimaryDark,
    onPrimary = LagoonOnPrimaryDark,
    primaryContainer = LagoonPrimaryContainerDark,
    onPrimaryContainer = LagoonOnPrimaryContainerDark,
    secondary = LagoonSecondaryDark,
    onSecondary = LagoonOnSecondaryDark,
    secondaryContainer = LagoonSecondaryContainerDark,
    onSecondaryContainer = LagoonOnSecondaryContainerDark,
    tertiary = AmberTertiaryDark,
    onTertiary = AmberOnTertiaryDark,
    tertiaryContainer = AmberTertiaryContainerDark,
    onTertiaryContainer = AmberOnTertiaryContainerDark,
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceContainerDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    outline = OutlineDark,
    outlineVariant = OutlineDark.copy(alpha = 0.6f)
)

val SururuShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SururuTheme(
    themeMode: String = "auto",
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "claro" -> false
        "escuro" -> true
        else -> isSystemInDarkTheme()
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> SururuDarkScheme
        else -> SururuLightScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SururuTypography,
        shapes = SururuShapes,
        content = content
    )
}
