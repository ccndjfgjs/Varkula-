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
import android.content.res.Configuration
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.focus.onFocusChanged
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import android.net.Uri
import com.varkula.app.agent.ApprovalRequest
import com.varkula.app.agent.ContextKind
import com.varkula.app.agent.ContextSnapshot
import com.varkula.app.agent.contextGrowth
import com.varkula.app.agent.formatExactTokens
import com.varkula.app.agent.formatTokenCount
import com.varkula.app.model.AnswerStatus
import com.varkula.app.model.AppState
import com.varkula.app.model.AutonomyMode
import com.varkula.app.model.ChatMessage
import com.varkula.app.model.ReasoningLevel
import com.varkula.app.util.has
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.HorizontalDivider
import com.varkula.app.model.Skill
import com.varkula.app.R
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource

@Composable
fun ChatScreen(
    vm: AppViewModel,
    state: AppState,
    chatId: String?,
    onMenu: (() -> Unit)? = null,
    onOpenBrowser: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val shareOn by ScreenShare.active.collectAsState()
    val chat = state.chats.firstOrNull { it.id == chatId }
    val activeProvider = state.providers.firstOrNull { it.id == state.settings.activeProviderId }
        ?: state.providers.firstOrNull()
    val busy by vm.busy.collectAsState()
    val pending by vm.pending.collectAsState()
    val voiceMode by vm.voiceMode.collectAsState()
    val notice by vm.notice.collectAsState()
    val speakingText by vm.speakingText.collectAsState()

    // Черновик хранится в модели: уход в браузер и возврат в чат его не теряют.
    val drafts by vm.drafts.collectAsState()
    val draftKey = chatId ?: ""
    val input = drafts[draftKey].orEmpty()
    fun setInput(value: String) = vm.setDraft(draftKey, value)

    var modelDialog by rememberSaveable { mutableStateOf(false) }
    var contextDialog by rememberSaveable { mutableStateOf(false) }
    var uris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var attachMenu by remember { mutableStateOf(false) }
    var commandsExpanded by remember { mutableStateOf(false) }
    fun closeAttachMenu() {
        attachMenu = false
        commandsExpanded = false
    }
    var memoryDialog by remember { mutableStateOf(false) }
    val searchOnText = stringResource(R.string.search_via_browser_on)
    val searchOffText = stringResource(R.string.search_via_browser_off)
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
    val feed = remember(chat?.messages) { buildFeed(chat?.messages.orEmpty()) }
    val lastMessageId = chat?.messages?.lastOrNull()?.id
    val contextFrom = chat?.contextFromIndex ?: 0
    val snapshot = remember(state, chat) { vm.contextSnapshot(chat?.id) }
    val activeBase = state.memoryBases.firstOrNull { it.id == chat?.activeBaseId }
    val trailingDivider = contextFrom > 0 && chat != null && contextFrom >= chat.messages.size
    val listItems = feed.size + (if (trailingDivider) 1 else 0) + (if (pending != null) 1 else 0)
    LaunchedEffect(count, pending) {
        if (listItems > 0) listState.animateScrollToItem(listItems - 1)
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
        MemoryBasePickerDialog(
            state = state,
            chat = chat,
            onPick = { baseId ->
                vm.pickActiveBase(baseId)
                memoryDialog = false
            },
            onDismiss = { memoryDialog = false },
        )
    }

    if (contextDialog) {
        ContextUsageDialog(
            snapshot = snapshot,
            history = chat?.contextHistory.orEmpty(),
            onDismiss = { contextDialog = false },
        )
    }

    // В ландшафте с открытой клавиатурой остаётся слишком мало высоты: прячем строку подсказок и капсулы,
    // чтобы поле ввода не наезжало на шапку и не сжималось до полоски.
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var inputFocused by remember { mutableStateOf(false) }
    val compactInput = isLandscape && inputFocused

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(chat?.title?.ifBlank { stringResource(R.string.new_chat) } ?: stringResource(R.string.chat_title_fallback), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (onMenu != null) {
                        IconButton(onClick = onMenu) { Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back)) }
                    }
                },
                actions = {
                    BaseChip(name = activeBase?.name, onClick = { openChatMemory() })
                    ContextRing(snapshot = snapshot, onClick = { contextDialog = true })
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
                            stringResource(R.string.chat_screen_visible),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        TextButton(onClick = { ScreenShare.stop(ctx) }) { Text(stringResource(R.string.stop)) }
                    }
                }
                if (uris.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        uris.forEachIndexed { i, _ ->
                            AssistChip(
                                onClick = { uris = uris.filterIndexed { j, _ -> j != i } },
                                label = { Text(stringResource(R.string.attachment_n, i + 1)) },
                            )
                        }
                    }
                }
                CommandHints(
                    input = input,
                    skills = state.skills.filter { it.enabled && activeBase != null && it.baseId == activeBase.id },
                    noBase = activeBase == null,
                    onCommand = { key ->
                        setInput("")
                        when (key) {
                            "clear" -> vm.clearContext()
                            "new" -> vm.newChatInCurrentProject()
                            "memory" -> openChatMemory()
                        }
                    },
                    onSkill = { name -> setInput(input.substringBeforeLast("@") + "@$name ") },
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Box {
                        IconButton(onClick = { attachMenu = true }) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.attach))
                        }
                        DropdownMenu(expanded = attachMenu, onDismissRequest = { closeAttachMenu() }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.photo_video)) },
                                onClick = {
                                    closeAttachMenu()
                                    pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.take_photo)) },
                                leadingIcon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                                onClick = {
                                    closeAttachMenu()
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
                                text = { Text(stringResource(R.string.file)) },
                                onClick = {
                                    closeAttachMenu()
                                    pickDocs.launch(arrayOf("*/*"))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.open_browser)) },
                                leadingIcon = { Icon(Icons.Default.Public, contentDescription = null) },
                                onClick = {
                                    closeAttachMenu()
                                    onOpenBrowser()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (shareOn) stringResource(R.string.stop_screen_share) else stringResource(R.string.screen_share)) },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                onClick = {
                                    closeAttachMenu()
                                    if (shareOn) ScreenShare.stop(ctx) else ScreenShare.start(ctx)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (voiceMode) stringResource(R.string.end_call) else stringResource(R.string.call_voice_mode)) },
                                leadingIcon = { Icon(Icons.Default.Mic, contentDescription = null) },
                                onClick = {
                                    closeAttachMenu()
                                    when {
                                        voiceMode -> vm.setVoiceMode(false)
                                        ctx.has(Manifest.permission.RECORD_AUDIO) -> vm.setVoiceMode(true)
                                        else -> voiceLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.memory_base_title)) },
                                leadingIcon = { Icon(Icons.Default.Storage, contentDescription = null) },
                                onClick = {
                                    closeAttachMenu()
                                    openChatMemory()
                                },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.commands_section)) },
                                leadingIcon = {
                                    Icon(
                                        if (commandsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = null,
                                    )
                                },
                                onClick = { commandsExpanded = !commandsExpanded },
                            )
                            if (commandsExpanded) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.slash_clear_title)) },
                                    modifier = Modifier.padding(start = 24.dp),
                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                    onClick = {
                                        closeAttachMenu()
                                        vm.clearContext()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.slash_new_title)) },
                                    modifier = Modifier.padding(start = 24.dp),
                                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                                    onClick = {
                                        closeAttachMenu()
                                        vm.newChatInCurrentProject()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.slash_memory_title)) },
                                    modifier = Modifier.padding(start = 24.dp),
                                    leadingIcon = { Icon(Icons.Default.Storage, contentDescription = null) },
                                    onClick = {
                                        closeAttachMenu()
                                        openChatMemory()
                                    },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = input,
                        onValueChange = { setInput(it) },
                        modifier = Modifier.weight(1f).onFocusChanged { inputFocused = it.isFocused },
                        placeholder = { Text(stringResource(R.string.message_hint)) },
                        maxLines = 6,
                        shape = RoundedCornerShape(24.dp),
                    )
                    if (busy) {
                        IconButton(onClick = { vm.stopAnswer() }) {
                            Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.stop_answer))
                        }
                    } else {
                        IconButton(
                            enabled = input.isNotBlank() || uris.isNotEmpty(),
                            onClick = {
                                vm.sendMessage(input, uris)
                                setInput("")
                                uris = emptyList()
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.send))
                        }
                    }
                }
                if (!compactInput) {
                    // Круглый переключатель поиска через браузер — под полем ввода.
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SearchViaBrowserButton(
                            active = state.settings.searchViaBrowser,
                            onToggle = {
                                val next = !state.settings.searchViaBrowser
                                vm.updateSettings { it.copy(searchViaBrowser = next) }
                                vm.notice.value = if (next) searchOnText else searchOffText
                            },
                        )
                        Text(
                            stringResource(
                                if (state.settings.searchViaBrowser) R.string.search_via_browser_button_on
                                else R.string.search_via_browser_button_off
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.settings.searchViaBrowser) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // Нижняя панель у поля ввода: три колонки — модель, рассуждение, режим.
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PanelCell(
                            label = stringResource(R.string.model_label),
                            value = activeProvider?.let { "${it.name} · ${it.model}" }
                                ?: stringResource(R.string.no_provider),
                            modifier = Modifier.weight(1.3f),
                            onClick = if (state.providers.isNotEmpty()) ({ modelDialog = true }) else null,
                        )
                        ChoiceCell(
                            label = stringResource(R.string.reasoning),
                            display = stringResource(state.settings.reasoning.labelRes),
                            selected = state.settings.reasoning,
                            options = ReasoningLevel.entries.map { it to stringResource(it.labelRes) },
                            modifier = Modifier.weight(1f),
                        ) { lvl -> vm.updateSettings { it.copy(reasoning = lvl) } }
                        ChoiceCell(
                            label = stringResource(R.string.mode),
                            display = autonomyShortLabel(state.settings.autonomy),
                            selected = state.settings.autonomy,
                            options = AutonomyMode.entries.map { it to stringResource(it.labelRes) },
                            modifier = Modifier.weight(1.2f),
                        ) { mode -> vm.updateSettings { it.copy(autonomy = mode) } }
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
                FilterChip(
                    selected = voiceMode,
                    onClick = {
                        when {
                            voiceMode -> vm.setVoiceMode(false)
                            ctx.has(Manifest.permission.RECORD_AUDIO) -> vm.setVoiceMode(true)
                            else -> voiceLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    label = { Text(stringResource(R.string.voice_mode)) },
                    leadingIcon = { Icon(Icons.Default.Mic, contentDescription = null) },
                )
            }

            if (busy) ThinkingIndicator()

            if (modelDialog) {
                ModelSwitchDialog(
                    providers = state.providers,
                    activeId = state.settings.activeProviderId,
                    onPick = { p, m, limits ->
                        vm.pickModel(p.id, m, limits)
                        modelDialog = false
                    },
                    onDismiss = { modelDialog = false },
                )
            }

            if (chat == null || chat.messages.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.how_can_i_help), style = MaterialTheme.typography.headlineMedium)
                }
            } else {
                // Предложения тем от агента ищем по вызову инструмента в этом чате.
                val chatProposals = remember(state.settings.themeProposals, chat.id) {
                    state.settings.themeProposals.filter { it.chatId == chat.id }.associateBy { it.callId }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = feed,
                        key = { item ->
                            when (item) {
                                is FeedItem.User -> item.message.id
                                is FeedItem.Answer -> item.message.id
                                is FeedItem.Actions -> "actions:" + item.firstIndex + ":" + item.calls.firstOrNull()?.call?.id.orEmpty()
                            }
                        },
                    ) { item ->
                        val showDivider = contextFrom > 0 && contextFrom in item.firstIndex..item.lastIndex
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (showDivider) ContextDivider()
                            when (item) {
                                is FeedItem.User -> UserMessage(item.message)
                                is FeedItem.Answer -> AnswerMessage(
                                    m = item.message,
                                    speaking = speakingText == item.message.text,
                                    onSpeak = { vm.speakMessage(it) },
                                    canRetry = !busy && item.message.id == lastMessageId && item.message.status != AnswerStatus.COMPLETE,
                                    onRetry = { vm.retryAnswer() },
                                )
                                is FeedItem.Actions -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item.thinking?.let { ReasoningBlock(it) }
                                    // theme_propose показывается карточкой с пререндером; остальные вызовы — общим блоком.
                                    val cardCallIds = mutableSetOf<String>()
                                    item.calls.forEach { entry ->
                                        if (entry.call.name == "theme_propose" && entry.result?.isError != true) {
                                            val proposal = chatProposals[entry.call.id]
                                            if (proposal != null) {
                                                cardCallIds += entry.call.id
                                                ThemeProposalCard(
                                                    proposal = proposal,
                                                    onApply = { vm.applyThemeProposal(proposal.id) },
                                                    onDecline = { vm.declineThemeProposal(proposal.id) },
                                                )
                                            }
                                        }
                                    }
                                    val rest = item.calls.filterNot { it.call.id in cardCallIds }
                                    if (rest.isNotEmpty()) ActionsBlock(rest)
                                }
                            }
                        }
                    }
                    if (trailingDivider) item { ContextDivider() }
                    pending?.let { req ->
                        item { ApprovalCard(req) { yes -> vm.approve(yes) } }
                    }
                }
            }
        }
    }
}

/** Круглая кнопка у поля ввода: включает поиск в интернете через встроенный браузер. */
@Composable
private fun SearchViaBrowserButton(active: Boolean, onToggle: () -> Unit) {
    val bg = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    val outline = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = Modifier
            .padding(horizontal = 2.dp)
            .size(42.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, outline, CircleShape)
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Default.Public,
            contentDescription = stringResource(
                if (active) R.string.search_via_browser_button_on else R.string.search_via_browser_button_off
            ),
            tint = fg,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Сворачиваемый блок размышлений модели — как «Действия: N», по умолчанию свёрнут. */
@Composable
private fun ReasoningBlock(thinking: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.reasoning_block_title),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
            }
            if (expanded) {
                Text(
                    thinking,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Плашка активной базы памяти в шапке чата: иконка, имя (или «Нет базы»); тап открывает выбор. */
@Composable
private fun BaseChip(name: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(start = 4.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            Icons.Default.Storage,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            name ?: stringResource(R.string.no_base_short),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 120.dp),
        )
    }
}

/** Кружок занятого контекста в шапке чата: кольцо прогресса и короткое число токенов. */
@Composable
private fun ContextRing(snapshot: ContextSnapshot, onClick: () -> Unit) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val progress = MaterialTheme.colorScheme.primary
    val fraction = if (snapshot.limit > 0) (snapshot.total.toFloat() / snapshot.limit).coerceIn(0f, 1f) else 0f
    Row(
        modifier = Modifier
            .padding(end = 6.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(22.dp)) {
            val stroke = 2.5.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (fraction > 0f) {
                drawArc(
                    color = progress,
                    startAngle = -90f,
                    sweepAngle = 360f * fraction,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Text(
            formatTokenCount(snapshot.total),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Цвет категории контекста — общий для плиток и списка «Сессия». */
private fun contextKindColor(kind: ContextKind): Color = when (kind) {
    ContextKind.SYSTEM -> Color(0xFF22D3EE)
    ContextKind.TOOLS -> Color(0xFFF59E0B)
    ContextKind.USER -> Color(0xFF60A5FA)
    ContextKind.ASSISTANT -> Color(0xFF34D399)
    ContextKind.TOOL_RESULTS -> Color(0xFFA78BFA)
    ContextKind.THINKING -> Color(0xFFF472B6)
    ContextKind.ATTACHMENTS -> Color(0xFF94A3B8)
}

@StringRes
private fun contextKindLabelRes(kind: ContextKind): Int = when (kind) {
    ContextKind.SYSTEM -> R.string.context_kind_system
    ContextKind.TOOLS -> R.string.context_kind_tools
    ContextKind.USER -> R.string.context_kind_user
    ContextKind.ASSISTANT -> R.string.context_kind_assistant
    ContextKind.TOOL_RESULTS -> R.string.context_kind_tool_results
    ContextKind.THINKING -> R.string.context_kind_thinking
    ContextKind.ATTACHMENTS -> R.string.context_kind_attachments
}

/** Панель «Занято контекста» по нажатию на кружок в шапке: плитки, график роста и разбивка сессии. */
@Composable
private fun ContextUsageDialog(snapshot: ContextSnapshot, history: List<Int>, onDismiss: () -> Unit) {
    val growth = remember(history) { contextGrowth(history) }
    val total = snapshot.total.coerceAtLeast(1)
    val slices = remember(snapshot) { snapshot.slices.filter { it.tokens > 0 }.sortedByDescending { it.tokens } }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.context_used_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(
                        R.string.context_used_line,
                        formatExactTokens(snapshot.total),
                        formatExactTokens(snapshot.limit),
                        snapshot.percent,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (snapshot.percent > 100) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Плитки «Занято контекста»: доля каждой части от всего контекста.
                slices.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { s ->
                            val pct = (s.tokens * 100.0 / total).toInt()
                            val color = contextKindColor(s.kind)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 74.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(color.copy(alpha = 0.22f))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("$pct%", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(contextKindLabelRes(s.kind)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }

                Text(stringResource(R.string.context_added_title), style = MaterialTheme.typography.titleMedium)
                if (growth.points.isEmpty()) {
                    Text(
                        stringResource(R.string.context_no_history),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val maxVal = growth.points.maxOrNull()?.coerceAtLeast(1) ?: 1
                    Row(
                        modifier = Modifier.fillMaxWidth().height(96.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        growth.points.forEach { v ->
                            val frac = (v.toFloat() / maxVal).coerceIn(0.04f, 1f)
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight(frac)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                            )
                        }
                    }
                    val offset = (history.size - growth.points.size).coerceAtLeast(0)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "#${offset + 1} · ${formatTokenCount(growth.points.first())}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (growth.peakDelta > 0) {
                            Text(
                                stringResource(R.string.context_peak, formatTokenCount(growth.peakDelta)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 10.dp),
                            )
                        }
                        Text(
                            "#${offset + growth.points.size} · ${formatTokenCount(growth.points.last())}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(stringResource(R.string.context_session_title), style = MaterialTheme.typography.titleMedium)
                slices.forEach { s ->
                    val pct = s.tokens * 100 / total
                    val color = contextKindColor(s.kind)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                            Text(
                                stringResource(contextKindLabelRes(s.kind)),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            Text(formatTokenCount(s.tokens), style = MaterialTheme.typography.bodySmall)
                            Text(
                                "$pct%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(40.dp),
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth((s.tokens.toFloat() / total).coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .background(color),
                            )
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.context_close)) }
                }
            }
        }
    }
}

/** Ячейка нижней панели: мелкая подпись сверху, значение со стрелкой снизу. */
@Composable
private fun PanelCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)?,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                value,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Ячейка с выбором из списка: подпись сверху, значение и меню по нажатию. */
@Composable
private fun <T> ChoiceCell(
    label: String,
    display: String,
    selected: T,
    options: List<Pair<T, String>>,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        PanelCell(label, display, Modifier.fillMaxWidth(), onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (v, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    leadingIcon = { if (v == selected) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = {
                        onSelect(v)
                        open = false
                    },
                )
            }
        }
    }
}

/** Короткое значение режима автономии для нижней панели (в меню — полные названия). */
@Composable
private fun autonomyShortLabel(mode: AutonomyMode): String = stringResource(
    when (mode) {
        AutonomyMode.ASK_ALL -> R.string.autonomy_short_ask_all
        AutonomyMode.ASK_RISKY -> R.string.autonomy_short_ask_risky
        AutonomyMode.AUTO -> R.string.autonomy_short_auto
    }
)

@Composable
private fun UserMessage(m: ChatMessage) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                m.attachments.forEach { AttachmentThumb(it.path) }
                if (m.text.isNotBlank()) Text(m.text)
            }
        }
    }
}

/**
 * Ответ ассистента: только сам текст (рассуждения и действия показываются отдельно).
 * У прерванного/остановленного ответа — подпись состояния и кнопка «Повторить».
 */
@Composable
private fun AnswerMessage(
    m: ChatMessage,
    speaking: Boolean,
    onSpeak: (String) -> Unit,
    canRetry: Boolean,
    onRetry: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        m.thinking?.takeIf { it.isNotBlank() }?.let { ReasoningBlock(it) }
        if (m.isError) {
            Text(m.text, color = MaterialTheme.colorScheme.error)
        } else if (m.text.isNotBlank()) {
            MarkdownText(m.text)
        }
        if (!m.errorText.isNullOrBlank()) {
            Text(
                m.errorText,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (m.status == AnswerStatus.INTERRUPTED || m.status == AnswerStatus.STOPPED) {
            Text(
                stringResource(if (m.status == AnswerStatus.STOPPED) R.string.answer_stopped else R.string.answer_interrupted),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (canRetry) {
                OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
        }
        if (m.text.isNotBlank() && !m.isError) {
            Row {
                IconButton(onClick = { clipboard.setText(AnnotatedString(m.text)) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.copy_answer))
                }
                IconButton(onClick = { onSpeak(m.text) }) {
                    if (speaking) {
                        Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.stop_speaking))
                    } else {
                        Icon(Icons.Default.VolumeUp, contentDescription = stringResource(R.string.speak_answer))
                    }
                }
            }
        }
    }
}

/**
 * Сворачиваемый блок действий агента. По умолчанию свёрнут: видны только названия действий
 * и их статусы. В раскрытом виде у каждого действия — понятное описание (без сырого JSON)
 * и результат выполнения.
 */
@Composable
private fun ActionsBlock(calls: List<ActionEntry>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val state = groupState(calls)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.actions_title_count, calls.size),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    actionStateLabel(state),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state == ActionState.ERROR) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(
                modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                calls.forEach { entry -> ActionRow(entry, expanded) }
            }
        }
    }
}

/** Одно действие: в свёрнутом блоке — название и статус, в раскрытом — описание и вывод. */
@Composable
private fun ActionRow(entry: ActionEntry, expanded: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                toolTitle(entry.call.name),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                actionStateLabel(entry.state),
                style = MaterialTheme.typography.labelSmall,
                color = if (entry.state == ActionState.ERROR) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) {
            actionArgs(entry.call.name, entry.call.arguments).forEach { arg ->
                Text(
                    actionArgText(arg),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            entry.result?.let { ActionOutput(it) }
        }
    }
}

private const val MAX_ACTION_OUTPUT = 3000

/** Результат действия: моноширинный вывод, длинный — прокручивается и обрезается по пределу. */
@Composable
private fun ActionOutput(result: ChatMessage) {
    if (result.text.isBlank()) return
    val truncated = result.text.length > MAX_ACTION_OUTPUT
    val shown = if (truncated) {
        result.text.take(MAX_ACTION_OUTPUT).trimEnd() + "\n" + stringResource(R.string.action_output_truncated)
    } else {
        result.text
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = if (result.isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            shown,
            modifier = Modifier
                .heightIn(max = 220.dp)
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = if (result.isError) MaterialTheme.colorScheme.onErrorContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun actionArgText(arg: ActionArg): String = when (arg.key) {
    ArgKey.FILE -> stringResource(R.string.arg_file, arg.value)
    ArgKey.FILE_SIZE -> stringResource(R.string.arg_file_size, arg.value, arg.extra.orEmpty())
    ArgKey.FOLDER -> stringResource(R.string.arg_folder, arg.value)
    ArgKey.QUERY -> stringResource(R.string.arg_query, arg.value)
    ArgKey.URL -> stringResource(R.string.arg_url, arg.value)
    ArgKey.ELEMENT -> stringResource(R.string.arg_element, arg.value)
    ArgKey.FIELD -> stringResource(R.string.arg_field, arg.value)
    ArgKey.TEXT -> stringResource(R.string.arg_text, arg.value)
    ArgKey.NAME -> stringResource(R.string.arg_name, arg.value)
    ArgKey.BASE -> stringResource(R.string.arg_base, arg.value)
    ArgKey.FACT -> stringResource(R.string.arg_fact, arg.value)
    ArgKey.DESCRIPTION -> stringResource(R.string.arg_description, arg.value)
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
            stringResource(R.string.thinking),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun toolTitle(name: String): String = when (name) {
    "list_files" -> stringResource(R.string.tool_list_files)
    "read_file" -> stringResource(R.string.tool_read_file)
    "write_file" -> stringResource(R.string.tool_write_file)
    "delete_file" -> stringResource(R.string.tool_delete_file)
    "memory_search" -> stringResource(R.string.tool_memory_search)
    "memory_add" -> stringResource(R.string.tool_memory_add)
    "skill_create" -> stringResource(R.string.tool_skill_create)
    "theme_propose" -> stringResource(R.string.tool_theme_propose)
    "web_fetch" -> stringResource(R.string.tool_web_fetch)
    "web_search" -> stringResource(R.string.tool_web_search)
    "open_url" -> stringResource(R.string.tool_open_url)
    "browser_open" -> stringResource(R.string.tool_browser_open)
    "browser_read" -> stringResource(R.string.tool_browser_read)
    "browser_click" -> stringResource(R.string.tool_browser_click)
    "browser_type" -> stringResource(R.string.tool_browser_type)
    else -> name
}

@Composable
private fun actionStateLabel(state: ActionState): String = stringResource(
    when (state) {
        ActionState.RUNNING -> R.string.action_running
        ActionState.DONE -> R.string.action_done
        ActionState.ERROR -> R.string.action_error
    }
)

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
            Text(stringResource(R.string.approval_title), style = MaterialTheme.typography.titleSmall)
            Text(
                "${req.toolName} ${req.arguments.take(400)}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onDecide(false) }) { Text(stringResource(R.string.reject)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { onDecide(true) }) { Text(stringResource(R.string.approve)) }
            }
        }
    }
}

/** Команды, которые открываются по «/» в поле ввода. */
private data class SlashCommand(val key: String, @StringRes val titleRes: Int, @StringRes val hintRes: Int)

private val slashCommands = listOf(
    SlashCommand("clear", R.string.slash_clear_title, R.string.slash_clear_hint),
    SlashCommand("new", R.string.slash_new_title, R.string.slash_new_hint),
    SlashCommand("memory", R.string.slash_memory_title, R.string.slash_memory_hint),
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
    noBase: Boolean = false,
) {
    val slashQuery = if (input.startsWith("/") && !input.contains(' ')) input.drop(1).lowercase() else null
    val mention = Regex("(?:^|\\s)@([^\\s@]*)$").find(input)?.groupValues?.get(1)

    if (slashQuery != null) {
        val matches = slashCommands.filter { it.key.startsWith(slashQuery) }
        if (matches.isNotEmpty()) {
            HintCard {
                matches.forEach { c ->
                    HintRow(stringResource(c.titleRes), stringResource(c.hintRes)) { onCommand(c.key) }
                }
            }
        }
    } else if (mention != null) {
        val matches = skills.filter { it.enabled && it.name.contains(mention, ignoreCase = true) }
        HintCard {
            if (matches.isEmpty()) {
                Text(
                    when {
                        noBase -> stringResource(R.string.skills_no_active_base)
                        skills.isEmpty() -> stringResource(R.string.skills_none)
                        else -> stringResource(R.string.skill_not_found)
                    },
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
            stringResource(R.string.context_cleared),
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
