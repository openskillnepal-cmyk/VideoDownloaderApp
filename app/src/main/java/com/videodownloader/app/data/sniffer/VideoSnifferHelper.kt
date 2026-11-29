package com.videodownloader.app.data.sniffer

import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import com.videodownloader.app.model.DetectedVideo
import java.util.UUID

class VideoSnifferHelper(
    private val onVideoDetected: (DetectedVideo) -> Unit,
    private val onActiveVideoChanged: ((DetectedVideo) -> Unit)? = null,
    private val onDirectDownloadRequested: ((DetectedVideo) -> Unit)? = null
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
        // Never intercept main document frame (webpage HTML) as video
        if (request.isForMainFrame) return false

        val rawUrl = request.url.toString()
        if (isWebPageDocument(rawUrl)) return false

        if (isVideoUrl(rawUrl)) {
            val (cleanUrl, estimatedSize) = cleanStreamUrl(rawUrl)
            if (isWebPageDocument(cleanUrl)) return false
            val title = if (currentPageTitle.isNotBlank()) sanitizeTitle(currentPageTitle) else extractTitleFromUrl(cleanUrl)
            val mime = inferMimeType(cleanUrl)
            val quality = inferQuality(cleanUrl)
            registerVideo(cleanUrl, title, mime, quality, estimatedSize)
            return true
        }

        val acceptHeader = request.requestHeaders["Accept"] ?: ""
        if (acceptHeader.contains("video/") && !acceptHeader.contains("text/html")) {
            val (cleanUrl, estimatedSize) = cleanStreamUrl(rawUrl)
            if (isWebPageDocument(cleanUrl)) return false
            val title = if (currentPageTitle.isNotBlank()) sanitizeTitle(currentPageTitle) else extractTitleFromUrl(cleanUrl)
            val quality = inferQuality(cleanUrl)
            registerVideo(cleanUrl, title, acceptHeader, quality, estimatedSize)
            return true
        }

        return false
    }

    /**
     * Javascript interface exposed to WebView to sniff HTML5 video tags.
     */
    @JavascriptInterface
    fun onVideoFound(url: String?, title: String?, mime: String?) {
        onVideoFound(url, title, mime, "HD", 0L)
    }

    @JavascriptInterface
    fun onVideoFound(url: String?, title: String?, mime: String?, quality: String?, sizeBytes: Long) {
        if (url.isNullOrBlank() || url.startsWith("blob:") || url.startsWith("data:") || isWebPageDocument(url)) return
        val (cleanUrl, parsedSize) = cleanStreamUrl(url)
        if (isWebPageDocument(cleanUrl)) return

        val finalSize = if (sizeBytes > 0) sizeBytes else parsedSize
        val resolvedTitle = when {
            !title.isNullOrBlank() -> sanitizeTitle(title)
            currentPageTitle.isNotBlank() -> sanitizeTitle(currentPageTitle)
            else -> extractTitleFromUrl(cleanUrl)
        }
        val resolvedMime = mime ?: inferMimeType(cleanUrl)
        val resolvedQuality = quality ?: inferQuality(cleanUrl)
        registerVideo(cleanUrl, resolvedTitle, resolvedMime, resolvedQuality, finalSize)
    }

    /**
     * Called when user taps the dedicated in-page download button directly on a specific video.
     */
    @JavascriptInterface
    fun onDirectDownloadClick(url: String?, title: String?, mime: String?, quality: String?, sizeBytes: Long) {
        if (url.isNullOrBlank()) return
        val (cleanUrl, parsedSize) = cleanStreamUrl(url)
        val finalSize = if (sizeBytes > 0) sizeBytes else parsedSize
        val resolvedTitle = when {
            !title.isNullOrBlank() -> sanitizeTitle(title)
            currentPageTitle.isNotBlank() -> sanitizeTitle(currentPageTitle)
            else -> extractTitleFromUrl(cleanUrl)
        }
        val resolvedMime = mime ?: inferMimeType(cleanUrl)
        val resolvedQuality = quality ?: inferQuality(cleanUrl)
        val video = DetectedVideo(
            id = UUID.randomUUID().toString(),
            url = cleanUrl,
            title = resolvedTitle,
            mimeType = resolvedMime,
            quality = resolvedQuality,
            sizeBytes = finalSize,
            isPlaying = true
        )
        onDirectDownloadRequested?.invoke(video)
    }

    /**
     * Called when a specific video begins playback, making it the active focused video.
     */
    @JavascriptInterface
    fun onActiveVideoPlaying(url: String?, title: String?, mime: String?, quality: String?, sizeBytes: Long) {
        if (url.isNullOrBlank()) return
        val (cleanUrl, parsedSize) = cleanStreamUrl(url)
        val finalSize = if (sizeBytes > 0) sizeBytes else parsedSize
        val resolvedTitle = when {
            !title.isNullOrBlank() -> sanitizeTitle(title)
            currentPageTitle.isNotBlank() -> sanitizeTitle(currentPageTitle)
            else -> extractTitleFromUrl(cleanUrl)
        }
        val resolvedMime = mime ?: inferMimeType(cleanUrl)
        val resolvedQuality = quality ?: inferQuality(cleanUrl)
        val video = DetectedVideo(
            id = UUID.randomUUID().toString(),
            url = cleanUrl,
            title = resolvedTitle,
            mimeType = resolvedMime,
            quality = resolvedQuality,
            sizeBytes = finalSize,
            isPlaying = true
        )
        onActiveVideoChanged?.invoke(video)
    }

    private fun registerVideo(
        url: String,
        title: String,
        mimeType: String,
        quality: String,
        sizeBytes: Long
    ) {
        val clean = url.trim()
        if (clean.isBlank() || isWebPageDocument(clean) || detectedUrls.contains(clean)) return
        
        // Filter out audio-only streams (e.g., YouTube itag 140 or audio mimes)
        if (clean.contains("mime=audio") || clean.contains("itag=140") || clean.contains("itag=251") || mimeType.startsWith("audio/")) {
            return
        }

        detectedUrls.add(clean)

        val video = DetectedVideo(
            id = UUID.randomUUID().toString(),
            url = clean,
            title = if (title.isBlank()) "Video_${System.currentTimeMillis() % 10000}" else title,
            mimeType = mimeType,
            quality = quality,
            sizeBytes = sizeBytes
        )
        onVideoDetected(video)
    }

    companion object {
        private val VIDEO_EXTENSIONS = listOf(
            ".mp4", ".m4v", ".webm", ".mkv", ".flv", ".mov", ".3gp", ".m3u8", ".ts"
        )

        fun isWebPageDocument(url: String): Boolean {
            val clean = url.substringBefore("?").lowercase().trim()
            if (clean.endsWith(".html") || clean.endsWith(".htm") || clean.endsWith(".php") ||
                clean.endsWith(".jsp") || clean.endsWith(".aspx") || clean.endsWith(".do")) {
                return true
            }
            // Reject top-level social media and navigation URLs
            if (clean.contains("youtube.com/watch") || clean.contains("m.youtube.com/watch") ||
                clean.contains("facebook.com/watch") || clean.contains("facebook.com/reel") ||
                clean.contains("facebook.com/story") || clean.contains("instagram.com/reel") ||
                clean.contains("instagram.com/p/") || clean.contains("tiktok.com/@")) {
                return true
            }
            return false
        }

        fun isVideoUrl(url: String): Boolean {
            if (isWebPageDocument(url)) return false
            val lower = url.substringBefore("?").lowercase()
            return VIDEO_EXTENSIONS.any { lower.endsWith(it) } ||
                    url.contains(".mp4?") ||
                    url.contains(".webm?") ||
                    url.contains("/videoplayback?") ||
                    url.contains(".m3u8?") ||
                    url.contains("fbcdn.net/v/") ||
                    url.contains("video.xx.fbcdn.net")
        }

        /**
         * Cleans and expands segmented / chunked stream URLs to full-file downloadable streams.
         * Returns a Pair of (CleanedUrl, EstimatedSizeBytes).
         */
        fun cleanStreamUrl(url: String): Pair<String, Long> {
            var clean = url.trim()
            var estimatedSize = 0L

            // 1. YouTube Video Playback Stream Transformation
            if (clean.contains("/videoplayback?")) {
                val clenMatch = Regex("[?&]clen=(\\d+)").find(clean)
                if (clenMatch != null) {
                    val clen = clenMatch.groupValues[1].toLongOrNull() ?: 0L
                    estimatedSize = clen
                    if (clen > 0) {
                        // Expand range to cover the entire video file so Google Video doesn't send only chunk 0
                        val fullRange = "range=0-${clen - 1}"
                        clean = if (clean.contains(Regex("[?&]range=\\d+-\\d+"))) {
                            clean.replace(Regex("range=\\d+-\\d+"), fullRange)
                        } else {
                            "$clean&$fullRange"
                        }
                    }
                } else {
                    clean = clean.replace(Regex("&range=\\d+-\\d+"), "").replace(Regex("range=\\d+-\\d+&"), "")
                }
                return Pair(clean, estimatedSize)
            }

            // 2. Facebook CDN Chunk Transformation
            if (clean.contains("fbcdn.net") || clean.contains("facebook.com")) {
                clean = clean.replace(Regex("&bytestart=\\d+&byteend=\\d+"), "")
                             .replace(Regex("bytestart=\\d+&byteend=\\d+&"), "")
                             .replace(Regex("&bytestart=\\d+"), "")
                             .replace(Regex("&byteend=\\d+"), "")
                return Pair(clean, estimatedSize)
            }

            return Pair(clean, estimatedSize)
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
                lower.endsWith(".m3u8") || url.contains(".m3u8?") -> "application/vnd.apple.mpegurl"
                lower.endsWith(".mp4") || url.contains(".mp4?") -> "video/mp4"
                lower.endsWith(".webm") || url.contains(".webm?") -> "video/webm"
                lower.endsWith(".mkv") -> "video/x-matroska"
                lower.endsWith(".mov") -> "video/quicktime"
                else -> "video/mp4"
            }
        }

        fun inferQuality(url: String): String {
            return when {
                url.contains("itag=22") -> "720p (HD Progressive)"
                url.contains("itag=18") -> "360p (SD Progressive)"
                url.contains("itag=137") || url.contains("itag=248") -> "1080p (FHD)"
                url.contains("itag=136") || url.contains("itag=247") -> "720p (HD)"
                url.contains("1080") -> "1080p (FHD)"
                url.contains("720") -> "720p (HD)"
                url.contains("480") -> "480p (SD)"
                url.contains("360") -> "360p"
                url.contains(".m3u8") -> "HLS Video Stream"
                else -> "HD (MP4)"
            }
        }

        fun extractTitleFromUrl(url: String): String {
            val name = url.substringBefore("?").substringAfterLast("/")
            return if (name.length > 4 && !name.contains("videoplayback")) name else "Video_${System.currentTimeMillis() % 10000}"
        }

        val JS_SNIFFER_INJECTION = """
            (function() {
                try {
                    // Inject dedicated styles for video overlays
                    var styleId = 'agy-dedicated-styles';
                    if (!document.getElementById(styleId)) {
                        var st = document.createElement('style');
                        st.id = styleId;
                        st.innerHTML = 
                            '.agy-dedicated-badge {' +
                            '  position: absolute !important;' +
                            '  top: 12px !important;' +
                            '  right: 12px !important;' +
                            '  z-index: 2147483647 !important;' +
                            '  background: linear-gradient(135deg, #00E5FF 0%, #0072FF 100%) !important;' +
                            '  color: #ffffff !important;' +
                            '  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif !important;' +
                            '  font-size: 11px !important;' +
                            '  font-weight: 700 !important;' +
                            '  padding: 6px 12px !important;' +
                            '  border-radius: 18px !important;' +
                            '  box-shadow: 0 4px 12px rgba(0,0,0,0.5) !important;' +
                            '  cursor: pointer !important;' +
                            '  display: flex !important;' +
                            '  align-items: center !important;' +
                            '  gap: 5px !important;' +
                            '  user-select: none !important;' +
                            '  pointer-events: auto !important;' +
                            '  opacity: 0.95 !important;' +
                            '}' +
                            '.agy-dedicated-badge:active {' +
                            '  transform: scale(0.92) !important;' +
                            '}';
                        document.head.appendChild(st);
                    }

                    function isWebPage(u) {
                        if (!u || typeof u !== 'string') return true;
                        if (u === window.location.href || u === window.location.href + '#' || (u + '/') === window.location.href) return true;
                        var lower = u.split('?')[0].toLowerCase();
                        if (lower.endsWith('.html') || lower.endsWith('.htm') || lower.endsWith('.php') || lower.endsWith('.jsp') || lower.endsWith('.aspx')) return true;
                        if (u.indexOf('youtube.com/watch') !== -1 || u.indexOf('facebook.com/watch') !== -1 || u.indexOf('instagram.com/reel') !== -1 || u.indexOf('tiktok.com/@') !== -1) return true;
                        return false;
                    }

                    function resolveBestStream(video) {
                        var src = video.currentSrc || video.src;
                        if (src && !isWebPage(src) && src.indexOf('blob:') !== 0) {
                            return { url: src, title: document.title, mime: 'video/mp4', quality: 'HD', size: 0 };
                        }
                        var sources = video.querySelectorAll('source');
                        for (var j = 0; j < sources.length; j++) {
                            var s = sources[j];
                            if (s.src && !isWebPage(s.src) && s.src.indexOf('blob:') !== 0) {
                                return { url: s.src, title: document.title, mime: s.type || 'video/mp4', quality: 'HD', size: 0 };
                            }
                        }

                        // YouTube Stream Extraction
                        if (location.host.indexOf('youtube.com') !== -1) {
                            try {
                                var pr = window.ytInitialPlayerResponse;
                                if (pr && pr.streamingData && pr.streamingData.formats && pr.streamingData.formats.length > 0) {
                                    var fmt = pr.streamingData.formats[pr.streamingData.formats.length - 1];
                                    if (fmt && fmt.url) {
                                        var vt = (pr.videoDetails && pr.videoDetails.title) ? pr.videoDetails.title : document.title;
                                        return { url: fmt.url, title: vt, mime: fmt.mimeType || 'video/mp4', quality: fmt.qualityLabel || '720p HD', size: parseInt(fmt.contentLength || '0') };
                                    }
                                }
                            } catch(e) {}
                        }

                        // Facebook Stream Extraction
                        if (location.host.indexOf('facebook.com') !== -1) {
                            var html = document.documentElement.innerHTML;
                            var fbRegexes = [
                                /"browser_native_hd_url":"(https:[^"]+)"/,
                                /"playable_url_quality_hd":"(https:[^"]+)"/,
                                /"browser_native_sd_url":"(https:[^"]+)"/,
                                /"playable_url":"(https:[^"]+)"/
                            ];
                            for (var r = 0; r < fbRegexes.length; r++) {
                                var m = fbRegexes[r].exec(html);
                                if (m) {
                                    var unesc = m[1].replace(/\\\/|\\\//g, '/').replace(/\\u0026/g, '&');
                                    return { url: unesc, title: document.title, mime: 'video/mp4', quality: (r < 2 ? '1080p / 720p HD' : 'SD'), size: 0 };
                                }
                            }
                        }

                        return { url: window.location.href, title: document.title, mime: 'video/mp4', quality: 'HD', size: 0 };
                    }

                    function attachDedicatedButton(video) {
                        if (!video || video.__agyAttached) return;
                        video.__agyAttached = true;

                        var parent = video.parentElement || video.parentNode;
                        if (!parent) return;

                        var comp = window.getComputedStyle(parent);
                        if (comp.position === 'static') {
                            parent.style.position = 'relative';
                        }

                        var btn = document.createElement('div');
                        btn.className = 'agy-dedicated-badge';
                        btn.innerHTML = '⬇ Download';
                        parent.appendChild(btn);

                        btn.addEventListener('click', function(e) {
                            e.preventDefault();
                            e.stopPropagation();
                            var st = resolveBestStream(video);
                            if (window.AndroidVideoSniffer && st) {
                                window.AndroidVideoSniffer.onDirectDownloadClick(st.url, st.title, st.mime, st.quality, st.size);
                            }
                        });

                        // Notify when this video is playing
                        function onPlay() {
                            var st = resolveBestStream(video);
                            if (window.AndroidVideoSniffer && st) {
                                window.AndroidVideoSniffer.onActiveVideoPlaying(st.url, st.title, st.mime, st.quality, st.size);
                            }
                        }
                        video.addEventListener('play', onPlay);
                        video.addEventListener('playing', onPlay);
                    }

                    function scanPageVideos() {
                        var videos = document.querySelectorAll('video');
                        for (var i = 0; i < videos.length; i++) {
                            attachDedicatedButton(videos[i]);
                            var st = resolveBestStream(videos[i]);
                            if (st && st.url && !isWebPage(st.url) && window.AndroidVideoSniffer) {
                                window.AndroidVideoSniffer.onVideoFound(st.url, st.title, st.mime, st.quality, st.size);
                            }
                        }
                    }

                    scanPageVideos();
                    if (!window.__agyDedicatedScanLoop) {
                        window.__agyDedicatedScanLoop = setInterval(scanPageVideos, 1600);
                    }
                } catch(e) {}
            })();
        """.trimIndent()
    }
}
