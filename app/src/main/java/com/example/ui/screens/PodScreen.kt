package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.analysis.MilestoneAnalyzer
import com.example.i18n.I18nManager
import com.example.ui.SururuUiState
import com.example.ui.charts.LiveRollingChart
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.SururuChartColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun PodScreen(
    state: SururuUiState,
    i18n: I18nManager,
    onReadInfo: () -> Unit,
    onSync: (Boolean) -> Unit,
    onSetClockOnly: () -> Unit,
    onCheckStatus: () -> Unit,
    onTestLed: (Boolean, Boolean) -> Unit,
    onToggleLive: () -> Unit,
    onToggleLiveRecord: (Boolean) -> Unit,
    onOpenScanner: () -> Unit,
    onCopyLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val enabled = !state.isBusy

    val clockText = remember(state.podClockUtcSec, state.clockRead, i18n.currentCode) {
        when {
            !state.clockRead -> "—"
            state.podClockUtcSec == null -> i18n.t("pod.unavailable")
            else -> {
                val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                i18n.t("pod.clock_value", mapOf("time" to sdf.format(Date(state.podClockUtcSec * 1000L))))
            }
        }
    }

    val versionText = remember(state.firmwareVersion, i18n.currentCode) {
        val v = state.firmwareVersion ?: return@remember "—"
        val plat = v.platform?.let {
            i18n.t("pod.platform", mapOf("hex" to "%02x".format(it)))
        } ?: ""
        i18n.t("pod.version_detail", mapOf("version" to v.short, "platform" to plat, "full" to v.full))
    }

    val batSub = remember(state.battery, state.batteryLowWarn, state.prefs.bateriaMinima, i18n.currentCode) {
        val bat = state.battery
        if (bat == null) {
            i18n.t("pod.battery_unread")
        } else {
            val low = state.batteryLowWarn && bat < state.prefs.bateriaMinima
            "$bat%" + if (low) i18n.t("pod.battery_low") else ""
        }
    }

    val cardWidth = Modifier
        .widthIn(max = 1040.dp)
        .fillMaxWidth()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(modifier = cardWidth, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(i18n.t("page.pod"), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = i18n.t("pod.intro"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            }
        }

        // State card
        item {
            ElevatedCard(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.elevatedCardColors(containerColor = cs.surfaceContainerLow),
                modifier = cardWidth
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            color = cs.primaryContainer,
                            shape = CircleShape,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Bluetooth, contentDescription = null, tint = cs.onPrimaryContainer, modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(i18n.t("pod.state_title"), style = MaterialTheme.typography.titleMedium)
                    }

                    // Battery row
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.BatteryStd, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                Text(i18n.t("pod.battery"), style = MaterialTheme.typography.labelLarge)
                            }
                            Text(batSub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        LinearProgressIndicator(
                            progress = { ((state.battery ?: 0) / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
                        )
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))

                    PodInfoRow(icon = Icons.Rounded.Memory, title = i18n.t("pod.firmware"), value = versionText)
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                    PodInfoRow(icon = Icons.Rounded.Schedule, title = i18n.t("pod.clock"), value = clockText)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(i18n.t("pod.read_title"), style = MaterialTheme.typography.titleSmall)
                            Text(i18n.t("pod.read_sub"), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        FilledTonalButton(
                            onClick = onReadInfo,
                            enabled = enabled,
                            modifier = Modifier.testTag("pod_read_info_btn")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(i18n.t("pod.read_btn"))
                        }
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(i18n.t("pod.scan_row_title"), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = state.prefs.address.ifBlank { i18n.t("pod.scan_auto") },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenScanner,
                            enabled = enabled,
                            modifier = Modifier.testTag("pod_scan_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(i18n.t("pod.scan_btn"))
                        }
                    }
                }
            }
        }

        // Sync group
        item {
            ElevatedCard(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.elevatedCardColors(containerColor = cs.surfaceContainerLow),
                modifier = cardWidth
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(i18n.t("pod.sync_title"), style = MaterialTheme.typography.titleMedium)

                    PodActionRow(
                        title = i18n.t("pod.download_title"),
                        subtitle = i18n.t("pod.download_sub")
                    ) {
                        Button(
                            onClick = { onSync(false) },
                            enabled = enabled,
                            modifier = Modifier.testTag("pod_download_btn")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(i18n.t("pod.download_btn"))
                        }
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))

                    PodActionRow(
                        title = i18n.t("pod.dl_clock_title"),
                        subtitle = i18n.t("pod.dl_clock_sub")
                    ) {
                        FilledTonalButton(
                            onClick = { onSync(true) },
                            enabled = enabled,
                            modifier = Modifier.testTag("pod_dl_clock_btn")
                        ) {
                            Text(i18n.t("pod.dl_clock_btn"))
                        }
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))

                    PodActionRow(
                        title = i18n.t("pod.clock_only_title"),
                        subtitle = i18n.t("pod.clock_only_sub")
                    ) {
                        OutlinedButton(
                            onClick = onSetClockOnly,
                            enabled = enabled,
                            modifier = Modifier.testTag("pod_clock_only_btn")
                        ) {
                            Text(i18n.t("pod.clock_only_btn"))
                        }
                    }
                }
            }
        }

        // LEDs group
        item {
            ElevatedCard(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.elevatedCardColors(containerColor = cs.surfaceContainerLow),
                modifier = cardWidth
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(i18n.t("led.title"), style = MaterialTheme.typography.titleMedium)
                    Text(i18n.t("led.desc"), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)

                    PodActionRow(
                        title = i18n.t("led.show_title"),
                        subtitle = i18n.t("led.show_sub")
                    ) {
                        Button(
                            onClick = onCheckStatus,
                            enabled = enabled,
                            modifier = Modifier.testTag("pod_led_check_btn")
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(i18n.t("led.show_btn"))
                        }
                    }

                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(i18n.t("led.test_title"), style = MaterialTheme.typography.titleSmall)
                        Text(i18n.t("led.test_sub"), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { onTestLed(true, false) },
                                enabled = enabled,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f).testTag("led_green_btn")
                            ) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(SururuChartColors.PodGreenLed))
                                Spacer(Modifier.width(6.dp))
                                Text(i18n.t("led.btn_green"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { onTestLed(false, true) },
                                enabled = enabled,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f).testTag("led_red_btn")
                            ) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(SururuChartColors.PodRedLed))
                                Spacer(Modifier.width(6.dp))
                                Text(i18n.t("led.btn_red"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { onTestLed(true, true) },
                                enabled = enabled,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f).testTag("led_both_btn")
                            ) {
                                Text(i18n.t("led.btn_both"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // Live Monitor
        item {
            ElevatedCard(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.elevatedCardColors(containerColor = cs.surfaceContainerLow),
                modifier = cardWidth
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(i18n.t("live.title"), style = MaterialTheme.typography.titleMedium)
                            Text(i18n.t("live.desc"), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        Button(
                            onClick = onToggleLive,
                            enabled = enabled || state.liveRunning,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.liveRunning) cs.error else cs.primary,
                                contentColor = if (state.liveRunning) cs.onError else cs.onPrimary
                            ),
                            modifier = Modifier.testTag("live_toggle_btn")
                        ) {
                            Icon(
                                imageVector = if (state.liveRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(i18n.t(if (state.liveRunning) "live.stop" else "live.start"))
                        }
                    }

                    val recActiveNow = state.liveRunning && state.liveRecordEnabled
                    Surface(
                        color = if (recActiveNow) cs.errorContainer.copy(alpha = 0.45f) else cs.surface,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(
                            1.dp,
                            if (recActiveNow) cs.error.copy(alpha = 0.55f) else cs.outlineVariant.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { onToggleLiveRecord(!state.liveRecordEnabled) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f).padding(end = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FiberManualRecord,
                                    contentDescription = null,
                                    tint = if (state.liveRecordEnabled) SururuChartColors.PodRedLed else cs.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = i18n.t("live.record_toggle"),
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    val subText = if (recActiveNow) {
                                        i18n.t(
                                            "live.recording_status",
                                            mapOf(
                                                "dur" to MilestoneAnalyzer.fmtDur(state.liveRecordElapsedSec.toDouble()),
                                                "km" to i18n.fmtNum(state.liveRecordDistM / 1000.0, 2),
                                                "n" to state.liveRecordCount
                                            )
                                        )
                                    } else {
                                        i18n.t("live.record_desc")
                                    }
                                    Text(
                                        text = subText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (recActiveNow) cs.error else cs.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = state.liveRecordEnabled,
                                onCheckedChange = onToggleLiveRecord,
                                thumbContent = if (state.liveRecordEnabled) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize)
                                        )
                                    }
                                } else null,
                                modifier = Modifier.testTag("live_record_switch")
                            )
                        }
                    }

                    val liveCards = listOf(
                        "cad" to (state.liveCadence?.toString() ?: "—"),
                        "pace" to (state.livePaceMinKm?.let { MilestoneAnalyzer.fmtPace(it * 60.0) } ?: "—"),
                        "stance" to (state.liveStanceMs?.toString() ?: "—"),
                        "foot" to (state.liveFoot?.let { i18n.footLabel(it, "?") } ?: "—"),
                        "impact" to (state.liveImpact?.let { i18n.levelLabel(it, "?") } ?: "—"),
                        "leg" to (state.liveLeg?.let { i18n.levelLabel(it, "?") } ?: "—")
                    )

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val liveCols = if (maxWidth >= 720.dp) 6 else 3
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            liveCards.chunked(liveCols).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { (k, valStr) ->
                                        Surface(
                                            color = cs.surface,
                                            shape = MaterialTheme.shapes.medium,
                                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Text(
                                                    text = valStr,
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontWeight = FontWeight.ExtraBold,
                                                        fontFeatureSettings = "tnum"
                                                    ),
                                                    color = cs.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = i18n.t("live.$k"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = cs.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LiveRollingChart(samples = state.liveHistory, i18n = i18n)
                }
            }
        }

        // Log Console
        item {
            ElevatedCard(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.elevatedCardColors(containerColor = cs.surfaceContainerLow),
                modifier = cardWidth
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(i18n.t("log.title"), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = onCopyLog, modifier = Modifier.testTag("copy_log_btn")) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(i18n.t("log.copy"))
                        }
                    }

                    Surface(
                        color = cs.surfaceContainerLowest,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth().height(210.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = state.logLines.joinToString("\n").ifEmpty { "—" },
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                color = cs.onSurface
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun PodInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(0.45f)
        ) {
            Icon(icon, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Text(title, style = MaterialTheme.typography.labelLarge)
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
            modifier = Modifier.weight(0.55f)
        )
    }
}

@Composable
private fun PodActionRow(
    title: String,
    subtitle: String,
    button: @Composable () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        button()
    }
}
