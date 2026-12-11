package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.analysis.ActivityData
import com.example.analysis.BiomechanicsCoachEngine
import com.example.analysis.CoachPillar
import com.example.analysis.MilestoneAnalyzer
import com.example.data.SururuPrefs
import com.example.i18n.I18nManager
import com.example.ui.charts.ChartCatalog
import com.example.ui.charts.OverlaidSeriesChart

private val COMPARE_METRIC_KEYS = listOf("pace", "cad", "stance", "step", "kvert", "osc", "fbw")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunComparisonDialog(
    primary: ActivityData,
    allActivities: List<ActivityData>,
    prefs: SururuPrefs,
    i18n: I18nManager,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val candidates = remember(primary, allActivities) {
        val others = allActivities.filter { it.n != primary.n }.asReversed()
        val sameType = others.filter { it.tipo == primary.tipo }
        val diffType = others.filter { it.tipo != primary.tipo }
        sameType + diffType
    }

    if (candidates.isEmpty()) return

    var selectedIdx by remember(primary, candidates) { mutableIntStateOf(0) }
    val secondary = candidates.getOrElse(selectedIdx) { candidates.first() }
    var metricIdx by remember { mutableIntStateOf(0) }
    val metricKey = COMPARE_METRIC_KEYS[metricIdx]

    val candLabels = remember(candidates, i18n.currentCode) {
        candidates.map { act ->
            "${i18n.fmtDatetime(act.inicioLocalSec)} · ${i18n.fmtNum(act.distanciaM / 1000.0, 2)} km"
        }
    }
    val metricLabels = remember(i18n.currentCode) {
        COMPARE_METRIC_KEYS.map { i18n.t("series.$it.label") }
    }

    val coachPrimary = remember(primary, allActivities.size, prefs, i18n.currentCode) {
        BiomechanicsCoachEngine.analyze(primary, allActivities, prefs, i18n.currentCode) { k, a -> i18n.t(k, a) }
    }
    val coachSecondary = remember(secondary, allActivities.size, prefs, i18n.currentCode) {
        BiomechanicsCoachEngine.analyze(secondary, allActivities, prefs, i18n.currentCode) { k, a -> i18n.t(k, a) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = cs.surface,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier
                .padding(12.dp)
                .widthIn(max = 980.dp)
                .fillMaxSize()
        ) {
            Scaffold(
                containerColor = cs.surface,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = cs.surfaceContainerLow,
                            titleContentColor = cs.onSurface
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("compare_close_btn")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = i18n.t("busy.cancel"))
                            }
                        },
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, tint = cs.primary)
                                Text(i18n.t("compare.title"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        },
                        actions = {
                            TextButton(onClick = onDismiss) { Text("OK") }
                        }
                    )
                }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = cs.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${i18n.t("compare.run_a")}: ${i18n.fmtDatetime(primary.inicioLocalSec)} (${i18n.fmtNum(primary.distanciaM / 1000.0, 2)} km)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = cs.onPrimaryContainer
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DropdownSelector(
                            label = i18n.t("compare.run_b"),
                            options = candLabels,
                            selectedIndex = selectedIdx,
                            onSelected = { selectedIdx = it },
                            modifier = Modifier.weight(1.4f).testTag("compare_secondary_dropdown")
                        )
                        DropdownSelector(
                            label = i18n.t("compare.metric"),
                            options = metricLabels,
                            selectedIndex = metricIdx,
                            onSelected = { metricIdx = it },
                            modifier = Modifier.weight(1f).testTag("compare_metric_dropdown")
                        )
                    }

                    val (xPct, pairSeries) = remember(primary, secondary, metricKey, i18n.currentCode) {
                        ChartCatalog.buildComparisonPair(primary, secondary, metricKey, i18n)
                    }
                    OverlaidSeriesChart(
                        x = xPct,
                        series = pairSeries,
                        xLabel = i18n.t("compare.progress_pct"),
                        normalizeRequested = false,
                        smoothWindow = 3,
                        band = null,
                        headerProvider = { xv, _ -> "${i18n.fmtNum(xv, 0)}%" },
                        i18n = i18n
                    )

                    // KPI Delta Comparison Card
                    Surface(
                        color = cs.surfaceContainerLow,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = i18n.t("compare.kpi_heading"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            CompareRowHeader(i18n)
                            HorizontalDivider()
                            CompareMetricRow(
                                label = i18n.t("stat.dist.label"),
                                valA = "${i18n.fmtNum(primary.distanciaM / 1000.0, 2)} km",
                                valB = "${i18n.fmtNum(secondary.distanciaM / 1000.0, 2)} km",
                                delta = formatSignedDelta((primary.distanciaM - secondary.distanciaM) / 1000.0, 2, " km", i18n)
                            )
                            val pA = primary.ritmoCorrendo ?: primary.ritmoMedio
                            val pB = secondary.ritmoCorrendo ?: secondary.ritmoMedio
                            CompareMetricRow(
                                label = i18n.t("stat.pace_run.label"),
                                valA = "${MilestoneAnalyzer.fmtPace(pA)}/km",
                                valB = "${MilestoneAnalyzer.fmtPace(pB)}/km",
                                delta = if (pA != null && pB != null) formatSignedDelta(pA - pB, 0, " s/km", i18n) else "—"
                            )
                            CompareMetricRow(
                                label = i18n.t("stat.cad.label"),
                                valA = primary.cadCorrida?.let { "${i18n.fmtNum(it, 0)} ${i18n.t("unit.spm")}" } ?: "—",
                                valB = secondary.cadCorrida?.let { "${i18n.fmtNum(it, 0)} ${i18n.t("unit.spm")}" } ?: "—",
                                delta = if (primary.cadCorrida != null && secondary.cadCorrida != null) {
                                    formatSignedDelta(primary.cadCorrida - secondary.cadCorrida, 0, " ${i18n.t("unit.spm")}", i18n)
                                } else "—"
                            )
                            CompareMetricRow(
                                label = i18n.t("stat.stance.label"),
                                valA = primary.contatoMs?.let { "${i18n.fmtNum(it, 0)} ms" } ?: "—",
                                valB = secondary.contatoMs?.let { "${i18n.fmtNum(it, 0)} ms" } ?: "—",
                                delta = if (primary.contatoMs != null && secondary.contatoMs != null) {
                                    formatSignedDelta(primary.contatoMs - secondary.contatoMs, 0, " ms", i18n)
                                } else "—"
                            )
                            CompareMetricRow(
                                label = i18n.t("stat.kvert.label"),
                                valA = primary.derivadas.kvert?.let { "${i18n.fmtNum(it, 1)} kN/m" } ?: "—",
                                valB = secondary.derivadas.kvert?.let { "${i18n.fmtNum(it, 1)} kN/m" } ?: "—",
                                delta = if (primary.derivadas.kvert != null && secondary.derivadas.kvert != null) {
                                    formatSignedDelta(primary.derivadas.kvert - secondary.derivadas.kvert, 1, " kN/m", i18n)
                                } else "—"
                            )
                            val hiA = primary.impacto["high"]
                            val hiB = secondary.impacto["high"]
                            CompareMetricRow(
                                label = i18n.t("history.imp.label"),
                                valA = hiA?.let { "${i18n.fmtNum(it, 0)}%" } ?: "—",
                                valB = hiB?.let { "${i18n.fmtNum(it, 0)}%" } ?: "—",
                                delta = if (hiA != null && hiB != null) formatSignedDelta(hiA - hiB, 0, "%", i18n) else "—"
                            )
                            CompareMetricRow(
                                label = i18n.t("coach.score_label"),
                                valA = "${coachPrimary.overallScore}/100",
                                valB = "${coachSecondary.overallScore}/100",
                                delta = formatSignedDelta((coachPrimary.overallScore - coachSecondary.overallScore).toDouble(), 0, " pts", i18n)
                            )
                        }
                    }

                    // Coach 4 Pillars Comparison Card
                    Surface(
                        color = cs.surfaceContainerLow,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = i18n.t("compare.pillars_heading"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            CoachPillar.entries.forEach { pillar ->
                                val sA = coachPrimary.pillars.firstOrNull { it.pillar == pillar }?.score ?: 0
                                val sB = coachSecondary.pillars.firstOrNull { it.pillar == pillar }?.score ?: 0
                                val key = when (pillar) {
                                    CoachPillar.IMPACT -> "coach.pillar_impact"
                                    CoachPillar.CADENCE -> "coach.pillar_cadence"
                                    CoachPillar.ECONOMY -> "coach.pillar_economy"
                                    CoachPillar.FATIGUE -> "coach.pillar_fatigue"
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(i18n.t(key), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                                        Text(
                                            text = "A: $sA  ·  B: $sB",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { sA / 100f },
                                        color = cs.primary,
                                        trackColor = cs.surfaceContainerHighest,
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                                    )
                                    LinearProgressIndicator(
                                        progress = { sB / 100f },
                                        color = cs.tertiary,
                                        trackColor = cs.surfaceContainerHighest,
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun CompareRowHeader(i18n: I18nManager) {
    val cs = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("", modifier = Modifier.weight(1.2f))
        Text(i18n.t("compare.run_a"), style = MaterialTheme.typography.labelSmall, color = cs.primary, modifier = Modifier.weight(1f))
        Text(i18n.t("compare.run_b"), style = MaterialTheme.typography.labelSmall, color = cs.tertiary, modifier = Modifier.weight(1f))
        Text("Δ (A−B)", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CompareMetricRow(
    label: String,
    valA: String,
    valB: String,
    delta: String
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.2f)
        )
        Text(valA, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
        Text(valB, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(delta, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
    }
}

private fun formatSignedDelta(diff: Double, decimals: Int, suffix: String, i18n: I18nManager): String {
    val sign = when {
        diff > 1e-6 -> "+"
        diff < -1e-6 -> "-"
        else -> ""
    }
    return "$sign${i18n.fmtNum(kotlin.math.abs(diff), decimals)}$suffix"
}
