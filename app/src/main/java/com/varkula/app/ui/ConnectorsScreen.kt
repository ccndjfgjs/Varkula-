@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.varkula.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.varkula.app.R
import com.varkula.app.model.AppState
import com.varkula.app.model.ConnectorAbility
import com.varkula.app.model.ConnectorAuth
import com.varkula.app.model.ConnectorCategory
import com.varkula.app.model.ConnectorCheck
import com.varkula.app.model.ConnectorExtra
import com.varkula.app.model.ConnectorFilter
import com.varkula.app.model.ConnectorLink
import com.varkula.app.model.ConnectorNameError
import com.varkula.app.model.ConnectorSpec
import com.varkula.app.model.ConnectorStatus
import com.varkula.app.model.CustomConnector
import com.varkula.app.model.buildCustomConnector
import com.varkula.app.model.connectorCatalog
import com.varkula.app.model.connectorSpec
import com.varkula.app.model.connectorStatus
import com.varkula.app.model.filterConnectors
import com.varkula.app.model.toSpec
import com.varkula.app.model.validateCustomConnector
import com.varkula.app.net.ConnectorCheckResult
import com.varkula.app.net.ConnectorCheckRunner
import com.varkula.app.net.isValidConnectorAddress
import kotlinx.coroutines.launch

/** Экран «Коннекторы»: каталог популярных сервисов по категориям, фильтры, статусы, кнопка «+». */
@Composable
fun ConnectorsScreen(
    vm: AppViewModel,
    state: AppState,
    onMenu: (() -> Unit)? = null,
    onOpenConnector: (String) -> Unit,
    onOpenProviders: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf(ConnectorFilter.ALL) }
    var addOpen by rememberSaveable { mutableStateOf(false) }
    val catalog = remember { connectorCatalog() }
    val specs = remember(state.settings.customConnectors) {
        catalog + state.settings.customConnectors.map { it.toSpec() }
    }
    val shown = remember(specs, filter) { filterConnectors(specs, filter) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_connectors)) },
                navigationIcon = {
                    if (onMenu != null) {
                        IconButton(onClick = onMenu) {
                            Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { addOpen = true }) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.conn_add))
                    }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "filters") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ConnectorFilter.entries, key = { it.name }) { f ->
                        val on = f == filter
                        val shape = RoundedCornerShape(50)
                        Box(
                            Modifier
                                .clip(shape)
                                .background(
                                    if (on) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    1.dp,
                                    if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape,
                                )
                                .clickable { filter = f }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                stringResource(f.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (on) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (shown.isEmpty()) {
                item(key = "empty") { EmptyHint(stringResource(R.string.conn_empty)) }
            }

            ConnectorCategory.entries.forEach { cat ->
                val group = shown.filter { it.category == cat }
                if (group.isNotEmpty()) {
                    item(key = "hdr-" + cat.name) {
                        Text(
                            stringResource(cat.labelRes),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(group, key = { it.id }) { spec ->
                        val custom = state.settings.customConnectors.firstOrNull { it.id == spec.id }
                        ConnectorRow(spec, custom, state) {
                            if (spec.auth == ConnectorAuth.PROVIDER) onOpenProviders() else onOpenConnector(spec.id)
                        }
                    }
                }
            }

            item(key = "add") {
                OutlinedButton(onClick = { addOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.conn_add))
                }
            }
        }
    }

    if (addOpen) {
        AddConnectorDialog(
            vm = vm,
            state = state,
            onCreated = { id ->
                addOpen = false
                onOpenConnector(id)
            },
            onDismiss = { addOpen = false },
        )
    }
}

@Composable
private fun ConnectorRow(spec: ConnectorSpec, custom: CustomConnector?, state: AppState, onClick: () -> Unit) {
    val status = connectorStatus(spec, state)
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ConnectorLogo(spec, active = status == ConnectorStatus.ACTIVE)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        spec.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (spec.popular) {
                        Text(" ★", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
                    }
                }
                Text(
                    connectorDescription(spec, custom),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ConnectorStatusChip(status)
        }
    }
}

@Composable
private fun connectorDescription(spec: ConnectorSpec, custom: CustomConnector?): String =
    if (custom != null) custom.description.ifBlank { stringResource(R.string.conn_custom_desc) }
    else stringResource(spec.descriptionRes)

@Composable
private fun connectorHint(spec: ConnectorSpec, custom: CustomConnector?): String =
    if (custom != null) stringResource(R.string.conn_token_hint_generic)
    else spec.tokenHintRes?.let { stringResource(it) } ?: stringResource(R.string.conn_token_hint_generic)

/**
 * Значок коннектора: у встроенных сервисов — оригинальный логотип на светлой скруглённой плитке
 * (одинаково читается в тёмной и светлой теме), у пользовательских — буквы-инициалы.
 */
@Composable
fun ConnectorLogo(spec: ConnectorSpec, active: Boolean, large: Boolean = false) {
    val logo = spec.logoRes
    if (logo == null) {
        ConnectorBadge(spec.initials, active = active, large = large)
        return
    }
    val shape = RoundedCornerShape(if (large) 15.dp else 11.dp)
    Box(
        Modifier
            .size(if (large) 52.dp else 40.dp)
            .clip(shape)
            .background(Color(0xFFF4F4F6))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(if (large) 40.dp else 30.dp),
        )
    }
}

@Composable
fun ConnectorBadge(initials: String, active: Boolean, large: Boolean = false) {
    val shape = RoundedCornerShape(if (large) 16.dp else 12.dp)
    Box(
        Modifier
            .size(if (large) 52.dp else 40.dp)
            .clip(shape)
            .background(
                if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initials,
            style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ConnectorStatusChip(status: ConnectorStatus) {
    when (status) {
        ConnectorStatus.ACTIVE -> StatusChip(stringResource(R.string.conn_status_active), SuccessColor)
        ConnectorStatus.OFF -> StatusChip(stringResource(R.string.conn_status_off), MaterialTheme.colorScheme.onSurfaceVariant)
        ConnectorStatus.TUNE -> StatusChip(stringResource(R.string.conn_status_tune), MaterialTheme.colorScheme.primary)
        ConnectorStatus.ERROR -> StatusChip(stringResource(R.string.conn_status_error), MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun AddConnectorDialog(
    vm: AppViewModel,
    state: AppState,
    onCreated: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(ConnectorCategory.DEV) }
    var errorRes by remember { mutableStateOf<Int?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.conn_add_title)) },
        text = {
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorRes = null },
                    label = { Text(stringResource(R.string.conn_name)) },
                    singleLine = true,
                    isError = errorRes != null,
                    supportingText = { errorRes?.let { Text(stringResource(it)) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.conn_description)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.conn_category), style = MaterialTheme.typography.labelLarge)
                ConnectorCategory.entries.forEach { cat ->
                    val on = category == cat
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { category = cat }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = on, onClick = { category = cat })
                        Text(stringResource(cat.labelRes), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when (validateCustomConnector(name, state.settings.customConnectors)) {
                    ConnectorNameError.EMPTY -> errorRes = R.string.conn_add_empty_name
                    ConnectorNameError.DUPLICATE -> errorRes = R.string.conn_add_exists
                    null -> {
                        val created = buildCustomConnector(name, category, description)
                        vm.addCustomConnector(created)
                        onCreated(created.id)
                    }
                }
            }) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Карточка коннектора: описание, «что умеет», доступ с токеном и живая проверка. */
@Composable
fun ConnectorDetailScreen(
    vm: AppViewModel,
    state: AppState,
    connectorId: String,
    onMenu: (() -> Unit)? = null,
    onOpenProviders: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val custom = state.settings.customConnectors.firstOrNull { it.id == connectorId }
    val spec = connectorSpec(connectorId) ?: custom?.toSpec()
    if (spec == null) {
        ScreenScaffold(stringResource(R.string.nav_connector), onMenu, scroll = true) {
            EmptyHint(stringResource(R.string.conn_not_found))
        }
        return
    }

    val link = state.settings.connectorLinks.firstOrNull { it.id == spec.id }
    var token by remember(spec.id) { mutableStateOf(link?.token.orEmpty()) }
    var address by remember(spec.id) { mutableStateOf(link?.address.orEmpty()) }
    var showToken by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val status = connectorStatus(spec, state)
    val canCheck = spec.check != ConnectorCheck.NONE && spec.auth != ConnectorAuth.PROVIDER

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            address = uri.toString()
            message = null
        }
    }

    fun validateFields(): Boolean {
        if (spec.auth == ConnectorAuth.TOKEN && token.isBlank()) {
            message = ctx.getString(R.string.conn_token_required)
            messageIsError = true
            return false
        }
        if (spec.extra == ConnectorExtra.FOLDER && address.isBlank()) {
            message = ctx.getString(R.string.conn_folder_required)
            messageIsError = true
            return false
        }
        if (spec.extra == ConnectorExtra.URL) {
            if (address.isBlank() && spec.urlRequired) {
                message = ctx.getString(R.string.conn_address_required)
                messageIsError = true
                return false
            }
            if (address.isNotBlank() && !isValidConnectorAddress(address)) {
                message = ctx.getString(R.string.conn_address_invalid)
                messageIsError = true
                return false
            }
        }
        return true
    }

    fun saveOnly() {
        if (!validateFields()) return
        vm.saveConnectorLink(
            ConnectorLink(
                id = spec.id,
                token = token.trim(),
                address = address.trim(),
                enabled = true,
                lastCheckAt = 0,
                lastCheckOk = null,
            )
        )
        message = ctx.getString(R.string.conn_saved)
        messageIsError = false
    }

    fun runCheck() {
        if (!validateFields()) return
        val t = token.trim()
        val a = address.trim()
        checking = true
        message = null
        scope.launch {
            val result = ConnectorCheckRunner.check(spec.check, t, a)
            checking = false
            val now = System.currentTimeMillis()
            when (result) {
                is ConnectorCheckResult.Ok -> {
                    message = result.detail?.let { ctx.getString(R.string.conn_check_ok, it) }
                        ?: ctx.getString(R.string.conn_check_ok_simple)
                    messageIsError = false
                    vm.saveConnectorLink(ConnectorLink(spec.id, t, a, true, now, true))
                }
                is ConnectorCheckResult.Rejected -> {
                    message = if (result.code != null) ctx.getString(R.string.conn_check_auth, result.code)
                    else ctx.getString(R.string.conn_check_rejected, result.reason.orEmpty())
                    messageIsError = true
                    vm.saveConnectorLink(ConnectorLink(spec.id, t, a, true, now, false))
                }
                is ConnectorCheckResult.Failed -> {
                    message = if (result.code != null) ctx.getString(R.string.conn_check_http, result.code)
                    else ctx.getString(R.string.conn_check_network, result.reason.orEmpty())
                    messageIsError = true
                }
                ConnectorCheckResult.Unsupported -> {
                    message = ctx.getString(R.string.conn_check_unsupported)
                    messageIsError = false
                }
            }
        }
    }

    ScreenScaffold(
        title = spec.name,
        onMenu = onMenu,
        scroll = true,
        actions = { Box(Modifier.padding(end = 12.dp)) { ConnectorStatusChip(status) } },
    ) {
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ConnectorLogo(spec, active = status == ConnectorStatus.ACTIVE, large = true)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(spec.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        connectorDescription(spec, custom),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (spec.auth != ConnectorAuth.PROVIDER) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (status != ConnectorStatus.OFF) {
                        OutlinedButton(
                            onClick = {
                                vm.disconnectConnector(spec.id)
                                token = ""
                                address = ""
                                showToken = false
                                message = ctx.getString(R.string.conn_disconnected)
                                messageIsError = false
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.conn_remove)) }
                    }
                    if (canCheck) {
                        OutlinedButton(
                            onClick = { runCheck() },
                            enabled = !checking,
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(if (checking) R.string.conn_checking else R.string.conn_check)) }
                    }
                }
            }
        }

        if (spec.auth == ConnectorAuth.PROVIDER) {
            AppCard {
                Text(stringResource(R.string.conn_provider_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.conn_provider_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onOpenProviders, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.conn_open_providers))
                }
            }
        } else {
            if (spec.abilities.isNotEmpty()) {
                Text(
                    stringResource(R.string.conn_abilities),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    spec.abilities.forEach { ability -> AbilityChip(ability) }
                }
            }

            AppCard {
                Text(stringResource(R.string.conn_access), style = MaterialTheme.typography.titleSmall)

                if (spec.extra == ConnectorExtra.URL) {
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it; message = null },
                        label = { Text(stringResource(R.string.conn_url_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (spec.extra == ConnectorExtra.FOLDER) {
                    // Имя папки: сначала у самого DocumentFile, затем из идентификатора дерева (например, primary:Downloads → Downloads).
                    val folder = remember(address) { folderLabel(ctx, address) }
                    Text(
                        folder ?: stringResource(R.string.conn_folder_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (folder == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                    OutlinedButton(
                        onClick = { folderPicker.launch(null) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(if (address.isBlank()) R.string.conn_choose_folder else R.string.change))
                    }
                }

                if (spec.auth == ConnectorAuth.TOKEN) {
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it; message = null },
                        label = { Text(stringResource(R.string.conn_token_label, spec.name)) },
                        singleLine = true,
                        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(
                                    if (showToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = stringResource(
                                        if (showToken) R.string.hide_key else R.string.show_key
                                    ),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text(
                    connectorHint(spec, custom),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                spec.helpUrl?.let { url ->
                    TextButton(onClick = { openExternalLink(ctx, url) }) {
                        Text(stringResource(R.string.conn_where_token))
                    }
                }

                Button(
                    onClick = { if (canCheck) runCheck() else saveOnly() },
                    enabled = !checking,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            when {
                                checking -> R.string.conn_checking
                                canCheck -> R.string.conn_connect
                                else -> R.string.conn_save
                            }
                        )
                    )
                }

                message?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }

                // Примечание про хранение токена относится только к коннекторам с токеном, не к папке заметок.
                if (spec.auth == ConnectorAuth.TOKEN) {
                    Text(
                        stringResource(R.string.conn_security_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Человеческое имя выбранной папки: у корней хранилища DocumentFile.name бывает пустым. */
private fun folderLabel(ctx: Context, address: String): String? {
    if (address.isBlank()) return null
    val uri = runCatching { Uri.parse(address) }.getOrNull() ?: return null
    val fromDoc = runCatching { DocumentFile.fromTreeUri(ctx, uri)?.name }.getOrNull()
    if (!fromDoc.isNullOrBlank()) return fromDoc
    val fromTree = runCatching {
        DocumentsContract.getTreeDocumentId(uri).substringAfter(':').ifBlank { DocumentsContract.getTreeDocumentId(uri) }
    }.getOrNull()
    if (!fromTree.isNullOrBlank()) return fromTree
    return runCatching { uri.lastPathSegment?.substringAfterLast('/') }.getOrNull()
}

@Composable
private fun AbilityChip(ability: ConnectorAbility) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            stringResource(ability.labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

private fun openExternalLink(ctx: Context, url: String) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
