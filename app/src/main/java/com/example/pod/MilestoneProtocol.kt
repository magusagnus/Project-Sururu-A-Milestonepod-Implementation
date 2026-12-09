package com.example.pod

import java.util.UUID

object MilestoneProtocol {
    const val EPOCH_2000_SEC: Long = 946684800L // 2000-01-01T00:00:00Z
    const val CHUNK_SIZE = 15
    const val BATERIA_MINIMA_DEFAULT = 35.0

    val SERVICE_POD: UUID = uuid16("fff0")
    val CHR_POD_TO_HOST: UUID = uuid16("fff1") // notify
    val CHR_HOST_TO_POD: UUID = uuid16("fff2") // write

    val SERVICE_RSC: UUID = uuid16("1814")
    val CHR_RSC_MEASUREMENT: UUID = uuid16("2a53") // notify
    val CHR_RSC_EXT: UUID = uuid16("ff00") // notify
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val OP_GET_VERSION = 1
    const val OP_WRITE_DOWNLOAD = 10
    const val OP_GET_SESSIONS = 14
    const val OP_SET_TIME = 15
    const val OP_BATTERY = 16
    const val OP_LED_DEBUG = 19
    const val OP_GET_TIME = 22

    fun uuid16(short: String): UUID =
        UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")

    fun lowMidHigh(code: Int): String = when (code) {
        0 -> "low"
        1 -> "mid"
        2 -> "high"
        else -> "?"
    }

    fun u16le(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    fun u32le(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xFFL) or
            ((b[off + 1].toLong() and 0xFFL) shl 8) or
            ((b[off + 2].toLong() and 0xFFL) shl 16) or
            ((b[off + 3].toLong() and 0xFFL) shl 24)

    fun packU32le(v: Long): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 24) and 0xFF).toByte()
    )

    fun ts30(rec: ByteArray): Long = u32le(rec, 0) and 0x3FFFFFFFL

    fun checksumOk(rec: ByteArray): Boolean {
        if (rec.size < 12) return false
        val rtype = rec[5].toInt() and 0xFF
        if (rtype == 0) return true
        val distAlgs = u32le(rec, 8)
        val chk = ((distAlgs ushr 28) and 0x0FL).toInt()
        val tmp = rec.copyOf(12)
        tmp[11] = (tmp[11].toInt() and 0x0F).toByte()
        var s = 0
        for (byte in tmp) {
            s += (byte.toInt() and 0xFF)
        }
        s = ((s ushr 8) and 0xFF) xor (s and 0xFF)
        s = ((s ushr 4) and 0xFF) xor (s and 0x0F)
        return (chk - s) == 0
    }

    fun makeRecord(
        tsSecs: Long,
        steps: Int,
        rtype: Int,
        stance: Int,
        cnt: Int,
        dist: Int,
        fs: Int,
        roi: Int,
        leg: Int,
        synced: Int = 1
    ): ByteArray {
        val ts = (tsSecs and 0x3FFFFFFFL) or ((synced.toLong() and 1L) shl 31)
        val sc = (stance and 0x3FF) or ((cnt and 0x3F) shl 10)
        val da = (dist.toLong() and 0x1FFFFFL) or
            ((fs.toLong() and 3L) shl 21) or
            ((roi.toLong() and 3L) shl 23) or
            ((leg.toLong() and 3L) shl 25)
        val rec = ByteArray(12)
        val tsBytes = packU32le(ts)
        tsBytes.copyInto(rec, 0)
        rec[4] = (steps and 0xFF).toByte()
        rec[5] = (rtype and 0xFF).toByte()
        rec[6] = (sc and 0xFF).toByte()
        rec[7] = ((sc ushr 8) and 0xFF).toByte()
        val daBytes = packU32le(da)
        daBytes.copyInto(rec, 8)

        val tmp = rec.copyOf()
        tmp[11] = (tmp[11].toInt() and 0x0F).toByte()
        var s = 0
        for (byte in tmp) {
            s += (byte.toInt() and 0xFF)
        }
        s = ((s ushr 8) and 0xFF) xor (s and 0xFF)
        s = ((s ushr 4) and 0xFF) xor (s and 0x0F)
        rec[11] = ((rec[11].toInt() and 0x0F) or ((s and 0xF) shl 4)).toByte()
        return rec
    }

    fun parseSession(rec: ByteArray): ParsedSessionRecord {
        require(rec.size == 12) { "Record must be 12 bytes, got ${rec.size}" }
        val ts = u32le(rec, 0)
        val steps = rec[4].toInt() and 0xFF
        val rtype = rec[5].toInt() and 0xFF
        val stanceCnt = u16le(rec, 6)
        val distAlgs = u32le(rec, 8)
        val ts30Val = ts and 0x3FFFFFFFL
        val dateUtcSec = EPOCH_2000_SEC + ts30Val
        val timeSynced = ((ts ushr 31) and 1L).toInt()
        val chkOk = checksumOk(rec)
        val hex = rec.joinToString("") { "%02x".format(it) }

        return if (rtype == 0 || rtype == 1 || rtype == 3) {
            ParsedSessionRecord(
                type = rtype,
                ts30 = ts30Val,
                dateUtcSec = dateUtcSec,
                timeSynced = timeSynced,
                checksumOk = chkOk,
                rawHex = hex,
                officeWalk = ((ts ushr 30) and 1L).toInt(),
                steps = steps,
                stance = stanceCnt and 0x3FF,
                sec10Count = (stanceCnt ushr 10) and 0x3F,
                distanceRaw = (distAlgs and 0x1FFFFFL).toInt(),
                footStrike = lowMidHigh(((distAlgs ushr 21) and 3L).toInt()),
                rateOfImpact = lowMidHigh(((distAlgs ushr 23) and 3L).toInt()),
                legAngle = lowMidHigh(((distAlgs ushr 25) and 3L).toInt())
            )
        } else if (rtype == 2) {
            ParsedSessionRecord(
                type = rtype,
                ts30 = ts30Val,
                dateUtcSec = dateUtcSec,
                timeSynced = timeSynced,
                checksumOk = chkOk,
                rawHex = hex,
                battery = steps and 0x7F,
                flashError = (steps ushr 7) and 1,
                stackMonitor = (ts ushr 30).toInt(),
                accMaxDelta = (rec[6].toInt() and 0xFF) / 10.0
            )
        } else {
            ParsedSessionRecord(
                type = rtype,
                ts30 = ts30Val,
                dateUtcSec = dateUtcSec,
                timeSynced = timeSynced,
                checksumOk = chkOk,
                rawHex = hex
            )
        }
    }

    fun parseRsc(d: ByteArray): RscMeasurement? {
        if (d.size < 6) return null
        val flags = d[0].toInt() and 0xFF
        val speed = u16le(d, 1) / 256.0
        val cadence = d[3].toInt() and 0xFF
        val stride = u16le(d, 4)
        val dist = if (d.size >= 10) u32le(d, 6) / 10.0 else null
        val paceMinKm = if (speed > 0.0) kotlin.math.round(((1000.0 / speed) / 60.0) * 100.0) / 100.0 else null
        return RscMeasurement(
            running = (flags and 4) != 0,
            speedMs = speed,
            paceMinKm = paceMinKm,
            cadence = cadence,
            stride = stride,
            distanceM = dist
        )
    }

    fun parseRscExt(d: ByteArray): RscExtMeasurement? {
        if (d.size < 4) return null
        val stance = u16le(d, 1)
        val f = d[3].toInt() and 0xFF
        return RscExtMeasurement(
            stanceMs = stance,
            footStrike = lowMidHigh(f and 3),
            legAngle = lowMidHigh((f ushr 2) and 3),
            rateOfImpact = lowMidHigh((f ushr 4) and 3)
        )
    }

    data class LedStep(val green: Boolean, val red: Boolean, val durationSec: Double)

    val LED_PATTERNS: Map<String, List<LedStep>> = mapOf(
        "ok" to listOf(LedStep(true, false, 1.0)),
        "bateria" to listOf(LedStep(false, true, 1.0)),
        "pendente" to listOf(LedStep(false, true, 0.5), LedStep(false, false, 0.5)),
        "ambos" to listOf(LedStep(false, true, 0.25), LedStep(false, false, 0.25))
    )

    fun ledDecisionKey(battery: Int?, pending: Int?, minBatt: Double = BATERIA_MINIMA_DEFAULT): String {
        val low = battery != null && battery < minBatt
        val pend = pending != null && pending > 0
        return when {
            low && pend -> "ambos"
            low -> "bateria"
            pend -> "pendente"
            else -> "ok"
        }
    }
}

data class ParsedSessionRecord(
    val type: Int,
    val ts30: Long,
    val dateUtcSec: Long,
    val timeSynced: Int,
    val checksumOk: Boolean,
    val rawHex: String,
    val officeWalk: Int = 0,
    val steps: Int = 0,
    val stance: Int = 0,
    val sec10Count: Int = 0,
    val distanceRaw: Int = 0,
    val footStrike: String = "?",
    val rateOfImpact: String = "?",
    val legAngle: String = "?",
    val battery: Int? = null,
    val flashError: Int? = null,
    val stackMonitor: Int? = null,
    val accMaxDelta: Double? = null
)

data class RscMeasurement(
    val running: Boolean,
    val speedMs: Double,
    val paceMinKm: Double?,
    val cadence: Int,
    val stride: Int,
    val distanceM: Double?
)

data class RscExtMeasurement(
    val stanceMs: Int,
    val footStrike: String,
    val legAngle: String,
    val rateOfImpact: String
)

data class PodFrame(
    val id: Int,
    val opcode: Int,
    val error: Int,
    val data: ByteArray
)

class PacketBuilder {
    var nextId: Int = 0
        private set

    fun build(opcode: Int, params: ByteArray = ByteArray(0)): ByteArray {
        val pkt = ByteArray(4 + params.size)
        pkt[0] = 0xAB.toByte()
        pkt[1] = (2 + params.size).toByte()
        pkt[2] = (nextId and 0xFF).toByte()
        pkt[3] = (opcode and 0xFF).toByte()
        params.copyInto(pkt, 4)
        nextId += 1
        return pkt
    }
}

class PacketParser {
    private var state = 0
    private var size = 0
    private val buf = ArrayList<Int>(24)

    fun reset() {
        state = 0
        size = 0
        buf.clear()
    }

    fun feed(data: ByteArray): List<PodFrame> {
        val out = mutableListOf<PodFrame>()
        for (rawByte in data) {
            val b = rawByte.toInt() and 0xFF
            when (state) {
                2 -> {
                    buf.add(b)
                    if (buf.size == size) {
                        val pid = buf[0]
                        val opcode = buf[1]
                        val err = buf[2]
                        val payload = ByteArray(maxOf(0, buf.size - 3)) { idx -> buf[idx + 3].toByte() }
                        reset()
                        if (opcode == 0) continue
                        out.add(PodFrame(pid, opcode, err, payload))
                    }
                }
                1 -> {
                    if (b > 20 || b < 3) {
                        reset()
                    } else {
                        size = b
                        buf.clear()
                        state = 2
                    }
                }
                else -> {
                    if (b == 0xBA) {
                        state = 1
                    }
                }
            }
        }
        return out
    }
}

class PodVersion(rawInput: ByteArray) {
    val raw: ByteArray = rawInput.copyOf()
    val build: Int
    val minor: Int
    val major: Int
    val app: Int?
    val platform: Int?

    init {
        val d = ByteArray(maxOf(4, raw.size))
        raw.copyInto(d)
        build = d[0].toInt() and 0xFF
        minor = d[1].toInt() and 0xFF
        major = d[2].toInt() and 0xFF
        app = if (raw.size >= 4) d[3].toInt() and 0xFF else null
        platform = if (raw.size >= 6) MilestoneProtocol.u16le(d, 4) else null
    }

    val short: String get() = "$major.$minor.$build"
    val full: String get() = "${app?.toString() ?: "?"}.$major.$minor.$build"

    override fun toString(): String =
        short + if (app == 0) " (bootloader)" else ""
}
