package com.videodownloader.app.ui.screens.direct

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.videodownloader.app.VideoDownloaderApp
import com.videodownloader.app.ui.theme.*
import kotlinx.coroutines.launch

data class SampleVideo(val title: String, val url: String, val sizeInfo: String, val format: String)

val SAMPLE_VIDEOS = listOf(
    SampleVideo(
        "Big Buck Bunny (1080p)",
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
        "158 MB",
        "MP4"
    ),
    SampleVideo(
        "Elephants Dream",
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
        "140 MB",
        "MP4"
    ),
    SampleVideo(
        "For Bigger Blazes",
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
        "15 MB",
        "MP4"
    ),
    SampleVideo(
        "Tears of Steel (Sci-Fi)",
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
        "168 MB",
        "MP4"
    )
)

@Composable
fun DirectDownloadScreen(
    initialUrl: String = "",
    onNavigateToDownloads: () -> Unit = {},
    onNavigateToBrowser: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as VideoDownloaderApp
    val downloadManager = app.downloadManager
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var urlInput by remember { mutableStateOf(initialUrl) }
    var filenameInput by remember { mutableStateOf("") }
    var isDownloading by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var unresolvedWebUrl by remember { mutableStateOf<String?>(null) }
    var unresolvedWebReason by remember { mutableStateOf<String?>(null) }

    // Check clipboard on launch
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = clipboard.primaryClip
            if (clip != null && clip.itemCount > 0) {
                val text = clip.getItemAt(0).text?.toString()?.trim() ?: ""
                if (text.startsWith("http://") || text.startsWith("https://")) {
                    clipboardUrl = text
                }
            }
        } catch (_: Exception) {}
    }

    LaunchedEffect(initialUrl) {
        if (initialUrl.isNotBlank()) {
            urlInput = initialUrl
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(BrandCyan.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, tint = BrandCyan, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Direct Video Downloader",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Download direct video streams (.mp4, .webm, .mkv, .mov)",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Clipboard Detection Banner
            if (!clipboardUrl.isNullOrBlank() && urlInput != clipboardUrl) {
                item {
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BrandPurple.copy(alpha = 0.15f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = null, tint = BrandPurple, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text("URL in clipboard detected", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text(clipboardUrl ?: "", maxLines = 1, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }

                                TextButton(
                                    onClick = {
                                        urlInput = clipboardUrl ?: ""
                                        clipboardUrl = null
                                    }
                                ) {
                                    Text("Paste", fontWeight = FontWeight.Bold, color = BrandCyan)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        // URL Input
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            label = { Text("Video URL") },
                            placeholder = { Text("https://example.com/video.mp4") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            leadingIcon = {
                                Icon(Icons.Default.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            trailingIcon = {
                                Row {
                                    if (urlInput.isNotBlank()) {
                                        IconButton(onClick = { urlInput = "" }) {
                                            Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    IconButton(onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        val clip = clipboard.primaryClip
                                        if (clip != null && clip.itemCount > 0) {
                                            urlInput = clip.getItemAt(0).text.toString().trim()
                                        }
                                    }) {
                                        Icon(Icons.Default.ContentPaste, contentDescription = "Paste", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // Custom Filename Input
                        OutlinedTextField(
                            value = filenameInput,
                            onValueChange = { filenameInput = it },
                            label = { Text("Custom File Name (Optional)") },
                            placeholder = { Text("My_Downloaded_Video") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            leadingIcon = {
                                Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // Path & Scoped Storage Info Badge
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.Folder, contentDescription = null, tint = BrandEmerald, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Destination: Movies/VideoDownloader/",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // Resolution / Webpage Prompt Card
                        if (!unresolvedWebUrl.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = BrandPurple.copy(alpha = 0.15f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Language, contentDescription = null, tint = BrandCyan, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            "Webpage Detected",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        unresolvedWebReason ?: "This link is a webpage. Dynamic video players (YouTube, TikTok, Facebook) require in-browser playback to authorize the video stream.",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Button(
                                        onClick = {
                                            val target = unresolvedWebUrl ?: ""
                                            unresolvedWebUrl = null
                                            unresolvedWebReason = null
                                            onNavigateToBrowser(target)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Open in Browser to Play & Download", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        // Download Action Button
                        Button(
                            onClick = {
                                if (urlInput.isNotBlank()) {
                                    isDownloading = true
                                    unresolvedWebUrl = null
                                    unresolvedWebReason = null
                                    statusText = "Analyzing & extracting video..."

                                    scope.launch {
                                        try {
                                            val cleanInput = urlInput.trim()
                                            val isDirect = com.videodownloader.app.data.sniffer.VideoUrlResolver.isDirectMediaUrl(cleanInput)
                                            
                                            if (isDirect) {
                                                val title = if (filenameInput.isNotBlank()) {
                                                    filenameInput
                                                } else {
                                                    cleanInput.substringBefore("?").substringAfterLast("/").ifBlank { "video_${System.currentTimeMillis() % 10000}" }
                                                }
                                                downloadManager.startDownload(cleanInput, title)
                                                snackbarHostState.showSnackbar("Download started! Check My Downloads.")
                                                urlInput = ""
                                                filenameInput = ""
                                                onNavigateToDownloads()
                                            } else {
                                                statusText = "Resolving video stream..."
                                                val resolved = com.videodownloader.app.data.sniffer.VideoUrlResolver.resolveVideo(cleanInput)
                                                if (resolved.success && resolved.videoUrl.isNotBlank()) {
                                                    val title = if (filenameInput.isNotBlank()) filenameInput else resolved.title
                                                    downloadManager.startDownload(resolved.videoUrl, title, resolved.mimeType)
                                                    snackbarHostState.showSnackbar("Extracted ${resolved.quality} stream! Downloading...")
                                                    urlInput = ""
                                                    filenameInput = ""
                                                    onNavigateToDownloads()
                                                } else {
                                                    unresolvedWebUrl = cleanInput
                                                    unresolvedWebReason = resolved.errorMessage
                                                }
                                            }
                                        } catch (e: Exception) {
                                            snackbarHostState.showSnackbar("Resolution error: ${e.localizedMessage}")
                                        } finally {
                                            isDownloading = false
                                            statusText = null
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            enabled = urlInput.isNotBlank() && !isDownloading,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            if (isDownloading) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(statusText ?: "Processing Video...")
                            } else {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Download Video Now", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Quick Test Video Library",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            items(SAMPLE_VIDEOS) { sample ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            urlInput = sample.url
                            filenameInput = sample.title.substringBefore(" (")
                        },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BrandPurple.copy(alpha = 0.2f),
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.PlayCircle,
                                        contentDescription = null,
                                        tint = BrandCyan,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column {
                                Text(sample.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = sample.format,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(sample.sizeInfo, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                urlInput = sample.url
                                filenameInput = sample.title.substringBefore(" (")
                            }
                        ) {
                            Icon(Icons.Default.ArrowForward, contentDescription = "Load", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
