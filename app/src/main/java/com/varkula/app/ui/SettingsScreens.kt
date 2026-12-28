@file:OptIn(ExperimentalMaterial3Api::class)

package com.varkula.app.ui

import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import com.varkula.app.net.TermuxMcp
import com.varkula.app.net.fetchModelCatalog
import androidx.documentfile.provider.DocumentFile
import android.Manifest
import android.content.Intent
import android.content.res.Configuration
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Camera
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlin.coroutines.cancellation.CancellationException
import androidx.annotation.StringRes
import com.varkula.app.R
import androidx.compose.ui.res.stringResource
import com.varkula.app.agent.formatExactTokens
import com.varkula.app.agent.resolveContextLimit
import com.varkula.app.i18n.AppLocale
import com.varkula.app.i18n.UiLanguage
import com.varkula.app.model.AppState
import com.varkula.app.model.Protocol
import com.varkula.app.model.TtsEngine
import com.varkula.app.model.ProviderConfig
import com.varkula.app.model.UserPreset
import com.varkula.app.model.providerPresets
import com.varkula.app.model.toProviderDraft
import com.varkula.app.util.has

private val SuccessColor = Color(0xFF2E7D32)

// ---------- Провайдеры API ----------

@Composable
fun ProvidersScreen(vm: AppViewModel, state: AppState, onMenu: (() -> Unit)? = null) {
    var editing by remember { mutableStateOf<ProviderConfig?>(null) }
    var creating by remember { mutableStateOf(false) }

    ScreenScaffold(
        stringResource(R.string.nav_providers),
        onMenu,
        actions = {
            IconButton(onClick = { creating = true }) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add)) }
        },
    ) {
        Text(
            stringResource(R.string.keys_local_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.providers.isEmpty()) {
            EmptyState(
                icon = Icons.Default.Hub,
                title = stringResource(R.string.no_providers_title),
                text = stringResource(R.string.no_providers_text),
                actionLabel = stringResource(R.string.add_provider),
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
                                    stringResource(R.string.provider_line, stringResource(p.protocol.labelRes), p.model),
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
                            if (active) StatusChip(stringResource(R.string.active), SuccessColor)
                            IconButton(onClick = { editing = p }) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.edit))
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        ProviderPickerDialog(
            userPresets = state.settings.userPresets,
            onPick = { picked ->
                creating = false
                editing = picked
            },
            onRemoveUserPreset = { preset ->
                vm.updateSettings { s -> s.copy(userPresets = s.userPresets.filterNot { it.id == preset.id }) }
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
    var fetchedLimits by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var loadingModels by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var pickerOpen by remember { mutableStateOf(false) }
    var retryKey by remember { mutableIntStateOf(0) }

    val nameError = attempted && name.isBlank()
    val urlValid = baseUrl.trim().startsWith("https://") || baseUrl.trim().startsWith("http://")
    val urlError = attempted && !urlValid
    val modelError = attempted && model.isBlank()
    val ctx = LocalContext.current

    // Как только введены ключ и адрес, подгружаем доступные модели (с паузой, пока пользователь печатает).
    LaunchedEffect(apiKey.trim(), baseUrl.trim(), protocol, retryKey) {
        models = emptyList()
        fetchedLimits = emptyMap()
        loadError = null
        loadingModels = false
        if (apiKey.isBlank() || !urlValid) return@LaunchedEffect
        delay(700)
        loadingModels = true
        try {
            val catalog = fetchModelCatalog(
                ProviderConfig(name = name, protocol = protocol, baseUrl = baseUrl.trim(), apiKey = apiKey.trim(), model = model),
                ctx,
            )
            models = catalog.models
            fetchedLimits = catalog.limits
            // Если поле модели пустое или введённой модели нет в списке провайдера — подставляем первую доступную.
            if (catalog.models.isNotEmpty() && (model.isBlank() || model.trim() !in catalog.models)) model = catalog.models.first()
            loadingModels = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = e.message ?: ctx.getString(R.string.load_models_failed)
            loadingModels = false
        }
    }

    val compact = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(if (exists) R.string.provider_edit else R.string.provider_new)) },
        text = {
            Column(
                Modifier.heightIn(max = if (compact) 160.dp else 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name_label)) },
                    singleLine = true,
                    isError = nameError,
                    supportingText = { if (nameError) Text(stringResource(R.string.provide_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(stringResource(R.string.api_type), style = MaterialTheme.typography.labelLarge)
                Box(Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { typeMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(protocol.labelRes))
                    }
                    DropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                        Protocol.entries.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(stringResource(p.labelRes)) },
                                onClick = {
                                    protocol = p
                                    typeMenu = false
                                },
                            )
                        }
                    }
                }
                Text(
                    if (protocol == Protocol.ANTHROPIC) stringResource(R.string.format_anthropic)
                    else stringResource(R.string.format_openai),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(stringResource(R.string.base_url)) },
                    singleLine = true,
                    isError = urlError,
                    supportingText = { if (urlError) Text(stringResource(R.string.url_must_https)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(stringResource(R.string.api_key)) },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showKey) stringResource(R.string.hide_key) else stringResource(R.string.show_key),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                when {
                    loadingModels -> Text(stringResource(R.string.loading_models), style = MaterialTheme.typography.bodySmall)
                    loadError != null -> Column {
                        Text(
                            loadError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = { retryKey++ }) { Text(stringResource(R.string.retry)) }
                    }
                    models.isNotEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.model_selected, model.ifBlank { stringResource(R.string.model_none_selected) }),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(R.string.models_available, models.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { pickerOpen = true }) { Text(stringResource(R.string.change)) }
                    }
                }
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text(stringResource(if (models.isNotEmpty()) R.string.model_manual else R.string.model_label)) },
                    singleLine = true,
                    isError = modelError,
                    supportingText = { if (modelError) Text(stringResource(R.string.provide_model)) },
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
                            // Прежние запомненные лимиты сохраняем, свежие из /models — дополняют их.
                            modelLimits = initial.modelLimits + fetchedLimits,
                        )
                    )
                } else {
                    attempted = true
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (exists) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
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
private fun ProviderPickerDialog(
    userPresets: List<UserPreset>,
    onPick: (ProviderConfig) -> Unit,
    onRemoveUserPreset: (UserPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    val presets = remember { providerPresets() }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(R.string.add_provider)) },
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
                                Text(stringResource(R.string.custom_provider), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.custom_provider_hint),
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
                if (userPresets.isNotEmpty()) {
                    item(key = "user-presets-header") {
                        Text(
                            stringResource(R.string.my_presets),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(userPresets, key = { "user-" + it.id }) { preset ->
                        AppCard(onClick = { onPick(preset.toProviderDraft()) }) {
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
                                        stringResource(R.string.provider_line, stringResource(preset.protocol.labelRes), preset.baseUrl),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { onRemoveUserPreset(preset) }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                                }
                            }
                        }
                    }
                    item(key = "builtin-presets-header") {
                        Text(
                            stringResource(R.string.builtin_presets),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                                    stringResource(R.string.provider_line, stringResource(preset.protocol.labelRes), preset.baseUrl),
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
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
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
        title = { Text(stringResource(R.string.model_label)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.search_model)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                if (filtered.isEmpty()) {
                    Text(
                        stringResource(R.string.nothing_found),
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
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

// ---------- Разрешения ----------

private data class PermItem(
    val permission: String,
    @StringRes val titleRes: Int,
    @StringRes val descriptionRes: Int,
    val icon: ImageVector,
)

private fun permissionItems(): List<PermItem> {
    val media = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    return listOf(
        PermItem(Manifest.permission.RECORD_AUDIO, R.string.perm_mic, R.string.perm_mic_desc, Icons.Default.Mic),
        PermItem(Manifest.permission.CAMERA, R.string.perm_camera, R.string.perm_camera_desc, Icons.Default.Camera),
        PermItem(media, R.string.perm_media, R.string.perm_media_desc, Icons.Default.Photo),
        PermItem(Manifest.permission.POST_NOTIFICATIONS, R.string.perm_notifications, R.string.perm_notifications_desc, Icons.Default.Notifications),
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

    ScreenScaffold(stringResource(R.string.nav_permissions), onMenu, scroll = true) {
        Text(
            stringResource(R.string.permissions_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { (item, granted) ->
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(stringResource(item.titleRes), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(item.descriptionRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusChip(
                            stringResource(if (granted) R.string.granted else R.string.not_granted),
                            if (granted) SuccessColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!granted) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { openAppSettings(ctx) }) { Text(stringResource(R.string.open_settings)) }
                            Button(onClick = { launcher.launch(arrayOf(item.permission)) }) { Text(stringResource(R.string.request)) }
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
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ScreenScaffold(stringResource(R.string.nav_settings), onMenu, scroll = true) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.settings_tab_general)) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.settings_tab_mcp)) })
        }
        if (tab == 0) {
            GeneralFolderCard(vm, state)
            ContextLimitCard(vm, state)
            UpdateCard(vm)
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.voice_replies), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.voice_replies_desc),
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
            Text(stringResource(R.string.tts_engine), style = MaterialTheme.typography.titleMedium)
            TtsEngine.entries.forEach { e ->
                val selected = state.settings.ttsEngine == e
                AppCard(selected = selected, onClick = { vm.updateSettings { it.copy(ttsEngine = e) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected, onClick = { vm.updateSettings { it.copy(ttsEngine = e) } })
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(stringResource(e.labelRes), style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(e.descriptionRes),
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
                    label = { Text(stringResource(R.string.google_tts_key)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.google_tts_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        AppCard {
            Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.language_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            UiLanguage.entries.forEach { lang ->
                val selected = state.settings.uiLanguage == lang
                AppCard(selected = selected, onClick = {
                    vm.updateSettings { it.copy(uiLanguage = lang) }
                    // Применяем язык сразу: пересоздаём Activity с новой локализацией.
                    AppLocale.findActivity(ctx)?.recreate()
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selected, onClick = {
                            vm.updateSettings { it.copy(uiLanguage = lang) }
                            AppLocale.findActivity(ctx)?.recreate()
                        })
                        Text(stringResource(lang.labelRes), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        } else {
            TermuxMcpCard(vm, state)
        }
    }
}

/** Кастомный мост к MCP-серверу в Termux: инструменты агента termux_mcp_* без root. */
// Одна готовая команда для «быстрой настройки» (вариант Б): ставит python и termux-mcp,
// потом запускает сервер в фоне. Ноль разрешений и ноль правок termux.properties.
private const val TERMUX_SETUP_CMD =
    "pkg install -y python && pip install termux-mcp && nohup termux-native-mcp > ~/mcp.log 2>&1 &"
@Composable
private fun TermuxMcpCard(vm: AppViewModel, state: AppState) {
    val ctx = LocalContext.current
    val cfg = state.settings.termuxMcp
    var url by remember(cfg.url) { mutableStateOf(cfg.url) }
    var token by remember(cfg.token) { mutableStateOf(cfg.token) }
    var showToken by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val termuxInstalled = remember { ctx.packageManager.getLaunchIntentForPackage("com.termux") != null }
    var copiedMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.termux_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.termux_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = cfg.enabled,
                onCheckedChange = { on ->
                    vm.updateSettings { it.copy(termuxMcp = it.termuxMcp.copy(enabled = on)) }
                    status = null
                },
            )
        }
        if (cfg.enabled) {
            OutlinedTextField(
                value = url,
                onValueChange = { v -> url = v; vm.updateSettings { it.copy(termuxMcp = it.termuxMcp.copy(url = v.trim())) } },
                label = { Text(stringResource(R.string.termux_url)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = token,
                onValueChange = { v -> token = v; vm.updateSettings { it.copy(termuxMcp = it.termuxMcp.copy(token = v.trim())) } },
                label = { Text(stringResource(R.string.termux_token)) },
                singleLine = true,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { showToken = !showToken }) {
                        Text(stringResource(if (showToken) R.string.hide_key else R.string.show_key))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.termux_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = {
                    checking = true
                    status = ctx.getString(R.string.termux_checking)
                    scope.launch(Dispatchers.IO) {
                        val result = runCatching { TermuxMcp.listTools(cfg, ctx) }
                        withContext(Dispatchers.Main) {
                            checking = false
                            status = result.fold(
                                onSuccess = { ctx.getString(R.string.termux_ok, it.size) },
                                onFailure = { it.message ?: ctx.getString(R.string.termux_unreachable) },
                            )
                        }
                    }
                },
                enabled = !checking,
            ) { Text(stringResource(if (checking) R.string.termux_checking else R.string.termux_check)) }
            status?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.termux_setup_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.termux_setup_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (termuxInstalled) {
            OutlinedButton(
                onClick = {
                    clipboard.setText(AnnotatedString(TERMUX_SETUP_CMD))
                    copiedMsg = ctx.getString(R.string.termux_copied)
                    try {
                        ctx.startActivity(
                            ctx.packageManager.getLaunchIntentForPackage("com.termux")!!
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                        copiedMsg = ctx.getString(R.string.termux_not_installed)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.termux_copy_open)) }
        } else {
            Text(
                stringResource(R.string.termux_not_installed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            OutlinedButton(
                onClick = {
                    try {
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                        copiedMsg = ctx.getString(R.string.termux_not_installed)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.termux_open_fdroid)) }
        }
        copiedMsg?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            SelectionContainer {
                Text(
                    TERMUX_SETUP_CMD,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.padding(10.dp),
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
        Text(stringResource(R.string.general_folder), style = MaterialTheme.typography.titleMedium)
        Text(
            folder?.let { DocumentFile.fromTreeUri(ctx, Uri.parse(it))?.name }
                ?: stringResource(R.string.general_folder_none),
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch(null) }) {
                Text(stringResource(if (folder == null) R.string.choose_folder else R.string.change))
            }
            if (folder != null) {
                TextButton(onClick = { vm.updateSettings { it.copy(generalFolderUri = null) } }) { Text(stringResource(R.string.reset)) }
            }
        }
    }
}

/** Ручной лимит контекстного окна: 0 — брать из справочника по названию активной модели. */
@Composable
private fun ContextLimitCard(vm: AppViewModel, state: AppState) {
    val provider = state.providers.firstOrNull { it.id == state.settings.activeProviderId } ?: state.providers.firstOrNull()
    val model = provider?.model.orEmpty()
    val autoLimit = resolveContextLimit(model, 0, provider?.modelLimits.orEmpty(), provider?.protocol)
    val override = state.settings.contextLimitOverride
    AppCard {
        Text(stringResource(R.string.context_limit_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.context_limit_desc, formatExactTokens(autoLimit)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = if (override > 0) override.toString() else "",
            onValueChange = { v ->
                val digits = v.filter { it.isDigit() }.take(9)
                vm.updateSettings { it.copy(contextLimitOverride = digits.toIntOrNull() ?: 0) }
            },
            label = { Text(stringResource(R.string.context_limit_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Версия приложения и ручная проверка обновлений. */
@Composable
private fun UpdateCard(vm: AppViewModel) {
    val status by vm.updateStatus.collectAsState()
    AppCard {
        Text(stringResource(R.string.updates), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.version_line, com.varkula.app.BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodySmall,
        )
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        OutlinedButton(onClick = { vm.checkForUpdates(manual = true) }) { Text(stringResource(R.string.check_updates)) }
    }
}
