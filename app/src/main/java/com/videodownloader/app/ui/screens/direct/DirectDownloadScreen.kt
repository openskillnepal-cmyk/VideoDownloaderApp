package com.videodownloader.app.ui.screens.direct

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.videodownloader.app.VideoDownloaderApp
import kotlinx.coroutines.launch

data class SampleVideo(val title: String, val url: String, val sizeInfo: String)

val SAMPLE_VIDEOS = listOf(
    SampleVideo(
        "Big Buck Bunny (1080p MP4)",
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
        "~158 MB"
    ),
    SampleVideo(
        "Elephants Dream (WebM)",
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
        "~140 MB"
    ),
    SampleVideo(
        "For Bigger Blazes (Short MP4)",
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
        "~15 MB"
    ),
    SampleVideo(
        "Tears of Steel (Sci-Fi MP4)",
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
        "~168 MB"
    )
)

@Composable
fun DirectDownloadScreen(
    initialUrl: String = "",
    onNavigateToDownloads: () -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as VideoDownloaderApp
    val downloadManager = app.downloadManager
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var urlInput by remember { mutableStateOf(initialUrl) }
    var filenameInput by remember { mutableStateOf("") }
    var isDownloading by remember { mutableStateOf(false) }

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
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Direct Link Downloader",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Paste any direct video URL (.mp4, .webm, .mkv, .mov) to download immediately to your device.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        // URL Input
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            label = { Text("Direct Video URL") },
                            placeholder = { Text("https://example.com/video.mp4") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Default.Link, contentDescription = null)
                            },
                            trailingIcon = {
                                IconButton(onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = clipboard.primaryClip
                                    if (clip != null && clip.itemCount > 0) {
                                        urlInput = clip.getItemAt(0).text.toString()
                                    }
                                }) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste")
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Custom Filename
                        OutlinedTextField(
                            value = filenameInput,
                            onValueChange = { filenameInput = it },
                            label = { Text("Filename (Optional)") },
                            placeholder = { Text("MyAwesomeVideo") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = {
                                if (urlInput.isNotBlank()) {
                                    isDownloading = true
                                    scope.launch {
                                        try {
                                            val title = if (filenameInput.isNotBlank()) {
                                                filenameInput
                                            } else {
                                                urlInput.substringBefore("?").substringAfterLast("/").ifBlank { "downloaded_video" }
                                            }
                                            downloadManager.startDownload(urlInput, title)
                                            snackbarHostState.showSnackbar("Download started! Check My Downloads.")
                                            urlInput = ""
                                            filenameInput = ""
                                            onNavigateToDownloads()
                                        } catch (e: Exception) {
                                            snackbarHostState.showSnackbar("Error: ${e.localizedMessage}")
                                        } finally {
                                            isDownloading = false
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = urlInput.isNotBlank() && !isDownloading,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isDownloading) "Starting..." else "Download Video")
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Sample Test Videos",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            items(SAMPLE_VIDEOS) { sample ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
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
                            Icon(
                                Icons.Default.Movie,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(sample.title, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                Text(sample.sizeInfo, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        IconButton(
                            onClick = {
                                urlInput = sample.url
                                filenameInput = sample.title.substringBefore(" (")
                            }
                        ) {
                            Icon(Icons.Default.Download, contentDescription = "Use link", tint = MaterialTheme.colorScheme.primary)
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
