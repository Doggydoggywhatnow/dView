package app.dview

import org.json.JSONObject
import java.net.URI

/** A possible logo for a site: where it is and how large it claims to be (in pixels). */
data class IconCandidate(val url: String, val size: Int)

/**
 * Reads a site's logo addresses and name out of its home page HTML and web-app manifest.
 * Deliberately simple tag scanning: it only needs <link>, <meta> and <title>.
 */
object PageParser {
    private val LINK_TAG = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val META_TAG = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val TITLE = Regex("<title\\b[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ATTRIBUTE = Regex("([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))")
    private val SIZE = Regex("(\\d+)\\s*[xX]\\s*(\\d+)")
    private val NUMERIC_ENTITY = Regex("&#(x?)([0-9a-fA-F]+);")

    private const val APPLE_TOUCH_DEFAULT = 180
    private const val FAVICON_DEFAULT = 32

    /** Logo candidates declared in the page, largest first, followed by the usual fallbacks. */
    fun iconCandidates(html: String, pageUrl: String): List<IconCandidate> {
        val found = mutableListOf<IconCandidate>()
        for (tag in LINK_TAG.findAll(html)) {
            val attrs = attributes(tag.value)
            val rel = attrs["rel"]?.lowercase()?.split(Regex("\\s+")) ?: continue
            val href = attrs["href"]?.takeIf { it.isNotBlank() } ?: continue
            val isApple = rel.any { it.startsWith("apple-touch-icon") }
            val isIcon = "icon" in rel
            if (!isApple && !isIcon) continue
            if (isSvg(href, attrs["type"])) continue
            val url = resolve(pageUrl, href) ?: continue
            val declared = largestSize(attrs["sizes"])
            val size = declared ?: if (isApple) APPLE_TOUCH_DEFAULT else FAVICON_DEFAULT
            found += IconCandidate(url, size)
        }
        val origin = originOf(pageUrl)
        if (origin != null) {
            found += IconCandidate("$origin/apple-touch-icon.png", APPLE_TOUCH_DEFAULT - 1)
            found += IconCandidate("$origin/favicon.ico", FAVICON_DEFAULT - 1)
        }
        return found.distinctBy { it.url }.sortedByDescending { it.size }
    }

    /** Address of the page's web-app manifest, if it declares one. */
    fun manifestUrl(html: String, pageUrl: String): String? =
        LINK_TAG.findAll(html)
            .map { attributes(it.value) }
            .firstOrNull { attrs -> attrs["rel"]?.lowercase()?.split(Regex("\\s+"))?.contains("manifest") == true }
            ?.get("href")
            ?.let { resolve(pageUrl, it) }

    /** Icons listed in a web-app manifest (JSON), resolved against the manifest's address. */
    fun manifestIcons(json: String, manifestUrl: String): List<IconCandidate> {
        val icons = runCatching { JSONObject(json).optJSONArray("icons") }.getOrNull() ?: return emptyList()
        val result = mutableListOf<IconCandidate>()
        for (i in 0 until icons.length()) {
            val icon = icons.optJSONObject(i) ?: continue
            val src = icon.optString("src").takeIf { it.isNotBlank() } ?: continue
            if (isSvg(src, icon.optString("type"))) continue
            // "monochrome" icons are single-colour silhouettes meant for tinting: poor as a logo.
            if (icon.optString("purpose").contains("monochrome")) continue
            val url = resolve(manifestUrl, src) ?: continue
            result += IconCandidate(url, largestSize(icon.optString("sizes")) ?: 0)
        }
        return result
    }

    /** A short name for the site from its page: og:site_name, application-name, then <title>. */
    fun siteName(html: String): String? {
        val metas = META_TAG.findAll(html).map { attributes(it.value) }.toList()
        fun meta(key: String) = metas.firstOrNull {
            it["property"].equals(key, ignoreCase = true) || it["name"].equals(key, ignoreCase = true)
        }?.get("content")?.let(::clean)?.takeIf { it.isNotEmpty() }

        meta("og:site_name")?.let { return it }
        meta("application-name")?.let { return it }
        val title = TITLE.find(html)?.groupValues?.get(1)?.let(::clean)?.takeIf { it.isNotEmpty() } ?: return null
        // "Trip planner | Metro Transit" -> the site's own name is usually the last part.
        val parts = title.split(" | ", " - ", " – ", " — ", " · ", " :: ").map { it.trim() }.filter { it.isNotEmpty() }
        val best = if (parts.size > 1) parts.last() else title
        return best.takeIf { it.length <= 40 } ?: (best.take(37).trimEnd() + "…")
    }

    internal fun attributes(tag: String): Map<String, String> =
        ATTRIBUTE.findAll(tag).associate { m ->
            val value = m.groups[3]?.value ?: m.groups[4]?.value ?: m.groups[5]?.value ?: ""
            m.groupValues[1].lowercase() to decodeEntities(value)
        }

    internal fun largestSize(sizes: String?): Int? {
        if (sizes.isNullOrBlank()) return null
        return SIZE.findAll(sizes).map { minOf(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }.maxOrNull()
    }

    private fun isSvg(href: String, type: String?): Boolean =
        type?.contains("svg", ignoreCase = true) == true ||
            href.substringBefore('?').substringBefore('#').endsWith(".svg", ignoreCase = true) ||
            href.startsWith("data:image/svg", ignoreCase = true)

    /** Resolves [href] against [base]; only https results are kept (the app allows no other). */
    internal fun resolve(base: String, href: String): String? {
        val trimmed = href.trim()
        if (trimmed.startsWith("data:", ignoreCase = true)) return null
        val resolved = runCatching { URI(base).resolve(trimmed.replace(" ", "%20")).toString() }.getOrNull() ?: return null
        return when {
            resolved.startsWith("https://", ignoreCase = true) -> resolved
            resolved.startsWith("http://", ignoreCase = true) -> "https://" + resolved.substring(7)
            else -> null
        }
    }

    private fun originOf(url: String): String? = runCatching {
        val uri = URI(url)
        val host = uri.host ?: return null
        val port = if (uri.port == -1) "" else ":${uri.port}"
        "https://$host$port"
    }.getOrNull()

    private fun clean(text: String): String =
        decodeEntities(text).replace(Regex("\\s+"), " ").trim()

    internal fun decodeEntities(text: String): String {
        if ('&' !in text) return text
        val numeric = NUMERIC_ENTITY.replace(text) { m ->
            val code = if (m.groupValues[1].isNotEmpty()) m.groupValues[2].toIntOrNull(16) else m.groupValues[2].toIntOrNull()
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
        }
        return numeric
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
    }
}
