package com.example.analysis

import com.example.pod.MilestoneProtocol
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

object SampleActivityFactory {

    /**
     * Generates a synthetic ~5.4 km / 27 min progression run exclusively for unit & Robolectric tests
     * using Milestone Pod records and [MilestoneAnalyzer].
     */
    fun createSampleRun(
        fusoHours: Double = -3.0,
        pesoKg: Double = 70.0,
        alturaCm: Double = 175.0
    ): ActivityData {
        val out = ByteArrayOutputStream()
        var distM = 240_000
        val startEpoch2000 = 815_000_000L

        for (k in 0 until 27) {
            val phase = k / 26.0
            val wave = sin(k * 2.0 * PI / 6.0)

            val (cad, stance, dd, fs, roi, leg) = when {
                k < 5 -> {
                    val c = 168 + (k % 3) * 2
                    val s = 278 - k * 3
                    val d = 172 + k * 4
                    Tuple6(c, s, d, if (k < 3) 0 else 1, 0, 1)
                }
                k < 15 -> {
                    val c = 177 + (wave * 2.5).roundToInt()
                    val s = 242 - (wave * 5.0).roundToInt()
                    val d = 212 + (wave * 7.0).roundToInt()
                    val imp = if (k >= 12) 2 else 1
                    Tuple6(c, s, d, if (k % 4 == 0) 0 else 1, imp, 1)
                }
                k < 22 -> {
                    val c = 185 + ((k - 15) % 4) * 2
                    val s = 214 - ((k - 15) % 3) * 4
                    val d = 242 + (wave * 8.0).roundToInt()
                    val foot = if (k in 17..20) 2 else 1
                    Tuple6(c, s, d, foot, 2, 2)
                }
                else -> {
                    val c = 171 - (k - 22)
                    val s = 262 + (k - 22) * 4
                    val d = 182 - (k - 22) * 3
                    val foot = if (k >= 25) 0 else 1
                    Tuple6(c, s, d, foot, if (k >= 24) 0 else 1, if (phase > 0.9) 0 else 1)
                }
            }

            distM += dd
            out.write(
                MilestoneProtocol.makeRecord(
                    tsSecs = startEpoch2000 + k * 60L,
                    steps = cad.coerceIn(145, 220),
                    rtype = 1,
                    stance = stance.coerceIn(170, 420),
                    cnt = 6,
                    dist = distM,
                    fs = fs,
                    roi = roi,
                    leg = leg
                )
            )
        }

        val recs = MilestoneAnalyzer.recordsFromBytes(out.toByteArray())
        val (acts, _) = MilestoneAnalyzer.analyzeAll(
            recsInput = recs,
            pausaSec = 300,
            fusoHours = fusoHours,
            minDistM = 100.0,
            pesoKg = pesoKg.takeIf { it > 0.0 } ?: 70.0,
            cortes = emptyList(),
            alturaCm = alturaCm.takeIf { it > 0.0 } ?: 175.0
        )
        return acts.first()
    }

    private data class Tuple6(
        val cad: Int,
        val stance: Int,
        val dd: Int,
        val fs: Int,
        val roi: Int,
        val leg: Int
    )
}
