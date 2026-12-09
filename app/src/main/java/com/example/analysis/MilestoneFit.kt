package com.example.analysis

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object MilestoneFit {
    private const val FIT_EPOCH: Long = 631065600L // 1989-12-31T00:00:00Z
    private const val PROFILE_VERSION = 2100
    private const val DEV_INDEX = 0

    // FIT base types
    private const val ENUM = 0x00
    private const val SINT8 = 0x01
    private const val UINT8 = 0x02
    private const val SINT16 = 0x83
    private const val UINT16 = 0x84
    private const val SINT32 = 0x85
    private const val UINT32 = 0x86
    private const val STRING = 0x07
    private const val FLOAT32 = 0x88
    private const val UINT8Z = 0x0A
    private const val UINT16Z = 0x8B
    private const val UINT32Z = 0x8C
    private const val BYTE = 0x0D

    private const val M_FILE_ID = 0
    private const val M_SESSION = 18
    private const val M_LAP = 19
    private const val M_RECORD = 20
    private const val M_EVENT = 21
    private const val M_DEVICE_INFO = 23
    private const val M_ACTIVITY = 34
    private const val M_FILE_CREATOR = 49
    private const val M_FIELD_DESC = 206
    private const val M_DEV_DATA_ID = 207

    private const val SPORT_RUNNING = 1
    private const val SPORT_WALKING = 11
    private const val EV_TIMER = 0
    private const val EV_LAP = 9
    private const val EV_SESSION = 8
    private const val EV_ACTIVITY = 26
    private const val ET_START = 0
    private const val ET_STOP = 1
    private const val ET_STOP_ALL = 4

    data class DevFieldSpec(val num: Int, val name: String, val unit: String, val base: Int)

    val DEV_FIELDS = listOf(
        DevFieldSpec(0, "flight_time", "ms", FLOAT32),
        DevFieldSpec(1, "foot_strike_0heel_1mid_2toe", "enum", UINT8),
        DevFieldSpec(2, "rate_of_impact_0low_1mid_2high", "enum", UINT8),
        DevFieldSpec(3, "leg_swing_0low_1mid_2high", "enum", UINT8),
        DevFieldSpec(4, "pod_odometer", "m", UINT32),
        DevFieldSpec(5, "steps_in_interval", "steps", UINT16),
        DevFieldSpec(10, "avg_flight_time", "ms", FLOAT32),
        DevFieldSpec(11, "pct_foot_strike_heel", "%", FLOAT32),
        DevFieldSpec(12, "pct_foot_strike_mid", "%", FLOAT32),
        DevFieldSpec(13, "pct_foot_strike_toe", "%", FLOAT32),
        DevFieldSpec(14, "pct_rate_of_impact_low", "%", FLOAT32),
        DevFieldSpec(15, "pct_rate_of_impact_mid", "%", FLOAT32),
        DevFieldSpec(16, "pct_rate_of_impact_high", "%", FLOAT32),
        DevFieldSpec(17, "pct_leg_swing_low", "%", FLOAT32),
        DevFieldSpec(18, "pct_leg_swing_mid", "%", FLOAT32),
        DevFieldSpec(19, "pct_leg_swing_high", "%", FLOAT32),
        DevFieldSpec(20, "avg_stance_time", "ms", FLOAT32),
        DevFieldSpec(21, "avg_stance_time_percent", "%", FLOAT32),
        DevFieldSpec(22, "avg_step_length", "m", FLOAT32),
        DevFieldSpec(23, "moving_time_pod", "s", FLOAT32),
        DevFieldSpec(24, "estimated_steps", "steps", UINT32),
        DevFieldSpec(25, "pod_odometer_start", "m", UINT32),
        DevFieldSpec(26, "pod_odometer_end", "m", UINT32),
        DevFieldSpec(27, "pod_clock_synced", "bool", UINT8),
        DevFieldSpec(6, "est_vertical_oscillation", "cm", FLOAT32),
        DevFieldSpec(7, "est_vertical_ratio", "%", FLOAT32),
        DevFieldSpec(8, "est_vertical_stiffness", "kN/m", FLOAT32),
        DevFieldSpec(9, "est_leg_stiffness", "kN/m", FLOAT32),
        DevFieldSpec(28, "est_peak_vertical_force", "BW", FLOAT32),
        DevFieldSpec(29, "flight_contact_ratio", "ratio", FLOAT32)
    )

    private val DEV = DEV_FIELDS.associateBy { it.num }
    private val EST_IDS = listOf(6, 7, 8, 9, 28, 29)
    private val REC_DEV = listOf(0, 1, 2, 3, 4, 5) + EST_IDS
    private val LAP_DEV = (10..22).toList() + EST_IDS
    private val SES_DEV = (10..27).toList() + EST_IDS

    private val CRC_TABLE = intArrayOf(
        0x0000, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401,
        0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C01, 0x8801, 0x4400
    )

    fun crc16(data: ByteArray, initial: Int = 0): Int {
        var crc = initial
        for (raw in data) {
            val b = raw.toInt() and 0xFF
            var tmp = CRC_TABLE[crc and 0xF]
            crc = (crc ushr 4) and 0x0FFF
            crc = crc xor tmp xor CRC_TABLE[b and 0xF]
            tmp = CRC_TABLE[crc and 0xF]
            crc = (crc ushr 4) and 0x0FFF
            crc = crc xor tmp xor CRC_TABLE[(b ushr 4) and 0xF]
        }
        return crc
    }

    private fun baseSize(base: Int): Int = when (base) {
        ENUM, SINT8, UINT8, UINT8Z -> 1
        SINT16, UINT16, UINT16Z -> 2
        SINT32, UINT32, FLOAT32, UINT32Z -> 4
        else -> 1
    }

    private fun invalidValue(base: Int): Long = when (base) {
        ENUM, UINT8 -> 0xFFL
        SINT8 -> 0x7FL
        SINT16 -> 0x7FFFL
        UINT16 -> 0xFFFFL
        SINT32 -> 0x7FFFFFFFL
        UINT32 -> 0xFFFFFFFFL
        UINT8Z, UINT16Z, UINT32Z -> 0L
        else -> 0L
    }

    private fun encodeVal(base: Int, size: Int, v: Any?): ByteArray {
        if (base == STRING) {
            val raw = (v as? String ?: "").toByteArray(Charsets.UTF_8)
            val out = ByteArray(size)
            val copyLen = minOf(raw.size, maxOf(0, size - 1))
            raw.copyInto(out, 0, 0, copyLen)
            return out
        }
        if (base == BYTE) {
            val raw = (v as? ByteArray) ?: ByteArray(0)
            val out = ByteArray(size)
            raw.copyInto(out, 0, 0, minOf(raw.size, size))
            return out
        }
        val sz = baseSize(base)
        if (base == FLOAT32) {
            val num = (v as? Number)?.toFloat()
            if (num == null || num.isNaN() || num.isInfinite()) {
                return byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())
            }
            return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(num).array()
        }
        val num = (v as? Number)?.toDouble()
        val encodedLong: Long = if (num == null || num.isNaN()) {
            invalidValue(base)
        } else {
            val rounded = num.roundToLong()
            when (base) {
                SINT8 -> rounded.coerceIn(-128L, 126L)
                SINT16 -> rounded.coerceIn(-32768L, 32766L)
                SINT32 -> rounded.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong() - 1L)
                else -> when (sz) {
                    1 -> rounded.coerceIn(0L, 0xFEL)
                    2 -> rounded.coerceIn(0L, 0xFFFEL)
                    else -> rounded.coerceIn(0L, 0xFFFFFFFEL)
                }
            }
        }
        val bb = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(encodedLong)
        return bb.array().copyOf(sz)
    }

    private class FitWriter {
        val data = ByteArrayOutputStream()
        private val specs = mutableMapOf<Int, Pair<List<Triple<Int, Int, Int>>, List<Pair<Int, Int>>>>()

        fun define(local: Int, mesg: Int, fields: List<Triple<Int, Int, Int>>, dev: List<Pair<Int, Int>> = emptyList()) {
            specs[local] = fields to dev
            data.write(0x40 or local or if (dev.isNotEmpty()) 0x20 else 0)
            data.write(0)
            data.write(0)
            data.write(mesg and 0xFF)
            data.write((mesg ushr 8) and 0xFF)
            data.write(fields.size)
            for ((num, base, size) in fields) {
                data.write(num)
                data.write(size)
                data.write(base)
            }
            if (dev.isNotEmpty()) {
                data.write(dev.size)
                for ((num, size) in dev) {
                    data.write(num)
                    data.write(size)
                    data.write(DEV_INDEX)
                }
            }
        }

        fun write(local: Int, values: List<Any?>, devValues: List<Any?> = emptyList()) {
            val (fields, dev) = specs[local]!!
            require(values.size == fields.size && devValues.size == dev.size)
            data.write(local)
            for (i in fields.indices) {
                val (_, base, size) = fields[i]
                data.write(encodeVal(base, size, values[i]))
            }
            for (i in dev.indices) {
                val (num, size) = dev[i]
                data.write(encodeVal(DEV[num]!!.base, size, devValues[i]))
            }
        }

        fun finish(): ByteArray {
            val payload = data.toByteArray()
            val hdr = ByteArray(14)
            hdr[0] = 14
            hdr[1] = 0x20
            hdr[2] = (PROFILE_VERSION and 0xFF).toByte()
            hdr[3] = ((PROFILE_VERSION ushr 8) and 0xFF).toByte()
            hdr[4] = (payload.size and 0xFF).toByte()
            hdr[5] = ((payload.size ushr 8) and 0xFF).toByte()
            hdr[6] = ((payload.size ushr 16) and 0xFF).toByte()
            hdr[7] = ((payload.size ushr 24) and 0xFF).toByte()
            hdr[8] = '.'.code.toByte()
            hdr[9] = 'F'.code.toByte()
            hdr[10] = 'I'.code.toByte()
            hdr[11] = 'T'.code.toByte()
            val hCrc = crc16(hdr.copyOf(12))
            hdr[12] = (hCrc and 0xFF).toByte()
            hdr[13] = ((hCrc ushr 8) and 0xFF).toByte()

            val body = ByteArray(hdr.size + payload.size)
            hdr.copyInto(body, 0)
            payload.copyInto(body, hdr.size)
            val fCrc = crc16(body)
            val out = ByteArray(body.size + 2)
            body.copyInto(out, 0)
            out[body.size] = (fCrc and 0xFF).toByte()
            out[body.size + 1] = ((fCrc ushr 8) and 0xFF).toByte()
            return out
        }
    }

    private data class AggregatedStats(
        val distM: Double,
        val timerS: Double,
        val elapsedS: Double,
        val steps: Double,
        val cad: Double?,
        val cadMax: Int?,
        val stance: Double?,
        val ratio: Double?,
        val step: Double?,
        val flight: Double?,
        val vmax: Double?,
        val pct: Map<String, List<Double?>>,
        val est: List<Double?>
    )

    private fun aggregate(blocks: List<ActivityBlock>, l0: Double, l1: Double): AggregatedStats {
        var dist = 0.0
        var gap = 0.0
        var steps = 0.0
        var vmax = 0.0
        var cmax = 0
        val cad = mutableListOf<Pair<Double, Double>>()
        val stance = mutableListOf<Pair<Double, Double>>()
        val ratio = mutableListOf<Pair<Double, Double>>()
        val step = mutableListOf<Pair<Double, Double>>()
        val flight = mutableListOf<Pair<Double, Double>>()
        val estLists = Array(6) { mutableListOf<Pair<Double, Double>>() }
        val cnt = mapOf(
            "foot" to DoubleArray(3),
            "impact" to DoubleArray(3),
            "leg" to DoubleArray(3)
        )

        fun catIdx(v: String?): Int? = when (v) {
            "low" -> 0
            "mid" -> 1
            "high" -> 2
            else -> null
        }

        for (b in blocks) {
            val ov = maxOf(0.0, minOf(b.t + b.w, l1) - maxOf(b.t, l0))
            if (ov <= 0.0) continue
            val frac = if (b.w != 0.0) ov / b.w else 0.0
            if (b.kind == BlockKind.GAP) {
                gap += ov
                dist += (b.dist ?: 0.0) * frac
                continue
            }
            dist += (b.dist ?: 0.0) * frac
            val active = b.time * frac
            if (b.cad != null && b.cad > 0) {
                cad.add(b.cad.toDouble() to ov)
                cmax = maxOf(cmax, b.cad)
                steps += b.cad * active / 60.0
            }
            b.stance?.let { stance.add(it.toDouble() to ov) }
            b.ratio?.let { ratio.add(it to ov) }
            b.step?.let { step.add(it to ov) }
            b.flight?.let { flight.add(it to ov) }
            b.oscCm?.let { estLists[0].add(it to ov) }
            b.vratioPct?.let { estLists[1].add(it to ov) }
            b.kvert?.let { estLists[2].add(it to ov) }
            b.kleg?.let { estLists[3].add(it to ov) }
            b.fmaxBw?.let { estLists[4].add(it to ov) }
            b.flightRatio?.let { estLists[5].add(it to ov) }
            b.speed?.let { vmax = maxOf(vmax, it) }
            if (b.run == true) {
                catIdx(b.foot)?.let { cnt["foot"]!![it] += ov }
                catIdx(b.impact)?.let { cnt["impact"]!![it] += ov }
                catIdx(b.leg)?.let { cnt["leg"]!![it] += ov }
            }
        }

        fun wmean(pairs: List<Pair<Double, Double>>): Double? {
            val tot = pairs.sumOf { it.second }
            return if (tot > 0.0) pairs.sumOf { it.first * it.second } / tot else null
        }

        val pct = cnt.mapValues { (_, arr) ->
            val s = arr.sum()
            if (s > 0.0) arr.map { 100.0 * it / s } else listOf(null, null, null)
        }
        val elapsed = l1 - l0
        return AggregatedStats(
            distM = dist,
            timerS = maxOf(0.0, elapsed - gap),
            elapsedS = elapsed,
            steps = steps,
            cad = wmean(cad),
            cadMax = if (cmax > 0) cmax else null,
            stance = wmean(stance),
            ratio = wmean(ratio),
            step = wmean(step),
            flight = wmean(flight),
            vmax = if (vmax > 0.0) vmax else null,
            pct = pct,
            est = estLists.map { wmean(it) }
        )
    }

    fun buildFit(a: ActivityData): ByteArray {
        val w = FitWriter()
        val t0 = a.inicioUtcSec - FIT_EPOCH
        val total = a.totalS
        val tEnd = t0 + total.roundToLong()

        var blocks = a.blocks.sortedBy { it.t }
        val soma = blocks.sumOf { it.dist ?: 0.0 }
        if (soma > 0.0 && (a.distanciaM / soma) in 0.9..1.1) {
            val k = a.distanciaM / soma
            blocks = blocks.map { b -> if (b.dist != null) b.copy(dist = b.dist * k) else b }
        }
        val sport = if (a.tipo == "corrida") SPORT_RUNNING else SPORT_WALKING
        val off = a.inicioLocalSec - a.inicioUtcSec
        val created = t0

        // Identification
        w.define(
            0, M_FILE_ID,
            listOf(
                Triple(0, ENUM, 1), Triple(1, UINT16, 2), Triple(2, UINT16, 2),
                Triple(3, UINT32Z, 4), Triple(4, UINT32, 4), Triple(8, STRING, 20)
            )
        )
        w.write(0, listOf(4, 255, 0, null, created, "Milestone Pod"))
        w.define(1, M_FILE_CREATOR, listOf(Triple(0, UINT16, 2), Triple(1, UINT8, 1)))
        w.write(1, listOf(1, null))

        // Developer data definitions
        w.define(
            2, M_DEV_DATA_ID,
            listOf(
                Triple(0, BYTE, 16), Triple(1, BYTE, 16), Triple(2, UINT16, 2),
                Triple(3, UINT8, 1), Triple(4, UINT32, 4)
            )
        )
        w.write(
            2,
            listOf(
                "MilestonePodOffl".toByteArray(Charsets.US_ASCII),
                "MilestonePodFIT01".toByteArray(Charsets.US_ASCII),
                255, DEV_INDEX, 1
            )
        )
        w.define(
            3, M_FIELD_DESC,
            listOf(
                Triple(0, UINT8, 1), Triple(1, UINT8, 1), Triple(2, UINT8, 1),
                Triple(3, STRING, 64), Triple(8, STRING, 16), Triple(14, UINT16, 2), Triple(15, UINT8, 1)
            )
        )
        for (df in DEV_FIELDS) {
            w.write(3, listOf(DEV_INDEX, df.num, df.base, df.name, df.unit, null, null))
        }

        // Device info
        w.define(4, M_DEVICE_INFO, listOf(Triple(253, UINT32, 4), Triple(0, UINT8, 1), Triple(2, UINT16, 2), Triple(27, STRING, 20)))
        w.write(4, listOf(t0, 0, 255, "Milestone Pod"))

        // Event, Record, Lap definitions
        w.define(5, M_EVENT, listOf(Triple(253, UINT32, 4), Triple(0, ENUM, 1), Triple(1, ENUM, 1), Triple(4, UINT8, 1)))
        val recFields = listOf(
            Triple(253, UINT32, 4), Triple(5, UINT32, 4), Triple(6, UINT16, 2), Triple(73, UINT32, 4),
            Triple(4, UINT8, 1), Triple(53, UINT8, 1), Triple(40, UINT16, 2), Triple(41, UINT16, 2), Triple(85, UINT16, 2)
        )
        w.define(6, M_RECORD, recFields, REC_DEV.map { it to baseSize(DEV[it]!!.base) })
        val lapFields = listOf(
            Triple(253, UINT32, 4), Triple(254, UINT16, 2), Triple(0, ENUM, 1), Triple(1, ENUM, 1),
            Triple(2, UINT32, 4), Triple(7, UINT32, 4), Triple(8, UINT32, 4), Triple(9, UINT32, 4),
            Triple(10, UINT32, 4), Triple(13, UINT16, 2), Triple(14, UINT16, 2), Triple(17, UINT8, 1),
            Triple(18, UINT8, 1), Triple(24, ENUM, 1), Triple(25, ENUM, 1), Triple(110, UINT32, 4), Triple(111, UINT32, 4)
        )
        w.define(7, M_LAP, lapFields, LAP_DEV.map { it to baseSize(DEV[it]!!.base) })

        val items = mutableListOf<Triple<Long, Int, () -> Unit>>()
        items.add(Triple(t0, 0) { w.write(5, listOf(t0, EV_TIMER, ET_START, 0)) })
        items.add(Triple(t0, 1) { w.write(6, listOf(t0, 0, null, null, null, null, null, null, null), List(REC_DEV.size) { null }) })

        var cum = 0.0
        val gaps = mutableListOf<Pair<Long, Long>>()
        fun codeCat(v: String?, run: Boolean?): Int? = if (run == true) {
            when (v) {
                "low" -> 0
                "mid" -> 1
                "high" -> 2
                else -> null
            }
        } else null

        for (b in blocks) {
            val end = t0 + (b.t + b.w).roundToLong()
            if (b.kind == BlockKind.GAP) {
                cum += b.dist ?: 0.0
                gaps.add((t0 + b.t.roundToLong()) to end)
                continue
            }
            cum += b.dist ?: 0.0
            val spMm = b.speed?.let { it * 1000.0 }
            val half = b.cad?.let { it / 2.0 }
            val vals = listOf<Any?>(
                end,
                cum * 100.0,
                spMm,
                spMm,
                half?.let { floor(it) },
                half?.let { (it - floor(it)) * 128.0 },
                b.ratio?.let { it * 100.0 },
                b.stance?.let { it * 10.0 },
                b.step?.let { it * 10000.0 }
            )
            val stepsInInt = b.cad?.let { it * b.time / 60.0 }
            val dev = listOf<Any?>(
                b.flight,
                codeCat(b.foot, b.run),
                codeCat(b.impact, b.run),
                codeCat(b.leg, b.run),
                a.baseDistM + cum,
                stepsInInt,
                b.oscCm,
                b.vratioPct,
                b.kvert,
                b.kleg,
                b.fmaxBw,
                b.flightRatio
            )
            items.add(Triple(end, 2) { w.write(6, vals, dev) })
        }
        for ((g0, g1) in gaps) {
            items.add(Triple(g0, 0) { w.write(5, listOf(g0, EV_TIMER, ET_STOP_ALL, 0)) })
            items.add(Triple(g1, 0) { w.write(5, listOf(g1, EV_TIMER, ET_START, 0)) })
        }

        val cuts = a.splits.filter { !it.partial && it.xSec > 0.0 && it.xSec < total }.map { it.xSec }
        val bounds = (listOf(0.0) + cuts + listOf(total)).distinct().sorted()
        var lapsCount = 0
        var stepsTotalCycles = 0.0
        for (i in 0 until bounds.size - 1) {
            val l0 = bounds[i]
            val l1 = bounds[i + 1]
            val g = aggregate(blocks, l0, l1)
            if (g.elapsedS <= 0.0) continue
            val lapIdx = lapsCount++
            stepsTotalCycles += g.steps / 2.0
            val avg = if (g.timerS > 0.0) g.distM / g.timerS else null
            val isLast = i == bounds.size - 2
            val lend = t0 + l1.roundToLong()
            val p = g.pct
            val vals = listOf<Any?>(
                lend, lapIdx, EV_LAP, ET_STOP, t0 + l0.roundToLong(),
                g.elapsedS * 1000.0, g.timerS * 1000.0, g.distM * 100.0, g.steps / 2.0,
                avg?.let { it * 1000.0 }, g.vmax?.let { it * 1000.0 },
                g.cad?.let { (it / 2.0).roundToInt() }, g.cadMax?.let { (it / 2.0).roundToInt() },
                if (isLast) 7 else 2, sport,
                avg?.let { it * 1000.0 }, g.vmax?.let { it * 1000.0 }
            )
            val dev = listOf<Any?>(
                g.flight,
                p["foot"]!![0], p["foot"]!![1], p["foot"]!![2],
                p["impact"]!![0], p["impact"]!![1], p["impact"]!![2],
                p["leg"]!![0], p["leg"]!![1], p["leg"]!![2],
                g.stance, g.ratio, g.step
            ) + g.est
            items.add(Triple(lend, 3) { w.write(7, vals, dev) })
        }

        items.add(Triple(tEnd, 4) { w.write(5, listOf(tEnd, EV_TIMER, ET_STOP_ALL, 0)) })
        items.sortWith(compareBy({ it.first }, { it.second }))
        for ((_, _, fn) in items) fn()

        // Session & Activity
        val sAll = aggregate(blocks, 0.0, total)
        val timerS = sAll.timerS
        val avg = if (timerS > 0.0) a.distanciaM / timerS else null
        w.define(
            8, M_SESSION,
            listOf(
                Triple(253, UINT32, 4), Triple(254, UINT16, 2), Triple(0, ENUM, 1), Triple(1, ENUM, 1),
                Triple(2, UINT32, 4), Triple(5, ENUM, 1), Triple(6, ENUM, 1), Triple(7, UINT32, 4),
                Triple(8, UINT32, 4), Triple(9, UINT32, 4), Triple(10, UINT32, 4), Triple(11, UINT16, 2),
                Triple(14, UINT16, 2), Triple(15, UINT16, 2), Triple(18, UINT8, 1), Triple(19, UINT8, 1),
                Triple(25, UINT16, 2), Triple(26, UINT16, 2), Triple(124, UINT32, 4), Triple(125, UINT32, 4)
            ),
            SES_DEV.map { it to baseSize(DEV[it]!!.base) }
        )
        val sesVals = listOf<Any?>(
            tEnd, 0, EV_SESSION, ET_STOP, t0, sport, 0,
            total * 1000.0, timerS * 1000.0, a.distanciaM * 100.0,
            (if (a.passosEstimados > 0.0) a.passosEstimados else stepsTotalCycles * 2.0) / 2.0,
            a.calorias,
            avg?.let { it * 1000.0 }, sAll.vmax?.let { it * 1000.0 },
            sAll.cad?.let { (it / 2.0).roundToInt() }, sAll.cadMax?.let { (it / 2.0).roundToInt() },
            0, lapsCount,
            avg?.let { it * 1000.0 }, sAll.vmax?.let { it * 1000.0 }
        )
        val sesDev = listOf<Any?>(
            a.vooMs,
            a.pisada["low"], a.pisada["mid"], a.pisada["high"],
            a.impacto["low"], a.impacto["mid"], a.impacto["high"],
            a.angulo["low"], a.angulo["mid"], a.angulo["high"],
            a.contatoMs, a.contatoPct, a.passoCorrida ?: sAll.step,
            a.movimentoS, a.passosEstimados, a.baseDistM, a.last.dist.toDouble(),
            if (a.sincronizado) 1 else 0,
            a.derivadas.oscCm, a.derivadas.vratioPct, a.derivadas.kvert,
            a.derivadas.kleg, a.derivadas.fmaxBw, a.derivadas.flightRatio
        )
        w.write(8, sesVals, sesDev)

        w.define(
            9, M_ACTIVITY,
            listOf(
                Triple(253, UINT32, 4), Triple(0, UINT32, 4), Triple(1, UINT16, 2),
                Triple(2, ENUM, 1), Triple(3, ENUM, 1), Triple(4, ENUM, 1), Triple(5, UINT32, 4)
            )
        )
        w.write(9, listOf(tEnd, timerS * 1000.0, 1, 0, EV_ACTIVITY, ET_STOP, tEnd + off))
        return w.finish()
    }

    data class FitReadInfo(
        val headerCrcOk: Boolean,
        val fileCrcOk: Boolean,
        val messageCount: Int,
        val sessionSport: Int?,
        val sessionDistanceCm: Long?,
        val lapCount: Int
    )

    fun verifyFit(data: ByteArray): FitReadInfo {
        require(data.size >= 16 && data.copyOfRange(8, 12).contentEquals(".FIT".toByteArray())) {
            "Not a valid FIT file"
        }
        val hsize = data[0].toInt() and 0xFF
        val dsize = ByteBuffer.wrap(data, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val hCrcOk = if (hsize >= 14) {
            val hCrc = (data[12].toInt() and 0xFF) or ((data[13].toInt() and 0xFF) shl 8)
            hCrc == 0 || hCrc == crc16(data.copyOf(12))
        } else true
        val end = hsize + dsize
        require(data.size >= end + 2) { "Truncated FIT" }
        val fCrc = (data[end].toInt() and 0xFF) or ((data[end + 1].toInt() and 0xFF) shl 8)
        val fCrcOk = fCrc == crc16(data.copyOf(end))

        // Parse messages minimally to verify framing
        val defs = mutableMapOf<Int, Triple<Int, List<Triple<Int, Int, Int>>, List<Triple<Int, Int, Int>>>>()
        var pos = hsize
        var msgCount = 0
        var lapCount = 0
        var sessionSport: Int? = null
        var sessionDistCm: Long? = null
        while (pos < end) {
            val h = data[pos++].toInt() and 0xFF
            val local = h and 0x0F
            if ((h and 0x40) != 0) {
                pos += 1 // reserved
                val arch = data[pos++].toInt() and 0xFF
                val endian = if (arch == 0) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
                val mesg = ByteBuffer.wrap(data, pos, 2).order(endian).short.toInt() and 0xFFFF
                pos += 2
                val nf = data[pos++].toInt() and 0xFF
                val fields = (0 until nf).map {
                    val num = data[pos++].toInt() and 0xFF
                    val sz = data[pos++].toInt() and 0xFF
                    val base = data[pos++].toInt() and 0xFF
                    Triple(num, sz, base)
                }
                val dev = if ((h and 0x20) != 0) {
                    val nd = data[pos++].toInt() and 0xFF
                    (0 until nd).map {
                        val num = data[pos++].toInt() and 0xFF
                        val sz = data[pos++].toInt() and 0xFF
                        val idx = data[pos++].toInt() and 0xFF
                        Triple(num, sz, idx)
                    }
                } else emptyList()
                defs[local] = Triple(mesg, fields, dev)
                continue
            }
            val (mesg, fields, dev) = defs[local] ?: error("Missing local def $local")
            msgCount++
            if (mesg == M_LAP) lapCount++
            for ((num, sz, _) in fields) {
                if (mesg == M_SESSION && num == 5 && sz == 1) {
                    sessionSport = data[pos].toInt() and 0xFF
                } else if (mesg == M_SESSION && num == 9 && sz == 4) {
                    sessionDistCm = ByteBuffer.wrap(data, pos, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                }
                pos += sz
            }
            for ((_, sz, _) in dev) {
                pos += sz
            }
        }
        return FitReadInfo(hCrcOk, fCrcOk, msgCount, sessionSport, sessionDistCm, lapCount)
    }
}
