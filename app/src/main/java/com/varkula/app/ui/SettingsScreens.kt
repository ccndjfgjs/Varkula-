@file:OptIn(ExperimentalMaterial3Api::class)

package com.varkula.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.varkula.app.model.AppState
import com.varkula.app.model.AutonomyMode
import com.varkula.app.model.Protocol
import com.varkula.app.model.ProviderConfig
import com.varkula.app.model.ReasoningLevel
import com.varkula.app.model.providerPresets
import com.varkula.app.util.has

// ---------- Провайдеры API ----------

@Composable
fun ProvidersScreen(vm: AppViewModel, state: AppState, onMenu: () -> Unit) {
    var editing by remember { mutableStateOf<ProviderConfig?>(null) }
    var creating by remember { mutableStateOf(false) }

    ScreenScaffold(
        "Провайдеры API",
        onMenu,
        actions = {
            IconButton(onClick = { creating = true }) { Icon(Icons.Default.Add, contentDescription = "Добавить") }
        },
    ) {
        Text(
            "Ключи хранятся только на этом устройстве. Выберите активного провайдера переключателем слева.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (state.providers.isEmpty()) EmptyHint("Провайдеров пока нет. Нажмите «+», чтобы добавить OpenAI, Claude, Gemini или свой адрес.")
        LazyColumn(Modifier.weight(1f)) {
            items(state.providers, key = { it.id }) { p ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { editing = p }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = state.settings.activeProviderId == p.id,
                            onClick = { vm.setActiveProvider(p.id) },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text("${p.protocol.label} · ${p.model}", style = MaterialTheme.typography.bodySmall)
                            Text(p.baseUrl, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("Добавить провайдера") },
            text = {
                Column {
                    providerPresets().forEach { preset ->
                        TextButton(onClick = {
                            creating = false
                            editing = preset
                        }) { Text(preset.name) }
                    }
                    TextButton(onClick = {
                        creating = false
                        editing = ProviderConfig(name = "", protocol = Protocol.OPENAI_COMPATIBLE, baseUrl = "", model = "")
                    }) { Text("Свой провайдер…") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Отмена") } },
        )
    }

    editing?.let { p ->
        ProviderEditor(
            initial = p,
            exists = state.providers.any { it.id == p.id },
            onSave = {
                vm.upsertProvider(it)
                editing = null
            },
            onDelete = {
                vm.deleteProvider(p.id)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun ProviderEditor(
    initial: ProviderConfig,
    exists: Boolean,
    onSave: (ProviderConfig) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var protocol by remember { mutableStateOf(initial.protocol) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var model by remember { mutableStateOf(initial.model) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exists) "Провайдер" else "Новый провайдер") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Название") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Protocol.entries.forEach { p ->
                        FilterChip(selected = protocol == p, onClick = { protocol = p }, label = { Text(p.label) })
                    }
                }
                OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Базовый URL") }, singleLine = true)
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API-ключ") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Модель") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && baseUrl.isNotBlank() && model.isNotBlank(),
                onClick = {
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            protocol = protocol,
                            baseUrl = baseUrl.trim(),
                            apiKey = apiKey.trim(),
                            model = model.trim(),
                        )
                    )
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

// ---------- Разрешения ----------

private fun permissionItems(): List<Triple<String, String, String>> {
    val media = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    return listOf(
        Triple(Manifest.permission.RECORD_AUDIO, "Микрофон", "Голосовой ввод и голосовой режим"),
        Triple(Manifest.permission.CAMERA, "Камера", "Съёмка фото для вложения в чат"),
        Triple(media, "Фото и медиа", "Доступ к галерее. Выбор через системный пикер работает и без этого разрешения"),
        Triple(Manifest.permission.POST_NOTIFICATIONS, "Уведомления", "Сообщения о завершении долгих задач агента"),
    )
}

@Composable
fun PermissionsScreen(onMenu: () -> Unit) {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh++
    }
    val rows = remember(refresh) { permissionItems().map { it to ctx.has(it.first) } }

    ScreenScaffold("Разрешения", onMenu, scroll = true) {
        Text(
            "Разрешения запрашиваются только для функций, которыми вы пользуетесь. " +
                "Файлы агента хранятся в приватной папке приложения и не требуют доступа ко всему хранилищу.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.padding(4.dp))
        rows.forEach { (item, granted) ->
            val (perm, title, desc) = item
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(desc, style = MaterialTheme.typography.bodySmall)
                        Text(
                            if (granted) "Выдано" else "Не выдано",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!granted) {
                        OutlinedButton(onClick = { launcher.launch(arrayOf(perm)) }) { Text("Запросить") }
                    }
                }
            }
        }
    }
}

// ---------- Настройки ----------

@Composable
fun SettingsScreen(vm: AppViewModel, state: AppState, onMenu: () -> Unit) {
    ScreenScaffold("Настройки", onMenu, scroll = true) {
        Text("Режим автономии", style = MaterialTheme.typography.titleSmall)
        AutonomyMode.entries.forEach { m ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.updateSettings { it.copy(autonomy = m) } }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = state.settings.autonomy == m, onClick = { vm.updateSettings { it.copy(autonomy = m) } })
                Column {
                    Text(m.label)
                    Text(m.description, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Spacer(Modifier.padding(8.dp))
        Text("Уровень рассуждения по умолчанию", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReasoningLevel.entries.forEach { lvl ->
                FilterChip(
                    selected = state.settings.reasoning == lvl,
                    onClick = { vm.updateSettings { it.copy(reasoning = lvl) } },
                    label = { Text(lvl.label) },
                )
            }
        }
        Text(
            "Можно менять и в чате. Модель должна поддерживать рассуждение; для остальных параметр игнорируется или отклоняется API.",
            style = MaterialTheme.typography.bodySmall,
        )

        Spacer(Modifier.padding(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = state.settings.voiceReplies,
                onCheckedChange = { on -> vm.updateSettings { it.copy(voiceReplies = on) } },
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Озвучивать ответы", style = MaterialTheme.typography.titleSmall)
                Text("В голосовом режиме ответы читаются вслух", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
