package com.varkula.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.varkula.app.model.AppState
import com.varkula.app.model.Chat

/**
 * Боковое меню: проекты с их чатами внутри, затем чаты без проекта.
 * Проект раскрывается по нажатию, у каждого проекта есть кнопка «+» для нового чата в нём.
 */
@Composable
fun ChatDrawerSheet(
    state: AppState,
    currentChatId: String?,
    collapsed: Set<String>,
    onToggle: (String) -> Unit,
    onOpenChat: (String) -> Unit,
    onNewChat: (projectId: String?) -> Unit,
    onOpenProjects: () -> Unit,
) {
    ModalDrawerSheet {
        LazyColumn(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item {
                Text(
                    "Varkula",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            items(state.projects, key = { "p-${it.id}" }) { p ->
                val chats = state.chats.filter { it.projectId == p.id }.sortedByDescending { it.updatedAt }
                val open = p.id !in collapsed
                Column {
                DrawerRow(
                    text = p.name,
                    icon = Icons.Default.Folder,
                    bold = true,
                    expandable = open,
                    expanded = open,
                    onClick = { onToggle(p.id) },
                    action = {
                        IconButton(onClick = { onNewChat(p.id) }) {
                            Icon(Icons.Default.Add, contentDescription = "Новый чат в проекте ${p.name}")
                        }
                    },
                )
                if (open) {
                    if (chats.isEmpty()) {
                        DrawerNote("Чатов пока нет", indent = true)
                    }
                    chats.forEach { chat ->
                        DrawerChat(chat, selected = chat.id == currentChatId, indent = true, onOpenChat = onOpenChat)
                    }
                }
                }
            }
            item {
                Text(
                    "Без проекта",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            val standalone = state.chats.filter { it.projectId == null }.sortedByDescending { it.updatedAt }
            items(standalone, key = { "c-${it.id}" }) { chat ->
                DrawerChat(chat, selected = chat.id == currentChatId, indent = false, onOpenChat = onOpenChat)
            }
            item {
                Column {
                DrawerRow(
                    text = "Новый чат",
                    icon = Icons.Default.Chat,
                    bold = false,
                    onClick = { onNewChat(null) },
                )
                DrawerRow(
                    text = "Управлять проектами",
                    icon = Icons.Default.Folder,
                    bold = false,
                    onClick = onOpenProjects,
                )
                }
            }
        }
    }
}

@Composable
private fun DrawerChat(chat: Chat, selected: Boolean, indent: Boolean, onOpenChat: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onOpenChat(chat.id) }
            .padding(start = if (indent) 44.dp else 20.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            chat.title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DrawerRow(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    bold: Boolean,
    onClick: () -> Unit,
    expandable: Boolean = false,
    expanded: Boolean = false,
    action: @Composable () -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (expandable) {
            Icon(
                if (expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowRight,
                contentDescription = null,
            )
        } else {
            Spacer(Modifier.width(24.dp))
        }
        Icon(icon, contentDescription = null, modifier = Modifier.padding(start = 4.dp))
        Text(
            text,
            style = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 10.dp),
        )
        action()
    }
}

@Composable
private fun DrawerNote(text: String, indent: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = if (indent) 44.dp else 20.dp, top = 4.dp, bottom = 4.dp),
    )
}
