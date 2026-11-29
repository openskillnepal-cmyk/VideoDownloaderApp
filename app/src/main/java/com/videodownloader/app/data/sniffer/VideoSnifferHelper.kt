package com.videodownloader.app.data.sniffer

import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import com.videodownloader.app.model.DetectedVideo
import java.util.UUID

class VideoSnifferHelper(
    private val onVideoDetected: (DetectedVideo) -> Unit
) {
    private val detectedUrls = mutableSetOf<String>()

    fun reset() {
        detectedUrls.clear()
    }

    /**
     * Inspects network requests intercepted by WebViewClient.
     */
    fun checkWebResource(request: WebResourceRequest): Boolean {
        val url = request.url.toString()
        if (isVideoUrl(url)) {
            registerVideo(url, extractTitleFromUrl(url), inferMimeType(url))
            return true
        }

        // Check accept / request headers if available
        val acceptHeader = request.requestHeaders["Accept"] ?: ""
        if (acceptHeader.contains("video/")) {
            registerVideo(url, extractTitleFromUrl(url), acceptHeader)
            return true
        }

        return false
    }

    /**
     * Javascript interface exposed to WebView to sniff HTML5 video tags.
     */
    @JavascriptInterface
    fun onVideoFound(url: String?, title: String?, mime: String?) {
        if (url.isNullOrBlank() || url.startsWith("blob:") || url.startsWith("data:")) return
        registerVideo(url, title ?: extractTitleFromUrl(url), mime ?: inferMimeType(url))
    }

    private fun registerVideo(url: String, title: String, mimeType: String) {
        // Normalize url for deduplication
        val cleanUrl = url.trim()
        if (detectedUrls.contains(cleanUrl)) return
        detectedUrls.add(cleanUrl)

        val video = DetectedVideo(
            id = UUID.randomUUID().toString(),
            url = cleanUrl,
            title = if (title.isBlank()) extractTitleFromUrl(cleanUrl) else title,
            mimeType = mimeType,
            quality = inferQuality(cleanUrl)
        )
        onVideoDetected(video)
    }

    companion object {
        private val VIDEO_EXTENSIONS = listOf(
            ".mp4", ".m4v", ".webm", ".mkv", ".flv", ".mov", ".3gp", ".m3u8", ".ts"
        )

        fun isVideoUrl(url: String): Boolean {
            val lower = url.substringBefore("?").lowercase()
            return VIDEO_EXTENSIONS.any { lower.endsWith(it) } ||
                    url.contains(".mp4?") ||
                    url.contains(".webm?") ||
                    url.contains("/videoplayback?") ||
                    url.contains(".m3u8?")
        }

        fun inferMimeType(url: String): String {
            val lower = url.substringBefore("?").lowercase()
            return when {
                lower.endsWith(".mp4") -> "video/mp4"
                lower.endsWith(".webm") -> "video/webm"
                lower.endsWith(".mkv") -> "video/x-matroska"
                lower.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
                lower.endsWith(".mov") -> "video/quicktime"
                else -> "video/mp4"
            }
        }

        fun inferQuality(url: String): String {
            return when {
                url.contains("1080") -> "1080p (FHD)"
                url.contains("720") -> "720p (HD)"
                url.contains("480") -> "480p (SD)"
                url.contains("360") -> "360p"
                url.contains(".m3u8") -> "HLS Stream"
                else -> "HD"
            }
        }

        fun extractTitleFromUrl(url: String): String {
            val name = url.substringBefore("?").substringAfterLast("/")
            return if (name.length > 4) name else "Video_${System.currentTimeMillis() % 10000}"
        }

        /**
         * JavaScript snippet to inject into WebView for detecting HTML5 video elements.
         */
        val JS_SNIFFER_INJECTION = """
            (function() {
                try {
                    function scanVideos() {
                        var videos = document.querySelectorAll('video');
                        for (var i = 0; i < videos.length; i++) {
                            var v = videos[i];
                            var src = v.currentSrc || v.src;
                            if (src) {
                                window.AndroidVideoSniffer.onVideoFound(src, document.title || 'Web Video', 'video/mp4');
                            }
                            var sources = v.querySelectorAll('source');
                            for (var j = 0; j < sources.length; j++) {
                                var s = sources[j];
                                if (s.src) {
                                    window.AndroidVideoSniffer.onVideoFound(s.src, document.title || 'Web Video', s.type || 'video/mp4');
                                }
                            }
                        }
                    }
                    scanVideos();
                    // Observe DOM changes for dynamically loaded videos
                    var observer = new MutationObserver(function() { scanVideos(); });
                    observer.observe(document.body, { childList: true, subtree: true });
                } catch(e) {}
            })();
        """.trimIndent()
    }
}
