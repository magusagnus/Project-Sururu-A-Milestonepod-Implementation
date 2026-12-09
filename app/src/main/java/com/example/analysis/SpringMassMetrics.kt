package com.example.analysis

import kotlin.math.PI
import kotlin.math.sqrt

object SpringMassMetrics {
    const val G = 9.80665
    const val LEG_FRACTION = 0.53
    const val MIN_FLIGHT_MS = 5.0

    fun springMass(
        contactMs: Double?,
        flightMs: Double?,
        speedMs: Double? = null,
        stepM: Double? = null,
        massKg: Double? = null,
        heightCm: Double? = null
    ): SpringMassResult? {
        if (contactMs == null || flightMs == null || contactMs <= 0.0 || flightMs < MIN_FLIGHT_MS) {
            return null
        }
        val tc = contactMs / 1000.0
        val tf = flightMs / 1000.0
        val fbw = (PI / 2.0) * (tf / tc + 1.0)
        val dy = G * tc * (tf / (2.0 * PI) + tc * (1.0 / (2.0 * PI) - 1.0 / 8.0))
        val osc = dy + G * tf * tf / 8.0
        if (dy <= 0.0 || dy > 0.25) return null

        val vratioPct = if (stepM != null && stepM > 0.0) 100.0 * osc / stepM else null
        val flightRatio = tf / tc
        var kvert: Double? = null
        var kleg: Double? = null
        if (massKg != null && massKg > 0.0) {
            val fmax = fbw * massKg * G
            kvert = fmax / dy / 1000.0
            if (heightCm != null && heightCm > 0.0 && speedMs != null && speedMs > 0.0) {
                val leg = LEG_FRACTION * heightCm / 100.0
                val half = speedMs * tc / 2.0
                if (half < leg) {
                    val dl = leg - sqrt(leg * leg - half * half) + dy
                    if (dl > 0.0) {
                        kleg = fmax / dl / 1000.0
                    }
                }
            }
        }
        return SpringMassResult(
            fmaxBw = fbw,
            dyCm = dy * 100.0,
            oscCm = osc * 100.0,
            vratioPct = vratioPct,
            flightRatio = flightRatio,
            kvert = kvert,
            kleg = kleg
        )
    }

    fun enrich(
        blocks: List<ActivityBlock>,
        massKg: Double?,
        heightCm: Double?
    ): Pair<List<ActivityBlock>, DerivedSummary> {
        val fbwAcc = mutableListOf<Pair<Double, Double>>()
        val oscAcc = mutableListOf<Pair<Double, Double>>()
        val vratioAcc = mutableListOf<Pair<Double, Double>>()
        val fratioAcc = mutableListOf<Pair<Double, Double>>()
        val kvertAcc = mutableListOf<Pair<Double, Double>>()
        val klegAcc = mutableListOf<Pair<Double, Double>>()

        val enrichedBlocks = blocks.map { b ->
            val cleared = b.copy(
                fmaxBw = null,
                oscCm = null,
                vratioPct = null,
                flightRatio = null,
                kvert = null,
                kleg = null
            )
            if (b.kind != BlockKind.REC || b.run != true) {
                cleared
            } else {
                val m = springMass(
                    contactMs = b.stance?.toDouble(),
                    flightMs = b.flight,
                    speedMs = b.speed,
                    stepM = b.step,
                    massKg = massKg,
                    heightCm = heightCm
                )
                if (m == null) {
                    cleared
                } else {
                    val w = if (b.time > 0.0) b.time else if (b.w > 0.0) b.w else 1.0
                    fbwAcc.add(m.fmaxBw to w)
                    oscAcc.add(m.oscCm to w)
                    m.vratioPct?.let { vratioAcc.add(it to w) }
                    fratioAcc.add(m.flightRatio to w)
                    m.kvert?.let { kvertAcc.add(it to w) }
                    m.kleg?.let { klegAcc.add(it to w) }
                    cleared.copy(
                        fmaxBw = m.fmaxBw,
                        oscCm = m.oscCm,
                        vratioPct = m.vratioPct,
                        flightRatio = m.flightRatio,
                        kvert = m.kvert,
                        kleg = m.kleg
                    )
                }
            }
        }

        fun wavg(list: List<Pair<Double, Double>>): Double? {
            if (list.isEmpty()) return null
            val totW = list.sumOf { it.second }
            return if (totW > 0.0) list.sumOf { it.first * it.second } / totW else null
        }

        val summary = DerivedSummary(
            fmaxBw = wavg(fbwAcc),
            oscCm = wavg(oscAcc),
            vratioPct = wavg(vratioAcc),
            flightRatio = wavg(fratioAcc),
            kvert = wavg(kvertAcc),
            kleg = wavg(klegAcc),
            blocos = fbwAcc.size,
            massaKg = massKg,
            alturaCm = heightCm
        )
        return enrichedBlocks to summary
    }
}
