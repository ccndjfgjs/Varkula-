@file:OptIn(ExperimentalMaterial3Api::class)

package com.varkula.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.varkula.app.model.AppState
import com.varkula.app.model.MemoryBase
import com.varkula.app.model.Project
import com.varkula.app.model.Skill
import java.io.File

// ---------- Память ----------

@Composable
fun MemoryScreen(vm: AppViewModel, state: AppState, onMenu: () -> Unit) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    val base = state.memoryBases.firstOrNull { it.id == openId }

    if (base == null) {
        ScreenScaffold(
            "Память",
            onMenu,
            actions = {
                IconButton(onClick = { creating = true }) { Icon(Icons.Default.Add, contentDescription = "Создать базу") }
            },
        ) {
            EmptyHint("Базы памяти подключаются к проектам. Агент записывает туда факты сам, а вы можете добавлять и удалять их вручную.")
            LazyColumn(Modifier.weight(1f)) {
                items(state.memoryBases, key = { it.id }) { b ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { openId = b.id }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(b.name, style = MaterialTheme.typography.titleMedium)
                            Text("Фактов: ${b.facts.size}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        if (creating) {
            NameDialog(
                title = "Новая база памяти",
                onConfirm = {
                    vm.upsertMemoryBase(MemoryBase(name = it))
                    creating = false
                },
                onDismiss = { creating = false },
            )
        }
    } else {
        MemoryBaseDetail(vm, base, onBack = { openId = null }, onMenu = onMenu)
    }
}

@Composable
private fun MemoryBaseDetail(vm: AppViewModel, base: MemoryBase, onBack: () -> Unit, onMenu: () -> Unit) {
    var text by remember { mutableStateOf("") }
    ScreenScaffold(
        base.name,
        onMenu,
        actions = {
            IconButton(onClick = {
                vm.deleteMemoryBase(base.id)
                onBack()
            }) { Icon(Icons.Default.Delete, contentDescription = "Удалить базу") }
        },
    ) {
        TextButton(onClick = onBack) { Text("← Ко всем базам") }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                label = { Text("Новый факт") },
            )
            Button(
                enabled = text.isNotBlank(),
                onClick = {
                    vm.addFact(base.id, text)
                    text = ""
                },
            ) { Text("Добавить") }
        }
        if (base.facts.isEmpty()) EmptyHint("Фактов пока нет")
        LazyColumn(Modifier.weight(1f)) {
            items(base.facts.reversed(), key = { it.id }) { f ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.text)
                            Text(
                                if (f.fromAgent) "записано агентом" else "добавлено вручную",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { vm.deleteFact(base.id, f.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Удалить факт")
                        }
                    }
                }
            }
        }
    }
}

// ---------- Навыки ----------

@Composable
fun SkillsScreen(vm: AppViewModel, state: AppState, onMenu: () -> Unit) {
    var editing by remember { mutableStateOf<Skill?>(null) }

    ScreenScaffold(
        "Навыки",
        onMenu,
        actions = {
            IconButton(onClick = { editing = Skill(name = "", description = "", instructions = "") }) {
                Icon(Icons.Default.Add, contentDescription = "Создать навык")
            }
        },
    ) {
        EmptyHint("Навык — сохранённая процедура, которую агент учитывает в ответах. Агент может создавать навыки сам.")
        LazyColumn(Modifier.weight(1f)) {
            items(state.skills, key = { it.id }) { s ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { editing = s }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium)
                            Text(s.description, style = MaterialTheme.typography.bodySmall)
                            if (s.createdByAgent) {
                                Text(
                                    "создан агентом",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Switch(checked = s.enabled, onCheckedChange = { vm.upsertSkill(s.copy(enabled = it)) })
                    }
                }
            }
        }
    }

    editing?.let { s ->
        SkillEditor(
            initial = s,
            exists = state.skills.any { it.id == s.id },
            onSave = {
                vm.upsertSkill(it)
                editing = null
            },
            onDelete = {
                vm.deleteSkill(s.id)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun SkillEditor(
    initial: Skill,
    exists: Boolean,
    onSave: (Skill) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var description by remember { mutableStateOf(initial.description) }
    var instructions by remember { mutableStateOf(initial.instructions) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exists) "Навык" else "Новый навык") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Название") }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Когда применять") })
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Инструкции") },
                    modifier = Modifier.heightIn(min = 120.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && instructions.isNotBlank(),
                onClick = {
                    onSave(initial.copy(name = name.trim(), description = description.trim(), instructions = instructions.trim()))
                },
            ) { Text("Сохранить") }
        },
        dismissButton = {
            Row {
                if (exists) TextButton(onClick = onDelete) { Text("Удалить") }
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        },
    )
}

// ---------- Проекты ----------

@Composable
fun ProjectsScreen(vm: AppViewModel, state: AppState, onMenu: () -> Unit, onOpenChat: () -> Unit) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    val project = state.projects.firstOrNull { it.id == openId }

    if (project == null) {
        ScreenScaffold(
            "Проекты",
            onMenu,
            actions = {
                IconButton(onClick = { creating = true }) { Icon(Icons.Default.Add, contentDescription = "Создать проект") }
            },
        ) {
            EmptyHint("Проект — это отдельная рабочая папка агента, свои инструкции, база памяти и навыки.")
            LazyColumn(Modifier.weight(1f)) {
                items(state.projects, key = { it.id }) { p ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { openId = p.id }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Базы памяти: ${p.memoryBaseIds.size} · Навыки: ${p.skillIds.size}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
        if (creating) {
            NameDialog(
                title = "Новый проект",
                onConfirm = {
                    vm.upsertProject(Project(name = it))
                    creating = false
                },
                onDismiss = { creating = false },
            )
        }
    } else {
        ProjectEditor(
            project = project,
            state = state,
            vm = vm,
            onBack = { openId = null },
            onMenu = onMenu,
            onOpenChat = {
                vm.newChat(project.id)
                onOpenChat()
            },
        )
    }
}

@Composable
private fun ProjectEditor(
    project: Project,
    state: AppState,
    vm: AppViewModel,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    onOpenChat: () -> Unit,
) {
    var name by remember(project.id) { mutableStateOf(project.name) }
    var instructions by remember(project.id) { mutableStateOf(project.instructions) }
    var bases by remember(project.id) { mutableStateOf(project.memoryBaseIds) }
    var skills by remember(project.id) { mutableStateOf(project.skillIds) }

    ScreenScaffold(
        "Проект",
        onMenu,
        scroll = true,
        actions = {
            IconButton(onClick = {
                vm.deleteProject(project.id)
                onBack()
            }) { Icon(Icons.Default.Delete, contentDescription = "Удалить проект") }
        },
    ) {
        TextButton(onClick = onBack) { Text("← Ко всем проектам") }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Название") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = instructions,
            onValueChange = { instructions = it },
            label = { Text("Инструкции для агента") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
        )

        Text("Базы памяти", style = MaterialTheme.typography.titleSmall)
        if (state.memoryBases.isEmpty()) EmptyHint("Баз памяти пока нет (раздел «Память»)")
        state.memoryBases.forEach { b ->
            CheckRow(b.name, b.id in bases) { on -> bases = if (on) bases + b.id else bases - b.id }
        }

        Text("Навыки", style = MaterialTheme.typography.titleSmall)
        if (state.skills.isEmpty()) EmptyHint("Навыков пока нет (раздел «Навыки»)")
        state.skills.forEach { s ->
            CheckRow(s.name, s.id in skills) { on -> skills = if (on) skills + s.id else skills - s.id }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                vm.upsertProject(
                    project.copy(
                        name = name.trim().ifBlank { project.name },
                        instructions = instructions,
                        memoryBaseIds = bases,
                        skillIds = skills,
                    )
                )
            }) { Text("Сохранить") }
            OutlinedButton(onClick = onOpenChat) { Text("Чат в проекте") }
        }
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}

// ---------- Файлы агента ----------

@Composable
fun FilesScreen(vm: AppViewModel, onMenu: () -> Unit) {
    var refresh by remember { mutableIntStateOf(0) }
    val files = remember(refresh) { vm.listWorkspaceFiles() }
    var viewing by remember { mutableStateOf<File?>(null) }

    ScreenScaffold(
        "Файлы агента",
        onMenu,
        actions = {
            IconButton(onClick = { refresh++ }) { Icon(Icons.Default.Refresh, contentDescription = "Обновить") }
        },
    ) {
        EmptyHint("Файлы, которые агент создаёт и редактирует. Хранятся в приватной папке приложения.")
        if (files.isEmpty()) EmptyHint("Файлов пока нет")
        LazyColumn(Modifier.weight(1f)) {
            items(files, key = { it.path }) { f ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { viewing = f }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(f.relativeTo(vm.workspaceRoot).path, style = MaterialTheme.typography.titleSmall)
                        Text("${f.length()} байт", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    viewing?.let { f ->
        AlertDialog(
            onDismissRequest = { viewing = null },
            title = { Text(f.name) },
            text = {
                Text(
                    runCatching { f.readText().take(20_000) }.getOrElse { "Не удалось прочитать файл" },
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton(onClick = { viewing = null }) { Text("Закрыть") } },
        )
    }
}
