package com.varkula.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.varkula.app.R
import com.varkula.app.model.ActiveTheme
import com.varkula.app.model.AppState
import com.varkula.app.model.CustomTheme
import com.varkula.app.model.ThemeChoice
import com.varkula.app.model.customThemeIsDark
import com.varkula.app.model.resolveActiveTheme

/** Экран «Темы»: шесть встроенных схем, «Мои темы» (карандаш и корзина), «+» — конструктор, следование системе. */
@Composable
fun ThemesScreen(
    vm: AppViewModel,
    state: AppState,
    onMenu: (() -> Unit)? = null,
    onNewTheme: () -> Unit = {},
    onEditTheme: (String) -> Unit = {},
) {
    val settings = state.settings
    val systemDark = isSystemInDarkTheme()
    val active = resolveActiveTheme(settings, systemDark)
    // Удаление своей темы — только после подтверждения: случайный тап по корзине не должен стирать тему.
    var pendingDelete by remember { mutableStateOf<CustomTheme?>(null) }
    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.themes_delete_title, target.name)) },
            text = { Text(stringResource(R.string.themes_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteCustomTheme(target.id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.themes_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    ScreenScaffold(
        title = stringResource(R.string.nav_themes),
        onMenu = onMenu,
        scroll = true,
        actions = {
            IconButton(onClick = onNewTheme) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.themes_new))
            }
        },
    ) {
        ThemeChoice.entries.forEach { choice ->
            val selected = settings.activeCustomThemeId == null && settings.theme == choice
            val swatch = themeSwatch(choice)
            AppCard(
                selected = selected,
                onClick = {
                    // Ручной выбор темы применяется сразу: следование системной теме выключается.
                    if (!selected || settings.followSystemTheme) vm.selectBuiltInTheme(choice)
                },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ThemeSwatchBox(swatch.background, swatch.card, swatch.accent)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(stringResource(choice.nameRes), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(choice.descriptionRes) +
                                if (selected) " · " + stringResource(R.string.themes_current) else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (selected) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = stringResource(R.string.active),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // ----- Мои темы -----
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Text(
                stringResource(R.string.themes_my_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            if (settings.customThemes.isNotEmpty()) {
                Text(
                    settings.customThemes.size.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (settings.customThemes.isEmpty()) {
            Text(
                stringResource(R.string.themes_my_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            settings.customThemes.forEach { theme ->
                val selected = settings.activeCustomThemeId == theme.id
                val swatch = customThemeSwatch(theme)
                val kindLabel = stringResource(if (customThemeIsDark(theme)) R.string.theme_type_dark else R.string.theme_type_light)
                val meta = listOfNotNull(
                    theme.description.takeIf { it.isNotBlank() },
                    kindLabel,
                    stringResource(R.string.themes_custom_tag),
                ).joinToString(" · ")
                AppCard(
                    selected = selected,
                    onClick = {
                        if (!selected || settings.followSystemTheme) vm.selectCustomTheme(theme.id)
                    },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ThemeSwatchBox(swatch.background, swatch.card, swatch.accent)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(
                                theme.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                meta + if (selected) " · " + stringResource(R.string.themes_current) else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onEditTheme(theme.id) }) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = stringResource(R.string.themes_edit),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { pendingDelete = theme }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(R.string.themes_delete),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.themes_follow), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.themes_follow_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.followSystemTheme,
                    onCheckedChange = { on -> vm.toggleFollowSystemTheme(on) },
                )
            }
        }

        if (settings.followSystemTheme) {
            val shownName = when (active) {
                is ActiveTheme.BuiltIn -> stringResource(active.choice.nameRes)
                is ActiveTheme.Custom -> active.theme.name
            }
            Text(
                stringResource(R.string.themes_effective, shownName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            stringResource(R.string.themes_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Свотч темы в списке: мини-окошко с фоном, полоской карточки и акцентом. */
@Composable
internal fun ThemeSwatchBox(background: Color, card: Color, accent: Color) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .size(48.dp)
            .clip(shape)
            .background(background)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(card)
        )
        Box(
            Modifier
                .fillMaxWidth(0.55f)
                .height(7.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accent)
        )
    }
}
