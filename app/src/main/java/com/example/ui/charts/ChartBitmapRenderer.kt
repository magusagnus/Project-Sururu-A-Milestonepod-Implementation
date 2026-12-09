package com.example.ui.charts

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import com.example.analysis.ActivityData
import com.example.analysis.MilestoneAnalyzer
import com.example.i18n.I18nManager
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object ChartBitmapRenderer {

    private data class Palette(
        val bg: Int,
        val fg: Int,
        val muted: Int,
        val grid: Int,
        val panel: Int,
        val edge: Int
    )

    private fun palette(dark: Boolean): Palette = if (dark) {
        Palette(
            bg = Color.parseColor("#1E1E1E"),
            fg = Color.parseColor("#F6F5F4"),
            muted = Color.parseColor("#9A9996"),
            grid = Color.parseColor("#303030"),
            panel = Color.parseColor("#2B2B2B"),
            edge = Color.parseColor("#454545")
        )
    } else {
        Palette(
            bg = Color.parseColor("#FFFFFF"),
            fg = Color.parseColor("#241F31"),
            muted = Color.parseColor("#77767B"),
            grid = Color.parseColor("#EDEDEF"),
            panel = Color.parseColor("#F6F5F4"),
            edge = Color.parseColor("#D5D3CF")
        )
    }

    fun renderOverlayChart(
        x: DoubleArray,
        series: List<ChartSerie>,
        xLabel: String,
        normalizeRequested: Boolean,
        smoothWindow: Int,
        band: DoubleArray?,
        xTickLabels: Pair<List<Int>, List<String>>? = null,
        i18n: I18nManager,
        dark: Boolean,
        title: String? = null
    ): Bitmap {
        val w = 1600
        val h = 920
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val pal = palette(dark)
        c.drawColor(pal.bg)

        val padL = 135f
        val padR = if (series.size == 2 && !normalizeRequested) 135f else 56f
        val padT = if (title != null) 140f else 108f
        val padB = 100f
        val plot = RectF(padL, padT, w - padR, h - padB)

        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.fg; textSize = 30f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.muted; textSize = 20f
        }
        val pLegend = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.fg; textSize = 21f
        }
        val pGrid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.grid; strokeWidth = 1.6f
        }
        val pAxis = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.edge; strokeWidth = 2f
        }

        if (title != null) {
            c.drawText(title, 44f, 44f, pTitle)
        }
        if (x.isEmpty() || series.isEmpty()) {
            pText.textAlign = Paint.Align.CENTER
            pText.textSize = 28f
            c.drawText(
                if (x.isNotEmpty()) i18n.t("chart.pick_series") else i18n.t("chart.no_data"),
                w / 2f, h / 2f, pText
            )
            return bmp
        }

        val normalize = (series.size > 2 || normalizeRequested) && series.size > 1
        // Legend bar at top
        var lx = 44f
        var ly = if (title != null) 82f else 42f
        for (s in series) {
            val txt = "${s.label} · ${s.rangeText(i18n)}" +
                if (s.invert && normalize) " ${i18n.t("chart.faster_up")}" else ""
            val tw = pLegend.measureText(txt) + 46f
            if (lx + tw > w - 40f) {
                lx = 44f
                ly += 30f
            }
            val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = s.color.toArgb(); strokeWidth = 6f; strokeCap = Paint.Cap.ROUND
            }
            c.drawLine(lx, ly - 7f, lx + 24f, ly - 7f, pLine)
            c.drawText(txt, lx + 32f, ly, pLegend)
            lx += tw
        }

        // Gridlines & frame
        c.drawLine(plot.left, plot.bottom, plot.right, plot.bottom, pAxis)
        c.drawLine(plot.left, plot.top, plot.left, plot.bottom, pAxis)
        if (!normalize && series.size == 2) {
            c.drawLine(plot.right, plot.top, plot.right, plot.bottom, pAxis)
        }
        for (k in 0..4) {
            val yG = plot.bottom - plot.height() * k / 4f
            c.drawLine(plot.left, yG, plot.right, yG, pGrid)
        }

        val xMin = x.min()
        val xMax = x.max()
        val xSpan = if (xMax > xMin) xMax - xMin else 1.0
        fun mapX(xv: Double): Float = plot.left + ((xv - xMin) / xSpan).toFloat() * plot.width()

        // Band overlay
        if (band != null && band.size == x.size) {
            val halfPx = if (x.size > 1) plot.width() / (2f * x.size) else plot.width() / 4f
            for (i in x.indices) {
                val code = band[i]
                if (!code.isNaN()) {
                    val idx = code.roundToInt().coerceIn(0, 2)
                    val cx = mapX(x[i])
                    val pBand = Paint().apply {
                        color = ChartCatalog.LEVEL_COLORS[idx].toArgb()
                        alpha = 34
                    }
                    c.drawRect(
                        max(plot.left, cx - halfPx), plot.top,
                        min(plot.right, cx + halfPx), plot.bottom, pBand
                    )
                }
            }
        }

        series.forEachIndexed { idx, s ->
            val yVals = if (s.kind == SerieKind.CATEGORICAL) s.y else ChartCatalog.smoothArray(s.y, smoothWindow)
            val valid = s.y.filter { !it.isNaN() && !it.isInfinite() }
            val rawLo = if (s.kind == SerieKind.CATEGORICAL) -0.3 else (valid.minOrNull() ?: 0.0)
            val rawHi = if (s.kind == SerieKind.CATEGORICAL) 2.3 else (valid.maxOrNull() ?: 1.0)
            val (lo, hi) = if (abs(rawHi - rawLo) < 1e-9) (rawLo - 1.0 to rawHi + 1.0) else (rawLo to rawHi)

            fun mapY(yv: Double): Float {
                val frac = if (normalize) {
                    val f = (yv - lo) / (hi - lo)
                    if (s.invert) 1.0 - f else f
                } else {
                    val f = (yv - lo) / (hi - lo)
                    if (s.invert) 1.0 - f else f
                }
                return plot.bottom - frac.toFloat().coerceIn(-0.08f, 1.08f) * plot.height()
            }

            val sColor = s.color.toArgb()
            if (series.size == 1 && s.isBar && s.kind != SerieKind.CATEGORICAL) {
                val bw = max(4f, plot.width() / max(1, x.size) * 0.72f)
                val pBar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sColor; alpha = 225 }
                for (i in x.indices) {
                    if (yVals[i].isNaN()) continue
                    val cx = mapX(x[i])
                    val cy = mapY(yVals[i])
                    c.drawRoundRect(RectF(cx - bw / 2f, cy, cx + bw / 2f, plot.bottom), 4f, 4f, pBar)
                }
            } else {
                val path = Path()
                var started = false
                var prevX = 0f
                var prevY = 0f
                for (i in x.indices) {
                    val yv = yVals[i]
                    if (yv.isNaN()) {
                        started = false
                        continue
                    }
                    val cx = mapX(x[i])
                    val cy = mapY(yv)
                    if (!started) {
                        path.moveTo(cx, cy)
                        started = true
                    } else if (s.kind == SerieKind.CATEGORICAL) {
                        val midX = (prevX + cx) / 2f
                        path.lineTo(midX, prevY)
                        path.lineTo(midX, cy)
                        path.lineTo(cx, cy)
                    } else {
                        path.lineTo(cx, cy)
                    }
                    prevX = cx
                    prevY = cy
                }
                val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = sColor
                    style = Paint.Style.STROKE
                    strokeWidth = 4.5f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                c.drawPath(path, pStroke)

                val pDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sColor }
                for (i in x.indices) {
                    val yv = yVals[i]
                    if (!yv.isNaN() && x.size <= 140) {
                        c.drawCircle(mapX(x[i]), mapY(yv), 5f, pDot)
                    }
                }
            }

            if (!normalize && idx < 2) {
                val pY = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = sColor
                    textSize = 19f
                    textAlign = if (idx == 0) Paint.Align.RIGHT else Paint.Align.LEFT
                }
                val axX = if (idx == 0) plot.left - 12f else plot.right + 12f
                val ticks = if (s.kind == SerieKind.CATEGORICAL) listOf(0.0, 1.0, 2.0) else (0..4).map {
                    lo + (hi - lo) * it / 4.0
                }
                for (tv in ticks) {
                    val ty = mapY(tv)
                    val labelTxt = when {
                        s.kind == SerieKind.CATEGORICAL -> s.cats.getOrNull(tv.roundToInt()) ?: ""
                        s.key == "pace" -> {
                            val sec = (tv * 60).roundToInt()
                            "${sec / 60}:%02d".format(sec % 60)
                        }
                        else -> i18n.fmtNum(tv, s.decimals)
                    }
                    c.drawText(labelTxt, axX, ty + 7f, pY)
                }
            }
        }

        // X ticks
        pText.textAlign = Paint.Align.CENTER
        if (xTickLabels != null) {
            val (idxs, lbls) = xTickLabels
            for ((pos, lbl) in idxs.zip(lbls)) {
                if (pos in x.indices) {
                    c.drawText(lbl, mapX(x[pos]), plot.bottom + 34f, pText)
                }
            }
        } else {
            for (k in 0..5) {
                val xv = xMin + xSpan * k / 5.0
                c.drawText(i18n.fmtNum(xv, 1), mapX(xv), plot.bottom + 34f, pText)
            }
        }
        if (xLabel.isNotEmpty()) {
            c.drawText(xLabel, plot.centerX(), plot.bottom + 72f, pText)
        }
        return bmp
    }

    fun renderScatterChart(
        a: ActivityData,
        xKey: String,
        yKey: String,
        cKey: String,
        i18n: I18nManager,
        dark: Boolean
    ): Bitmap {
        val w = 1500
        val h = 920
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val pal = palette(dark)
        c.drawColor(pal.bg)

        val bundle = ChartCatalog.buildActivitySeries(a, i18n)
        val sx = bundle.series[xKey] ?: return bmp
        val sy = bundle.series[yKey] ?: return bmp
        val sc = if (cKey != "nenhum") bundle.series[cKey] else null

        val validIdx = sx.y.indices.filter { !sx.y[it].isNaN() && !sy.y[it].isNaN() }
        val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.muted; textSize = 22f }
        if (validIdx.size < 2) {
            pText.textAlign = Paint.Align.CENTER
            c.drawText(i18n.t("chart.few_points"), w / 2f, h / 2f, pText)
            return bmp
        }

        val padL = 135f
        val padR = 60f
        val padT = 90f
        val padB = 100f
        val plot = RectF(padL, padT, w - padR, h - padB)
        val pAxis = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.edge; strokeWidth = 2f }
        val pGrid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.grid; strokeWidth = 1.5f }
        c.drawLine(plot.left, plot.bottom, plot.right, plot.bottom, pAxis)
        c.drawLine(plot.left, plot.top, plot.left, plot.bottom, pAxis)
        for (k in 0..4) {
            val yg = plot.bottom - plot.height() * k / 4f
            c.drawLine(plot.left, yg, plot.right, yg, pGrid)
            val xg = plot.left + plot.width() * k / 4f
            c.drawLine(xg, plot.top, xg, plot.bottom, pGrid)
        }

        val xVals = validIdx.map { sx.y[it] }
        val yVals = validIdx.map { sy.y[it] }
        val xLo = if (sx.kind == SerieKind.CATEGORICAL) -0.5 else (xVals.min() - 0.05 * max(1e-6, xVals.max() - xVals.min()))
        val xHi = if (sx.kind == SerieKind.CATEGORICAL) 2.5 else (xVals.max() + 0.05 * max(1e-6, xVals.max() - xVals.min()))
        val yLo = if (sy.kind == SerieKind.CATEGORICAL) -0.5 else (yVals.min() - 0.05 * max(1e-6, yVals.max() - yVals.min()))
        val yHi = if (sy.kind == SerieKind.CATEGORICAL) 2.5 else (yVals.max() + 0.05 * max(1e-6, yVals.max() - yVals.min()))

        fun mapX(v: Double): Float {
            val f = (v - xLo) / max(1e-9, xHi - xLo)
            val u = if (sx.invert) 1.0 - f else f
            return plot.left + u.toFloat() * plot.width()
        }

        fun mapY(v: Double): Float {
            val f = (v - yLo) / max(1e-9, yHi - yLo)
            val u = if (sy.invert) 1.0 - f else f
            return plot.bottom - u.toFloat() * plot.height()
        }

        // Regression
        if (sx.kind == SerieKind.NUMERIC && sy.kind == SerieKind.NUMERIC && validIdx.size >= 3) {
            val mx = xVals.average()
            val my = yVals.average()
            val num = xVals.indices.sumOf { (xVals[it] - mx) * (yVals[it] - my) }
            val denX = xVals.sumOf { (it - mx) * (it - mx) }
            val denY = yVals.sumOf { (it - my) * (it - my) }
            if (denX > 1e-12) {
                val slope = num / denX
                val inter = my - slope * mx
                val pReg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = pal.muted
                    strokeWidth = 3f
                    pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
                }
                c.drawLine(
                    mapX(xVals.min()), mapY(slope * xVals.min() + inter),
                    mapX(xVals.max()), mapY(slope * xVals.max() + inter),
                    pReg
                )
                if (denY > 1e-12) {
                    val r = num / sqrt(denX * denY)
                    val pR = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = pal.muted; textSize = 21f; textAlign = Paint.Align.RIGHT
                    }
                    c.drawText(
                        i18n.t("chart.correlation", mapOf("r" to i18n.localizeDecimal("%+.2f".format(Locale.US, r)))),
                        plot.right - 10f, plot.bottom - 14f, pR
                    )
                }
            }
        }

        val pRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.bg; style = Paint.Style.STROKE; strokeWidth = 2.5f
        }
        for (idx in validIdx) {
            val ptColor = if (sc != null && sc.kind == SerieKind.CATEGORICAL && !sc.y[idx].isNaN()) {
                ChartCatalog.LEVEL_COLORS[sc.y[idx].roundToInt().coerceIn(0, 2)].toArgb()
            } else {
                sx.color.toArgb()
            }
            val pDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ptColor; alpha = 225 }
            val px = mapX(sx.y[idx])
            val py = mapY(sy.y[idx])
            c.drawCircle(px, py, 10f, pDot)
            c.drawCircle(px, py, 10f, pRing)
        }

        pText.textAlign = Paint.Align.CENTER
        c.drawText(if (sx.unit.isNotEmpty()) "${sx.label} (${sx.unit})" else sx.label, plot.centerX(), plot.bottom + 72f, pText)
        c.save()
        c.rotate(-90f, 36f, plot.centerY())
        c.drawText(if (sy.unit.isNotEmpty()) "${sy.label} (${sy.unit})" else sy.label, 36f, plot.centerY(), pText)
        c.restore()
        return bmp
    }

    fun renderSplitsChart(a: ActivityData, i18n: I18nManager, dark: Boolean): Bitmap {
        val w = 1500
        val h = 820
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val pal = palette(dark)
        c.drawColor(pal.bg)

        val splits = a.splits
        val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.muted; textSize = 22f }
        if (splits.isEmpty()) {
            pText.textAlign = Paint.Align.CENTER
            c.drawText(i18n.t("chart.no_splits"), w / 2f, h / 2f, pText)
            return bmp
        }

        val plot = RectF(120f, 70f, w - 50f, h - 100f)
        val fast = splits.minOf { it.paceSecPerKm }
        val maxP = splits.maxOf { it.paceSecPerKm } * 1.15
        val bw = plot.width() / splits.size * 0.62f

        for (idx in splits.indices) {
            val s = splits[idx]
            val cx = plot.left + plot.width() * (idx + 0.5f) / splits.size
            val top = plot.bottom - (s.paceSecPerKm / maxP).toFloat() * plot.height()
            val pBar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor(if (s.paceSecPerKm == fast) "#4C8DFF" else "#7FA9E8")
                alpha = if (s.partial) 140 else 255
            }
            c.drawRoundRect(RectF(cx - bw / 2f, top, cx + bw / 2f, plot.bottom), 6f, 6f, pBar)
            val pVal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pal.fg; textSize = 22f; textAlign = Paint.Align.CENTER
                typeface = if (s.paceSecPerKm == fast) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            }
            c.drawText(MilestoneAnalyzer.fmtPace(s.paceSecPerKm), cx, top - 10f, pVal)
            pText.textAlign = Paint.Align.CENTER
            val kmLbl = i18n.localizeDecimal("%.2g".format(Locale.US, s.km)) + if (s.partial) "*" else ""
            c.drawText(kmLbl, cx, plot.bottom + 34f, pText)
        }
        val avg = splits.map { it.paceSecPerKm }.average()
        val avgY = plot.bottom - (avg / maxP).toFloat() * plot.height()
        val pAvg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.muted; strokeWidth = 2.5f; pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
        }
        c.drawLine(plot.left, avgY, plot.right, avgY, pAvg)
        pText.textAlign = Paint.Align.CENTER
        c.drawText(i18n.t("chart.km_xlabel"), plot.centerX(), plot.bottom + 72f, pText)
        return bmp
    }
}
