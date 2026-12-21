@file:OptIn(ExperimentalMaterial3Api::class)

package com.varkula.app.ui

import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import com.varkula.app.net.fetchModels
import androidx.documentfile.provider.DocumentFile
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlin.coroutines.cancellation.CancellationException
import com.varkula.app.model.AppState
import com.varkula.app.model.AutonomyMode
import com.varkula.app.model.Protocol
import com.varkula.app.model.TtsEngine
import com.varkula.app.model.ProviderConfig
import com.varkula.app.model.ReasoningLevel
import com.varkula.app.model.providerPresets
import com.varkula.app.util.has

private val SuccessColor = Color(0xFF2E7D32)

// ---------- Провайдеры API ----------

@Composable
fun ProvidersScreen(vm: AppViewModel, state: AppState, onMenu: (() -> Unit)? = null) {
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
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.providers.isEmpty()) {
            EmptyState(
                icon = Icons.Default.Hub,
                title = "Пока нет провайдеров",
                text = "Добавьте OpenAI, Claude, Gemini или собственный API-адрес.",
                actionLabel = "Добавить провайдера",
                onAction = { creating = true },
            )
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.providers, key = { it.id }) { p ->
                    val active = state.settings.activeProviderId == p.id
                    AppCard(selected = active, onClick = { editing = p }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = active, onClick = { vm.setActiveProvider(p.id) })
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${p.protocol.label} · ${p.model}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    p.baseUrl,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            if (active) StatusChip("Активен", SuccessColor)
                            IconButton(onClick = { editing = p }) {
                                Icon(Icons.Default.Edit, contentDescription = "Изменить")
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        ProviderPickerDialog(
            onPick = { picked ->
                creating = false
                editing = picked
            },
            onDismiss = { creating = false },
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
    var attempted by remember { mutableStateOf(false) }
    var typeMenu by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var loadingModels by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var pickerOpen by remember { mutableStateOf(false) }
    var retryKey by remember { mutableIntStateOf(0) }

    val nameError = attempted && name.isBlank()
    val urlValid = baseUrl.trim().startsWith("https://") || baseUrl.trim().startsWith("http://")
    val urlError = attempted && !urlValid
    val modelError = attempted && model.isBlank()

    // Как только введены ключ и адрес, подгружаем доступные модели (с паузой, пока пользователь печатает).
    LaunchedEffect(apiKey.trim(), baseUrl.trim(), protocol, retryKey) {
        models = emptyList()
        loadError = null
        loadingModels = false
        if (apiKey.isBlank() || !urlValid) return@LaunchedEffect
        delay(700)
        loadingModels = true
        try {
            val list = fetchModels(
                ProviderConfig(name = name, protocol = protocol, baseUrl = baseUrl.trim(), apiKey = apiKey.trim(), model = model),
            )
            models = list
            // Если поле модели пустое или введённой модели нет в списке провайдера — подставляем первую доступную.
            if (list.isNotEmpty() && (model.isBlank() || model.trim() !in list)) model = list.first()
            loadingModels = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = e.message ?: "Не удалось загрузить модели"
            loadingModels = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(if (exists) "Провайдер" else "Новый провайдер") },
        text = {
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    isError = nameError,
                    supportingText = { if (nameError) Text("Укажите название") },
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Тип API", style = MaterialTheme.typography.labelLarge)
                Box(Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { typeMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(protocol.label)
                    }
                    DropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                        Protocol.entries.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.label) },
                                onClick = {
                                    protocol = p
                                    typeMenu = false
                                },
                            )
                        }
                    }
                }
                Text(
                    if (protocol == Protocol.ANTHROPIC) "Формат Anthropic Messages (Claude)"
                    else "Формат OpenAI Chat Completions (OpenAI, Gemini, OpenRouter и др.)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Базовый URL") },
                    singleLine = true,
                    isError = urlError,
                    supportingText = { if (urlError) Text("Адрес должен начинаться с https://") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API-ключ") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showKey) "Скрыть ключ" else "Показать ключ",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                when {
                    loadingModels -> Text("Загружаю список моделей…", style = MaterialTheme.typography.bodySmall)
                    loadError != null -> Column {
                        Text(
                            loadError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = { retryKey++ }) { Text("Повторить") }
                    }
                    models.isNotEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Модель: ${model.ifBlank { "не выбрана" }}",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Доступно моделей: ${models.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { pickerOpen = true }) { Text("Сменить") }
                    }
                }
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text(if (models.isNotEmpty()) "Модель (можно ввести вручную)" else "Модель") },
                    singleLine = true,
                    isError = modelError,
                    supportingText = { if (modelError) Text("Укажите модель") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank() && urlValid && model.isNotBlank()) {
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            protocol = protocol,
                            baseUrl = baseUrl.trim(),
                            apiKey = apiKey.trim(),
                            model = model.trim(),
                        )
                    )
                } else {
                    attempted = true
                }
            }) { Text("Сохранить") }
        },
        dismissButton = {
            Row {
                if (exists) TextButton(onClick = onDelete) { Text("Удалить") }
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        },
    )
    if (pickerOpen) {
        ModelPickerDialog(
            models = models,
            current = model,
            onPick = {
                model = it
                pickerOpen = false
            },
            onDismiss = { pickerOpen = false },
        )
    }
}

@Composable
private fun ProviderPickerDialog(onPick: (ProviderConfig) -> Unit, onDismiss: () -> Unit) {
    val presets = remember { providerPresets() }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Добавить провайдера") },
        text = {
            LazyColumn(
                Modifier.heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "custom") {
                    AppCard(onClick = {
                        onPick(ProviderConfig(name = "", protocol = Protocol.OPENAI_COMPATIBLE, baseUrl = "", model = ""))
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProviderBadge("+")
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text("Свой провайдер…", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Свой адрес API и модель",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                items(presets, key = { it.id }) { preset ->
                    AppCard(onClick = { onPick(preset) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProviderBadge(preset.name.trim().take(1).uppercase())
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(
                                    preset.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${preset.protocol.label} · ${preset.baseUrl}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun ProviderBadge(letter: String) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            letter,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun ModelPickerDialog(models: List<String>, current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(models, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) models else models.filter { q in it.lowercase() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Модель") },
        text = {
            Column(Modifier.heightIn(max = 480.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Поиск модели") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                if (filtered.isEmpty()) {
                    Text(
                        "Ничего не найдено",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(filtered, key = { it }) { id ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onPick(id) }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = id == current, onClick = { onPick(id) })
                                Text(
                                    id,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

// ---------- Разрешения ----------

private data class PermItem(val permission: String, val title: String, val description: String, val icon: ImageVector)

private fun permissionItems(): List<PermItem> {
    val media = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    return listOf(
        PermItem(Manifest.permission.RECORD_AUDIO, "Микрофон", "Голосовой ввод и голосовой режим", Icons.Default.Mic),
        PermItem(Manifest.permission.CAMERA, "Камера", "Съёмка фото для вложения в чат", Icons.Default.Camera),
        PermItem(media, "Фото и медиа", "Доступ к галерее. Выбор через системный пикер работает и без него", Icons.Default.Photo),
        PermItem(Manifest.permission.POST_NOTIFICATIONS, "Уведомления", "Сообщения о завершении долгих задач агента", Icons.Default.Notifications),
    )
}

@Composable
fun PermissionsScreen(onMenu: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh++
    }
    val rows = remember(refresh) { permissionItems().map { it to ctx.has(it.permission) } }

    ScreenScaffold("Разрешения", onMenu, scroll = true) {
        Text(
            "Разрешения запрашиваются только для функций, которыми вы пользуетесь. Файлы агента хранятся в приватной папке приложения.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { (item, granted) ->
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                item.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusChip(
                            if (granted) "Выдано" else "Не выдано",
                            if (granted) SuccessColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!granted) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { openAppSettings(ctx) }) { Text("Настройки") }
                            Button(onClick = { launcher.launch(arrayOf(item.permission)) }) { Text("Запросить") }
                        }
                    }
                }
            }
        }
    }
}

private fun openAppSettings(ctx: android.content.Context) {
    ctx.startActivity(
        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

// ---------- Настройки ----------

@Composable
fun SettingsScreen(vm: AppViewModel, state: AppState, onMenu: (() -> Unit)? = null) {
    ScreenScaffold("Настройки", onMenu, scroll = true) {
        GeneralFolderCard(vm, state)
        UpdateCard(vm)
        AppCard {
            Text("Режим автономии", style = MaterialTheme.typography.titleMedium)
            Text(
                "Насколько самостоятельно агент действует без вашего подтверждения.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AutonomyMode.entries.forEach { m ->
                val selected = state.settings.autonomy == m
                AppCard(selected = selected, onClick = { vm.updateSettings { it.copy(autonomy = m) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected, onClick = { vm.updateSettings { it.copy(autonomy = m) } })
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(m.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                m.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        AppCard {
            Text("Уровень рассуждения по умолчанию", style = MaterialTheme.typography.titleMedium)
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
                "Можно изменить и во время чата. Для моделей без поддержки рассуждения параметр игнорируется.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Озвучивать ответы", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "В голосовом режиме ответы читаются вслух",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.settings.voiceReplies,
                    onCheckedChange = { on -> vm.updateSettings { it.copy(voiceReplies = on) } },
                )
            }
        }

        AppCard {
            Text("Движок озвучки", style = MaterialTheme.typography.titleMedium)
            TtsEngine.entries.forEach { e ->
                val selected = state.settings.ttsEngine == e
                AppCard(selected = selected, onClick = { vm.updateSettings { it.copy(ttsEngine = e) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected, onClick = { vm.updateSettings { it.copy(ttsEngine = e) } })
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(e.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                e.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (state.settings.ttsEngine == TtsEngine.GOOGLE_CLOUD) {
                OutlinedTextField(
                    value = state.settings.googleTtsKey,
                    onValueChange = { v -> vm.updateSettings { it.copy(googleTtsKey = v.trim()) } },
                    label = { Text("API-ключ Google Cloud") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Нужен ключ с включённым Cloud Text-to-Speech. Если сервис недоступен, озвучка переключается на системный голос.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Папка на устройстве для чатов без проекта: агент пишет туда через системный выбор папок. */
@Composable
private fun GeneralFolderCard(vm: AppViewModel, state: AppState) {
    val ctx = LocalContext.current
    val folder = state.settings.generalFolderUri
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            vm.updateSettings { it.copy(generalFolderUri = uri.toString()) }
        }
    }
    AppCard {
        Text("Папка для чатов без проекта", style = MaterialTheme.typography.titleMedium)
        Text(
            folder?.let { DocumentFile.fromTreeUri(ctx, Uri.parse(it))?.name }
                ?: "Не выбрана: файлы агента лежат во внутренней папке приложения.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch(null) }) { Text(if (folder == null) "Выбрать папку" else "Сменить") }
            if (folder != null) {
                TextButton(onClick = { vm.updateSettings { it.copy(generalFolderUri = null) } }) { Text("Сбросить") }
            }
        }
    }
}

/** Версия приложения и ручная проверка обновлений. */
@Composable
private fun UpdateCard(vm: AppViewModel) {
    val status by vm.updateStatus.collectAsState()
    AppCard {
        Text("Обновления", style = MaterialTheme.typography.titleMedium)
        Text(
            "Версия ${com.varkula.app.BuildConfig.VERSION_NAME}. Приложение само проверяет релизы при запуске.",
            style = MaterialTheme.typography.bodySmall,
        )
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        OutlinedButton(onClick = { vm.checkForUpdates(manual = true) }) { Text("Проверить обновления") }
    }
}
