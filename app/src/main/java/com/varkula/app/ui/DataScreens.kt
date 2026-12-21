@file:OptIn(ExperimentalMaterial3Api::class)

package com.varkula.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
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
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Build
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.varkula.app.model.MemoryType
import com.varkula.app.model.Project
import com.varkula.app.model.Skill
import java.io.File

// ---------- Память ----------

@Composable
fun MemoryScreen(vm: AppViewModel, state: AppState, onMenu: (() -> Unit)? = null) {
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
            Text(
                "Базы памяти подключаются к проектам. Агент записывает туда факты сам, а вы можете добавлять и удалять их вручную.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.memoryBases.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.Storage,
                    title = "Памяти пока нет",
                    text = "Создайте базу, чтобы агент помнил факты о вас и ваших проектах.",
                    actionLabel = "Создать базу",
                    onAction = { creating = true },
                )
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.memoryBases, key = { it.id }) { b ->
                        AppCard(onClick = { openId = b.id }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(b.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                StatusChip(b.type.label)
                            }
                            Text(
                                (b.projectId?.let { id -> "Проект: " + state.projects.firstOrNull { it.id == id }?.name } ?: "Личная") +
                                    " · Фактов: ${b.facts.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (creating) {
            ScopedNameDialog(
                title = "Новая база памяти",
                projects = state.projects,
                onConfirm = { name, projectId, type ->
                    vm.upsertMemoryBase(MemoryBase(name = name, projectId = projectId, type = type))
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
private fun MemoryBaseDetail(vm: AppViewModel, base: MemoryBase, onBack: () -> Unit, onMenu: (() -> Unit)? = null) {
    var text by remember { mutableStateOf("") }
    var status by remember(base.id) { mutableStateOf<String?>(null) }
    var confirmConvert by remember(base.id) { mutableStateOf(false) }
    val other = if (base.type == MemoryType.SQLITE) MemoryType.PLAIN else MemoryType.SQLITE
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
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusChip(base.type.label)
                Text(
                    base.type.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { confirmConvert = true }) {
                    Text("Перевести в «${other.label}»")
                }
                if (base.type == MemoryType.SQLITE) {
                    OutlinedButton(onClick = {
                        val n = vm.rebuildMemoryIndex()
                        status = "Индекс пересобран: фактов $n"
                    }) { Text("Пересобрать индекс") }
                }
            }
            status?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Новый факт") },
        )
        Button(
            enabled = text.isNotBlank(),
            onClick = {
                vm.addFact(base.id, text)
                text = ""
            },
        ) { Text("Добавить") }
        if (base.facts.isEmpty()) {
            EmptyState(
                icon = Icons.Default.Star,
                title = "Фактов пока нет",
                text = "Добавьте факт вручную или дождитесь, когда агент что-то запомнит.",
            )
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(base.facts.reversed(), key = { it.id }) { f ->
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(f.text, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (f.fromAgent) "Записано агентом" else "Добавлено вручную",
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
    if (confirmConvert) {
        AlertDialog(
            onDismissRequest = { confirmConvert = false },
            title = { Text("Перевести базу?") },
            text = {
                Text(
                    "База «${base.name}» перейдёт в тип «${other.label}». " +
                        "Все факты (${base.facts.size}) сохранятся; изменится только способ хранения и поиска."
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.convertMemoryBase(base.id, other)
                    status = "База переведена в «${other.label}»"
                    confirmConvert = false
                }) { Text("Перевести") }
            },
            dismissButton = { TextButton(onClick = { confirmConvert = false }) { Text("Отмена") } },
        )
    }
}

// ---------- Навыки ----------

@Composable
fun SkillsScreen(vm: AppViewModel, state: AppState, onMenu: (() -> Unit)? = null) {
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
        Text(
            "Навык — сохранённая процедура, которую агент учитывает в ответах. Агент может создавать навыки сам.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.skills.isEmpty()) {
            EmptyState(
                icon = Icons.Default.Build,
                title = "Навыков пока нет",
                text = "Опишите повторяющуюся задачу, и агент будет действовать по вашей инструкции.",
                actionLabel = "Создать навык",
                onAction = { editing = Skill(name = "", description = "", instructions = "") },
            )
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.skills, key = { it.id }) { s ->
                    AppCard(onClick = { editing = s }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    s.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (s.createdByAgent) {
                                    StatusChip("Создан агентом")
                                }
                            }
                            Switch(checked = s.enabled, onCheckedChange = { vm.upsertSkill(s.copy(enabled = it)) })
                        }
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
            Column(
                Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
fun ProjectsScreen(
    vm: AppViewModel,
    state: AppState,
    onMenu: (() -> Unit)? = null,
    onOpenChat: () -> Unit,
    onOpenMemory: () -> Unit,
) {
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
            Text(
                "Проект — отдельная рабочая папка агента со своими инструкциями, памятью и навыками.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.projects.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.Folder,
                    title = "Проектов пока нет",
                    text = "Создайте проект для отдельной задачи: у него будут свои инструкции и файлы.",
                    actionLabel = "Создать проект",
                    onAction = { creating = true },
                )
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.projects, key = { it.id }) { p ->
                        AppCard(onClick = { openId = p.id }) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Базы памяти: ${p.memoryBaseIds.size} · Навыки: ${p.skillIds.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            onPickChat = { chatId ->
                vm.openChat(chatId)
                onOpenChat()
            },
            onOpenMemory = onOpenMemory,
        )
    }
}

@Composable
private fun ProjectEditor(
    project: Project,
    state: AppState,
    vm: AppViewModel,
    onBack: () -> Unit,
    onMenu: (() -> Unit)? = null,
    onOpenChat: () -> Unit,
    onPickChat: (String) -> Unit,
    onOpenMemory: () -> Unit,
) {
    var name by remember(project.id) { mutableStateOf(project.name) }
    val projectChats = state.chats.filter { it.projectId == project.id }.sortedByDescending { it.updatedAt }
    var instructions by remember(project.id) { mutableStateOf(project.instructions) }
    var bases by remember(project.id) { mutableStateOf(project.memoryBaseIds) }
    var skills by remember(project.id) { mutableStateOf(project.skillIds) }
    val ctx = LocalContext.current
    var folder by remember(project.id) { mutableStateOf(project.folderUri) }
    var createBase by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val hasChanges = name.trim() != project.name || instructions != project.instructions || folder != project.folderUri
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            folder = uri.toString()
        }
    }

    ScreenScaffold(
        "Проект",
        onMenu,
        scroll = true,
        actions = {
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, contentDescription = "Удалить проект") }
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

        Text("Папка на устройстве", style = MaterialTheme.typography.titleSmall)
        Text(
            folder?.let { DocumentFile.fromTreeUri(ctx, Uri.parse(it))?.name }
                ?: "Не выбрана: агент пишет во внутреннюю папку приложения",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { folderPicker.launch(null) }) {
                Text(if (folder == null) "Выбрать папку" else "Сменить папку")
            }
            if (folder != null) TextButton(onClick = { folder = null }) { Text("Сбросить") }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Базы памяти", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { createBase = true }) { Text("Новая база") }
        }
        Text(
            "Отметки сохраняются сразу. Можно выбрать базу проекта или личную.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.memoryBases.isEmpty()) {
            Text("Баз памяти пока нет", style = MaterialTheme.typography.bodySmall)
        }
        state.memoryBases.forEach { b ->
            CheckRow(
                "${b.name} · ${b.type.label}, фактов: ${b.facts.size}",
                b.id in bases,
            ) { on ->
                val newBases = if (on) bases + b.id else bases - b.id
                bases = newBases
                vm.upsertProject(project.copy(memoryBaseIds = newBases, skillIds = skills))
            }
        }
        TextButton(onClick = onOpenMemory) { Text("Открыть раздел «Память»") }

        Text("Навыки", style = MaterialTheme.typography.titleSmall)
        Text(
            "Отметки сохраняются сразу.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.skills.isEmpty()) {
            Text("Навыков пока нет (раздел «Навыки»)", style = MaterialTheme.typography.bodySmall)
        }
        state.skills.forEach { s ->
            CheckRow(s.name, s.id in skills) { on ->
                val newSkills = if (on) skills + s.id else skills - s.id
                skills = newSkills
                vm.upsertProject(project.copy(memoryBaseIds = bases, skillIds = newSkills))
            }
        }

        Text("Чаты проекта", style = MaterialTheme.typography.titleSmall)
        if (projectChats.isEmpty()) {
            Text("Чатов в проекте пока нет", style = MaterialTheme.typography.bodySmall)
        }
        projectChats.forEach { chat ->
            AppCard(onClick = { onPickChat(chat.id) }) {
                Text(chat.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(
                    "Сообщений: ${chat.messages.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (hasChanges) {
            Text(
                "Есть несохранённые изменения — нажмите «Сохранить»",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val finalName = name.trim().ifBlank { project.name }
                name = finalName
                vm.upsertProject(
                    project.copy(
                        name = finalName,
                        folderUri = folder,
                        instructions = instructions,
                        memoryBaseIds = bases,
                        skillIds = skills,
                    )
                )
            }) { Text("Сохранить") }
            OutlinedButton(onClick = onOpenChat) { Text("Чат в проекте") }
        }
    }

    if (createBase) {
        ScopedNameDialog(
            title = "Новая база памяти",
            projects = state.projects,
            initialProjectId = project.id,
            onConfirm = { baseName, projectId, type ->
                val base = MemoryBase(name = baseName, projectId = projectId, type = type)
                vm.upsertMemoryBase(base)
                if (projectId == project.id) {
                    val newBases = bases + base.id
                    bases = newBases
                    vm.upsertProject(project.copy(memoryBaseIds = newBases, skillIds = skills))
                }
                createBase = false
            },
            onDismiss = { createBase = false },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить проект?") },
            text = {
                Text(
                    "Проект «${project.name}» будет удалён. Его чаты останутся и станут обычными; " +
                        "базы памяти и навыки не удалятся."
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = false
                    vm.deleteProject(project.id)
                    onBack()
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } },
        )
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
fun FilesScreen(vm: AppViewModel, onMenu: (() -> Unit)? = null) {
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
        Text(
            "Файлы, которые агент создаёт и редактирует. Хранятся в приватной папке приложения.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (files.isEmpty()) {
            EmptyState(
                icon = Icons.Default.InsertDriveFile,
                title = "Файлов пока нет",
                text = "Здесь появятся файлы, которые создаст агент. Нажмите «Обновить», когда он что-то создаст.",
                actionLabel = "Обновить",
                onAction = { refresh++ },
            )
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(files, key = { it.path }) { f ->
                    AppCard(onClick = { viewing = f }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.InsertDriveFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(f.relativeTo(vm.workspaceRoot).path, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${f.length()} байт",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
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
                    modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton(onClick = { viewing = null }) { Text("Закрыть") } },
        )
    }
}
