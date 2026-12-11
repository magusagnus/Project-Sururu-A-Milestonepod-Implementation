package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.i18n.I18nManager
import com.example.ui.SururuUiState
import com.example.ui.charts.ChartCatalog
import com.example.ui.charts.MonthlyDistanceChart
import com.example.ui.charts.OverlaidSeriesChart
import com.example.ui.theme.JetBrainsMono

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(
    state: SururuUiState,
    i18n: I18nManager,
    onSetHistoryFilter: (Int) -> Unit,
    onToggleNormalize: (Boolean) -> Unit,
    onChangeSmooth: (Int) -> Unit,
    onToggleHistorySeries: (String) -> Unit,
    onSaveChartClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val ds = state.dataset

    if (ds == null || ds.acts.isEmpty()) {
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
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                tint = cs.onPrimaryContainer,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Text(
                        text = i18n.t("history.empty_title"),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        return
    }

    val filteredActs = remember(ds.acts, state.historyFilter) {
        ds.acts.filter {
            state.historyFilter == 2 || (state.historyFilter == 0) == (it.tipo == "corrida")
        }
    }
    var summaryExpanded by remember { mutableStateOf(false) }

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
                    text = i18n.t("history.heading"),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalIconButton(
                    onClick = onSaveChartClick,
                    modifier = Modifier.testTag("history_save_chart_btn")
                ) {
                    Icon(Icons.Rounded.SaveAlt, contentDescription = i18n.t("activity.save_tip"))
                }
            }
        }

        item {
            Column(modifier = contentWidth, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val labels = listOf(
                        i18n.t("history.filter_runs"),
                        i18n.t("history.filter_walks"),
                        i18n.t("history.filter_all")
                    )
                    labels.forEachIndexed { idx, lbl ->
                        SegmentedButton(
                            selected = state.historyFilter == idx,
                            onClick = { onSetHistoryFilter(idx) },
                            shape = SegmentedButtonDefaults.itemShape(idx, 3),
                            modifier = Modifier.testTag("hist_filter_$idx")
                        ) {
                            Text(lbl)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = state.historyNormalize || state.historySeries.size > 2,
                        onClick = { onToggleNormalize(!state.historyNormalize) },
                        label = { Text(i18n.t("activity.normalize")) },
                        modifier = Modifier.testTag("hist_normalize_chip")
                    )
                    Surface(
                        color = cs.surfaceContainerHigh,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        ) {
                            IconButton(
                                onClick = { onChangeSmooth((state.historySmooth - 2).coerceAtLeast(1)) },
                                modifier = Modifier.size(40.dp).testTag("hist_smooth_minus")
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease smooth")
                            }
                            Text(
                                text = "${i18n.t("activity.smooth")}: ${state.historySmooth}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            IconButton(
                                onClick = { onChangeSmooth((state.historySmooth + 2).coerceAtMost(9)) },
                                modifier = Modifier.size(40.dp).testTag("hist_smooth_plus")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase smooth")
                            }
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ChartCatalog.HISTORY_KEYS.forEach { key ->
                        val selected = key in state.historySeries
                        val col = ChartCatalog.HISTORY_COLORS[key] ?: cs.primary
                        FilterChip(
                            selected = selected,
                            onClick = { onToggleHistorySeries(key) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                )
                            },
                            label = { Text(i18n.t("history.$key.label")) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = col.copy(alpha = 0.22f),
                                selectedLabelColor = cs.onSurface
                            ),
                            modifier = Modifier.testTag("hist_chip_$key")
                        )
                    }
                }
            }
        }

        item {
            val (x, seriesMap) = remember(filteredActs, state.prefs.peso, state.prefs.altura, i18n.currentCode) {
                ChartCatalog.buildHistorySeries(filteredActs, state.prefs, i18n)
            }
            val series = ChartCatalog.HISTORY_KEYS.filter { it in state.historySeries }
                .mapNotNull { seriesMap[it] }
            val step = maxOf(1, filteredActs.size / 10)
            val tickIdx = (filteredActs.indices step step).toList()
            val tickLabels = tickIdx.map { i18n.fmtDateShort(filteredActs[it].inicioLocalSec) }

            Box(modifier = contentWidth) {
                OverlaidSeriesChart(
                    x = x,
                    series = series,
                    xLabel = "",
                    normalizeRequested = state.historyNormalize,
                    smoothWindow = state.historySmooth,
                    band = null,
                    headerProvider = { _, idx ->
                        val a = filteredActs[idx]
                        "${i18n.fmtDatetime(a.inicioLocalSec)} · ${i18n.fmtNum(a.distanciaM / 1000.0, 2)} km · ${i18n.kindLabel(a.tipo)}"
                    },
                    xTickLabels = tickIdx to tickLabels,
                    i18n = i18n
                )
            }
        }

        item {
            Column(modifier = contentWidth, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = i18n.t("history.km_per_month"),
                    style = MaterialTheme.typography.titleLarge
                )
                MonthlyDistanceChart(acts = ds.acts, i18n = i18n)
            }
        }

        item {
            val chevronDeg by animateFloatAsState(if (summaryExpanded) 180f else 0f, label = "summary_chevron")
            ElevatedCard(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.elevatedCardColors(containerColor = cs.surfaceContainerLow),
                modifier = contentWidth
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { summaryExpanded = !summaryExpanded }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = i18n.t("history.summary"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = i18n.t("history.summary_tip"),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = i18n.t("history.summary"),
                            modifier = Modifier.rotate(chevronDeg)
                        )
                    }
                    AnimatedVisibility(visible = summaryExpanded) {
                        SelectionContainer {
                            Text(
                                text = state.summaryText,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                color = cs.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}
