package com.videodownloader.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.ui.graphics.vector.ImageVector
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

sealed class Screen(val route: String, val title: String, val icon: ImageVector? = null) {
    object Browser : Screen("browser", "Browser", Icons.Default.Language)
    object Direct : Screen("direct", "Direct URL", Icons.Default.Link)
    object Downloads : Screen("downloads", "Downloads", Icons.Default.Download)

    object Player : Screen("player/{videoUri}/{videoTitle}", "Player") {
        fun createRoute(uri: String, title: String): String {
            val encodedUri = URLEncoder.encode(uri, StandardCharsets.UTF_8.toString())
            val encodedTitle = URLEncoder.encode(title, StandardCharsets.UTF_8.toString())
            return "player/$encodedUri/$encodedTitle"
        }
    }
}
