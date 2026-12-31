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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.varkula.app.R
import androidx.compose.ui.res.stringResource

/** Вкладка «Чаты»: все чаты в одном списке; у чатов проекта указано имя проекта. */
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
    val projectNames = state.projects.associate { it.id to it.name }
    val all = state.chats.sortedByDescending { it.updatedAt }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.chat_title_fallback)) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.menu)) }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onNewChat) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.new_chat))
            }
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (all.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.no_chats),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            items(all, key = { it.id }) { chat ->
                ChatRow(
                    chat,
                    projectName = chat.projectId?.let { projectNames[it] },
                    onOpen = { onOpenChat(chat.id) },
                    onDelete = { onDeleteChat(chat.id) },
                )
            }
        }
    }
}

@Composable
private fun ChatRow(chat: Chat, projectName: String?, onOpen: () -> Unit, onDelete: () -> Unit) {
    AppCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(chat.title.ifBlank { stringResource(R.string.new_chat) }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (projectName != null) {
                    Text(
                        stringResource(R.string.project_, projectName),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    chat.messages.lastOrNull()?.text?.take(80).orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete_chat)) }
        }
    }
}

/** Вкладка «Ещё»: вспомогательные разделы. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(onOpen: (Screen) -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_more)) }) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                Screen.THEMES, Screen.CONNECTORS,
                Screen.SKILLS, Screen.PROVIDERS, Screen.FILES,
                Screen.BROWSER, Screen.PERMISSIONS, Screen.SETTINGS,
            ).forEach { s ->
                AppCard(onClick = { onOpen(s) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(screenIcon(s), contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(s.titleRes), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}
