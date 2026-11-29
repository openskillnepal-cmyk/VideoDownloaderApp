package com.videodownloader.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val EnterpriseDarkColorScheme = darkColorScheme(
    primary = BrandCyan,
    onPrimary = Color.Black,
    primaryContainer = BrandCyan.copy(alpha = 0.15f),
    onPrimaryContainer = BrandCyan,
    
    secondary = BrandPurple,
    onSecondary = Color.White,
    secondaryContainer = BrandPurple.copy(alpha = 0.2f),
    onSecondaryContainer = Color(0xFFD1C4E9),
    
    tertiary = BrandEmerald,
    onTertiary = Color.Black,
    tertiaryContainer = BrandEmerald.copy(alpha = 0.15f),
    onTertiaryContainer = BrandEmerald,
    
    background = SurfaceDark0,
    onBackground = TextPrimaryDark,
    
    surface = SurfaceDark1,
    onSurface = TextPrimaryDark,
    surfaceVariant = SurfaceDark2,
    onSurfaceVariant = TextSecondaryDark,
    
    outline = SurfaceDark4,
    outlineVariant = SurfaceDark3,
    
    error = BrandRose,
    onError = Color.White
)

private val EnterpriseLightColorScheme = lightColorScheme(
    primary = Color(0xFF007799),
    onPrimary = Color.White,
    secondary = Color(0xFF5E35B1),
    onSecondary = Color.White,
    background = Color(0xFFF8FAFC),
    surface = Color.White,
    surfaceVariant = Color(0xFFF1F5F9),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569)
)

@Composable
fun VideoDownloaderTheme(
    darkTheme: Boolean = true, // Default to deep enterprise dark mode
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) EnterpriseDarkColorScheme else EnterpriseLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.surface.toArgb()
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
