package com.divehub.app.ui.centers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Prefer stored photos; scrape website only when there are none.
 * Results for website hosts are cached in-memory for the process lifetime.
 */
object CatalogLogoResolver {

    private val hostCache = ConcurrentHashMap<String, String>()
    private const val CONNECT_MS = 2_500
    private const val READ_MS = 2_500
    private const val HTML_MAX_BYTES = 96_000

    /**
     * Instant, no network. Use for first paint.
     */
    fun resolveSync(photos: List<String>): String? {
        val cleaned = photos.map { it.trim() }.filter { it.isNotEmpty() }
        val raster = cleaned.filter { !isLikelySvg(it) }
        val pool = raster.ifEmpty { cleaned }
        val best = pickBest(pool) ?: return null
        if (isGeneratedLetterFaviconURL(best)) return null
        return best
    }

    suspend fun resolve(photos: List<String>, website: String?): String? =
        withContext(Dispatchers.IO) {
            val cleaned = photos.map { it.trim() }.filter { it.isNotEmpty() }
            val sync = resolveSync(cleaned)
            // Any stored photo wins immediately — do not block on website scrape.
            if (sync != null) return@withContext sync

            val host = normalizedWebsiteURL(website)?.host?.lowercase(Locale.US)
            if (host != null) {
                hostCache[host]?.let { return@withContext it }
            }
            val fromSite = fetchFromWebsite(website) ?: return@withContext null
            if (isGeneratedLetterFaviconURL(fromSite)) {
                return@withContext null
            }
            if (host != null) hostCache[host] = fromSite
            fromSite
        }

    fun pickBest(photos: List<String>): String? {
        if (photos.isEmpty()) return null
        return photos
            .map { it to logoScore(it) }
            .filter { it.second >= 0 }
            .maxByOrNull { it.second }
            ?.first
            ?: photos.firstOrNull()
    }

    fun logoScore(url: String): Int {
        val lower = url.lowercase(Locale.US)
        var score = 0
        if ("encrypted-tbn" in lower || "googleusercontent.com" in lower) score += 40
        if (listOf("logo", "icon", "brand", "emblem", "group_", "favicon", "logothick", "club-logo")
                .any { it in lower }
        ) {
            score += 24
        }
        when {
            lower.endsWith(".svg") -> score += 30
            lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".gif") -> score += 6
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> score += 4
        }
        if ("apple-touch" in lower) score += 20
        if (isGeneratedLetterFaviconURL(lower)) score -= 100
        if ("product" in lower || "kupit" in lower || "/resources/" in lower) score -= 18
        if ("/wp-content/uploads/" in lower && "logo" !in lower) score -= 14
        if ("img_" in lower || "-300x" in lower || "gallery/" in lower) score -= 10
        if ("pool" in lower || "banner" in lower || "hero" in lower) score -= 8
        return score
    }

    fun isGeneratedLetterFaviconURL(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return "google.com/s2/favicons" in lower ||
            "gstatic.com/faviconv2" in lower ||
            "duckduckgo.com/ip3/" in lower
    }

    fun isLikelySvg(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return ".svg" in lower || "image/svg" in lower
    }

    private fun fetchFromWebsite(website: String?): String? {
        val base = normalizedWebsiteURL(website) ?: return null
        val host = base.host ?: return null

        // Trust HTML/og candidates by extension — skip sequential HEAD probes.
        for (candidate in fetchLogoCandidatesFromHTML(base).take(6)) {
            if (isGeneratedLetterFaviconURL(candidate)) continue
            val lower = candidate.lowercase(Locale.US)
            if (lower.endsWith(".svg") || extensionLooksLikeImage(lower) || "logo" in lower || "icon" in lower) {
                return candidate
            }
        }

        // Few well-known paths only; trust extension, no HEAD waterfall.
        val pathCandidates = listOf(
            "https://$host/apple-touch-icon.png",
            "https://$host/apple-touch-icon-precomposed.png",
            "https://$host/favicon.png",
            "https://$host/favicon.ico",
            "http://$host/apple-touch-icon.png",
            "http://$host/favicon.png",
            "http://$host/favicon.ico",
        )
        for (candidate in pathCandidates) {
            if (urlLooksLikeImageFast(candidate)) return candidate
        }
        return null
    }

    private fun normalizedWebsiteURL(raw: String?): URL? {
        var s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        if (!s.lowercase(Locale.US).startsWith("http")) s = "https://$s"
        return runCatching { URI(s).toURL() }.getOrNull()
    }

    private fun fetchLogoCandidatesFromHTML(pageURL: URL): List<String> {
        val html = httpGetText(pageURL.toString(), maxBytes = HTML_MAX_BYTES) ?: return emptyList()
        val scored = mutableListOf<Pair<String, Int>>()

        val imgRegex = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
        for (tag in imgRegex.findAll(html).map { it.value }) {
            val tagLower = tag.lowercase(Locale.US)
            if ("logo" !in tagLower && "brand" !in tagLower) continue
            val src = Regex("""src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(tag)?.groupValues?.getOrNull(1) ?: continue
            val absolute = absoluteURL(src, pageURL) ?: continue
            scored += absolute to (logoScore(absolute) + 50)
        }

        val linkRegex = Regex("""<link\b[^>]*>""", RegexOption.IGNORE_CASE)
        for (tag in linkRegex.findAll(html).map { it.value }) {
            val tagLower = tag.lowercase(Locale.US)
            val isIcon = "rel=" in tagLower && ("icon" in tagLower || "apple-touch" in tagLower)
            if (!isIcon) continue
            val href = Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(tag)?.groupValues?.getOrNull(1) ?: continue
            val absolute = absoluteURL(href, pageURL) ?: continue
            var score = logoScore(absolute)
            if ("apple-touch" in tagLower) score += 16
            if (absolute.lowercase(Locale.US).endsWith(".ico")) score += 8
            scored += absolute to score
        }

        val metaPatterns = listOf(
            Regex(
                """property=["']og:image(?::secure_url)?["'][^>]*content=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE,
            ),
            Regex(
                """content=["']([^"']+)["'][^>]*property=["']og:image(?::secure_url)?["']""",
                RegexOption.IGNORE_CASE,
            ),
        )
        for (pattern in metaPatterns) {
            for (m in pattern.findAll(html)) {
                val absolute = absoluteURL(m.groupValues[1], pageURL) ?: continue
                scored += absolute to (logoScore(absolute) + 18)
            }
        }

        val seen = linkedSetOf<String>()
        return scored
            .sortedByDescending { it.second }
            .mapNotNull { (url, score) ->
                if (score < 0 || isGeneratedLetterFaviconURL(url) || !seen.add(url)) null else url
            }
    }

    private fun absoluteURL(raw: String, base: URL): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return try {
            when {
                trimmed.startsWith("//") -> "https:$trimmed"
                trimmed.lowercase(Locale.US).startsWith("http") -> trimmed
                else -> URI(base.toString()).resolve(trimmed).toString()
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Single short HEAD; no GET fallback waterfall. */
    private fun urlLooksLikeImageFast(urlString: String): Boolean {
        if (isGeneratedLetterFaviconURL(urlString)) return false
        val lower = urlString.lowercase(Locale.US)
        if (extensionLooksLikeImage(lower)) return true
        val conn = open(urlString, "HEAD") ?: return false
        return try {
            val code = conn.responseCode
            if (code !in 200..299) return false
            val type = (conn.contentType ?: "").lowercase(Locale.US)
            "image" in type || "svg" in type
        } catch (_: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }

    private fun extensionLooksLikeImage(lower: String): Boolean =
        lower.endsWith(".ico") ||
            lower.endsWith(".png") ||
            lower.endsWith(".jpg") ||
            lower.endsWith(".jpeg") ||
            lower.endsWith(".webp") ||
            lower.endsWith(".svg") ||
            lower.endsWith(".gif")

    private fun httpGetText(urlString: String, maxBytes: Int): String? {
        val conn = open(urlString, "GET") ?: return null
        return try {
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { input ->
                val buf = ByteArray(maxBytes)
                var off = 0
                while (off < maxBytes) {
                    val n = input.read(buf, off, maxBytes - off)
                    if (n <= 0) break
                    off += n
                }
                String(buf, 0, off, Charsets.UTF_8)
            }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun open(urlString: String, method: String): HttpURLConnection? =
        runCatching {
            (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_MS
                readTimeout = READ_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 DiveHub/1.0")
            }
        }.getOrNull()
}
