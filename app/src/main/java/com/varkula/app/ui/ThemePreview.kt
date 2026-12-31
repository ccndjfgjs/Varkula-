package com.varkula.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.varkula.app.R
import com.varkula.app.model.CustomTheme
import com.varkula.app.model.ThemePalette
import com.varkula.app.model.mixHex
import com.varkula.app.model.themePalette

/**
 * Мини-пререндер своей темы: кусочек экрана чата, целиком окрашенный цветами темы
 * (не зависит от текущей темы приложения). Используется в конструкторе и в карточке предложения агента.
 */
@Composable
fun ThemePreview(theme: CustomTheme, modifier: Modifier = Modifier) {
    val palette = remember(theme) { themePalette(theme) }
    ThemePreviewPalette(palette, modifier)
}

@Composable
fun ThemePreviewPalette(p: ThemePalette, modifier: Modifier = Modifier) {
    val bg = hexToColor(p.background, 0xFF000000)
    val card = hexToColor(p.card, 0xFF1A1A1A)
    val field = hexToColor(p.field, 0xFF222222)
    val line = hexToColor(p.line, 0xFF333333)
    val accent = hexToColor(p.accent, 0xFF888888)
    val accentBright = hexToColor(p.accentBright, 0xFFFFAA88)
    val text = hexToColor(p.text, 0xFFFFFFFF)
    val muted = hexToColor(p.muted, 0xFF999999)
    val softStrong = hexToColor(p.softStrong, 0xFF333333)
    val onAccent = hexToColor(p.onAccent, 0xFFFFFFFF)
    val accentOverCard = hexToColor(mixHex(p.card, p.accent, 0.16f), 0xFF222222)
    val accentLine = hexToColor(mixHex(p.card, p.accent, 0.45f), 0xFF444444)
    val accentOverBg = hexToColor(mixHex(p.background, p.accent, 0.22f), 0xFF222222)

    val outer = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(outer)
            .background(bg)
            .border(1.dp, line, outer),
    ) {
        // Шапка мини-экрана.
        Row(
            Modifier.fillMaxWidth().background(card).padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(20.dp).clip(RoundedCornerShape(6.dp)).background(accentOverBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Palette, contentDescription = null, tint = accentBright, modifier = Modifier.size(12.dp))
            }
            Spacer(Modifier.width(7.dp))
            Text("Varkula", color = text, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accentOverCard)
                    .border(1.dp, accentLine, RoundedCornerShape(50))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(stringResource(R.string.theme_preview_chip), color = accentBright, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))

        Column(
            Modifier.padding(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            // Сообщение пользователя справа.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Text(
                    stringResource(R.string.theme_preview_user),
                    color = text,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp, bottomStart = 11.dp, bottomEnd = 4.dp))
                        .background(softStrong)
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }

            // Карточка ответа ассистента.
            val cardShape = RoundedCornerShape(11.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(card)
                    .border(1.dp, line, cardShape)
                    .padding(horizontal = 9.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(softStrong),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Va", color = accentBright, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Spacer(Modifier.width(7.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.theme_preview_assistant), color = text, fontSize = 11.sp, fontWeight = FontWeight.Bold, lineHeight = 13.sp)
                        Text(stringResource(R.string.theme_preview_reply), color = muted, fontSize = 9.sp, lineHeight = 11.sp)
                    }
                    PreviewTag(stringResource(R.string.theme_preview_accent), accentBright, accentOverCard, accentLine)
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.fillMaxWidth(0.85f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(muted.copy(alpha = 0.42f)))
                    Box(Modifier.fillMaxWidth(0.60f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(muted.copy(alpha = 0.42f)))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    PreviewTag(stringResource(R.string.theme_preview_tag_repos), accentBright, accentOverCard, accentLine)
                    PreviewTag(stringResource(R.string.theme_preview_tag_issues), accentBright, accentOverCard, accentLine)
                }
                Box(
                    Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(8.dp)).background(accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.theme_preview_action), color = onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Строка ввода.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val fieldShape = RoundedCornerShape(14.dp)
                Box(
                    Modifier
                        .weight(1f)
                        .height(28.dp)
                        .clip(fieldShape)
                        .background(field)
                        .border(1.dp, line, fieldShape)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(stringResource(R.string.theme_preview_message), color = muted, fontSize = 10.sp)
                }
                Box(Modifier.size(28.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = onAccent, modifier = Modifier.size(13.dp))
                }
            }
        }
    }
}

@Composable
private fun PreviewTag(text: String, fg: Color, bg: Color, border: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(50))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(text, color = fg, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
