@file:OptIn(ExperimentalMaterial3Api::class)

package com.varkula.app.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LinearProgressIndicator
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.varkula.app.R
import com.varkula.app.screen.ScreenShare
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

enum class Screen(@StringRes val titleRes: Int) {
    CHATS(R.string.nav_chats),
    PROJECTS(R.string.nav_projects),
    MEMORY(R.string.nav_memory),
    MORE(R.string.nav_more),
    CHAT(R.string.nav_chat),
    THEMES(R.string.nav_themes),
    THEME_EDITOR(R.string.nav_themes),
    CONNECTORS(R.string.nav_connectors),
    CONNECTOR(R.string.nav_connector),
    SKILLS(R.string.nav_skills),
    PROVIDERS(R.string.nav_providers),
    FILES(R.string.nav_files),
    BROWSER(R.string.nav_browser),
    PERMISSIONS(R.string.nav_permissions),
    SETTINGS(R.string.nav_settings),
}

/** Корневые вкладки с нижней панелью навигации. */
private val TABS = listOf(Screen.CHATS, Screen.PROJECTS, Screen.MEMORY, Screen.MORE)

/** Куда ведёт кнопка «назад». */
private fun parentOf(s: Screen): Screen = when (s) {
    Screen.CHAT -> Screen.CHATS
    Screen.CONNECTOR -> Screen.CONNECTORS
    Screen.THEME_EDITOR -> Screen.THEMES
    Screen.THEMES, Screen.CONNECTORS, Screen.SKILLS, Screen.PROVIDERS, Screen.FILES, Screen.BROWSER,
    Screen.PERMISSIONS, Screen.SETTINGS -> Screen.MORE
    else -> Screen.CHATS
}

@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val currentChatId by vm.currentChatId.collectAsState()
    var screen by rememberSaveable { mutableStateOf(Screen.CHATS) }
    var openedConnectorId by rememberSaveable { mutableStateOf<String?>(null) }
    /** Какая своя тема открыта в конструкторе; null — новая. */
    var editingThemeId by rememberSaveable { mutableStateOf<String?>(null) }
    var newChatOpen by rememberSaveable { mutableStateOf(false) }
    // Браузер открыт из чата: кнопка «назад» возвращает в чат (черновик и вкладка сохраняются).
    var browserFromChat by rememberSaveable { mutableStateOf(false) }
    val appCtx = LocalContext.current
    // Системный диалог демонстрации экрана: пользователь выбирает окно или экран.
    val screenConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == Activity.RESULT_OK && data != null) ScreenShare.onConsent(appCtx, r.resultCode, data)
    }
    DisposableEffect(Unit) {
        ScreenShare.launchRequest = { intent -> screenConsent.launch(intent) }
        onDispose { ScreenShare.launchRequest = null }
    }

    fun go(s: Screen) {
        screen = s
    }

    val update by vm.availableUpdate.collectAsState()
    val updateProgress by vm.updateProgress.collectAsState()
    val updateStatus by vm.updateStatus.collectAsState()
    val updateBusy by vm.updateBusy.collectAsState()
    update?.let { rel ->
        AlertDialog(
            onDismissRequest = { vm.dismissUpdate() },
            title = { Text(stringResource(R.string.update_available, rel.version)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(rel.notes.ifBlank { stringResource(R.string.update_notes_missing) }, style = MaterialTheme.typography.bodyMedium)
                    if (updateProgress != null) {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { (updateProgress ?: 0) / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(stringResource(R.string.update_downloaded, updateProgress ?: 0), style = MaterialTheme.typography.bodySmall)
                    }
                    updateStatus?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.installUpdate(rel) }, enabled = !updateBusy) { Text(stringResource(R.string.update_now)) }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissUpdate() }, enabled = !updateBusy) { Text(stringResource(R.string.update_later)) }
            },
        )
    }

    // Глобальный диалог подтверждения установки расширения (поверх любого экрана).
    val installPrompt by vm.browser.installPrompt.collectAsState()
    installPrompt?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.browser.answerInstallPrompt(false) },
            title = {
                Text(stringResource(
                    if (p.isUpdate) R.string.ext_install_update_title else R.string.ext_install_title,
                    p.addonName,
                ))
            },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    if (p.permissions.isNotEmpty()) {
                        Text(stringResource(R.string.ext_install_permissions), style = MaterialTheme.typography.titleSmall)
                        p.permissions.forEach { perm ->
                            Text(
                                browserPermissionText(perm),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                    if (p.origins.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.ext_install_origins), style = MaterialTheme.typography.titleSmall)
                        p.origins.forEach { o ->
                            Text(o, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.browser.answerInstallPrompt(true) }) { Text(stringResource(R.string.ext_install_allow)) }
            },
            dismissButton = {
                TextButton(onClick = { vm.browser.answerInstallPrompt(false) }) { Text(stringResource(R.string.ext_install_deny)) }
            },
        )
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    var collapsed by remember { mutableStateOf<Set<String>>(emptySet()) }
    fun closeDrawer() {
        drawerScope.launch { drawerState.close() }
    }

    BackHandler(enabled = screen !in TABS) {
        if (screen == Screen.BROWSER) {
            val toChat = browserFromChat
            browserFromChat = false
            go(if (toChat) Screen.CHAT else parentOf(screen))
        } else {
            go(parentOf(screen))
        }
    }

    if (newChatOpen) {
        NewChatDialog(
            projects = state.projects,
            onPick = { projectId ->
                newChatOpen = false
                vm.newChat(projectId)
                go(Screen.CHAT)
            },
            onDismiss = { newChatOpen = false },
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatDrawerSheet(
                state = state,
                currentChatId = currentChatId,
                collapsed = collapsed,
                onToggle = { id -> collapsed = if (id in collapsed) collapsed - id else collapsed + id },
                onOpenChat = { id ->
                    vm.openChat(id)
                    go(Screen.CHAT)
                    closeDrawer()
                },
                onNewChat = { projectId ->
                    vm.newChat(projectId)
                    go(Screen.CHAT)
                    closeDrawer()
                },
                onOpenProjects = {
                    go(Screen.PROJECTS)
                    closeDrawer()
                },
            )
        },
    ) {
    Scaffold(
        bottomBar = {
            if (screen in TABS) {
                NavigationBar {
                    TABS.forEach { s ->
                        NavigationBarItem(
                            selected = screen == s,
                            onClick = { go(s) },
                            icon = { Icon(screenIcon(s), contentDescription = stringResource(s.titleRes)) },
                            label = { Text(stringResource(s.titleRes)) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (screen) {
                Screen.CHATS -> ChatsScreen(
                    state = state,
                    onOpenDrawer = { drawerScope.launch { drawerState.open() } },
                    onOpenChat = { id ->
                        vm.openChat(id)
                        go(Screen.CHAT)
                    },
                    onDeleteChat = { id -> vm.deleteChat(id) },
                    onOpenProjects = { go(Screen.PROJECTS) },
                    onNewChat = { newChatOpen = true },
                )
                Screen.PROJECTS -> ProjectsScreen(
                    vm, state, onMenu = null,
                    onOpenChat = { go(Screen.CHAT) },
                    onOpenMemory = { go(Screen.MEMORY) },
                )
                Screen.MEMORY -> MemoryScreen(vm, state, onMenu = null)
                Screen.MORE -> MoreScreen(onOpen = { s ->
                    if (s == Screen.BROWSER) browserFromChat = false
                    go(s)
                })
                Screen.CHAT -> ChatScreen(
                    vm, state, currentChatId,
                    onMenu = { go(Screen.CHATS) },
                    onOpenBrowser = {
                        browserFromChat = true
                        go(Screen.BROWSER)
                    },
                )
                Screen.THEMES -> ThemesScreen(
                    vm, state,
                    onMenu = { go(Screen.MORE) },
                    onNewTheme = {
                        editingThemeId = null
                        go(Screen.THEME_EDITOR)
                    },
                    onEditTheme = { id ->
                        editingThemeId = id
                        go(Screen.THEME_EDITOR)
                    },
                )
                Screen.THEME_EDITOR -> ThemeEditorScreen(
                    vm, state, editingThemeId,
                    onDone = { go(Screen.THEMES) },
                )
                Screen.CONNECTORS -> ConnectorsScreen(
                    vm, state,
                    onMenu = { go(Screen.MORE) },
                    onOpenConnector = { id ->
                        openedConnectorId = id
                        go(Screen.CONNECTOR)
                    },
                    onOpenProviders = { go(Screen.PROVIDERS) },
                )
                Screen.CONNECTOR -> ConnectorDetailScreen(
                    vm, state, openedConnectorId.orEmpty(),
                    onMenu = { go(Screen.CONNECTORS) },
                    onOpenProviders = { go(Screen.PROVIDERS) },
                )
                Screen.SKILLS -> SkillsScreen(vm, state, onMenu = { go(Screen.MORE) })
                Screen.PROVIDERS -> ProvidersScreen(vm, state, onMenu = { go(Screen.MORE) })
                Screen.FILES -> FilesScreen(vm, onMenu = { go(Screen.MORE) })
                Screen.BROWSER -> BrowserScreen(vm, onMenu = {
                    val toChat = browserFromChat
                    browserFromChat = false
                    go(if (toChat) Screen.CHAT else Screen.MORE)
                })
                Screen.PERMISSIONS -> PermissionsScreen(onMenu = { go(Screen.MORE) })
                Screen.SETTINGS -> SettingsScreen(vm, state, onMenu = { go(Screen.MORE) })
            }
        }
    }
    }
}

internal fun screenIcon(s: Screen): ImageVector = when (s) {
    Screen.CHATS -> Icons.Default.Chat
    Screen.PROJECTS -> Icons.Default.Folder
    Screen.MEMORY -> Icons.Default.Storage
    Screen.MORE -> Icons.Default.MoreHoriz
    Screen.CHAT -> Icons.Default.Chat
    Screen.THEMES -> Icons.Default.Palette
    Screen.THEME_EDITOR -> Icons.Default.Palette
    Screen.CONNECTORS -> Icons.Default.Extension
    Screen.CONNECTOR -> Icons.Default.Extension
    Screen.SKILLS -> Icons.Default.Build
    Screen.PROVIDERS -> Icons.Default.Hub
    Screen.FILES -> Icons.Default.InsertDriveFile
    Screen.BROWSER -> Icons.Default.Home
    Screen.PERMISSIONS -> Icons.Default.Lock
    Screen.SETTINGS -> Icons.Default.Settings
}

/** Общий каркас экранов: заголовок, кнопка «назад» (если передана) и отступы. */
@Composable
fun ScreenScaffold(
    title: String,
    onMenu: (() -> Unit)? = null,
    scroll: Boolean = false,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (onMenu != null) {
                        IconButton(onClick = onMenu) { Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back)) }
                    }
                },
                actions = actions,
            )
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
        }
    }
}

/** Диалог с одним полем ввода (название базы, проекта и т. п.). */
@Composable
fun NameDialog(title: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.name_label)) },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Используется экранами, которым нужен пустой текст-подсказка. */
@Composable
fun EmptyHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 12.dp),
    )
}

/** Человеческое название права расширения; неизвестное право — как есть. */
@Composable
fun browserPermissionText(perm: String): String = when (perm) {
    "tabs" -> stringResource(R.string.ext_perm_tabs)
    "storage" -> stringResource(R.string.ext_perm_storage)
    "bookmarks" -> stringResource(R.string.ext_perm_bookmarks)
    "notifications" -> stringResource(R.string.ext_perm_notifications)
    "clipboardWrite", "clipboardRead" -> stringResource(R.string.ext_perm_clipboard)
    "downloads" -> stringResource(R.string.ext_perm_downloads)
    "webRequest", "webRequestBlocking" -> stringResource(R.string.ext_perm_webrequest)
    "alarms" -> stringResource(R.string.ext_perm_alarms)
    "cookies" -> stringResource(R.string.ext_perm_cookies)
    "management" -> stringResource(R.string.ext_perm_management)
    "privacy" -> stringResource(R.string.ext_perm_privacy)
    "contextMenus", "menus" -> stringResource(R.string.ext_perm_contextmenus)
    else -> perm
}

