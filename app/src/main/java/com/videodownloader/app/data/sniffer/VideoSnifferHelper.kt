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
                    // Fallback: strip partial range tags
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
                    function isWebPage(u) {
                        if (!u || typeof u !== 'string') return true;
                        if (u === window.location.href || u === window.location.href + '#' || (u + '/') === window.location.href) return true;
                        var lower = u.split('?')[0].toLowerCase();
                        if (lower.endsWith('.html') || lower.endsWith('.htm') || lower.endsWith('.php') || lower.endsWith('.jsp') || lower.endsWith('.aspx')) return true;
                        if (u.indexOf('youtube.com/watch') !== -1 || u.indexOf('facebook.com/watch') !== -1 || u.indexOf('instagram.com/reel') !== -1 || u.indexOf('tiktok.com/@') !== -1) return true;
                        return false;
                    }

                    function report(url, title, mime, quality, size) {
                        if (!url || typeof url !== 'string' || isWebPage(url)) return;
                        if (url.indexOf('blob:') === 0 || url.indexOf('data:') === 0) return;
                        if (window.AndroidVideoSniffer) {
                            try {
                                window.AndroidVideoSniffer.onVideoFound(url, title || document.title || '', mime || 'video/mp4', quality || 'HD', size || 0);
                            } catch(e) {}
                        }
                    }

                    function scanPage() {
                        // 1. Scan HTML5 Video & Source tags
                        var videos = document.querySelectorAll('video');
                        for (var i = 0; i < videos.length; i++) {
                            var v = videos[i];
                            var src = v.currentSrc || v.src;
                            if (src && !isWebPage(src) && src.indexOf('blob:') !== 0) {
                                report(src, document.title, 'video/mp4', 'HD', 0);
                            }
                            var sources = v.querySelectorAll('source');
                            for (var j = 0; j < sources.length; j++) {
                                var s = sources[j];
                                if (s.src && !isWebPage(s.src) && s.src.indexOf('blob:') !== 0) {
                                    report(s.src, document.title, s.type || 'video/mp4', 'HD', 0);
                                }
                            }
                        }

                        // 2. Facebook Enterprise Native MP4 Extractor
                        if (location.host.indexOf('facebook.com') !== -1) {
                            var html = document.documentElement.innerHTML;
                            var fbRegexes = [
                                /"browser_native_hd_url":"(https:[^"]+)"/g,
                                /"browser_native_sd_url":"(https:[^"]+)"/g,
                                /"playable_url_quality_hd":"(https:[^"]+)"/g,
                                /"playable_url":"(https:[^"]+)"/g,
                                /"hd_src":"(https:[^"]+)"/g,
                                /"sd_src":"(https:[^"]+)"/g
                            ];
                            for (var r = 0; r < fbRegexes.length; r++) {
                                var regex = fbRegexes[r];
                                var match;
                                while ((match = regex.exec(html)) !== null) {
                                    var raw = match[1].replace(/\\\/|\\\//g, '/').replace(/\\u0026/g, '&');
                                    var qual = (regex.source.indexOf('hd') !== -1) ? '1080p / 720p HD' : 'SD';
                                    report(raw, document.title, 'video/mp4', qual, 0);
                                }
                            }
                        }

                        // 3. YouTube Enterprise Extractor (Inspect window.ytInitialPlayerResponse)
                        if (location.host.indexOf('youtube.com') !== -1) {
                            try {
                                var pr = window.ytInitialPlayerResponse;
                                if (pr && pr.streamingData && pr.streamingData.formats) {
                                    var videoTitle = (pr.videoDetails && pr.videoDetails.title) ? pr.videoDetails.title : document.title;
                                    var formats = pr.streamingData.formats;
                                    for (var f = 0; f < formats.length; f++) {
                                        var fmt = formats[f];
                                        if (fmt.url) {
                                            var qual = fmt.qualityLabel ? (fmt.qualityLabel + ' (MP4)') : 'HD';
                                            var sz = fmt.contentLength ? parseInt(fmt.contentLength) : 0;
                                            report(fmt.url, videoTitle, fmt.mimeType || 'video/mp4', qual, sz);
                                        }
                                    }
                                }
                            } catch(e) {}
                        }
                    }

                    scanPage();
                    if (!window.__agySnifferLoop) {
                        window.__agySnifferLoop = setInterval(scanPage, 1800);
                    }
                } catch(e) {}
            })();
        """.trimIndent()
    }
}
