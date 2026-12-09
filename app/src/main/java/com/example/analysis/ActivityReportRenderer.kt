package com.example.analysis

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Renders the full high-resolution PNG activity report matching render_activity() in milestone_pod.py:
 * title & legend, speed/foot-strike profile, cadence (170-190 zone), ground contact + flight time,
 * step length, strike/impact/leg distributions, speed histogram, km splits, and summary cards.
 */
object ActivityReportRenderer {

    private val FOOT_COLOR = mapOf(
        "low" to Color.parseColor("#D1495B"),
        "mid" to Color.parseColor("#EDAE49"),
        "high" to Color.parseColor("#00798C")
    )
    private val WALK_COLOR = Color.parseColor("#B8C0CC")
    private val INK = Color.parseColor("#1F2430")
    private val SOFT = Color.parseColor("#6B7385")
    private val GRID = Color.parseColor("#E6E8EE")

    fun renderPngBitmap(
        a: ActivityData,
        tl: (String, Map<String, Any?>) -> String,
        fmtNum: (Double, Int) -> String,
        fmtInt: (Double) -> String,
        fmtDatetime: (Long) -> String
    ): Bitmap {
        val W = 1540
        val H = 2120
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)

        val left = 108f
        val right = W - 108f
        val contentW = right - left

        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK; textSize = 38f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = SOFT; textSize = 21f
        }
        val pHead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK; textSize = 18f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pSmall = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = SOFT; textSize = 14f
        }
        val pAxis = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GRID; strokeWidth = 1.5f
        }

        // Title & Subtitle
        val kindStr = tl(if (a.tipo == "corrida") "kind.run.title" else "kind.walk.title", emptyMap())
        c.drawText("$kindStr · ${fmtDatetime(a.inicioLocalSec)}", left, 68f, pTitle)
        val sub = tl(
            "img.subtitle",
            mapOf(
                "km" to fmtNum(a.distanciaM / 1000.0, 2),
                "dur" to MilestoneAnalyzer.fmtDur(a.totalS),
                "pace" to MilestoneAnalyzer.fmtPace(a.ritmoMedio)
            )
        )
        c.drawText(sub, left, 102f, pSub)

        // Legend top-right
        val legItems = listOf(
            FOOT_COLOR["low"]!! to tl("foot.low", emptyMap()),
            FOOT_COLOR["mid"]!! to tl("foot.mid", emptyMap()),
            FOOT_COLOR["high"]!! to tl("foot.high", emptyMap()),
            WALK_COLOR to tl("img.legend_walk", emptyMap())
        )
        var ly = 42f
        val pBox = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((col, lbl) in legItems) {
            pBox.color = col
            c.drawRoundRect(RectF(right - 220f, ly - 13f, right - 196f, ly + 3f), 4f, 4f, pBox)
            c.drawText(lbl, right - 188f, ly, pSmall)
            ly += 22f
        }

        val totalMin = max(a.totalS / 60.0, 1.0).toFloat()
        val bl = a.blocks
        val rec = bl.filter { it.kind == BlockKind.REC }
        fun colorOf(b: ActivityBlock): Int =
            if (b.run == true) FOOT_COLOR[b.foot] ?: WALK_COLOR else WALK_COLOR

        // 1. Profile chart
        val profTop = 155f
        val profBot = 470f
        c.drawText(tl("img.profile_title", emptyMap()), left, profTop - 14f, pHead)
        val speeds = bl.mapNotNull { it.speed?.let { s -> s * 3.6 } }
        val ymax = ((speeds.maxOrNull() ?: 8.0).coerceAtLeast(8.0) * 1.18).toFloat()
        for (tick in listOf(4f, 8f, 12f, 16f, 20f)) {
            if (tick <= ymax) {
                val ty = profBot - (tick / ymax) * (profBot - profTop)
                c.drawLine(left, ty, right, ty, pAxis)
                c.drawText("${tick.toInt()}", right + 10f, ty + 5f, pSmall)
            }
        }
        for (b in bl) {
            val x0 = left + ((b.t / 60.0).toFloat() / totalMin) * contentW
            val x1 = left + (((b.t + b.w) / 60.0).toFloat() / totalMin) * contentW
            val sp = ((b.speed ?: 0.0) * 3.6).toFloat()
            if (sp > 0f) {
                val topY = profBot - (sp / ymax) * (profBot - profTop)
                pBox.color = if (b.kind == BlockKind.GAP) Color.parseColor("#E8EAEE") else colorOf(b)
                c.drawRect(x0, topY, max(x0 + 1.5f, x1 - 1f), profBot, pBox)
            }
        }
        // Splits vertical markers
        val pDash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK; alpha = 140; strokeWidth = 1.5f
            pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)
        }
        for (s in a.splits) {
            if (!s.partial) {
                val sx = left + ((s.xSec / 60.0).toFloat() / totalMin) * contentW
                c.drawLine(sx, profTop, sx, profBot, pDash)
                c.drawText("${s.km.toInt()} km", sx - 16f, profTop + 16f, pSmall)
            }
        }

        // Helper for time series panels
        fun drawLinePanel(
            top: Float,
            bot: Float,
            title: String,
            extractor: (ActivityBlock) -> Double?,
            band: Pair<Double, Double>? = null,
            secondaryExtractor: ((ActivityBlock) -> Double?)? = null
        ) {
            c.drawText(title, left, top - 12f, pHead)
            val pts = rec.mapNotNull { b -> extractor(b)?.let { b to it } }
            val secPts = if (secondaryExtractor != null) rec.mapNotNull { b -> secondaryExtractor(b)?.let { b to it } } else emptyList()
            val allVals = pts.map { it.second } + secPts.map { it.second } +
                (band?.let { listOf(it.first, it.second) } ?: emptyList())
            if (allVals.isEmpty()) {
                c.drawRect(left, top, right, bot, pAxis)
                c.drawText(tl("img.no_data", emptyMap()), left + contentW * 0.45f, (top + bot) / 2f, pSmall)
                return
            }
            val lo = (allVals.min() * 0.92).toFloat()
            val hi = (allVals.max() * 1.08).coerceAtLeast(lo.toDouble() + 1.0).toFloat()
            fun yOf(v: Double): Float = bot - ((v.toFloat() - lo) / (hi - lo)) * (bot - top)

            c.drawLine(left, top, right, top, pAxis)
            c.drawLine(left, (top + bot) / 2f, right, (top + bot) / 2f, pAxis)
            c.drawLine(left, bot, right, bot, pAxis)
            c.drawText(fmtNum(hi.toDouble(), 1), left - 58f, top + 12f, pSmall)
            c.drawText(fmtNum(lo.toDouble(), 1), left - 58f, bot, pSmall)

            if (band != null) {
                val bPaint = Paint().apply { color = Color.parseColor("#5BB381"); alpha = 35 }
                c.drawRect(left, yOf(band.second), right, yOf(band.first), bPaint)
            }

            val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#9AA3B2"); strokeWidth = 2.2f
            }
            for (k in 0 until pts.size - 1) {
                val (b0, v0) = pts[k]
                val (b1, v1) = pts[k + 1]
                if (b1.t - (b0.t + b0.w) <= 150.0) {
                    val x0 = left + (((b0.t + b0.w / 2.0).toFloat()) / totalMin) * contentW
                    val x1 = left + (((b1.t + b1.w / 2.0).toFloat()) / totalMin) * contentW
                    c.drawLine(x0, yOf(v0), x1, yOf(v1), lineP)
                }
            }
            for ((b, v) in pts) {
                val px = left + (((b.t + b.w / 2.0).toFloat()) / totalMin) * contentW
                pBox.color = colorOf(b)
                c.drawCircle(px, yOf(v), 5f, pBox)
            }
            if (secPts.isNotEmpty()) {
                val secP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#7A5BB3"); strokeWidth = 2.5f
                    pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
                }
                for (k in 0 until secPts.size - 1) {
                    val (b0, v0) = secPts[k]
                    val (b1, v1) = secPts[k + 1]
                    if (b1.t - (b0.t + b0.w) <= 150.0) {
                        val x0 = left + (((b0.t + b0.w / 2.0).toFloat()) / totalMin) * contentW
                        val x1 = left + (((b1.t + b1.w / 2.0).toFloat()) / totalMin) * contentW
                        c.drawLine(x0, yOf(v0), x1, yOf(v1), secP)
                    }
                }
            }
        }

        drawLinePanel(535f, 675f, tl("img.cadence_title", emptyMap()), { it.cad?.toDouble() }, band = 170.0 to 190.0)
        drawLinePanel(740f, 880f, tl("img.contact_title", emptyMap()), { it.stance?.toDouble() }, secondaryExtractor = { it.flight })
        drawLinePanel(945f, 1085f, tl("img.step_title", emptyMap()), { it.step })

        // Distributions + Speed histogram + Splits row
        val distTop = 1155f
        val colW = (contentW - 60f) / 3f
        // Dist bars
        c.drawText(tl("img.dist_title", emptyMap()), left, distTop - 12f, pHead)
        val distRows = listOf(
            Triple(tl("img.row_strike", emptyMap()), a.pisada, listOf(FOOT_COLOR["low"]!!, FOOT_COLOR["mid"]!!, FOOT_COLOR["high"]!!)),
            Triple(tl("img.row_impact", emptyMap()), a.impacto, listOf(Color.parseColor("#BFD7EA"), Color.parseColor("#6FA3D0"), Color.parseColor("#2B6CB0"))),
            Triple(tl("img.row_leg", emptyMap()), a.angulo, listOf(Color.parseColor("#D9CFE8"), Color.parseColor("#A48CCB"), Color.parseColor("#6D4FA3")))
        )
        distRows.forEachIndexed { idx, (lbl, map, cols) ->
            val y = distTop + idx * 54f
            c.drawText(lbl, left, y + 20f, pSmall)
            val barL = left + 90f
            val barW = colW - 95f
            var curX = barL
            listOf("low", "mid", "high").forEachIndexed { ci, key ->
                val pct = (map[key] ?: 0.0).toFloat()
                val segW = barW * (pct / 100f)
                pBox.color = cols[ci]
                c.drawRect(curX, y, curX + segW, y + 32f, pBox)
                if (pct >= 12f) {
                    val pPct = Paint(pSmall).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }
                    c.drawText("${pct.roundToInt()}%", curX + segW / 2f, y + 21f, pPct)
                }
                curX += segW
            }
        }

        // Speed Histogram
        val histL = left + colW + 30f
        c.drawText(tl("img.speed_hist_title", emptyMap()), histL, distTop - 12f, pHead)
        val vs = rec.mapNotNull { b -> b.speed?.let { (it * 3.6) to b } }
        if (vs.isNotEmpty()) {
            val loSp = vs.minOf { it.first }.toInt()
            val hiSp = vs.maxOf { it.first }.toInt() + 1
            val nBins = max(1, hiSp - loSp)
            val bins = DoubleArray(nBins)
            for ((v, b) in vs) {
                val bi = min(max(0, v.toInt() - loSp), nBins - 1)
                bins[bi] += b.time / 60.0
            }
            val maxMin = max(1.0, bins.max())
            val bw = colW / nBins
            bins.forEachIndexed { i, mins ->
                val bh = ((mins / maxMin) * 140.0).toFloat()
                pBox.color = Color.parseColor("#3B6FB6")
                val bx = histL + i * bw
                c.drawRect(bx + 2f, distTop + 160f - bh, bx + bw - 2f, distTop + 160f, pBox)
                if (nBins <= 10 || i % 2 == 0) {
                    c.drawText("${loSp + i}", bx + bw * 0.25f, distTop + 178f, pSmall)
                }
            }
        }

        // Splits bars
        val spL = left + (colW + 30f) * 2f
        c.drawText(tl("img.splits_title", emptyMap()), spL, distTop - 12f, pHead)
        val sp = a.splits
        if (sp.isNotEmpty()) {
            val sv = sp.map { if (it.paceSecPerKm > 0) 3600.0 / it.paceSecPerKm else 0.0 }
            val maxSv = max(1.0, sv.max())
            val bw = colW / sp.size
            sp.forEachIndexed { i, s ->
                val bh = ((sv[i] / maxSv) * 140.0).toFloat()
                pBox.color = if (s.partial) Color.parseColor("#9AA3B2") else Color.parseColor("#3B6FB6")
                val bx = spL + i * bw
                c.drawRect(bx + 3f, distTop + 160f - bh, bx + bw - 3f, distTop + 160f, pBox)
                c.drawText(MilestoneAnalyzer.fmtPace(s.paceSecPerKm), bx + 2f, distTop + 152f - bh, pSmall)
            }
        } else {
            c.drawText(tl("img.under_1km", emptyMap()), spL + 40f, distTop + 80f, pSmall)
        }

        // Cards grid (4 rows x 6 cols)
        val cardsTop = 1410f
        val cardW = contentW / 6f - 10f
        val cardH = 128f
        val pCardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F5F6F9") }
        val pCardEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E1E4EC"); style = Paint.Style.STROKE; strokeWidth = 1.5f
        }
        val pCardVal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK; textSize = 27f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        fun drawCard(col: Int, row: Int, label: String, value: String, color: Int? = null, span: Int = 1) {
            val x0 = left + col * (contentW / 6f)
            val y0 = cardsTop + row * (cardH + 14f)
            val w = cardW * span + (span - 1) * 10f
            val r = RectF(x0, y0, x0 + w, y0 + cardH)
            c.drawRoundRect(r, 12f, 12f, pCardBg)
            c.drawRoundRect(r, 12f, 12f, pCardEdge)
            if (color != null) {
                pBox.color = color
                c.drawRoundRect(RectF(x0, y0, x0 + 10f, y0 + cardH), 6f, 6f, pBox)
            }
            c.drawText(value, x0 + 22f, y0 + 62f, pCardVal)
            c.drawText(label, x0 + 22f, y0 + 100f, pSmall)
        }

        fun pct(v: Double?) = v?.let { "%.0f%%".format(it) } ?: "—"
        fun num(v: Double?, nd: Int = 0) = v?.let { fmtNum(it, nd) } ?: "—"
        val walkMode = a.cadCorrida == null
        val ws = if (walkMode) ".walk" else ""

        drawCard(0, 0, tl("img.card_total_time", emptyMap()), MilestoneAnalyzer.fmtDur(a.totalS))
        drawCard(1, 0, tl("img.card_moving", emptyMap()), MilestoneAnalyzer.fmtDur(a.movimentoS))
        drawCard(2, 0, tl("img.card_distance", emptyMap()) + " · km", fmtNum(a.distanciaM / 1000.0, 2))
        drawCard(3, 0, tl("img.card_pace", emptyMap()), MilestoneAnalyzer.fmtPace(a.ritmoMedio))
        drawCard(4, 0, tl("img.card_pace_run", emptyMap()), MilestoneAnalyzer.fmtPace(a.ritmoCorrendo))
        drawCard(5, 0, tl("img.card_pace_walk", emptyMap()), MilestoneAnalyzer.fmtPace(a.ritmoCaminhando))

        drawCard(0, 1, tl("img.card_cadence$ws", emptyMap()), num(if (walkMode) a.cadCaminhada else a.cadCorrida))
        drawCard(1, 1, tl("img.card_contact$ws", emptyMap()) + " · ms", num(if (walkMode) a.contatoMsCam else a.contatoMs))
        drawCard(2, 1, tl("img.card_flight", emptyMap()) + " · ms", num(a.vooMs))
        drawCard(3, 1, tl("img.card_step$ws", emptyMap()) + " · m", num(if (walkMode) a.passoCaminhada else a.passoCorrida, 2))
        drawCard(4, 1, tl("img.card_ratio$ws", emptyMap()), pct(if (walkMode) a.contatoPctCam else a.contatoPct))
        drawCard(5, 1, tl("img.card_steps_est", emptyMap()), fmtInt(a.passosEstimados))

        drawCard(0, 2, tl("img.card_heel", emptyMap()), pct(a.pisada["low"]), FOOT_COLOR["low"], span = 2)
        drawCard(2, 2, tl("img.card_mid", emptyMap()), pct(a.pisada["mid"]), FOOT_COLOR["mid"], span = 2)
        drawCard(4, 2, tl("img.card_toe", emptyMap()), pct(a.pisada["high"]), FOOT_COLOR["high"], span = 2)

        drawCard(0, 3, tl("img.card_zone", emptyMap()), pct(a.zona170190))
        drawCard(1, 3, tl("img.card_stability", emptyMap()), a.cvRitmo?.let { "±${it.roundToInt()}%" } ?: "—")
        drawCard(2, 3, tl("img.card_half", emptyMap()), a.variacaoRitmo?.let { "${if (it >= 0) "+" else ""}${it.roundToInt()} s/km" } ?: "—")
        drawCard(3, 3, tl("img.card_time_run", emptyMap()), "${a.minCorrida.roundToInt()} min")
        drawCard(4, 3, tl("img.card_time_walk", emptyMap()), "${a.minCaminhada.roundToInt()} min")
        drawCard(
            5, 3,
            if (a.calorias == null) tl("img.card_energy_need_weight", emptyMap()) else tl("img.card_energy", emptyMap()),
            a.calorias?.let { "${it.roundToInt()} kcal" } ?: "—"
        )

        c.drawText(tl("img.footnote1", emptyMap()), left, 2030f, pSmall)
        c.drawText(tl("img.footnote2", emptyMap()), left, 2056f, pSmall)
        return bmp
    }
}
