package app.dview

import android.content.Context
import android.graphics.Bitmap
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * One saved website. [iconStamp] is 0 when no logo is stored, and changes whenever it is replaced.
 * [extraDomains] are other hosts the site needs (for example its sign-in page), allowed with
 * their subdomains.
 */
data class Site(
    val id: String,
    val name: String,
    val url: String,
    val iconStamp: Long = 0L,
    val extraDomains: List<String> = emptyList(),
)

/**
 * Keeps the (at most five) saved sites in app-private storage. Logos are PNG files in
 * the app's private files folder. Nothing is backed up or transferred (see backup rules).
 */
class SiteStore(context: Context) {
    private val prefs = context.getSharedPreferences("sites", Context.MODE_PRIVATE)
    private val iconDir = File(context.filesDir, "icons").apply { mkdirs() }
    private val _sites = MutableStateFlow(load())
    val sites: StateFlow<List<Site>> = _sites.asStateFlow()

    val isFull: Boolean get() = _sites.value.size >= SiteUrls.MAX_SITES

    fun get(id: String): Site? = _sites.value.firstOrNull { it.id == id }

    /** Adds a site, or returns null when five are already saved. */
    @Synchronized
    fun add(name: String, url: String): Site? {
        if (isFull) return null
        val site = Site(id = UUID.randomUUID().toString(), name = name, url = url)
        save(_sites.value + site)
        return site
    }

    @Synchronized
    fun update(id: String, name: String, url: String) {
        save(_sites.value.map { if (it.id == id) it.copy(name = name, url = url) else it })
    }

    @Synchronized
    fun remove(id: String) {
        iconFile(id).delete()
        save(_sites.value.filterNot { it.id == id })
    }

    /** Moves a site one place earlier (-1) or later (+1) on the home screen. */
    @Synchronized
    fun move(id: String, delta: Int) {
        val list = _sites.value.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        list.add(to, list.removeAt(from))
        save(list)
    }

    @Synchronized
    fun setExtraDomains(id: String, domains: List<String>) {
        val clean = domains.map { it.lowercase() }.distinct().take(MAX_EXTRA_DOMAINS)
        save(_sites.value.map { if (it.id == id) it.copy(extraDomains = clean) else it })
    }

    fun iconFile(id: String): File = File(iconDir, "$id.png")

    /** Stores [bitmap] as the site's logo (scaled to at most 256 px). */
    @Synchronized
    fun saveIcon(id: String, bitmap: Bitmap) {
        if (get(id) == null) return
        val scaled = scaleDown(bitmap, 256)
        val tmp = File(iconDir, "$id.tmp")
        tmp.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!tmp.renameTo(iconFile(id))) {
            tmp.delete()
            return
        }
        val stamp = System.currentTimeMillis()
        save(_sites.value.map { if (it.id == id) it.copy(iconStamp = stamp) else it })
    }

    @Synchronized
    fun clearIcon(id: String) {
        iconFile(id).delete()
        save(_sites.value.map { if (it.id == id) it.copy(iconStamp = 0L) else it })
    }

    private fun scaleDown(bitmap: Bitmap, max: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= max) return bitmap
        val scale = max.toFloat() / largest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }

    private fun load(): List<Site> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val url = o.optString("url").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val stamp = o.optLong("iconStamp", 0L)
                val extra = o.optJSONArray("extra")
                val extraDomains = if (extra == null) emptyList() else {
                    (0 until extra.length()).mapNotNull { j -> extra.optString(j).takeIf { it.isNotEmpty() } }
                }
                Site(
                    id = id,
                    name = o.optString("name").ifEmpty { SiteUrls.fallbackName(url) },
                    url = url,
                    iconStamp = if (stamp != 0L && iconFile(id).exists()) stamp else 0L,
                    extraDomains = extraDomains.take(MAX_EXTRA_DOMAINS),
                )
            }.take(SiteUrls.MAX_SITES)
        }.getOrDefault(emptyList())
    }

    private fun save(list: List<Site>) {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("url", it.url)
                    .put("iconStamp", it.iconStamp)
                    .put("extra", JSONArray(it.extraDomains)),
            )
        }
        prefs.edit { putString(KEY, array.toString()) }
        _sites.value = list
    }

    companion object {
        const val MAX_EXTRA_DOMAINS = 10
        private const val KEY = "list"

        @Volatile private var instance: SiteStore? = null

        /** The one store the whole app shares, so the home screen and the link screen stay in step. */
        /** Tests only: forget the shared store so the next [get] reads storage again. */
        internal fun resetForTests() {
            instance = null
        }

        fun get(context: Context): SiteStore =
            instance ?: synchronized(this) {
                instance ?: SiteStore(context.applicationContext).also { instance = it }
            }
    }
}
