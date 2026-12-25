package app.dview.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.dview.AllowRules
import app.dview.NavDecision
import app.dview.Site
import app.dview.SiteUrls
import java.io.File

private class GeoPrompt(val origin: String, val callback: GeolocationPermissions.Callback)

/**
 * Shows one saved site in the system WebView (on GrapheneOS: Vanadium's WebView). Links stay
 * inside the saved sites; everything else is refused, never handed to a browser.
 */
@Composable
fun SiteViewer(
    site: Site,
    sites: List<Site>,
    iconFile: (String) -> File,
    onClose: () -> Unit,
    onPageIcon: (Bitmap) -> Unit,
    onBlocked: (String) -> Unit,
    startUrl: String = site.url,
    linkMode: Boolean = false,
) {
    val context = LocalContext.current
    val currentSites by rememberUpdatedState(sites)
    val currentOnBlocked by rememberUpdatedState(onBlocked)
    // Hosts the site itself sent you to during this visit (sign-in pages and the like).
    val visitHosts = remember(site.id, startUrl) { mutableSetOf<String>() }
    val currentOnClose by rememberUpdatedState(onClose)
    val currentOnPageIcon by rememberUpdatedState(onPageIcon)

    var progress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var otherHost by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var geoPrompt by remember { mutableStateOf<GeoPrompt?>(null) }
    var pendingGeo by remember { mutableStateOf<GeoPrompt?>(null) }

    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = result.values.any { it }
        pendingGeo?.let { it.callback.invoke(it.origin, granted, granted) }
        pendingGeo = null
    }

    val webView: WebView? = remember(site.id, startUrl) {
        runCatching { WebView(context) }.getOrNull()?.also { view ->
            var loadedOnce = false

            fun handOff(url: String) {
                val uri = Uri.parse(url)
                val intent = when (uri.scheme?.lowercase()) {
                    "tel" -> Intent(Intent.ACTION_DIAL, uri)
                    "mailto", "sms", "smsto" -> Intent(Intent.ACTION_SENDTO, uri)
                    else -> Intent(Intent.ACTION_VIEW, uri)
                }
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    toast(context, "No app on this phone can open that.")
                } catch (_: SecurityException) {
                    toast(context, "No app on this phone can open that.")
                }
            }

            // The site being shown is always allowed, also when it is a link opened from another app.
            fun rules() = AllowRules.of(currentSites + site, visitHosts)
            fun isSaved() = currentSites.any { it.id == site.id }

            fun refuse(url: String) {
                val host = SiteUrls.hostOf(url)
                if (host != null && isSaved()) {
                    currentOnBlocked(host)
                    toast(context, "$host isn't one of your sites. To allow it, long-press ${site.name} on the home screen.", long = true)
                } else if (host != null) {
                    toast(context, "dView only opens the link you were sent, not $host.", long = true)
                } else {
                    toast(context, "dView only opens your saved sites.")
                }
                if (!loadedOnce) {
                    problem = "${site.name} tried to send you to ${host ?: "another address"}, which isn't one of your sites."
                }
            }

            /** Returns true when dView took care of the navigation itself (so the WebView must not load it). */
            fun intercept(url: String, automatic: Boolean): Boolean = when (val decision = SiteUrls.decide(url, rules(), automatic)) {
                is NavDecision.Allow -> { decision.rememberHost?.let(visitHosts::add); false }
                is NavDecision.Upgrade -> {
                    decision.rememberHost?.let(visitHosts::add)
                    view.loadUrl(decision.url)
                    true
                }
                is NavDecision.HandOff -> { handOff(decision.url); true }
                NavDecision.Block -> { refuse(url); true }
            }

            // Compose would add the view as WRAP_CONTENT, and a WebView with that height tells pages the
            // screen is 0 high: anything sized in vh (such as the route maps on hta.org) disappears.
            view.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            configure(view)
            view.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    // Frames inside a page (embedded maps, players) may load freely; only the page itself is limited.
                    if (!request.isForMainFrame) return false
                    // Redirects and script navigations without a tap are the site's own doing: they may
                    // leave the saved sites (sign-in, payment). Links you tap may not.
                    val automatic = request.isRedirect || !request.hasGesture()
                    return intercept(request.url.toString(), automatic)
                }

                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    // Loads that skip shouldOverrideUrlLoading are forms the page submits (sign-in forms
                    // often post to another domain): treated as the site's own navigation. Anything
                    // that isn't a web address is still stopped here.
                    when (val decision = SiteUrls.decide(url, rules(), automatic = true)) {
                        is NavDecision.Allow -> {
                            decision.rememberHost?.let(visitHosts::add)
                            problem = null
                        }
                        is NavDecision.Upgrade -> {
                            decision.rememberHost?.let(visitHosts::add)
                            view.stopLoading()
                            view.loadUrl(decision.url)
                        }
                        else -> {
                            view.stopLoading()
                            refuse(url)
                            if (view.canGoBack()) view.goBack()
                        }
                    }
                }

                override fun onPageFinished(view: WebView, url: String) {
                    if (url.startsWith("https://")) loadedOnce = true
                    canGoBack = view.canGoBack()
                    CookieManager.getInstance().flush()
                }

                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                    canGoBack = view.canGoBack()
                    otherHost = SiteUrls.hostOf(url)?.takeIf { url.startsWith("https://") && !SiteUrls.belongsToSites(url, listOf(site.url)) }
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (!request.isForMainFrame) return
                    problem = when (error.errorCode) {
                        ERROR_HOST_LOOKUP, ERROR_CONNECT, ERROR_TIMEOUT, ERROR_IO ->
                            "Couldn't reach ${site.name}. Check your Wi-Fi or mobile data."
                        else -> "Couldn't load ${site.name}: ${error.description}"
                    }
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    // The page's renderer crashed or was killed: close the viewer instead of crashing the app.
                    currentOnClose()
                    return true
                }
            }
            view.webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    progress = newProgress
                }

                override fun onReceivedIcon(view: WebView, icon: Bitmap) {
                    val url = view.url ?: return
                    if (SiteUrls.belongsToSites(url, listOf(site.url))) currentOnPageIcon(icon)
                }

                override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                    geoPrompt = GeoPrompt(origin, callback)
                }

                override fun onGeolocationPermissionsHidePrompt() {
                    geoPrompt = null
                }

                override fun onPermissionRequest(request: PermissionRequest) {
                    // Camera and microphone are never offered to sites.
                    request.deny()
                }
            }
            view.setDownloadListener { _, _, _, _, _ ->
                toast(context, "dView doesn't download files.")
            }
            view.loadUrl(startUrl)
        }
    }

    BackHandler {
        if (webView != null && webView.canGoBack()) webView.goBack() else onClose()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, webView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webView?.onResume()
                Lifecycle.Event.ON_PAUSE -> {
                    webView?.onPause()
                    CookieManager.getInstance().flush()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                if (linkMode) {
                    Icon(Icons.Filled.Close, contentDescription = "Close")
                } else {
                    Icon(Icons.Filled.Home, contentDescription = "Back to your sites")
                }
            }
            SiteLogo(site, 28.dp, iconFile)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    site.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // No address bar, so say so when the page is on another domain (e.g. a sign-in page).
                otherHost?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = { webView?.goBack() }, enabled = canGoBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous page")
            }
            IconButton(onClick = { problem = null; webView?.reload() }, enabled = webView != null) {
                Icon(Icons.Filled.Refresh, contentDescription = "Reload")
            }
        }
        Box(Modifier.fillMaxWidth().height(3.dp)) {
            if (webView != null && progress in 1..99) {
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            } else {
                HorizontalDivider(Modifier.align(Alignment.BottomCenter))
            }
        }

        Box(Modifier.fillMaxSize()) {
            if (webView == null) {
                Message(
                    text = "Android's WebView isn't available, so sites can't be shown. On GrapheneOS dView uses " +
                        "Vanadium's WebView (app.vanadium.webview): it has to stay installed and enabled. " +
                        "dBrowse never removes it.",
                    primary = "Back" to onClose,
                )
            } else {
                AndroidView(
                    factory = { webView },
                    onRelease = { it.destroy() },
                    modifier = Modifier.fillMaxSize(),
                )
                problem?.let { text ->
                    Message(
                        text = text,
                        primary = "Try again" to { problem = null; webView.loadUrl(startUrl) },
                        secondary = (if (linkMode) "Close" else "Home") to onClose,
                    )
                }
            }
        }
    }

    geoPrompt?.let { prompt ->
        val host = SiteUrls.hostOf(prompt.origin) ?: prompt.origin
        fun answer(allow: Boolean) {
            geoPrompt = null
            if (!allow) {
                prompt.callback.invoke(prompt.origin, false, false)
                return
            }
            if (hasLocationPermission(context)) {
                prompt.callback.invoke(prompt.origin, true, true)
            } else {
                pendingGeo = prompt
                locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
        AlertDialog(
            onDismissRequest = { answer(false) },
            title = { Text("Share your location with $host?") },
            text = { Text("The site wants your location, for example to show what's near you. You can undo this with \"Sign out of all sites\".") },
            confirmButton = { TextButton(onClick = { answer(true) }) { Text("Allow") } },
            dismissButton = { TextButton(onClick = { answer(false) }) { Text("Don't allow") } },
        )
    }
}

@Composable
private fun Message(text: String, primary: Pair<String, () -> Unit>, secondary: Pair<String, () -> Unit>? = null) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.widthIn(max = 360.dp))
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                secondary?.let { (label, action) -> OutlinedButton(onClick = action) { Text(label) } }
                Button(onClick = primary.second) { Text(primary.first) }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configure(view: WebView) {
    view.settings.apply {
        // Most sites (transit trackers included) need JavaScript and local storage to work at all.
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        setSupportMultipleWindows(false) // links that open a new window load here, through the same checks
        javaScriptCanOpenWindowsAutomatically = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        mediaPlaybackRequiresUserGesture = true
        setGeolocationEnabled(true)
        builtInZoomControls = true
        displayZoomControls = false
        loadWithOverviewMode = true
        useWideViewPort = true
    }
    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(view, false)
    }
}

private fun hasLocationPermission(context: Context): Boolean =
    listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

private fun toast(context: Context, text: String, long: Boolean = false) {
    Toast.makeText(context, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}
