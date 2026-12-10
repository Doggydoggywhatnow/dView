package app.dview

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.dview.ui.DViewTheme
import app.dview.ui.HomeScreen
import app.dview.ui.SiteViewer

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            DViewTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val vm: MainViewModel = viewModel()
                    val sites by vm.sites.collectAsStateWithLifecycle()
                    var openId by rememberSaveable { mutableStateOf<String?>(null) }
                    val open = sites.firstOrNull { it.id == openId }

                    if (open == null) {
                        HomeScreen(vm = vm, onOpen = { openId = it.id })
                    } else {
                        SiteViewer(
                            site = open,
                            sites = sites,
                            iconFile = vm.store::iconFile,
                            onClose = { openId = null },
                            onPageIcon = { vm.onPageIcon(open.id, it) },
                            onBlocked = { vm.onBlocked(open.id, it) },
                        )
                    }
                }
            }
        }
    }
}
