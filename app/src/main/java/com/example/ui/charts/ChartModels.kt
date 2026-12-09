package com.example.ui.charts

import androidx.compose.ui.graphics.Color
import com.example.analysis.ActivityData
import com.example.analysis.BiomechanicsCoachEngine
import com.example.analysis.BlockKind
import com.example.analysis.CoachPillar
import com.example.analysis.MilestoneAnalyzer
import com.example.data.SururuPrefs
import com.example.i18n.I18nManager
import com.example.ui.theme.SururuChartColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

enum class ChartMode { OVERLAY, SCATTER }
enum class XAxisMode { TIME, DISTANCE }
enum class SerieKind { NUMERIC, CATEGORICAL }

data class ChartPreset(
    val titleKey: String,
    val mode: ChartMode?,
    val overlaySeries: List<String> = emptyList(),
    val scatterTriple: Triple<String, String, String>? = null,
    val band: Boolean = false
)

data class SerieMeta(
    val key: String,
    val color: Color,
    val kind: SerieKind,
    val invert: Boolean,
    val catKind: String?, // "feet" | "levels" | null
    val decimals: Int
)

data class ChartSerie(
    val key: String,
    val label: String,
    val unit: String,
    val color: Color,
    val y: DoubleArray,
    val kind: SerieKind = SerieKind.NUMERIC,
    val invert: Boolean = false,
    val cats: List<String> = emptyList(),
    val decimals: Int = 1,
    val isBar: Boolean = false,
    val tip: String = ""
) {
    fun fmtValue(v: Double?, i18n: I18nManager): String {
        if (v == null || v.isNaN() || v.isInfinite()) return "—"
        if (kind == SerieKind.CATEGORICAL) {
            val idx = v.roundToInt().coerceIn(0, (cats.size - 1).coerceAtLeast(0))
            return cats.getOrNull(idx) ?: "—"
        }
        if (key == "pace") {
            val s = (v * 60.0).roundToInt()
            return "${s / 60}:%02d /km".format(s % 60)
        }
        val txt = i18n.fmtNum(v, decimals)
        return if (unit.isNotEmpty()) "$txt $unit" else txt
    }

    fun rangeText(i18n: I18nManager): String {
        val ok = y.filter { !it.isNaN() && !it.isInfinite() }
        if (ok.isEmpty()) return i18n.t("chart.no_data_short")
        if (kind == SerieKind.CATEGORICAL) {
            return ok.map { it.roundToInt() }.distinct().sorted()
                .mapNotNull { cats.getOrNull(it) }
                .joinToString("/")
        }
        val lo = ok.min()
        val hi = ok.max()
        val a = if (invert) hi else lo
        val b = if (invert) lo else hi
        return "${fmtValue(a, i18n)} – ${fmtValue(b, i18n)}"
    }
}

object ChartCatalog {
    val SERIES_STATIC = listOf(
        SerieMeta("pace", SururuChartColors.Pace, SerieKind.NUMERIC, invert = true, catKind = null, decimals = 2),
        SerieMeta("speed", SururuChartColors.Speed, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 1),
        SerieMeta("cad", SururuChartColors.Cadence, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 0),
        SerieMeta("stance", SururuChartColors.Stance, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 0),
        SerieMeta("ratio", SururuChartColors.Ratio, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 1),
        SerieMeta("flight", SururuChartColors.Flight, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 0),
        SerieMeta("step", SururuChartColors.Step, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 2),
        SerieMeta("foot", SururuChartColors.Foot, SerieKind.CATEGORICAL, invert = false, catKind = "feet", decimals = 0),
        SerieMeta("impact", SururuChartColors.Impact, SerieKind.CATEGORICAL, invert = false, catKind = "levels", decimals = 0),
        SerieMeta("leg", SururuChartColors.Leg, SerieKind.CATEGORICAL, invert = false, catKind = "levels", decimals = 0),
        SerieMeta("fbw", SururuChartColors.PeakForce, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 2),
        SerieMeta("osc", SururuChartColors.VertOsc, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 1),
        SerieMeta("vratio", SururuChartColors.VertRatio, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 1),
        SerieMeta("fratio", SururuChartColors.FlightRatio, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 2),
        SerieMeta("kvert", SururuChartColors.VertStiff, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 1),
        SerieMeta("kleg", SururuChartColors.LegStiff, SerieKind.NUMERIC, invert = false, catKind = null, decimals = 1)
    )

    val SERIES_KEYS = SERIES_STATIC.map { it.key }
    val SERIES_COLORS = SERIES_STATIC.associate { it.key to it.color }

    val COLOR_KEYS = listOf("nenhum", "foot", "impact", "leg")

    val PRESETS = listOf(
        ChartPreset("preset.custom", null),
        ChartPreset("preset.pace_foot", ChartMode.OVERLAY, overlaySeries = listOf("pace", "foot"), band = true),
        ChartPreset("preset.cad_stance_foot", ChartMode.OVERLAY, overlaySeries = listOf("cad", "stance", "foot"), band = true),
        ChartPreset("preset.impact_leg_pace", ChartMode.OVERLAY, overlaySeries = listOf("pace", "impact", "leg"), band = false),
        ChartPreset("preset.step_cad", ChartMode.OVERLAY, overlaySeries = listOf("step", "cad"), band = false),
        ChartPreset("preset.pace_cad_step", ChartMode.OVERLAY, overlaySeries = listOf("pace", "cad", "step"), band = false),
        ChartPreset("preset.sc_cad_pace", ChartMode.SCATTER, scatterTriple = Triple("cad", "pace", "foot")),
        ChartPreset("preset.sc_stance_pace", ChartMode.SCATTER, scatterTriple = Triple("stance", "pace", "foot")),
        ChartPreset("preset.sc_step_cad", ChartMode.SCATTER, scatterTriple = Triple("step", "cad", "impact")),
        ChartPreset("preset.stiff_osc_pace", ChartMode.OVERLAY, overlaySeries = listOf("pace", "kvert", "osc"), band = false),
        ChartPreset("preset.sc_pace_kvert", ChartMode.SCATTER, scatterTriple = Triple("pace", "kvert", "foot"))
    )

    val LEVEL_COLORS = listOf(
        SururuChartColors.LevelLow,
        SururuChartColors.LevelMid,
        SururuChartColors.LevelHigh
    )

    private val CAT_CODES = mapOf("low" to 0.0, "mid" to 1.0, "high" to 2.0)

    data class HistoryDef(
        val key: String,
        val color: Color,
        val invert: Boolean,
        val decimals: Int,
        val isBar: Boolean,
        val extractor: (ActivityData) -> Double?
    )

    val HISTORY_DEFS = listOf(
        HistoryDef("dist", SururuChartColors.Pace, false, 2, true) { it.distanciaM / 1000.0 },
        HistoryDef("pace", SururuChartColors.Speed, true, 2, false) {
            val sec = it.ritmoCorrendo ?: it.ritmoMedio
            if (sec != null && sec > 0.0) sec / 60.0 else null
        },
        HistoryDef("cad", SururuChartColors.Cadence, false, 0, false) { it.cadCorrida },
        HistoryDef("stance", SururuChartColors.Stance, false, 0, false) { it.contatoMs },
        HistoryDef("step", SururuChartColors.Step, false, 2, false) { it.passoCorrida },
        HistoryDef("flight", SururuChartColors.Flight, false, 0, false) { it.vooMs },
        HistoryDef("heel", SururuChartColors.HeelHistory, false, 0, false) { it.pisada["low"] },
        HistoryDef("toe", SururuChartColors.ToeHistory, false, 0, false) { it.pisada["high"] },
        HistoryDef("imp", SururuChartColors.Impact, false, 0, false) { it.impacto["high"] },
        HistoryDef("leg", SururuChartColors.Leg, false, 0, false) { it.angulo["high"] },
        HistoryDef("kcal", SururuChartColors.Ratio, false, 0, false) { it.calorias },
        HistoryDef("kvert", SururuChartColors.VertStiff, false, 1, false) { it.derivadas.kvert },
        HistoryDef("osc", SururuChartColors.VertOsc, false, 1, false) { it.derivadas.oscCm },
        HistoryDef("vratio", SururuChartColors.VertRatio, false, 1, false) { it.derivadas.vratioPct },
        HistoryDef("coach_score", Color(0xFF0F766E), false, 0, false) { null },
        HistoryDef("pillar_impact", Color(0xFFD1495B), false, 0, false) { null },
        HistoryDef("pillar_cadence", Color(0xFF2563EB), false, 0, false) { null },
        HistoryDef("pillar_economy", Color(0xFFD97706), false, 0, false) { null },
        HistoryDef("pillar_fatigue", Color(0xFF7C3AED), false, 0, false) { null }
    )

    val HISTORY_KEYS = HISTORY_DEFS.map { it.key }
    val HISTORY_COLORS = HISTORY_DEFS.associate { it.key to it.color }

    fun feetLabels(i18n: I18nManager): List<String> =
        listOf(i18n.t("foot.low"), i18n.t("foot.mid"), i18n.t("foot.high"))

    fun levelLabels(i18n: I18nManager): List<String> =
        listOf(i18n.t("level.low"), i18n.t("level.mid"), i18n.t("level.high"))

    data class ActivitySeriesBundle(
        val timeMin: DoubleArray,
        val distKm: DoubleArray,
        val series: Map<String, ChartSerie>
    )

    fun buildActivitySeries(a: ActivityData, i18n: I18nManager): ActivitySeriesBundle {
        val sorted = a.blocks.sortedBy { it.t }
        var cum = 0.0
        val pts = mutableListOf<Triple<Double, Double, com.example.analysis.ActivityBlock>>()
        for (b in sorted) {
            val d = b.dist
            if (b.kind == BlockKind.GAP) {
                cum += d ?: 0.0
                continue
            }
            val x0 = cum
            if (d != null) cum += d
            pts.add(Triple((b.t + b.w / 2.0) / 60.0, (x0 + cum) / 2.0 / 1000.0, b))
        }
        val n = pts.size
        val tArr = DoubleArray(n) { pts[it].first }
        val dArr = DoubleArray(n) { pts[it].second }
        val cols = SERIES_KEYS.associateWith { DoubleArray(n) { Double.NaN } }

        for (idx in 0 until n) {
            val b = pts[idx].third
            val sp = b.speed
            var pace = if (sp != null && sp > 0.3) 1000.0 / sp / 60.0 else null
            if (pace != null && pace > 20.0) pace = null
            cols["pace"]!![idx] = pace ?: Double.NaN
            cols["speed"]!![idx] = if (sp != null) sp * 3.6 else Double.NaN
            cols["cad"]!![idx] = b.cad?.toDouble() ?: Double.NaN
            cols["stance"]!![idx] = b.stance?.toDouble() ?: Double.NaN
            cols["ratio"]!![idx] = b.ratio ?: Double.NaN
            cols["flight"]!![idx] = b.flight ?: Double.NaN
            cols["step"]!![idx] = b.step ?: Double.NaN
            if (b.run == true) {
                cols["foot"]!![idx] = CAT_CODES[b.foot] ?: Double.NaN
                cols["impact"]!![idx] = CAT_CODES[b.impact] ?: Double.NaN
                cols["leg"]!![idx] = CAT_CODES[b.leg] ?: Double.NaN
            }
            cols["fbw"]!![idx] = b.fmaxBw ?: Double.NaN
            cols["osc"]!![idx] = b.oscCm ?: Double.NaN
            cols["vratio"]!![idx] = b.vratioPct ?: Double.NaN
            cols["fratio"]!![idx] = b.flightRatio ?: Double.NaN
            cols["kvert"]!![idx] = b.kvert ?: Double.NaN
            cols["kleg"]!![idx] = b.kleg ?: Double.NaN
        }

        val feet = feetLabels(i18n)
        val levels = levelLabels(i18n)
        val out = SERIES_STATIC.associate { meta ->
            val cats = when (meta.catKind) {
                "feet" -> feet
                "levels" -> levels
                else -> emptyList()
            }
            meta.key to ChartSerie(
                key = meta.key,
                label = i18n.t("series.${meta.key}.label"),
                unit = i18n.t("series.${meta.key}.unit"),
                color = meta.color,
                y = cols[meta.key]!!,
                kind = meta.kind,
                invert = meta.invert,
                cats = cats,
                decimals = meta.decimals,
                isBar = false,
                tip = i18n.t("series.${meta.key}.tip")
            )
        }
        return ActivitySeriesBundle(tArr, dArr, out)
    }

    fun buildHistorySeries(acts: List<ActivityData>, i18n: I18nManager): Pair<DoubleArray, Map<String, ChartSerie>> =
        buildHistorySeries(acts, SururuPrefs(), i18n)

    fun buildHistorySeries(
        acts: List<ActivityData>,
        prefs: SururuPrefs,
        i18n: I18nManager
    ): Pair<DoubleArray, Map<String, ChartSerie>> {
        val x = DoubleArray(acts.size) { it.toDouble() }
        val reports = Array(acts.size) { idx ->
            BiomechanicsCoachEngine.analyze(
                activity = acts[idx],
                allActivities = acts.take(idx + 1),
                prefs = prefs,
                languageCode = i18n.currentCode,
                translator = { k, a -> i18n.t(k, a) }
            )
        }
        val series = HISTORY_DEFS.associate { def ->
            val vals = DoubleArray(acts.size) { idx ->
                when (def.key) {
                    "coach_score" -> reports[idx].overallScore.toDouble()
                    "pillar_impact" -> reports[idx].pillars.firstOrNull { it.pillar == CoachPillar.IMPACT }?.score?.toDouble() ?: Double.NaN
                    "pillar_cadence" -> reports[idx].pillars.firstOrNull { it.pillar == CoachPillar.CADENCE }?.score?.toDouble() ?: Double.NaN
                    "pillar_economy" -> reports[idx].pillars.firstOrNull { it.pillar == CoachPillar.ECONOMY }?.score?.toDouble() ?: Double.NaN
                    "pillar_fatigue" -> reports[idx].pillars.firstOrNull { it.pillar == CoachPillar.FATIGUE }?.score?.toDouble() ?: Double.NaN
                    else -> def.extractor(acts[idx]) ?: Double.NaN
                }
            }
            def.key to ChartSerie(
                key = if (def.key == "pace") "pace" else def.key,
                label = i18n.t("history.${def.key}.label"),
                unit = i18n.t("history.${def.key}.unit"),
                color = def.color,
                y = vals,
                kind = SerieKind.NUMERIC,
                invert = def.invert,
                cats = emptyList(),
                decimals = def.decimals,
                isBar = def.isBar,
                tip = i18n.t("history.chip_tip", mapOf("label" to i18n.t("history.${def.key}.label"), "unit" to i18n.t("history.${def.key}.unit")))
            )
        }
        return x to series
    }

    /**
     * Resamples a selected metric from two activities onto a uniform 0..100% progress axis
     * so two runs of different durations/distances can be cleanly overlaid side-by-side.
     */
    fun buildComparisonPair(
        primary: ActivityData,
        secondary: ActivityData,
        metricKey: String,
        i18n: I18nManager
    ): Pair<DoubleArray, List<ChartSerie>> {
        val b1 = buildActivitySeries(primary, i18n)
        val b2 = buildActivitySeries(secondary, i18n)
        val s1 = b1.series[metricKey] ?: return DoubleArray(0) to emptyList()
        val s2 = b2.series[metricKey] ?: return DoubleArray(0) to emptyList()

        val n = 60
        val pctAxis = DoubleArray(n) { it * 100.0 / (n - 1) }

        fun resample(dArr: DoubleArray, yArr: DoubleArray): DoubleArray {
            if (dArr.isEmpty() || yArr.isEmpty()) return DoubleArray(n) { Double.NaN }
            val maxD = dArr.max().takeIf { it > 1e-6 } ?: return DoubleArray(n) { Double.NaN }
            return DoubleArray(n) { i ->
                val targetFrac = i.toDouble() / (n - 1)
                var bestIdx = -1
                var bestDiff = Double.MAX_VALUE
                for (j in dArr.indices) {
                    if (yArr[j].isNaN()) continue
                    val df = kotlin.math.abs((dArr[j] / maxD) - targetFrac)
                    if (df < bestDiff) {
                        bestDiff = df
                        bestIdx = j
                    }
                }
                if (bestIdx >= 0) yArr[bestIdx] else Double.NaN
            }
        }

        val y1 = resample(b1.distKm, s1.y)
        val y2 = resample(b2.distKm, s2.y)
        val label1 = "${i18n.t("compare.run_a")} (${i18n.fmtDateShort(primary.inicioLocalSec)})"
        val label2 = "${i18n.t("compare.run_b")} (${i18n.fmtDateShort(secondary.inicioLocalSec)})"

        return pctAxis to listOf(
            s1.copy(key = "cmp_a", label = label1, y = y1, color = Color(0xFF0D9488)),
            s2.copy(key = "cmp_b", label = label2, y = y2, color = Color(0xFFF97316))
        )
    }

    fun smoothArray(y: DoubleArray, w: Int): DoubleArray {
        if (w <= 1) return y
        val out = DoubleArray(y.size) { Double.NaN }
        val h = w / 2
        for (i in y.indices) {
            if (y[i].isNaN()) continue
            var sum = 0.0
            var cnt = 0
            val lo = maxOf(0, i - h)
            val hi = minOf(y.lastIndex, i + h)
            for (j in lo..hi) {
                val v = y[j]
                if (!v.isNaN()) {
                    sum += v
                    cnt++
                }
            }
            if (cnt > 0) out[i] = sum / cnt
        }
        return out
    }

    data class MonthBucket(
        val key: String, // YYYY-MM
        val label: String,
        val runKm: Double,
        val walkKm: Double
    )

    fun buildMonthlyBuckets(acts: List<ActivityData>, i18n: I18nManager): List<MonthBucket> {
        if (acts.isEmpty()) return emptyList()
        val sdfYm = SimpleDateFormat("yyyy-MM", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sdfParse = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val map = mutableMapOf<String, Pair<Double, Double>>()
        for (a in acts) {
            val k = sdfYm.format(Date(a.inicioLocalSec * 1000L))
            val cur = map[k] ?: (0.0 to 0.0)
            val km = a.distanciaM / 1000.0
            map[k] = if (a.tipo == "corrida") (cur.first + km to cur.second) else (cur.first to cur.second + km)
        }
        val keys = map.keys.sorted()
        val y0 = keys.first().substring(0, 4).toInt()
        val m0 = keys.first().substring(5, 7).toInt()
        val y1 = keys.last().substring(0, 4).toInt()
        val m1 = keys.last().substring(5, 7).toInt()
        val out = mutableListOf<MonthBucket>()
        var y = y0
        var m = m0
        while (y < y1 || (y == y1 && m <= m1)) {
            val k = "%04d-%02d".format(y, m)
            val pair = map[k] ?: (0.0 to 0.0)
            val dSec = (sdfParse.parse("$k-01")?.time ?: 0L) / 1000L
            out.add(MonthBucket(k, i18n.fmtMonth(dSec), pair.first, pair.second))
            if (m == 12) {
                y++
                m = 1
            } else {
                m++
            }
        }
        return out
    }
}
