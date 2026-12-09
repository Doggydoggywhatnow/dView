package app.dview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Robolectric only because org.json is part of the Android framework.
@RunWith(RobolectricTestRunner::class)
class PageParserTest {
    private val html = """
        <html><head>
        <title>Trip planner | Metro Transit</title>
        <link rel="icon" href="/favicon-32.png" sizes="32x32">
        <LINK REL='apple-touch-icon' HREF='/img/touch.png'>
        <link rel="icon" type="image/svg+xml" href="/logo.svg">
        <link rel="shortcut icon" href="https://cdn.example.net/fav.ico?v=1&amp;x=2">
        <link rel="manifest" href="/site.webmanifest">
        </head></html>
    """.trimIndent()

    @Test
    fun findsIconsLargestFirstAndSkipsSvg() {
        val icons = PageParser.iconCandidates(html, "https://www.metrotransit.org/home")
        val urls = icons.map { it.url }
        assertEquals("https://www.metrotransit.org/img/touch.png", urls.first())
        assertTrue("https://www.metrotransit.org/favicon-32.png" in urls)
        assertTrue("https://cdn.example.net/fav.ico?v=1&x=2" in urls)
        assertTrue("https://www.metrotransit.org/apple-touch-icon.png" in urls)
        assertTrue(urls.none { it.endsWith(".svg") })
    }

    @Test
    fun readsManifestIcons() {
        assertEquals("https://www.metrotransit.org/site.webmanifest", PageParser.manifestUrl(html, "https://www.metrotransit.org/"))
        val json = """{"icons":[{"src":"a-192.png","sizes":"192x192"},{"src":"b.svg","sizes":"any"},
            {"src":"/m.png","sizes":"512x512","purpose":"monochrome"},{"src":"c-512.png","sizes":"512x512"}]}"""
        val icons = PageParser.manifestIcons(json, "https://www.metrotransit.org/static/site.webmanifest")
        assertEquals(
            listOf("https://www.metrotransit.org/static/a-192.png", "https://www.metrotransit.org/static/c-512.png"),
            icons.map { it.url },
        )
        assertEquals(512, icons[1].size)
    }

    @Test
    fun picksTheSiteName() {
        assertEquals("Metro Transit", PageParser.siteName(html))
        assertEquals("Ville & Co", PageParser.siteName("<meta property=\"og:site_name\" content=\"Ville &amp; Co\"><title>x</title>"))
        assertEquals("Weather", PageParser.siteName("<title>\n  Weather\n</title>"))
        assertNull(PageParser.siteName("<p>no title</p>"))
    }

    @Test
    fun resolvesOnlyToHttps() {
        assertEquals("https://a.com/x.png", PageParser.resolve("https://a.com/b/", "/x.png"))
        assertEquals("https://cdn.a.com/x.png", PageParser.resolve("https://a.com/", "//cdn.a.com/x.png"))
        assertEquals("https://a.com/x.png", PageParser.resolve("https://a.com/", "http://a.com/x.png"))
        assertNull(PageParser.resolve("https://a.com/", "data:image/png;base64,AAAA"))
        assertNull(PageParser.resolve("https://a.com/", "javascript:void(0)"))
    }
}
