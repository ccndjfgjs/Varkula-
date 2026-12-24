package com.varkula.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.varkula.app.agent.formatTokenCount
import com.varkula.app.model.ProviderConfig
import com.varkula.app.net.fetchModelCatalog
import com.varkula.app.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

/** Диалог выбора модели прямо из чата: провайдер, его модели из API и ручной ввод идентификатора. */
@Composable
fun ModelSwitchDialog(
    providers: List<ProviderConfig>,
    activeId: String?,
    onPick: (ProviderConfig, String, Map<String, Int>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedId by remember { mutableStateOf(activeId ?: providers.firstOrNull()?.id) }
    val provider = providers.firstOrNull { it.id == selectedId }
    var model by remember { mutableStateOf(provider?.model.orEmpty()) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var limits by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current

    // Смена провайдера: подставляем его текущую модель и грузим список моделей по его ключу.
    LaunchedEffect(selectedId) {
        val p = providers.firstOrNull { it.id == selectedId } ?: return@LaunchedEffect
        model = p.model
        models = emptyList()
        limits = emptyMap()
        loadError = null
        if (p.apiKey.isBlank()) {
            loadError = ctx.getString(R.string.no_api_key_models)
            return@LaunchedEffect
        }
        loading = true
        try {
            val catalog = fetchModelCatalog(p, ctx)
            if (selectedId == p.id) {
                models = catalog.models
                limits = catalog.limits
            }
        } catch (e: Exception) {
            if (selectedId == p.id) loadError = e.message ?: ctx.getString(R.string.load_models_failed)
        } finally {
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.model_label)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                item { Text(stringResource(R.string.provider_label), style = MaterialTheme.typography.labelLarge) }
                items(providers, key = { it.id }) { p ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selectedId = p.id }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = p.id == selectedId, onClick = { selectedId = p.id })
                        Text(p.name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item { Text(stringResource(R.string.model_label), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp)) }
                val err = loadError
                if (loading) {
                    item { Text(stringResource(R.string.loading_models), style = MaterialTheme.typography.bodySmall) }
                } else if (err != null) {
                    item { Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
                items(models, key = { it }) { id ->
                    Row(
                        Modifier.fillMaxWidth().clickable { model = id }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = id == model, onClick = { model = id })
                        Text(
                            id,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        limits[id]?.let { limit ->
                            Text(
                                formatTokenCount(limit),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text(stringResource(R.string.model_id)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = provider != null && model.isNotBlank(),
                onClick = { provider?.let { onPick(it, model.trim(), limits) } },
            ) { Text(stringResource(R.string.select)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
