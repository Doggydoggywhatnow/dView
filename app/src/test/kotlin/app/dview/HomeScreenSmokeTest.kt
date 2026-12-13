package app.dview

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeScreenSmokeTest {
    @get:Rule(order = 0)
    val resetStore = object : org.junit.rules.ExternalResource() {
        override fun before() = SiteStore.resetForTests()
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun emptyHomeOffersToAddASite() {
        compose.onNodeWithText("Add site").assertIsDisplayed()
        compose.onNodeWithText("Add site").performClick()
        compose.onNodeWithText("Add a website").assertIsDisplayed()
    }
}
