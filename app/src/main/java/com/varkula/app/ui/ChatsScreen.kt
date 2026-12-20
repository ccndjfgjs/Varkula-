package com.varkula.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.varkula.app.model.AppState
import com.varkula.app.model.Chat

/** Вкладка «Чаты»: проекты и обычные чаты раздельно. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(
    state: AppState,
    onOpenDrawer: () -> Unit,
    onOpenChat: (String) -> Unit,
    onDeleteChat: (String) -> Unit,
    onOpenProjects: () -> Unit,
    onNewChat: () -> Unit,
) {
    val standalone = state.chats.filter { it.projectId == null }.sortedByDescending { it.updatedAt }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Varkula") },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Меню") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onNewChat) {
                Icon(Icons.Default.Add, contentDescription = "Новый чат")
            }
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.projects.isNotEmpty()) {
                item { SectionTitle("Проекты") }
                items(state.projects, key = { it.id }) { p ->
                    val count = state.chats.count { it.projectId == p.id }
                    AppCard(onClick = onOpenProjects) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text(
                            "Чатов: $count",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { SectionTitle("Без проекта") }
            if (standalone.isEmpty()) {
                item {
                    Text(
                        "Чатов пока нет. Нажмите «+», чтобы начать.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            items(standalone, key = { it.id }) { chat ->
                ChatRow(chat, onOpen = { onOpenChat(chat.id) }, onDelete = { onDeleteChat(chat.id) })
            }
        }
    }
}

@Composable
private fun ChatRow(chat: Chat, onOpen: () -> Unit, onDelete: () -> Unit) {
    AppCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(chat.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    chat.messages.lastOrNull()?.text?.take(80).orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Удалить чат") }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** Вкладка «Ещё»: вспомогательные разделы. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(onOpen: (Screen) -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text("Ещё") }) }) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                Screen.SKILLS, Screen.PROVIDERS, Screen.FILES,
                Screen.BROWSER, Screen.PERMISSIONS, Screen.SETTINGS,
            ).forEach { s ->
                AppCard(onClick = { onOpen(s) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(screenIcon(s), contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Text(s.title, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}
