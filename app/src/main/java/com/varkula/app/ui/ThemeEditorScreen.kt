@file:OptIn(ExperimentalLayoutApi::class)

package com.varkula.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.varkula.app.R
import com.varkula.app.model.AppState
import com.varkula.app.model.CustomTheme
import com.varkula.app.model.ThemeKind
import com.varkula.app.model.ThemeNameError
import com.varkula.app.model.contrastRatio
import com.varkula.app.model.customThemeIsDark
import com.varkula.app.model.isDarkBackground
import com.varkula.app.model.newId
import com.varkula.app.model.normalizeHexColor
import com.varkula.app.model.themePresets
import com.varkula.app.model.validateThemeName
import java.util.Locale

/** Состояние одного цветового поля: текст, который видит человек, и последний корректный цвет. */
private class HexField(initial: String) {
    private val start = normalizeHexColor(initial) ?: "#000000"
    var text by mutableStateOf(start)
    var hex by mutableStateOf(start)
        private set

    fun onText(value: String) {
        text = value
        normalizeHexColor(value)?.let { hex = it }
    }

    fun reset(value: String) {
        val n = normalizeHexColor(value) ?: return
        text = n
        hex = n
    }
}

/** Конструктор своей темы: имя, тип (авто/тёмная/светлая), пять цветов, пресеты, пререндер и контраст. */
@Composable
fun ThemeEditorScreen(
    vm: AppViewModel,
    state: AppState,
    themeId: String?,
    onDone: () -> Unit,
) {
    val existing = remember(themeId) { state.settings.customThemes.firstOrNull { it.id == themeId } }
    val presets = remember { themePresets() }
    var name by rememberSaveable(themeId) { mutableStateOf(existing?.name.orEmpty()) }
    var kindName by rememberSaveable(themeId) { mutableStateOf((existing?.kind ?: ThemeKind.AUTO).name) }
    val kind = runCatching { ThemeKind.valueOf(kindName) }.getOrDefault(ThemeKind.AUTO)
    val bgField = remember(themeId) { HexField(existing?.background ?: "#120C0F") }
    val cardField = remember(themeId) { HexField(existing?.card ?: "#1E1519") }
    val accentField = remember(themeId) { HexField(existing?.accent ?: "#FF8A4C") }
    val textField = remember(themeId) { HexField(existing?.text ?: "#F8EFEA") }
    val mutedField = remember(themeId) { HexField(existing?.muted ?: "#B09B93") }
    var nameError by remember { mutableStateOf<Int?>(null) }
    var pickerFor by remember { mutableStateOf<String?>(null) }

    val draft = CustomTheme(
        id = existing?.id ?: "draft",
        name = name.trim().ifEmpty { "Theme" },
        description = existing?.description.orEmpty(),
        kind = kind,
        background = bgField.hex,
        card = cardField.hex,
        accent = accentField.hex,
        text = textField.hex,
        muted = mutedField.hex,
    )
    val ratio = contrastRatio(textField.hex, bgField.hex)
    val ratioText = String.format(Locale.US, "%.1f", ratio)

    fun save() {
        when (validateThemeName(name, state.settings.customThemes, excludeId = existing?.id)) {
            ThemeNameError.EMPTY -> nameError = R.string.theme_name_required
            ThemeNameError.DUPLICATE -> nameError = R.string.theme_name_exists
            null -> {
                val saved = CustomTheme(
                    id = existing?.id ?: newId(),
                    name = name.trim(),
                    description = existing?.description.orEmpty(),
                    kind = kind,
                    background = bgField.hex,
                    card = cardField.hex,
                    accent = accentField.hex,
                    text = textField.hex,
                    muted = mutedField.hex,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                )
                vm.saveCustomTheme(saved)
                onDone()
            }
        }
    }

    ScreenScaffold(
        title = stringResource(if (existing == null) R.string.theme_editor_title_new else R.string.theme_editor_title_edit),
        onMenu = onDone,
        scroll = true,
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(32); nameError = null },
            label = { Text(stringResource(R.string.theme_field_name)) },
            singleLine = true,
            isError = nameError != null,
            supportingText = { nameError?.let { Text(stringResource(it)) } },
            modifier = Modifier.fillMaxWidth(),
        )

        // Тип темы: авто по яркости фона или вручную.
        val segShape = RoundedCornerShape(12.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(segShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, segShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ThemeKind.entries.forEach { k ->
                val on = k == kind
                val itemShape = RoundedCornerShape(9.dp)
                Box(
                    Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(itemShape)
                        .background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .then(
                            if (on) Modifier.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), itemShape)
                            else Modifier
                        )
                        .selectable(selected = on, role = Role.RadioButton, onClick = { kindName = k.name }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(k.labelRes),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            when (kind) {
                ThemeKind.AUTO -> stringResource(
                    if (isDarkBackground(bgField.hex)) R.string.theme_type_auto_hint_dark else R.string.theme_type_auto_hint_light
                )
                ThemeKind.DARK -> stringResource(R.string.theme_type_manual_dark_hint)
                ThemeKind.LIGHT -> stringResource(R.string.theme_type_manual_light_hint)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Пять цветов: HEX-поле и кнопка-свотч, открывающая выбор цвета.
        Text(
            stringResource(R.string.theme_section_colors),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        val pickLabel = stringResource(R.string.theme_pick_color)
        ColorFieldRow(stringResource(R.string.theme_color_bg), bgField, pickLabel) { pickerFor = "bg" }
        ColorFieldRow(stringResource(R.string.theme_color_card), cardField, pickLabel) { pickerFor = "card" }
        ColorFieldRow(stringResource(R.string.theme_color_accent), accentField, pickLabel) { pickerFor = "accent" }
        ColorFieldRow(stringResource(R.string.theme_color_text), textField, pickLabel) { pickerFor = "text" }
        ColorFieldRow(stringResource(R.string.theme_color_muted), mutedField, pickLabel) { pickerFor = "muted" }
        Text(
            stringResource(R.string.theme_colors_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Пресеты цветов.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { preset ->
                val chipShape = RoundedCornerShape(50)
                Row(
                    Modifier
                        .clip(chipShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, chipShape)
                        .clickable {
                            bgField.reset(preset.theme.background)
                            cardField.reset(preset.theme.card)
                            accentField.reset(preset.theme.accent)
                            textField.reset(preset.theme.text)
                            mutedField.reset(preset.theme.muted)
                            kindName = ThemeKind.AUTO.name
                            nameError = null
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(hexToColor(preset.theme.accent, 0xFF888888))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(preset.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Превью и контраст пересчитываются на каждое изменение.
        Text(
            stringResource(R.string.theme_preview),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        ThemePreview(draft)
        val good = ratio >= 4.5
        val pillColor = if (good) SuccessColor else MaterialTheme.colorScheme.error
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = pillColor.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, pillColor.copy(alpha = 0.38f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(pillColor))
                Text(
                    stringResource(if (good) R.string.theme_contrast_good else R.string.theme_contrast_bad, ratioText),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = pillColor,
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDone, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.cancel)) }
            Button(onClick = { save() }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.theme_save)) }
        }
    }

    pickerFor?.let { key ->
        val field = when (key) {
            "bg" -> bgField
            "card" -> cardField
            "accent" -> accentField
            "text" -> textField
            else -> mutedField
        }
        ColorPickerDialog(
            initialHex = field.hex,
            onPick = { field.reset(it); pickerFor = null },
            onDismiss = { pickerFor = null },
        )
    }
}

@Composable
private fun ColorFieldRow(label: String, field: HexField, pickDescription: String, onPick: () -> Unit) {
    OutlinedTextField(
        value = field.text,
        onValueChange = { field.onText(it.take(7)) },
        label = { Text(label) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        trailingIcon = {
            IconButton(onClick = onPick) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(hexToColor(field.hex, 0xFF000000))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                        .semantics { contentDescription = pickDescription },
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
