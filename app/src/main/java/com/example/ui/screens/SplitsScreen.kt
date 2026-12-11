package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.analysis.BlockKind
import com.example.analysis.MilestoneAnalyzer
import com.example.i18n.I18nManager
import com.example.ui.SururuUiState
import com.example.ui.charts.SplitsBarChart
import com.example.ui.theme.JetBrainsMono

@Composable
fun SplitsScreen(
    state: SururuUiState,
    i18n: I18nManager,
    onSaveChartClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val a = state.selectedActivity

    if (a == null) {
        Box(
            modifier = modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            ElevatedCard(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.elevatedCardColors(containerColor = cs.surfaceContainerLow),
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = cs.primaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ViewList,
                                contentDescription = null,
                                tint = cs.onPrimaryContainer,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Text(
                        text = i18n.t("splits.empty_title"),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        return
    }

    val recBlocks = remember(a) {
        a.blocks.filter { it.kind == BlockKind.REC }.sortedBy { it.t }
    }
    val hScroll = rememberScrollState()

    val contentWidth = Modifier
        .widthIn(max = 1160.dp)
        .fillMaxWidth()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = contentWidth,
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = i18n.t("splits.heading"),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalIconButton(
                    onClick = onSaveChartClick,
                    modifier = Modifier.testTag("splits_save_chart_btn")
                ) {
                    Icon(Icons.Rounded.SaveAlt, contentDescription = i18n.t("activity.save_tip"))
                }
            }
        }

        item {
            Box(modifier = contentWidth) {
                SplitsBarChart(splits = a.splits, i18n = i18n)
            }
        }

        item {
            Column(modifier = contentWidth, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = i18n.t("splits.records_heading"),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = i18n.t("splits.records_desc"),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
        }

        item {
            Surface(
                color = cs.surfaceContainerHigh,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
                modifier = contentWidth
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(hScroll)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TableHeaderCell(i18n.t("blocks.start"), 76.dp)
                    TableHeaderCell(i18n.t("blocks.type"), 90.dp)
                    TableHeaderCell(i18n.t("blocks.pace"), 70.dp)
                    TableHeaderCell(i18n.t("blocks.cadence"), 76.dp)
                    TableHeaderCell(i18n.t("blocks.contact"), 72.dp)
                    TableHeaderCell(i18n.t("blocks.step"), 64.dp)
                    TableHeaderCell(i18n.t("blocks.flight"), 64.dp)
                    TableHeaderCell(i18n.t("blocks.strike"), 86.dp)
                    TableHeaderCell(i18n.t("blocks.impact"), 76.dp)
                    TableHeaderCell(i18n.t("blocks.leg"), 76.dp)
                }
            }
        }

        itemsIndexed(recBlocks, key = { _, it -> it.i }) { idx, b ->
            val sp = b.speed
            val paceStr = if (sp != null && sp > 0.3) MilestoneAnalyzer.fmtPace(1000.0 / sp) else "—"
            val run = b.run == true
            val rowBg = if (idx % 2 == 0) cs.surface else cs.surfaceContainerLowest
            Column(modifier = contentWidth.background(rowBg)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(hScroll)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TableValueCell(MilestoneAnalyzer.fmtDur(b.t), 76.dp, mono = true)
                    TableValueCell(i18n.kindLabel(if (run) "corrida" else "caminhada"), 90.dp)
                    TableValueCell(paceStr, 70.dp, mono = true)
                    TableValueCell(b.cad?.let { i18n.fmtNum(it.toDouble(), 0) } ?: "—", 76.dp, mono = true)
                    TableValueCell(b.stance?.let { i18n.fmtNum(it.toDouble(), 0) } ?: "—", 72.dp, mono = true)
                    TableValueCell(b.step?.let { i18n.fmtNum(it, 2) } ?: "—", 64.dp, mono = true)
                    TableValueCell(b.flight?.let { i18n.fmtNum(it, 0) } ?: "—", 64.dp, mono = true)
                    TableValueCell(if (run) i18n.footLabel(b.foot) else "—", 86.dp)
                    TableValueCell(if (run) i18n.levelLabel(b.impact) else "—", 76.dp)
                    TableValueCell(if (run) i18n.levelLabel(b.leg) else "—", 76.dp)
                }
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun TableHeaderCell(text: String, width: Dp) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.width(width)
    )
}

@Composable
private fun TableValueCell(text: String, width: Dp, mono: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(
            fontFamily = if (mono) JetBrainsMono else FontFamily.Default
        ),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.width(width)
    )
}
