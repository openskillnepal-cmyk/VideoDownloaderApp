package com.videodownloader.app.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Core Brand Palette
val BrandCyan = Color(0xFF00E5FF)
val BrandCyanDark = Color(0xFF00B0FF)
val BrandPurple = Color(0xFF7C4DFF)
val BrandIndigo = Color(0xFF651FFF)
val BrandEmerald = Color(0xFF00E676)
val BrandAmber = Color(0xFFFFB300)
val BrandRose = Color(0xFFFF3366)

// Dark Theme Surfaces (Deep Slate & Obsidian)
val SurfaceDark0 = Color(0xFF0A0C10) // Background
val SurfaceDark1 = Color(0xFF121620) // Elevated Surface
val SurfaceDark2 = Color(0xFF1A1F2C) // Cards & Modals
val SurfaceDark3 = Color(0xFF242A3B) // High Elevation / Outlines
val SurfaceDark4 = Color(0xFF2E354A) // Border / Divider

// Text & Content Colors
val TextPrimaryDark = Color(0xFFF1F5F9)
val TextSecondaryDark = Color(0xFF94A3B8)
val TextMutedDark = Color(0xFF64748B)

// Gradients
val PrimaryGradient = Brush.horizontalGradient(
    colors = listOf(BrandCyan, BrandPurple)
)

val CardGlowGradient = Brush.linearGradient(
    colors = listOf(BrandPurple.copy(alpha = 0.15f), Color.Transparent)
)

val AccentGradient = Brush.horizontalGradient(
    colors = listOf(BrandPurple, BrandIndigo)
)
