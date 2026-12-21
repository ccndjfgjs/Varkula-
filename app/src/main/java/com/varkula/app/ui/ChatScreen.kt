@file:OptIn(ExperimentalMaterial3Api::class)

package com.varkula.app.ui

import java.io.File
import com.varkula.app.model.newId
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.foundation.background
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import com.varkula.app.screen.ScreenShare
import android.Manifest
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.net.Uri
import com.varkula.app.agent.ApprovalRequest
import com.varkula.app.model.AppState
import com.varkula.app.model.AutonomyMode
import com.varkula.app.model.ChatMessage
import com.varkula.app.model.ReasoningLevel
import com.varkula.app.model.Role
import com.varkula.app.util.has
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.HorizontalDivider
import com.varkula.app.model.Skill

@Composable
fun ChatScreen(vm: AppViewModel, state: AppState, chatId: String?, onMenu: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val shareOn by ScreenShare.active.collectAsState()
    val chat = state.chats.firstOrNull { it.id == chatId }
    val busy by vm.busy.collectAsState()
    val pending by vm.pending.collectAsState()
    val voiceMode by vm.voiceMode.collectAsState()
    val notice by vm.notice.collectAsState()
    val speakingText by vm.speakingText.collectAsState()

    var input by rememberSaveable { mutableStateOf("") }
    var modelDialog by rememberSaveable { mutableStateOf(false) }
    var uris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var attachMenu by remember { mutableStateOf(false) }
    var memoryDialog by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { picked ->
        uris = uris + picked
    }
    val pickDocs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked ->
        uris = uris + picked
    }
    // Фото с камеры: пишем в файл приложения и отдаём камере через FileProvider.
    var pendingCamera by remember { mutableStateOf<Uri?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val taken = pendingCamera
        if (ok && taken != null) uris = uris + taken
        pendingCamera = null
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) {
            val target = newCameraUri(ctx)
            pendingCamera = target
            takePhoto.launch(target)
        }
    }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.setVoiceMode(true)
    }

    LaunchedEffect(notice) {
        notice?.let {
            snackbar.showSnackbar(it)
            vm.clearNotice()
        }
    }

    val count = chat?.messages?.size ?: 0
    LaunchedEffect(count, pending) {
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    if (voiceMode) {
        VoiceOverlay(vm, state, chat) { vm.setVoiceMode(false) }
    }

    // Память чата нужна и без открытого чата: тогда создаём его сразу.
    fun openChatMemory() {
        if (chat == null) vm.newChat()
        memoryDialog = true
    }

    if (memoryDialog && chat != null) {
        ChatMemoryDialog(
            state = state,
            chat = chat,
            onToggle = { vm.toggleContextBase(it) },
            onDismiss = { memoryDialog = false },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(chat?.title ?: "Varkula", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (onMenu != null) {
                        IconButton(onClick = onMenu) { Icon(Icons.Default.ArrowBack, contentDescription = "Назад") }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (shareOn) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "● Экран виден модели",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        TextButton(onClick = { ScreenShare.stop(ctx) }) { Text("Стоп") }
                    }
                }
                if (uris.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        uris.forEachIndexed { i, _ ->
                            AssistChip(
                                onClick = { uris = uris.filterIndexed { j, _ -> j != i } },
                                label = { Text("Вложение ${i + 1} ✕") },
                            )
                        }
                    }
                }
                CommandHints(
                    input = input,
                    skills = state.skills,
                    onCommand = { key ->
                        input = ""
                        when (key) {
                            "clear" -> vm.clearContext()
                            "new" -> vm.newChatInCurrentProject()
                            "memory" -> openChatMemory()
                        }
                    },
                    onSkill = { name -> input = input.substringBeforeLast("@") + "@$name " },
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Box {
                        IconButton(onClick = { attachMenu = true }) {
                            Icon(Icons.Default.Add, contentDescription = "Вложить")
                        }
                        DropdownMenu(expanded = attachMenu, onDismissRequest = { attachMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Фото и видео") },
                                onClick = {
                                    attachMenu = false
                                    pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Снять фото") },
                                leadingIcon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                                onClick = {
                                    attachMenu = false
                                    if (ctx.has(Manifest.permission.CAMERA)) {
                                        val target = newCameraUri(ctx)
                                        pendingCamera = target
                                        takePhoto.launch(target)
                                    } else {
                                        cameraPermission.launch(Manifest.permission.CAMERA)
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Файл") },
                                onClick = {
                                    attachMenu = false
                                    pickDocs.launch(arrayOf("*/*"))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (shareOn) "Остановить демонстрацию" else "Демонстрация экрана") },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                onClick = {
                                    attachMenu = false
                                    if (shareOn) ScreenShare.stop(ctx) else ScreenShare.start(ctx)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (voiceMode) "Завершить звонок" else "Звонок (голосовой режим)") },
                                leadingIcon = { Icon(Icons.Default.Mic, contentDescription = null) },
                                onClick = {
                                    attachMenu = false
                                    when {
                                        voiceMode -> vm.setVoiceMode(false)
                                        ctx.has(Manifest.permission.RECORD_AUDIO) -> vm.setVoiceMode(true)
                                        else -> voiceLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Очистить контекст") },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                onClick = {
                                    attachMenu = false
                                    vm.clearContext()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Память для этого чата") },
                                leadingIcon = { Icon(Icons.Default.Storage, contentDescription = null) },
                                onClick = {
                                    attachMenu = false
                                    openChatMemory()
                                },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Сообщение") },
                        maxLines = 6,
                        shape = RoundedCornerShape(24.dp),
                    )
                    IconButton(
                        enabled = !busy && (input.isNotBlank() || uris.isNotEmpty()),
                        onClick = {
                            vm.sendMessage(input, uris)
                            input = ""
                            uris = emptyList()
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Отправить")
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val activeProvider = state.providers.firstOrNull { it.id == state.settings.activeProviderId }
                    ?: state.providers.firstOrNull()
                AssistChip(
                    onClick = { if (state.providers.isNotEmpty()) modelDialog = true },
                    label = {
                        Text(
                            activeProvider?.let { "${it.name} · ${it.model}" } ?: "Нет провайдера: добавьте в «Ещё»",
                            maxLines = 1,
                        )
                    },
                )

                ChoiceChip(
                    label = "Рассуждение",
                    value = state.settings.reasoning,
                    options = ReasoningLevel.entries.map { it to it.label },
                ) { lvl -> vm.updateSettings { it.copy(reasoning = lvl) } }

                ChoiceChip(
                    label = "Режим",
                    value = state.settings.autonomy,
                    options = AutonomyMode.entries.map { it to it.label },
                ) { mode -> vm.updateSettings { it.copy(autonomy = mode) } }

                FilterChip(
                    selected = voiceMode,
                    onClick = {
                        when {
                            voiceMode -> vm.setVoiceMode(false)
                            ctx.has(Manifest.permission.RECORD_AUDIO) -> vm.setVoiceMode(true)
                            else -> voiceLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    label = { Text("Голосовой режим") },
                    leadingIcon = { Icon(Icons.Default.Mic, contentDescription = null) },
                )
            }

            if (busy) ThinkingIndicator()

            if (modelDialog) {
                ModelSwitchDialog(
                    providers = state.providers,
                    activeId = state.settings.activeProviderId,
                    onPick = { p, m ->
                        vm.pickModel(p.id, m)
                        modelDialog = false
                    },
                    onDismiss = { modelDialog = false },
                )
            }

            if (chat == null || chat.messages.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Чем могу помочь?", style = MaterialTheme.typography.headlineMedium)
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(chat.messages, key = { _, m -> m.id }) { i, m ->
                        if (i == chat.contextFromIndex && i > 0) ContextDivider()
                        MessageItem(m, speaking = speakingText == m.text, onSpeak = { vm.speakMessage(it) })
                    }
                    if (chat.contextFromIndex > 0 && chat.contextFromIndex >= chat.messages.size) {
                        item { ContextDivider() }
                    }
                    pending?.let { req ->
                        item { ApprovalCard(req) { yes -> vm.approve(yes) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> ChoiceChip(label: String, value: T, options: List<Pair<T, String>>, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text("$label: ${options.first { it.first == value }.second}") },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (v, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    leadingIcon = { if (v == value) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = {
                        onSelect(v)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun MessageItem(m: ChatMessage, speaking: Boolean, onSpeak: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    when (m.role) {
        Role.USER -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    m.attachments.forEach { AttachmentThumb(it.path) }
                    if (m.text.isNotBlank()) Text(m.text)
                }
            }
        }

        Role.ASSISTANT -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            m.thinking?.takeIf { it.isNotBlank() }?.let { ThinkingBlock(it) }
            if (m.isError) {
                Text(m.text, color = MaterialTheme.colorScheme.error)
            } else if (m.text.isNotBlank()) {
                Text(m.text)
            }
            if (m.text.isNotBlank() && !m.isError) {
                Row {
                    IconButton(onClick = { clipboard.setText(AnnotatedString(m.text)) }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Копировать ответ")
                    }
                    IconButton(onClick = { onSpeak(m.text) }) {
                        if (speaking) {
                            Icon(Icons.Default.Stop, contentDescription = "Остановить озвучку")
                        } else {
                            Icon(Icons.Default.VolumeUp, contentDescription = "Озвучить ответ")
                        }
                    }
                }
            }
            m.toolCalls.forEach { tc ->
                ToolCallCard(name = tc.name, arguments = tc.arguments)
            }
        }

        Role.TOOL -> Card(
            colors = CardDefaults.cardColors(
                containerColor = if (m.isError) MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Column(Modifier.padding(10.dp)) {
                Text(
                    "Результат: ${m.toolName ?: "инструмент"}",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    m.text.take(800),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

/** Индикатор «Varkula думает…»: мягко пульсирующая точка вместо полосы загрузки. */
@Composable
private fun ThinkingIndicator() {
    val transition = rememberInfiniteTransition()
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(650), repeatMode = RepeatMode.Reverse),
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).alpha(pulse).background(MaterialTheme.colorScheme.primary, CircleShape))
        Text(
            "Varkula думает…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Блок «Думает…»: рассуждения модели перед ответом. */
@Composable
private fun ThinkingBlock(thinking: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Думает…",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                thinking,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Карточка одного вызова инструмента: имя и аргументы. */
@Composable
private fun ToolCallCard(name: String, arguments: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    name,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                arguments.take(300),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AttachmentThumb(path: String) {
    val bmp = remember(path) {
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
    }
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(160.dp).clip(RoundedCornerShape(12.dp)),
        )
    }
}

@Composable
private fun ApprovalCard(req: ApprovalRequest, onDecide: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Агент хочет выполнить действие", style = MaterialTheme.typography.titleSmall)
            Text(
                "${req.toolName} ${req.arguments.take(400)}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onDecide(false) }) { Text("Отклонить") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { onDecide(true) }) { Text("Разрешить") }
            }
        }
    }
}

/** Команды, которые открываются по «/» в поле ввода. */
private data class SlashCommand(val key: String, val title: String, val hint: String)

private val slashCommands = listOf(
    SlashCommand("clear", "/clear — Очистить контекст", "модель забудет прошлые сообщения, история останется"),
    SlashCommand("new", "/new — Новый чат", "в том же проекте, что и текущий чат"),
    SlashCommand("memory", "/memory — Память для чата", "подключить базы памяти только к этому чату"),
)

/**
 * Подсказки над полем ввода: «/» — команды, «@» — навыки.
 * Ничего не показывает, если курсор не в команде и не в упоминании.
 */
@Composable
private fun CommandHints(
    input: String,
    skills: List<Skill>,
    onCommand: (String) -> Unit,
    onSkill: (String) -> Unit,
) {
    val slashQuery = if (input.startsWith("/") && !input.contains(' ')) input.drop(1).lowercase() else null
    val mention = Regex("(?:^|\\s)@([^\\s@]*)$").find(input)?.groupValues?.get(1)

    if (slashQuery != null) {
        val matches = slashCommands.filter { it.key.startsWith(slashQuery) }
        if (matches.isNotEmpty()) {
            HintCard {
                matches.forEach { c ->
                    HintRow(c.title, c.hint) { onCommand(c.key) }
                }
            }
        }
    } else if (mention != null) {
        val matches = skills.filter { it.enabled && it.name.contains(mention, ignoreCase = true) }
        HintCard {
            if (matches.isEmpty()) {
                Text(
                    if (skills.isEmpty()) "Навыков пока нет: создайте их в разделе «Навыки»"
                    else "Нет навыков с таким именем",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            } else {
                matches.forEach { sk -> HintRow("@${sk.name}", sk.description) { onSkill(sk.name) } }
            }
        }
    }
}

@Composable
private fun HintCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
    ) {
        Column(Modifier.padding(vertical = 4.dp)) { content() }
    }
}

@Composable
private fun HintRow(title: String, hint: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Разделитель: сообщения выше не передаются модели. */
@Composable
private fun ContextDivider() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f))
        Text(
            "  Контекст очищен  ",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(Modifier.weight(1f))
    }
}

/** Новый временный файл для фото с камеры и его URI через FileProvider. */
private fun newCameraUri(context: android.content.Context): Uri {
    val file = File(context.cacheDir, "camera/${newId()}.jpg")
    file.parentFile?.mkdirs()
    return androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
