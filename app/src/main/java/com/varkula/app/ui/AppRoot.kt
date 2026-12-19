@file:OptIn(ExperimentalMaterial3Api::class)

package com.varkula.app.ui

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
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lock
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

enum class Screen(val title: String) {
    CHAT("Чат"),
    PROJECTS("Проекты"),
    MEMORY("Память"),
    SKILLS("Навыки"),
    PROVIDERS("Провайдеры API"),
    FILES("Файлы агента"),
    BROWSER("Браузер"),
    PERMISSIONS("Разрешения"),
    SETTINGS("Настройки"),
}

@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    val currentChatId by vm.currentChatId.collectAsState()
    var screen by rememberSaveable { mutableStateOf(Screen.CHAT) }
    var newChatOpen by rememberSaveable { mutableStateOf(false) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    fun go(s: Screen) {
        screen = s
        scope.launch { drawer.close() }
    }

    fun openMenu() {
        scope.launch { drawer.open() }
    }

    BackHandler(enabled = drawer.isOpen || screen != Screen.CHAT) {
        if (drawer.isOpen) scope.launch { drawer.close() } else screen = Screen.CHAT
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
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.fillMaxSize()) {
                    Text(
                        "Varkula",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(start = 28.dp, top = 20.dp, bottom = 8.dp),
                    )
                    NavigationDrawerItem(
                        label = { Text("Новый чат") },
                        icon = { Icon(Icons.Default.Add, contentDescription = null) },
                        selected = false,
                        onClick = { newChatOpen = true },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    LazyColumn(Modifier.weight(1f)) {
                        item {
                            Text(
                                "ЧАТЫ",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 28.dp, top = 8.dp),
                            )
                        }
                        // В список «Чаты» попадают только обычные чаты; чаты проектов — внутри проекта.
                        items(
                            state.chats.filter { it.projectId == null }.sortedByDescending { it.updatedAt },
                            key = { it.id },
                        ) { chat ->
                            NavigationDrawerItem(
                                label = { Text(chat.title, maxLines = 1) },
                                selected = chat.id == currentChatId && screen == Screen.CHAT,
                                onClick = {
                                    vm.openChat(chat.id)
                                    go(Screen.CHAT)
                                },
                                badge = {
                                    IconButton(onClick = { vm.deleteChat(chat.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Удалить чат")
                                    }
                                },
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
                        item { DrawerGroupTitle("РАБОЧЕЕ ПРОСТРАНСТВО") }
                        items(listOf(Screen.PROJECTS, Screen.MEMORY, Screen.SKILLS, Screen.FILES, Screen.BROWSER)) { s ->
                            DrawerSection(s, screen) { go(s) }
                        }
                        item { DrawerGroupTitle("ПОДКЛЮЧЕНИЯ") }
                        items(listOf(Screen.PROVIDERS, Screen.PERMISSIONS)) { s ->
                            DrawerSection(s, screen) { go(s) }
                        }
                        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
                        item { DrawerSection(Screen.SETTINGS, screen) { go(Screen.SETTINGS) } }
                    }
                }
            }
        },
    ) {
        when (screen) {
            Screen.CHAT -> ChatScreen(vm, state, currentChatId, onMenu = ::openMenu)
            Screen.PROJECTS -> ProjectsScreen(vm, state, onMenu = ::openMenu, onOpenChat = { go(Screen.CHAT) })
            Screen.MEMORY -> MemoryScreen(vm, state, onMenu = ::openMenu)
            Screen.SKILLS -> SkillsScreen(vm, state, onMenu = ::openMenu)
            Screen.PROVIDERS -> ProvidersScreen(vm, state, onMenu = ::openMenu)
            Screen.FILES -> FilesScreen(vm, onMenu = ::openMenu)
            Screen.BROWSER -> BrowserScreen(vm, onMenu = ::openMenu)
            Screen.PERMISSIONS -> PermissionsScreen(onMenu = ::openMenu)
            Screen.SETTINGS -> SettingsScreen(vm, state, onMenu = ::openMenu)
        }
    }
}

@Composable
private fun DrawerGroupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 28.dp, top = 12.dp, bottom = 4.dp),
    )
}

private fun screenIcon(s: Screen): ImageVector = when (s) {
    Screen.CHAT -> Icons.Default.Chat
    Screen.PROJECTS -> Icons.Default.Folder
    Screen.MEMORY -> Icons.Default.Storage
    Screen.SKILLS -> Icons.Default.Build
    Screen.PROVIDERS -> Icons.Default.Hub
    Screen.FILES -> Icons.Default.InsertDriveFile
    Screen.BROWSER -> Icons.Default.Home
    Screen.PERMISSIONS -> Icons.Default.Lock
    Screen.SETTINGS -> Icons.Default.Settings
}

@Composable
private fun DrawerSection(s: Screen, current: Screen, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(s.title) },
        icon = { Icon(screenIcon(s), contentDescription = null) },
        selected = current == s,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
}

/** Общий каркас для экранов, кроме чата: заголовок, кнопка меню и отступы. */
@Composable
fun ScreenScaffold(
    title: String,
    onMenu: () -> Unit,
    scroll: Boolean = false,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, contentDescription = "Меню") }
                },
                actions = actions,
            )
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .padding(horizontal = 16.dp)
                .fillMaxSize()
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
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
                label = { Text("Название") },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text("Создать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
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

