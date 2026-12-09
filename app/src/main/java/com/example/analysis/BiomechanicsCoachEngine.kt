package com.example.analysis

import com.example.data.SururuPrefs
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class InsightSeverity { ALERT, CAUTION, OPTIMAL, TIP }

enum class CoachPillar { IMPACT, CADENCE, ECONOMY, FATIGUE }

data class ScientificReference(
    val id: String,
    val authors: String,
    val year: Int,
    val title: String,
    val publication: String
)

data class CoachInsight(
    val id: String,
    val severity: InsightSeverity,
    val pillar: CoachPillar,
    val title: String,
    val metricBadge: String,
    val finding: String,
    val recommendation: String,
    val mechanism: String,
    val citations: List<ScientificReference>
)

data class PillarScore(
    val pillar: CoachPillar,
    val score: Int
)

data class FatigueDriftSummary(
    val halfCountFirst: Int,
    val halfCountSecond: Int,
    val stanceDeltaMs: Double?,
    val cadenceDeltaSpm: Double?,
    val impactHighDeltaPct: Double?,
    val kvertDeltaPct: Double?
)

data class BiomechanicsReport(
    val overallScore: Int,
    val pillars: List<PillarScore>,
    val insights: List<CoachInsight>,
    val drift: FatigueDriftSummary?,
    val isEnglish: Boolean
)

object BiomechanicsCoachEngine {

    val SCIENTIFIC_LIBRARY: List<ScientificReference> = listOf(
        ScientificReference(
            id = "davis2016",
            authors = "Davis IS, Bowser BJ, Mullineaux DR",
            year = 2016,
            title = "Greater vertical impact loading in female runners with medically diagnosed injuries: a prospective investigation",
            publication = "British Journal of Sports Medicine, 50(14):887–892"
        ),
        ScientificReference(
            id = "milner2006",
            authors = "Milner CE, Ferber R, Pollard CD, Hamill J, Davis IS",
            year = 2006,
            title = "Biomechanical factors associated with tibial stress fracture in female runners",
            publication = "Medicine & Science in Sports & Exercise, 38(2):323–328"
        ),
        ScientificReference(
            id = "heiderscheit2011",
            authors = "Heiderscheit BC, Chumanov ES, Michalski MP, Wille CM, Ryan MB",
            year = 2011,
            title = "Effects of step rate manipulation on joint mechanics during running",
            publication = "Medicine & Science in Sports & Exercise, 43(2):296–302"
        ),
        ScientificReference(
            id = "moore2016",
            authors = "Moore IS",
            year = 2016,
            title = "Is There an Economical Running Technique? A Review of Modifiable Biomechanical Factors Affecting Running Economy",
            publication = "Sports Medicine, 46(6):793–807"
        ),
        ScientificReference(
            id = "morin2005",
            authors = "Morin JB, Dalleau G, Kyröläinen H, Jeannin T, Belli A",
            year = 2005,
            title = "A simple method for measuring stiffness during running",
            publication = "Journal of Applied Biomechanics, 21(2):167–180"
        ),
        ScientificReference(
            id = "morin2011",
            authors = "Morin JB, Samozino P, Millet GY",
            year = 2011,
            title = "Changes in running kinematics, kinetics, and spring-mass behavior over a 24-h run",
            publication = "European Journal of Applied Physiology, 111(5):789–799"
        ),
        ScientificReference(
            id = "lieberman2010",
            authors = "Lieberman DE, Venkadesan M, Werbel WA, Daoud AI, D'Andrea S, Davis IS, Mang'eni RO, Pitsiladis Y",
            year = 2010,
            title = "Foot strike patterns and collision forces in habitually barefoot versus shod runners",
            publication = "Nature, 463(7280):531–535"
        ),
        ScientificReference(
            id = "kulmala2013",
            authors = "Kulmala JP, Avela J, Pasanen K, Parkkari J",
            year = 2013,
            title = "Forefoot strikers exhibit lower running-induced knee loading than rearfoot strikers",
            publication = "Medicine & Science in Sports & Exercise, 45(12):2306–2314"
        ),
        ScientificReference(
            id = "novacheck1998",
            authors = "Novacheck TF",
            year = 1998,
            title = "The biomechanics of running",
            publication = "Gait & Posture, 7(1):77–95"
        ),
        ScientificReference(
            id = "daniels2022",
            authors = "Daniels J",
            year = 2022,
            title = "Daniels' Running Formula (4th ed.)",
            publication = "Human Kinetics (Book)"
        ),
        ScientificReference(
            id = "cavanagh1990",
            authors = "Cavanagh PR (Ed.)",
            year = 1990,
            title = "Biomechanics of Distance Running",
            publication = "Human Kinetics (Book)"
        ),
        ScientificReference(
            id = "gabbett2016",
            authors = "Gabbett TJ",
            year = 2016,
            title = "The training-injury prevention paradox: should athletes be training smarter and harder?",
            publication = "British Journal of Sports Medicine, 50(5):273–280"
        ),
        ScientificReference(
            id = "tudorlocke2018",
            authors = "Tudor-Locke C, Han H, Aguiar EJ, Barreira TV, Schuna JM Jr, Kang M, Rowe DA",
            year = 2018,
            title = "How fast is fast enough? Walking cadence (steps/min) as a practical estimate of intensity in adults",
            publication = "British Journal of Sports Medicine, 52(12):776–788"
        )
    )

    private val refMap = SCIENTIFIC_LIBRARY.associateBy { it.id }
    private fun refs(vararg ids: String): List<ScientificReference> = ids.mapNotNull { refMap[it] }

    private fun fmt(v: Double, nd: Int, en: Boolean): String =
        String.format(if (en) Locale.US else Locale("pt", "BR"), "%.${nd}f", v)

    fun analyze(
        activity: ActivityData,
        allActivities: List<ActivityData> = emptyList(),
        prefs: SururuPrefs = SururuPrefs(),
        languageCode: String = "pt-BR",
        translator: ((String, Map<String, Any?>) -> String)? = null
    ): BiomechanicsReport {
        val en = !languageCode.lowercase().startsWith("pt")
        val tr: (String, Map<String, Any?>) -> String = translator ?: { key, args ->
            fallbackString(key, args, en)
        }
        return if (activity.tipo == "corrida") {
            analyzeRun(activity, allActivities, prefs, en, tr)
        } else {
            analyzeWalk(activity, en, tr)
        }
    }

    private fun makeInsight(
        id: String,
        severity: InsightSeverity,
        pillar: CoachPillar,
        metricBadge: String,
        args: Map<String, Any?>,
        citations: List<ScientificReference>,
        tr: (String, Map<String, Any?>) -> String
    ): CoachInsight = CoachInsight(
        id = id,
        severity = severity,
        pillar = pillar,
        title = tr("coach.insight.$id.title", args),
        metricBadge = metricBadge,
        finding = tr("coach.insight.$id.finding", args),
        recommendation = tr("coach.insight.$id.rec", args),
        mechanism = tr("coach.insight.$id.mech", args),
        citations = citations
    )

    private fun analyzeRun(
        a: ActivityData,
        allActs: List<ActivityData>,
        prefs: SururuPrefs,
        en: Boolean,
        tr: (String, Map<String, Any?>) -> String
    ): BiomechanicsReport {
        val insights = mutableListOf<CoachInsight>()
        var impactScore = 88
        var cadenceScore = 88
        var economyScore = 86
        var fatigueScore = 88

        val highImpact = a.impacto["high"] ?: 0.0
        val midImpact = a.impacto["mid"] ?: 0.0
        val lowImpact = a.impacto["low"] ?: 0.0
        val heelPct = a.pisada["low"] ?: 0.0
        val midFootPct = a.pisada["mid"] ?: 0.0
        val foreFootPct = a.pisada["high"] ?: 0.0
        val cad = a.cadCorrida
        val stepM = a.passoCorrida
        val stance = a.contatoMs
        val flight = a.vooMs
        val duty = a.contatoPct
        val dv = a.derivadas

        // 1. Impact loading rate & joint protection (Davis 2016, Milner 2006)
        when {
            highImpact >= 45.0 -> {
                impactScore -= 38
                val pct = highImpact.roundToInt()
                insights.add(
                    makeInsight(
                        id = "impact_very_high",
                        severity = InsightSeverity.ALERT,
                        pillar = CoachPillar.IMPACT,
                        metricBadge = tr("coach.badge.high_impact", mapOf("pct" to pct)),
                        args = mapOf("pct" to pct),
                        citations = refs("davis2016", "milner2006", "heiderscheit2011"),
                        tr = tr
                    )
                )
            }
            highImpact >= 28.0 -> {
                impactScore -= 18
                val pct = highImpact.roundToInt()
                insights.add(
                    makeInsight(
                        id = "impact_moderate_high",
                        severity = InsightSeverity.CAUTION,
                        pillar = CoachPillar.IMPACT,
                        metricBadge = tr("coach.badge.high_impact", mapOf("pct" to pct)),
                        args = mapOf("pct" to pct),
                        citations = refs("davis2016", "cavanagh1990"),
                        tr = tr
                    )
                )
            }
            lowImpact + midImpact >= 75.0 && (a.impacto.values.any { (it ?: 0.0) > 0.0 }) -> {
                impactScore += 6
                val pct = (lowImpact + midImpact).roundToInt()
                insights.add(
                    makeInsight(
                        id = "impact_well_controlled",
                        severity = InsightSeverity.OPTIMAL,
                        pillar = CoachPillar.IMPACT,
                        metricBadge = tr("coach.badge.low_mid", mapOf("pct" to pct)),
                        args = mapOf("pct" to pct),
                        citations = refs("davis2016", "milner2006"),
                        tr = tr
                    )
                )
            }
        }

        // 2. Peak Ground Reaction Force (Fmax/BW)
        if (dv.fmaxBw != null && dv.fmaxBw > 2.65) {
            impactScore -= 12
            val fmax = fmt(dv.fmaxBw, 2, en)
            insights.add(
                makeInsight(
                    id = "fmax_high",
                    severity = InsightSeverity.CAUTION,
                    pillar = CoachPillar.IMPACT,
                    metricBadge = "$fmax ${tr("unit.bw", emptyMap())}",
                    args = mapOf("fmax" to fmax),
                    citations = refs("morin2005", "cavanagh1990"),
                    tr = tr
                )
            )
        }

        // 3. Cadence & Overstriding Geometry (Heiderscheit 2011, Daniels 2022, Lieberman 2010)
        val heightM = if (prefs.altura > 100.0) prefs.altura / 100.0 else null
        val stepHeightRatio = if (stepM != null && heightM != null) stepM / heightM else null
        val zona = a.zona170190 ?: 0.0

        if (cad != null) {
            val cadInt = cad.roundToInt()
            val zonaInt = zona.roundToInt()
            when {
                cad < 166.0 -> {
                    cadenceScore -= 30
                    val targetCad = (cad * 1.06).roundToInt().coerceAtLeast(170)
                    insights.add(
                        makeInsight(
                            id = "cadence_low",
                            severity = InsightSeverity.ALERT,
                            pillar = CoachPillar.CADENCE,
                            metricBadge = "$cadInt ${tr("unit.spm", emptyMap())}",
                            args = mapOf("cad" to cadInt, "zona" to zonaInt, "target" to targetCad),
                            citations = refs("heiderscheit2011", "daniels2022", "lieberman2010"),
                            tr = tr
                        )
                    )
                }
                cad < 171.0 -> {
                    cadenceScore -= 14
                    insights.add(
                        makeInsight(
                            id = "cadence_mild_low",
                            severity = InsightSeverity.CAUTION,
                            pillar = CoachPillar.CADENCE,
                            metricBadge = "$cadInt ${tr("unit.spm", emptyMap())}",
                            args = mapOf("cad" to cadInt),
                            citations = refs("heiderscheit2011", "moore2016"),
                            tr = tr
                        )
                    )
                }
                zona >= 60.0 || (cad in 172.0..192.0) -> {
                    cadenceScore += 6
                    insights.add(
                        makeInsight(
                            id = "cadence_optimal",
                            severity = InsightSeverity.OPTIMAL,
                            pillar = CoachPillar.CADENCE,
                            metricBadge = "$cadInt ${tr("unit.spm", emptyMap())}",
                            args = mapOf("cad" to cadInt, "zona" to zonaInt),
                            citations = refs("heiderscheit2011", "daniels2022"),
                            tr = tr
                        )
                    )
                }
            }
        }

        if (stepHeightRatio != null && stepHeightRatio > 0.78 && highImpact >= 30.0) {
            cadenceScore -= 8
            val stepTxt = fmt(stepM!!, 2, en)
            val ratioPct = (stepHeightRatio * 100.0).roundToInt()
            insights.add(
                makeInsight(
                    id = "stride_height_long",
                    severity = InsightSeverity.CAUTION,
                    pillar = CoachPillar.CADENCE,
                    metricBadge = "$stepTxt m ($ratioPct%)",
                    args = mapOf("step" to stepTxt, "pct" to ratioPct),
                    citations = refs("lieberman2010", "cavanagh1990"),
                    tr = tr
                )
            )
        }

        // 4. Foot Strike Distribution & Joint Load Redistribution (Lieberman 2010, Kulmala 2013)
        when {
            heelPct >= 70.0 -> {
                impactScore -= 12
                val pct = heelPct.roundToInt()
                insights.add(
                    makeInsight(
                        id = "strike_heavy_heel",
                        severity = InsightSeverity.CAUTION,
                        pillar = CoachPillar.IMPACT,
                        metricBadge = tr("coach.badge.heel", mapOf("pct" to pct)),
                        args = mapOf("pct" to pct),
                        citations = refs("kulmala2013", "lieberman2010"),
                        tr = tr
                    )
                )
            }
            foreFootPct >= 65.0 -> {
                val pct = foreFootPct.roundToInt()
                insights.add(
                    makeInsight(
                        id = "strike_heavy_forefoot",
                        severity = InsightSeverity.CAUTION,
                        pillar = CoachPillar.IMPACT,
                        metricBadge = tr("coach.badge.forefoot", mapOf("pct" to pct)),
                        args = mapOf("pct" to pct),
                        citations = refs("kulmala2013", "moore2016"),
                        tr = tr
                    )
                )
            }
            midFootPct >= 50.0 -> {
                val pct = midFootPct.roundToInt()
                insights.add(
                    makeInsight(
                        id = "strike_balanced_mid",
                        severity = InsightSeverity.OPTIMAL,
                        pillar = CoachPillar.IMPACT,
                        metricBadge = tr("coach.badge.midfoot", mapOf("pct" to pct)),
                        args = mapOf("pct" to pct),
                        citations = refs("lieberman2010", "kulmala2013"),
                        tr = tr
                    )
                )
            }
        }

        // 5. Ground Contact Time, Vertical Oscillation & Vertical Ratio (Moore 2016, Morin 2005)
        if (stance != null) {
            val msInt = stance.roundToInt()
            when {
                stance > 280.0 || (duty != null && duty > 42.0) -> {
                    economyScore -= 24
                    val dutyInt = duty?.roundToInt() ?: 0
                    insights.add(
                        makeInsight(
                            id = "contact_prolonged",
                            severity = InsightSeverity.CAUTION,
                            pillar = CoachPillar.ECONOMY,
                            metricBadge = "$msInt ms" + (duty?.let { " · ${it.roundToInt()}%" } ?: ""),
                            args = mapOf("ms" to msInt, "duty" to dutyInt),
                            citations = refs("moore2016", "morin2005"),
                            tr = tr
                        )
                    )
                }
                stance <= 245.0 && (flight ?: 0.0) >= 85.0 -> {
                    economyScore += 8
                    val flInt = flight?.roundToInt() ?: 0
                    insights.add(
                        makeInsight(
                            id = "contact_reactive",
                            severity = InsightSeverity.OPTIMAL,
                            pillar = CoachPillar.ECONOMY,
                            metricBadge = tr("coach.badge.contact_flight", mapOf("ms" to msInt, "flight" to flInt)),
                            args = mapOf("ms" to msInt, "flight" to flInt),
                            citations = refs("moore2016", "morin2005"),
                            tr = tr
                        )
                    )
                }
            }
        }

        if ((dv.oscCm != null && dv.oscCm > 10.5) || (dv.vratioPct != null && dv.vratioPct > 9.5)) {
            economyScore -= 18
            val oscTxt = dv.oscCm?.let { "${fmt(it, 1, en)} cm" } ?: "—"
            val vratioTxt = dv.vratioPct?.let { "${fmt(it, 1, en)}%" } ?: "—"
            val badge = listOfNotNull(
                dv.oscCm?.let { "${fmt(it, 1, en)} cm" },
                dv.vratioPct?.let { "${fmt(it, 1, en)}%" }
            ).joinToString(" · ")
            insights.add(
                makeInsight(
                    id = "vert_osc_high",
                    severity = InsightSeverity.CAUTION,
                    pillar = CoachPillar.ECONOMY,
                    metricBadge = badge,
                    args = mapOf("osc" to oscTxt, "vratio" to vratioTxt),
                    citations = refs("moore2016", "cavanagh1990"),
                    tr = tr
                )
            )
        }

        if (dv.kvert != null && dv.kvert < 20.0) {
            economyScore -= 14
            val kvertTxt = fmt(dv.kvert, 1, en)
            insights.add(
                makeInsight(
                    id = "stiffness_low",
                    severity = InsightSeverity.CAUTION,
                    pillar = CoachPillar.ECONOMY,
                    metricBadge = "$kvertTxt kN/m",
                    args = mapOf("kvert" to kvertTxt),
                    citations = refs("morin2005", "morin2011"),
                    tr = tr
                )
            )
        }

        // 6. Leg Swing Efficiency (Novacheck 1998)
        val lowLeg = a.angulo["low"] ?: 0.0
        if (lowLeg >= 60.0 && (a.ritmoCorrendo ?: 999.0) <= 360.0) {
            economyScore -= 8
            val pct = lowLeg.roundToInt()
            insights.add(
                makeInsight(
                    id = "leg_swing_low",
                    severity = InsightSeverity.TIP,
                    pillar = CoachPillar.ECONOMY,
                    metricBadge = tr("coach.badge.low", mapOf("pct" to pct)),
                    args = mapOf("pct" to pct),
                    citations = refs("novacheck1998"),
                    tr = tr
                )
            )
        }

        // 7. Fatigue Drift (1st half vs 2nd half of running blocks) & Pacing (Morin 2011)
        val drift = computeFatigueDrift(a)
        if (drift != null) {
            val stanceDrift = drift.stanceDeltaMs ?: 0.0
            val cadDrift = drift.cadenceDeltaSpm ?: 0.0
            val kvertDrift = drift.kvertDeltaPct ?: 0.0
            val impactDrift = drift.impactHighDeltaPct ?: 0.0

            val fatigueSignals = (if (stanceDrift >= 14.0) 1 else 0) +
                (if (cadDrift <= -4.5) 1 else 0) +
                (if (kvertDrift <= -8.0) 1 else 0) +
                (if (impactDrift >= 15.0) 1 else 0)

            if (fatigueSignals >= 2 || stanceDrift >= 20.0 || kvertDrift <= -12.0) {
                fatigueScore -= 28
                val parts = buildList {
                    if (stanceDrift >= 10.0) {
                        add(tr("coach.drift.stance", mapOf("ms" to stanceDrift.roundToInt())))
                    }
                    if (cadDrift <= -3.0) {
                        add(tr("coach.drift.cadence", mapOf("cad" to cadDrift.roundToInt())))
                    }
                    if (kvertDrift <= -6.0) {
                        add(tr("coach.drift.stiffness", mapOf("pct" to kvertDrift.roundToInt())))
                    }
                    if (impactDrift >= 10.0) {
                        add(tr("coach.drift.impact", mapOf("pct" to impactDrift.roundToInt())))
                    }
                }.joinToString(" · ").ifEmpty { tr("coach.drift.drop", emptyMap()) }

                insights.add(
                    makeInsight(
                        id = "fatigue_drift",
                        severity = InsightSeverity.CAUTION,
                        pillar = CoachPillar.FATIGUE,
                        metricBadge = parts,
                        args = mapOf("details" to parts),
                        citations = refs("morin2011", "daniels2022"),
                        tr = tr
                    )
                )
            } else if ((a.variacaoRitmo ?: 999.0) <= -4.0 && abs(stanceDrift) < 12.0) {
                fatigueScore += 8
                val diffTxt = fmt(a.variacaoRitmo ?: 0.0, 0, en)
                insights.add(
                    makeInsight(
                        id = "pacing_negative_split",
                        severity = InsightSeverity.OPTIMAL,
                        pillar = CoachPillar.FATIGUE,
                        metricBadge = "$diffTxt s/km",
                        args = mapOf("diff" to diffTxt),
                        citations = refs("morin2011", "daniels2022"),
                        tr = tr
                    )
                )
            }
        }

        // 8. Workload Spike check across recent runs (Gabbett 2016)
        val recentRuns = allActs.filter { it.tipo == "corrida" && it.n < a.n }
            .sortedBy { it.inicioUtcSec }
            .takeLast(8)
        if (recentRuns.size >= 3) {
            val avgDist = recentRuns.map { it.distanciaM }.average()
            if (avgDist > 1000.0 && a.distanciaM > avgDist * 1.45) {
                fatigueScore -= 12
                val pct = (a.distanciaM / avgDist * 100.0).roundToInt()
                val avgKm = fmt(avgDist / 1000.0, 1, en)
                val curKm = fmt(a.distanciaM / 1000.0, 1, en)
                insights.add(
                    makeInsight(
                        id = "workload_spike",
                        severity = InsightSeverity.CAUTION,
                        pillar = CoachPillar.FATIGUE,
                        metricBadge = "$curKm km vs $avgKm km",
                        args = mapOf("pct" to pct, "avgKm" to avgKm),
                        citations = refs("gabbett2016", "milner2006"),
                        tr = tr
                    )
                )
            }
        }

        // 9. Missing weight/height profile hint
        if (prefs.peso <= 0.0 || prefs.altura <= 0.0) {
            insights.add(
                makeInsight(
                    id = "tip_profile_metrics",
                    severity = InsightSeverity.TIP,
                    pillar = CoachPillar.ECONOMY,
                    metricBadge = tr("coach.badge.prefs", emptyMap()),
                    args = emptyMap(),
                    citations = refs("morin2005"),
                    tr = tr
                )
            )
        }

        val ordered = insights.sortedBy {
            when (it.severity) {
                InsightSeverity.ALERT -> 0
                InsightSeverity.CAUTION -> 1
                InsightSeverity.OPTIMAL -> 2
                InsightSeverity.TIP -> 3
            }
        }

        val pImpact = impactScore.coerceIn(25, 100)
        val pCad = cadenceScore.coerceIn(25, 100)
        val pEcon = economyScore.coerceIn(25, 100)
        val pFatigue = fatigueScore.coerceIn(25, 100)
        val overall = ((pImpact * 0.30) + (pCad * 0.25) + (pEcon * 0.25) + (pFatigue * 0.20)).roundToInt()

        return BiomechanicsReport(
            overallScore = overall.coerceIn(20, 100),
            pillars = listOf(
                PillarScore(CoachPillar.IMPACT, pImpact),
                PillarScore(CoachPillar.CADENCE, pCad),
                PillarScore(CoachPillar.ECONOMY, pEcon),
                PillarScore(CoachPillar.FATIGUE, pFatigue)
            ),
            insights = ordered,
            drift = drift,
            isEnglish = en
        )
    }

    private fun analyzeWalk(
        a: ActivityData,
        en: Boolean,
        tr: (String, Map<String, Any?>) -> String
    ): BiomechanicsReport {
        val insights = mutableListOf<CoachInsight>()
        val cad = a.cadCaminhada ?: 0.0
        val highImpact = a.impacto["high"] ?: 0.0
        var cadScore = 82
        var impactScore = 92

        val cadInt = cad.roundToInt()
        if (cad in 1.0..94.0) {
            cadScore = 64
            insights.add(
                makeInsight(
                    id = "walk_cadence_low",
                    severity = InsightSeverity.TIP,
                    pillar = CoachPillar.CADENCE,
                    metricBadge = "$cadInt ${tr("unit.spm", emptyMap())}",
                    args = mapOf("cad" to cadInt),
                    citations = refs("tudorlocke2018"),
                    tr = tr
                )
            )
        } else if (cad >= 100.0) {
            cadScore = 95
            insights.add(
                makeInsight(
                    id = "walk_brisk_optimal",
                    severity = InsightSeverity.OPTIMAL,
                    pillar = CoachPillar.CADENCE,
                    metricBadge = "$cadInt ${tr("unit.spm", emptyMap())}",
                    args = mapOf("cad" to cadInt),
                    citations = refs("tudorlocke2018"),
                    tr = tr
                )
            )
        }

        if (highImpact >= 30.0) {
            impactScore = 66
            val pct = highImpact.roundToInt()
            insights.add(
                makeInsight(
                    id = "walk_impact_high",
                    severity = InsightSeverity.CAUTION,
                    pillar = CoachPillar.IMPACT,
                    metricBadge = tr("coach.badge.high", mapOf("pct" to pct)),
                    args = mapOf("pct" to pct),
                    citations = refs("novacheck1998"),
                    tr = tr
                )
            )
        }

        val overall = ((impactScore + cadScore + 85 + 88) / 4.0).roundToInt()
        return BiomechanicsReport(
            overallScore = overall.coerceIn(30, 100),
            pillars = listOf(
                PillarScore(CoachPillar.IMPACT, impactScore),
                PillarScore(CoachPillar.CADENCE, cadScore),
                PillarScore(CoachPillar.ECONOMY, 85),
                PillarScore(CoachPillar.FATIGUE, 88)
            ),
            insights = insights,
            drift = null,
            isEnglish = en
        )
    }

    fun computeFatigueDrift(a: ActivityData): FatigueDriftSummary? {
        val runBlocks = a.blocks.filter { it.kind == BlockKind.REC && it.run == true }
        if (runBlocks.size < 6) return null
        val mid = runBlocks.size / 2
        val first = runBlocks.take(mid)
        val second = runBlocks.drop(mid)

        fun avgDouble(list: List<ActivityBlock>, sel: (ActivityBlock) -> Double?): Double? {
            val vals = list.mapNotNull(sel)
            return if (vals.isNotEmpty()) vals.average() else null
        }

        fun pctHighImpact(list: List<ActivityBlock>): Double? {
            val valid = list.filter { it.impact == "low" || it.impact == "mid" || it.impact == "high" }
            if (valid.isEmpty()) return null
            return 100.0 * valid.count { it.impact == "high" } / valid.size.toDouble()
        }

        val s1 = avgDouble(first) { it.stance?.toDouble() }
        val s2 = avgDouble(second) { it.stance?.toDouble() }
        val c1 = avgDouble(first) { it.cad?.toDouble() }
        val c2 = avgDouble(second) { it.cad?.toDouble() }
        val i1 = pctHighImpact(first)
        val i2 = pctHighImpact(second)
        val k1 = avgDouble(first) { it.kvert }
        val k2 = avgDouble(second) { it.kvert }

        return FatigueDriftSummary(
            halfCountFirst = first.size,
            halfCountSecond = second.size,
            stanceDeltaMs = if (s1 != null && s2 != null) s2 - s1 else null,
            cadenceDeltaSpm = if (c1 != null && c2 != null) c2 - c1 else null,
            impactHighDeltaPct = if (i1 != null && i2 != null) i2 - i1 else null,
            kvertDeltaPct = if (k1 != null && k2 != null && k1 > 0.0) 100.0 * (k2 - k1) / k1 else null
        )
    }

    // Fallback translator used only in headless JVM tests where no Android AssetManager / I18nManager is passed.
    private fun fallbackString(key: String, args: Map<String, Any?>, en: Boolean): String {
        val map = if (en) EN_FALLBACK else PT_FALLBACK
        var txt = map[key] ?: EN_FALLBACK[key] ?: key
        for ((k, v) in args) {
            txt = txt.replace("{$k}", v?.toString() ?: "")
        }
        return txt
    }

    private val EN_FALLBACK = mapOf(
        "unit.spm" to "spm",
        "unit.bw" to "BW",
        "coach.badge.high_impact" to "{pct}% high impact",
        "coach.badge.low_mid" to "{pct}% low/mid",
        "coach.badge.heel" to "{pct}% heel",
        "coach.badge.forefoot" to "{pct}% forefoot",
        "coach.badge.midfoot" to "{pct}% midfoot",
        "coach.badge.contact_flight" to "{ms} ms · {flight} ms flight",
        "coach.badge.low" to "{pct}% low",
        "coach.badge.prefs" to "Preferences",
        "coach.badge.high" to "{pct}% high",
        "coach.drift.stance" to "+{ms} ms stance",
        "coach.drift.cadence" to "{cad} spm cadence",
        "coach.drift.stiffness" to "{pct}% stiffness",
        "coach.drift.impact" to "+{pct}% high impact",
        "coach.drift.drop" to "2nd half drop",
        "coach.insight.impact_very_high.title" to "Very high foot-strike impact load",
        "coach.insight.impact_very_high.finding" to "You ran with high ground-impact rate during {pct}% of the workout.",
        "coach.insight.impact_very_high.rec" to "Raise cadence by +5% to +7% and land underneath your hips.",
        "coach.insight.impact_very_high.mech" to "High vertical impact loading rates predict overuse injuries.",
        "coach.insight.impact_well_controlled.title" to "Well-attenuated ground impact",
        "coach.insight.impact_well_controlled.finding" to "{pct}% stayed in low/mid impact zones.",
        "coach.insight.impact_well_controlled.rec" to "Keep this light touch-down feel.",
        "coach.insight.impact_well_controlled.mech" to "Lower impact loading protects bone and cartilage.",
        "coach.insight.cadence_low.title" to "Low running cadence (possible overstriding)",
        "coach.insight.cadence_low.finding" to "Cadence averaged {cad} spm ({zona}% in 170-190 spm).",
        "coach.insight.cadence_low.rec" to "Aim near {target} spm (+5-7%) with lighter steps.",
        "coach.insight.cadence_low.mech" to "Higher step rate reduces knee/hip joint energy absorption.",
        "coach.insight.cadence_optimal.title" to "Efficient cadence zone achieved",
        "coach.insight.cadence_optimal.finding" to "Cadence averaged {cad} spm ({zona}% in 170-190 spm).",
        "coach.insight.cadence_optimal.rec" to "Maintain this natural turnover.",
        "coach.insight.cadence_optimal.mech" to "Efficient turnover reduces braking impulse.",
        "coach.insight.strike_heavy_forefoot.title" to "High forefoot strike exposure",
        "coach.insight.strike_heavy_forefoot.finding" to "{pct}% forefoot strike increases calf/Achilles demand.",
        "coach.insight.strike_heavy_forefoot.rec" to "Include slow eccentric calf heel-drops.",
        "coach.insight.strike_heavy_forefoot.mech" to "Forefoot running shifts load from knee to Achilles tendon."
    )

    private val PT_FALLBACK = mapOf(
        "unit.spm" to "ppm",
        "unit.bw" to "PC",
        "coach.badge.high_impact" to "{pct}% impacto alto",
        "coach.badge.low_mid" to "{pct}% baixo/médio",
        "coach.badge.heel" to "{pct}% calcanhar",
        "coach.badge.forefoot" to "{pct}% antepé",
        "coach.badge.midfoot" to "{pct}% médio",
        "coach.badge.contact_flight" to "{ms} ms · {flight} ms voo",
        "coach.badge.low" to "{pct}% baixo",
        "coach.badge.prefs" to "Preferências",
        "coach.badge.high" to "{pct}% alto",
        "coach.drift.stance" to "+{ms} ms no contato",
        "coach.drift.cadence" to "{cad} ppm na cadência",
        "coach.drift.stiffness" to "{pct}% na rigidez",
        "coach.drift.impact" to "+{pct}% impacto alto",
        "coach.drift.drop" to "queda na 2ª metade",
        "coach.insight.impact_very_high.title" to "Impacto muito forte nas pisadas",
        "coach.insight.impact_very_high.finding" to "Você exercitou com impacto muito forte em {pct}% da corrida.",
        "coach.insight.impact_very_high.rec" to "Aumente a cadência em +5% a +7% e aterrisse sob o quadril.",
        "coach.insight.impact_very_high.mech" to "Altas taxas de carga vertical predizem lesões por sobrecarga.",
        "coach.insight.impact_well_controlled.title" to "Impacto bem controlado nas pisadas",
        "coach.insight.impact_well_controlled.finding" to "{pct}% ficou em impacto baixo ou médio.",
        "coach.insight.impact_well_controlled.rec" to "Mantenha essa pisada leve.",
        "coach.insight.impact_well_controlled.mech" to "Baixas taxas de impacto protegem ossos e articulações.",
        "coach.insight.cadence_low.title" to "Cadência baixa (risco de overstriding)",
        "coach.insight.cadence_low.finding" to "Cadência média de {cad} ppm ({zona}% em 170-190 ppm).",
        "coach.insight.cadence_low.rec" to "Busque ~{target} ppm com passos mais curtos.",
        "coach.insight.cadence_low.mech" to "Elevar a cadência reduz a carga no joelho e quadril.",
        "coach.insight.cadence_optimal.title" to "Cadência dentro da faixa eficiente",
        "coach.insight.cadence_optimal.finding" to "Cadência média de {cad} ppm ({zona}% em 170-190 ppm).",
        "coach.insight.cadence_optimal.rec" to "Preserve essa cadência base.",
        "coach.insight.cadence_optimal.mech" to "Reduz o impulso de frenagem a cada passo.",
        "coach.insight.strike_heavy_forefoot.title" to "Alto predomínio de antepé",
        "coach.insight.strike_heavy_forefoot.finding" to "{pct}% no antepé exige mais do tendão de Aquiles.",
        "coach.insight.strike_heavy_forefoot.rec" to "Inclua fortalecimento excêntrico de panturrilha.",
        "coach.insight.strike_heavy_forefoot.mech" to "Pisada no antepé concentra carga no tendão de Aquiles."
    )
}
