package com.example.pod

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.coroutines.coroutineContext

data class PodInfoResult(
    val version: PodVersion,
    val battery: Int?,
    val clockUtcSec: Long?
)

data class PodStatusResult(
    val battery: Int?,
    val pending: Int?,
    val ledKey: String,
    val reason: String
)

data class ScannedPod(
    val name: String,
    val address: String,
    val rssi: Int,
    val isMilestoneMatch: Boolean
)

class MilestoneBleManager(private val context: Context) {

    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bm?.adapter
    }

    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null
    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    suspend fun findPod(
        address: String? = null,
        timeoutMs: Long = 15_000L,
        log: (String) -> Unit
    ): BluetoothDevice {
        val adapter = bluetoothAdapter ?: throw PodNotFoundException("Bluetooth unavailable")
        if (!adapter.isEnabled) throw PodNotFoundException("Bluetooth is turned off")

        val scanner = adapter.bluetoothLeScanner
            ?: throw PodNotFoundException("BLE scanner unavailable")

        val cleanAddr = address?.trim()?.takeIf { it.isNotEmpty() }
        val hit = CompletableDeferred<BluetoothDevice>()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val name = result.scanRecord?.deviceName ?: dev.name ?: ""
                val matched = if (cleanAddr != null) {
                    dev.address.equals(cleanAddr, ignoreCase = true)
                } else {
                    name.startsWith("Milestone", ignoreCase = true) ||
                        name.startsWith("Zwift RunPod", ignoreCase = true)
                }
                if (matched && !hit.isCompleted) {
                    log("  ${if (name.isNotEmpty()) name else dev.address}  ${dev.address}")
                    hit.complete(dev)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                if (!hit.isCompleted) {
                    hit.completeExceptionally(PodNotFoundException("BLE scan failed ($errorCode)"))
                }
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        scanner.startScan(null, settings, callback)
        return try {
            withTimeout(timeoutMs) { hit.await() }
        } catch (_: TimeoutCancellationException) {
            throw PodNotFoundException("Pod not found (tap or move it briefly when scan starts)")
        } finally {
            try {
                scanner.stopScan(callback)
            } catch (_: Exception) {
            }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun scanPods(
        durationMs: Long = 8_000L,
        includeAllDevices: Boolean = false,
        onUpdate: (List<ScannedPod>) -> Unit
    ) {
        val adapter = bluetoothAdapter ?: throw PodNotFoundException("Bluetooth unavailable")
        if (!adapter.isEnabled) throw PodNotFoundException("Bluetooth is turned off")

        val scanner = adapter.bluetoothLeScanner
            ?: throw PodNotFoundException("BLE scanner unavailable")

        val found = linkedMapOf<String, ScannedPod>()
        val lock = Any()
        val scanError = CompletableDeferred<Unit>()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val addr = dev.address ?: return
                val rawName = result.scanRecord?.deviceName ?: dev.name ?: ""
                val isMatch = rawName.startsWith("Milestone", ignoreCase = true) ||
                    rawName.startsWith("Zwift RunPod", ignoreCase = true)
                if (!includeAllDevices && !isMatch && rawName.isBlank()) return
                if (!includeAllDevices && !isMatch) return

                val item = ScannedPod(
                    name = rawName.ifBlank { addr },
                    address = addr,
                    rssi = result.rssi,
                    isMilestoneMatch = isMatch
                )
                val snapshot = synchronized(lock) {
                    found[addr] = item
                    found.values.sortedWith(
                        compareByDescending<ScannedPod> { it.isMilestoneMatch }
                            .thenByDescending { it.rssi }
                    )
                }
                onUpdate(snapshot)
            }

            override fun onScanFailed(errorCode: Int) {
                if (!scanError.isCompleted) {
                    scanError.completeExceptionally(PodNotFoundException("BLE scan failed ($errorCode)"))
                }
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        scanner.startScan(null, settings, callback)
        try {
            val stepMs = 200L
            var elapsed = 0L
            while (coroutineContext.isActive && elapsed < durationMs) {
                if (scanError.isCompleted) {
                    scanError.await()
                }
                delay(stepMs)
                elapsed += stepMs
            }
        } finally {
            try {
                scanner.stopScan(callback)
            } catch (_: Exception) {
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun <T> withPodConnection(
        device: BluetoothDevice,
        onDisconnectedUnexpectedly: (() -> Unit)? = null,
        block: suspend (PodConnection) -> T
    ): T {
        val conn = PodConnection(context, device, onDisconnectedUnexpectedly)
        try {
            conn.connect()
            return block(conn)
        } finally {
            conn.close()
        }
    }

    suspend fun readInfo(
        address: String?,
        tl: (String, Map<String, Any?>) -> String,
        log: (String) -> Unit
    ): PodInfoResult {
        log(tl("pod.searching", emptyMap()))
        val dev = findPod(address, log = log)
        return withPodConnection(dev) { conn ->
            val pod = PodClient(conn)
            pod.start()
            val ver = pod.version()
            val bat = try {
                pod.battery()
            } catch (_: Exception) {
                null
            }
            val clock = try {
                pod.podTimeUtcSec()
            } catch (e: Exception) {
                log(tl("backend.clock_unavailable", mapOf("error" to (e.message ?: "error"))))
                null
            }
            val clockStr = clock?.let { formatUtc(it) } ?: "—"
            log(
                tl(
                    "backend.info_line",
                    mapOf("version" to ver.short, "battery" to (bat ?: "?"), "clock" to clockStr)
                )
            )
            PodInfoResult(ver, bat, clock)
        }
    }

    suspend fun checkStatus(
        address: String?,
        stateFile: File,
        minBatt: Double,
        ledSeconds: Double,
        showLed: Boolean,
        tl: (String, Map<String, Any?>) -> String,
        log: (String) -> Unit
    ): PodStatusResult {
        log(tl("pod.searching", emptyMap()))
        val dev = findPod(address, log = log)
        return withPodConnection(dev) { conn ->
            val pod = PodClient(conn)
            pod.start()
            val bat = try {
                pod.battery()
            } catch (e: Exception) {
                log(tl("backend.battery_error", mapOf("error" to (e.message ?: "error"))))
                null
            }
            val pend = pendingSessions(pod, stateFile)
            val (key, reason) = ledDecisionWithReason(bat, pend, minBatt, tl)
            log(
                tl(
                    "backend.status_line",
                    mapOf(
                        "battery" to (bat ?: "?"),
                        "pending" to (pend?.toString() ?: "?"),
                        "key" to key,
                        "reason" to reason
                    )
                )
            )
            if (showLed) {
                runLedPattern(pod, key, ledSeconds)
            }
            PodStatusResult(bat, pend, key, reason)
        }
    }

    suspend fun testLeds(
        address: String?,
        green: Boolean,
        red: Boolean,
        seconds: Double,
        tl: (String, Map<String, Any?>) -> String,
        log: (String) -> Unit
    ) {
        log(tl("pod.searching", emptyMap()))
        val dev = findPod(address, log = log)
        withPodConnection(dev) { conn ->
            val pod = PodClient(conn)
            pod.start()
            pod.setLeds(green, red)
            val colorNames = buildList {
                if (green) add(tl("led.green", emptyMap()))
                if (red) add(tl("led.red", emptyMap()))
            }.joinToString(" + ")
            log(tl("led.on", mapOf("colors" to colorNames, "seconds" to seconds.toInt())))
            delay((seconds * 1000).toLong())
            pod.setLeds(false, false)
            log(tl("led.off_cmd", emptyMap()))
        }
    }

    suspend fun runLiveMonitor(
        address: String?,
        onStep: (RscMeasurement) -> Unit,
        onExt: (RscExtMeasurement) -> Unit,
        tl: (String, Map<String, Any?>) -> String,
        log: (String) -> Unit
    ) {
        log(tl("pod.searching", emptyMap()))
        val dev = findPod(address, log = log)
        withPodConnection(dev) { conn ->
            conn.enableNotify(MilestoneProtocol.SERVICE_RSC, MilestoneProtocol.CHR_RSC_MEASUREMENT) { data ->
                MilestoneProtocol.parseRsc(data)?.let(onStep)
            }
            try {
                conn.enableNotify(MilestoneProtocol.SERVICE_RSC, MilestoneProtocol.CHR_RSC_EXT) { data ->
                    MilestoneProtocol.parseRscExt(data)?.let(onExt)
                }
            } catch (_: Exception) {
                // Some pods expose only standard RSC measurement
            }
            log(tl("live.running", emptyMap()))
            while (coroutineContext.isActive && conn.isConnected) {
                delay(200)
            }
        }
    }

    suspend fun syncSessions(
        address: String?,
        stateFile: File,
        outCsvFile: File,
        outBinFile: File,
        conflictsCsvFile: File,
        setClock: Boolean = false,
        onlyClock: Boolean = false,
        reset: Boolean = false,
        mergeRequested: Boolean = false,
        signalLed: Boolean = true,
        minBatt: Double = 35.0,
        tl: (String, Map<String, Any?>) -> String,
        log: (String) -> Unit
    ): SessionAssembler {
        var asm = SessionAssembler()
        var archive: SessionAssembler? = null
        var activeStateFile = stateFile
        val podStateFile = File(stateFile.parentFile, stateFile.name + ".pod.json")

        fun startMergeMode(old: SessionAssembler) {
            archive = old
            activeStateFile = podStateFile
            asm = if (podStateFile.exists()) SessionAssembler.load(podStateFile) else SessionAssembler()
        }

        if (stateFile.exists() && !reset) {
            asm = SessionAssembler.load(stateFile)
            log(
                tl(
                    "sync.resuming",
                    mapOf(
                        "path" to stateFile.name,
                        "coverage" to tl(
                            "status.coverage",
                            mapOf("pct" to asm.coveragePct(), "missing" to asm.missingRecords().size)
                        )
                    )
                )
            )
            if (mergeRequested) {
                if (!asm.complete()) {
                    throw IllegalStateException(tl("err.merge_incomplete", emptyMap()))
                }
                log(tl("sync.merge_mode", emptyMap()))
                startMergeMode(asm)
            }
        }

        val passes = if (onlyClock) 1 else 6
        val gapPasses = 60
        val confirmPasses = if (onlyClock) 0 else 15
        val retries = 6
        var clockDone = false
        var forceFirst = false
        var lastAddr = address ?: ""

        for (attemptIdx in 1..retries) {
            try {
                log(tl("pod.searching", emptyMap()))
                val dev = findPod(address, log = log)
                lastAddr = dev.address
                var intentionalClose = false
                withPodConnection(
                    dev,
                    onDisconnectedUnexpectedly = {
                        if (!intentionalClose) log(tl("sync.pod_disconnected", emptyMap()))
                    }
                ) { conn ->
                    val pod = PodClient(conn)
                    pod.start()
                    try {
                        val ver = pod.version()
                        log(tl("sync.version", mapOf("value" to ver.short)))
                    } catch (e: Exception) {
                        log(tl("sync.version_failed", mapOf("error" to (e.message ?: "error"))))
                    }
                    try {
                        val t = pod.podTimeUtcSec()
                        log(tl("sync.clock", mapOf("value" to formatUtc(t))))
                    } catch (e: Exception) {
                        log(tl("sync.clock_failed", mapOf("error" to (e.message ?: "error"))))
                    }
                    try {
                        downloadAll(
                            pod = pod,
                            asm = asm,
                            passes = if (attemptIdx == 1 || forceFirst) passes else 1,
                            gapPasses = gapPasses,
                            confirmPasses = confirmPasses,
                            save = { if (asm.total != null) asm.save(activeStateFile) },
                            conflictsFile = conflictsCsvFile,
                            tl = tl,
                            log = log
                        )
                        if ((setClock || onlyClock) && !clockDone) {
                            clockDone = true
                            maybeSetClock(pod, asm, tl, log)
                        }
                        if (signalLed && !onlyClock) {
                            signalResult(pod, asm.complete(), 3.0, minBatt, tl, log)
                        }
                    } finally {
                        intentionalClose = true
                    }
                }
                forceFirst = false
                break
            } catch (e: LogShrunkException) {
                if (archive != null) throw e
                log(tl("sync.log_shrunk", mapOf("error" to (e.message ?: ""))))
                startMergeMode(asm)
                forceFirst = true
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (asm.total != null) asm.save(activeStateFile)
                val msg = e.message ?: e::class.java.simpleName
                if (attemptIdx == retries) {
                    log(tl("sync.gave_up", mapOf("n" to attemptIdx, "error" to msg)))
                    break
                }
                log(tl("sync.attempt_failed", mapOf("n" to attemptIdx, "total" to retries, "error" to msg)))
                log(tl("sync.retry", emptyMap()))
                delay(2000)
            }
        }

        val archived = archive
        if (archived != null) {
            if (asm.total != null) asm.save(activeStateFile)
            if (asm.total == null || !asm.complete()) {
                val cov = if (asm.total != null) {
                    tl("status.coverage", mapOf("pct" to asm.coveragePct(), "missing" to asm.missingRecords().size))
                } else {
                    tl("sync.nothing_received", emptyMap())
                }
                throw IllegalStateException(tl("err.current_log_incomplete", mapOf("coverage" to cov)))
            }
            val (merged, stats) = LogMerger.mergeLogs(archived.allRawRecords(), asm.allRawRecords())
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val bak = File(stateFile.parentFile, "${stateFile.name}.bak-$stamp")
            stateFile.copyTo(bak, overwrite = true)
            val baks = (stateFile.parentFile?.listFiles { f -> f.name.startsWith("${stateFile.name}.bak-") }
                ?.sortedBy { it.name } ?: emptyList())
            if (baks.size > 5) {
                baks.dropLast(5).forEach { it.delete() }
            }
            val outAsm = SessionAssembler(merged.size * 12)
            val joined = ByteArray(merged.size * 12)
            merged.forEachIndexed { idx, rec -> rec.copyInto(joined, idx * 12) }
            outAsm.merge(mapOf(0 to joined))
            outAsm.save(stateFile)
            asm = outAsm
            podStateFile.delete()
            log(
                tl(
                    "sync.merged",
                    mapOf(
                        "total" to merged.size,
                        "same" to stats.same,
                        "only_old" to stats.onlyOld,
                        "only_new" to stats.onlyNew,
                        "noise" to stats.noise
                    )
                ) + if (stats.different > 0) tl("sync.merged_diff", mapOf("n" to stats.different)) else ""
            )
            log(tl("sync.backup_copy", mapOf("path" to bak.name)))
        }

        if (asm.total != null) {
            asm.save(stateFile)
        } else {
            throw IllegalStateException(tl("err.no_session_data", emptyMap()))
        }

        if (!onlyClock) {
            exportSessions(asm, outCsvFile, outBinFile, tl, log)
        }
        return asm
    }

    private suspend fun downloadAll(
        pod: PodClient,
        asm: SessionAssembler,
        passes: Int,
        gapPasses: Int,
        confirmPasses: Int,
        save: () -> Unit,
        conflictsFile: File,
        tl: (String, Map<String, Any?>) -> String,
        log: (String) -> Unit
    ) {
        val csvLabels = mapOf("pass" to "passada", "window" to "janela", "confirm" to "confirmação")
        var confHeaderWritten = conflictsFile.exists() && conflictsFile.length() > 0

        fun logConflicts(label: String, info: PassResult) {
            if (info.diffs.isEmpty()) return
            conflictsFile.parentFile?.mkdirs()
            val sb = StringBuilder()
            if (!confHeaderWritten) {
                sb.append("passada,pos_abs,registro,byte_no_registro,valor_antigo,valor_novo,pedaco_no_fluxo,byte_no_pedaco,janela_r0\n")
                confHeaderWritten = true
            }
            for (d in info.diffs) {
                sb.append(
                    "$label,${d.absOffset},${d.record},${d.byteInRecord},%02x,%02x,${d.streamChunk},${d.byteInChunk},${d.windowR0}\n"
                        .format(d.oldVal, d.newVal)
                )
            }
            conflictsFile.appendText(sb.toString(), Charsets.UTF_8)
        }

        fun coverageStr() = tl(
            "status.coverage",
            mapOf("pct" to asm.coveragePct(), "missing" to asm.missingRecords().size)
        )

        fun extraStr(info: PassResult): String =
            if (info.diffs.isNotEmpty()) {
                tl("dl.divergences", mapOf("n" to info.diffs.size, "overlap" to info.overlap))
            } else ""

        suspend fun one(start: Long, window: Boolean, kind: String, n: Int): PassResult? {
            val label = tl("dl.label_$kind", mapOf("n" to n))
            val tr = try {
                sessionsPass(pod, asm, start, window)
            } catch (e: RuntimeException) {
                if (!window) throw e
                log(tl("dl.window_refused", mapOf("label" to label, "error" to (e.message ?: ""))))
                throw NoWindowsException()
            }
            val info = try {
                tr.finish { deltaBytes, deltaRecs ->
                    log(
                        tl(
                            "log.pod_delta",
                            mapOf(
                                "bytes" to "%+d".format(deltaBytes),
                                "records" to "%+d".format(deltaRecs)
                            )
                        )
                    )
                }
            } catch (e: PassRejectedException) {
                log(tl("dl.discarded", mapOf("label" to label, "reason" to (e.message ?: ""))))
                return null
            }
            if (info.diffs.isNotEmpty()) {
                logConflicts("${csvLabels[kind]} $n", info)
            }
            save()
            return info
        }

        // Phase 1: full passes
        for (n in 1..passes) {
            val info = one(0L, false, "pass", n) ?: continue
            log(
                tl(
                    "dl.pass_result",
                    mapOf(
                        "label" to tl("dl.label_pass", mapOf("n" to n)),
                        "seen" to info.seenPackets,
                        "new" to info.newBytes,
                        "coverage" to coverageStr(),
                        "extra" to extraStr(info)
                    )
                )
            )
            if (asm.complete()) break
            val tot = asm.total ?: 0
            if (tot > 0 && info.newBytes < 0.01 * tot) {
                log(tl("dl.no_gain", emptyMap()))
                break
            }
        }
        if (asm.total == null) {
            throw RuntimeException(tl("err.pod_no_response", emptyMap()))
        }

        // Phase 2: targeted gap windows
        val attempts = mutableMapOf<Int, Int>()
        for (g in 1..gapPasses) {
            val cand = asm.missingRecords().filter { (attempts[it] ?: 0) < 2 }
            if (cand.isEmpty()) break
            val m = cand[0]
            attempts[m] = (attempts[m] ?: 0) + 1
            val r = SessionAssembler.anchor(asm, m)
            val start = if (r != null) {
                MilestoneProtocol.ts30(asm.buf.copyOfRange(12 * r, 12 * r + 12))
            } else 0L
            val info = try {
                one(start, r != null, "window", g)
            } catch (_: NoWindowsException) {
                break
            }
            if (info != null) {
                log(
                    tl(
                        "dl.window_result",
                        mapOf(
                            "label" to tl("dl.label_window", mapOf("n" to g)),
                            "target" to m,
                            "start" to (r ?: 0),
                            "new" to info.newBytes,
                            "coverage" to coverageStr(),
                            "extra" to extraStr(info)
                        )
                    )
                )
            }
        }

        // Phase 3: confirm suspect records
        val sus = mutableMapOf<Int, Int>()
        for (g in 1..confirmPasses) {
            val cand = asm.records()
                .filter { (i, raw) -> !MilestoneProtocol.checksumOk(raw) && asm.weak(i) && (sus[i] ?: 0) < 3 }
                .map { it.first }
            if (cand.isEmpty()) break
            val m = cand[0]
            sus[m] = (sus[m] ?: 0) + 1
            val r = SessionAssembler.anchor(asm, m)
            val start = if (r != null) {
                MilestoneProtocol.ts30(asm.buf.copyOfRange(12 * r, 12 * r + 12))
            } else 0L
            val info = try {
                one(start, r != null, "confirm", g)
            } catch (_: NoWindowsException) {
                break
            }
            if (info != null) {
                log(
                    tl(
                        "dl.confirm_result",
                        mapOf(
                            "label" to tl("dl.label_confirm", mapOf("n" to g)),
                            "rec" to m,
                            "reads" to asm.minObs(m),
                            "extra" to extraStr(info)
                        )
                    )
                )
            }
        }
    }

    private class NoWindowsException : Exception()

    private suspend fun sessionsPass(
        pod: PodClient,
        asm: SessionAssembler,
        startSecs: Long,
        window: Boolean,
        firstTimeoutMs: Long = 10_000L,
        idleTimeoutMs: Long = 2_500L
    ): PassTracker {
        pod.drainQueue()
        val baseId = pod.pb.nextId and 0xFF
        pod.send(MilestoneProtocol.OP_GET_SESSIONS, MilestoneProtocol.packU32le(startSecs))
        val tr = PassTracker(asm, baseId, window)
        var timeoutMs = firstTimeoutMs
        while (true) {
            val pkt = try {
                withTimeout(timeoutMs) { pod.receiveFrame() }
            } catch (_: TimeoutCancellationException) {
                break
            }
            timeoutMs = idleTimeoutMs
            if (tr.feed(pkt)) break
        }
        if (!pod.isConnected) {
            throw ConnectionLostException("Disconnected mid-download")
        }
        return tr
    }

    private suspend fun maybeSetClock(
        pod: PodClient,
        asm: SessionAssembler,
        tl: (String, Map<String, Any?>) -> String,
        log: (String) -> Unit
    ) {
        if (!asm.complete()) {
            log(tl("clock.not_set", emptyMap()))
            return
        }
        val before = pod.podTimeUtcSec()
        log(tl("clock.before", mapOf("time" to formatUtc(before))))
        val nowSec = System.currentTimeMillis() / 1000L
        pod.setTimeUtcSec(nowSec)
        val after = pod.podTimeUtcSec()
        val diff = after - (System.currentTimeMillis() / 1000L)
        log(tl("clock.after", mapOf("time" to formatUtc(after), "diff" to "%+d".format(diff))))
    }

    private suspend fun pendingSessions(pod: PodClient, stateFile: File): Int? {
        var tss = mutableListOf<Long>()
        if (stateFile.exists()) {
            try {
                val asm = SessionAssembler.load(stateFile)
                tss = asm.records()
                    .filter { (_, raw) ->
                        MilestoneProtocol.checksumOk(raw) && ((raw[5].toInt() and 0xFF) in listOf(0, 1, 2, 3))
                    }
                    .map { (_, raw) -> MilestoneProtocol.ts30(raw) }
                    .toMutableList()
                try {
                    val limit = (pod.podTimeUtcSec() - MilestoneProtocol.EPOCH_2000_SEC) + 86400L
                    tss = tss.filter { it <= limit }.toMutableList()
                } catch (_: Exception) {
                }
            } catch (_: Exception) {
                tss.clear()
            }
        }
        val last = tss.maxOrNull()
        val start = if (last != null) maxOf(last - 1L, 0L) else 0L
        val localGe = if (last != null) tss.count { it >= last } else 0

        pod.drainQueue()
        return try {
            pod.send(MilestoneProtocol.OP_GET_SESSIONS, MilestoneProtocol.packU32le(start))
            var totalNew: Int? = null
            withTimeout(6_000L) {
                while (true) {
                    val pkt = pod.receiveFrame()
                    if (pkt.opcode == MilestoneProtocol.OP_GET_SESSIONS) {
                        if (pkt.error != 0) return@withTimeout
                        totalNew = MilestoneProtocol.u16le(pkt.data, 0)
                        break
                    }
                }
            }
            delay(500)
            pod.drainQueue()
            totalNew?.let { maxOf(0, it / 12 - localGe) }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun signalResult(
        pod: PodClient,
        ok: Boolean,
        seconds: Double,
        minBatt: Double,
        tl: (String, Map<String, Any?>) -> String,
        log: (String) -> Unit
    ) {
        try {
            val bat = try {
                pod.battery()
            } catch (_: Exception) {
                null
            }
            val (key, reason) = ledDecisionWithReason(bat, if (ok) 0 else 1, minBatt, tl)
            log(
                tl(
                    "led.signal_log",
                    mapOf(
                        "battery" to (bat?.let { "$it%" } ?: "?"),
                        "key" to key,
                        "seconds" to seconds.toInt(),
                        "reason" to reason
                    )
                )
            )
            runLedPattern(pod, key, seconds)
        } catch (e: Exception) {
            log(tl("led.failed", mapOf("error" to (e.message ?: e::class.java.simpleName))))
        }
    }

    private suspend fun runLedPattern(pod: PodClient, key: String, seconds: Double) {
        val steps = MilestoneProtocol.LED_PATTERNS[key] ?: return
        val endTime = System.currentTimeMillis() + (seconds * 1000).toLong()
        try {
            while (System.currentTimeMillis() < endTime) {
                for (step in steps) {
                    pod.setLeds(step.green, step.red)
                    delay((step.durationSec * 1000).toLong())
                    if (System.currentTimeMillis() >= endTime) break
                }
            }
        } finally {
            try {
                pod.setLeds(false, false)
            } catch (_: Exception) {
            }
        }
    }

    private fun ledDecisionWithReason(
        battery: Int?,
        pending: Int?,
        minBatt: Double,
        tl: (String, Map<String, Any?>) -> String
    ): Pair<String, String> {
        val key = MilestoneProtocol.ledDecisionKey(battery, pending, minBatt)
        val reasons = mutableListOf<String>()
        if (battery != null && battery < minBatt) {
            reasons.add(tl("led.reason_low_battery", mapOf("battery" to battery, "min" to minBatt.toInt())))
        }
        if (pending != null && pending > 0) {
            reasons.add(tl("led.reason_pending", mapOf("n" to pending)))
        }
        val reason = if (reasons.isNotEmpty()) reasons.joinToString("; ") else tl("led.reason_ok", emptyMap())
        return key to reason
    }

    private fun exportSessions(
        asm: SessionAssembler,
        outCsvFile: File,
        outBinFile: File,
        tl: (String, Map<String, Any?>) -> String,
        log: (String) -> Unit
    ) {
        outCsvFile.parentFile?.mkdirs()
        val sb = StringBuilder()
        sb.append("record_index,date_utc,time_synced,office_walk,type,steps,stance,sec10_count,distance_raw,foot_strike,rate_of_impact,leg_angle,battery,checksum_ok,min_obs,votado,raw_hex\n")
        var bad = 0
        val records = asm.records()
        for ((i, raw) in records) {
            val r = MilestoneProtocol.parseSession(raw)
            if (!r.checksumOk) bad++
            val dateStr = formatUtc(r.dateUtcSec)
            sb.append(
                "$i,$dateStr,${r.timeSynced},${r.officeWalk},${r.type},${r.steps},${r.stance},${r.sec10Count},${r.distanceRaw},${r.footStrike},${r.rateOfImpact},${r.legAngle},${r.battery ?: ""},${r.checksumOk},${asm.minObs(i)},${asm.voted(i)},${r.rawHex}\n"
            )
        }
        outCsvFile.writeText(sb.toString(), Charsets.UTF_8)
        val nrec = (asm.total ?: 0) / 12
        log(tl("export.records", mapOf("n" to records.size, "total" to nrec, "out" to outCsvFile.name)))
        if (bad > 0) log(tl("export.bad_checksum", mapOf("n" to bad)))
        if (asm.alt.isNotEmpty()) log(tl("export.voted", mapOf("n" to asm.alt.size)))
        if (asm.complete()) {
            outBinFile.writeBytes(asm.raw())
            log(tl("export.raw_saved", mapOf("path" to outBinFile.name)))
        } else {
            val miss = asm.missingRecords()
            val idxPreview = miss.take(25).joinToString(", ") + if (miss.size > 25) "..." else ""
            log(tl("export.missing", mapOf("n" to miss.size, "indices" to idxPreview)))
        }
    }

    private fun formatUtc(unixSec: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(unixSec * 1000L))
    }
}

class PodClient(private val conn: PodConnection) {
    val pb = PacketBuilder()
    private val parser = PacketParser()
    private val queue = Channel<PodFrame>(Channel.UNLIMITED)

    val isConnected: Boolean get() = conn.isConnected

    suspend fun start() {
        conn.enableNotify(MilestoneProtocol.SERVICE_POD, MilestoneProtocol.CHR_POD_TO_HOST) { bytes ->
            for (pkt in parser.feed(bytes)) {
                queue.trySend(pkt)
            }
        }
    }

    fun drainQueue() {
        while (queue.tryReceive().isSuccess) {
            // drain
        }
    }

    suspend fun receiveFrame(): PodFrame = queue.receive()

    suspend fun send(opcode: Int, params: ByteArray = ByteArray(0)) {
        conn.writeCharacteristic(
            MilestoneProtocol.SERVICE_POD,
            MilestoneProtocol.CHR_HOST_TO_POD,
            pb.build(opcode, params)
        )
    }

    suspend fun command(opcode: Int, params: ByteArray = ByteArray(0), timeoutMs: Long = 5_000L): ByteArray {
        send(opcode, params)
        return withTimeout(timeoutMs) {
            while (true) {
                val pkt = queue.receive()
                if (pkt.opcode == opcode) {
                    if (pkt.error != 0) {
                        throw RuntimeException("pod error ${pkt.error} on opcode $opcode")
                    }
                    return@withTimeout pkt.data
                }
            }
            @Suppress("UNREACHABLE_CODE")
            ByteArray(0)
        }
    }

    suspend fun version(): PodVersion = PodVersion(command(MilestoneProtocol.OP_GET_VERSION))

    suspend fun battery(): Int {
        val d = command(MilestoneProtocol.OP_BATTERY)
        return MilestoneProtocol.u16le(d, 0)
    }

    suspend fun podTimeUtcSec(): Long {
        val d = command(MilestoneProtocol.OP_GET_TIME)
        val secs = MilestoneProtocol.u32le(d, 0)
        return MilestoneProtocol.EPOCH_2000_SEC + secs
    }

    suspend fun setTimeUtcSec(unixSec: Long) {
        val secsSince2000 = maxOf(0L, unixSec - MilestoneProtocol.EPOCH_2000_SEC)
        command(MilestoneProtocol.OP_SET_TIME, MilestoneProtocol.packU32le(secsSince2000))
    }

    suspend fun setLeds(green: Boolean, red: Boolean) {
        val flag = (if (green) 1 else 0) or (if (red) 2 else 0)
        command(MilestoneProtocol.OP_LED_DEBUG, byteArrayOf(flag.toByte()))
    }
}

@SuppressLint("MissingPermission")
class PodConnection(
    private val context: Context,
    private val device: BluetoothDevice,
    private val onDisconnectedUnexpectedly: (() -> Unit)? = null
) {
    private var gatt: BluetoothGatt? = null
    @Volatile
    var isConnected: Boolean = false
        private set

    private val connectDeferred = CompletableDeferred<Unit>()
    private val servicesDeferred = CompletableDeferred<Unit>()
    private val opMutex = Mutex()
    private var writeDeferred: CompletableDeferred<Int>? = null
    private var descDeferred: CompletableDeferred<Int>? = null
    private var mtuDeferred: CompletableDeferred<Int>? = null
    private val notifyCallbacks = mutableMapOf<UUID, (ByteArray) -> Unit>()

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                isConnected = true
                if (!connectDeferred.isCompleted) connectDeferred.complete(Unit)
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val wasConnected = isConnected
                isConnected = false
                if (!connectDeferred.isCompleted) {
                    connectDeferred.completeExceptionally(ConnectionLostException("Failed to connect (status $status)"))
                }
                if (!servicesDeferred.isCompleted) {
                    servicesDeferred.completeExceptionally(ConnectionLostException("Disconnected before service discovery"))
                }
                writeDeferred?.completeExceptionally(ConnectionLostException("Disconnected"))
                descDeferred?.completeExceptionally(ConnectionLostException("Disconnected"))
                mtuDeferred?.completeExceptionally(ConnectionLostException("Disconnected"))
                if (wasConnected) {
                    onDisconnectedUnexpectedly?.invoke()
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                if (!servicesDeferred.isCompleted) servicesDeferred.complete(Unit)
            } else {
                if (!servicesDeferred.isCompleted) {
                    servicesDeferred.completeExceptionally(RuntimeException("Service discovery failed ($status)"))
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            mtuDeferred?.complete(mtu)
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            writeDeferred?.complete(status)
        }

        override fun onDescriptorWrite(
            g: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            descDeferred?.complete(status)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            @Suppress("DEPRECATION")
            val value = characteristic.value ?: return
            notifyCallbacks[characteristic.uuid]?.invoke(value.copyOf())
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            notifyCallbacks[characteristic.uuid]?.invoke(value.copyOf())
        }
    }

    suspend fun connect() {
        gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            @Suppress("DEPRECATION")
            device.connectGatt(context, false, gattCallback)
        }
        withTimeout(12_000L) {
            connectDeferred.await()
            servicesDeferred.await()
        }
        // Best-effort MTU bump to speed up long session transfers without breaking older pods
        try {
            val g = gatt
            if (g != null && isConnected) {
                val def = CompletableDeferred<Int>()
                mtuDeferred = def
                if (g.requestMtu(185)) {
                    withTimeout(1_200L) { def.await() }
                }
            }
        } catch (_: Exception) {
        }
    }

    suspend fun enableNotify(serviceUuid: UUID, charUuid: UUID, onData: (ByteArray) -> Unit) {
        opMutex.withLock {
            val g = gatt ?: throw ConnectionLostException("Not connected")
            val svc = g.getService(serviceUuid) ?: throw RuntimeException("Service $serviceUuid missing")
            val chr = svc.getCharacteristic(charUuid) ?: throw RuntimeException("Characteristic $charUuid missing")
            notifyCallbacks[charUuid] = onData
            g.setCharacteristicNotification(chr, true)
            val cccd = chr.getDescriptor(MilestoneProtocol.CCCD_UUID) ?: return
            val def = CompletableDeferred<Int>()
            descDeferred = def
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
            withTimeout(5_000L) { def.await() }
        }
    }

    suspend fun writeCharacteristic(serviceUuid: UUID, charUuid: UUID, data: ByteArray) {
        opMutex.withLock {
            val g = gatt ?: throw ConnectionLostException("Not connected")
            val svc = g.getService(serviceUuid) ?: throw RuntimeException("Service $serviceUuid missing")
            val chr = svc.getCharacteristic(charUuid) ?: throw RuntimeException("Characteristic $charUuid missing")
            val def = CompletableDeferred<Int>()
            writeDeferred = def
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(chr, data, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            } else {
                @Suppress("DEPRECATION")
                chr.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                chr.value = data
                @Suppress("DEPRECATION")
                g.writeCharacteristic(chr)
            }
            val status = withTimeout(5_000L) { def.await() }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                throw RuntimeException("GATT write failed ($status)")
            }
        }
    }

    fun close() {
        isConnected = false
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
    }
}
