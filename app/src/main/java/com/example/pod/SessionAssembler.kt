package com.example.pod

import org.json.JSONObject
import java.io.File
import kotlin.math.floor

class LogShrunkException(val oldTotal: Int, val newTotal: Int) :
    Exception("Log shrunk from ${oldTotal / 12} to ${newTotal / 12} records")

class PassRejectedException(message: String) : Exception(message)

class ConnectionLostException(message: String) : Exception(message)

class PodNotFoundException(message: String) : Exception(message)

data class ByteDiff(
    val absOffset: Int,
    val record: Int,
    val byteInRecord: Int,
    val oldVal: Int,
    val newVal: Int,
    val streamChunk: Int,
    val byteInChunk: Int,
    val windowR0: Int
)

data class PassResult(
    val newBytes: Int,
    val seenPackets: Int,
    val r0: Int,
    val overlap: Int,
    val diffs: List<ByteDiff>
)

class SessionAssembler(initialTotal: Int? = null) {
    var total: Int? = null
        private set
    var buf: ByteArray = ByteArray(0)
        private set
    var obs: ByteArray = ByteArray(0)
        private set
    val alt: MutableMap<Int, MutableMap<Int, Int>> = mutableMapOf()

    init {
        if (initialTotal != null) {
            setTotal(initialTotal)
        }
    }

    fun setTotal(newTotal: Int) {
        val current = total
        if (current == null) {
            total = newTotal
            buf = ByteArray(newTotal)
            obs = ByteArray(newTotal)
            return
        }
        if (newTotal == current) return
        val grew = newTotal - current
        if (grew < 0 && grew % 12 == 0) {
            throw LogShrunkException(current, newTotal)
        }
        if (grew <= 0 || grew % 12 != 0) {
            throw IllegalArgumentException("Total changed unexpectedly from $current to $newTotal")
        }
        buf = buf.copyOf(newTotal)
        obs = obs.copyOf(newTotal)
        total = newTotal
    }

    fun compare(staged: Map<Int, ByteArray>): Pair<Int, List<Tuple4>> {
        var overlap = 0
        val diffs = mutableListOf<Tuple4>()
        for ((off, d) in staged) {
            for (i in d.indices) {
                val o = off + i
                if (o >= obs.size) continue
                val b = d[i].toInt() and 0xFF
                if ((obs[o].toInt() and 0xFF) > 0) {
                    overlap++
                    val cur = buf[o].toInt() and 0xFF
                    if (cur != b) {
                        diffs.add(Tuple4(o, cur, b, off))
                    }
                }
            }
        }
        return overlap to diffs
    }

    data class Tuple4(val offset: Int, val oldVal: Int, val newVal: Int, val chunkStart: Int)

    fun merge(staged: Map<Int, ByteArray>): Int {
        var newCount = 0
        for ((off, d) in staged) {
            for (i in d.indices) {
                val o = off + i
                if (o >= obs.size) continue
                val b = d[i].toInt() and 0xFF
                val currentObs = obs[o].toInt() and 0xFF
                val currentByte = buf[o].toInt() and 0xFF
                if (currentObs == 0) {
                    buf[o] = b.toByte()
                    obs[o] = 1
                    newCount++
                } else if (o in alt || currentByte != b) {
                    val map = alt.getOrPut(o) { mutableMapOf(currentByte to currentObs) }
                    map[b] = (map[b] ?: 0) + 1
                    val best = map.entries.maxWithOrNull { e1, e2 ->
                        val c = e1.value.compareTo(e2.value)
                        if (c != 0) c else (e1.key == currentByte).compareTo(e2.key == currentByte)
                    }!!
                    buf[o] = best.key.toByte()
                    obs[o] = minOf(255, map.values.sum()).toByte()
                } else {
                    obs[o] = minOf(255, currentObs + 1).toByte()
                }
            }
        }
        return newCount
    }

    fun knownBytes(): Int {
        val tot = total ?: return 0
        var missing = 0
        for (b in obs) {
            if (b.toInt() == 0) missing++
        }
        return tot - missing
    }

    fun complete(): Boolean {
        if (total == null) return false
        for (b in obs) {
            if (b.toInt() == 0) return false
        }
        return true
    }

    fun raw(): ByteArray {
        require(complete()) { "Assembler incomplete" }
        return buf.copyOf()
    }

    fun recordKnown(i: Int): Boolean {
        val start = 12 * i
        if (start + 12 > obs.size) return false
        for (j in 0 until 12) {
            if (obs[start + j].toInt() == 0) return false
        }
        return true
    }

    fun records(): List<Pair<Int, ByteArray>> {
        val n = (total ?: 0) / 12
        val out = mutableListOf<Pair<Int, ByteArray>>()
        for (i in 0 until n) {
            if (recordKnown(i)) {
                out.add(i to buf.copyOfRange(12 * i, 12 * i + 12))
            }
        }
        return out
    }

    fun allRawRecords(): List<ByteArray> {
        val n = (total ?: 0) / 12
        return (0 until n).map { i -> buf.copyOfRange(12 * i, 12 * i + 12) }
    }

    fun missingRecords(): List<Int> {
        val n = (total ?: 0) / 12
        return (0 until n).filter { !recordKnown(it) }
    }

    fun minObs(i: Int): Int {
        val start = 12 * i
        if (start + 12 > obs.size) return 0
        var m = 255
        for (j in 0 until 12) {
            m = minOf(m, obs[start + j].toInt() and 0xFF)
        }
        return m
    }

    fun voted(i: Int): Boolean {
        val start = 12 * i
        for (j in 0 until 12) {
            if ((start + j) in alt) return true
        }
        return false
    }

    fun weak(i: Int): Boolean = voted(i) || minObs(i) < 3

    fun coveragePct(): Int {
        val tot = total ?: return 0
        if (tot == 0) return 100
        return (100L * knownBytes() / tot).toInt()
    }

    fun toJsonString(): String {
        val root = JSONObject()
        root.put("version", 3)
        root.put("total", total)
        root.put("data", buf.toHex())
        root.put("obs", obs.toHex())
        val altObj = JSONObject()
        for ((offset, votes) in alt) {
            val vObj = JSONObject()
            for ((byteVal, cnt) in votes) {
                vObj.put(byteVal.toString(), cnt)
            }
            altObj.put(offset.toString(), vObj)
        }
        root.put("alt", altObj)
        return root.toString()
    }

    fun save(file: File) {
        file.parentFile?.mkdirs()
        file.writeText(toJsonString(), Charsets.UTF_8)
    }

    companion object {
        fun fromJsonString(jsonStr: String): SessionAssembler {
            val d = JSONObject(jsonStr)
            val totalVal = if (d.isNull("total")) null else d.getInt("total")
            val asm = SessionAssembler(totalVal)
            val ver = d.optInt("version", 1)
            when (ver) {
                3 -> {
                    asm.buf = hexToBytes(d.getString("data"))
                    asm.obs = hexToBytes(d.getString("obs"))
                    if (d.has("alt") && !d.isNull("alt")) {
                        val altObj = d.getJSONObject("alt")
                        val keys = altObj.keys()
                        while (keys.hasNext()) {
                            val oStr = keys.next()
                            val vObj = altObj.getJSONObject(oStr)
                            val vMap = mutableMapOf<Int, Int>()
                            val vKeys = vObj.keys()
                            while (vKeys.hasNext()) {
                                val vk = vKeys.next()
                                vMap[vk.toInt()] = vObj.getInt(vk)
                            }
                            asm.alt[oStr.toInt()] = vMap
                        }
                    }
                }
                2 -> {
                    asm.buf = hexToBytes(d.getString("data"))
                    asm.obs = hexToBytes(d.getString("mask"))
                }
                else -> {
                    if (d.has("chunks") && !d.isNull("chunks")) {
                        val chunks = d.getJSONObject("chunks")
                        val cKeys = chunks.keys()
                        while (cKeys.hasNext()) {
                            val kStr = cKeys.next()
                            val raw = hexToBytes(chunks.getString(kStr))
                            val off = kStr.toInt() * MilestoneProtocol.CHUNK_SIZE
                            for (i in raw.indices) {
                                if (off + i < asm.buf.size) {
                                    asm.buf[off + i] = raw[i]
                                    asm.obs[off + i] = 1
                                }
                            }
                        }
                    }
                }
            }
            return asm
        }

        fun load(file: File): SessionAssembler = fromJsonString(file.readText(Charsets.UTF_8))

        fun anchor(asm: SessionAssembler, m: Int): Int? {
            var fallback: Int? = null
            for (i in (m - 1) downTo 0) {
                if (asm.recordKnown(i)) {
                    val rec = asm.buf.copyOfRange(12 * i, 12 * i + 12)
                    if (MilestoneProtocol.checksumOk(rec)) return i
                    if (fallback == null) fallback = i
                }
            }
            return fallback
        }
    }
}

class PassTracker(
    private val asm: SessionAssembler,
    baseId: Int,
    private val window: Boolean = false
) {
    private var prevId = baseId
    private var prevK = -1
    var totalNew: Int? = null
        private set
    private val stage = mutableMapOf<Int, ByteArray>()
    var seen: Int = 0
        private set

    fun feed(pkt: PodFrame): Boolean {
        if (pkt.opcode == MilestoneProtocol.OP_GET_SESSIONS) {
            if (pkt.error != 0) {
                throw RuntimeException("pod error ${pkt.error}")
            }
            if (pkt.data.size >= 2) {
                totalNew = MilestoneProtocol.u16le(pkt.data, 0)
            }
        } else if (pkt.opcode == MilestoneProtocol.OP_WRITE_DOWNLOAD) {
            if (pkt.error != 0) {
                throw RuntimeException("pod error ${pkt.error} during download")
            }
            val diff = (pkt.id - prevId).let { val m = ((it % 256) + 256) % 256; if (m == 0) 256 else m }
            prevId = pkt.id
            prevK += diff
            seen++
            stage[prevK] = pkt.data
        }
        val tot = totalNew ?: return false
        val expectedChunks = (tot + MilestoneProtocol.CHUNK_SIZE - 1) / MilestoneProtocol.CHUNK_SIZE
        return stage.size >= expectedChunks
    }

    fun finish(onPodDelta: ((deltaBytes: Int, deltaRecords: Int) -> Unit)? = null): PassResult {
        val tNew = totalNew ?: throw PassRejectedException("Initial pod reply lost")
        val r0: Int
        val base: Int
        if (!window) {
            val prevTotal = asm.total
            if (prevTotal != null && tNew != prevTotal) {
                onPodDelta?.invoke(tNew - prevTotal, (tNew - prevTotal) / 12)
            }
            asm.setTotal(tNew)
            r0 = 0
            base = 0
        } else {
            val curTotal = asm.total
            val tail = (curTotal ?: 0) - tNew
            if (curTotal == null || tail < 0 || tail % 12 != 0) {
                throw PassRejectedException("Impossible alignment (announced $tNew, have $curTotal)")
            }
            r0 = tail / 12
            base = tail
        }

        val staged = mutableMapOf<Int, ByteArray>()
        val kmap = mutableMapOf<Int, Int>()
        val asmTotal = asm.total ?: 0
        for ((k, d) in stage) {
            if (MilestoneProtocol.CHUNK_SIZE * k + d.size > tNew) continue
            val off = base + MilestoneProtocol.CHUNK_SIZE * k
            if (off + d.size <= asmTotal) {
                staged[off] = d
                kmap[off] = k
            }
        }

        val (overlap, rawDiffs) = asm.compare(staged)
        if (rawDiffs.size > 0.05 * overlap + 3.0) {
            throw PassRejectedException("${rawDiffs.size} of $overlap bytes differ")
        }

        val diffs = rawDiffs.map { (o, oldV, newV, off) ->
            ByteDiff(
                absOffset = o,
                record = o / 12,
                byteInRecord = o % 12,
                oldVal = oldV,
                newVal = newV,
                streamChunk = kmap[off] ?: 0,
                byteInChunk = o - off,
                windowR0 = r0
            )
        }
        val mergedNew = asm.merge(staged)
        return PassResult(
            newBytes = mergedNew,
            seenPackets = seen,
            r0 = r0,
            overlap = overlap,
            diffs = diffs
        )
    }
}

data class MergeStats(
    val same: Int,
    val onlyOld: Int,
    val onlyNew: Int,
    val noise: Int,
    val different: Int
)

object LogMerger {
    fun mergeLogs(
        oldRecs: List<ByteArray>,
        newRecs: List<ByteArray>,
        minOverlap: Double = 0.3
    ): Pair<List<ByteArray>, MergeStats> {
        val oldHex = oldRecs.map { it.toHex() }
        val newHex = newRecs.map { it.toHex() }

        // Compute LCS matching blocks via DP (lengths are at most a few thousand records)
        val n = oldHex.size
        val m = newHex.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            val oi = oldHex[i]
            val row = dp[i]
            val nextRow = dp[i + 1]
            for (j in m - 1 downTo 0) {
                row[j] = if (oi == newHex[j]) {
                    1 + nextRow[j + 1]
                } else {
                    maxOf(nextRow[j], row[j + 1])
                }
            }
        }
        val same = dp[0][0]
        if (newRecs.isEmpty() || same < maxOf(10, floor(minOverlap * newRecs.size).toInt())) {
            throw IllegalArgumentException(
                "Pod log mismatch ($same of ${newRecs.size} records match); refusing merge."
            )
        }

        val out = mutableListOf<ByteArray>()
        var onlyOld = 0
        var onlyNew = 0
        var noise = 0
        var different = 0

        // Reconstruct matched pairs, then process unmatched spans identically to difflib replace/delete/insert
        val matches = mutableListOf<Pair<Int, Int>>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            if (oldHex[i] == newHex[j]) {
                matches.add(i to j)
                i++
                j++
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                i++
            } else {
                j++
            }
        }
        matches.add(n to m)

        var prevI = 0
        var prevJ = 0
        for ((mi, mj) in matches) {
            val delLen = mi - prevI
            val insLen = mj - prevJ
            if (delLen > 0 && insLen == 0) {
                for (k in prevI until mi) out.add(oldRecs[k])
                onlyOld += delLen
            } else if (insLen > 0 && delLen == 0) {
                for (k in prevJ until mj) out.add(newRecs[k])
                onlyNew += insLen
            } else if (delLen > 0 && insLen > 0) {
                val pairCount = minOf(delLen, insLen)
                for (t in 0 until pairCount) {
                    val a = oldRecs[prevI + t]
                    val b = newRecs[prevJ + t]
                    var diffBytes = 0
                    for (idx in 0 until 12) {
                        if (a[idx] != b[idx]) diffBytes++
                    }
                    if (diffBytes <= 3) {
                        noise++
                        val pickB = MilestoneProtocol.checksumOk(b) && !MilestoneProtocol.checksumOk(a)
                        out.add(if (pickB) b else a)
                    } else {
                        different++
                        out.add(a)
                        out.add(b)
                    }
                }
                for (k in (prevI + pairCount) until mi) out.add(oldRecs[k])
                for (k in (prevJ + pairCount) until mj) out.add(newRecs[k])
                onlyOld += delLen - pairCount
                onlyNew += insLen - pairCount
            }
            if (mi < n && mj < m) {
                out.add(oldRecs[mi])
            }
            prevI = mi + 1
            prevJ = mj + 1
        }

        return out to MergeStats(same, onlyOld, onlyNew, noise, different)
    }
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

fun hexToBytes(hex: String): ByteArray {
    val clean = hex.trim()
    val out = ByteArray(clean.length / 2)
    for (i in out.indices) {
        val idx = i * 2
        out[i] = clean.substring(idx, idx + 2).toInt(16).toByte()
    }
    return out
}
