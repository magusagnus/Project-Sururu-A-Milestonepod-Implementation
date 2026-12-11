package com.example.ui.charts

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.analysis.ActivityData
import com.example.analysis.KmSplit
import com.example.analysis.MilestoneAnalyzer
import com.example.i18n.I18nManager
import com.example.ui.LiveTelemetrySample
import com.example.ui.theme.SururuChartColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverlaidSeriesChart(
    x: DoubleArray,
    series: List<ChartSerie>,
    xLabel: String,
    normalizeRequested: Boolean,
    smoothWindow: Int,
    band: DoubleArray?,
    headerProvider: (Double, Int) -> String,
    xTickLabels: Pair<List<Int>, List<String>>? = null,
    i18n: I18nManager,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    if (x.isEmpty() || series.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(cs.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (x.isNotEmpty()) i18n.t("chart.pick_series") else i18n.t("chart.no_data"),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant
            )
        }
        return
    }

    val normalize = (series.size > 2 || normalizeRequested) && series.size > 1
    var zoom by remember(x.size, series.map { it.key }) { mutableFloatStateOf(1f) }
    var panFrac by remember(x.size, series.map { it.key }) { mutableFloatStateOf(0f) }
    var activeIdx by remember(x.size, series.map { it.key }) { mutableStateOf<Int?>(null) }

    val smoothedMap = remember(series, smoothWindow) {
        series.associate { s ->
            s.key to if (s.kind == SerieKind.CATEGORICAL) s.y else ChartCatalog.smoothArray(s.y, smoothWindow)
        }
    }

    val xMinFull = x.min()
    val xMaxFull = x.max()
    val fullSpan = max(1e-6, xMaxFull - xMinFull)
    val visSpan = fullSpan / zoom
    val maxPan = max(0.0, fullSpan - visSpan)
    val xVisStart = xMinFull + panFrac.coerceIn(0f, 1f) * maxPan
    val xVisEnd = xVisStart + visSpan

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cs.surfaceContainerLow)
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header: legend chips + zoom controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (band != null) {
                    val feet = ChartCatalog.feetLabels(i18n)
                    feet.forEachIndexed { idx, f ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(ChartCatalog.LEVEL_COLORS[idx].copy(alpha = 0.55f))
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = f,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
                series.forEach { s ->
                    val range = s.rangeText(i18n)
                    val upHint = if (s.invert && normalize) " ${i18n.t("chart.faster_up")}" else ""
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(s.color)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "${s.label} · $range$upHint",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurface
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalIconButton(
                    onClick = { zoom = (zoom * 1.6f).coerceAtMost(8f) },
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("chart_zoom_in")
                ) {
                    Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", modifier = Modifier.size(18.dp))
                }
                if (zoom > 1.05f) {
                    FilledTonalIconButton(
                        onClick = { zoom = (zoom / 1.6f).coerceAtLeast(1f); if (zoom <= 1.05f) panFrac = 0f },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("chart_zoom_out")
                    ) {
                        Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", modifier = Modifier.size(18.dp))
                    }
                    FilledTonalIconButton(
                        onClick = { zoom = 1f; panFrac = 0f },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("chart_zoom_reset")
                    ) {
                        Icon(Icons.Rounded.ZoomOutMap, contentDescription = "Reset zoom", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Chart canvas + touch scrub
        val fgArgb = cs.onSurface.toArgb()
        val mutedArgb = cs.onSurfaceVariant.toArgb()
        val gridColor = cs.outlineVariant.copy(alpha = 0.45f)
        val axisColor = cs.outline.copy(alpha = 0.8f)
        val panelBg = cs.surfaceContainerLowest

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .pointerInput(x, series) {
                    val leftPadPx = 110f
                    val rightPadPx = if (!normalize && series.size == 2) 110f else 28f
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange != 1f || panChange.x != 0f) {
                                    val newZoom = (zoom * zoomChange).coerceIn(1f, 8f)
                                    zoom = newZoom
                                    if (newZoom > 1.05f) {
                                        val plotW = max(1f, size.width - leftPadPx - rightPadPx)
                                        panFrac = (panFrac - panChange.x / plotW / newZoom).coerceIn(0f, 1f)
                                    } else {
                                        panFrac = 0f
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .pointerInput(x, series, xVisStart, xVisEnd, zoom) {
                    val leftPadPx = 110f
                    val rightPadPx = if (!normalize && series.size == 2) 110f else 28f
                    fun pickAtX(px: Float) {
                        val plotW = max(1f, size.width - leftPadPx - rightPadPx)
                        val frac = ((px - leftPadPx) / plotW).coerceIn(0f, 1f)
                        val targetX = xVisStart + frac * (xVisEnd - xVisStart)
                        var best = 0
                        var bestDist = Double.MAX_VALUE
                        for (i in x.indices) {
                            val d = abs(x[i] - targetX)
                            if (d < bestDist) {
                                bestDist = d
                                best = i
                            }
                        }
                        activeIdx = best
                    }
                    detectTapGestures(
                        onTap = { off -> pickAtX(off.x) },
                        onDoubleTap = {
                            if (zoom > 1.05f) {
                                zoom = 1f; panFrac = 0f
                            } else {
                                activeIdx = null
                            }
                        }
                    )
                }
                .pointerInput(x, series, xVisStart, xVisEnd, zoom) {
                    val leftPadPx = 110f
                    val rightPadPx = if (!normalize && series.size == 2) 110f else 28f
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val plotW = max(1f, size.width - leftPadPx - rightPadPx)
                            val frac = ((change.position.x - leftPadPx) / plotW).coerceIn(0f, 1f)
                            val targetX = xVisStart + frac * (xVisEnd - xVisStart)
                            var best = 0
                            var bestDist = Double.MAX_VALUE
                            for (i in x.indices) {
                                val d = abs(x[i] - targetX)
                                if (d < bestDist) {
                                    bestDist = d
                                    best = i
                                }
                            }
                            activeIdx = best
                            if (zoom > 1.05f && abs(dragAmount) > 2f) {
                                panFrac = (panFrac - dragAmount / plotW / zoom).coerceIn(0f, 1f)
                            }
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padL = 110f
                val padR = if (!normalize && series.size == 2) 110f else 28f
                val padT = 18f
                val padB = 54f
                val plotW = max(10f, size.width - padL - padR)
                val plotH = max(10f, size.height - padT - padB)
                val plotBottom = padT + plotH
                val plotRight = padL + plotW

                fun mapX(xv: Double): Float = padL + ((xv - xVisStart) / max(1e-9, visSpan)).toFloat() * plotW

                // Grid & axes
                for (k in 0..4) {
                    val gy = plotBottom - plotH * k / 4f
                    drawLine(gridColor, Offset(padL, gy), Offset(plotRight, gy), strokeWidth = 1.5f)
                }
                drawLine(axisColor, Offset(padL, plotBottom), Offset(plotRight, plotBottom), strokeWidth = 2f)
                drawLine(axisColor, Offset(padL, padT), Offset(padL, plotBottom), strokeWidth = 2f)
                if (!normalize && series.size == 2) {
                    drawLine(axisColor, Offset(plotRight, padT), Offset(plotRight, plotBottom), strokeWidth = 2f)
                }

                // Plot content clipped inside axes
                clipRect(padL, padT - 4f, plotRight, plotBottom + 4f) {
                    if (band != null && band.size == x.size) {
                        val halfPx = if (x.size > 1) {
                            (plotW / max(1, x.count { it in xVisStart..xVisEnd })) * 0.52f
                        } else plotW * 0.25f
                        for (i in x.indices) {
                            val code = band[i]
                            if (!code.isNaN()) {
                                val cx = mapX(x[i])
                                val bCol = ChartCatalog.LEVEL_COLORS[code.roundToInt().coerceIn(0, 2)]
                                drawRect(
                                    color = bCol.copy(alpha = 0.14f),
                                    topLeft = Offset(cx - halfPx, padT),
                                    size = Size(halfPx * 2f, plotH)
                                )
                            }
                        }
                    }

                    series.forEachIndexed { sIdx, s ->
                        val yVals = smoothedMap[s.key] ?: s.y
                        val valid = s.y.filter { !it.isNaN() && !it.isInfinite() }
                        val rawLo = if (s.kind == SerieKind.CATEGORICAL) -0.3 else (valid.minOrNull() ?: 0.0)
                        val rawHi = if (s.kind == SerieKind.CATEGORICAL) 2.3 else (valid.maxOrNull() ?: 1.0)
                        val (lo, hi) = if (abs(rawHi - rawLo) < 1e-9) (rawLo - 1.0 to rawHi + 1.0) else (rawLo to rawHi)

                        fun mapY(yv: Double): Float {
                            val f = (yv - lo) / (hi - lo)
                            val u = if (s.invert) 1.0 - f else f
                            return plotBottom - u.toFloat().coerceIn(-0.04f, 1.04f) * plotH
                        }

                        if (series.size == 1 && s.isBar && s.kind != SerieKind.CATEGORICAL) {
                            val bw = max(6f, (plotW / max(1, x.size)) * 0.65f * zoom)
                            for (i in x.indices) {
                                val yv = yVals[i]
                                if (yv.isNaN()) continue
                                val cx = mapX(x[i])
                                val cy = mapY(yv)
                                drawRoundRect(
                                    color = s.color.copy(alpha = 0.9f),
                                    topLeft = Offset(cx - bw / 2f, cy),
                                    size = Size(bw, max(2f, plotBottom - cy)),
                                    cornerRadius = CornerRadius(6f, 6f)
                                )
                            }
                        } else {
                            val path = Path()
                            val fillPath = Path()
                            var started = false
                            var firstX = 0f
                            var prevX = 0f
                            var prevY = 0f

                            for (i in x.indices) {
                                val yv = yVals[i]
                                if (yv.isNaN()) {
                                    if (started && series.size == 1 && s.kind != SerieKind.CATEGORICAL) {
                                        fillPath.lineTo(prevX, plotBottom)
                                        fillPath.lineTo(firstX, plotBottom)
                                        fillPath.close()
                                        drawPath(fillPath, s.color.copy(alpha = 0.12f))
                                        fillPath.reset()
                                    }
                                    started = false
                                    continue
                                }
                                val cx = mapX(x[i])
                                val cy = mapY(yv)
                                if (!started) {
                                    path.moveTo(cx, cy)
                                    fillPath.moveTo(cx, cy)
                                    firstX = cx
                                    started = true
                                } else if (s.kind == SerieKind.CATEGORICAL) {
                                    val midX = (prevX + cx) / 2f
                                    path.lineTo(midX, prevY)
                                    path.lineTo(midX, cy)
                                    path.lineTo(cx, cy)
                                } else {
                                    path.lineTo(cx, cy)
                                    fillPath.lineTo(cx, cy)
                                }
                                prevX = cx
                                prevY = cy
                            }
                            if (started && series.size == 1 && s.kind != SerieKind.CATEGORICAL) {
                                fillPath.lineTo(prevX, plotBottom)
                                fillPath.lineTo(firstX, plotBottom)
                                fillPath.close()
                                drawPath(fillPath, s.color.copy(alpha = 0.12f))
                            }
                            drawPath(
                                path = path,
                                color = s.color,
                                style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                            if (s.kind != SerieKind.CATEGORICAL && x.size <= 160) {
                                for (i in x.indices) {
                                    val yv = yVals[i]
                                    if (!yv.isNaN()) {
                                        val cx = mapX(x[i])
                                        val cy = mapY(yv)
                                        drawCircle(panelBg, radius = 5.5f, center = Offset(cx, cy))
                                        drawCircle(s.color, radius = 3.8f, center = Offset(cx, cy))
                                    }
                                }
                            }
                        }

                        // Active scrub point highlight
                        val hiIdx = activeIdx
                        if (hiIdx != null && hiIdx in x.indices) {
                            val yv = yVals[hiIdx]
                            if (!yv.isNaN()) {
                                val cx = mapX(x[hiIdx])
                                val cy = mapY(yv)
                                drawCircle(panelBg, radius = 10f, center = Offset(cx, cy))
                                drawCircle(s.color, radius = 7f, center = Offset(cx, cy))
                            }
                        }
                    }

                    // Vertical crosshair
                    val hiIdx = activeIdx
                    if (hiIdx != null && hiIdx in x.indices) {
                        val cx = mapX(x[hiIdx])
                        drawLine(
                            color = cs.onSurfaceVariant,
                            start = Offset(cx, padT),
                            end = Offset(cx, plotBottom),
                            strokeWidth = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )
                    }
                }

                // Y-axis tick labels
                if (!normalize) {
                    series.take(2).forEachIndexed { idx, s ->
                        val valid = s.y.filter { !it.isNaN() && !it.isInfinite() }
                        val rawLo = if (s.kind == SerieKind.CATEGORICAL) -0.3 else (valid.minOrNull() ?: 0.0)
                        val rawHi = if (s.kind == SerieKind.CATEGORICAL) 2.3 else (valid.maxOrNull() ?: 1.0)
                        val (lo, hi) = if (abs(rawHi - rawLo) < 1e-9) (rawLo - 1.0 to rawHi + 1.0) else (rawLo to rawHi)
                        val pY = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = s.color.toArgb()
                            textSize = 26f
                            textAlign = if (idx == 0) Paint.Align.RIGHT else Paint.Align.LEFT
                            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        }
                        val axX = if (idx == 0) padL - 10f else plotRight + 10f
                        val ticks = if (s.kind == SerieKind.CATEGORICAL) listOf(0.0, 1.0, 2.0) else (0..4).map {
                            lo + (hi - lo) * it / 4.0
                        }
                        for (tv in ticks) {
                            val f = (tv - lo) / (hi - lo)
                            val u = if (s.invert) 1.0 - f else f
                            val ty = plotBottom - u.toFloat().coerceIn(0f, 1f) * plotH
                            val lbl = when {
                                s.kind == SerieKind.CATEGORICAL -> s.cats.getOrNull(tv.roundToInt()) ?: ""
                                s.key == "pace" -> {
                                    val sec = (tv * 60.0).roundToInt()
                                    "${sec / 60}:%02d".format(sec % 60)
                                }
                                else -> i18n.fmtNum(tv, s.decimals)
                            }
                            drawContext.canvas.nativeCanvas.drawText(lbl, axX, ty + 9f, pY)
                        }
                    }
                } else {
                    val pRel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = mutedArgb; textSize = 24f; textAlign = Paint.Align.CENTER
                    }
                    drawContext.canvas.nativeCanvas.save()
                    drawContext.canvas.nativeCanvas.rotate(-90f, 34f, padT + plotH / 2f)
                    drawContext.canvas.nativeCanvas.drawText(i18n.t("chart.relative_scale"), 34f, padT + plotH / 2f, pRel)
                    drawContext.canvas.nativeCanvas.restore()
                }

                // X-axis ticks
                val pX = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = mutedArgb; textSize = 25f; textAlign = Paint.Align.CENTER
                }
                if (xTickLabels != null && zoom <= 1.1f) {
                    val (idxs, lbls) = xTickLabels
                    for ((idx, lbl) in idxs.zip(lbls)) {
                        if (idx in x.indices) {
                            drawContext.canvas.nativeCanvas.drawText(lbl, mapX(x[idx]), plotBottom + 36f, pX)
                        }
                    }
                } else {
                    for (k in 0..4) {
                        val xv = xVisStart + visSpan * k / 4.0
                        val tx = mapX(xv)
                        drawContext.canvas.nativeCanvas.drawText(i18n.fmtNum(xv, 1), tx, plotBottom + 36f, pX)
                    }
                }
                if (xLabel.isNotEmpty()) {
                    val pXLab = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = fgArgb; textSize = 24f; textAlign = Paint.Align.CENTER
                    }
                    // Subtitle xLabel rendered cleanly below canvas via Compose Text
                }
            }
        }

        // Optional X axis label + interactive scrub tooltip card
        if (xLabel.isNotEmpty()) {
            Text(
                text = xLabel,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }

        val hiIdx = activeIdx
        if (hiIdx != null && hiIdx in x.indices) {
            ElevatedCard(
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = headerProvider(x[hiIdx], hiIdx),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = cs.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        series.forEach { s ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(s.color)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "${s.label}: ${s.fmtValue(s.y[hiIdx].takeIf { !it.isNaN() }, i18n)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScatterChart(
    a: ActivityData,
    xKey: String,
    yKey: String,
    cKey: String,
    i18n: I18nManager,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val bundle = remember(a, i18n.currentCode) { ChartCatalog.buildActivitySeries(a, i18n) }
    val sx = bundle.series[xKey] ?: return
    val sy = bundle.series[yKey] ?: return
    val sc = if (cKey != "nenhum") bundle.series[cKey] else null

    val validIdx = remember(sx, sy) {
        sx.y.indices.filter { !sx.y[it].isNaN() && !sy.y[it].isNaN() }
    }

    if (validIdx.size < 2) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(cs.surfaceContainerLow)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = i18n.t("chart.few_points"),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant
            )
        }
        return
    }

    // Deterministic spread for categorical axes (matching rng = np.random.default_rng(1))
    val points = remember(validIdx, sx, sy, sc) {
        validIdx.mapIndexed { k, idx ->
            val jx = if (sx.kind == SerieKind.CATEGORICAL) (((k * 37 % 25) - 12) / 100.0) else 0.0
            val jy = if (sy.kind == SerieKind.CATEGORICAL) (((k * 53 % 25) - 12) / 100.0) else 0.0
            val catCode = sc?.takeIf { it.kind == SerieKind.CATEGORICAL }?.y?.get(idx)?.takeIf { !it.isNaN() }?.roundToInt()
            ScatterPt(idx, sx.y[idx], sy.y[idx], sx.y[idx] + jx, sy.y[idx] + jy, bundle.timeMin[idx], catCode)
        }
    }

    var selectedPt by remember(a.n, xKey, yKey, cKey) { mutableStateOf<ScatterPt?>(null) }

    val xVals = points.map { it.x }
    val yVals = points.map { it.y }
    val xSpan = max(1e-6, xVals.max() - xVals.min())
    val ySpan = max(1e-6, yVals.max() - yVals.min())
    val xLo = if (sx.kind == SerieKind.CATEGORICAL) -0.5 else xVals.min() - 0.06 * xSpan
    val xHi = if (sx.kind == SerieKind.CATEGORICAL) 2.5 else xVals.max() + 0.06 * xSpan
    val yLo = if (sy.kind == SerieKind.CATEGORICAL) -0.5 else yVals.min() - 0.06 * ySpan
    val yHi = if (sy.kind == SerieKind.CATEGORICAL) 2.5 else yVals.max() + 0.06 * ySpan

    val regResult = remember(points, sx.kind, sy.kind) {
        if (sx.kind == SerieKind.NUMERIC && sy.kind == SerieKind.NUMERIC && points.size >= 3) {
            val mx = xVals.average()
            val my = yVals.average()
            val num = xVals.indices.sumOf { (xVals[it] - mx) * (yVals[it] - my) }
            val denX = xVals.sumOf { (it - mx) * (it - mx) }
            val denY = yVals.sumOf { (it - my) * (it - my) }
            if (denX > 1e-12) {
                val slope = num / denX
                val inter = my - slope * mx
                val r = if (denY > 1e-12) num / sqrt(denX * denY) else null
                Triple(slope, inter, r)
            } else null
        } else null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cs.surfaceContainerLow)
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (sc != null && sc.kind == SerieKind.CATEGORICAL) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                (0..2).forEach { code ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(ChartCatalog.LEVEL_COLORS[code])
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${sc.label}: ${sc.cats[code]}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurface
                        )
                    }
                }
            }
        }

        val mutedArgb = cs.onSurfaceVariant.toArgb()
        val ringColor = cs.onSurface
        val bgColor = cs.surfaceContainerLow
        val gridColor = cs.outlineVariant.copy(alpha = 0.45f)
        val axisColor = cs.outline.copy(alpha = 0.8f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .pointerInput(points, xLo, xHi, yLo, yHi) {
                    val padL = 110f
                    val padR = 24f
                    val padT = 18f
                    val padB = 54f
                    detectTapGestures { off ->
                        val plotW = max(10f, size.width - padL - padR)
                        val plotH = max(10f, size.height - padT - padB)
                        val plotBottom = padT + plotH
                        var best: ScatterPt? = null
                        var bestD = Float.MAX_VALUE
                        for (p in points) {
                            val fx = (p.xp - xLo) / max(1e-9, xHi - xLo)
                            val ux = if (sx.invert) 1.0 - fx else fx
                            val px = padL + ux.toFloat() * plotW

                            val fy = (p.yp - yLo) / max(1e-9, yHi - yLo)
                            val uy = if (sy.invert) 1.0 - fy else fy
                            val py = plotBottom - uy.toFloat() * plotH

                            val dist = sqrt((px - off.x) * (px - off.x) + (py - off.y) * (py - off.y))
                            if (dist < 64f && dist < bestD) {
                                bestD = dist
                                best = p
                            }
                        }
                        selectedPt = best
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padL = 110f
                val padR = 24f
                val padT = 18f
                val padB = 54f
                val plotW = max(10f, size.width - padL - padR)
                val plotH = max(10f, size.height - padT - padB)
                val plotBottom = padT + plotH
                val plotRight = padL + plotW

                fun mapX(v: Double): Float {
                    val f = (v - xLo) / max(1e-9, xHi - xLo)
                    val u = if (sx.invert) 1.0 - f else f
                    return padL + u.toFloat() * plotW
                }

                fun mapY(v: Double): Float {
                    val f = (v - yLo) / max(1e-9, yHi - yLo)
                    val u = if (sy.invert) 1.0 - f else f
                    return plotBottom - u.toFloat() * plotH
                }

                for (k in 0..4) {
                    val gy = plotBottom - plotH * k / 4f
                    drawLine(gridColor, Offset(padL, gy), Offset(plotRight, gy), strokeWidth = 1.5f)
                    val gx = padL + plotW * k / 4f
                    drawLine(gridColor, Offset(gx, padT), Offset(gx, plotBottom), strokeWidth = 1.5f)
                }
                drawLine(axisColor, Offset(padL, plotBottom), Offset(plotRight, plotBottom), strokeWidth = 2f)
                drawLine(axisColor, Offset(padL, padT), Offset(padL, plotBottom), strokeWidth = 2f)

                if (regResult != null) {
                    val (slope, inter, _) = regResult
                    drawLine(
                        color = cs.onSurfaceVariant,
                        start = Offset(mapX(xVals.min()), mapY(slope * xVals.min() + inter)),
                        end = Offset(mapX(xVals.max()), mapY(slope * xVals.max() + inter)),
                        strokeWidth = 3f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                    )
                }

                for (p in points) {
                    val col = if (p.catCode != null) {
                        ChartCatalog.LEVEL_COLORS[p.catCode.coerceIn(0, 2)]
                    } else sx.color
                    val cx = mapX(p.xp)
                    val cy = mapY(p.yp)
                    drawCircle(col.copy(alpha = 0.88f), radius = 11f, center = Offset(cx, cy))
                    drawCircle(bgColor, radius = 11f, center = Offset(cx, cy), style = Stroke(width = 2.5f))
                }

                selectedPt?.let { p ->
                    val cx = mapX(p.xp)
                    val cy = mapY(p.yp)
                    drawCircle(ringColor, radius = 17f, center = Offset(cx, cy), style = Stroke(width = 3.5f))
                }

                val pTick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mutedArgb; textSize = 24f }
                pTick.textAlign = Paint.Align.RIGHT
                val yTicks = if (sy.kind == SerieKind.CATEGORICAL) listOf(0.0, 1.0, 2.0) else (0..4).map {
                    yLo + (yHi - yLo) * it / 4.0
                }
                for (tv in yTicks) {
                    val lbl = when {
                        sy.kind == SerieKind.CATEGORICAL -> sy.cats.getOrNull(tv.roundToInt()) ?: ""
                        sy.key == "pace" -> {
                            val sec = (tv * 60.0).roundToInt()
                            "${sec / 60}:%02d".format(sec % 60)
                        }
                        else -> i18n.fmtNum(tv, sy.decimals)
                    }
                    drawContext.canvas.nativeCanvas.drawText(lbl, padL - 10f, mapY(tv) + 8f, pTick)
                }

                pTick.textAlign = Paint.Align.CENTER
                val xTicks = if (sx.kind == SerieKind.CATEGORICAL) listOf(0.0, 1.0, 2.0) else (0..4).map {
                    xLo + (xHi - xLo) * it / 4.0
                }
                for (tv in xTicks) {
                    val lbl = when {
                        sx.kind == SerieKind.CATEGORICAL -> sx.cats.getOrNull(tv.roundToInt()) ?: ""
                        sx.key == "pace" -> {
                            val sec = (tv * 60.0).roundToInt()
                            "${sec / 60}:%02d".format(sec % 60)
                        }
                        else -> i18n.fmtNum(tv, sx.decimals)
                    }
                    drawContext.canvas.nativeCanvas.drawText(lbl, mapX(tv), plotBottom + 36f, pTick)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "X: ${sx.label}   ·   Y: ${sy.label}",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
            regResult?.third?.let { r ->
                Text(
                    text = i18n.t("chart.correlation", mapOf("r" to i18n.localizeDecimal("%+.2f".format(Locale.US, r)))),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = cs.primary
                )
            }
        }

        selectedPt?.let { p ->
            ElevatedCard(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = i18n.t("chart.minute", mapOf("value" to i18n.fmtNum(p.minute, 1))),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = cs.primary
                    )
                    Text("${sx.label}: ${sx.fmtValue(p.x, i18n)}", style = MaterialTheme.typography.bodySmall)
                    Text("${sy.label}: ${sy.fmtValue(p.y, i18n)}", style = MaterialTheme.typography.bodySmall)
                    if (sc != null && sc.key !in setOf(xKey, yKey)) {
                        Text(
                            "${sc.label}: ${sc.fmtValue(sc.y[p.origIdx].takeIf { !it.isNaN() }, i18n)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

private data class ScatterPt(
    val origIdx: Int,
    val x: Double,
    val y: Double,
    val xp: Double,
    val yp: Double,
    val minute: Double,
    val catCode: Int?
)

@Composable
fun DistributionBarsChart(
    a: ActivityData,
    i18n: I18nManager,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val rows = remember(a, i18n.currentCode) {
        listOf(
            Triple(i18n.t("series.foot.label"), a.pisada, ChartCatalog.feetLabels(i18n)),
            Triple(i18n.t("series.impact.label"), a.impacto, ChartCatalog.levelLabels(i18n)),
            Triple(i18n.t("series.leg.label"), a.angulo, ChartCatalog.levelLabels(i18n))
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cs.surfaceContainerLow)
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        rows.forEach { (title, map, labels) ->
            val vals = listOf(map["low"] ?: 0.0, map["mid"] ?: 0.0, map["high"] ?: 0.0)
            val total = vals.sum()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface
                    )
                    Text(
                        text = labels.zip(vals).joinToString(" · ") { (l, v) -> "$l ${v.roundToInt()}%" },
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }

                if (total <= 0.0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(cs.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = i18n.t("img.no_data"),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .clip(RoundedCornerShape(10.dp)),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        vals.forEachIndexed { idx, pct ->
                            if (pct > 0.5) {
                                Box(
                                    modifier = Modifier
                                        .weight(pct.toFloat())
                                        .fillMaxSize()
                                        .background(ChartCatalog.LEVEL_COLORS[idx]),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (pct >= 8.0) {
                                        Text(
                                            text = "${pct.roundToInt()}%",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = Color(0xFF1A1C1E)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SplitsBarChart(
    splits: List<KmSplit>,
    i18n: I18nManager,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    if (splits.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(cs.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Text(i18n.t("chart.no_splits"), color = cs.onSurfaceVariant)
        }
        return
    }

    var selectedSplit by remember(splits) { mutableStateOf<KmSplit?>(null) }
    val fastest = splits.minOf { it.paceSecPerKm }
    val maxPace = splits.maxOf { it.paceSecPerKm } * 1.18
    val avgPace = splits.map { it.paceSecPerKm }.average()

    val fgArgb = cs.onSurface.toArgb()
    val mutedArgb = cs.onSurfaceVariant.toArgb()
    val gridColor = cs.outlineVariant.copy(alpha = 0.45f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cs.surfaceContainerLow)
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .pointerInput(splits) {
                    detectTapGestures { off ->
                        val padL = 78f
                        val padR = 16f
                        val plotW = max(10f, size.width - padL - padR)
                        val rel = ((off.x - padL) / plotW).coerceIn(0f, 0.9999f)
                        val idx = (rel * splits.size).toInt().coerceIn(0, splits.lastIndex)
                        selectedSplit = splits[idx]
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padL = 78f
                val padR = 16f
                val padT = 30f
                val padB = 46f
                val plotW = max(10f, size.width - padL - padR)
                val plotH = max(10f, size.height - padT - padB)
                val plotBottom = padT + plotH

                for (k in 0..3) {
                    val gy = plotBottom - plotH * k / 3f
                    drawLine(gridColor, Offset(padL, gy), Offset(padL + plotW, gy), strokeWidth = 1.4f)
                    val pSec = maxPace * k / 3.0
                    val pY = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = mutedArgb; textSize = 23f; textAlign = Paint.Align.RIGHT
                    }
                    drawContext.canvas.nativeCanvas.drawText(MilestoneAnalyzer.fmtPace(pSec), padL - 8f, gy + 8f, pY)
                }

                val slotW = plotW / splits.size
                val bw = min(72f, slotW * 0.64f)

                splits.forEachIndexed { idx, s ->
                    val cx = padL + slotW * (idx + 0.5f)
                    val barH = (s.paceSecPerKm / maxPace).toFloat() * plotH
                    val top = plotBottom - barH
                    val isFast = s.paceSecPerKm == fastest
                    val isSel = selectedSplit == s
                    val col = if (isFast) Color(0xFF4C8DFF) else Color(0xFF7FA9E8)

                    drawRoundRect(
                        color = col.copy(alpha = if (s.partial) 0.55f else 1f),
                        topLeft = Offset(cx - bw / 2f, top),
                        size = Size(bw, barH),
                        cornerRadius = CornerRadius(8f, 8f)
                    )
                    if (isSel) {
                        drawRoundRect(
                            color = cs.primary,
                            topLeft = Offset(cx - bw / 2f, top),
                            size = Size(bw, barH),
                            cornerRadius = CornerRadius(8f, 8f),
                            style = Stroke(width = 4f)
                        )
                    }
                    val pTop = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = fgArgb
                        textSize = if (splits.size > 14) 18f else 22f
                        textAlign = Paint.Align.CENTER
                        typeface = if (isFast) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
                    }
                    if (splits.size <= 20 || isFast || isSel) {
                        drawContext.canvas.nativeCanvas.drawText(MilestoneAnalyzer.fmtPace(s.paceSecPerKm), cx, top - 8f, pTop)
                    }
                    val pKm = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = mutedArgb; textSize = 23f; textAlign = Paint.Align.CENTER
                    }
                    val lbl = i18n.localizeDecimal("%.2g".format(Locale.US, s.km)) + if (s.partial) "*" else ""
                    drawContext.canvas.nativeCanvas.drawText(lbl, cx, plotBottom + 30f, pKm)
                }

                // Average dashed line
                val avgY = plotBottom - (avgPace / maxPace).toFloat() * plotH
                drawLine(
                    color = cs.onSurfaceVariant,
                    start = Offset(padL, avgY),
                    end = Offset(padL + plotW, avgY),
                    strokeWidth = 2.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = i18n.t("chart.km_xlabel"),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
            Text(
                text = "${i18n.t("chart.average")}: ${MilestoneAnalyzer.fmtPace(avgPace)} /km",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = cs.primary
            )
        }

        selectedSplit?.let { s ->
            Surface(
                color = cs.primaryContainer.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "km ${i18n.localizeDecimal("%.2g".format(Locale.US, s.km))}${if (s.partial) "*" else ""} · " +
                        "${MilestoneAnalyzer.fmtPace(s.paceSecPerKm)} min/km",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
fun MonthlyDistanceChart(
    acts: List<ActivityData>,
    i18n: I18nManager,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val buckets = remember(acts, i18n.currentCode) { ChartCatalog.buildMonthlyBuckets(acts, i18n) }
    if (buckets.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(cs.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Text(i18n.t("chart.no_activities"), color = cs.onSurfaceVariant)
        }
        return
    }

    var selectedBucket by remember(buckets) { mutableStateOf<ChartCatalog.MonthBucket?>(null) }
    val maxKm = max(1.0, buckets.maxOf { it.runKm + it.walkKm } * 1.15)
    val mutedArgb = cs.onSurfaceVariant.toArgb()
    val gridColor = cs.outlineVariant.copy(alpha = 0.45f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cs.surfaceContainerLow)
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(SururuChartColors.Pace))
                Spacer(Modifier.width(6.dp))
                Text(i18n.kindLabel("corrida", true), style = MaterialTheme.typography.labelSmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(SururuChartColors.Speed))
                Spacer(Modifier.width(6.dp))
                Text(i18n.kindLabel("caminhada", true), style = MaterialTheme.typography.labelSmall)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .pointerInput(buckets) {
                    detectTapGestures { off ->
                        val padL = 70f
                        val plotW = max(10f, size.width - padL - 16f)
                        val rel = ((off.x - padL) / plotW).coerceIn(0f, 0.9999f)
                        val idx = (rel * buckets.size).toInt().coerceIn(0, buckets.lastIndex)
                        selectedBucket = buckets[idx]
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padL = 70f
                val padR = 16f
                val padT = 26f
                val padB = 46f
                val plotW = max(10f, size.width - padL - padR)
                val plotH = max(10f, size.height - padT - padB)
                val plotBottom = padT + plotH

                for (k in 0..3) {
                    val gy = plotBottom - plotH * k / 3f
                    drawLine(gridColor, Offset(padL, gy), Offset(padL + plotW, gy), strokeWidth = 1.4f)
                    val kmVal = maxKm * k / 3.0
                    val pY = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = mutedArgb; textSize = 22f; textAlign = Paint.Align.RIGHT
                    }
                    drawContext.canvas.nativeCanvas.drawText("%.0f".format(kmVal), padL - 8f, gy + 8f, pY)
                }

                val slotW = plotW / buckets.size
                val bw = min(54f, slotW * 0.68f)
                val stepLabel = max(1, buckets.size / 10)

                buckets.forEachIndexed { idx, b ->
                    val cx = padL + slotW * (idx + 0.5f)
                    val runH = (b.runKm / maxKm).toFloat() * plotH
                    val walkH = (b.walkKm / maxKm).toFloat() * plotH
                    val runTop = plotBottom - runH
                    val walkTop = runTop - walkH

                    if (runH > 0f) {
                        drawRoundRect(
                            color = SururuChartColors.Pace,
                            topLeft = Offset(cx - bw / 2f, runTop),
                            size = Size(bw, runH),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                    if (walkH > 0f) {
                        drawRoundRect(
                            color = SururuChartColors.Speed,
                            topLeft = Offset(cx - bw / 2f, walkTop),
                            size = Size(bw, walkH),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                    if (idx % stepLabel == 0) {
                        val pM = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = mutedArgb; textSize = 21f; textAlign = Paint.Align.CENTER
                        }
                        drawContext.canvas.nativeCanvas.drawText(b.label, cx, plotBottom + 30f, pM)
                    }
                }
            }
        }

        selectedBucket?.let { b ->
            Surface(
                color = cs.secondaryContainer.copy(alpha = 0.6f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${b.label} (${b.key}) · " +
                        "${i18n.kindLabel("corrida", true)}: ${i18n.fmtNum(b.runKm, 1)} km · " +
                        "${i18n.kindLabel("caminhada", true)}: ${i18n.fmtNum(b.walkKm, 1)} km",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
fun LiveRollingChart(
    samples: List<LiveTelemetrySample>,
    i18n: I18nManager,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    if (samples.size < 2) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceContainerLow)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(SururuChartColors.Cadence))
                Spacer(Modifier.width(5.dp))
                Text(i18n.t("series.cad.label"), style = MaterialTheme.typography.labelSmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(SururuChartColors.Pace))
                Spacer(Modifier.width(5.dp))
                Text(i18n.t("series.pace.label"), style = MaterialTheme.typography.labelSmall)
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
        ) {
            val cadVals = samples.mapNotNull { it.cadence?.toDouble() }
            val paceVals = samples.mapNotNull { it.paceMinKm }
            val cadMin = (cadVals.minOrNull() ?: 120.0) - 5.0
            val cadMax = max(cadMin + 10.0, (cadVals.maxOrNull() ?: 190.0) + 5.0)

            val pathCad = Path()
            var startedCad = false
            samples.forEachIndexed { idx, s ->
                val cx = (idx.toFloat() / max(1, samples.lastIndex)) * size.width
                s.cadence?.let { cad ->
                    val cy = size.height - (((cad - cadMin) / (cadMax - cadMin)).toFloat().coerceIn(0f, 1f) * size.height)
                    if (!startedCad) {
                        pathCad.moveTo(cx, cy)
                        startedCad = true
                    } else {
                        pathCad.lineTo(cx, cy)
                    }
                }
            }
            drawPath(pathCad, SururuChartColors.Cadence, style = Stroke(width = 4f, cap = StrokeCap.Round))

            if (paceVals.size >= 2) {
                val pMin = (paceVals.min() - 0.5).coerceAtLeast(1.0)
                val pMax = max(pMin + 1.0, paceVals.max() + 0.5)
                val pathPace = Path()
                var startedPace = false
                samples.forEachIndexed { idx, s ->
                    val cx = (idx.toFloat() / max(1, samples.lastIndex)) * size.width
                    s.paceMinKm?.let { p ->
                        val frac = 1.0 - (p - pMin) / (pMax - pMin)
                        val cy = size.height - (frac.toFloat().coerceIn(0f, 1f) * size.height)
                        if (!startedPace) {
                            pathPace.moveTo(cx, cy)
                            startedPace = true
                        } else {
                            pathPace.lineTo(cx, cy)
                        }
                    }
                }
                drawPath(pathPace, SururuChartColors.Pace, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
            }
        }
    }
}
