package com.videodownloader.app.ui.screens.browser

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.videodownloader.app.VideoDownloaderApp
import com.videodownloader.app.model.DetectedVideo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class BrowserUiState(
    val currentUrl: String = "https://www.google.com",
    val inputUrl: String = "https://www.google.com",
    val pageTitle: String = "",
    val pageProgress: Int = 0,
    val isLoading: Boolean = false,
    val activePlayingVideo: DetectedVideo? = null,
    val detectedVideos: List<DetectedVideo> = emptyList(),
    val isBottomSheetVisible: Boolean = false
)

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val downloadManager = (application as VideoDownloaderApp).downloadManager

    private val _uiState = MutableStateFlow(BrowserUiState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    fun updateInputUrl(url: String) {
        _uiState.value = _uiState.value.copy(inputUrl = url)
    }

    fun loadUrl(url: String): String {
        var formattedUrl = url.trim()
        if (formattedUrl.isBlank()) {
            formattedUrl = "https://www.google.com"
        } else if (!formattedUrl.startsWith("http://") && !formattedUrl.startsWith("https://")) {
            formattedUrl = if (formattedUrl.contains(".") && !formattedUrl.contains(" ")) {
                "https://$formattedUrl"
            } else {
                val encoded = URLEncoder.encode(formattedUrl, StandardCharsets.UTF_8.toString())
                "https://www.google.com/search?q=$encoded"
            }
        }
        _uiState.value = _uiState.value.copy(
            currentUrl = formattedUrl,
            inputUrl = formattedUrl,
            activePlayingVideo = null,
            detectedVideos = emptyList(),
            isBottomSheetVisible = false
        )
        return formattedUrl
    }

    fun onPageStarted(url: String) {
        _uiState.value = _uiState.value.copy(
            currentUrl = url,
            inputUrl = url,
            isLoading = true,
            activePlayingVideo = null,
            detectedVideos = emptyList()
        )
    }

    fun onPageFinished(url: String, title: String?) {
        _uiState.value = _uiState.value.copy(
            currentUrl = url,
            inputUrl = url,
            pageTitle = title ?: "",
            isLoading = false
        )
    }

    fun onProgressChanged(progress: Int) {
        _uiState.value = _uiState.value.copy(
            pageProgress = progress,
            isLoading = progress < 100
        )
    }

    fun addDetectedVideo(video: DetectedVideo) {
        val currentList = _uiState.value.detectedVideos
        if (currentList.none { it.url == video.url }) {
            _uiState.value = _uiState.value.copy(
                detectedVideos = currentList + video
            )
        }
    }

    fun setActivePlayingVideo(video: DetectedVideo) {
        val playingVideo = video.copy(isPlaying = true)
        val updatedList = _uiState.value.detectedVideos.map {
            if (it.url == playingVideo.url) playingVideo else it.copy(isPlaying = false)
        }
        val finalList = if (updatedList.none { it.url == playingVideo.url }) {
            listOf(playingVideo) + updatedList
        } else {
            updatedList
        }
        _uiState.value = _uiState.value.copy(
            activePlayingVideo = playingVideo,
            detectedVideos = finalList
        )
    }

    fun setBottomSheetVisible(visible: Boolean) {
        _uiState.value = _uiState.value.copy(isBottomSheetVisible = visible)
    }

    fun downloadVideo(video: DetectedVideo) {
        viewModelScope.launch {
            val title = if (video.title.isNotBlank()) video.title else _uiState.value.pageTitle
            downloadManager.startDownload(video.url, title, video.mimeType)
        }
    }
}
