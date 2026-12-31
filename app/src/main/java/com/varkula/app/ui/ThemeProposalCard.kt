@file:OptIn(ExperimentalLayoutApi::class)

package com.varkula.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.varkula.app.R
import com.varkula.app.model.ThemeProposal
import com.varkula.app.model.ThemeProposalStatus
import com.varkula.app.model.customThemeIsDark

/**
 * Карточка предложения темы от агента прямо в ленте чата: пререндер, цвета и решение.
 * Пока решения нет — кнопки «Отклонить» и «Применить»; после — карточка остаётся следом решения.
 */
@Composable
fun ThemeProposalCard(proposal: ThemeProposal, onApply: () -> Unit, onDecline: () -> Unit) {
    val theme = proposal.theme
    val status = proposal.status
    val shape = RoundedCornerShape(20.dp)
    val borderColor = when (status) {
        ThemeProposalStatus.PENDING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val subText = stringResource(
        when (status) {
            ThemeProposalStatus.PENDING -> R.string.theme_proposal_sub_pending
            ThemeProposalStatus.APPLIED -> R.string.theme_proposal_sub_applied
            ThemeProposalStatus.DECLINED -> R.string.theme_proposal_sub_declined
        }
    )
    val badgeText = stringResource(
        when (status) {
            ThemeProposalStatus.PENDING -> R.string.theme_proposal_badge_pending
            ThemeProposalStatus.APPLIED -> R.string.theme_proposal_badge_applied
            ThemeProposalStatus.DECLINED -> R.string.theme_proposal_badge_declined
        }
    )
    val badgeColor = when (status) {
        ThemeProposalStatus.PENDING -> MaterialTheme.colorScheme.primary
        ThemeProposalStatus.APPLIED -> SuccessColor
        ThemeProposalStatus.DECLINED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeBg = when (status) {
        ThemeProposalStatus.DECLINED -> MaterialTheme.colorScheme.surfaceVariant
        else -> badgeColor.copy(alpha = 0.12f)
    }
    val badgeBorder = when (status) {
        ThemeProposalStatus.PENDING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        ThemeProposalStatus.APPLIED -> SuccessColor.copy(alpha = 0.40f)
        ThemeProposalStatus.DECLINED -> MaterialTheme.colorScheme.outlineVariant
    }

    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (status == ThemeProposalStatus.DECLINED) 0.8f else 1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, borderColor, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Шапка: иконка, название, подпись состояния и бейдж.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.theme_proposal_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    subText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(shape = RoundedCornerShape(7.dp), color = badgeBg, border = androidx.compose.foundation.BorderStroke(1.dp, badgeBorder)) {
                Text(
                    badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }

        // Пререндер темы.
        ThemePreview(theme)

        // Название, тип, описание и цвета.
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(theme.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val typeShape = RoundedCornerShape(6.dp)
                Box(
                    Modifier
                        .clip(typeShape)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, typeShape)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        stringResource(if (customThemeIsDark(theme)) R.string.theme_type_dark else R.string.theme_type_light),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (theme.description.isNotBlank()) {
                Text(
                    theme.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(theme.background, theme.card, theme.accent, theme.text, theme.muted).forEach { hex ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(12.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(hexToColor(hex, 0xFF000000))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp)),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            hex,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Решение: кнопки, пока ждём; строка итога после.
        when (status) {
            ThemeProposalStatus.PENDING -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDecline, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.theme_proposal_decline))
                }
                Button(onClick = onApply, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.theme_proposal_apply))
                }
            }
            ThemeProposalStatus.APPLIED -> Text(
                stringResource(R.string.theme_proposal_done_applied),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = SuccessColor,
            )
            ThemeProposalStatus.DECLINED -> Text(
                stringResource(R.string.theme_proposal_done_declined),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
