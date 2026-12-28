@file:OptIn(ExperimentalMaterial3Api::class)

package com.varkula.app.ui

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.varkula.app.R
import com.varkula.app.data.projectSkills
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
    BackHandler(enabled = base != null) { openId = null }

    if (base == null) {
        ScreenScaffold(
            stringResource(R.string.nav_memory),
            onMenu,
            actions = {
                IconButton(onClick = { creating = true }) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.memory_create_base)) }
            },
        ) {
            Text(
                stringResource(R.string.memory_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.memoryBases.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.Storage,
                    title = stringResource(R.string.memory_empty_title),
                    text = stringResource(R.string.memory_empty_text),
                    actionLabel = stringResource(R.string.memory_create_base),
                    onAction = { creating = true },
                )
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.memoryBases, key = { it.id }) { b ->
                        AppCard(onClick = { openId = b.id }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(b.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                StatusChip(stringResource(b.type.labelRes))
                            }
                            val scope = b.projectId
                                ?.let { id -> state.projects.firstOrNull { it.id == id }?.name }
                                ?.let { stringResource(R.string.project_, it) }
                                ?: stringResource(R.string.personal)
                            Text(
                                stringResource(R.string.memory_card_line, scope, b.facts.size),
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
                title = stringResource(R.string.memory_new_base),
                projects = state.projects,
                onConfirm = { name, projectId, type ->
                    vm.upsertMemoryBase(MemoryBase(name = name, projectId = projectId, type = type))
                    creating = false
                },
                onDismiss = { creating = false },
            )
        }
    } else {
        MemoryBaseDetail(vm, state, base, onBack = { openId = null }, onMenu = onMenu)
    }
}

@Composable
private fun MemoryBaseDetail(vm: AppViewModel, state: AppState, base: MemoryBase, onBack: () -> Unit, onMenu: (() -> Unit)? = null) {
    var text by remember { mutableStateOf("") }
    var status by remember(base.id) { mutableStateOf<String?>(null) }
    var confirmConvert by remember(base.id) { mutableStateOf(false) }
    var creatingSkill by remember(base.id) { mutableStateOf(false) }
    var editingSkillId by remember(base.id) { mutableStateOf<String?>(null) }
    val baseSkills = state.skills.filter { it.baseId == base.id }
    val other = if (base.type == MemoryType.SQLITE) MemoryType.PLAIN else MemoryType.SQLITE
    val otherLabel = stringResource(other.labelRes)
    val ctx = LocalContext.current
    ScreenScaffold(
        base.name,
        onMenu,
        scroll = true,
        actions = {
            IconButton(onClick = {
                vm.deleteMemoryBase(base.id)
                onBack()
            }) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.memory_delete_base)) }
        },
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.memory_back_all)) }
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusChip(stringResource(base.type.labelRes))
                Text(
                    stringResource(base.type.descriptionRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { confirmConvert = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.memory_convert_to, otherLabel), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (base.type == MemoryType.SQLITE) {
                    OutlinedButton(onClick = {
                        val n = vm.rebuildMemoryIndex()
                        status = ctx.getString(R.string.memory_index_rebuilt, n)
                    }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.memory_rebuild_index), maxLines = 2, overflow = TextOverflow.Ellipsis) }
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
            label = { Text(stringResource(R.string.memory_new_fact)) },
        )
        Button(
            enabled = text.isNotBlank(),
            onClick = {
                vm.addFact(base.id, text)
                text = ""
            },
        ) { Text(stringResource(R.string.add)) }
        if (base.facts.isEmpty()) {
            EmptyState(
                icon = Icons.Default.Star,
                title = stringResource(R.string.memory_no_facts_title),
                text = stringResource(R.string.memory_no_facts_text),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                base.facts.reversed().forEach { f ->
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(f.text, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (f.fromAgent) stringResource(R.string.memory_fact_agent) else stringResource(R.string.memory_fact_manual),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { vm.deleteFact(base.id, f.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.memory_delete_fact))
                            }
                        }
                    }
                }
            }
        }
        // Навыки этой базы: агент видит их в чатах, где база активна.
        Text(stringResource(R.string.nav_skills), style = MaterialTheme.typography.titleSmall)
        if (baseSkills.isEmpty()) {
            Text(
                stringResource(R.string.skills_empty_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        baseSkills.forEach { s ->
            AppCard(onClick = { editingSkillId = s.id }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            s.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = s.enabled, onCheckedChange = { vm.upsertSkill(s.copy(enabled = it)) })
                }
            }
        }
        OutlinedButton(onClick = { creatingSkill = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.skill_add))
        }
    }
    if (creatingSkill) {
        SkillEditor(
            initial = Skill(name = "", description = "", instructions = "", baseId = base.id),
            exists = false,
            bases = listOf(base),
            lockBase = true,
            onSave = {
                vm.upsertSkill(it)
                creatingSkill = false
            },
            onDelete = {},
            onDismiss = { creatingSkill = false },
        )
    }
    editingSkillId?.let { sid ->
        val s = state.skills.firstOrNull { it.id == sid } ?: return@let
        SkillEditor(
            initial = s,
            exists = true,
            bases = listOf(base),
            lockBase = true,
            onSave = {
                vm.upsertSkill(it)
                editingSkillId = null
            },
            onDelete = {
                vm.deleteSkill(s.id)
                editingSkillId = null
            },
            onDismiss = { editingSkillId = null },
        )
    }
    if (confirmConvert) {
        AlertDialog(
            onDismissRequest = { confirmConvert = false },
            title = { Text(stringResource(R.string.memory_convert_title)) },
            text = {
                Text(stringResource(R.string.memory_convert_text, base.name, otherLabel, base.facts.size))
            },
            confirmButton = {
                Button(onClick = {
                    vm.convertMemoryBase(base.id, other)
                    status = ctx.getString(R.string.memory_converted, otherLabel)
                    confirmConvert = false
                }) { Text(stringResource(R.string.memory_convert_action)) }
            },
            dismissButton = { TextButton(onClick = { confirmConvert = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

// ---------- Навыки ----------

@Composable
fun SkillsScreen(vm: AppViewModel, state: AppState, onMenu: (() -> Unit)? = null) {
    var editing by remember { mutableStateOf<Skill?>(null) }
    var filterBaseId by rememberSaveable { mutableStateOf<String?>(null) }
    // Если отфильтрованная база исчезла — показываем все навыки.
    val effectiveFilter = filterBaseId?.takeIf { id -> state.memoryBases.any { it.id == id } }
    val defaultBaseId = state.settings.lastActiveBaseId?.takeIf { id -> state.memoryBases.any { it.id == id } }
        ?: state.memoryBases.firstOrNull()?.id
    fun newSkill() {
        editing = Skill(name = "", description = "", instructions = "", baseId = defaultBaseId)
    }

    ScreenScaffold(
        stringResource(R.string.nav_skills),
        onMenu,
        actions = {
            IconButton(onClick = { newSkill() }) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.skills_create))
            }
        },
    ) {
        Text(
            stringResource(R.string.skills_intro),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.memoryBases.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = effectiveFilter == null,
                    onClick = { filterBaseId = null },
                    label = { Text(stringResource(R.string.filter_all)) },
                )
                state.memoryBases.forEach { b ->
                    FilterChip(
                        selected = effectiveFilter == b.id,
                        onClick = { filterBaseId = b.id },
                        label = { Text(b.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
        val visible = state.skills.filter { effectiveFilter == null || it.baseId == effectiveFilter }
        if (state.skills.isEmpty()) {
            EmptyState(
                icon = Icons.Default.Build,
                title = stringResource(R.string.skills_empty_title),
                text = stringResource(R.string.skills_empty_text),
                actionLabel = stringResource(R.string.skills_create),
                onAction = { newSkill() },
            )
        } else if (visible.isEmpty()) {
            Text(
                stringResource(R.string.skills_empty_title),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(visible, key = { it.id }) { s ->
                    AppCard(onClick = { editing = s }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    s.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                state.memoryBases.firstOrNull { it.id == s.baseId }?.let { b ->
                                    Text(
                                        stringResource(R.string.arg_base, b.name),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (s.createdByAgent) {
                                    StatusChip(stringResource(R.string.skill_created_by_agent))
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
            bases = state.memoryBases,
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
    bases: List<MemoryBase>,
    lockBase: Boolean = false,
    onSave: (Skill) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var description by remember { mutableStateOf(initial.description) }
    var instructions by remember { mutableStateOf(initial.instructions) }
    var baseId by remember {
        mutableStateOf(initial.baseId?.takeIf { id -> bases.any { it.id == id } } ?: bases.firstOrNull()?.id)
    }
    val compact = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (exists) R.string.skill_edit_title else R.string.skill_new_title)) },
        text = {
            Column(
                Modifier.heightIn(max = if (compact) 160.dp else 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.name_label)) }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text(stringResource(R.string.skill_when_label)) })
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text(stringResource(R.string.skill_instructions_label)) },
                    modifier = Modifier.heightIn(min = 120.dp),
                )
                Text(stringResource(R.string.skill_base_label), style = MaterialTheme.typography.titleSmall)
                if (bases.isEmpty()) {
                    Text(
                        stringResource(R.string.skill_base_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    bases.forEach { b ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !lockBase) { baseId = b.id }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = baseId == b.id,
                                enabled = !lockBase,
                                onClick = { if (!lockBase) baseId = b.id },
                            )
                            Text(b.name)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && instructions.isNotBlank() && baseId != null,
                onClick = {
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            description = description.trim(),
                            instructions = instructions.trim(),
                            baseId = baseId,
                        ),
                    )
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (exists) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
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
    BackHandler(enabled = project != null) { openId = null }

    if (project == null) {
        ScreenScaffold(
            stringResource(R.string.nav_projects),
            onMenu,
            actions = {
                IconButton(onClick = { creating = true }) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.project_create)) }
            },
        ) {
            Text(
                stringResource(R.string.projects_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.projects.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.Folder,
                    title = stringResource(R.string.projects_empty_title),
                    text = stringResource(R.string.projects_empty_text),
                    actionLabel = stringResource(R.string.project_create),
                    onAction = { creating = true },
                )
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.projects, key = { it.id }) { p ->
                        AppCard(onClick = { openId = p.id }) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.project_card_counts, p.memoryBaseIds.size, projectSkills(state, p).size),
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
                title = stringResource(R.string.project_new_title),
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
        stringResource(R.string.project_title),
        onMenu,
        scroll = true,
        actions = {
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.project_delete)) }
        },
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.project_back_all)) }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.name_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = instructions,
            onValueChange = { instructions = it },
            label = { Text(stringResource(R.string.project_instructions_label)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
        )

        Text(stringResource(R.string.project_folder_title), style = MaterialTheme.typography.titleSmall)
        Text(
            folder?.let { DocumentFile.fromTreeUri(ctx, Uri.parse(it))?.name }
                ?: stringResource(R.string.project_folder_none),
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { folderPicker.launch(null) }) {
                Text(stringResource(if (folder == null) R.string.choose_folder else R.string.change_folder))
            }
            if (folder != null) TextButton(onClick = { folder = null }) { Text(stringResource(R.string.reset)) }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.project_memory_bases), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { createBase = true }) { Text(stringResource(R.string.project_new_base)) }
        }
        Text(
            stringResource(R.string.project_memory_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.memoryBases.isEmpty()) {
            Text(stringResource(R.string.memory_bases_none), style = MaterialTheme.typography.bodySmall)
        }
        state.memoryBases.forEach { b ->
            CheckRow(
                stringResource(R.string.project_memory_row, b.name, stringResource(b.type.labelRes), b.facts.size),
                b.id in bases,
            ) { on ->
                val newBases = if (on) bases + b.id else bases - b.id
                bases = newBases
                vm.upsertProject(project.copy(memoryBaseIds = newBases))
            }
        }
        TextButton(onClick = onOpenMemory) { Text(stringResource(R.string.project_open_memory)) }

        Text(stringResource(R.string.nav_skills), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.project_skills_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text(stringResource(R.string.project_chats_title), style = MaterialTheme.typography.titleSmall)
        if (projectChats.isEmpty()) {
            Text(stringResource(R.string.project_chats_none), style = MaterialTheme.typography.bodySmall)
        }
        projectChats.forEach { chat ->
            AppCard(onClick = { onPickChat(chat.id) }) {
                Text(chat.title.ifBlank { stringResource(R.string.new_chat) }, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(
                    stringResource(R.string.project_chat_messages, chat.messages.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (hasChanges) {
            Text(
                stringResource(R.string.project_unsaved),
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
                    )
                )
            }) { Text(stringResource(R.string.save)) }
            OutlinedButton(onClick = onOpenChat) { Text(stringResource(R.string.project_open_chat)) }
        }
    }

    if (createBase) {
        ScopedNameDialog(
            title = stringResource(R.string.memory_new_base),
            projects = state.projects,
            initialProjectId = project.id,
            onConfirm = { baseName, projectId, type ->
                val base = MemoryBase(name = baseName, projectId = projectId, type = type)
                vm.upsertMemoryBase(base)
                if (projectId == project.id) {
                    val newBases = bases + base.id
                    bases = newBases
                    vm.upsertProject(project.copy(memoryBaseIds = newBases))
                }
                createBase = false
            },
            onDismiss = { createBase = false },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.project_delete_title)) },
            text = {
                Text(stringResource(R.string.project_delete_text, project.name))
            },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = false
                    vm.deleteProject(project.id)
                    onBack()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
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
        stringResource(R.string.nav_files),
        onMenu,
        actions = {
            IconButton(onClick = { refresh++ }) { Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh)) }
        },
    ) {
        Text(
            stringResource(R.string.files_intro),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (files.isEmpty()) {
            EmptyState(
                icon = Icons.Default.InsertDriveFile,
                title = stringResource(R.string.files_empty_title),
                text = stringResource(R.string.files_empty_text),
                actionLabel = stringResource(R.string.refresh),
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
                                    stringResource(R.string.files_size, f.length()),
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
                val readFailed = stringResource(R.string.files_read_failed)
                Text(
                    runCatching { f.readText().take(20_000) }.getOrElse { readFailed },
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton(onClick = { viewing = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}
