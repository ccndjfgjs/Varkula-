package com.varkula.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.varkula.app.model.AppState
import com.varkula.app.model.Chat
import com.varkula.app.model.MemoryType
import com.varkula.app.model.Project
import com.varkula.app.R
import androidx.compose.ui.res.stringResource

/** Выбор типа нового чата: обычный (без проекта) или внутри проекта. */
@Composable
fun NewChatDialog(projects: List<Project>, onPick: (projectId: String?) -> Unit, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_chat)) },
        text = {
            Column {
                ScopeRow(stringResource(R.string.plain_chat), stringResource(R.string.plain_chat_hint), selected == null) { selected = null }
                projects.forEach { p ->
                    ScopeRow(stringResource(R.string.in_project, p.name), stringResource(R.string.in_project_hint), selected == p.id) {
                        selected = p.id
                    }
                }
                if (projects.isEmpty()) {
                    Text(
                        stringResource(R.string.no_projects),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = { Button(onClick = { onPick(selected) }) { Text(stringResource(R.string.create)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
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
    val compact = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = if (compact) 160.dp else 480.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.memory_base_type), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                MemoryType.entries.forEach { t ->
                    AppCard(
                        selected = type == t,
                        onClick = { type = t },
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = type == t, onClick = { type = t })
                            Column(Modifier.padding(start = 4.dp)) {
                                Text(stringResource(t.labelRes), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(t.descriptionRes), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Text(stringResource(R.string.where_connect), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                ScopeRow(stringResource(R.string.personal), stringResource(R.string.personal_hint), selected == null) { selected = null }
                projects.forEach { p ->
                    ScopeRow(stringResource(R.string.project_scope, p.name), stringResource(R.string.project_scope_hint), selected == p.id) {
                        selected = p.id
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(name.trim(), selected, type) },
            ) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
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

/** Выбор одной активной базы памяти для чата: «Без базы» или одна из существующих баз. */
@Composable
fun MemoryBasePickerDialog(
    state: AppState,
    chat: Chat,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.memory_base_title)) },
        text = {
            if (state.memoryBases.isEmpty()) {
                Text(stringResource(R.string.picker_no_bases))
            } else {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    PickerRow(
                        label = stringResource(R.string.no_base),
                        selected = chat.activeBaseId == null,
                        onClick = { onPick(null) },
                    )
                    state.memoryBases.forEach { b ->
                        val skills = state.skills.count { it.baseId == b.id }
                        val counts = stringResource(R.string.picker_counts, b.facts.size, skills)
                        val projectName = b.projectId?.let { id -> state.projects.firstOrNull { it.id == id }?.name }
                        val projectNote = projectName?.let { stringResource(R.string.base_project_note, it) }
                        PickerRow(
                            label = b.name,
                            subtitle = if (projectNote != null) "$counts · $projectNote" else counts,
                            selected = chat.activeBaseId == b.id,
                            onClick = { onPick(b.id) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(if (state.memoryBases.isEmpty()) R.string.got_it else R.string.cancel))
            }
        },
    )
}

@Composable
private fun PickerRow(label: String, subtitle: String? = null, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.padding(start = 4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
