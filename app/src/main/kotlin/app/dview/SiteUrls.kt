package app.dview

import java.net.IDN
import java.net.URI

/** What the viewer does with a page navigation. */
sealed interface NavDecision {
    /** One of the saved sites (or a blank page): load it here. */
    data object Allow : NavDecision

    /** A saved site linked over plain http: load the https version instead. */
    data class Upgrade(val url: String) : NavDecision

    /** A phone number, email address, text message or map location: hand it to the matching app. */
    data class HandOff(val url: String) : NavDecision

    /** Anything else (other websites, app links, files): not opened at all. */
    data object Block : NavDecision
}

/** Pure address rules, kept free of Android classes so they can be unit tested. */
object SiteUrls {
    const val MAX_SITES = 5

    private val HAND_OFF_SCHEMES = setOf("tel", "mailto", "sms", "smsto", "geo")

    // Second-level labels under a country code that are not themselves a site
    // (example.co.uk, example.com.au, city.gov.uk ...).
    private val COUNTRY_SECOND_LEVEL = setOf(
        "ac", "co", "com", "edu", "go", "gob", "gouv", "gov", "govt", "ltd", "mil",
        "ne", "net", "nhs", "nic", "nom", "or", "org", "plc", "sch",
    )

    // Hosting platforms where every subdomain belongs to someone different.
    private val SHARED_HOSTING = setOf(
        "github.io", "gitlab.io", "netlify.app", "vercel.app", "pages.dev", "web.app",
        "firebaseapp.com", "appspot.com", "herokuapp.com", "azurewebsites.net",
        "blogspot.com", "wordpress.com", "substack.com", "tumblr.com", "neocities.org",
        "wixsite.com", "squarespace.com", "carrd.co", "glitch.me", "onrender.com",
    )

    private val LABEL = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$")

    /**
     * Turns what someone typed ("metrotransit.org", "http://example.com/stops") into an https
     * address, or returns null if it cannot be a website. Plain http is always upgraded: the app
     * does not allow unencrypted traffic.
     */
    fun normalize(input: String): String? {
        val text = input.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        val lower = text.lowercase()
        val withoutScheme = when {
            lower.startsWith("https://") -> text.substring(8)
            lower.startsWith("http://") -> text.substring(7)
            "://" in text || lower.startsWith("javascript:") || lower.startsWith("file:") -> return null
            else -> text
        }
        val authorityEnd = withoutScheme.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) withoutScheme.length else it }
        val authority = withoutScheme.substring(0, authorityEnd)
        val rest = withoutScheme.substring(authorityEnd)
        if (authority.isEmpty() || '@' in authority) return null

        val hostPart = authority.substringBefore(':')
        val portPart = authority.substringAfter(':', "")
        val host = runCatching { IDN.toASCII(hostPart.trimEnd('.'), IDN.ALLOW_UNASSIGNED) }
            .getOrNull()?.lowercase() ?: return null
        if (!isValidHost(host)) return null
        val port = when {
            portPart.isEmpty() -> ""
            portPart.all { it.isDigit() } && portPart.length <= 5 && portPart.toInt() in 1..65535 ->
                if (portPart.toInt() == 443) "" else ":${portPart.toInt()}"
            else -> return null
        }
        val path = if (rest.isEmpty() || rest.startsWith("?") || rest.startsWith("#")) "/$rest" else rest
        val result = "https://$host$port$path"
        return runCatching { URI(result) }.getOrNull()?.let { result }
    }

    fun isValidHost(host: String): Boolean {
        if (host.length > 253) return false
        val labels = host.split('.')
        if (labels.size < 2) return false
        if (labels.any { !LABEL.matches(it) }) return false
        val tld = labels.last()
        return tld.startsWith("xn--") || tld.all { it in 'a'..'z' }
    }

    /** Lower-case host of an address, or null if it has none. */
    fun hostOf(url: String): String? =
        runCatching { URI(url).host }.getOrNull()?.lowercase()?.trimEnd('.')

    private fun schemeOf(url: String): String? =
        url.substringBefore(':', "").lowercase().takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c in "+-." } }

    /**
     * The part of a host that identifies the site: "www.metrotransit.org" and
     * "app.metrotransit.org" both give "metrotransit.org"; "tfl.gov.uk" stays "tfl.gov.uk".
     * This is a small heuristic, not the full public-suffix list.
     */
    fun siteDomain(host: String): String {
        val labels = host.lowercase().trimEnd('.').split('.')
        if (labels.size <= 2) return labels.joinToString(".")
        val lastTwo = labels.takeLast(2).joinToString(".")
        val takeThree = lastTwo in SHARED_HOSTING ||
            (labels.last().length == 2 && labels[labels.size - 2] in COUNTRY_SECOND_LEVEL)
        return if (takeThree) labels.takeLast(3).joinToString(".") else lastTwo
    }

    /** True when [url] belongs to one of the saved site addresses. */
    fun belongsToSites(url: String, siteUrls: Collection<String>): Boolean {
        val host = hostOf(url) ?: return false
        val domains = siteUrls.mapNotNull { hostOf(it)?.let(::siteDomain) }
        return domains.any { host == it || host.endsWith(".$it") }
    }

    /** Decides what happens when a page tries to navigate (link, redirect, script) to [url]. */
    fun decide(url: String, siteUrls: Collection<String>): NavDecision {
        val scheme = schemeOf(url) ?: return NavDecision.Block
        return when (scheme) {
            "https" -> if (belongsToSites(url, siteUrls)) NavDecision.Allow else NavDecision.Block
            "http" -> if (belongsToSites(url, siteUrls)) NavDecision.Upgrade("https" + url.substring(4)) else NavDecision.Block
            "about" -> if (url.equals("about:blank", ignoreCase = true)) NavDecision.Allow else NavDecision.Block
            in HAND_OFF_SCHEMES -> NavDecision.HandOff(url)
            else -> NavDecision.Block
        }
    }

    /** A short default name for a site when the page offers none: "metrotransit.org" gives "Metrotransit". */
    fun fallbackName(url: String): String {
        val host = hostOf(url) ?: return url
        val label = siteDomain(host).substringBefore('.')
        return label.replaceFirstChar { it.uppercase() }
    }
}
