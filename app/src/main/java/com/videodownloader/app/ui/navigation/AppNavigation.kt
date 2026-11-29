package com.videodownloader.app.ui.navigation

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.videodownloader.app.VideoDownloaderApp
import com.videodownloader.app.model.DownloadStatus
import com.videodownloader.app.ui.screens.browser.BrowserScreen
import com.videodownloader.app.ui.screens.direct.DirectDownloadScreen
import com.videodownloader.app.ui.screens.downloads.DownloadsScreen
import com.videodownloader.app.ui.screens.player.VideoPlayerScreen
import com.videodownloader.app.ui.theme.SurfaceDark1
import com.videodownloader.app.ui.theme.SurfaceDark3
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

@Composable
fun AppNavigation(
    initialSharedUrl: String? = null
) {
    val context = LocalContext.current
    val app = context.applicationContext as VideoDownloaderApp
    val downloadDao = app.database.downloadDao()
    val downloads by downloadDao.getAllDownloads().collectAsState(initial = emptyList())
    val activeCount = remember(downloads) {
        downloads.count { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PENDING }
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val bottomNavItems = listOf(
        Screen.Browser,
        Screen.Direct,
        Screen.Downloads
    )

    val showBottomBar = currentRoute?.startsWith("player") != true

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                ) {
                    bottomNavItems.forEach { screen ->
                        val isSelected = currentRoute == screen.route
                        NavigationBarItem(
                            icon = {
                                if (screen == Screen.Downloads && activeCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ) {
                                                Text(
                                                    text = activeCount.toString(),
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 10.sp
                                                )
                                            }
                                        }
                                    ) {
                                        screen.icon?.let {
                                            Icon(it, contentDescription = screen.title)
                                        }
                                    }
                                } else {
                                    screen.icon?.let {
                                        Icon(it, contentDescription = screen.title)
                                    }
                                }
                            },
                            label = {
                                Text(
                                    text = screen.title,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.sp
                                )
                            },
                            selected = isSelected,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            ),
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
        var browserInitialUrl by remember { mutableStateOf<String?>(null) }

        NavHost(
            navController = navController,
            startDestination = if (!initialSharedUrl.isNullOrBlank()) Screen.Direct.route else Screen.Browser.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Browser.route) {
                BrowserScreen(
                    initialSearchUrl = browserInitialUrl,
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
                    },
                    onNavigateToBrowser = { targetUrl ->
                        browserInitialUrl = targetUrl
                        navController.navigate(Screen.Browser.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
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
