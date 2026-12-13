package app.dview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteUrlsTest {
    @Test
    fun normalizeAddsHttpsAndPath() {
        assertEquals("https://metrotransit.org/", SiteUrls.normalize("metrotransit.org"))
        assertEquals("https://metrotransit.org/", SiteUrls.normalize("  MetroTransit.org  "))
        assertEquals("https://example.com/stops?id=4", SiteUrls.normalize("example.com/stops?id=4"))
        assertEquals("https://example.com/?q=1", SiteUrls.normalize("example.com?q=1"))
    }

    @Test
    fun normalizeUpgradesHttp() {
        assertEquals("https://example.com/a", SiteUrls.normalize("http://example.com/a"))
        assertEquals("https://example.com/", SiteUrls.normalize("HTTPS://example.com:443"))
        assertEquals("https://example.com:8443/", SiteUrls.normalize("example.com:8443"))
    }

    @Test
    fun normalizeRejectsNonWebsites() {
        assertNull(SiteUrls.normalize(""))
        assertNull(SiteUrls.normalize("not a site"))
        assertNull(SiteUrls.normalize("localhost"))
        assertNull(SiteUrls.normalize("javascript:alert(1)"))
        assertNull(SiteUrls.normalize("file:///sdcard/x.html"))
        assertNull(SiteUrls.normalize("ftp://example.com"))
        assertNull(SiteUrls.normalize("user@example.com"))
        assertNull(SiteUrls.normalize("example.com:99999"))
        assertNull(SiteUrls.normalize("-bad-.com"))
    }

    @Test
    fun normalizeConvertsInternationalNames() {
        assertEquals("https://xn--mnchen-3ya.de/", SiteUrls.normalize("münchen.de"))
    }

    @Test
    fun siteDomainGroupsSubdomains() {
        assertEquals("metrotransit.org", SiteUrls.siteDomain("www.metrotransit.org"))
        assertEquals("metrotransit.org", SiteUrls.siteDomain("app.metrotransit.org"))
        assertEquals("tfl.gov.uk", SiteUrls.siteDomain("api.tfl.gov.uk"))
        assertEquals("example.com.au", SiteUrls.siteDomain("www.example.com.au"))
        assertEquals("alice.github.io", SiteUrls.siteDomain("alice.github.io"))
        assertEquals("example.de", SiteUrls.siteDomain("www.example.de"))
    }

    @Test
    fun onlySavedSitesAreAllowed() {
        val sites = listOf("https://www.metrotransit.org/", "https://weather.gov/")
        assertEquals(NavDecision.Allow(), SiteUrls.decide("https://metrotransit.org/routes", sites))
        assertEquals(NavDecision.Allow(), SiteUrls.decide("https://maps.metrotransit.org/", sites))
        assertEquals(NavDecision.Allow(), SiteUrls.decide("https://forecast.weather.gov/x", sites))
        assertEquals(NavDecision.Block, SiteUrls.decide("https://www.google.com/search?q=x", sites))
        assertEquals(NavDecision.Block, SiteUrls.decide("https://evilmetrotransit.org/", sites))
        assertEquals(NavDecision.Block, SiteUrls.decide("https://metrotransit.org.evil.com/", sites))
        assertEquals(NavDecision.Block, SiteUrls.decide("intent://scan/#Intent;scheme=zxing;end", sites))
        assertEquals(NavDecision.Block, SiteUrls.decide("market://details?id=x", sites))
        assertEquals(NavDecision.Block, SiteUrls.decide("data:text/html,hi", sites))
        assertEquals(NavDecision.Block, SiteUrls.decide("file:///etc/hosts", sites))
        assertEquals(NavDecision.Allow(), SiteUrls.decide("about:blank", sites))
    }

    @Test
    fun sharedHostingDoesNotAllowNeighbours() {
        val sites = listOf("https://alice.github.io/")
        assertEquals(NavDecision.Allow(), SiteUrls.decide("https://alice.github.io/page", sites))
        assertEquals(NavDecision.Block, SiteUrls.decide("https://bob.github.io/", sites))
    }

    @Test
    fun httpLinksToSavedSitesAreUpgraded() {
        val sites = listOf("https://example.com/")
        assertEquals(NavDecision.Upgrade("https://example.com/a"), SiteUrls.decide("http://example.com/a", sites))
        assertEquals(NavDecision.Block, SiteUrls.decide("http://other.com/", sites))
    }

    @Test
    fun phoneAndMailLinksAreHandedOff() {
        val sites = listOf("https://example.com/")
        assertTrue(SiteUrls.decide("tel:+15551234", sites) is NavDecision.HandOff)
        assertTrue(SiteUrls.decide("mailto:help@example.com", sites) is NavDecision.HandOff)
        assertTrue(SiteUrls.decide("geo:0,0?q=station", sites) is NavDecision.HandOff)
    }

    @Test
    fun nothingIsAllowedWithoutSites() {
        assertFalse(SiteUrls.belongsToSites("https://example.com/", emptyList()))
    }

    @Test
    fun fallbackNameUsesTheSiteLabel() {
        assertEquals("Metrotransit", SiteUrls.fallbackName("https://www.metrotransit.org/"))
        assertEquals("Tfl", SiteUrls.fallbackName("https://tfl.gov.uk/"))
    }

    @Test
    fun theSiteMaySendYouElsewhereButTappedLinksMayNot() {
        val rules = AllowRules(listOf("https://mybank.com/"))
        val signIn = "https://login.bankprovider.com/start"
        assertEquals(NavDecision.Block, SiteUrls.decide(signIn, rules, automatic = false))
        assertEquals(NavDecision.Allow("login.bankprovider.com"), SiteUrls.decide(signIn, rules, automatic = true))
        assertEquals(
            NavDecision.Upgrade("https://pay.example.net/x", "pay.example.net"),
            SiteUrls.decide("http://pay.example.net/x", rules, automatic = true),
        )
        // Even automatically, only web addresses: no app links or files.
        assertEquals(NavDecision.Block, SiteUrls.decide("intent://x#Intent;end", rules, automatic = true))
        assertEquals(NavDecision.Block, SiteUrls.decide("file:///sdcard/a", rules, automatic = true))
        // Already-allowed addresses are not remembered again.
        assertEquals(NavDecision.Allow(), SiteUrls.decide("https://www.mybank.com/", rules, automatic = true))
    }

    @Test
    fun hostsFromThisVisitStayAllowed() {
        val rules = AllowRules(listOf("https://mybank.com/"), visitHosts = listOf("login.bankprovider.com"))
        assertEquals(NavDecision.Allow(), SiteUrls.decide("https://login.bankprovider.com/next", rules))
        assertEquals(NavDecision.Block, SiteUrls.decide("https://bankprovider.com/", rules))
    }

    @Test
    fun extraDomainsAreAllowedWithSubdomains() {
        val site = Site("1", "Bank", "https://mybank.com/", extraDomains = listOf("bankprovider.com"))
        val rules = AllowRules.of(listOf(site))
        assertEquals(NavDecision.Allow(), SiteUrls.decide("https://login.bankprovider.com/", rules))
        assertEquals(NavDecision.Allow(), SiteUrls.decide("https://bankprovider.com/", rules))
        assertEquals(NavDecision.Block, SiteUrls.decide("https://notbankprovider.com/", rules))
    }

    @Test
    fun normalizeDomainAcceptsHostsUrlsAndWildcards() {
        assertEquals("login.example.com", SiteUrls.normalizeDomain("login.example.com"))
        assertEquals("login.example.com", SiteUrls.normalizeDomain("https://Login.Example.com/start?x=1"))
        assertEquals("example.com", SiteUrls.normalizeDomain("*.example.com"))
        assertNull(SiteUrls.normalizeDomain("not a domain"))
    }

    @Test
    fun incomingLinksMustBeWebLinks() {
        assertEquals("https://example.com/a?b=1#c", SiteUrls.incomingLink("https://example.com/a?b=1#c"))
        assertEquals("https://example.com/a", SiteUrls.incomingLink("http://example.com/a"))
        assertNull(SiteUrls.incomingLink("example.com"))
        assertNull(SiteUrls.incomingLink("http://192.168.1.1/admin"))
        assertNull(SiteUrls.incomingLink("file:///sdcard/x.html"))
        assertNull(SiteUrls.incomingLink("intent://x#Intent;end"))
        assertNull(SiteUrls.incomingLink(null))
    }

    @Test
    fun findsTheLinkInSharedText() {
        assertEquals("https://example.com/story", SiteUrls.linkFromText("Look at this: https://example.com/story."))
        assertEquals("https://example.com/a", SiteUrls.linkFromText("(see http://example.com/a)"))
        assertNull(SiteUrls.linkFromText("no link here"))
    }

    @Test
    fun displayHostDropsWww() {
        assertEquals("theguardian.com", SiteUrls.displayHost("https://www.theguardian.com/x"))
    }
}
