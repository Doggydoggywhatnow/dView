package app.dview.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dview.AddResult
import app.dview.MainViewModel
import app.dview.Site
import app.dview.SiteStore
import app.dview.SiteUrls

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(vm: MainViewModel, onOpen: (Site) -> Unit) {
    val sites by vm.sites.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var linksEnabled by remember { mutableStateOf(vm.linkHandlingEnabled()) }
    var isDefault by remember { mutableStateOf(vm.isDefaultForLinks()) }
    val context = LocalContext.current
    val defaultRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = vm.isDefaultForLinks()
    }
    fun askToBeDefault() {
        val request = vm.defaultForLinksRequest()
        try {
            if (request != null) defaultRequest.launch(request)
            else context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Choose dView in Settings → Apps → Default apps → Browser app.", Toast.LENGTH_LONG).show()
        }
    }
    var confirmClear by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "dView",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Box {
                IconButton(onClick = {
                    linksEnabled = vm.linkHandlingEnabled()
                    isDefault = vm.isDefaultForLinks()
                    showMenu = true
                }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Open links from other apps") },
                        trailingIcon = { Checkbox(checked = linksEnabled, onCheckedChange = null) },
                        onClick = {
                            vm.setLinkHandling(!linksEnabled)
                            linksEnabled = vm.linkHandlingEnabled()
                            isDefault = vm.isDefaultForLinks()
                        },
                    )
                    if (linksEnabled && !isDefault) {
                        DropdownMenuItem(
                            text = { Text("Make dView the default for links") },
                            onClick = { showMenu = false; askToBeDefault() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Sign out of all sites") },
                        onClick = { showMenu = false; confirmClear = true },
                    )
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(top = 56.dp, bottom = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Three tiles per row, shrinking on narrow screens.
            val tile = ((maxWidth - 48.dp) / 3 - 28.dp).coerceIn(64.dp, 96.dp)
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    maxItemsInEachRow = 3,
                ) {
                    sites.forEach { site ->
                        SiteTile(
                            site = site,
                            size = tile,
                            iconFile = vm.store::iconFile,
                            loading = site.id in refreshing,
                            onClick = { onOpen(site) },
                            onLongClick = { editingId = site.id },
                        )
                    }
                    if (sites.size < SiteUrls.MAX_SITES) {
                        AddTile(size = tile, onClick = { showAdd = true })
                    }
                }
                if (sites.isEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "Add up to ${SiteUrls.MAX_SITES} websites you need — a transit timetable, the weather, " +
                            "your bank. Only those sites open here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 320.dp),
                    )
                }
            }
        }

        if (sites.isNotEmpty()) {
            Text(
                "${sites.size} of ${SiteUrls.MAX_SITES} sites · long-press a site to edit",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
            )
        }
    }

    if (showAdd) {
        AddSiteDialog(vm = vm, onDismiss = { showAdd = false })
    }

    editingId?.let { id ->
        val site = sites.firstOrNull { it.id == id }
        if (site != null) {
            EditSiteDialog(
                vm = vm,
                site = site,
                index = sites.indexOf(site),
                count = sites.size,
                refreshing = id in refreshing,
                onDismiss = { editingId = null },
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Sign out of all sites?") },
            text = { Text("Deletes cookies and data that your sites stored in dView. Your saved sites stay.") },
            confirmButton = {
                TextButton(onClick = { vm.clearSiteData(); confirmClear = false }) { Text("Sign out") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

/** Other domains this site needs, such as a sign-in or payment page on another address. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtraDomainsSection(vm: MainViewModel, site: Site) {
    val recentlyBlocked by vm.recentlyBlocked.collectAsStateWithLifecycle()
    var input by rememberSaveable(site.id) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun add(text: String) {
        error = when (vm.addExtraDomain(site.id, text)) {
            AddResult.Added -> { input = ""; null }
            AddResult.InvalidAddress -> "That doesn't look like a domain."
            AddResult.AlreadySaved -> "That's already allowed."
            AddResult.Full -> "A site can have at most ${SiteStore.MAX_EXTRA_DOMAINS} extra domains."
        }
    }

    Text("Also allow", style = MaterialTheme.typography.titleSmall)
    Text(
        "Other addresses this site needs, like its sign-in page. Pages the site sends you to by itself are " +
            "already allowed while you use it.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    site.extraDomains.forEach { host ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(host, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.removeExtraDomain(site.id, host) }) {
                Icon(Icons.Filled.Close, contentDescription = "Stop allowing $host")
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it; error = null },
            placeholder = { Text("login.example.com") },
            singleLine = true,
            isError = error != null,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
                autoCorrectEnabled = false,
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { add(input) }),
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { add(input) }, enabled = input.isNotBlank()) { Text("Add") }
    }
    if (error != null) {
        Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    val suggestions = recentlyBlocked[site.id].orEmpty().filter { it !in site.extraDomains }
    if (suggestions.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text(
            "Recently blocked here — tap to allow:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            suggestions.forEach { host ->
                AssistChip(
                    onClick = { add(host) },
                    label = { Text(host) },
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
        }
    }
}

private fun messageFor(result: AddResult): String? = when (result) {
    AddResult.Added -> null
    AddResult.InvalidAddress -> "That doesn't look like a website address."
    AddResult.AlreadySaved -> "That site is already saved."
    AddResult.Full -> "You already have ${SiteUrls.MAX_SITES} sites. Remove one first."
}

@Composable
private fun AddSiteDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val adding by vm.adding.collectAsStateWithLifecycle()
    var address by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (adding) return
        error = null
        vm.addSite(address, name) { result ->
            error = messageFor(result)
            if (result == AddResult.Added) onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!adding) onDismiss() },
        title = { Text("Add a website") },
        text = {
            Column {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it; error = null },
                    label = { Text("Address") },
                    placeholder = { Text("example.com") },
                    singleLine = true,
                    enabled = !adding,
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false,
                        capitalization = KeyboardCapitalization.None,
                    ),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                    enabled = !adding,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Done,
                        capitalization = KeyboardCapitalization.Words,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { submit() }),
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (adding) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.padding(start = 10.dp))
                        Text("Getting the site's logo…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = !adding && address.isNotBlank()) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !adding) { Text("Cancel") }
        },
    )
}

@Composable
private fun EditSiteDialog(
    vm: MainViewModel,
    site: Site,
    index: Int,
    count: Int,
    refreshing: Boolean,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(site.id) { mutableStateOf(site.name) }
    var address by rememberSaveable(site.id) { mutableStateOf(site.url) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SiteLogo(site, 56.dp, vm.store::iconFile, loading = refreshing)
                    Spacer(Modifier.padding(start = 16.dp))
                    Text(
                        "Edit site",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it; error = null },
                    label = { Text("Address") },
                    singleLine = true,
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Position", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.moveSite(site.id, -1) }, enabled = index > 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Move earlier")
                    }
                    Text("${index + 1} of $count", style = MaterialTheme.typography.bodyMedium)
                    IconButton(onClick = { vm.moveSite(site.id, 1) }, enabled = index < count - 1) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Move later")
                    }
                }
                TextButton(onClick = { vm.refreshLogo(site.id) }, enabled = !refreshing) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.padding(start = 8.dp))
                    Text(if (refreshing) "Getting logo…" else "Get logo again")
                }
                Spacer(Modifier.height(8.dp))
                ExtraDomainsSection(vm, site)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { confirmRemove = true }) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = {
                        val result = vm.updateSite(site.id, name, address)
                        error = messageFor(result)
                        if (result == AddResult.Added) onDismiss()
                    }) { Text("Save") }
                }
            }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove ${site.name}?") },
            text = { Text("It disappears from your home screen. You can add it again later.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    vm.removeSite(site.id)
                    onDismiss()
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}
