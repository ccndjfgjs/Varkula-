package com.varkula.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.varkula.app.model.MemoryType
import com.varkula.app.model.Project

/** Выбор типа нового чата: обычный (без проекта) или внутри проекта. */
@Composable
fun NewChatDialog(projects: List<Project>, onPick: (projectId: String?) -> Unit, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый чат") },
        text = {
            Column {
                ScopeRow("Обычный чат", "Без проекта, виден в разделе «Чаты»", selected == null) { selected = null }
                projects.forEach { p ->
                    ScopeRow("В проекте: ${p.name}", "Использует инструкции и память проекта", selected == p.id) {
                        selected = p.id
                    }
                }
                if (projects.isEmpty()) {
                    Text(
                        "Проектов пока нет. Создать можно в разделе «Проекты».",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = { Button(onClick = { onPick(selected) }) { Text("Создать") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Название + тип хранилища + область: личная база памяти или база проекта. */
@Composable
fun ScopedNameDialog(
    title: String,
    projects: List<Project>,
    initialProjectId: String? = null,
    onConfirm: (name: String, projectId: String?, type: MemoryType) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(initialProjectId) }
    var type by remember { mutableStateOf(MemoryType.PLAIN) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Тип базы памяти", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                MemoryType.entries.forEach { t ->
                    AppCard(
                        selected = type == t,
                        onClick = { type = t },
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = type == t, onClick = { type = t })
                            Column(Modifier.padding(start = 4.dp)) {
                                Text(t.label, style = MaterialTheme.typography.bodyLarge)
                                Text(t.description, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Text("Куда подключить", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                ScopeRow("Личная", "Подключается к чатам вручную (меню «+» → Память для этого чата)", selected == null) { selected = null }
                projects.forEach { p ->
                    ScopeRow("Проект: ${p.name}", "Подключается к проекту и его чатам", selected == p.id) {
                        selected = p.id
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim(), selected, type) },
            ) { Text("Создать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun ScopeRow(title: String, hint: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(Modifier.padding(start = 4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Какие базы памяти подключены к чату. Личные и базы проекта подключаются автоматически. */
@Composable
fun ChatMemoryDialog(
    state: com.varkula.app.model.AppState,
    chat: com.varkula.app.model.Chat,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val project = state.projects.firstOrNull { it.id == chat.projectId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Память для этого чата") },
        text = {
            Column {
                if (state.memoryBases.isEmpty()) {
                    Text("Баз памяти пока нет. Создайте их в разделе «Память».")
                }
                state.memoryBases.forEach { b ->
                    // Базы проекта подключены всегда; остальные выбирает пользователь для этого чата.
                    val auto = b.id in (project?.memoryBaseIds).orEmpty()
                    val checked = auto || b.id in chat.contextBaseIds
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            enabled = !auto,
                            onCheckedChange = { onToggle(b.id) },
                        )
                        Column(Modifier.padding(start = 4.dp)) {
                            Text(b.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (auto) "входит в проект" else "только для этого чата",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Готово") } },
    )
}
