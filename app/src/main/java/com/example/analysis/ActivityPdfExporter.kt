package com.example.analysis

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.ShoeItem
import com.example.data.SururuPrefs
import java.io.OutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Multi-page vector + bitmap PDF report exporter using android.graphics.pdf.PdfDocument.
 * Page 1: High-res activity overview + chart PNG + assigned shoe badge.
 * Page 2+: Full Offline Scientific Biomechanics Coach analysis, pillar scores, actionable advice,
 * physiological mechanisms, and peer-reviewed citations.
 */
object ActivityPdfExporter {

    private const val PAGE_W = 595 // A4 width in pt (72 dpi)
    private const val PAGE_H = 842 // A4 height in pt
    private const val MARGIN = 36f

    fun writePdf(
        output: OutputStream,
        activity: ActivityData,
        allActivities: List<ActivityData>,
        prefs: SururuPrefs,
        shoe: ShoeItem?,
        languageCode: String,
        tl: (String, Map<String, Any?>) -> String,
        fmtNum: (Double, Int) -> String,
        fmtInt: (Double) -> String,
        fmtDatetime: (Long) -> String
    ) {
        val doc = PdfDocument()
        try {
            val chartBmp = ActivityReportRenderer.renderPngBitmap(
                a = activity,
                tl = tl,
                fmtNum = fmtNum,
                fmtInt = fmtInt,
                fmtDatetime = fmtDatetime
            )

            // --- PAGE 1: Header + Visual Activity Report ---
            val page1Info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create()
            val page1 = doc.startPage(page1Info)
            val c1 = page1.canvas
            val pHeader = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#115E59")
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val pSub = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#475569")
                textSize = 9.5f
            }
            c1.drawText("Sururu · ${tl("pdf.report_title", emptyMap())}", MARGIN, 30f, pHeader)
            val shoeSuffix = shoe?.let { " · ${tl("shoes.label", emptyMap())}: ${it.name}" } ?: ""
            c1.drawText("${fmtDatetime(activity.inicioLocalSec)}$shoeSuffix", MARGIN, 44f, pSub)

            val availW = PAGE_W - 2f * MARGIN
            val availH = PAGE_H - 60f - MARGIN
            val scale = min(availW / chartBmp.width.toFloat(), availH / chartBmp.height.toFloat())
            val drawW = chartBmp.width * scale
            val drawH = chartBmp.height * scale
            val left = MARGIN + (availW - drawW) / 2f
            val top = 56f
            c1.drawBitmap(
                chartBmp,
                Rect(0, 0, chartBmp.width, chartBmp.height),
                RectF(left, top, left + drawW, top + drawH),
                Paint(Paint.FILTER_BITMAP_FLAG)
            )
            chartBmp.recycle()
            doc.finishPage(page1)

            // --- PAGE 2+: Biomechanics Coach & Literature References ---
            val report = BiomechanicsCoachEngine.analyze(
                activity = activity,
                allActivities = allActivities,
                prefs = prefs,
                languageCode = languageCode,
                translator = tl
            )

            var pageNum = 2
            var currentPage = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
            var canvas = currentPage.canvas
            var y = drawCoachPageHeader(canvas, tl, fmtDatetime(activity.inicioLocalSec))

            fun ensureSpace(needed: Float) {
                if (y + needed > PAGE_H - MARGIN) {
                    doc.finishPage(currentPage)
                    pageNum++
                    currentPage = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
                    canvas = currentPage.canvas
                    y = drawCoachPageHeader(canvas, tl, fmtDatetime(activity.inicioLocalSec))
                }
            }

            // Overall Score + 4 Pillars box
            val boxW = PAGE_W - 2f * MARGIN
            val scoreColor = when {
                report.overallScore >= 82 -> Color.parseColor("#0F766E")
                report.overallScore >= 64 -> Color.parseColor("#B45309")
                else -> Color.parseColor("#B91C1C")
            }
            val pCardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F1F5F9") }
            val pCardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#CBD5E1"); style = Paint.Style.STROKE; strokeWidth = 1f
            }
            canvas.drawRoundRect(RectF(MARGIN, y, MARGIN + boxW, y + 76f), 10f, 10f, pCardBg)
            canvas.drawRoundRect(RectF(MARGIN, y, MARGIN + boxW, y + 76f), 10f, 10f, pCardBorder)

            val pCircle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scoreColor }
            canvas.drawCircle(MARGIN + 36f, y + 38f, 22f, pCircle)
            val pScoreTxt = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = 15f; textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("${report.overallScore}", MARGIN + 36f, y + 43f, pScoreTxt)

            val pBold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A"); textSize = 11f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val pBody = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#334155"); textSize = 9.5f
            }
            val pSmall = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B"); textSize = 8.5f
            }

            canvas.drawText(tl("coach.score_label", emptyMap()), MARGIN + 72f, y + 20f, pBold)

            report.pillars.forEachIndexed { idx, p ->
                val col = idx % 2
                val row = idx / 2
                val px = MARGIN + 72f + col * ((boxW - 84f) / 2f)
                val py = y + 34f + row * 20f
                val key = when (p.pillar) {
                    CoachPillar.IMPACT -> "coach.pillar_impact"
                    CoachPillar.CADENCE -> "coach.pillar_cadence"
                    CoachPillar.ECONOMY -> "coach.pillar_economy"
                    CoachPillar.FATIGUE -> "coach.pillar_fatigue"
                }
                canvas.drawText("${tl(key, emptyMap())}: ${p.score}/100", px, py, pBody)
            }
            y += 90f

            // Coach Insights
            for (insight in report.insights) {
                val accent = when (insight.severity) {
                    InsightSeverity.ALERT -> Color.parseColor("#DC2626")
                    InsightSeverity.CAUTION -> Color.parseColor("#D97706")
                    InsightSeverity.OPTIMAL -> Color.parseColor("#0D9488")
                    InsightSeverity.TIP -> Color.parseColor("#2563EB")
                }
                val textW = (boxW - 24f).roundToInt()
                val titleLayout = StaticLayout.Builder.obtain(insight.title, 0, insight.title.length, pBold, textW).build()
                val findLayout = StaticLayout.Builder.obtain(insight.finding, 0, insight.finding.length, pBody, textW).build()
                val recText = "${tl("coach.how_to_improve", emptyMap())}: ${insight.recommendation}"
                val recLayout = StaticLayout.Builder.obtain(recText, 0, recText.length, pBody, textW).build()
                val mechText = insight.mechanism
                val mechLayout = StaticLayout.Builder.obtain(mechText, 0, mechText.length, pSmall, textW).build()
                val citeText = insight.citations.joinToString("; ") { "${it.authors} (${it.year}) - ${it.publication}" }
                val citeLayout = if (citeText.isNotEmpty()) {
                    StaticLayout.Builder.obtain(citeText, 0, citeText.length, pSmall, textW).build()
                } else null

                val cardH = 16f + titleLayout.height + 6f + findLayout.height + 6f +
                    recLayout.height + 6f + mechLayout.height + (citeLayout?.let { it.height + 6f } ?: 0f) + 12f

                ensureSpace(cardH)

                val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F8FAFC") }
                val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#E2E8F0"); style = Paint.Style.STROKE; strokeWidth = 1f
                }
                val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
                canvas.drawRoundRect(RectF(MARGIN, y, MARGIN + boxW, y + cardH), 8f, 8f, cardBg)
                canvas.drawRoundRect(RectF(MARGIN, y, MARGIN + boxW, y + cardH), 8f, 8f, cardBorder)
                canvas.drawRoundRect(RectF(MARGIN, y, MARGIN + 5f, y + cardH), 3f, 3f, barPaint)

                var cy = y + 12f
                fun drawLayout(layout: StaticLayout) {
                    canvas.save()
                    canvas.translate(MARGIN + 14f, cy)
                    layout.draw(canvas)
                    canvas.restore()
                    cy += layout.height + 6f
                }
                drawLayout(titleLayout)
                drawLayout(findLayout)
                drawLayout(recLayout)
                drawLayout(mechLayout)
                if (citeLayout != null) drawLayout(citeLayout)

                y += cardH + 10f
            }

            doc.finishPage(currentPage)
            doc.writeTo(output)
        } finally {
            doc.close()
        }
    }

    private fun drawCoachPageHeader(canvas: Canvas, tl: (String, Map<String, Any?>) -> String, dateStr: String): Float {
        val pTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#115E59")
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pSub = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 9f
        }
        canvas.drawText(tl("coach.heading", emptyMap()), MARGIN, 34f, pTitle)
        canvas.drawText("${tl("coach.offline_badge", emptyMap())} · $dateStr", MARGIN, 48f, pSub)
        return 62f
    }
}
