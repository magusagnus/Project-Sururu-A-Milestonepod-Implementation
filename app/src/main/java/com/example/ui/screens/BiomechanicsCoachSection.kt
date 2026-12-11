package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.analysis.ActivityData
import com.example.analysis.BiomechanicsCoachEngine
import com.example.analysis.BiomechanicsReport
import com.example.analysis.CoachInsight
import com.example.analysis.CoachPillar
import com.example.analysis.InsightSeverity
import com.example.data.SururuPrefs
import com.example.i18n.I18nManager

@Composable
fun BiomechanicsCoachSection(
    activity: ActivityData,
    allActivities: List<ActivityData>,
    prefs: SururuPrefs,
    i18n: I18nManager,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val report: BiomechanicsReport = remember(activity, allActivities.size, prefs.peso, prefs.altura, i18n.currentCode) {
        BiomechanicsCoachEngine.analyze(
            activity = activity,
            allActivities = allActivities,
            prefs = prefs,
            languageCode = i18n.currentCode,
            translator = { k, a -> i18n.t(k, a) }
        )
    }

    var filterIdx by remember { mutableIntStateOf(0) } // 0 = All, 1 = Alerts/Cautions, 2 = Strengths/Tips
    var showBibliography by remember { mutableStateOf(false) }

    val alertsCount = remember(report) {
        report.insights.count { it.severity == InsightSeverity.ALERT || it.severity == InsightSeverity.CAUTION }
    }
    val strengthsCount = remember(report) {
        report.insights.count { it.severity == InsightSeverity.OPTIMAL || it.severity == InsightSeverity.TIP }
    }
    val visibleInsights = remember(report, filterIdx) {
        when (filterIdx) {
            1 -> report.insights.filter { it.severity == InsightSeverity.ALERT || it.severity == InsightSeverity.CAUTION }
            2 -> report.insights.filter { it.severity == InsightSeverity.OPTIMAL || it.severity == InsightSeverity.TIP }
            else -> report.insights
        }
    }

    val scoreColor = when {
        report.overallScore >= 82 -> cs.primary
        report.overallScore >= 64 -> cs.tertiary
        else -> cs.error
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Section Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    color = cs.secondaryContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Science,
                            contentDescription = null,
                            tint = cs.onSecondaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = i18n.t("coach.offline_badge"),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = cs.onSecondaryContainer
                        )
                    }
                }
                Text(
                    text = i18n.t("coach.heading"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        }

        // Score & 4-Pillar Overview Card
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(containerColor = cs.surfaceContainerLow),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("coach_overview_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = scoreColor.copy(alpha = 0.14f),
                        shape = CircleShape,
                        border = BorderStroke(2.dp, scoreColor),
                        modifier = Modifier.size(66.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${report.overallScore}",
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                                color = scoreColor
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = i18n.t("coach.score_label"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        report.pillars.chunked(2).forEach { rowPillars ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowPillars.forEach { p ->
                                    val pLabel = when (p.pillar) {
                                        CoachPillar.IMPACT -> i18n.t("coach.pillar_impact")
                                        CoachPillar.CADENCE -> i18n.t("coach.pillar_cadence")
                                        CoachPillar.ECONOMY -> i18n.t("coach.pillar_economy")
                                        CoachPillar.FATIGUE -> i18n.t("coach.pillar_fatigue")
                                    }
                                    val barColor = when {
                                        p.score >= 80 -> cs.primary
                                        p.score >= 62 -> cs.tertiary
                                        else -> cs.error
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = pLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${p.score}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = barColor
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { p.score / 100f },
                                            color = barColor,
                                            trackColor = cs.surfaceContainerHighest,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { showBibliography = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("coach_bibliography_btn")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(i18n.t("coach.references_btn"))
                }
            }
        }

        // Filter row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filterIdx == 0,
                onClick = { filterIdx = 0 },
                label = { Text("${i18n.t("coach.filter_all")} (${report.insights.size})") }
            )
            FilterChip(
                selected = filterIdx == 1,
                onClick = { filterIdx = 1 },
                label = { Text("${i18n.t("coach.filter_alerts")} ($alertsCount)") }
            )
            FilterChip(
                selected = filterIdx == 2,
                onClick = { filterIdx = 2 },
                label = { Text("${i18n.t("coach.filter_optimal")} ($strengthsCount)") }
            )
        }

        // Insight Cards (2-column grid on tablets & DeX >= 860dp)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val twoCols = maxWidth >= 860.dp
            if (twoCols) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    visibleInsights.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            pair.forEach { insight ->
                                CoachInsightCard(
                                    insight = insight,
                                    i18n = i18n,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    visibleInsights.forEach { insight ->
                        CoachInsightCard(insight = insight, i18n = i18n)
                    }
                }
            }
        }
    }

    if (showBibliography) {
        ScientificLibraryDialog(
            i18n = i18n,
            onDismiss = { showBibliography = false }
        )
    }
}

@Composable
private fun CoachInsightCard(
    insight: CoachInsight,
    i18n: I18nManager,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var expanded by remember(insight.id) { mutableStateOf(false) }

    val (containerColor, accentColor, icon) = when (insight.severity) {
        InsightSeverity.ALERT -> Triple(cs.errorContainer.copy(alpha = 0.55f), cs.error, Icons.Rounded.WarningAmber)
        InsightSeverity.CAUTION -> Triple(cs.tertiaryContainer.copy(alpha = 0.55f), cs.tertiary, Icons.Rounded.Info)
        InsightSeverity.OPTIMAL -> Triple(cs.primaryContainer.copy(alpha = 0.48f), cs.primary, Icons.Rounded.CheckCircle)
        InsightSeverity.TIP -> Triple(cs.surfaceContainerLow, cs.secondary, Icons.Rounded.AutoAwesome)
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable { expanded = !expanded }
            .testTag("coach_card_${insight.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = insight.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface
                    )
                }
                Surface(
                    color = cs.surface.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = insight.metricBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = insight.finding,
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurface
            )

            // Actionable recommendation box
            Surface(
                color = cs.surface.copy(alpha = 0.72f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = i18n.t("coach.how_to_improve"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = accentColor
                    )
                    Text(
                        text = insight.recommendation,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurface
                    )
                }
            }

            // Expand toggle for science rationale & references
            val chevronDeg by animateFloatAsState(if (expanded) 180f else 0f, label = "coach_chevron")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${i18n.t("coach.science_basis")} (${insight.citations.size})",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurfaceVariant
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronDeg)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = accentColor.copy(alpha = 0.2f))
                    Text(
                        text = insight.mechanism,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    insight.citations.forEach { ref ->
                        Surface(
                            color = cs.surface.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${ref.authors} (${ref.year})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = cs.onSurface
                                )
                                Text(
                                    text = "${ref.title}. ${ref.publication}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScientificLibraryDialog(
    i18n: I18nManager,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = cs.surfaceContainerHigh,
        title = { Text(i18n.t("coach.references_title")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = i18n.t("coach.references_subtitle"),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
                BiomechanicsCoachEngine.SCIENTIFIC_LIBRARY.forEach { ref ->
                    Surface(
                        color = cs.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "${ref.authors} (${ref.year})",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = cs.primary
                            )
                            Text(
                                text = ref.title,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = cs.onSurface
                            )
                            Text(
                                text = ref.publication,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = i18n.t("coach.ref.${ref.id}"),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("OK")
            }
        }
    )
}
