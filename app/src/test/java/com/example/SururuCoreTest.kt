package com.example

import com.example.analysis.BlockKind
import com.example.analysis.MilestoneAnalyzer
import com.example.analysis.MilestoneExporters
import com.example.analysis.MilestoneFit
import com.example.analysis.SpringMassMetrics
import com.example.pod.LogShrunkException
import com.example.pod.LogMerger
import com.example.pod.MilestoneProtocol
import com.example.pod.PacketBuilder
import com.example.pod.PacketParser
import com.example.pod.PodVersion
import com.example.pod.SessionAssembler
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.random.Random

class SururuCoreTest {

    private fun syntheticDump(): ByteArray {
        val out = ByteArrayOutputStream()
        var dist = 100_000
        fun add(ts: Long, cad: Int, stance: Int, cnt: Int, dd: Int, fs: Int = 2, roi: Int = 1, leg: Int = 1) {
            dist += dd
            out.write(MilestoneProtocol.makeRecord(ts, cad, 1, stance, cnt, dist, fs, roi, leg))
        }
        val t = 640_000_000L
        add(t, 90, 600, 1, 3)
        val t0 = t + 3600L
        for (k in 0 until 12) {
            add(t0 + 60L * k, 180, 300, 6, 150, fs = if (k < 5) 2 else 1)
        }
        val t1 = t0 + 60L * 12L + 3600L
        for (k in 0 until 6) {
            add(t1 + 60L * k, 110, 620, 6, 80)
        }
        return out.toByteArray()
    }

    @Test
    fun `packet framing checksum and version parsing`() {
        val pb = PacketBuilder()
        val setTimePkt = pb.build(MilestoneProtocol.OP_SET_TIME, MilestoneProtocol.packU32le(123L))
        assertArrayEquals(byteArrayOf(0xAB.toByte(), 6, 0, 15, 123, 0, 0, 0), setTimePkt)

        val ledPkt = PacketBuilder().build(MilestoneProtocol.OP_LED_DEBUG, byteArrayOf(3))
        assertArrayEquals(byteArrayOf(0xAB.toByte(), 3, 0, 19, 3), ledPkt)

        // Feed fragmented packets into parser
        val parser = PacketParser()
        val rx = byteArrayOf(0xBA.toByte(), 5, 0, 16, 0, 75, 0)
        assertTrue(parser.feed(rx.copyOfRange(0, 3)).isEmpty())
        val frames = parser.feed(rx.copyOfRange(3, rx.size))
        assertEquals(1, frames.size)
        assertEquals(16, frames[0].opcode)
        assertEquals(75, MilestoneProtocol.u16le(frames[0].data, 0))

        // Record checksum verification
        val rec = MilestoneProtocol.makeRecord(640_000_000L, 180, 1, 300, 6, 12345, 2, 1, 1)
        assertTrue(MilestoneProtocol.checksumOk(rec))
        val bad = rec.copyOf()
        bad[4] = (bad[4].toInt() xor 0xFF).toByte()
        assertFalse(MilestoneProtocol.checksumOk(bad))

        // PodVersion parsing
        val v1 = PodVersion(byteArrayOf(0x51, 0x00, 0x03, 0x01, 0xF2.toByte(), 0x27))
        assertEquals("3.0.81", v1.short)
        assertEquals("1.3.0.81", v1.full)
        assertEquals(0x27F2, v1.platform)

        val vBoot = PodVersion(byteArrayOf(0x51, 0x00, 0x03, 0x00))
        assertEquals("3.0.81 (bootloader)", vBoot.toString())
    }

    @Test
    fun `led decision policy matches desktop rules`() {
        assertEquals("ok", MilestoneProtocol.ledDecisionKey(80, 0, 35.0))
        assertEquals("ok", MilestoneProtocol.ledDecisionKey(35, 0, 35.0))
        assertEquals("bateria", MilestoneProtocol.ledDecisionKey(34, 0, 35.0))
        assertEquals("pendente", MilestoneProtocol.ledDecisionKey(80, 3, 35.0))
        assertEquals("ambos", MilestoneProtocol.ledDecisionKey(20, 3, 35.0))
        assertEquals("ok", MilestoneProtocol.ledDecisionKey(null, null, 35.0))
        assertEquals("bateria", MilestoneProtocol.ledDecisionKey(50, 0, 60.0))
    }

    @Test
    fun `spring mass model computes valid biomechanics`() {
        val sm = SpringMassMetrics.springMass(
            contactMs = 240.0,
            flightMs = 95.0,
            speedMs = 3.5,
            massKg = 70.0,
            heightCm = 175.0
        )
        assertNotNull(sm)
        sm!!
        assertTrue(sm.fmaxBw in 1.8..3.2)
        assertTrue(sm.oscCm in 4.0..15.0)
        assertNotNull(sm.kvert)
        assertNotNull(sm.kleg)
        assertTrue(sm.kvert!! > 15.0 && sm.kvert < 80.0)
        assertTrue(sm.kleg!! > 4.0 && sm.kleg < 30.0)

        // Flight < 5ms should return null
        assertNull(
            SpringMassMetrics.springMass(
                contactMs = 600.0,
                flightMs = 2.0,
                speedMs = 1.4,
                massKg = 70.0,
                heightCm = 175.0
            )
        )
    }

    @Test
    fun `full synthetic dump analysis tcx and fit verification`() {
        val data = syntheticDump()
        val recs = MilestoneAnalyzer.recordsFromBytes(data)
        val (acts, shortActs) = MilestoneAnalyzer.analyzeAll(
            recsInput = recs,
            pausaSec = 300,
            fusoHours = -3.0,
            minDistM = 150.0,
            pesoKg = 70.0,
            cortes = emptyList(),
            alturaCm = 175.0
        )
        assertEquals(2, acts.size)
        assertEquals(1, shortActs.size)

        val run = acts[0]
        val walk = acts[1]
        assertEquals("corrida", run.tipo)
        assertEquals("caminhada", walk.tipo)
        assertEquals(1800.0, run.distanciaM, 1.0)
        assertEquals(400.0, run.ritmoCorrendo!!, 1.0)
        assertEquals(150.0 / 180.0, run.passoCorrida!!, 1e-6)
        assertEquals(100.0 * 5.0 / 12.0, run.pisada["high"]!!, 0.1)
        assertEquals(100.0 * 7.0 / 12.0, run.pisada["mid"]!!, 0.1)
        assertEquals(180.0, run.cadCorrida!!, 1e-6)
        assertEquals(300.0, run.contatoMs!!, 1e-6)
        assertEquals(45.0, run.contatoPct!!, 0.1)
        assertEquals(333.333 - 300.0, run.vooMs!!, 0.5)
        assertEquals(1.0, run.splits.first().km, 1e-6)
        assertEquals(400.0, run.splits.first().paceSecPerKm, 1.0)
        assertNull(walk.pisada["low"])
        assertEquals(110.0, walk.cadCaminhada!!, 1e-6)
        assertTrue(run.calorias!! > walk.calorias!!)
        assertNotNull(run.derivadas.kvert)
        assertNotNull(run.derivadas.kleg)

        // Verify TCX XML output
        val tcx = MilestoneExporters.buildTcx(run)
        assertTrue(tcx.contains("<Activity Sport=\"Running\">"))
        assertTrue(tcx.contains("<DistanceMeters>1800.0</DistanceMeters>"))

        // Verify binary FIT CRC and framing
        val fitBytes = MilestoneFit.buildFit(run)
        val fitInfo = MilestoneFit.verifyFit(fitBytes)
        assertTrue(fitInfo.headerCrcOk)
        assertTrue(fitInfo.fileCrcOk)
        assertEquals(1, fitInfo.sessionSport)
        assertEquals(180_000L, fitInfo.sessionDistanceCm)
        assertEquals(2, fitInfo.lapCount)

        // Manual adjustment cut test
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val tRun0Utc = MilestoneProtocol.EPOCH_2000_SEC + 640_000_000L + 3600L - 3 * 3600L
        val sStr = sdf.format(Date((tRun0Utc + 120L) * 1000L))
        val eStr = sdf.format(Date((tRun0Utc + 600L) * 1000L))
        val (adjActs, _) = MilestoneAnalyzer.analyzeAll(
            recsInput = MilestoneAnalyzer.recordsFromBytes(data),
            pausaSec = 300,
            fusoHours = -3.0,
            minDistM = 150.0,
            pesoKg = null,
            cortes = listOf("$sStr..$eStr")
        )
        val adjRun = adjActs.first { it.tipo == "corrida" }
        assertTrue(adjRun.ajustada)
        assertEquals(8, adjRun.registros)
        assertEquals(8 * 150.0, adjRun.distanciaM, 1.0)
        assertEquals(480.0, adjRun.totalS, 1.0)

        // Damaged middle record becomes GAP without losing total distance
        val bad = data.copyOf()
        bad[12 * 6 + 4] = (bad[12 * 6 + 4].toInt() xor 0xFF).toByte()
        val (actsBad, _) = MilestoneAnalyzer.analyzeAll(
            MilestoneAnalyzer.recordsFromBytes(bad), 300, -3.0, 150.0, null
        )
        assertEquals(2, actsBad.size)
        assertEquals(1, actsBad[0].danificados)
        assertEquals(1800.0, actsBad[0].distanciaM, 1.0)
        assertTrue(actsBad[0].blocks.any { it.kind == BlockKind.GAP })
    }

    @Test
    fun `assembler voting and circular log merging`() {
        val rnd = Random(7)
        val a = SessionAssembler(120)
        try {
            a.setTotal(108)
            fail("Shrinking log should throw LogShrunkException")
        } catch (e: LogShrunkException) {
            assertEquals(120, e.oldTotal)
            assertEquals(108, e.newTotal)
            assertEquals(120, a.total)
        }

        fun mkRaw(ts: Long): ByteArray {
            val b = ByteArray(12) { rnd.nextInt(256).toByte() }
            ByteBuffer.wrap(b, 0, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(ts.toInt())
            return b
        }
        val old = (0 until 400).map { i -> mkRaw(1000L + 60L * i) }
        val newTail = (0 until 15).map { i -> mkRaw(100_000L + 60L * i) }
        val pod = old.drop(25) + newTail
        val noisy = pod.map { it.copyOf() }
        for (k in listOf(40, 41, 150)) {
            noisy[k][7] = (noisy[k][7].toInt() xor 0x10).toByte()
        }
        val (merged, stats) = LogMerger.mergeLogs(old, noisy)
        val expected = old + newTail
        assertEquals(expected.size, merged.size)
        for (i in expected.indices) {
            assertArrayEquals(expected[i], merged[i])
        }
        assertEquals(25, stats.onlyOld)
        assertEquals(15, stats.onlyNew)
        assertEquals(3, stats.noise)
    }

    @Test
    fun `sample activity factory produces realistic interactive chart dataset`() {
        val sample = com.example.analysis.SampleActivityFactory.createSampleRun()
        assertEquals("corrida", sample.tipo)
        assertTrue(sample.distanciaM > 5000.0)
        assertTrue(sample.splits.size >= 5)
        assertNotNull(sample.ritmoCorrendo)
        assertNotNull(sample.cadCorrida)
        assertNotNull(sample.derivadas.kvert)
        assertTrue(sample.blocks.size == 27)
    }

    @Test
    fun `offline scientific coach detects high impact and low cadence with citations`() {
        val out = ByteArrayOutputStream()
        var dist = 0
        val t0 = 700_000_000L
        for (k in 0 until 10) {
            dist += 170
            // cadence 160 spm, prolonged stance 300ms, heel strike (0), high impact (2)
            out.write(MilestoneProtocol.makeRecord(t0 + 60L * k, 160, 1, 300, 6, dist, fs = 0, roi = 2, leg = 0))
        }
        val recs = MilestoneAnalyzer.recordsFromBytes(out.toByteArray())
        val (acts, _) = MilestoneAnalyzer.analyzeAll(recs, 300, -3.0, 150.0, 72.0, emptyList(), 175.0)
        val run = acts.single()

        val reportPt = com.example.analysis.BiomechanicsCoachEngine.analyze(
            activity = run,
            prefs = com.example.data.SururuPrefs(peso = 72.0, altura = 175.0),
            languageCode = "pt-BR"
        )
        assertTrue(reportPt.insights.any { it.id == "impact_very_high" && it.severity == com.example.analysis.InsightSeverity.ALERT })
        assertTrue(reportPt.insights.any { it.id == "cadence_low" && it.citations.any { c -> c.id == "heiderscheit2011" } })
        assertTrue(reportPt.overallScore < 75)

        val reportEn = com.example.analysis.BiomechanicsCoachEngine.analyze(
            activity = run,
            prefs = com.example.data.SururuPrefs(peso = 72.0, altura = 175.0),
            languageCode = "en-US"
        )
        assertTrue(reportEn.isEnglish)
        assertTrue(reportEn.insights.any { it.id == "impact_very_high" && it.finding.contains("high ground-impact") })
    }

    @Test
    fun `offline scientific coach rewards optimal mechanics and detects forefoot achilles load`() {
        val out = ByteArrayOutputStream()
        var dist = 0
        val t0 = 700_100_000L
        for (k in 0 until 10) {
            dist += 225
            // 180 spm, 230 ms stance, forefoot (2), low impact (0)
            out.write(MilestoneProtocol.makeRecord(t0 + 60L * k, 180, 1, 230, 6, dist, fs = 2, roi = 0, leg = 1))
        }
        val recs = MilestoneAnalyzer.recordsFromBytes(out.toByteArray())
        val (acts, _) = MilestoneAnalyzer.analyzeAll(recs, 300, -3.0, 150.0, 68.0, emptyList(), 172.0)
        val run = acts.single()

        val report = com.example.analysis.BiomechanicsCoachEngine.analyze(
            activity = run,
            prefs = com.example.data.SururuPrefs(peso = 68.0, altura = 172.0),
            languageCode = "pt-BR"
        )
        assertTrue(report.overallScore >= 85)
        assertTrue(report.insights.any { it.id == "impact_well_controlled" })
        assertTrue(report.insights.any { it.id == "cadence_optimal" })
        assertTrue(report.insights.any { it.id == "strike_heavy_forefoot" && it.citations.any { c -> c.id == "kulmala2013" } })
    }

    @Test
    fun `live stream recorder builds valid activity for tcx and fit export`() {
        val baseMs = 1_765_000_000_000L
        val pts = (0 until 20).map { i ->
            com.example.analysis.LiveRecordedPoint(
                timestampMs = baseMs + i * 1000L,
                cadence = 178,
                speedMs = 3.2,
                podDistanceM = 1000.0 + i * 3.2,
                stanceMs = 235,
                footStrike = "mid",
                rateOfImpact = "low",
                legAngle = "mid"
            )
        }
        val act = com.example.analysis.LiveStreamRecorder.buildActivityData(
            points = pts,
            fusoHours = -3.0,
            pesoKg = 70.0,
            alturaCm = 175.0
        )
        assertNotNull(act)
        act!!
        assertEquals("corrida", act.tipo)
        assertEquals(20, act.registros)
        assertTrue(act.distanciaM > 50.0)
        assertNotNull(act.derivadas.kvert)

        val tcx = MilestoneExporters.buildTcx(act)
        assertTrue(tcx.contains("<Activity Sport=\"Running\">"))
        assertTrue(tcx.contains("<Trackpoint>"))

        val fit = MilestoneFit.buildFit(act)
        val fitInfo = MilestoneFit.verifyFit(fit)
        assertTrue(fitInfo.headerCrcOk)
        assertTrue(fitInfo.fileCrcOk)
        assertEquals(1, fitInfo.sessionSport)
        assertTrue((fitInfo.sessionDistanceCm ?: 0L) > 5000L)
    }
}
