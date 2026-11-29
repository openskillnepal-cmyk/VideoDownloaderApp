package com.videodownloader.app.data.sniffer

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern

data class ResolvedVideoResult(
    val success: Boolean,
    val videoUrl: String = "",
    val title: String = "",
    val quality: String = "HD",
    val sizeBytes: Long = 0L,
    val mimeType: String = "video/mp4",
    val isWebPage: Boolean = false,
    val errorMessage: String? = null
)

object VideoUrlResolver {

    private val DIRECT_EXTENSIONS = listOf(
        ".mp4", ".m4v", ".webm", ".mkv", ".flv", ".mov", ".3gp", ".m3u8", ".ts"
    )

    fun isDirectMediaUrl(url: String): Boolean {
        val clean = url.substringBefore("?").lowercase()
        if (clean.endsWith(".html") || clean.endsWith(".htm") || clean.endsWith(".php") || clean.endsWith(".jsp")) {
            return false
        }
        return DIRECT_EXTENSIONS.any { clean.endsWith(it) } ||
                url.contains("/videoplayback?") ||
                url.contains("video.xx.fbcdn.net") ||
                url.contains(".mp4?") ||
                url.contains(".webm?") ||
                url.contains(".m3u8?")
    }

    fun isPlatformWebUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("youtube.com") ||
                lower.contains("youtu.be") ||
                lower.contains("facebook.com") ||
                lower.contains("fb.watch") ||
                lower.contains("instagram.com") ||
                lower.contains("tiktok.com") ||
                lower.contains("twitter.com") ||
                lower.contains("x.com") ||
                !isDirectMediaUrl(url)
    }

    suspend fun resolveVideo(inputUrl: String): ResolvedVideoResult = withContext(Dispatchers.IO) {
        val url = inputUrl.trim()
        if (isDirectMediaUrl(url)) {
            val (cleanUrl, estimatedSize) = VideoSnifferHelper.cleanStreamUrl(url)
            val title = VideoSnifferHelper.extractTitleFromUrl(cleanUrl)
            val mime = VideoSnifferHelper.inferMimeType(cleanUrl)
            val quality = VideoSnifferHelper.inferQuality(cleanUrl)
            return@withContext ResolvedVideoResult(
                success = true,
                videoUrl = cleanUrl,
                title = title,
                quality = quality,
                sizeBytes = estimatedSize,
                mimeType = mime
            )
        }

        val lower = url.lowercase()

        // 1. YouTube Platform Resolver
        if (lower.contains("youtube.com") || lower.contains("youtu.be")) {
            val ytResult = resolveYouTubeUrl(url)
            if (ytResult.success) return@withContext ytResult
        }

        // 2. Facebook Platform Resolver
        if (lower.contains("facebook.com") || lower.contains("fb.watch")) {
            val fbResult = resolveFacebookUrl(url)
            if (fbResult.success) return@withContext fbResult
        }

        // 3. Generic Web Page HTML Meta Scraper
        val genericResult = resolveGenericWebPage(url)
        if (genericResult.success) return@withContext genericResult

        // Link is a dynamic webpage requiring browser playback
        return@withContext ResolvedVideoResult(
            success = false,
            videoUrl = url,
            title = "Web Video",
            isWebPage = true,
            errorMessage = "This page uses dynamic video playback. Open in the in-app Browser to detect and download the stream as it plays."
        )
    }

    private fun resolveYouTubeUrl(url: String): ResolvedVideoResult {
        try {
            val videoId = extractYouTubeVideoId(url) ?: return ResolvedVideoResult(
                success = false,
                isWebPage = true,
                videoUrl = url,
                errorMessage = "Could not parse YouTube video ID."
            )

            val watchUrl = "https://www.youtube.com/watch?v=$videoId"
            val html = fetchHtmlWithRedirects(watchUrl)
            if (html.isBlank()) {
                return ResolvedVideoResult(success = false, isWebPage = true, videoUrl = watchUrl)
            }

            // Extract title
            val titlePattern = Pattern.compile("<title>(.*?)</title>", Pattern.CASE_INSENSITIVE)
            val titleMatcher = titlePattern.matcher(html)
            var videoTitle = if (titleMatcher.find()) {
                VideoSnifferHelper.sanitizeTitle(titleMatcher.group(1) ?: "YouTube Video")
            } else "YouTube_Video_$videoId"

            // Scrape ytInitialPlayerResponse
            val jsonPattern = Pattern.compile("ytInitialPlayerResponse\\s*=\\s*(\\{.+?\\});")
            val jsonMatcher = jsonPattern.matcher(html)
            if (jsonMatcher.find()) {
                val jsonString = jsonMatcher.group(1)
                if (!jsonString.isNullOrBlank()) {
                    val root = JSONObject(jsonString)
                    val details = root.optJSONObject("videoDetails")
                    if (details != null) {
                        videoTitle = VideoSnifferHelper.sanitizeTitle(details.optString("title", videoTitle))
                    }

                    val streamingData = root.optJSONObject("streamingData")
                    val formats = streamingData?.optJSONArray("formats")
                    if (formats != null && formats.length() > 0) {
                        // formats array contains progressive formats (muxed audio+video)
                        for (i in (formats.length() - 1) downTo 0) {
                            val fmt = formats.getJSONObject(i)
                            val streamUrl = fmt.optString("url")
                            if (streamUrl.isNotBlank()) {
                                val quality = fmt.optString("qualityLabel", "HD (MP4)")
                                val clen = fmt.optLong("contentLength", 0L)
                                val mime = fmt.optString("mimeType", "video/mp4").substringBefore(";")
                                val (cleanedUrl, finalSize) = VideoSnifferHelper.cleanStreamUrl(streamUrl)
                                return ResolvedVideoResult(
                                    success = true,
                                    videoUrl = cleanedUrl,
                                    title = videoTitle,
                                    quality = quality,
                                    sizeBytes = if (clen > 0) clen else finalSize,
                                    mimeType = mime
                                )
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        return ResolvedVideoResult(
            success = false,
            videoUrl = url,
            isWebPage = true,
            errorMessage = "YouTube video requires in-browser playback for stream authorization."
        )
    }

    private fun extractYouTubeVideoId(url: String): String? {
        val patterns = listOf(
            Pattern.compile("youtu\\.be/([a-zA-Z0-9_-]{11})"),
            Pattern.compile("v=([a-zA-Z0-9_-]{11})"),
            Pattern.compile("shorts/([a-zA-Z0-9_-]{11})"),
            Pattern.compile("embed/([a-zA-Z0-9_-]{11})")
        )
        for (pattern in patterns) {
            val matcher = pattern.matcher(url)
            if (matcher.find()) {
                return matcher.group(1)
            }
        }
        return null
    }

    private fun resolveFacebookUrl(url: String): ResolvedVideoResult {
        try {
            val html = fetchHtmlWithRedirects(url)
            if (html.isBlank()) {
                return ResolvedVideoResult(success = false, isWebPage = true, videoUrl = url)
            }

            // Extract page title
            val titlePattern = Pattern.compile("<title>(.*?)</title>", Pattern.CASE_INSENSITIVE)
            val titleMatcher = titlePattern.matcher(html)
            val videoTitle = if (titleMatcher.find()) {
                VideoSnifferHelper.sanitizeTitle(titleMatcher.group(1) ?: "Facebook Video")
            } else "Facebook_Video_${System.currentTimeMillis() % 10000}"

            val fbRegexes = listOf(
                Pair(Pattern.compile("\"browser_native_hd_url\":\"(https:[^\"]+)\""), "1080p / 720p HD"),
                Pair(Pattern.compile("\"playable_url_quality_hd\":\"(https:[^\"]+)\""), "1080p / 720p HD"),
                Pair(Pattern.compile("\"browser_native_sd_url\":\"(https:[^\"]+)\""), "SD (MP4)"),
                Pair(Pattern.compile("\"playable_url\":\"(https:[^\"]+)\""), "SD (MP4)"),
                Pair(Pattern.compile("\"hd_src\":\"(https:[^\"]+)\""), "HD (MP4)"),
                Pair(Pattern.compile("\"sd_src\":\"(https:[^\"]+)\""), "SD (MP4)"),
                Pair(Pattern.compile("property=\"og:video\" content=\"(https:[^\"]+)\""), "HD (MP4)")
            )

            for (pair in fbRegexes) {
                val matcher = pair.first.matcher(html)
                if (matcher.find()) {
                    val raw = matcher.group(1)
                    if (!raw.isNullOrBlank()) {
                        val unescaped = raw.replace("\\/", "/").replace("\\u0026", "&")
                        val (cleanedUrl, _) = VideoSnifferHelper.cleanStreamUrl(unescaped)
                        return ResolvedVideoResult(
                            success = true,
                            videoUrl = cleanedUrl,
                            title = videoTitle,
                            quality = pair.second,
                            mimeType = "video/mp4"
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        return ResolvedVideoResult(
            success = false,
            videoUrl = url,
            isWebPage = true,
            errorMessage = "Facebook stream protected by session. Use the in-app Browser to play and extract."
        )
    }

    private fun resolveGenericWebPage(url: String): ResolvedVideoResult {
        try {
            val html = fetchHtmlWithRedirects(url)
            if (html.isBlank()) return ResolvedVideoResult(success = false, isWebPage = true, videoUrl = url)

            // Extract title
            val titlePattern = Pattern.compile("<title>(.*?)</title>", Pattern.CASE_INSENSITIVE)
            val titleMatcher = titlePattern.matcher(html)
            val title = if (titleMatcher.find()) {
                VideoSnifferHelper.sanitizeTitle(titleMatcher.group(1) ?: "Web Video")
            } else "Web_Video_${System.currentTimeMillis() % 10000}"

            val patterns = listOf(
                Pattern.compile("<meta\\s+property=\"og:video(?:\\:secure_url)?\"\\s+content=\"(https:[^\"]+)\"", Pattern.CASE_INSENSITIVE),
                Pattern.compile("<meta\\s+content=\"(https:[^\"]+)\"\\s+property=\"og:video(?:\\:secure_url)?\"", Pattern.CASE_INSENSITIVE),
                Pattern.compile("<meta\\s+name=\"twitter:player:stream\"\\s+content=\"(https:[^\"]+)\"", Pattern.CASE_INSENSITIVE),
                Pattern.compile("<video[^>]+src=\"(https:[^\"]+\\.(?:mp4|webm|m3u8)[^\"]*)\"", Pattern.CASE_INSENSITIVE)
            )

            for (pattern in patterns) {
                val matcher = pattern.matcher(html)
                if (matcher.find()) {
                    val candidate = matcher.group(1)
                    if (!candidate.isNullOrBlank() && isDirectMediaUrl(candidate)) {
                        val (cleanUrl, size) = VideoSnifferHelper.cleanStreamUrl(candidate)
                        return ResolvedVideoResult(
                            success = true,
                            videoUrl = cleanUrl,
                            title = title,
                            quality = VideoSnifferHelper.inferQuality(cleanUrl),
                            sizeBytes = size,
                            mimeType = VideoSnifferHelper.inferMimeType(cleanUrl)
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        return ResolvedVideoResult(success = false, isWebPage = true, videoUrl = url)
    }

    private fun fetchHtmlWithRedirects(initialUrl: String): String {
        var url = initialUrl
        var redirects = 0
        while (redirects < 5) {
            var conn: HttpURLConnection? = null
            try {
                conn = URL(url).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = true
                conn.connectTimeout = 15000
                conn.readTimeout = 20000
                conn.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
                )
                conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                conn.setRequestProperty("Accept-Language", "en-US,en;q=0.9")

                try {
                    val cookies = CookieManager.getInstance().getCookie(url)
                    if (!cookies.isNullOrBlank()) {
                        conn.setRequestProperty("Cookie", cookies)
                    }
                } catch (_: Exception) {}

                val status = conn.responseCode
                if (status == HttpURLConnection.HTTP_MOVED_PERM ||
                    status == HttpURLConnection.HTTP_MOVED_TEMP ||
                    status == HttpURLConnection.HTTP_SEE_OTHER ||
                    status == 307 || status == 308
                ) {
                    val loc = conn.getHeaderField("Location")
                    if (!loc.isNullOrBlank()) {
                        url = if (loc.startsWith("http")) loc else URL(URL(url), loc).toString()
                        redirects++
                        continue
                    }
                }

                if (status in 200..299) {
                    val reader = BufferedReader(InputStreamReader(conn.inputStream))
                    val sb = StringBuilder()
                    var line: String?
                    var bytesRead = 0
                    // Read up to 1.5 MB of HTML
                    while (reader.readLine().also { line = it } != null) {
                        sb.append(line).append("\n")
                        bytesRead += (line?.length ?: 0)
                        if (bytesRead > 1500000) break
                    }
                    reader.close()
                    return sb.toString()
                }
                return ""
            } catch (_: Exception) {
                return ""
            } finally {
                conn?.disconnect()
            }
        }
        return ""
    }
}
