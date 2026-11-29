package com.videodownloader.app.data.sniffer

import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import com.videodownloader.app.model.DetectedVideo
import java.util.UUID

class VideoSnifferHelper(
    private val onVideoDetected: (DetectedVideo) -> Unit
) {
    private val detectedUrls = mutableSetOf<String>()
    var currentPageTitle: String = ""

    fun reset() {
        detectedUrls.clear()
    }

    /**
     * Inspects network requests intercepted by WebViewClient.
     */
    fun checkWebResource(request: WebResourceRequest): Boolean {
        val rawUrl = request.url.toString()
        if (isVideoUrl(rawUrl)) {
            val cleanUrl = cleanStreamUrl(rawUrl)
            val title = if (currentPageTitle.isNotBlank()) sanitizeTitle(currentPageTitle) else extractTitleFromUrl(cleanUrl)
            registerVideo(cleanUrl, title, inferMimeType(cleanUrl))
            return true
        }

        val acceptHeader = request.requestHeaders["Accept"] ?: ""
        if (acceptHeader.contains("video/")) {
            val cleanUrl = cleanStreamUrl(rawUrl)
            val title = if (currentPageTitle.isNotBlank()) sanitizeTitle(currentPageTitle) else extractTitleFromUrl(cleanUrl)
            registerVideo(cleanUrl, title, acceptHeader)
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
        val cleanUrl = cleanStreamUrl(url)
        val resolvedTitle = when {
            !title.isNullOrBlank() -> sanitizeTitle(title)
            currentPageTitle.isNotBlank() -> sanitizeTitle(currentPageTitle)
            else -> extractTitleFromUrl(cleanUrl)
        }
        registerVideo(cleanUrl, resolvedTitle, mime ?: inferMimeType(cleanUrl))
    }

    private fun registerVideo(url: String, title: String, mimeType: String) {
        val clean = url.trim()
        if (detectedUrls.contains(clean)) return
        detectedUrls.add(clean)

        val video = DetectedVideo(
            id = UUID.randomUUID().toString(),
            url = clean,
            title = if (title.isBlank()) "Video_${System.currentTimeMillis() % 10000}" else title,
            mimeType = mimeType,
            quality = inferQuality(clean)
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
                    url.contains(".m3u8?") ||
                    url.contains("fbcdn.net/v/") ||
                    url.contains("video.xx.fbcdn.net")
        }

        fun cleanStreamUrl(url: String): String {
            if (url.contains("/videoplayback?")) {
                // Strip range restriction so Google Video server streams the complete video
                return url.replace("&range=\\d+-\\d+".toRegex(), "")
                          .replace("range=\\d+-\\d+&".toRegex(), "")
            }
            return url
        }

        fun sanitizeTitle(title: String): String {
            return title
                .replace(" - YouTube", "", ignoreCase = true)
                .replace(" | Facebook", "", ignoreCase = true)
                .replace("on Facebook Watch", "", ignoreCase = true)
                .replace("[^a-zA-Z0-9._ -]".toRegex(), "_")
                .trim()
                .take(60)
                .ifBlank { "Video_${System.currentTimeMillis() % 10000}" }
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
            return if (name.length > 4 && !name.contains("videoplayback")) name else "Video_${System.currentTimeMillis() % 10000}"
        }

        val JS_SNIFFER_INJECTION = """
            (function() {
                try {
                    function scanVideos() {
                        var videos = document.querySelectorAll('video');
                        for (var i = 0; i < videos.length; i++) {
                            var v = videos[i];
                            var src = v.currentSrc || v.src;
                            if (src) {
                                window.AndroidVideoSniffer.onVideoFound(src, document.title || '', 'video/mp4');
                            }
                            var sources = v.querySelectorAll('source');
                            for (var j = 0; j < sources.length; j++) {
                                var s = sources[j];
                                if (s.src) {
                                    window.AndroidVideoSniffer.onVideoFound(s.src, document.title || '', s.type || 'video/mp4');
                                }
                            }
                        }
                    }
                    scanVideos();
                    var observer = new MutationObserver(function() { scanVideos(); });
                    observer.observe(document.body, { childList: true, subtree: true });
                } catch(e) {}
            })();
        """.trimIndent()
    }
}
