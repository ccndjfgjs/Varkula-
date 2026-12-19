package com.varkula.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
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

/** Название + тип: личная база памяти или база проекта. */
@Composable
fun ScopedNameDialog(
    title: String,
    projects: List<Project>,
    onConfirm: (name: String, projectId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Тип", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                ScopeRow("Личная", "Доступна во всех чатах", selected == null) { selected = null }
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
                onClick = { onConfirm(name.trim(), selected) },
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
