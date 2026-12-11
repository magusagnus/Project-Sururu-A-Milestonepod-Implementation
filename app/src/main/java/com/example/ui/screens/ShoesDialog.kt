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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.analysis.ActivityData
import com.example.data.ShoeItem
import com.example.data.SururuPrefs
import com.example.i18n.I18nManager
import java.util.UUID

data class ShoeUsageStats(
    val shoe: ShoeItem,
    val linkedKm: Double,
    val totalKm: Double,
    val runCount: Int,
    val avgHighImpactPct: Double?,
    val avgKvert: Double?
)

fun computeShoeUsageStats(
    shoe: ShoeItem,
    acts: List<ActivityData>,
    prefs: SururuPrefs
): ShoeUsageStats {
    val matching = acts.filter { a ->
        val explicit = prefs.activityShoes[a.nome]
        val resolved = explicit ?: prefs.defaultShoeId.takeIf { it.isNotBlank() }
        resolved == shoe.id
    }
    val linkedKm = matching.sumOf { it.distanciaM / 1000.0 }
    val impVals = matching.mapNotNull { it.impacto["high"] }
    val kvVals = matching.mapNotNull { it.derivadas.kvert }
    return ShoeUsageStats(
        shoe = shoe,
        linkedKm = linkedKm,
        totalKm = shoe.initialKm + linkedKm,
        runCount = matching.size,
        avgHighImpactPct = impVals.takeIf { it.isNotEmpty() }?.average(),
        avgKvert = kvVals.takeIf { it.isNotEmpty() }?.average()
    )
}

@Composable
fun ShoesDialog(
    prefs: SururuPrefs,
    allActivities: List<ActivityData>,
    i18n: I18nManager,
    onSaveShoe: (ShoeItem, Boolean) -> Unit,
    onToggleRetire: (String) -> Unit,
    onSetDefault: (String) -> Unit,
    onDeleteShoe: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var editingShoe by remember { mutableStateOf<ShoeItem?>(null) }
    var creatingNew by remember { mutableStateOf(false) }

    val statsList = remember(prefs.shoes, prefs.defaultShoeId, prefs.activityShoes, allActivities) {
        prefs.shoes.map { computeShoeUsageStats(it, allActivities, prefs) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = cs.surfaceContainerHigh,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.DirectionsRun, contentDescription = null, tint = cs.primary)
                Text(i18n.t("shoes.title"))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = i18n.t("shoes.subtitle"),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )

                Button(
                    onClick = {
                        editingShoe = null
                        creatingNew = true
                    },
                    modifier = Modifier.fillMaxWidth().testTag("shoes_add_btn")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(i18n.t("shoes.add_btn"))
                }

                if (statsList.isEmpty()) {
                    Surface(
                        color = cs.surfaceContainerLow,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = i18n.t("shoes.empty"),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                    ) {
                        items(statsList, key = { it.shoe.id }) { st ->
                            val shoe = st.shoe
                            val isDefault = prefs.defaultShoeId == shoe.id
                            val ratio = (st.totalKm / shoe.maxKm.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1.2f)
                            val barColor = when {
                                shoe.retired -> cs.onSurfaceVariant
                                ratio >= 0.95f -> cs.error
                                ratio >= 0.75f -> cs.tertiary
                                else -> cs.primary
                            }
                            Surface(
                                color = if (shoe.retired) cs.surfaceContainerLowest else cs.surfaceContainerLow,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isDefault) cs.primary.copy(alpha = 0.55f) else cs.outlineVariant.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("shoe_card_${shoe.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = shoe.name,
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (isDefault) {
                                                    Surface(color = cs.primaryContainer, shape = RoundedCornerShape(50)) {
                                                        Text(
                                                            text = i18n.t("shoes.default_badge"),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = cs.onPrimaryContainer,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                if (shoe.retired) {
                                                    Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(50)) {
                                                        Text(
                                                            text = i18n.t("shoes.retired_badge"),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = cs.onSurfaceVariant,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            if (shoe.brand.isNotBlank()) {
                                                Text(
                                                    text = shoe.brand,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = cs.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Row {
                                            IconButton(
                                                onClick = { onSetDefault(if (isDefault) "" else shoe.id) },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isDefault) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                                    contentDescription = i18n.t("shoes.set_default"),
                                                    tint = if (isDefault) cs.primary else cs.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    editingShoe = shoe
                                                    creatingNew = true
                                                },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Edit,
                                                    contentDescription = i18n.t("shoes.edit"),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onToggleRetire(shoe.id) },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (shoe.retired) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                                    contentDescription = i18n.t("shoes.retire"),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeleteShoe(shoe.id) },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = i18n.t("shoes.delete"),
                                                    tint = cs.error,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${i18n.fmtNum(st.totalKm, 1)} / ${i18n.fmtNum(shoe.maxKm, 0)} km",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = barColor
                                        )
                                        val rem = (shoe.maxKm - st.totalKm).coerceAtLeast(0.0)
                                        Text(
                                            text = i18n.t("shoes.remaining_km", mapOf("km" to i18n.fmtNum(rem, 0))),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { ratio.coerceIn(0f, 1f) },
                                        color = barColor,
                                        trackColor = cs.surfaceContainerHighest,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )

                                    val wearSummary = buildList {
                                        add(i18n.t("shoes.runs_count", mapOf("n" to st.runCount)))
                                        st.avgHighImpactPct?.let {
                                            add(i18n.t("shoes.avg_impact", mapOf("pct" to i18n.fmtNum(it, 0))))
                                        }
                                        st.avgKvert?.let {
                                            add("Kvert ${i18n.fmtNum(it, 1)} kN/m")
                                        }
                                    }.joinToString(" · ")
                                    Text(
                                        text = wearSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    )

    if (creatingNew) {
        ShoeEditorDialog(
            initial = editingShoe,
            isDefault = editingShoe?.id == prefs.defaultShoeId && editingShoe != null,
            i18n = i18n,
            onDismiss = { creatingNew = false },
            onSave = { item, makeDefault ->
                creatingNew = false
                onSaveShoe(item, makeDefault)
            }
        )
    }
}

@Composable
private fun ShoeEditorDialog(
    initial: ShoeItem?,
    isDefault: Boolean,
    i18n: I18nManager,
    onDismiss: () -> Unit,
    onSave: (ShoeItem, Boolean) -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var brand by remember(initial) { mutableStateOf(initial?.brand ?: "") }
    var initialKm by remember(initial) { mutableStateOf(initial?.initialKm?.toString() ?: "0") }
    var maxKm by remember(initial) { mutableStateOf(initial?.maxKm?.toString() ?: "600") }
    var makeDefault by remember(initial, isDefault) { mutableStateOf(isDefault) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(i18n.t(if (initial == null) "shoes.add_btn" else "shoes.edit")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    label = { Text(i18n.t("shoes.field_name"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("shoe_name_input")
                )
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    label = { Text(i18n.t("shoes.field_brand"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("shoe_brand_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = initialKm,
                        onValueChange = { initialKm = it },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        label = { Text(i18n.t("shoes.field_initial_km"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxKm,
                        onValueChange = { maxKm = it },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        label = { Text(i18n.t("shoes.field_max_km"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { makeDefault = !makeDefault }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(i18n.t("shoes.set_default"), style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = makeDefault,
                        onCheckedChange = { makeDefault = it },
                        thumbContent = if (makeDefault) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        } else null
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim()
                    if (cleanName.isNotEmpty()) {
                        val item = ShoeItem(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            name = cleanName,
                            brand = brand.trim(),
                            initialKm = initialKm.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                            maxKm = maxKm.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 } ?: 600.0,
                            retired = initial?.retired ?: false
                        )
                        onSave(item, makeDefault)
                    }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("shoe_save_btn")
            ) {
                Text(i18n.t("adjust.apply"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(i18n.t("busy.cancel")) }
        }
    )
}

@Composable
fun AssignShoeDialog(
    activity: ActivityData,
    prefs: SururuPrefs,
    i18n: I18nManager,
    onAssign: (String?) -> Unit,
    onOpenShoesManager: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val explicitId = prefs.activityShoes[activity.nome]

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = cs.surfaceContainerHigh,
        title = { Text(i18n.t("shoes.assign_title")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = i18n.fmtDatetime(activity.inicioLocalSec),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
                Surface(
                    color = if (explicitId == null) cs.primaryContainer else cs.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable { onAssign(null) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(i18n.t("shoes.use_default"), style = MaterialTheme.typography.bodyMedium)
                        if (explicitId == null) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = cs.primary)
                        }
                    }
                }
                prefs.shoes.forEach { shoe ->
                    val selected = explicitId == shoe.id
                    Surface(
                        color = if (selected) cs.primaryContainer else cs.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onAssign(shoe.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(shoe.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                                if (shoe.brand.isNotBlank()) {
                                    Text(shoe.brand, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                }
                            }
                            if (selected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = cs.primary)
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenShoesManager()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(i18n.t("shoes.manage_btn"))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    )
}
