@file:OptIn(ExperimentalMaterial3Api::class)
package com.varkula.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.varkula.app.R
import com.varkula.app.browser.AmoAddon
import com.varkula.app.browser.Bookmark
import com.varkula.app.browser.BrowserOwnerStr
import com.varkula.app.browser.InstalledExtension
import com.varkula.app.browser.normalizeAddressInput
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoView

/** Оверлеи внутри экрана браузера. */
enum class BrowserOverlay { NONE, TABS, BOOKMARKS, EXTENSIONS }

@Composable
fun BrowserScreen(vm: AppViewModel, onMenu: (() -> Unit)? = null) {
    val browser = vm.browser
    val tabs by browser.tabs.collectAsState()
    val activeTabId by browser.activeTabId.collectAsState()
    val newTabsToAgent by browser.newTabsToAgent.collectAsState()
    val scope = rememberCoroutineScope()

    var overlay by remember { mutableStateOf(BrowserOverlay.NONE) }
    var address by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }

    // Поднимаем движок и восстанавливаем вкладки один раз.
    LaunchedEffect(Unit) { runCatching { browser.ensureStarted() } }

    val activeTab = tabs.firstOrNull { it.id == activeTabId }
    // Поле адреса следует за активной вкладкой, пока пользователь его не правит.
    LaunchedEffect(activeTab?.id, activeTab?.url) {
        if (!editing) address = activeTab?.url.orEmpty()
    }

    fun submitAddress() {
        val url = normalizeAddressInput(address) ?: return
        editing = false
        scope.launch {
            runCatching { browser.userOpen(url) }.onFailure { vm.notice.value = it.message }
        }
    }

    BackHandler(enabled = overlay != BrowserOverlay.NONE) { overlay = BrowserOverlay.NONE }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(overlayTitle(overlay))) },
                navigationIcon = {
                    if (overlay != BrowserOverlay.NONE) {
                        IconButton(onClick = { overlay = BrowserOverlay.NONE }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    } else if (onMenu != null) {
                        IconButton(onClick = onMenu) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (overlay) {
                BrowserOverlay.NONE -> BrowserBody(
                    browser = browser,
                    tabs = tabs,
                    activeTabId = activeTabId,
                    newTabsToAgent = newTabsToAgent,
                    address = address,
                    onAddressChange = { address = it; editing = true },
                    onSubmitAddress = { submitAddress() },
                    onNewTab = { scope.launch { browser.userNewTab() } },
                    onSelectTab = { id -> scope.launch { browser.selectTab(id) } },
                    onCloseTab = { id -> scope.launch { browser.userCloseTab(id) } },
                    onToggleAccess = { id -> browser.toggleAccess(id) },
                    onGoBack = { scope.launch { browser.userGoBack() } },
                    onGoForward = { scope.launch { browser.userGoForward() } },
                    onOpenTabs = { overlay = BrowserOverlay.TABS },
                    onAddBookmark = {
                        scope.launch {
                            val msg = runCatching { browser.userAddBookmarkCurrent() }.getOrElse { it.message ?: "" }
                            if (msg.isNotEmpty()) vm.notice.value = msg
                        }
                    },
                    onOpenBookmarks = { overlay = BrowserOverlay.BOOKMARKS },
                    onOpenExtensions = { overlay = BrowserOverlay.EXTENSIONS },
                )
                BrowserOverlay.TABS -> TabsOverlay(
                    browser = browser,
                    tabs = tabs,
                    activeTabId = activeTabId,
                    newTabsToAgent = newTabsToAgent,
                    onNewTab = { scope.launch { browser.userNewTab(); overlay = BrowserOverlay.NONE } },
                    onSelectTab = { id -> scope.launch { browser.selectTab(id) }; overlay = BrowserOverlay.NONE },
                    onCloseTab = { id -> scope.launch { browser.userCloseTab(id) } },
                )
                BrowserOverlay.BOOKMARKS -> BookmarksOverlay(browser = browser, onOpen = { url ->
                    scope.launch {
                        runCatching { browser.userOpen(url) }.onFailure { vm.notice.value = it.message }
                    }
                })
                BrowserOverlay.EXTENSIONS -> ExtensionsOverlay(browser = browser)
            }
        }
    }
}

@Composable
private fun overlayTitle(overlay: BrowserOverlay): Int = when (overlay) {
    BrowserOverlay.NONE -> R.string.nav_browser
    BrowserOverlay.TABS -> R.string.browser_tabs_title
    BrowserOverlay.BOOKMARKS -> R.string.browser_bookmarks_title
    BrowserOverlay.EXTENSIONS -> R.string.browser_extensions_title
}

@Composable
private fun BrowserBody(
    browser: com.varkula.app.browser.BrowserController,
    tabs: List<com.varkula.app.browser.BrowserTabInfo>,
    activeTabId: String?,
    newTabsToAgent: Boolean,
    address: String,
    onAddressChange: (String) -> Unit,
    onSubmitAddress: () -> Unit,
    onNewTab: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onToggleAccess: (String) -> Unit,
    onGoBack: () -> Unit,
    onGoForward: () -> Unit,
    onOpenTabs: () -> Unit,
    onAddBookmark: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenExtensions: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val activeTab = tabs.firstOrNull { it.id == activeTabId }
    val ownerAgent = activeTab?.owner == BrowserOwnerStr.AGENT
    var menuOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        // Строка владельца активной вкладки.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (ownerAgent) R.string.browser_owner_agent else R.string.browser_owner_user),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    stringResource(if (ownerAgent) R.string.browser_agent_can else R.string.browser_owner_user_hint),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (ownerAgent) {
                OutlinedButton(onClick = { browser.takeControl() }) {
                    Text(stringResource(R.string.browser_take_control))
                }
            } else {
                Button(onClick = { browser.giveControlToAgent() }) {
                    Text(stringResource(R.string.browser_give_agent))
                }
            }
        }

        // Прогресс активной вкладки.
        if (activeTab?.loading == true) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        // Страница.
        val session = activeTab?.let { browser.sessionOf(it.id) }
        Box(Modifier.weight(1f)) {
            if (session != null) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx -> GeckoView(ctx) },
                    update = { view -> if (view.session !== session) view.setSession(session) },
                    onRelease = { view -> view.releaseSession() },
                )
            } else {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }

        HorizontalDivider()

        // Нижняя панель: ◀ ▶ адрес  вкладки  ⋮
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onGoBack, enabled = activeTab?.canGoBack == true) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.browser_go_back))
            }
            IconButton(onClick = onGoForward, enabled = activeTab?.canGoForward == true) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource(R.string.browser_go_forward))
            }
            OutlinedTextField(
                value = address,
                onValueChange = onAddressChange,
                singleLine = true,
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.browser_address)) },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { onSubmitAddress() }),
            )
            IconButton(onClick = onOpenTabs) {
                Text(
                    tabs.size.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.nav_more))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_add_bookmark)) },
                        onClick = { menuOpen = false; onAddBookmark() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_bookmarks)) },
                        onClick = { menuOpen = false; onOpenBookmarks() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_menu_extensions)) },
                        onClick = { menuOpen = false; onOpenExtensions() },
                    )
                }
            }
        }
    }
}

// ── Оверлей «Вкладки» ────────────────────────────────────────────────────

@Composable
private fun TabsOverlay(
    browser: com.varkula.app.browser.BrowserController,
    tabs: List<com.varkula.app.browser.BrowserTabInfo>,
    activeTabId: String?,
    newTabsToAgent: Boolean,
    onNewTab: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { browser.allToAgent() }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.browser_all_to_agent), maxLines = 1)
            }
            OutlinedButton(onClick = { browser.allToUser() }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.browser_all_to_user), maxLines = 1)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Switch(
                checked = newTabsToAgent,
                onCheckedChange = { browser.setNewTabsToAgent(!newTabsToAgent) },
            )
            Text(stringResource(R.string.browser_new_tabs_to_agent), style = MaterialTheme.typography.bodyMedium)
        }

        if (tabs.isEmpty()) {
            Text(
                stringResource(R.string.browser_tabs_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(tabs, key = { it.id }) { tab ->
                    val isActive = tab.id == activeTabId
                    val tabOwnerAgent = tab.owner == BrowserOwnerStr.AGENT
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectTab(tab.id) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                tab.title.ifBlank { tab.url },
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                            )
                            Text(
                                tab.url,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        // Переключатель доступа именно этой вкладки.
                        OutlinedButton(
                            onClick = { browser.toggleAccess(tab.id) },
                            modifier = Modifier.padding(horizontal = 4.dp),
                        ) {
                            Text(
                                stringResource(if (tabOwnerAgent) R.string.browser_tab_owner_agent else R.string.browser_tab_owner_user),
                            )
                        }
                        IconButton(onClick = { onCloseTab(tab.id) }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.browser_tab_close))
                        }
                    }
                }
            }
        }
        Button(onClick = onNewTab, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.browser_new_tab))
        }
    }
}

// ── Оверлей «Закладки» ───────────────────────────────────────────────────

@Composable
private fun BookmarksOverlay(
    browser: com.varkula.app.browser.BrowserController,
    onOpen: (String) -> Unit,
) {
    var bookmarks by remember { mutableStateOf(browser.userBookmarks()) }
    val scope = rememberCoroutineScope()
    var confirmRemove by remember { mutableStateOf<Bookmark?>(null) }

    confirmRemove?.let { bm ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text(stringResource(R.string.browser_bookmark_remove_title)) },
            text = { Text(bm.title.ifBlank { bm.url }) },
            confirmButton = {
                TextButton(onClick = {
                    browser.userRemoveBookmark(bm.id)
                    confirmRemove = null
                    bookmarks = browser.userBookmarks()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        OutlinedButton(
            onClick = {
                scope.launch {
                    runCatching { browser.userAddBookmarkCurrent() }
                }
                bookmarks = browser.userBookmarks()
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.browser_bookmarks_add_current))
        }
        if (bookmarks.isEmpty()) {
            Text(
                stringResource(R.string.browser_bookmarks_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(bookmarks, key = { it.id }) { bm ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(bm.url) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(bm.title.ifBlank { bm.url }, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text(bm.url, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        IconButton(onClick = { confirmRemove = bm }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.delete))
                        }
                    }
                }
            }
        }
    }
}

// ── Оверлей «Расширения» ─────────────────────────────────────────────────

@Composable
private fun ExtensionsOverlay(browser: com.varkula.app.browser.BrowserController) {
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf<List<InstalledExtension>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<AmoAddon>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf(false) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var confirmRemoveExt by remember { mutableStateOf<InstalledExtension?>(null) }

    fun refreshInstalled() {
        scope.launch { installed = browser.installedExtensions() }
    }

    LaunchedEffect(Unit) { refreshInstalled() }

    LaunchedEffect(query) {
        if (query.isBlank()) {
            results = emptyList()
            searching = false
            searchError = false
            return@LaunchedEffect
        }
        searching = true
        searchError = false
        val found = runCatching { browser.searchExtensions(query) }.getOrNull()
        results = found ?: emptyList()
        searchError = found == null
        searching = false
    }

    confirmRemoveExt?.let { ext ->
        AlertDialog(
            onDismissRequest = { confirmRemoveExt = null },
            title = { Text(stringResource(R.string.browser_ext_remove_title)) },
            text = { Text(ext.name) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val msg = runCatching { browser.uninstallExtension(ext.id) }.getOrElse { it.message ?: "" }
                        if (msg.isNotEmpty()) {} // уведомления не критичны здесь
                        refreshInstalled()
                    }
                    confirmRemoveExt = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveExt = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Text(stringResource(R.string.browser_extensions_installed), style = MaterialTheme.typography.titleMedium)
        if (installed.isEmpty()) {
            Text(
                stringResource(R.string.browser_extensions_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            installed.forEach { ext ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Switch(
                        checked = ext.enabled,
                        onCheckedChange = { en ->
                            scope.launch {
                                runCatching { browser.toggleExtension(ext.id, en) }
                                refreshInstalled()
                            }
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${ext.name} ${ext.version}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    IconButton(onClick = { confirmRemoveExt = ext }) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.browser_ext_remove))
                    }
                }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        Text(stringResource(R.string.browser_extensions_search), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.browser_extensions_search_hint)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        )

        when {
            searching -> CircularProgressIndicator(Modifier.padding(8.dp))
            searchError -> Text(
                stringResource(R.string.browser_extensions_error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            results.isEmpty() && query.isNotBlank() -> Text(
                stringResource(R.string.browser_extensions_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> LazyColumn(Modifier.weight(1f)) {
                items(results, key = { it.slug }) { addon ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(addon.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            if (addon.author.isNotBlank()) {
                                Text("by ${addon.author}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (addon.summary.isNotBlank()) {
                                Text(addon.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                busyId = addon.slug
                                scope.launch {
                                    runCatching { browser.installExtension(addon.slug) }
                                    busyId = null
                                    refreshInstalled()
                                }
                            },
                            enabled = busyId != addon.slug,
                        ) {
                            Text(stringResource(R.string.browser_ext_install))
                        }
                    }
                }
            }
        }
    }
}
