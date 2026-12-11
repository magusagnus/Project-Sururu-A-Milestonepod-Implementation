package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.analysis.ActivityData
import com.example.analysis.MilestoneAnalyzer
import com.example.data.SururuPrefs
import com.example.i18n.I18nManager
import com.example.ui.AppIconManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToLong

@Composable
fun DropdownSelector(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedText = options.getOrElse(selectedIndex) { "" }

    Box(modifier = modifier) {
        OutlinedTextField(
            value = selectedText,
            onValueChange = {},
            readOnly = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            label = {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { expanded = true }
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = MaterialTheme.shapes.medium,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            options.forEachIndexed { idx, opt ->
                DropdownMenuItem(
                    text = { Text(opt) },
                    onClick = {
                        expanded = false
                        onSelected(idx)
                    }
                )
            }
        }
    }
}

@Composable
fun ActivitySidebarPane(
    acts: List<ActivityData>,
    selectedActivity: ActivityData?,
    filterIdx: Int,
    onFilterChange: (Int) -> Unit,
    onSelect: (ActivityData) -> Unit,
    i18n: I18nManager,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val visibleActs = remember(acts, filterIdx) {
        acts.asReversed().filter { a ->
            filterIdx == 0 || (filterIdx == 1 && a.tipo == "corrida") || (filterIdx == 2 && a.tipo != "corrida")
        }
    }

    Column(
        modifier = modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = i18n.t("sidebar.count", mapOf("n" to acts.size)),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
        )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf(
                i18n.t("sidebar.filter_all"),
                i18n.t("sidebar.filter_runs"),
                i18n.t("sidebar.filter_walks")
            ).forEachIndexed { idx, lbl ->
                SegmentedButton(
                    selected = filterIdx == idx,
                    onClick = { onFilterChange(idx) },
                    shape = SegmentedButtonDefaults.itemShape(idx, 3),
                    modifier = Modifier.testTag("sidebar_filter_$idx")
                ) {
                    Text(lbl, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(visibleActs, key = { it.n }) { a ->
                val isSel = selectedActivity?.n == a.n
                Surface(
                    color = if (isSel) cs.primaryContainer else cs.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    border = if (isSel) BorderStroke(1.5.dp, cs.primary) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(a) }
                        .testTag("activity_item_${a.n}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = i18n.fmtDatetime(a.inicioLocalSec),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isSel) cs.onPrimaryContainer else cs.onSurface
                            )
                            Text(
                                text = "${i18n.fmtNum(a.distanciaM / 1000.0, 2)} km · " +
                                    "${MilestoneAnalyzer.fmtDur(a.totalS)} · " +
                                    "${MilestoneAnalyzer.fmtPace(a.ritmoMedio)}/km",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isSel) cs.onPrimaryContainer.copy(alpha = 0.85f) else cs.onSurfaceVariant
                            )
                        }
                        Text(
                            text = i18n.kindLabel(a.tipo) + if (a.ajustada) "*" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSel) cs.primary else cs.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PreferencesDialog(
    prefs: SururuPrefs,
    availableLanguages: List<Pair<String, String>>,
    detectedLanguageName: String,
    i18n: I18nManager,
    onDismiss: () -> Unit,
    onSave: (SururuPrefs) -> Unit
) {
    var peso by remember { mutableStateOf(prefs.peso.toString()) }
    var altura by remember { mutableStateOf(prefs.altura.toString()) }
    var fuso by remember { mutableStateOf(prefs.fuso.toString()) }
    var pausa by remember { mutableStateOf(prefs.pausa.toString()) }
    var minDist by remember { mutableStateOf(prefs.minDist.toString()) }
    var address by remember { mutableStateOf(prefs.address) }
    var batMin by remember { mutableStateOf(prefs.bateriaMinima.toInt().toString()) }
    var ledSec by remember { mutableStateOf(prefs.ledSegundos.toString()) }
    var tema by remember { mutableStateOf(prefs.tema) }
    var coresDinamicas by remember { mutableStateOf(prefs.coresDinamicas) }
    var icone by remember { mutableStateOf(AppIconManager.normalize(prefs.icone)) }
    var idioma by remember { mutableStateOf(prefs.idioma) }

    val themeCodes = listOf("auto", "claro", "escuro")
    val themeLabels = listOf(i18n.t("prefs.theme_auto"), i18n.t("prefs.theme_light"), i18n.t("prefs.theme_dark"))

    val langCodes = listOf(I18nManager.AUTO) + availableLanguages.map { it.first }
    val langLabels = listOf(
        i18n.t("prefs.language_auto", mapOf("name" to detectedLanguageName))
    ) + availableLanguages.map { it.second }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(i18n.t("prefs.title")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(i18n.t("prefs.profile"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = peso,
                        onValueChange = { peso = it },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        label = { Text(i18n.t("prefs.weight"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = altura,
                        onValueChange = { altura = it },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        label = { Text(i18n.t("prefs.height"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fuso,
                        onValueChange = { fuso = it },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        label = { Text(i18n.t("prefs.timezone"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = pausa,
                        onValueChange = { pausa = it },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        label = { Text(i18n.t("prefs.pause"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = minDist,
                    onValueChange = { minDist = it },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    label = { Text(i18n.t("prefs.min_dist"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(4.dp))
                Text(i18n.t("prefs.pod"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    label = {
                        Text(
                            text = i18n.t("prefs.address"),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    placeholder = {
                        Text(
                            text = "AA:BB:CC:DD:EE:FF",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = batMin,
                        onValueChange = { batMin = it },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        label = { Text(i18n.t("prefs.battery_min"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = ledSec,
                        onValueChange = { ledSec = it },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        label = { Text(i18n.t("prefs.led_seconds"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(4.dp))
                Text(i18n.t("prefs.appearance"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                DropdownSelector(
                    label = i18n.t("prefs.theme"),
                    options = themeLabels,
                    selectedIndex = themeCodes.indexOf(tema).coerceAtLeast(0),
                    onSelected = { idx -> tema = themeCodes[idx] },
                    modifier = Modifier.fillMaxWidth()
                )
                val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = supportsDynamic) { coresDinamicas = !coresDinamicas }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = i18n.t("prefs.dynamic_color"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = i18n.t(
                                    if (supportsDynamic) "prefs.dynamic_color_desc" else "prefs.dynamic_color_unsupported"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = coresDinamicas && supportsDynamic,
                            onCheckedChange = { if (supportsDynamic) coresDinamicas = it },
                            enabled = supportsDynamic,
                            thumbContent = if (coresDinamicas && supportsDynamic) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            } else null,
                            modifier = Modifier.testTag("prefs_dynamic_color_switch")
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = i18n.t("prefs.icon"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val adaptiveSelected = icone == AppIconManager.ICON_ADAPTIVE
                        val classicSelected = icone == AppIconManager.ICON_CLASSIC
                        Surface(
                            color = if (adaptiveSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = if (adaptiveSelected) 2.dp else 1.dp,
                                color = if (adaptiveSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { icone = AppIconManager.ICON_ADAPTIVE }
                                .testTag("prefs_icon_adaptive")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(R.drawable.ic_launcher_monochrome),
                                        contentDescription = i18n.t("prefs.icon_adaptive"),
                                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onPrimaryContainer),
                                        modifier = Modifier.size(64.dp)
                                    )
                                }
                                Text(
                                    text = i18n.t("prefs.icon_adaptive"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (adaptiveSelected) FontWeight.Bold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            color = if (classicSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = if (classicSelected) 2.dp else 1.dp,
                                color = if (classicSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { icone = AppIconManager.ICON_CLASSIC }
                                .testTag("prefs_icon_classic")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(R.drawable.ic_sururu_foreground_1796774099811),
                                        contentDescription = i18n.t("prefs.icon_classic"),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Text(
                                    text = i18n.t("prefs.icon_classic"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (classicSelected) FontWeight.Bold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Text(
                        text = i18n.t("prefs.icon_tip"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownSelector(
                    label = i18n.t("prefs.language"),
                    options = langLabels,
                    selectedIndex = langCodes.indexOf(idioma).coerceAtLeast(0),
                    onSelected = { idx -> idioma = langCodes[idx] },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updated = prefs.copy(
                        peso = peso.replace(',', '.').toDoubleOrNull()?.coerceIn(0.0, 250.0) ?: prefs.peso,
                        altura = altura.replace(',', '.').toDoubleOrNull()?.coerceIn(0.0, 250.0) ?: prefs.altura,
                        fuso = fuso.replace(',', '.').toDoubleOrNull()?.coerceIn(-12.0, 14.0) ?: prefs.fuso,
                        pausa = pausa.toIntOrNull()?.coerceIn(60, 3600) ?: prefs.pausa,
                        minDist = minDist.replace(',', '.').toDoubleOrNull()?.coerceIn(0.0, 2000.0) ?: prefs.minDist,
                        address = address.trim(),
                        bateriaMinima = batMin.toDoubleOrNull()?.coerceIn(5.0, 90.0) ?: prefs.bateriaMinima,
                        ledSegundos = ledSec.toIntOrNull()?.coerceIn(1, 60) ?: prefs.ledSegundos,
                        tema = tema,
                        coresDinamicas = coresDinamicas,
                        icone = icone,
                        idioma = idioma
                    )
                    onSave(updated)
                },
                modifier = Modifier.testTag("prefs_save_btn")
            ) {
                Text(i18n.t("adjust.apply"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(i18n.t("busy.cancel"))
            }
        }
    )
}

@Composable
fun AdjustActivityDialog(
    activity: ActivityData,
    i18n: I18nManager,
    onDismiss: () -> Unit,
    onApply: (String, String) -> Unit,
    onClearAll: () -> Unit
) {
    val sdf = remember {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }
    var startText by remember(activity) {
        mutableStateOf(sdf.format(Date(activity.inicioLocalSec * 1000L)))
    }
    var endText by remember(activity) {
        val endSec = activity.inicioLocalSec + (activity.totalS + 60.0).roundToLong()
        mutableStateOf(sdf.format(Date(endSec * 1000L)))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(i18n.t("adjust.title")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(i18n.t("adjust.desc"), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = startText,
                    onValueChange = { startText = it },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    label = { Text(i18n.t("adjust.start"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("adjust_start_input")
                )
                OutlinedTextField(
                    value = endText,
                    onValueChange = { endText = it },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    label = { Text(i18n.t("adjust.end"), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("adjust_end_input")
                )
                OutlinedButton(
                    onClick = onClearAll,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().testTag("adjust_clear_btn")
                ) {
                    Text(i18n.t("adjust.clear"))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(startText, endText) },
                modifier = Modifier.testTag("adjust_apply_btn")
            ) {
                Text(i18n.t("adjust.apply"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(i18n.t("busy.cancel"))
            }
        }
    )
}

@Composable
fun AboutDialog(
    i18n: I18nManager,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = cs.surfaceContainerHigh,
        title = {
            Text(
                text = "Sururu",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    color = cs.primaryContainer,
                    shape = CircleShape
                ) {
                    Text(
                        text = i18n.t("about.version"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = cs.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = i18n.t("about.comments"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("OK")
            }
        }
    )
}
