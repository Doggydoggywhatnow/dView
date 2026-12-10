package app.dview

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SiteStoreTest {
    private fun newStore() = SiteStore(ApplicationProvider.getApplicationContext())

    @Test
    fun keepsAtMostFiveSites() {
        val store = newStore()
        repeat(5) { assertTrue(store.add("Site $it", "https://site$it.com/") != null) }
        assertTrue(store.isFull)
        assertNull(store.add("Sixth", "https://six.com/"))
        assertEquals(5, store.sites.value.size)
    }

    @Test
    fun survivesRestartAndKeepsOrder() {
        val store = newStore()
        val a = store.add("A", "https://a.com/")!!
        val b = store.add("B", "https://b.com/")!!
        store.move(b.id, -1)
        store.update(a.id, "Alpha", "https://alpha.com/")
        val reloaded = newStore().sites.value
        assertEquals(listOf("B", "Alpha"), reloaded.map { it.name })
        assertEquals("https://alpha.com/", reloaded[1].url)
    }

    @Test
    fun storesAndRemovesLogos() {
        val store = newStore()
        val site = store.add("A", "https://a.com/")!!
        store.saveIcon(site.id, Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888))
        val saved = store.get(site.id)!!
        assertNotEquals(0L, saved.iconStamp)
        assertTrue(store.iconFile(site.id).exists())
        store.remove(site.id)
        assertFalse(store.iconFile(site.id).exists())
        assertTrue(store.sites.value.isEmpty())
    }

    @Test
    fun keepsExtraDomains() {
        val store = newStore()
        val site = store.add("Bank", "https://mybank.com/")!!
        store.setExtraDomains(site.id, listOf("Login.BankProvider.com", "login.bankprovider.com", "pay.example.net"))
        assertEquals(listOf("login.bankprovider.com", "pay.example.net"), newStore().get(site.id)!!.extraDomains)
    }
}
