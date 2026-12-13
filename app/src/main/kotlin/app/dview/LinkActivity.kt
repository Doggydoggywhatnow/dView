package app.dview

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.dview.ui.DViewTheme
import app.dview.ui.SiteViewer

/**
 * Opens a link another app handed over (a tap in a message, or "Share → dView"). Only that link
 * is shown: no address bar and no search. Taps stay on the link's own site (and your saved
 * sites); pages the site sends you to by itself work as for saved sites. A link to one of your
 * saved sites opens with that site's settings (name, logo, extra domains).
 */
class LinkActivity : ComponentActivity() {
    private var link by mutableStateOf<String?>(null)
    private var received by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent {
            DViewTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val vm: MainViewModel = viewModel()
                    val sites by vm.sites.collectAsStateWithLifecycle()
                    val url = link
                    if (url == null) {
                        if (received) CannotOpen(onClose = ::finish)
                    } else {
                        val host = SiteUrls.hostOf(url)
                        val saved = host?.let { h -> sites.firstOrNull { AllowRules.of(listOf(it)).allows(h) } }
                        val site = saved ?: Site(id = LINK_SITE_ID, name = SiteUrls.displayHost(url), url = url)
                        SiteViewer(
                            site = site,
                            sites = sites,
                            iconFile = vm.store::iconFile,
                            onClose = ::finish,
                            onPageIcon = { if (saved != null) vm.onPageIcon(saved.id, it) },
                            onBlocked = { if (saved != null) vm.onBlocked(saved.id, it) },
                            startUrl = url,
                            linkMode = true,
                        )
                    }
                }
            }
        }
    }

    /** A second link while this one is open replaces it. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        link = when (intent?.action) {
            Intent.ACTION_VIEW -> SiteUrls.incomingLink(intent.dataString)
            Intent.ACTION_SEND -> SiteUrls.linkFromText(intent.getStringExtra(Intent.EXTRA_TEXT))
            else -> null
        }
        received = true
    }

    companion object {
        const val LINK_SITE_ID = "link"
    }
}

@androidx.compose.runtime.Composable
private fun CannotOpen(onClose: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "dView can't open this. It only opens web links (https), and never local network or file addresses.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.widthIn(max = 360.dp),
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onClose) { Text("Close") }
    }
}
