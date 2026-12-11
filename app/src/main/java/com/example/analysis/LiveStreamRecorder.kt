package com.example.analysis

import com.example.pod.MilestoneProtocol
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class LiveRecordedPoint(
    val timestampMs: Long,
    val cadence: Int,
    val speedMs: Double,
    val podDistanceM: Double? = null,
    val stanceMs: Int? = null,
    val footStrike: String? = null,
    val rateOfImpact: String? = null,
    val legAngle: String? = null
)

object LiveStreamRecorder {

    /**
     * Computes incremental cumulative meters for UI display while streaming.
     */
    fun estimateTotalDistanceM(points: List<LiveRecordedPoint>): Double {
        if (points.isEmpty()) return 0.0
        var total = 0.0
        var prevPodDist = points.first().podDistanceM
        var prevMs = points.first().timestampMs
        for (i in points.indices) {
            val p = points[i]
            val dtSec = if (i == 0) 1.0 else ((p.timestampMs - prevMs).coerceIn(100L, 10_000L) / 1000.0)
            val podDelta = if (p.podDistanceM != null && prevPodDist != null && p.podDistanceM >= prevPodDist) {
                p.podDistanceM - prevPodDist
            } else {
                null
            }
            val d = when {
                podDelta != null && podDelta > 0.0 && podDelta <= MilestoneAnalyzer.MAX_SPEED_MS * dtSec * 2.0 -> podDelta
                p.speedMs > 0.0 -> p.speedMs.coerceAtMost(MilestoneAnalyzer.MAX_SPEED_MS) * dtSec
                else -> 0.0
            }
            total += d
            if (p.podDistanceM != null) prevPodDist = p.podDistanceM
            prevMs = p.timestampMs
        }
        return total
    }

    /**
     * Converts captured BLE RSC + extension packets from Live Monitor into a complete [ActivityData]
     * ready for both [MilestoneExporters.buildTcx] and [MilestoneFit.buildFit].
     */
    fun buildActivityData(
        points: List<LiveRecordedPoint>,
        fusoHours: Double,
        pesoKg: Double?,
        alturaCm: Double?
    ): ActivityData? {
        if (points.isEmpty()) return null
        val sorted = points.sortedBy { it.timestampMs }
        val startMs = sorted.first().timestampMs
        val inicioUtcSec = startMs / 1000L
        val baseTs2000 = (inicioUtcSec - MilestoneProtocol.EPOCH_2000_SEC).coerceAtLeast(0L)

        var cumDistM = 0.0
        var prevPodDist = sorted.first().podDistanceM
        var prevMs = startMs

        val rows = ArrayList<PodRecord>(sorted.size)
        val rawBlocks = ArrayList<ActivityBlock>(sorted.size)

        for (idx in sorted.indices) {
            val p = sorted[idx]
            val dtRawSec = if (idx == 0) 1.0 else (p.timestampMs - prevMs) / 1000.0
            val dtSec = dtRawSec.coerceIn(0.25, 10.0)

            val podDelta = if (p.podDistanceM != null && prevPodDist != null && p.podDistanceM >= prevPodDist) {
                p.podDistanceM - prevPodDist
            } else null

            val stepDistM = when {
                podDelta != null && podDelta > 0.0 && podDelta <= MilestoneAnalyzer.MAX_SPEED_MS * dtSec * 2.0 -> podDelta
                p.speedMs > 0.0 -> p.speedMs.coerceAtMost(MilestoneAnalyzer.MAX_SPEED_MS) * dtSec
                else -> 0.0
            }
            cumDistM += stepDistM
            if (p.podDistanceM != null) prevPodDist = p.podDistanceM

            val speed = if (p.speedMs > 0.05) {
                p.speedMs.coerceAtMost(MilestoneAnalyzer.MAX_SPEED_MS)
            } else if (dtSec > 0.0 && stepDistM > 0.0) {
                (stepDistM / dtSec).coerceAtMost(MilestoneAnalyzer.MAX_SPEED_MS)
            } else {
                0.0
            }

            val utcSec = p.timestampMs / 1000L
            val ts2000 = (utcSec - MilestoneProtocol.EPOCH_2000_SEC).coerceAtLeast(baseTs2000)
            val cad = p.cadence.coerceIn(0, 255)
            val stance = (p.stanceMs ?: 0).coerceIn(0, 1023)
            val fs = p.footStrike ?: "?"
            val roi = p.rateOfImpact ?: "?"
            val leg = p.legAngle ?: "?"

            rows.add(
                PodRecord(
                    index = idx,
                    status = RecordStatus.OK,
                    type = 1,
                    ts = ts2000,
                    dateUtcSec = utcSec,
                    timeSynced = 1,
                    checksumOk = true,
                    rawHex = "",
                    officeWalk = 0,
                    steps = cad,
                    stance = stance,
                    sec10Count = 1,
                    dist = cumDistM.roundToInt(),
                    footStrike = fs,
                    rateOfImpact = roi,
                    legAngle = leg
                )
            )

            val isRun = cad > MilestoneAnalyzer.RUN_CADENCE || speed >= 2.3
            val relT = (p.timestampMs - startMs) / 1000.0
            val cadOpt = cad.takeIf { it > 0 }
            val stanceOpt = stance.takeIf { it > 0 }
            val stepLen = if (cadOpt != null && speed > 0.0) speed / (cadOpt / 60.0) else null
            val period = cadOpt?.let { 60000.0 / it }
            val ratio = if (period != null && stanceOpt != null) 100.0 * stanceOpt / (2.0 * period) else null
            val flight = if (isRun && period != null && stanceOpt != null) maxOf(0.0, period - stanceOpt) else null

            rawBlocks.add(
                ActivityBlock(
                    kind = BlockKind.REC,
                    t = relT,
                    w = dtSec,
                    time = dtSec,
                    wt = dtSec,
                    dist = stepDistM,
                    speed = if (speed > 0.05) speed else null,
                    i = idx,
                    cad = cadOpt,
                    stance = stanceOpt,
                    foot = fs,
                    impact = roi,
                    leg = leg,
                    run = isRun,
                    inGap = false,
                    step = stepLen,
                    flight = flight,
                    ratio = ratio
                )
            )
            prevMs = p.timestampMs
        }

        val cleanPeso = pesoKg?.takeIf { it > 0.0 }
        val cleanAltura = alturaCm?.takeIf { it > 0.0 }
        val (blocks, derivadas) = SpringMassMetrics.enrich(rawBlocks, cleanPeso, cleanAltura)

        val runBs = blocks.filter { it.run == true }
        val walkBs = blocks.filter { it.run == false }
        val valid = blocks.filter { it.speed != null }
        val runV = valid.filter { it.run == true }
        val walkV = valid.filter { it.run == false }

        val totalS = maxOf(1.0, ((sorted.last().timestampMs - startMs) / 1000.0) + 1.0)
        val movingS = blocks.sumOf { it.time }

        fun wavg(bs: List<ActivityBlock>, selector: (ActivityBlock) -> Double?): Double? {
            var num = 0.0
            var den = 0.0
            for (b in bs) {
                val v = selector(b)
                if (v != null) {
                    num += v * b.wt
                    den += b.wt
                }
            }
            return if (den > 0.0) num / den else null
        }

        fun paceOf(bs: List<ActivityBlock>): Double? {
            val d = bs.sumOf { it.dist ?: 0.0 }
            val t = bs.sumOf { it.time }
            return if (d > 0.0) t / (d / 1000.0) else null
        }

        fun stepLen(bs: List<ActivityBlock>): Double? {
            val steps = bs.sumOf { (it.cad ?: 0) * it.time / 60.0 }
            val d = bs.sumOf { it.dist ?: 0.0 }
            return if (steps > 0.0) d / steps else null
        }

        fun share(bs: List<ActivityBlock>, sel: (ActivityBlock) -> String?): Map<String, Double?> {
            val values = listOf("low", "mid", "high")
            fun w(b: ActivityBlock) = (b.cad ?: 100) * b.wt
            val tot = bs.filter { sel(it) in values }.sumOf { w(it) }
            if (tot <= 0.0) return values.associateWith { null }
            return values.associateWith { v -> 100.0 * bs.filter { sel(it) == v }.sumOf { w(it) } / tot }
        }

        val passosEst = blocks.sumOf { (it.cad ?: 0) * it.wt / 60.0 }
        val runWt = runBs.sumOf { it.wt }
        val walkWt = walkBs.sumOf { it.wt }
        val totWt = runWt + walkWt
        val tipo = if (totWt > 0.0 && runWt / totWt >= 0.25) "corrida" else "caminhada"

        val paces = runV.filter { (it.speed ?: 0.0) > 0.5 }.map { 1000.0 / it.speed!! }
        val cads = runBs.mapNotNull { it.cad?.toDouble() }
        val cvPace = if (paces.size >= 3) {
            val m = paces.average()
            if (m > 0.0) 100.0 * sqrt(paces.sumOf { (it - m) * (it - m) } / paces.size) / m else null
        } else null

        val calorias = if (cleanPeso != null) {
            var kcal = 0.0
            for (b in valid) {
                val v = (b.speed ?: 0.0) * 60.0
                val vo2 = (if (b.run == true) 0.2 else 0.1) * v + 3.5
                kcal += vo2 * cleanPeso / 1000.0 * 5.0 * (b.time / 60.0)
            }
            kcal
        } else null

        val inicioLocalSec = inicioUtcSec + (fusoHours * 3600.0).toLong()
        val sdfName = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val nome = "${sdfName.format(Date(inicioLocalSec * 1000L))}_live_$tipo"

        val contatoMs = wavg(runBs) { it.stance?.toDouble() } ?: wavg(blocks) { it.stance?.toDouble() }
        val cadCorrida = wavg(runBs) { it.cad?.toDouble() }
        val cadCaminhada = wavg(walkBs) { it.cad?.toDouble() }
        val cvCadencia = if (cads.size >= 3) {
            val m = cads.average()
            if (m > 0.0) 100.0 * sqrt(cads.sumOf { (it - m) * (it - m) } / cads.size) / m else null
        } else null

        return ActivityData(
            n = 1,
            tipo = tipo,
            nome = nome,
            rows = rows,
            blocks = blocks,
            baseDistM = 0.0,
            first = rows.first(),
            last = rows.last(),
            inicioUtcSec = inicioUtcSec,
            inicioLocalSec = inicioLocalSec,
            totalS = totalS,
            movimentoS = movingS,
            distanciaM = cumDistM,
            ritmoMedio = if (cumDistM > 0.0) totalS / (cumDistM / 1000.0) else null,
            ritmoMovimento = if (cumDistM > 0.0) movingS / (cumDistM / 1000.0) else null,
            ritmoCorrendo = paceOf(runV),
            ritmoCaminhando = paceOf(walkV),
            cadCorrida = cadCorrida,
            cadCaminhada = cadCaminhada,
            cadMax = blocks.mapNotNull { it.cad }.maxOrNull(),
            contatoMs = contatoMs,
            contatoMaxMs = blocks.mapNotNull { it.stance }.maxOrNull(),
            vooMs = wavg(runBs) { it.flight },
            contatoPct = wavg(runBs) { it.ratio } ?: wavg(blocks) { it.ratio },
            contatoMsCam = wavg(walkBs) { it.stance?.toDouble() },
            contatoPctCam = wavg(walkBs) { it.ratio },
            passoCorrida = stepLen(runBs),
            passoCaminhada = stepLen(walkBs),
            passosEstimados = passosEst,
            minCorrida = (runWt / 60.0 * 10.0).roundToInt() / 10.0,
            minCaminhada = (walkWt / 60.0 * 10.0).roundToInt() / 10.0,
            pisada = share(runBs) { it.foot },
            impacto = share(runBs) { it.impact },
            angulo = share(runBs) { it.leg },
            officeWalk = 0,
            zona170190 = if (runWt > 0.0) 100.0 * runBs.filter { (it.cad ?: 0) in 170..190 }.sumOf { it.wt } / runWt else null,
            cvRitmo = cvPace,
            cvCadencia = cvCadencia,
            variacaoRitmo = null,
            ritmoMaisRapido = paces.minOrNull(),
            calorias = calorias,
            derivadas = derivadas,
            splits = MilestoneAnalyzer.computeSplits(blocks),
            registros = rows.size,
            danificados = 0,
            sincronizado = true,
            ajustada = false
        )
    }
}
