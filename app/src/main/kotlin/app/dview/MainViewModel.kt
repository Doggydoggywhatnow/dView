package app.dview

import android.app.Application
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.WebStorage
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface AddResult {
    data object Added : AddResult
    data object InvalidAddress : AddResult
    data object AlreadySaved : AddResult
    data object Full : AddResult
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val store = SiteStore.get(app)
    private val fetcher = LogoFetcher(app)

    val sites: StateFlow<List<Site>> = store.sites

    private val _adding = MutableStateFlow(false)
    /** True while a new site's name and logo are being looked up. */
    val adding: StateFlow<Boolean> = _adding.asStateFlow()

    private val _refreshing = MutableStateFlow<Set<String>>(emptySet())
    /** Sites whose logo is being downloaded right now. */
    val refreshing: StateFlow<Set<String>> = _refreshing.asStateFlow()

    private val _recentlyBlocked = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    /** Per site: addresses you tapped that were refused, newest first, so they can be allowed later. */
    val recentlyBlocked: StateFlow<Map<String, List<String>>> = _recentlyBlocked.asStateFlow()



    init {
        retryMissingLogos()
    }

    /** Validates and saves a new site, then looks up its name (if none was typed) and logo. */
    fun addSite(address: String, typedName: String, onDone: (AddResult) -> Unit) {
        val url = SiteUrls.normalize(address)
        when {
            url == null -> return onDone(AddResult.InvalidAddress)
            store.isFull -> return onDone(AddResult.Full)
            sites.value.any { sameSite(it.url, url) } -> return onDone(AddResult.AlreadySaved)
        }
        _adding.value = true
        viewModelScope.launch {
            val info = withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { runCatching { fetcher.fetch(url) }.getOrNull() }
            val name = typedName.trim().ifEmpty { info?.name ?: SiteUrls.fallbackName(url) }
            val site = store.add(name, url)
            if (site != null) {
                info?.logo?.let { store.saveIcon(site.id, it) }
                retriedThisSession += site.id
            }
            _adding.value = false
            onDone(if (site != null) AddResult.Added else AddResult.Full)
        }
    }

    /** Saves edits from the edit dialog; a new address also gets a fresh logo. */
    fun updateSite(id: String, name: String, address: String): AddResult {
        val site = store.get(id) ?: return AddResult.InvalidAddress
        val url = SiteUrls.normalize(address) ?: return AddResult.InvalidAddress
        if (sites.value.any { it.id != id && sameSite(it.url, url) }) return AddResult.AlreadySaved
        val newName = name.trim().ifEmpty { site.name }
        store.update(id, newName, url)
        if (SiteUrls.hostOf(url) != SiteUrls.hostOf(site.url)) {
            store.clearIcon(id)
            refreshLogo(id)
        }
        return AddResult.Added
    }

    fun removeSite(id: String) = store.remove(id)

    /** Lets [id]'s site also open [input] (a host such as "login.example.com", with its subdomains). */
    fun addExtraDomain(id: String, input: String): AddResult {
        val site = store.get(id) ?: return AddResult.InvalidAddress
        val host = SiteUrls.normalizeDomain(input) ?: return AddResult.InvalidAddress
        if (host in site.extraDomains || AllowRules(listOf(site.url)).allows(host)) return AddResult.AlreadySaved
        if (site.extraDomains.size >= SiteStore.MAX_EXTRA_DOMAINS) return AddResult.Full
        store.setExtraDomains(id, site.extraDomains + host)
        _recentlyBlocked.value = _recentlyBlocked.value.mapValues { (_, hosts) -> hosts - host }
        return AddResult.Added
    }

    fun removeExtraDomain(id: String, host: String) {
        val site = store.get(id) ?: return
        store.setExtraDomains(id, site.extraDomains - host)
    }

    /** Called by the viewer when it refuses a link you tapped. */
    fun onBlocked(id: String, host: String) {
        val current = _recentlyBlocked.value[id].orEmpty()
        _recentlyBlocked.value = _recentlyBlocked.value + (id to (listOf(host) + (current - host)).take(5))
    }

    fun moveSite(id: String, delta: Int) = store.move(id, delta)

    /** Downloads the site's logo again. */
    fun refreshLogo(id: String) {
        val site = store.get(id) ?: return
        if (id in _refreshing.value) return
        _refreshing.value += id
        viewModelScope.launch {
            val logo = withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { runCatching { fetcher.fetch(site.url).logo }.getOrNull() }
            if (logo != null) store.saveIcon(id, logo)
            _refreshing.value -= id
        }
    }

    /** Called when the WebView receives a page icon; used only if the site still has no logo. */
    fun onPageIcon(id: String, icon: Bitmap) {
        val site = store.get(id) ?: return
        if (site.iconStamp == 0L && minOf(icon.width, icon.height) >= 16) store.saveIcon(id, icon)
    }

    /** Sites added while offline have no logo yet: try once per app start. */
    fun retryMissingLogos() {
        sites.value.filter { it.iconStamp == 0L && it.id !in retriedThisSession }.forEach {
            retriedThisSession += it.id
            refreshLogo(it.id)
        }
    }

    /** Signs out of every site: removes cookies, stored site data and location permissions. */
    fun clearSiteData() {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        GeolocationPermissions.getInstance().clearAll()
    }

    private fun sameSite(a: String, b: String) = a.trimEnd('/') == b.trimEnd('/')

    private val linkComponent = ComponentName(app, LinkActivity::class.java)

    /** Whether other apps can open links in dView (the link screen is switched on). */
    fun linkHandlingEnabled(): Boolean =
        getApplication<Application>().packageManager.getComponentEnabledSetting(linkComponent) !=
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    /**
     * Turns link opening on or off. Off makes dView a plain app again: Android stops offering it
     * for links, and dBrowse stops listing it as a browser.
     */
    fun setLinkHandling(enabled: Boolean) {
        getApplication<Application>().packageManager.setComponentEnabledSetting(
            linkComponent,
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    /** True when dView is the phone's default app for links. */
    fun isDefaultForLinks(): Boolean = runCatching {
        val roles = getApplication<Application>().getSystemService(RoleManager::class.java)
        roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER) && roles.isRoleHeld(RoleManager.ROLE_BROWSER)
    }.getOrDefault(false)

    /** Android's "make dView the default for links?" dialog, or null if this phone has none. */
    fun defaultForLinksRequest(): Intent? = runCatching {
        val roles = getApplication<Application>().getSystemService(RoleManager::class.java)
        if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
            roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
        } else null
    }.getOrNull()

    private companion object {
        const val LOOKUP_TIMEOUT_MS = 25_000L

        // Shared by the home screen and the link screen, so a missing logo is fetched once per app start.
        val retriedThisSession: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())
    }
}
