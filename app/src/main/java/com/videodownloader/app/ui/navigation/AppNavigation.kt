package com.videodownloader.app.ui.navigation

import androidx.compose.animation.*
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.videodownloader.app.ui.screens.browser.BrowserScreen
import com.videodownloader.app.ui.screens.direct.DirectDownloadScreen
import com.videodownloader.app.ui.screens.downloads.DownloadsScreen
import com.videodownloader.app.ui.screens.player.VideoPlayerScreen
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

@Composable
fun AppNavigation(
    initialSharedUrl: String? = null
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val bottomNavItems = listOf(
        Screen.Browser,
        Screen.Direct,
        Screen.Downloads
    )

    // Hide bottom bar on player screen
    val showBottomBar = currentRoute?.startsWith("player") != true

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    bottomNavItems.forEach { screen ->
                        NavigationBarItem(
                            icon = { screen.icon?.let { Icon(it, contentDescription = screen.title) } },
                            label = { Text(screen.title) },
                            selected = currentRoute == screen.route,
                            onClick = {
                                navController.navigate(screen.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = if (!initialSharedUrl.isNullOrBlank()) Screen.Direct.route else Screen.Browser.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Browser.route) {
                BrowserScreen(
                    onPreviewVideo = { url, title ->
                        navController.navigate(Screen.Player.createRoute(url, title))
                    }
                )
            }

            composable(Screen.Direct.route) {
                DirectDownloadScreen(
                    initialUrl = initialSharedUrl ?: "",
                    onNavigateToDownloads = {
                        navController.navigate(Screen.Downloads.route) {
                            popUpTo(Screen.Browser.route)
                        }
                    }
                )
            }

            composable(Screen.Downloads.route) {
                DownloadsScreen(
                    onPlayVideo = { target, title ->
                        navController.navigate(Screen.Player.createRoute(target, title))
                    }
                )
            }

            composable(
                route = Screen.Player.route,
                arguments = listOf(
                    navArgument("videoUri") { type = NavType.StringType },
                    navArgument("videoTitle") { type = NavType.StringType }
                )
            ) { backStackEntry ->
                val rawUri = backStackEntry.arguments?.getString("videoUri") ?: ""
                val rawTitle = backStackEntry.arguments?.getString("videoTitle") ?: "Video"
                val decodedUri = URLDecoder.decode(rawUri, StandardCharsets.UTF_8.toString())
                val decodedTitle = URLDecoder.decode(rawTitle, StandardCharsets.UTF_8.toString())

                VideoPlayerScreen(
                    videoUri = decodedUri,
                    videoTitle = decodedTitle,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
