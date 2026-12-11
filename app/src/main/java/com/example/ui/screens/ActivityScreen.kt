package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import android.os.Build
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.analysis.ActivityData
import com.example.analysis.MilestoneAnalyzer
import com.example.i18n.I18nManager
import com.example.ui.SururuUiState
import com.example.ui.charts.ChartCatalog
import com.example.ui.charts.ChartMode
import com.example.ui.charts.DistributionBarsChart
import com.example.ui.charts.OverlaidSeriesChart
import com.example.ui.charts.ScatterChart
import com.example.ui.charts.XAxisMode
import kotlin.math.roundToInt

private val STAT_KEYS = listOf(
    "dist", "dur", "pace", "pace_run", "fast", "cad",
    "cadmax", "stance", "step", "flight", "kcal", "foot",
    "kvert", "kleg", "osc", "vratio", "fbw", "fratio"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActivityScreen(
    state: SururuUiState,
    i18n: I18nManager,
    onSyncClick: () -> Unit,
    onOpenFileClick: () -> Unit,
    onOpenActivityList: (() -> Unit)?,
    onSelectPreset: (Int) -> Unit,
    onSetChartMode: (ChartMode) -> Unit,
    onSetXAxisMode: (XAxisMode) -> Unit,
    onToggleNormalize: (Boolean) -> Unit,
    onToggleBand: (Boolean) -> Unit,
    onChangeSmooth: (Int) -> Unit,
    onToggleSeries: (String) -> Unit,
    onSelectScatterX: (String) -> Unit,
    onSelectScatterY: (String) -> Unit,
    onSelectScatterColor: (String) -> Unit,
    onSaveChartClick: () -> Unit,
    assignedShoeName: String? = null,
    canCompare: Boolean = false,
    onOpenAssignShoe: () -> Unit = {},
    onOpenCompare: () -> Unit = {},
    onExportPdf: () -> Unit = {},
    onShareFit: () -> Unit = {},
    onShareTcx: () -> Unit = {},
    onSharePng: () -> Unit = {},
    onSharePdf: () -> Unit = {},
    onSyncHealthConnect: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val a = state.selectedActivity
    var statTipKey by remember { mutableStateOf<String?>(null) }
    var shareMenuOpen by remember { mutableStateOf(false) }

    if (a == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            ElevatedCard(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.elevatedCardColors(containerColor = cs.surfaceContainerLow),
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = cs.primaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.DirectionsRun,
                                contentDescription = null,
                                tint = cs.onPrimaryContainer,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                    Text(
                        text = i18n.t("activity.empty_title"),
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = i18n.t("activity.empty_desc"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    ) {
                        Button(
                            onClick = onSyncClick,
                            modifier = Modifier.testTag("empty_sync_button")
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = i18n.t("header.sync"),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenFileClick,
                            modifier = Modifier.testTag("empty_open_button")
                        ) {
                            Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = i18n.t("menu.open"),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val statValues = remember(a, i18n.currentCode) { buildStatValues(a, i18n) }
    val subtitle = remember(a, i18n.currentCode) {
        buildList {
            add(i18n.kindLabel(a.tipo, title = true))
            add(i18n.t("activity.records", mapOf("n" to a.registros)))
            if (a.danificados > 0) add(i18n.t("activity.damaged", mapOf("n" to a.danificados)))
            if (a.ajustada) add(i18n.t("activity.adjusted"))
        }.joinToString(" · ")
    }

    val contentWidth = Modifier
        .widthIn(max = 1160.dp)
        .fillMaxWidth()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // M3 Expressive Hero Activity Header Card
        item {
            ElevatedCard(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.elevatedCardColors(containerColor = cs.primaryContainer),
                modifier = contentWidth
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                color = cs.primary,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = i18n.kindLabel(a.tipo, title = true),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = cs.onPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                text = i18n.fmtDateLong(a.inicioLocalSec),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = cs.onPrimaryContainer
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        if (onOpenActivityList != null) {
                            FilledTonalButton(
                                onClick = onOpenActivityList,
                                modifier = Modifier.testTag("pick_activity_button")
                            ) {
                                Icon(Icons.Rounded.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(i18n.t("sidebar.activities"), maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    HorizontalDivider(color = cs.onPrimaryContainer.copy(alpha = 0.14f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        listOf("dist", "dur", "pace").forEach { heroKey ->
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = statValues[heroKey] ?: "—",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = cs.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = i18n.t("stat.$heroKey.label"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onPrimaryContainer.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Actions Bar (Shoe, Compare, Share, PDF, Health Connect)
        item {
            Row(
                modifier = contentWidth.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val chipColors = AssistChipDefaults.assistChipColors(
                    containerColor = cs.surfaceContainerLow,
                    leadingIconContentColor = cs.primary
                )
                AssistChip(
                    onClick = onOpenAssignShoe,
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DirectionsRun, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(assignedShoeName ?: i18n.t("shoes.assign_chip")) },
                    colors = chipColors,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.testTag("activity_shoe_chip")
                )
                if (canCompare) {
                    AssistChip(
                        onClick = onOpenCompare,
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(i18n.t("compare.btn")) },
                        colors = chipColors,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.testTag("activity_compare_btn")
                    )
                }
                Box {
                    AssistChip(
                        onClick = { shareMenuOpen = true },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(i18n.t("share.btn")) },
                        colors = chipColors,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.testTag("activity_share_btn")
                    )
                    DropdownMenu(
                        expanded = shareMenuOpen,
                        onDismissRequest = { shareMenuOpen = false },
                        shape = MaterialTheme.shapes.medium,
                        containerColor = cs.surfaceContainerHigh
                    ) {
                        DropdownMenuItem(
                            text = { Text(i18n.t("menu.share_pdf")) },
                            onClick = { shareMenuOpen = false; onSharePdf() }
                        )
                        DropdownMenuItem(
                            text = { Text(i18n.t("menu.share_fit")) },
                            onClick = { shareMenuOpen = false; onShareFit() }
                        )
                        DropdownMenuItem(
                            text = { Text(i18n.t("menu.share_tcx")) },
                            onClick = { shareMenuOpen = false; onShareTcx() }
                        )
                        DropdownMenuItem(
                            text = { Text(i18n.t("menu.share_png")) },
                            onClick = { shareMenuOpen = false; onSharePng() }
                        )
                    }
                }
                AssistChip(
                    onClick = onExportPdf,
                    leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("PDF") },
                    colors = chipColors,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.testTag("activity_pdf_btn")
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    AssistChip(
                        onClick = onSyncHealthConnect,
                        leadingIcon = { Icon(Icons.Rounded.FavoriteBorder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(i18n.t("hc.chip")) },
                        colors = chipColors,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.testTag("activity_hc_btn")
                    )
                }
            }
        }

        // Telemetry KPI Grid (18 cards matching STAT_KEYS, adapting 2 / 3 / 6 columns)
        item {
            BoxWithConstraints(modifier = contentWidth) {
                val cols = when {
                    maxWidth >= 900.dp -> 6
                    maxWidth >= 540.dp -> 3
                    else -> 2
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    STAT_KEYS.chunked(cols).forEach { rowKeys ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowKeys.forEach { key ->
                                val label = i18n.t("stat.$key.label")
                                val value = statValues[key] ?: "—"
                                Surface(
                                    color = cs.surfaceContainerLow,
                                    shape = MaterialTheme.shapes.medium,
                                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(MaterialTheme.shapes.medium)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable { statTipKey = key }
                                        .testTag("stat_card_$key")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = value,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.ExtraBold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.Info,
                                                contentDescription = label,
                                                tint = cs.onSurfaceVariant.copy(alpha = 0.6f),
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            repeat(cols - rowKeys.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Chart Controls Section
        item {
            Column(modifier = contentWidth, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = i18n.t("activity.compare_heading"),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalIconButton(
                        onClick = onSaveChartClick,
                        modifier = Modifier.testTag("save_chart_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SaveAlt,
                            contentDescription = i18n.t("activity.save_tip")
                        )
                    }
                }

                // Preset dropdown + Mode Segmented Button
                DropdownSelector(
                    label = i18n.t("activity.preset_tip"),
                    options = ChartCatalog.PRESETS.map { i18n.t(it.titleKey) },
                    selectedIndex = state.presetIndex,
                    onSelected = onSelectPreset,
                    modifier = Modifier.fillMaxWidth().testTag("preset_dropdown")
                )

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = state.chartMode == ChartMode.OVERLAY,
                        onClick = { onSetChartMode(ChartMode.OVERLAY) },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        modifier = Modifier.testTag("mode_overlay_btn")
                    ) {
                        Text(i18n.t("activity.mode_overlay"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    SegmentedButton(
                        selected = state.chartMode == ChartMode.SCATTER,
                        onClick = { onSetChartMode(ChartMode.SCATTER) },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        modifier = Modifier.testTag("mode_scatter_btn")
                    ) {
                        Text(i18n.t("activity.mode_scatter"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                if (state.chartMode == ChartMode.OVERLAY) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = state.xAxisMode == XAxisMode.TIME,
                            onClick = {
                                onSetXAxisMode(
                                    if (state.xAxisMode == XAxisMode.TIME) XAxisMode.DISTANCE else XAxisMode.TIME
                                )
                            },
                            label = {
                                Text(
                                    i18n.t(
                                        if (state.xAxisMode == XAxisMode.TIME) "activity.axis_time" else "activity.axis_distance"
                                    )
                                )
                            },
                            modifier = Modifier.testTag("axis_toggle_chip")
                        )
                        FilterChip(
                            selected = state.normalize || state.selectedSeries.size > 2,
                            onClick = { onToggleNormalize(!state.normalize) },
                            label = { Text(i18n.t("activity.normalize")) },
                            modifier = Modifier.testTag("normalize_chip")
                        )
                        FilterChip(
                            selected = state.showBand,
                            onClick = { onToggleBand(!state.showBand) },
                            label = { Text(i18n.t("activity.band")) },
                            modifier = Modifier.testTag("band_chip")
                        )

                        // Smoothing stepper 1, 3, 5, 7, 9
                        Surface(
                            color = cs.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            ) {
                                IconButton(
                                    onClick = { onChangeSmooth((state.smoothWindow - 2).coerceAtLeast(1)) },
                                    modifier = Modifier.size(40.dp).testTag("smooth_minus")
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease smooth")
                                }
                                Text(
                                    text = "${i18n.t("activity.smooth")}: ${state.smoothWindow}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                IconButton(
                                    onClick = { onChangeSmooth((state.smoothWindow + 2).coerceAtMost(9)) },
                                    modifier = Modifier.size(40.dp).testTag("smooth_plus")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase smooth")
                                }
                            }
                        }
                    }

                    // 16 Series Chips
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ChartCatalog.SERIES_KEYS.forEach { key ->
                            val selected = key in state.selectedSeries
                            val col = ChartCatalog.SERIES_COLORS[key] ?: cs.primary
                            FilterChip(
                                selected = selected,
                                onClick = { onToggleSeries(key) },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(col)
                                    )
                                },
                                label = { Text(i18n.t("series.$key.label")) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = col.copy(alpha = 0.22f),
                                    selectedLabelColor = cs.onSurface
                                ),
                                modifier = Modifier.testTag("series_chip_$key")
                            )
                        }
                    }
                } else {
                    val seriesLabels = ChartCatalog.SERIES_KEYS.map { i18n.t("series.$it.label") }
                    val colorLabels = ChartCatalog.COLOR_KEYS.map {
                        when (it) {
                            "nenhum" -> i18n.t("color.none")
                            "foot" -> i18n.t("color.foot")
                            "impact" -> i18n.t("color.impact")
                            else -> i18n.t("color.leg")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DropdownSelector(
                            label = "X",
                            options = seriesLabels,
                            selectedIndex = ChartCatalog.SERIES_KEYS.indexOf(state.scatterX).coerceAtLeast(0),
                            onSelected = { idx -> onSelectScatterX(ChartCatalog.SERIES_KEYS[idx]) },
                            modifier = Modifier.weight(1f)
                        )
                        DropdownSelector(
                            label = "Y",
                            options = seriesLabels,
                            selectedIndex = ChartCatalog.SERIES_KEYS.indexOf(state.scatterY).coerceAtLeast(0),
                            onSelected = { idx -> onSelectScatterY(ChartCatalog.SERIES_KEYS[idx]) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    DropdownSelector(
                        label = i18n.t("activity.color"),
                        options = colorLabels,
                        selectedIndex = ChartCatalog.COLOR_KEYS.indexOf(state.scatterColor).coerceAtLeast(0),
                        onSelected = { idx -> onSelectScatterColor(ChartCatalog.COLOR_KEYS[idx]) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Main Interactive Chart
        item {
            Box(modifier = contentWidth) {
                if (state.chartMode == ChartMode.SCATTER) {
                    ScatterChart(
                        a = a,
                        xKey = state.scatterX,
                        yKey = state.scatterY,
                        cKey = state.scatterColor,
                        i18n = i18n
                    )
                } else {
                    val bundle = remember(a, i18n.currentCode) { ChartCatalog.buildActivitySeries(a, i18n) }
                    val x = if (state.xAxisMode == XAxisMode.TIME) bundle.timeMin else bundle.distKm
                    val xLab = i18n.t(if (state.xAxisMode == XAxisMode.TIME) "chart.x_time" else "chart.x_distance")
                    val series = ChartCatalog.SERIES_KEYS.filter { it in state.selectedSeries }
                        .mapNotNull { bundle.series[it] }
                    val band = if (state.showBand) bundle.series["foot"]?.y else null
                    OverlaidSeriesChart(
                        x = x,
                        series = series,
                        xLabel = xLab,
                        normalizeRequested = state.normalize,
                        smoothWindow = state.smoothWindow,
                        band = band,
                        headerProvider = { xv, i ->
                            if (state.xAxisMode == XAxisMode.DISTANCE) {
                                i18n.t(
                                    "chart.hover_distance",
                                    mapOf("km" to i18n.fmtNum(xv, 2), "minute" to i18n.fmtNum(bundle.timeMin[i], 1))
                                )
                            } else {
                                i18n.t(
                                    "chart.hover_time",
                                    mapOf("minute" to i18n.fmtNum(xv, 1), "km" to i18n.fmtNum(bundle.distKm[i], 2))
                                )
                            }
                        },
                        i18n = i18n
                    )
                }
            }
        }

        // Foot strike, impact & leg swing stacked distributions
        item {
            Column(modifier = contentWidth, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = i18n.t("activity.strike_heading"),
                    style = MaterialTheme.typography.titleMedium
                )
                DistributionBarsChart(a = a, i18n = i18n)
            }
        }

        // Offline Scientific Biomechanics Coach & Literature-backed Insights
        item {
            BiomechanicsCoachSection(
                activity = a,
                allActivities = state.dataset?.acts.orEmpty(),
                prefs = state.prefs,
                i18n = i18n,
                modifier = contentWidth
            )
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    statTipKey?.let { key ->
        AlertDialog(
            onDismissRequest = { statTipKey = null },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = cs.surfaceContainerHigh,
            title = { Text(i18n.t("stat.$key.label"), style = MaterialTheme.typography.titleLarge) },
            text = { Text(i18n.t("stat.$key.tip"), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { statTipKey = null }) { Text("OK") }
            }
        )
    }
}

private fun buildStatValues(a: ActivityData, i18n: I18nManager): Map<String, String> {
    fun f1(v: Double?, nd: Int = 1, unit: String = ""): String =
        if (v == null || v.isNaN()) "—" else i18n.fmtNum(v, nd) + unit

    val pis = a.pisada
    val dom = if (pis.values.any { (it ?: 0.0) > 0.0 }) {
        listOf("low", "mid", "high").maxByOrNull { pis[it] ?: 0.0 }
    } else null
    val dv = a.derivadas

    return mapOf(
        "dist" to "${i18n.fmtNum(a.distanciaM / 1000.0, 2)} km",
        "dur" to MilestoneAnalyzer.fmtDur(a.totalS),
        "pace" to "${MilestoneAnalyzer.fmtPace(a.ritmoMedio)} /km",
        "pace_run" to "${MilestoneAnalyzer.fmtPace(a.ritmoCorrendo)} /km",
        "fast" to "${MilestoneAnalyzer.fmtPace(a.ritmoMaisRapido)} /km",
        "cad" to f1(a.cadCorrida, 0, " ${i18n.t("unit.spm")}"),
        "cadmax" to f1(a.cadMax?.toDouble(), 0, " ${i18n.t("unit.spm")}"),
        "stance" to f1(a.contatoMs, 0, " ms"),
        "step" to f1(a.passoCorrida, 2, " m"),
        "flight" to f1(a.vooMs, 0, " ms"),
        "kcal" to if (a.calorias != null && a.calorias > 0.0) f1(a.calorias, 0, " kcal") else i18n.t("stat.need_weight"),
        "foot" to if (dom != null && pis[dom] != null) "${pis[dom]!!.roundToInt()}% ${i18n.footLabel(dom)}" else "—",
        "kvert" to when {
            dv.kvert != null -> f1(dv.kvert, 1, " kN/m")
            dv.blocos > 0 -> i18n.t("stat.need_weight")
            else -> "—"
        },
        "kleg" to when {
            dv.kleg != null -> f1(dv.kleg, 1, " kN/m")
            dv.blocos > 0 -> i18n.t("stat.need_weight_height")
            else -> "—"
        },
        "osc" to f1(dv.oscCm, 1, " cm"),
        "vratio" to f1(dv.vratioPct, 1, " %"),
        "fbw" to f1(dv.fmaxBw, 2, " ${i18n.t("unit.bw")}"),
        "fratio" to f1(dv.flightRatio, 2)
    )
}
