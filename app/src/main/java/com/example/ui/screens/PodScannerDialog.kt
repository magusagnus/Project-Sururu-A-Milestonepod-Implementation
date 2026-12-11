package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.i18n.I18nManager
import com.example.pod.ScannedPod
import com.example.ui.theme.JetBrainsMono

@Composable
fun PodScannerDialog(
    isScanning: Boolean,
    pods: List<ScannedPod>,
    includeAll: Boolean,
    scanError: String?,
    savedAddress: String,
    i18n: I18nManager,
    onToggleIncludeAll: (Boolean) -> Unit,
    onRescan: () -> Unit,
    onSelectPod: (ScannedPod) -> Unit,
    onClearSavedAddress: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = cs.surfaceContainerHigh,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, contentDescription = null, tint = cs.primary)
                Text(i18n.t("pod.scan_title"))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = i18n.t("pod.scan_hint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )

                if (savedAddress.isNotBlank()) {
                    Surface(
                        color = cs.secondaryContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = i18n.t("pod.scan_saved_mac"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSecondaryContainer
                                )
                                Text(
                                    text = savedAddress,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                    color = cs.onSecondaryContainer
                                )
                            }
                            IconButton(
                                onClick = onClearSavedAddress,
                                modifier = Modifier.testTag("scanner_clear_mac_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = i18n.t("pod.scan_clear_saved")
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = includeAll,
                        onClick = { onToggleIncludeAll(!includeAll) },
                        label = { Text(i18n.t("pod.scan_show_all")) },
                        modifier = Modifier.testTag("scanner_show_all_chip")
                    )
                    if (isScanning) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(
                                text = i18n.t("pod.scan_searching"),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary
                            )
                        }
                    } else {
                        TextButton(
                            onClick = onRescan,
                            modifier = Modifier.testTag("scanner_rescan_btn")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(i18n.t("pod.scan_rescan"))
                        }
                    }
                }

                if (!scanError.isNullOrBlank()) {
                    Text(
                        text = scanError,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.error
                    )
                }

                if (pods.isEmpty()) {
                    Surface(
                        color = cs.surfaceContainerLow,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isScanning) i18n.t("pod.scan_searching") else i18n.t("pod.scan_empty"),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                    ) {
                        items(pods, key = { it.address }) { pod ->
                            val isSaved = pod.address.equals(savedAddress.trim(), ignoreCase = true)
                            Surface(
                                color = when {
                                    isSaved -> cs.primaryContainer.copy(alpha = 0.7f)
                                    pod.isMilestoneMatch -> cs.secondaryContainer.copy(alpha = 0.45f)
                                    else -> cs.surfaceContainerLow
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSaved || pod.isMilestoneMatch) cs.primary.copy(alpha = 0.45f)
                                    else cs.outlineVariant.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { onSelectPod(pod) }
                                    .testTag("scanner_pod_${pod.address}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSaved) Icons.Rounded.CheckCircle else Icons.Rounded.Bluetooth,
                                        contentDescription = null,
                                        tint = if (pod.isMilestoneMatch || isSaved) cs.primary else cs.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = pod.name,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (pod.isMilestoneMatch) {
                                                Surface(
                                                    color = cs.primary.copy(alpha = 0.14f),
                                                    shape = RoundedCornerShape(50)
                                                ) {
                                                    Text(
                                                        text = i18n.t("pod.scan_match_badge"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = cs.primary,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = pod.address,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SignalCellularAlt,
                                            contentDescription = null,
                                            tint = when {
                                                pod.rssi >= -65 -> cs.primary
                                                pod.rssi >= -82 -> cs.tertiary
                                                else -> cs.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "${pod.rssi} dBm",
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
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("scanner_close_btn")
            ) {
                Text(i18n.t("busy.cancel"))
            }
        }
    )
}
