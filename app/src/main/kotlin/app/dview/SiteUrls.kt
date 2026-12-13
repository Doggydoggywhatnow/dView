package app.dview

import java.net.IDN
import java.net.URI

/** What the viewer does with a page navigation. */
sealed interface NavDecision {
    /**
     * Allowed: load it here. [rememberHost] is set when the site itself sent you to a new
     * address (a redirect, for example to a sign-in page): that host stays allowed for the
     * rest of this visit.
     */
    data class Allow(val rememberHost: String? = null) : NavDecision

    /** An allowed address linked over plain http: load the https version instead. */
    data class Upgrade(val url: String, val rememberHost: String? = null) : NavDecision

    /** A phone number, email address, text message or map location: hand it to the matching app. */
    data class HandOff(val url: String) : NavDecision

    /** Anything else (other websites you tapped, app links, files): not opened at all. */
    data object Block : NavDecision
}

/**
 * Which hosts may be shown: the saved sites (with their subdomains), the extra domains added
 * to them, and the hosts the site itself sent you to during this visit.
 */
class AllowRules(
    siteUrls: Collection<String>,
    extraDomains: Collection<String> = emptyList(),
    visitHosts: Collection<String> = emptyList(),
) {
    private val domains: Set<String> =
        siteUrls.mapNotNull { SiteUrls.hostOf(it)?.let(SiteUrls::siteDomain) }.toSet() +
            extraDomains.map { it.lowercase() } +
            visitHosts.map { it.lowercase() }

    fun allows(host: String): Boolean = domains.any { host == it || host.endsWith(".$it") }

    companion object {
        fun of(sites: Collection<Site>, visitHosts: Collection<String> = emptyList()) =
            AllowRules(sites.map { it.url }, sites.flatMap { it.extraDomains }, visitHosts)
    }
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
    fun belongsToSites(url: String, siteUrls: Collection<String>): Boolean =
        hostOf(url)?.let { AllowRules(siteUrls).allows(it) } ?: false

    /**
     * Decides what happens when a page tries to navigate to [url]. [automatic] is true when
     * the site itself started it (a redirect, a script, a form it submits) rather than you
     * tapping a link: the site may take you to any https address then, so sign-in and
     * payment pages on other domains work.
     */
    fun decide(url: String, rules: AllowRules, automatic: Boolean = false): NavDecision {
        val scheme = schemeOf(url) ?: return NavDecision.Block
        return when (scheme) {
            "https", "http" -> {
                val host = hostOf(url)?.takeIf(::isValidHost) ?: return NavDecision.Block
                val remember = when {
                    rules.allows(host) -> null
                    automatic -> host
                    else -> return NavDecision.Block
                }
                if (scheme == "http") NavDecision.Upgrade("https" + url.substring(4), remember)
                else NavDecision.Allow(remember)
            }
            "about" -> if (url.equals("about:blank", ignoreCase = true)) NavDecision.Allow() else NavDecision.Block
            in HAND_OFF_SCHEMES -> NavDecision.HandOff(url)
            else -> NavDecision.Block
        }
    }

    fun decide(url: String, siteUrls: Collection<String>): NavDecision = decide(url, AllowRules(siteUrls))

    /**
     * Turns what someone typed as an extra domain ("login.example.com", "*.example.com",
     * "https://login.example.com/start") into a bare host, or null if it isn't one.
     */
    fun normalizeDomain(input: String): String? {
        val text = input.trim().removePrefix("*.").removePrefix(".")
        return normalize(text)?.let(::hostOf)
    }

    /**
     * A link another app asked dView to open (a tap in a message, or shared text), as an https
     * address; null when it isn't a website link dView can show.
     */
    fun incomingLink(raw: String?): String? {
        val text = raw?.trim() ?: return null
        val lower = text.lowercase()
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return null
        return normalize(text)
    }

    private val URL_IN_TEXT = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)

    /** The first web link in shared text ("Look at this: https://example.com/a."). */
    fun linkFromText(text: String?): String? {
        val match = text?.let { URL_IN_TEXT.find(it) }?.value ?: return null
        return incomingLink(match.trimEnd('.', ',', ')', '!', '?', ';', ':', ']'))
    }

    /** A short name for a link's site: "www.theguardian.com" gives "theguardian.com". */
    fun displayHost(url: String): String =
        hostOf(url)?.removePrefix("www.") ?: url

    /** A short default name for a site when the page offers none: "metrotransit.org" gives "Metrotransit". */
    fun fallbackName(url: String): String {
        val host = hostOf(url) ?: return url
        val label = siteDomain(host).substringBefore('.')
        return label.replaceFirstChar { it.uppercase() }
    }
}
