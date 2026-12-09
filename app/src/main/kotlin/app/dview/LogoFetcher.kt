package app.dview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.WebSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** What could be learned about a site from its home page. */
data class PageInfo(val name: String?, val logo: Bitmap?)

/**
 * Downloads a site's home page to find its name and best logo (web-app manifest icons,
 * apple-touch-icon, then favicon). Only https is used, and only the site's own addresses
 * that its page points to are requested.
 */
class LogoFetcher(private val context: Context) {
    private val userAgent: String by lazy {
        runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault("Mozilla/5.0 (Linux; Android) dView")
    }

    suspend fun fetch(siteUrl: String): PageInfo = withContext(Dispatchers.IO) {
        val page = runCatching { download(siteUrl, MAX_PAGE_BYTES) }.getOrNull()
        val html = page?.let { String(it.bytes, Charsets.UTF_8) }
        val pageUrl = page?.finalUrl ?: siteUrl

        val candidates = buildList {
            if (html != null) {
                PageParser.manifestUrl(html, pageUrl)?.let { manifestUrl ->
                    runCatching { download(manifestUrl, MAX_MANIFEST_BYTES) }.getOrNull()?.let {
                        addAll(PageParser.manifestIcons(String(it.bytes, Charsets.UTF_8), it.finalUrl))
                    }
                }
                addAll(PageParser.iconCandidates(html, pageUrl))
            } else {
                addAll(PageParser.iconCandidates("", siteUrl))
            }
        }.distinctBy { it.url }.sortedByDescending { it.size }

        PageInfo(name = html?.let(PageParser::siteName), logo = bestLogo(candidates))
    }

    /** Tries the candidates from largest down and keeps the first good-sized image. */
    private fun bestLogo(candidates: List<IconCandidate>): Bitmap? {
        var best: Bitmap? = null
        for (candidate in candidates.take(MAX_ATTEMPTS)) {
            val bitmap = runCatching { download(candidate.url, MAX_ICON_BYTES) }.getOrNull()?.let {
                BitmapFactory.decodeByteArray(it.bytes, 0, it.bytes.size)
            } ?: continue
            if (minOf(bitmap.width, bitmap.height) >= GOOD_SIZE) return bitmap
            if (best == null || bitmap.width > best.width) best = bitmap
        }
        return best
    }

    private class Downloaded(val bytes: ByteArray, val finalUrl: String)

    private fun download(url: String, limit: Int): Downloaded {
        var current = url
        repeat(MAX_REDIRECTS) {
            if (!current.startsWith("https://", ignoreCase = true)) throw IOException("not https")
            val connection = URL(current).openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.setRequestProperty("User-Agent", userAgent)
                connection.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/manifest+json,image/*;q=0.9,*/*;q=0.8")
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location") ?: throw IOException("redirect without location")
                    current = PageParser.resolve(current, location) ?: throw IOException("bad redirect")
                    return@repeat
                }
                if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
                return Downloaded(connection.inputStream.use { readLimited(it, limit) }, current)
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("too many redirects")
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val read = input.read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private companion object {
        const val TIMEOUT_MS = 10_000
        const val MAX_REDIRECTS = 5
        const val MAX_ATTEMPTS = 6
        const val GOOD_SIZE = 96
        const val MAX_PAGE_BYTES = 768 * 1024
        const val MAX_MANIFEST_BYTES = 256 * 1024
        const val MAX_ICON_BYTES = 2 * 1024 * 1024
    }
}
