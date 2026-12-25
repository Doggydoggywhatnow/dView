package app.dview

import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LinkActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun freshStore() = SiteStore.resetForTests()

    private fun open(intent: Intent) =
        ActivityScenario.launch<LinkActivity>(intent.setClass(ApplicationProvider.getApplicationContext(), LinkActivity::class.java))

    @Test
    fun opensAWebLinkWithItsHostAsTitle() {
        open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com/story"))).use {
            compose.onNodeWithText("example.com").assertIsDisplayed()
            compose.onNodeWithContentDescription("Close").assertIsDisplayed()
        }
    }

    @Test
    fun opensALinkFromSharedText() {
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "read https://news.example.org/a")
        open(share).use {
            compose.onNodeWithText("news.example.org").assertIsDisplayed()
        }
    }

    @Test
    fun usesTheSavedSiteForItsLinks() {
        SiteStore.get(ApplicationProvider.getApplicationContext()).add("Metro Transit", "https://www.metrotransit.org/")
        open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.metrotransit.org/routes/5"))).use {
            compose.onNodeWithText("Metro Transit").assertIsDisplayed()
        }
    }

    @Test
    fun refusesLocalAddresses() {
        open(Intent(Intent.ACTION_VIEW, Uri.parse("http://192.168.1.1/"))).use {
            compose.onNodeWithText("dView can't open this", substring = true).assertIsDisplayed()
        }
    }

    /**
     * With WRAP_CONTENT the WebView tells pages its viewport is 0 high, so anything sized in vh
     * (the route maps on hta.org are 90vh) collapses and is invisible.
     */
    @Test
    fun webViewFillsTheScreenSoPagesGetARealViewportHeight() {
        open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.hta.org/agencies/redwood-transit-system"))).use { scenario ->
            compose.waitForIdle()
            scenario.onActivity { activity ->
                val webView = checkNotNull(findWebView(activity.window.decorView)) { "no WebView on screen" }
                assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, webView.layoutParams.width)
                assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, webView.layoutParams.height)
            }
        }
    }

    private fun findWebView(view: View): WebView? = when (view) {
        is WebView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findWebView(view.getChildAt(it)) }
        else -> null
    }
}
