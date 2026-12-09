package com.example.analysis

import com.example.pod.MilestoneProtocol
import com.example.pod.SessionAssembler
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt
import kotlin.math.sqrt

object MilestoneAnalyzer {
    const val RUN_CADENCE = 140
    const val MAX_SPEED_MS = 7.0

    val FOOT_LABEL_PT = mapOf("low" to "calcanhar", "mid" to "médio", "high" to "antepé", "?" to "?")
    val LEVEL_LABEL_PT = mapOf("low" to "baixo", "mid" to "médio", "high" to "alto", "?" to "?")

    fun loadSource(file: File): Pair<ByteArray, BooleanArray?> {
        if (file.name.lowercase(Locale.US).endsWith(".json")) {
            val asm = SessionAssembler.load(file)
            val n = (asm.total ?: 0) / 12
            val data = asm.buf.copyOf(n * 12)
            val known = BooleanArray(n) { i -> asm.recordKnown(i) }
            return data to known
        }
        val data = file.readBytes()
        if (data.isEmpty() || data.size % 12 != 0) {
            throw IllegalArgumentException("${file.name}: invalid size (${data.size} bytes; must be a multiple of 12)")
        }
        return data to null
    }

    fun recordsFromBytes(data: ByteArray, known: BooleanArray? = null): List<PodRecord> {
        val n = data.size / 12
        val out = ArrayList<PodRecord>(n)
        for (i in 0 until n) {
            if (known != null && !known[i]) {
                out.add(PodRecord(index = i, status = RecordStatus.MISSING))
                continue
            }
            val raw = data.copyOfRange(i * 12, i * 12 + 12)
            val parsed = MilestoneProtocol.parseSession(raw)
            var status = RecordStatus.OK
            if (!parsed.checksumOk || parsed.type != 1) {
                status = RecordStatus.DAMAGED
            } else if (parsed.sec10Count > 6) {
                status = RecordStatus.DAMAGED
            }
            out.add(
                PodRecord(
                    index = i,
                    status = status,
                    type = parsed.type,
                    ts = parsed.ts30,
                    dateUtcSec = parsed.dateUtcSec,
                    timeSynced = parsed.timeSynced,
                    checksumOk = parsed.checksumOk,
                    rawHex = parsed.rawHex,
                    officeWalk = parsed.officeWalk,
                    steps = parsed.steps,
                    stance = parsed.stance,
                    sec10Count = parsed.sec10Count,
                    dist = parsed.distanceRaw,
                    footStrike = parsed.footStrike,
                    rateOfImpact = parsed.rateOfImpact,
                    legAngle = parsed.legAngle
                )
            )
        }
        return out
    }

    fun markOutliers(recs: MutableList<PodRecord>) {
        var changed = true
        while (changed) {
            changed = false
            val good = recs.filter { it.status == RecordStatus.OK }
            for (k in 1 until good.size - 1) {
                val a = good[k - 1]
                val b = good[k]
                val c = good[k + 1]
                val badT = a.ts <= c.ts && !(b.ts in a.ts..c.ts)
                val badD = a.dist <= c.dist && !(b.dist in a.dist..c.dist)
                if (badT || badD) {
                    val idx = recs.indexOfFirst { it.index == b.index }
                    if (idx >= 0) {
                        recs[idx] = recs[idx].withStatus(RecordStatus.SUSPECT)
                        changed = true
                        break
                    }
                }
            }
        }
    }

    fun segmentActivities(recs: List<PodRecord>, pausaSec: Int): Pair<List<List<PodRecord>>, List<PodRecord>> {
        val good = recs.filter { it.status == RecordStatus.OK }
        val runs = mutableListOf<List<PodRecord>>()
        var cur = mutableListOf<PodRecord>()
        for (r in good) {
            if (cur.isNotEmpty()) {
                val prev = cur.last()
                val hole = r.index - prev.index - 1
                if ((r.ts - prev.ts) > pausaSec + 75L * hole) {
                    runs.add(cur)
                    cur = mutableListOf()
                }
            }
            cur.add(r)
        }
        if (cur.isNotEmpty()) runs.add(cur)
        return runs to good
    }

    fun parseLocalToSecs2000(text: String, fusoHours: Double): Long {
        val t = text.trim().replace("T", " ")
        val patterns = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm")
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val dt = sdf.parse(t)
                if (dt != null) {
                    val utcSec = (dt.time / 1000L) - (fusoHours * 3600.0).toLong()
                    return utcSec - MilestoneProtocol.EPOCH_2000_SEC
                }
            } catch (_: Exception) {
            }
        }
        throw IllegalArgumentException("Invalid time: '$text' (use YYYY-MM-DD HH:MM)")
    }

    fun parseCuts(cortes: List<String>, fusoHours: Double): List<Pair<Long, Long>> {
        val adjs = mutableListOf<Pair<Long, Long>>()
        for (c in cortes) {
            if (".." !in c) throw IllegalArgumentException("Invalid cut syntax: $c")
            val parts = c.split("..", limit = 2)
            val t0 = parseLocalToSecs2000(parts[0], fusoHours)
            val t1 = parseLocalToSecs2000(parts[1], fusoHours)
            if (t1 <= t0) throw IllegalArgumentException("End must be after start")
            adjs.add(t0 to t1)
        }
        return adjs
    }

    private data class RunGroup(val rows: List<PodRecord>, val manual: Boolean)

    private fun applyAdjustments(
        runs: List<List<PodRecord>>,
        good: List<PodRecord>,
        adjs: List<Pair<Long, Long>>
    ): List<RunGroup> {
        var out = runs.map { RunGroup(it, false) }
        val idx = good.withIndex().associate { it.value.index to it.index }

        fun autoIds(runRows: List<PodRecord>): Set<Int> {
            val k0 = idx[runRows[0].index] ?: 0
            val base = if (k0 > 0) good[k0 - 1].dist.toDouble() else null
            return trimEdges(runRows, base).first.map { it.index }.toSet()
        }

        fun span(run: RunGroup): Pair<Long, Long> {
            val last = run.rows.last()
            return run.rows.first().ts to (last.ts + 10L * last.sec10Count)
        }

        for ((t0, t1) in adjs) {
            val sel = good.filter { it.ts in t0 until t1 }
            val hit = out.filter { val sp = span(it); sp.first < t1 && sp.second > t0 }
            if (hit.size == 1 && !hit[0].manual && sel.map { it.index }.toSet() == autoIds(hit[0].rows)) {
                continue
            }
            val keep = out.filter { it !in hit }.toMutableList()
            if (sel.isNotEmpty()) {
                keep.add(RunGroup(sel, true))
            }
            out = keep.sortedBy { it.rows.first().ts }
        }
        return out
    }

    fun trimEdges(
        rowsInput: List<PodRecord>,
        baseInput: Double?,
        maxGap: Long = 120L,
        maxDist: Double = 25.0
    ): Pair<List<PodRecord>, Double?> {
        val rows = rowsInput.toMutableList()
        var base = baseInput
        var changed = true
        while (changed && rows.size > 1) {
            changed = false
            val last = rows.last()
            val prev = rows[rows.size - 2]
            if ((last.ts - (prev.ts + 10L * prev.sec10Count)) > maxGap &&
                last.sec10Count <= 2 &&
                (last.dist - prev.dist) < maxDist
            ) {
                rows.removeAt(rows.lastIndex)
                changed = true
                continue
            }
            val first = rows.first()
            val nxt = rows[1]
            if (base != null &&
                (nxt.ts - (first.ts + 10L * first.sec10Count)) > maxGap &&
                first.sec10Count <= 2 &&
                (first.dist - base) < maxDist
            ) {
                base = first.dist.toDouble()
                rows.removeAt(0)
                changed = true
            }
        }
        return rows to base
    }

    private fun deriveBlock(
        kind: BlockKind,
        t: Double,
        w: Double,
        time: Double,
        wt: Double,
        dist: Double?,
        speed: Double?,
        i: Int,
        cad: Int?,
        stance: Int?,
        foot: String?,
        impact: String?,
        leg: String?,
        run: Boolean?,
        inGap: Boolean
    ): ActivityBlock {
        var step: Double? = null
        var flight: Double? = null
        var ratio: Double? = null
        if (cad != null && cad > 0) {
            if (speed != null) {
                step = speed / (cad / 60.0)
            }
            val period = 60000.0 / cad
            if (stance != null) {
                ratio = 100.0 * stance / (2.0 * period)
                if (run == true) {
                    flight = maxOf(0.0, period - stance)
                }
            }
        }
        return ActivityBlock(
            kind = kind,
            t = t,
            w = w,
            time = time,
            wt = wt,
            dist = dist,
            speed = speed,
            i = i,
            cad = cad,
            stance = stance,
            foot = foot,
            impact = impact,
            leg = leg,
            run = run,
            inGap = inGap,
            step = step,
            flight = flight,
            ratio = ratio
        )
    }

    fun buildBlocks(rows: List<PodRecord>, base: Double): List<ActivityBlock> {
        val t0 = rows[0].ts
        val blocks = mutableListOf<ActivityBlock>()
        var prev: PodRecord? = null
        var prevDist = base
        for (r in rows) {
            val sec = (10 * r.sec10Count).toDouble()
            val x = (r.ts - t0).toDouble()
            val isRun = r.steps > RUN_CADENCE
            if (prev != null && r.index - prev.index > 1) {
                val gs = ((prev.ts - t0) + 10L * prev.sec10Count).toDouble()
                val ge = x + maxOf(sec, 10.0)
                val dur = maxOf(ge - gs, 1.0)
                val d = (r.dist - prev.dist).toDouble()
                blocks.add(
                    ActivityBlock(
                        kind = BlockKind.GAP,
                        t = gs,
                        w = dur,
                        time = dur,
                        wt = 0.0,
                        dist = d,
                        speed = d / dur,
                        i = prev.index + 1
                    )
                )
                if (sec > 0) {
                    blocks.add(
                        deriveBlock(
                            kind = BlockKind.REC, t = x, w = sec, time = 0.0, wt = sec,
                            dist = null, speed = null, i = r.index, cad = r.steps,
                            stance = r.stance, foot = r.footStrike, impact = r.rateOfImpact,
                            leg = r.legAngle, run = isRun, inGap = true
                        )
                    )
                }
            } else if (sec > 0) {
                val d = r.dist - prevDist
                val sp = if (d >= 0.0 && d / sec <= MAX_SPEED_MS) d / sec else null
                blocks.add(
                    deriveBlock(
                        kind = BlockKind.REC, t = x, w = sec, time = sec, wt = sec,
                        dist = if (sp != null) d else null, speed = sp, i = r.index,
                        cad = r.steps, stance = r.stance, foot = r.footStrike,
                        impact = r.rateOfImpact, leg = r.legAngle, run = isRun, inGap = false
                    )
                )
            }
            prev = r
            prevDist = r.dist.toDouble()
        }
        return blocks
    }

    fun computeSplits(blocks: List<ActivityBlock>): List<KmSplit> {
        data class Seg(val t0: Double, val t1: Double, val c0: Double, val c1: Double, val x0: Double, val x1: Double)
        val segs = mutableListOf<Seg>()
        var tm = 0.0
        var cd = 0.0
        for (b in blocks.sortedBy { it.t }) {
            if (b.kind == BlockKind.REC && b.inGap) continue
            val d = b.dist
            if (d == null) {
                tm += b.time
                continue
            }
            segs.add(Seg(tm, tm + b.time, cd, cd + d, b.t, b.t + b.w))
            tm += b.time
            cd += d
        }
        val out = mutableListOf<KmSplit>()
        var lastTm = 0.0
        var k = 1
        while (k * 1000.0 <= cd) {
            val tgt = k * 1000.0
            var matched = false
            for (s in segs) {
                if ((s.c1 >= tgt && tgt > s.c0) || (s.c1 >= tgt && s.c0 <= tgt && s.c1 > s.c0)) {
                    val f = (tgt - s.c0) / (s.c1 - s.c0)
                    val tmk = s.t0 + f * (s.t1 - s.t0)
                    val xk = s.x0 + f * (s.x1 - s.x0)
                    out.add(KmSplit(km = k.toDouble(), paceSecPerKm = tmk - lastTm, xSec = xk, partial = false))
                    lastTm = tmk
                    matched = true
                    break
                }
            }
            if (!matched) break
            k++
        }
        val rem = cd - (k - 1) * 1000.0
        if (rem >= 200.0 && segs.isNotEmpty()) {
            val kmVal = ((cd / 1000.0) * 100.0).roundToInt() / 100.0
            out.add(
                KmSplit(
                    km = kmVal,
                    paceSecPerKm = (tm - lastTm) / (rem / 1000.0),
                    xSec = segs.last().x1,
                    partial = true
                )
            )
        }
        return out
    }

    private fun wavg(bs: List<ActivityBlock>, selector: (ActivityBlock) -> Double?): Double? {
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

    private fun share(
        bs: List<ActivityBlock>,
        selector: (ActivityBlock) -> String?,
        values: List<String>
    ): Map<String, Double?> {
        fun weight(b: ActivityBlock): Double = (b.cad ?: 0) * b.wt
        val tot = bs.filter { selector(it) in values }.sumOf { weight(it) }
        if (tot <= 0.0) return values.associateWith { null }
        return values.associateWith { v ->
            100.0 * bs.filter { selector(it) == v }.sumOf { weight(it) } / tot
        }
    }

    private fun paceOf(bs: List<ActivityBlock>): Double? {
        val d = bs.sumOf { it.dist ?: 0.0 }
        val t = bs.sumOf { it.time }
        return if (d > 0.0) t / (d / 1000.0) else null
    }

    private fun cv(xs: List<Double>): Double? {
        if (xs.size < 3) return null
        val m = xs.average()
        if (m == 0.0) return null
        val variance = xs.sumOf { (it - m) * (it - m) } / xs.size
        return 100.0 * sqrt(variance) / m
    }

    private fun analyzeActivity(
        n: Int,
        rows: List<PodRecord>,
        base: Double,
        fusoHours: Double,
        pesoKg: Double?,
        alturaCm: Double?,
        danificados: Int,
        ajustada: Boolean
    ): ActivityData {
        val rawBlocks = buildBlocks(rows, base)
        val (blocks, derivadas) = SpringMassMetrics.enrich(rawBlocks, pesoKg, alturaCm)
        val first = rows.first()
        val last = rows.last()
        val rec = blocks.filter { it.kind == BlockKind.REC }
        val runBs = rec.filter { it.run == true }
        val walkBs = rec.filter { it.run == false }
        val valid = rec.filter { it.speed != null }
        val runV = valid.filter { it.run == true }
        val walkV = valid.filter { it.run == false }

        val dist = last.dist - base
        val totalS = ((last.ts - first.ts) + 10L * maxOf(last.sec10Count, 1)).toDouble()
        val movingS = blocks.sumOf { it.time }

        fun stepLen(bs: List<ActivityBlock>): Double? {
            val steps = bs.sumOf { (it.cad ?: 0) * it.time / 60.0 }
            val d = bs.sumOf { it.dist ?: 0.0 }
            return if (steps > 0.0) d / steps else null
        }

        val cadAll = wavg(rec) { it.cad?.toDouble() }
        val gapS = blocks.filter { it.kind == BlockKind.GAP }.sumOf { it.time }
        val passosEst = if (rec.isNotEmpty()) {
            rec.sumOf { (it.cad ?: 0) * it.wt / 60.0 } + (cadAll ?: 0.0) * gapS / 60.0
        } else 0.0

        val totRun = runBs.sumOf { it.wt }
        val zona170190 = if (totRun > 0.0) {
            100.0 * runBs.filter { (it.cad ?: 0) in 170..190 }.sumOf { it.wt } / totRun
        } else null

        val paces = runV.filter { (it.speed ?: 0.0) > 0.5 }.map { 1000.0 / it.speed!! }
        val cads = runBs.mapNotNull { it.cad?.toDouble() }

        var variacaoRitmo: Double? = null
        val runVTime = runV.sumOf { it.time }
        if (runVTime >= 600.0) {
            val half = runVTime / 2.0
            var acc = 0.0
            val h1 = mutableListOf<ActivityBlock>()
            val h2 = mutableListOf<ActivityBlock>()
            for (b in runV) {
                if (acc < half) h1.add(b) else h2.add(b)
                acc += b.time
            }
            val p1 = paceOf(h1)
            val p2 = paceOf(h2)
            if (p1 != null && p2 != null) variacaoRitmo = p2 - p1
        }

        val fast = runV.filter { (it.speed ?: 0.0) > 0.5 && it.time >= 30.0 }.map { 1000.0 / it.speed!! }
        val calorias = if (pesoKg != null && pesoKg > 0.0) {
            var kcal = 0.0
            for (b in valid) {
                val v = (b.speed ?: 0.0) * 60.0
                val vo2 = (if (b.run == true) 0.2 else 0.1) * v + 3.5
                kcal += vo2 * pesoKg / 1000.0 * 5.0 * (b.time / 60.0)
            }
            kcal
        } else null

        val minCorrida = (runBs.sumOf { it.wt } / 60.0 * 10.0).roundToInt() / 10.0
        val minCaminhada = (walkBs.sumOf { it.wt } / 60.0 * 10.0).roundToInt() / 10.0
        val totMin = minCorrida + minCaminhada
        val tipo = if (minCorrida >= 5.0 && totMin > 0.0 && minCorrida / totMin >= 0.25) "corrida" else "caminhada"

        val inicioUtcSec = first.dateUtcSec
        val inicioLocalSec = inicioUtcSec + (fusoHours * 3600.0).toLong()
        val sdfName = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val nome = "${sdfName.format(Date(inicioLocalSec * 1000L))}_$tipo"

        val cats = listOf("low", "mid", "high")
        return ActivityData(
            n = n,
            tipo = tipo,
            nome = nome,
            rows = rows,
            blocks = blocks,
            baseDistM = base,
            first = first,
            last = last,
            inicioUtcSec = inicioUtcSec,
            inicioLocalSec = inicioLocalSec,
            totalS = totalS,
            movimentoS = movingS,
            distanciaM = dist,
            ritmoMedio = if (dist > 0.0) totalS / (dist / 1000.0) else null,
            ritmoMovimento = if (dist > 0.0) movingS / (dist / 1000.0) else null,
            ritmoCorrendo = paceOf(runV),
            ritmoCaminhando = paceOf(walkV),
            minCorrida = minCorrida,
            minCaminhada = minCaminhada,
            cadCorrida = wavg(runBs) { it.cad?.toDouble() },
            cadCaminhada = wavg(walkBs) { it.cad?.toDouble() },
            contatoMs = wavg(runBs) { it.stance?.toDouble() },
            vooMs = wavg(runBs) { it.flight },
            contatoPct = wavg(runBs) { it.ratio },
            contatoMsCam = wavg(walkBs) { it.stance?.toDouble() },
            contatoPctCam = wavg(walkBs) { it.ratio },
            pisada = share(runBs, { it.foot }, cats),
            impacto = share(runBs, { it.impact }, cats),
            angulo = share(runBs, { it.leg }, cats),
            danificados = danificados,
            registros = rows.size,
            sincronizado = rows.all { it.timeSynced != 0 },
            officeWalk = rows.count { it.officeWalk != 0 },
            passoCorrida = stepLen(runV),
            passoCaminhada = stepLen(walkV),
            passosEstimados = passosEst,
            zona170190 = zona170190,
            cvRitmo = cv(paces),
            cvCadencia = cv(cads),
            variacaoRitmo = variacaoRitmo,
            splits = computeSplits(blocks),
            ritmoMaisRapido = fast.minOrNull(),
            cadMax = runBs.mapNotNull { it.cad }.maxOrNull(),
            contatoMaxMs = runBs.mapNotNull { it.stance }.maxOrNull(),
            calorias = calorias,
            ajustada = ajustada,
            derivadas = derivadas
        )
    }

    fun analyzeAll(
        recsInput: List<PodRecord>,
        pausaSec: Int = 300,
        fusoHours: Double = -3.0,
        minDistM: Double = 150.0,
        pesoKg: Double? = null,
        cortes: List<String> = emptyList(),
        alturaCm: Double? = null
    ): Pair<List<ActivityData>, List<ActivityData>> {
        val recs = recsInput.toMutableList()
        markOutliers(recs)
        val (rawRuns, good) = segmentActivities(recs, pausaSec)
        val adjs = if (cortes.isNotEmpty()) parseCuts(cortes, fusoHours) else emptyList()
        val runs = if (adjs.isNotEmpty()) {
            applyAdjustments(rawRuns, good, adjs)
        } else {
            rawRuns.map { RunGroup(it, false) }
        }
        val idx = good.withIndex().associate { it.value.index to it.index }
        val prelim = mutableListOf<ActivityData>()
        for (run in runs) {
            var rows = run.rows
            val k0 = idx[rows[0].index] ?: 0
            var base: Double? = if (k0 > 0) good[k0 - 1].dist.toDouble() else null
            if (!run.manual) {
                val trimmed = trimEdges(rows, base)
                rows = trimmed.first
                base = trimmed.second
            }
            if (base == null) {
                val deltas = rows.zipWithNext { a, b -> (b.dist - a.dist).toDouble() }.sorted()
                val medianDelta = if (deltas.isNotEmpty()) deltas[deltas.size / 2] else 0.0
                base = rows[0].dist.toDouble() - medianDelta
            }
            val danificados = recs.count { it.index > rows.first().index && it.index < rows.last().index && it.status != RecordStatus.OK }
            prelim.add(
                analyzeActivity(
                    n = 0,
                    rows = rows,
                    base = base,
                    fusoHours = fusoHours,
                    pesoKg = pesoKg,
                    alturaCm = alturaCm,
                    danificados = danificados,
                    ajustada = run.manual
                )
            )
        }

        val keep = prelim.filter { it.distanciaM >= minDistM || it.ajustada }
        val shortActs = prelim.filter { it !in keep }
        val numbered = keep.mapIndexed { i, a -> a.copy(n = i + 1) }
        return numbered to shortActs
    }

    fun fmtPace(sec: Double?): String {
        if (sec == null || sec <= 0.0 || sec.isInfinite() || sec.isNaN()) return "—"
        val total = sec.roundToInt()
        val m = total / 60
        val s = total % 60
        return "%d:%02d".format(m, s)
    }

    fun fmtDur(sec: Double): String {
        val total = sec.roundToInt()
        val h = total / 3600
        val r = total % 3600
        val m = r / 60
        val s = r % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun summaryText(
        acts: List<ActivityData>,
        shortActs: List<ActivityData>,
        recs: List<PodRecord>,
        minDistM: Double,
        tl: (String, Map<String, Any?>) -> String,
        fmtNum: (Double, Int) -> String
    ): String {
        val lines = mutableListOf<String>()
        lines.add(
            tl(
                "summary.records",
                mapOf(
                    "total" to recs.size,
                    "ok" to recs.count { it.status == RecordStatus.OK },
                    "damaged" to recs.count { it.status == RecordStatus.DAMAGED },
                    "suspect" to recs.count { it.status == RecordStatus.SUSPECT },
                    "missing" to recs.count { it.status == RecordStatus.MISSING }
                )
            )
        )
        val runs = acts.filter { it.tipo == "corrida" }
        lines.add(
            tl(
                "summary.activities",
                mapOf("n" to acts.size, "runs" to runs.size, "walks" to (acts.size - runs.size))
            )
        )
        if (acts.isEmpty()) return lines.joinToString("\n")

        val sdfDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sdfYear = SimpleDateFormat("yyyy", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sdfMonth = SimpleDateFormat("yyyy-MM", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val byYear = sortedMapOf<String, Double>()
        val byMonth = sortedMapOf<String, Double>()
        for (a in acts) {
            val d = Date(a.inicioLocalSec * 1000L)
            val y = sdfYear.format(d)
            val m = sdfMonth.format(d)
            byYear[y] = (byYear[y] ?: 0.0) + a.distanciaM / 1000.0
            byMonth[m] = (byMonth[m] ?: 0.0) + a.distanciaM / 1000.0
        }

        lines.add(
            tl(
                "summary.period",
                mapOf(
                    "start" to sdfDate.format(Date(acts.first().inicioLocalSec * 1000L)),
                    "end" to sdfDate.format(Date(acts.last().inicioLocalSec * 1000L))
                )
            )
        )
        lines.add(
            tl(
                "summary.total",
                mapOf(
                    "km" to fmtNum(acts.sumOf { it.distanciaM } / 1000.0, 1),
                    "hours" to fmtNum(acts.sumOf { it.movimentoS } / 3600.0, 1)
                )
            )
        )
        lines.add("")
        lines.add(tl("summary.by_year", emptyMap()))
        byYear.forEach { (y, v) -> lines.add("  $y: ${fmtNum(v, 1)}") }
        lines.add("")
        lines.add(tl("summary.by_month", emptyMap()))
        byMonth.forEach { (m, v) -> lines.add("  $m: ${fmtNum(v, 1)}") }

        if (runs.isNotEmpty()) {
            val big = runs.maxBy { it.distanciaM }
            lines.add("")
            lines.add(
                tl(
                    "summary.longest_run",
                    mapOf(
                        "date" to sdfDate.format(Date(big.inicioLocalSec * 1000L)),
                        "km" to fmtNum(big.distanciaM / 1000.0, 2),
                        "dur" to fmtDur(big.totalS)
                    )
                )
            )
            val cands = runs.filter { it.ritmoCorrendo != null && it.minCorrida >= 10.0 }
            if (cands.isNotEmpty()) {
                val fast = cands.minBy { it.ritmoCorrendo!! }
                lines.add(
                    tl(
                        "summary.best_pace",
                        mapOf(
                            "date" to sdfDate.format(Date(fast.inicioLocalSec * 1000L)),
                            "pace" to fmtPace(fast.ritmoCorrendo)
                        )
                    )
                )
            }
        }
        lines.add("")
        lines.add(tl("summary.odometer", mapOf("km" to fmtNum(acts.last().last.dist / 1000.0, 1))))
        if (runs.isNotEmpty()) {
            fun p(d: Map<String, Double?>): String =
                listOf("low", "mid", "high").joinToString("/") { k ->
                    d[k]?.let { "%.0f".format(it) } ?: "-"
                }
            lines.add("")
            lines.add(tl("summary.last_runs", emptyMap()))
            for (a in runs.takeLast(6)) {
                val dStr = sdfDate.format(Date(a.inicioLocalSec * 1000L))
                val kmStr = fmtNum(a.distanciaM / 1000.0, 2).padStart(5)
                lines.add("  $dStr $kmStr km | ${p(a.pisada)} | ${p(a.impacto)} | ${p(a.angulo)}")
            }
        }
        if (shortActs.isNotEmpty()) {
            lines.add("")
            lines.add(
                tl(
                    "summary.noise",
                    mapOf(
                        "min_dist" to "%.0f".format(minDistM),
                        "groups" to shortActs.size,
                        "records" to shortActs.sumOf { it.registros },
                        "meters" to "%.0f".format(shortActs.sumOf { it.distanciaM })
                    )
                )
            )
        }
        val unsync = acts.count { !it.sincronizado }
        if (unsync > 0) {
            lines.add("")
            lines.add(tl("summary.unsynced", mapOf("n" to unsync, "total" to acts.size)))
        }
        return lines.joinToString("\n")
    }
}
