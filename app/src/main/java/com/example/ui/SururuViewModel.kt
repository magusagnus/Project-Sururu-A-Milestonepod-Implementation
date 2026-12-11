package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.analysis.ActivityData
import com.example.analysis.ActivityPdfExporter
import com.example.analysis.ActivityReportRenderer
import com.example.analysis.LiveRecordedPoint
import com.example.analysis.LiveStreamRecorder
import com.example.analysis.LoadedDataset
import com.example.analysis.MilestoneAnalyzer
import com.example.analysis.MilestoneExporters
import com.example.analysis.MilestoneFit
import com.example.data.ShoeItem
import com.example.data.SururuConfig
import com.example.data.SururuPrefs
import com.example.health.HealthConnectAvailability
import com.example.health.HealthConnectSync
import com.example.i18n.I18nManager
import com.example.pod.LiveMonitorService
import com.example.pod.MilestoneBleManager
import com.example.pod.PodVersion
import com.example.pod.ScannedPod
import com.example.ui.charts.ChartBitmapRenderer
import com.example.ui.charts.ChartCatalog
import com.example.ui.charts.ChartMode
import com.example.ui.charts.XAxisMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class SururuTab { ACTIVITY, SPLITS, HISTORY, POD }

data class LiveTelemetrySample(
    val seq: Int,
    val cadence: Int?,
    val paceMinKm: Double?,
    val stanceMs: Int?
)

data class AlertMessage(val title: String, val detail: String)

data class SururuUiState(
    val prefs: SururuPrefs = SururuPrefs(),
    val langVersion: Int = 0,
    val isRtl: Boolean = false,
    val availableLanguages: List<Pair<String, String>> = emptyList(),
    val detectedLanguageName: String = "",
    val activeTab: SururuTab = SururuTab.ACTIVITY,
    val dataset: LoadedDataset? = null,
    val summaryText: String = "",
    val selectedActivityIndex: Int? = null, // ActivityData.n
    val activityFilter: Int = 0, // 0 = All, 1 = Runs, 2 = Walks
    // Activity chart controls
    val presetIndex: Int = 1, // preset.pace_foot
    val chartMode: ChartMode = ChartMode.OVERLAY,
    val xAxisMode: XAxisMode = XAxisMode.TIME,
    val normalize: Boolean = false,
    val showBand: Boolean = true,
    val smoothWindow: Int = 1,
    val selectedSeries: Set<String> = setOf("pace", "foot"),
    val scatterX: String = "cad",
    val scatterY: String = "pace",
    val scatterColor: String = "foot",
    // History chart controls
    val historyFilter: Int = 0, // 0 = Runs, 1 = Walks, 2 = All
    val historyNormalize: Boolean = false,
    val historySmooth: Int = 1,
    val historySeries: Set<String> = setOf("dist"),
    // Pod state
    val battery: Int? = null,
    val batteryLowWarn: Boolean = false,
    val firmwareVersion: PodVersion? = null,
    val podClockUtcSec: Long? = null,
    val clockRead: Boolean = false,
    val liveRunning: Boolean = false,
    val liveCadence: Int? = null,
    val livePaceMinKm: Double? = null,
    val liveStanceMs: Int? = null,
    val liveFoot: String? = null,
    val liveImpact: String? = null,
    val liveLeg: String? = null,
    val liveHistory: List<LiveTelemetrySample> = emptyList(),
    val liveRecordEnabled: Boolean = false,
    val liveRecordCount: Int = 0,
    val liveRecordDistM: Double = 0.0,
    val liveRecordElapsedSec: Long = 0L,
    val pendingLiveSaveActivity: ActivityData? = null,
    val logLines: List<String> = emptyList(),
    // BLE Scanner modal state
    val showPodScannerDialog: Boolean = false,
    val isScanningPods: Boolean = false,
    val scannedPods: List<ScannedPod> = emptyList(),
    val scanIncludeAll: Boolean = false,
    val scanError: String? = null,
    // Share sheet event
    val shareIntent: Intent? = null,
    // Health Connect permission prompt event
    val requestHealthConnectPermissions: Boolean = false,
    // Busy & status
    val busyTitle: String? = null,
    val busyDetail: String? = null,
    val toastMessage: String? = null,
    val alertDialog: AlertMessage? = null,
    val isLoadingData: Boolean = false,
    val hasCompletedInitialLoad: Boolean = false
) {
    val isBusy: Boolean get() = busyTitle != null
    val selectedActivity: ActivityData?
        get() = dataset?.acts?.firstOrNull { it.n == selectedActivityIndex }
            ?: dataset?.acts?.lastOrNull()
}

class SururuViewModel(application: Application) : AndroidViewModel(application) {

    val i18n = I18nManager(application)
    private val config = SururuConfig(application)
    private val ble = MilestoneBleManager(application)

    private val _uiState = MutableStateFlow(SururuUiState())
    val uiState: StateFlow<SururuUiState> = _uiState.asStateFlow()

    private var activeTaskJob: Job? = null
    private var liveSeqCounter = 0
    private val liveRecLock = Any()
    private val liveRecordedPoints = mutableListOf<LiveRecordedPoint>()
    private var liveRecordStartMs: Long = 0L
    private var liveRecDistAccumM: Double = 0.0
    private var liveRecLastPodDistM: Double? = null
    private var liveRecLastPointMs: Long = 0L

    init {
        val prefs = config.load()
        i18n.setLanguage(prefs.idioma)
        val avail = i18n.available()
        val det = i18n.detect()
        _uiState.update {
            it.copy(
                prefs = prefs,
                isRtl = i18n.isRtl,
                availableLanguages = avail.entries.map { e -> e.key to e.value },
                detectedLanguageName = avail[det] ?: det
            )
        }
        reloadData(showLoadingToast = false)
        viewModelScope.launch {
            LiveMonitorService.stopRequests.collect {
                if (_uiState.value.liveRunning) {
                    cancelTask()
                }
            }
        }
    }

    fun t(key: String, args: Map<String, Any?> = emptyMap()): String = i18n.t(key, args)

    fun selectTab(tab: SururuTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectActivity(act: ActivityData) {
        _uiState.update { it.copy(selectedActivityIndex = act.n) }
    }

    fun setActivityFilter(filterIdx: Int) {
        _uiState.update { it.copy(activityFilter = filterIdx) }
    }

    fun selectPreset(index: Int) {
        val preset = ChartCatalog.PRESETS.getOrNull(index) ?: return
        if (preset.mode == null) {
            _uiState.update { it.copy(presetIndex = index) }
            return
        }
        _uiState.update { st ->
            if (preset.mode == ChartMode.OVERLAY) {
                st.copy(
                    presetIndex = index,
                    chartMode = ChartMode.OVERLAY,
                    selectedSeries = preset.overlaySeries.toSet(),
                    showBand = preset.band
                )
            } else {
                val (x, y, c) = preset.scatterTriple!!
                st.copy(
                    presetIndex = index,
                    chartMode = ChartMode.SCATTER,
                    scatterX = x,
                    scatterY = y,
                    scatterColor = c,
                    showBand = false
                )
            }
        }
    }

    fun setChartMode(mode: ChartMode) {
        _uiState.update { it.copy(chartMode = mode) }
    }

    fun setXAxisMode(axis: XAxisMode) {
        _uiState.update { it.copy(xAxisMode = axis) }
    }

    fun setNormalize(norm: Boolean) {
        _uiState.update { it.copy(normalize = norm) }
    }

    fun setShowBand(band: Boolean) {
        _uiState.update { it.copy(showBand = band) }
    }

    fun setSmoothWindow(window: Int) {
        _uiState.update { it.copy(smoothWindow = window.coerceIn(1, 9)) }
    }

    fun toggleSeries(key: String) {
        _uiState.update { st ->
            val next = st.selectedSeries.toMutableSet()
            if (key in next) next.remove(key) else next.add(key)
            st.copy(selectedSeries = next, presetIndex = 0)
        }
    }

    fun setScatterX(key: String) {
        _uiState.update { it.copy(scatterX = key, presetIndex = 0) }
    }

    fun setScatterY(key: String) {
        _uiState.update { it.copy(scatterY = key, presetIndex = 0) }
    }

    fun setScatterColor(key: String) {
        _uiState.update { it.copy(scatterColor = key, presetIndex = 0) }
    }

    fun setHistoryFilter(filter: Int) {
        _uiState.update { it.copy(historyFilter = filter) }
    }

    fun setHistoryNormalize(norm: Boolean) {
        _uiState.update { it.copy(historyNormalize = norm) }
    }

    fun setHistorySmooth(w: Int) {
        _uiState.update { it.copy(historySmooth = w.coerceIn(1, 9)) }
    }

    fun toggleHistorySeries(key: String) {
        _uiState.update { st ->
            val next = st.historySeries.toMutableSet()
            if (key in next) next.remove(key) else next.add(key)
            st.copy(historySeries = next)
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    fun dismissAlert() {
        _uiState.update { it.copy(alertDialog = null) }
    }

    private fun appendLog(line: String) {
        _uiState.update { st ->
            val next = (st.logLines + line).takeLast(500)
            st.copy(logLines = next, busyDetail = line)
        }
    }

    fun copyLog() {
        val text = _uiState.value.logLines.joinToString("\n")
        val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Sururu Log", text))
        showToast(t("toast.log_copied"))
    }

    fun reloadData(overrideFile: File? = null, showLoadingToast: Boolean = true) {
        viewModelScope.launch {
            if (showLoadingToast) showToast(t("toast.reading"))
            _uiState.update { it.copy(isLoadingData = true) }
            try {
                val prefs = _uiState.value.prefs
                val result = withContext(Dispatchers.IO) {
                    val src = overrideFile ?: config.findSource(prefs) ?: return@withContext null
                    val (data, known) = MilestoneAnalyzer.loadSource(src)
                    val recs = MilestoneAnalyzer.recordsFromBytes(data, known)
                    val (acts, shortActs) = MilestoneAnalyzer.analyzeAll(
                        recsInput = recs,
                        pausaSec = prefs.pausa,
                        fusoHours = prefs.fuso,
                        minDistM = prefs.minDist,
                        pesoKg = prefs.peso.takeIf { it > 0.0 },
                        cortes = prefs.cortes,
                        alturaCm = prefs.altura.takeIf { it > 0.0 }
                    )
                    val ds = LoadedDataset(
                        sourcePath = src.absolutePath,
                        sourceName = src.name,
                        rawData = data,
                        known = known,
                        recs = recs,
                        acts = acts,
                        shortActs = shortActs
                    )
                    val summary = MilestoneAnalyzer.summaryText(
                        acts = acts,
                        shortActs = shortActs,
                        recs = recs,
                        minDistM = prefs.minDist,
                        tl = { k, a -> i18n.t(k, a) },
                        fmtNum = { x, nd -> i18n.fmtNum(x, nd) }
                    )
                    ds to summary
                }
                if (result == null) {
                    _uiState.update {
                        it.copy(
                            dataset = null,
                            summaryText = "",
                            selectedActivityIndex = null,
                            isLoadingData = false
                        )
                    }
                    if (showLoadingToast) showToast(t("toast.no_data"))
                } else {
                    val (ds, summary) = result
                    val keepIdx = _uiState.value.selectedActivityIndex
                    val chosen = ds.acts.firstOrNull { it.n == keepIdx }?.n ?: ds.acts.lastOrNull()?.n
                    _uiState.update {
                        it.copy(
                            dataset = ds,
                            summaryText = summary,
                            selectedActivityIndex = chosen,
                            isLoadingData = false
                        )
                    }
                    if (showLoadingToast) {
                        showToast(t("toast.loaded", mapOf("n" to ds.acts.size, "file" to ds.sourceName)))
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingData = false,
                        hasCompletedInitialLoad = true,
                        alertDialog = AlertMessage(t("alert.read_failed"), e.message ?: e::class.java.simpleName)
                    )
                }
            } finally {
                _uiState.update { it.copy(hasCompletedInitialLoad = true) }
            }
        }
    }

    fun importFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val destFile = withContext(Dispatchers.IO) {
                    val name = queryDisplayName(app, uri) ?: "imported_${System.currentTimeMillis()}.bin"
                    val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    val target = File(config.importsDir, safeName)
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(target).use { output -> input.copyTo(output) }
                    } ?: error("Cannot open selected file")
                    // Validate immediately before storing in prefs
                    MilestoneAnalyzer.loadSource(target)
                    target
                }
                val newPrefs = _uiState.value.prefs.copy(fonte = destFile.absolutePath)
                config.save(newPrefs)
                _uiState.update { it.copy(prefs = newPrefs) }
                reloadData(destFile)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(alertDialog = AlertMessage(t("alert.read_failed"), e.message ?: e::class.java.simpleName))
                }
            }
        }
    }

    fun useDefaultSource() {
        val newPrefs = _uiState.value.prefs.copy(fonte = "")
        config.save(newPrefs)
        _uiState.update { it.copy(prefs = newPrefs) }
        reloadData()
    }

    fun applyAdjustment(startText: String, endText: String): Boolean {
        val fuso = _uiState.value.prefs.fuso
        return try {
            val t0 = MilestoneAnalyzer.parseLocalToSecs2000(startText.trim(), fuso)
            val t1 = MilestoneAnalyzer.parseLocalToSecs2000(endText.trim(), fuso)
            if (t1 <= t0) {
                throw IllegalArgumentException(t("err.adjust_order"))
            }
            val cut = "${startText.trim()}..${endText.trim()}"
            val newPrefs = _uiState.value.prefs.copy(cortes = _uiState.value.prefs.cortes + cut)
            config.save(newPrefs)
            _uiState.update { it.copy(prefs = newPrefs) }
            reloadData()
            true
        } catch (e: Exception) {
            _uiState.update {
                it.copy(alertDialog = AlertMessage(t("alert.invalid_time"), e.message ?: ""))
            }
            false
        }
    }

    fun clearAllAdjustments() {
        val newPrefs = _uiState.value.prefs.copy(cortes = emptyList())
        config.save(newPrefs)
        _uiState.update { it.copy(prefs = newPrefs) }
        reloadData()
    }

    fun savePreferences(newPrefs: SururuPrefs) {
        val old = _uiState.value.prefs
        val normalizedIcon = AppIconManager.normalize(newPrefs.icone)
        val effectivePrefs = if (normalizedIcon == newPrefs.icone) newPrefs else newPrefs.copy(icone = normalizedIcon)
        val langChanged = old.idioma != effectivePrefs.idioma
        val iconChanged = AppIconManager.normalize(old.icone) != normalizedIcon
        val analysisChanged = old.peso != effectivePrefs.peso ||
            old.altura != effectivePrefs.altura ||
            old.fuso != effectivePrefs.fuso ||
            old.pausa != effectivePrefs.pausa ||
            old.minDist != effectivePrefs.minDist
        config.save(effectivePrefs)
        if (langChanged) {
            i18n.setLanguage(effectivePrefs.idioma)
        }
        val iconApplied = if (iconChanged) {
            runCatching { AppIconManager.apply(getApplication(), normalizedIcon) }.getOrDefault(false)
        } else false
        val avail = i18n.available()
        val det = i18n.detect()
        _uiState.update { st ->
            st.copy(
                prefs = effectivePrefs,
                langVersion = if (langChanged) st.langVersion + 1 else st.langVersion,
                isRtl = i18n.isRtl,
                availableLanguages = avail.entries.map { e -> e.key to e.value },
                detectedLanguageName = avail[det] ?: det,
                toastMessage = if (iconApplied) i18n.t("prefs.icon_changed") else st.toastMessage
            )
        }
        if (langChanged || analysisChanged) {
            reloadData(showLoadingToast = analysisChanged)
        }
    }

    fun clearShareIntent() {
        _uiState.update { it.copy(shareIntent = null) }
    }

    fun clearHealthConnectPermissionRequest() {
        _uiState.update { it.copy(requestHealthConnectPermissions = false) }
    }

    // --- BLE Pod Visual Scanner ---

    private var scanJob: Job? = null

    fun openPodScanner() {
        _uiState.update {
            it.copy(
                showPodScannerDialog = true,
                scannedPods = emptyList(),
                scanError = null
            )
        }
        restartPodScan(_uiState.value.scanIncludeAll)
    }

    fun closePodScanner() {
        scanJob?.cancel()
        scanJob = null
        _uiState.update { it.copy(showPodScannerDialog = false, isScanningPods = false) }
    }

    fun restartPodScan(includeAll: Boolean) {
        scanJob?.cancel()
        _uiState.update {
            it.copy(
                scanIncludeAll = includeAll,
                scannedPods = emptyList(),
                isScanningPods = true,
                scanError = null
            )
        }
        scanJob = viewModelScope.launch {
            try {
                ble.scanPods(durationMs = 8_000L, includeAllDevices = includeAll) { list ->
                    _uiState.update { it.copy(scannedPods = list) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(scanError = e.message ?: e::class.java.simpleName) }
            } finally {
                _uiState.update { it.copy(isScanningPods = false) }
            }
        }
    }

    fun selectScannedPod(pod: ScannedPod) {
        val updated = _uiState.value.prefs.copy(address = pod.address)
        config.save(updated)
        _uiState.update { it.copy(prefs = updated) }
        closePodScanner()
        showToast(t("pod.selected_toast", mapOf("name" to pod.name, "addr" to pod.address)))
    }

    // --- Shoe Mileage & Cushioning Wear Tracker ---

    fun resolvedShoeFor(a: ActivityData): ShoeItem? {
        val prefs = _uiState.value.prefs
        val explicitId = prefs.activityShoes[a.nome]
        if (explicitId != null) {
            return prefs.shoes.firstOrNull { it.id == explicitId }
        }
        if (prefs.defaultShoeId.isNotBlank()) {
            return prefs.shoes.firstOrNull { it.id == prefs.defaultShoeId && !it.retired }
        }
        return null
    }

    fun saveShoe(shoe: ShoeItem, makeDefault: Boolean) {
        val prefs = _uiState.value.prefs
        val existingIdx = prefs.shoes.indexOfFirst { it.id == shoe.id }
        val nextList = if (existingIdx >= 0) {
            prefs.shoes.toMutableList().also { it[existingIdx] = shoe }
        } else {
            prefs.shoes + shoe
        }
        val nextDefault = when {
            makeDefault -> shoe.id
            prefs.defaultShoeId == shoe.id && shoe.retired -> ""
            prefs.defaultShoeId.isBlank() && !shoe.retired -> shoe.id
            else -> prefs.defaultShoeId
        }
        val updated = prefs.copy(shoes = nextList, defaultShoeId = nextDefault)
        config.save(updated)
        _uiState.update { it.copy(prefs = updated) }
    }

    fun toggleRetireShoe(shoeId: String) {
        val prefs = _uiState.value.prefs
        val nextList = prefs.shoes.map { if (it.id == shoeId) it.copy(retired = !it.retired) else it }
        val updated = prefs.copy(shoes = nextList)
        config.save(updated)
        _uiState.update { it.copy(prefs = updated) }
    }

    fun setDefaultShoe(shoeId: String) {
        val prefs = _uiState.value.prefs
        val updated = prefs.copy(defaultShoeId = shoeId)
        config.save(updated)
        _uiState.update { it.copy(prefs = updated) }
    }

    fun deleteShoe(shoeId: String) {
        val prefs = _uiState.value.prefs
        val nextList = prefs.shoes.filterNot { it.id == shoeId }
        val nextMap = prefs.activityShoes.filterValues { it != shoeId }
        val nextDefault = if (prefs.defaultShoeId == shoeId) "" else prefs.defaultShoeId
        val updated = prefs.copy(shoes = nextList, activityShoes = nextMap, defaultShoeId = nextDefault)
        config.save(updated)
        _uiState.update { it.copy(prefs = updated) }
    }

    fun assignShoeToActivity(activityName: String, shoeId: String?) {
        val prefs = _uiState.value.prefs
        val nextMap = prefs.activityShoes.toMutableMap()
        if (shoeId == null) nextMap.remove(activityName) else nextMap[activityName] = shoeId
        val updated = prefs.copy(activityShoes = nextMap)
        config.save(updated)
        _uiState.update { it.copy(prefs = updated) }
    }

    fun cancelTask() {
        val wasLive = _uiState.value.liveRunning
        activeTaskJob?.cancel()
        activeTaskJob = null
        LiveMonitorService.stop(getApplication())
        _uiState.update {
            it.copy(
                busyTitle = null,
                busyDetail = null,
                liveRunning = false,
                liveRecordCount = 0,
                liveRecordDistM = 0.0,
                liveRecordElapsedSec = 0L
            )
        }
        if (wasLive) {
            finalizeLiveRecording()
        }
    }

    private fun runBusyTask(titleKey: String, block: suspend () -> Unit) {
        if (_uiState.value.isBusy) {
            showToast(t("toast.task_running"))
            return
        }
        val title = t(titleKey)
        activeTaskJob = viewModelScope.launch {
            _uiState.update { it.copy(busyTitle = title, busyDetail = title) }
            try {
                block()
            } catch (_: CancellationException) {
                // canceled by user
            } catch (e: Exception) {
                val msg = e.message ?: e::class.java.simpleName
                appendLog(t("backend.error_prefix") + msg)
                showToast(t("toast.finished_warning", mapOf("error" to msg)))
            } finally {
                _uiState.update { it.copy(busyTitle = null, busyDetail = null, liveRunning = false) }
                activeTaskJob = null
            }
        }
    }

    fun syncSessions(setClock: Boolean = false) {
        val prefs = _uiState.value.prefs
        runBusyTask("task.downloading") {
            ble.syncSessions(
                address = prefs.address.ifBlank { null },
                stateFile = config.stateFile,
                outCsvFile = config.outCsvFile,
                outBinFile = config.outBinFile,
                conflictsCsvFile = config.conflictsCsvFile,
                setClock = setClock,
                onlyClock = false,
                signalLed = true,
                minBatt = prefs.bateriaMinima,
                tl = { k, a -> i18n.t(k, a) },
                log = { line -> appendLog(line) }
            )
            showToast(t("toast.download_done"))
            reloadData(showLoadingToast = false)
        }
    }

    fun setClockOnly() {
        val prefs = _uiState.value.prefs
        runBusyTask("task.setting_clock") {
            ble.syncSessions(
                address = prefs.address.ifBlank { null },
                stateFile = config.stateFile,
                outCsvFile = config.outCsvFile,
                outBinFile = config.outBinFile,
                conflictsCsvFile = config.conflictsCsvFile,
                setClock = true,
                onlyClock = true,
                signalLed = true,
                minBatt = prefs.bateriaMinima,
                tl = { k, a -> i18n.t(k, a) },
                log = { line -> appendLog(line) }
            )
            showToast(t("toast.clock_set"))
            reloadData(showLoadingToast = false)
        }
    }

    fun readPodInfo() {
        val prefs = _uiState.value.prefs
        runBusyTask("task.reading_pod") {
            val info = ble.readInfo(
                address = prefs.address.ifBlank { null },
                tl = { k, a -> i18n.t(k, a) },
                log = { line -> appendLog(line) }
            )
            _uiState.update {
                it.copy(
                    battery = info.battery,
                    batteryLowWarn = true,
                    firmwareVersion = info.version,
                    podClockUtcSec = info.clockUtcSec,
                    clockRead = true
                )
            }
            showToast(t("toast.battery", mapOf("battery" to (info.battery ?: "?"))))
        }
    }

    fun checkPodStatus() {
        val prefs = _uiState.value.prefs
        runBusyTask("task.verifying_pod") {
            val res = ble.checkStatus(
                address = prefs.address.ifBlank { null },
                stateFile = config.stateFile,
                minBatt = prefs.bateriaMinima,
                ledSeconds = prefs.ledSegundos.toDouble(),
                showLed = true,
                tl = { k, a -> i18n.t(k, a) },
                log = { line -> appendLog(line) }
            )
            _uiState.update {
                it.copy(
                    battery = res.battery ?: it.battery,
                    batteryLowWarn = false
                )
            }
            val key = when (res.ledKey) {
                "ok" -> "toast.led_ok"
                "bateria" -> "toast.led_battery"
                "pendente" -> "toast.led_pending"
                else -> "toast.led_both"
            }
            showToast(t(key))
        }
    }

    fun testLeds(green: Boolean, red: Boolean) {
        val prefs = _uiState.value.prefs
        runBusyTask("task.leds") {
            ble.testLeds(
                address = prefs.address.ifBlank { null },
                green = green,
                red = red,
                seconds = 3.0,
                tl = { k, a -> i18n.t(k, a) },
                log = { line -> appendLog(line) }
            )
            showToast(t("toast.leds_off"))
        }
    }

    fun setLiveRecordEnabled(enabled: Boolean) {
        if (enabled && _uiState.value.liveRunning) {
            synchronized(liveRecLock) {
                if (liveRecordStartMs == 0L) {
                    liveRecordStartMs = System.currentTimeMillis()
                }
            }
        }
        _uiState.update { it.copy(liveRecordEnabled = enabled) }
    }

    fun discardPendingLiveRecording() {
        _uiState.update { it.copy(pendingLiveSaveActivity = null) }
    }

    fun exportRecordedLiveTcx(uri: Uri) {
        val a = _uiState.value.pendingLiveSaveActivity ?: return
        runBusyTask("task.writing_tcx") {
            val content = withContext(Dispatchers.IO) { MilestoneExporters.buildTcx(a) }
            writeTextToUri(uri, content)
            _uiState.update { it.copy(pendingLiveSaveActivity = null) }
            showToast(t("toast.tcx_saved"))
        }
    }

    fun exportRecordedLiveFit(uri: Uri) {
        val a = _uiState.value.pendingLiveSaveActivity ?: return
        runBusyTask("task.writing_fit") {
            val bytes = withContext(Dispatchers.IO) { MilestoneFit.buildFit(a) }
            writeBytesToUri(uri, bytes)
            _uiState.update { it.copy(pendingLiveSaveActivity = null) }
            showToast(t("toast.fit_saved"))
        }
    }

    private fun finalizeLiveRecording() {
        val snapshot: List<LiveRecordedPoint>
        val hadRecordingRequested = _uiState.value.liveRecordEnabled
        synchronized(liveRecLock) {
            snapshot = liveRecordedPoints.toList()
            liveRecordedPoints.clear()
            liveRecordStartMs = 0L
            liveRecDistAccumM = 0.0
            liveRecLastPodDistM = null
            liveRecLastPointMs = 0L
        }
        if (snapshot.isEmpty()) {
            if (hadRecordingRequested) {
                showToast(t("live.record_empty"))
            }
            return
        }
        val prefs = _uiState.value.prefs
        val built = LiveStreamRecorder.buildActivityData(
            points = snapshot,
            fusoHours = prefs.fuso,
            pesoKg = prefs.peso,
            alturaCm = prefs.altura
        )
        if (built != null) {
            _uiState.update { it.copy(pendingLiveSaveActivity = built) }
        }
    }

    fun toggleLiveMonitor() {
        if (_uiState.value.liveRunning) {
            cancelTask()
            return
        }
        val prefs = _uiState.value.prefs
        liveSeqCounter = 0
        synchronized(liveRecLock) {
            liveRecordedPoints.clear()
            liveRecordStartMs = if (_uiState.value.liveRecordEnabled) System.currentTimeMillis() else 0L
            liveRecDistAccumM = 0.0
            liveRecLastPodDistM = null
            liveRecLastPointMs = 0L
        }
        _uiState.update {
            it.copy(
                liveRunning = true,
                liveCadence = null,
                livePaceMinKm = null,
                liveStanceMs = null,
                liveFoot = null,
                liveImpact = null,
                liveLeg = null,
                liveHistory = emptyList(),
                liveRecordCount = 0,
                liveRecordDistM = 0.0,
                liveRecordElapsedSec = 0L,
                pendingLiveSaveActivity = null
            )
        }
        val app = getApplication<Application>()
        LiveMonitorService.startOrUpdate(
            context = app,
            title = "Sururu · ${t("live.title")}",
            body = t("pod.searching"),
            stopLabel = t("live.stop")
        )
        runBusyTask("task.live") {
            try {
                ble.runLiveMonitor(
                    address = prefs.address.ifBlank { null },
                    onStep = { step ->
                        liveSeqCounter++
                        val stNow = _uiState.value
                        var recCount = stNow.liveRecordCount
                        var recDist = stNow.liveRecordDistM
                        var recElapsed = stNow.liveRecordElapsedSec
                        if (stNow.liveRecordEnabled) {
                            val nowMs = System.currentTimeMillis()
                            synchronized(liveRecLock) {
                                if (liveRecordStartMs == 0L) {
                                    liveRecordStartMs = nowMs
                                }
                                val isFirst = liveRecordedPoints.isEmpty()
                                val dtSec = if (isFirst) 1.0 else ((nowMs - liveRecLastPointMs).coerceIn(100L, 10_000L) / 1000.0)
                                val podDist = step.distanceM
                                val lastPod = liveRecLastPodDistM
                                val podDelta = if (podDist != null && lastPod != null && podDist >= lastPod) podDist - lastPod else null
                                val deltaM = when {
                                    podDelta != null && podDelta > 0.0 && podDelta <= MilestoneAnalyzer.MAX_SPEED_MS * dtSec * 2.0 -> podDelta
                                    step.speedMs > 0.0 -> step.speedMs.coerceAtMost(MilestoneAnalyzer.MAX_SPEED_MS) * dtSec
                                    else -> 0.0
                                }
                                liveRecDistAccumM += deltaM
                                if (podDist != null) liveRecLastPodDistM = podDist
                                liveRecLastPointMs = nowMs
                                liveRecordedPoints.add(
                                    LiveRecordedPoint(
                                        timestampMs = nowMs,
                                        cadence = step.cadence,
                                        speedMs = step.speedMs,
                                        podDistanceM = step.distanceM,
                                        stanceMs = stNow.liveStanceMs,
                                        footStrike = stNow.liveFoot,
                                        rateOfImpact = stNow.liveImpact,
                                        legAngle = stNow.liveLeg
                                    )
                                )
                                recCount = liveRecordedPoints.size
                                recDist = liveRecDistAccumM
                                recElapsed = ((nowMs - liveRecordStartMs) / 1000L).coerceAtLeast(0L)
                            }
                        }
                        _uiState.update { st ->
                            val sample = LiveTelemetrySample(
                                seq = liveSeqCounter,
                                cadence = step.cadence,
                                paceMinKm = step.paceMinKm,
                                stanceMs = st.liveStanceMs
                            )
                            st.copy(
                                liveCadence = step.cadence,
                                livePaceMinKm = step.paceMinKm,
                                liveHistory = (st.liveHistory + sample).takeLast(60),
                                liveRecordCount = if (st.liveRecordEnabled) recCount else st.liveRecordCount,
                                liveRecordDistM = if (st.liveRecordEnabled) recDist else st.liveRecordDistM,
                                liveRecordElapsedSec = if (st.liveRecordEnabled) recElapsed else st.liveRecordElapsedSec
                            )
                        }
                        if (liveSeqCounter % 3 == 0) {
                            val paceTxt = step.paceMinKm?.let { MilestoneAnalyzer.fmtPace(it * 60.0) } ?: "—"
                            val recPrefix = if (_uiState.value.liveRecordEnabled) "REC · " else ""
                            LiveMonitorService.startOrUpdate(
                                context = app,
                                title = "Sururu · ${t("live.title")}",
                                body = "$recPrefix${step.cadence ?: "—"} ${t("unit.spm")} · $paceTxt /km",
                                stopLabel = t("live.stop")
                            )
                        }
                    },
                    onExt = { ext ->
                        _uiState.update { st ->
                            st.copy(
                                liveStanceMs = ext.stanceMs,
                                liveFoot = ext.footStrike,
                                liveImpact = ext.rateOfImpact,
                                liveLeg = ext.legAngle
                            )
                        }
                    },
                    tl = { k, a -> i18n.t(k, a) },
                    log = { line -> appendLog(line) }
                )
            } finally {
                LiveMonitorService.stop(app)
                finalizeLiveRecording()
            }
        }
    }

    fun exportTcx(uri: Uri) {
        val a = _uiState.value.selectedActivity ?: run {
            showToast(t("toast.select_activity"))
            return
        }
        runBusyTask("task.writing_tcx") {
            val content = withContext(Dispatchers.IO) { MilestoneExporters.buildTcx(a) }
            writeTextToUri(uri, content)
            showToast(t("toast.tcx_saved"))
        }
    }

    fun exportFit(uri: Uri) {
        val a = _uiState.value.selectedActivity ?: run {
            showToast(t("toast.select_activity"))
            return
        }
        runBusyTask("task.writing_fit") {
            val bytes = withContext(Dispatchers.IO) { MilestoneFit.buildFit(a) }
            writeBytesToUri(uri, bytes)
            showToast(t("toast.fit_saved"))
        }
    }

    fun exportActivityPng(uri: Uri) {
        val a = _uiState.value.selectedActivity ?: run {
            showToast(t("toast.select_activity"))
            return
        }
        runBusyTask("task.drawing_image") {
            val bmp = withContext(Dispatchers.Default) {
                ActivityReportRenderer.renderPngBitmap(
                    a = a,
                    tl = { k, args -> i18n.t(k, args) },
                    fmtNum = { x, nd -> i18n.fmtNum(x, nd) },
                    fmtInt = { x -> i18n.fmtInt(x) },
                    fmtDatetime = { sec -> i18n.fmtDatetime(sec) }
                )
            }
            writeBitmapToUri(uri, bmp)
            bmp.recycle()
            showToast(t("toast.image_saved"))
        }
    }

    fun exportChartPng(uri: Uri, dark: Boolean) {
        val st = _uiState.value
        val tab = st.activeTab
        if (tab == SururuTab.POD) {
            showToast(t("toast.no_chart"))
            return
        }
        viewModelScope.launch {
            try {
                val bmp = withContext(Dispatchers.Default) {
                    when (tab) {
                        SururuTab.ACTIVITY -> {
                            val a = st.selectedActivity ?: return@withContext null
                            if (st.chartMode == ChartMode.SCATTER) {
                                ChartBitmapRenderer.renderScatterChart(
                                    a = a,
                                    xKey = st.scatterX,
                                    yKey = st.scatterY,
                                    cKey = st.scatterColor,
                                    i18n = i18n,
                                    dark = dark
                                )
                            } else {
                                val bundle = ChartCatalog.buildActivitySeries(a, i18n)
                                val x = if (st.xAxisMode == XAxisMode.TIME) bundle.timeMin else bundle.distKm
                                val xLab = i18n.t(if (st.xAxisMode == XAxisMode.TIME) "chart.x_time" else "chart.x_distance")
                                val series = ChartCatalog.SERIES_KEYS.filter { it in st.selectedSeries }
                                    .mapNotNull { bundle.series[it] }
                                val band = if (st.showBand) bundle.series["foot"]?.y else null
                                ChartBitmapRenderer.renderOverlayChart(
                                    x = x,
                                    series = series,
                                    xLabel = xLab,
                                    normalizeRequested = st.normalize,
                                    smoothWindow = st.smoothWindow,
                                    band = band,
                                    i18n = i18n,
                                    dark = dark
                                )
                            }
                        }
                        SururuTab.SPLITS -> {
                            val a = st.selectedActivity ?: return@withContext null
                            ChartBitmapRenderer.renderSplitsChart(a, i18n, dark)
                        }
                        SururuTab.HISTORY -> {
                            val ds = st.dataset ?: return@withContext null
                            val acts = ds.acts.filter {
                                st.historyFilter == 2 || (st.historyFilter == 0) == (it.tipo == "corrida")
                            }
                            val (x, seriesMap) = ChartCatalog.buildHistorySeries(acts, st.prefs, i18n)
                            val series = ChartCatalog.HISTORY_KEYS.filter { it in st.historySeries }
                                .mapNotNull { seriesMap[it] }
                            val step = maxOf(1, acts.size / 10)
                            val idxs = (acts.indices step step).toList()
                            val lbls = idxs.map { i18n.fmtDateShort(acts[it].inicioLocalSec) }
                            ChartBitmapRenderer.renderOverlayChart(
                                x = x,
                                series = series,
                                xLabel = "",
                                normalizeRequested = st.historyNormalize,
                                smoothWindow = st.historySmooth,
                                band = null,
                                xTickLabels = idxs to lbls,
                                i18n = i18n,
                                dark = dark
                            )
                        }
                        SururuTab.POD -> null
                    }
                }
                if (bmp == null) {
                    showToast(t("toast.no_chart"))
                    return@launch
                }
                writeBitmapToUri(uri, bmp)
                bmp.recycle()
                val name = queryDisplayName(getApplication(), uri) ?: "grafico.png"
                showToast(t("toast.chart_saved", mapOf("file" to name)))
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(alertDialog = AlertMessage(t("alert.chart_save_failed"), e.message ?: ""))
                }
            }
        }
    }

    fun exportPdfReport(uri: Uri) {
        val a = _uiState.value.selectedActivity ?: run {
            showToast(t("toast.select_activity"))
            return
        }
        val st = _uiState.value
        runBusyTask("task.writing_pdf") {
            val bytes = withContext(Dispatchers.Default) {
                val bos = java.io.ByteArrayOutputStream()
                ActivityPdfExporter.writePdf(
                    output = bos,
                    activity = a,
                    allActivities = st.dataset?.acts.orEmpty(),
                    prefs = st.prefs,
                    shoe = resolvedShoeFor(a),
                    languageCode = i18n.currentCode,
                    tl = { k, args -> i18n.t(k, args) },
                    fmtNum = { x, nd -> i18n.fmtNum(x, nd) },
                    fmtInt = { x -> i18n.fmtInt(x) },
                    fmtDatetime = { sec -> i18n.fmtDatetime(sec) }
                )
                bos.toByteArray()
            }
            writeBytesToUri(uri, bytes)
            showToast(t("toast.pdf_saved"))
        }
    }

    // --- Direct Android Share Sheet (via FileProvider) ---

    private fun shareCacheFile(fileName: String, mime: String, bytes: ByteArray) {
        val app = getApplication<Application>()
        val shareDir = File(app.cacheDir, "shares").apply { mkdirs() }
        val file = File(shareDir, fileName)
        file.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, t("share.chooser_title"))
        _uiState.update { it.copy(shareIntent = chooser) }
    }

    fun shareActivityFit() {
        val a = _uiState.value.selectedActivity ?: run {
            showToast(t("toast.select_activity"))
            return
        }
        runBusyTask("task.writing_fit") {
            val bytes = withContext(Dispatchers.IO) { MilestoneFit.buildFit(a) }
            shareCacheFile("${a.nome}.fit", "application/octet-stream", bytes)
        }
    }

    fun shareActivityTcx() {
        val a = _uiState.value.selectedActivity ?: run {
            showToast(t("toast.select_activity"))
            return
        }
        runBusyTask("task.writing_tcx") {
            val bytes = withContext(Dispatchers.IO) { MilestoneExporters.buildTcx(a).toByteArray(Charsets.UTF_8) }
            shareCacheFile("${a.nome}.tcx", "application/xml", bytes)
        }
    }

    fun shareActivityPng() {
        val a = _uiState.value.selectedActivity ?: run {
            showToast(t("toast.select_activity"))
            return
        }
        runBusyTask("task.drawing_image") {
            val bytes = withContext(Dispatchers.Default) {
                val bmp = ActivityReportRenderer.renderPngBitmap(
                    a = a,
                    tl = { k, args -> i18n.t(k, args) },
                    fmtNum = { x, nd -> i18n.fmtNum(x, nd) },
                    fmtInt = { x -> i18n.fmtInt(x) },
                    fmtDatetime = { sec -> i18n.fmtDatetime(sec) }
                )
                val bos = java.io.ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
                bmp.recycle()
                bos.toByteArray()
            }
            shareCacheFile("${a.nome}.png", "image/png", bytes)
        }
    }

    fun sharePdfReport() {
        val a = _uiState.value.selectedActivity ?: run {
            showToast(t("toast.select_activity"))
            return
        }
        val st = _uiState.value
        runBusyTask("task.writing_pdf") {
            val bytes = withContext(Dispatchers.Default) {
                val bos = java.io.ByteArrayOutputStream()
                ActivityPdfExporter.writePdf(
                    output = bos,
                    activity = a,
                    allActivities = st.dataset?.acts.orEmpty(),
                    prefs = st.prefs,
                    shoe = resolvedShoeFor(a),
                    languageCode = i18n.currentCode,
                    tl = { k, args -> i18n.t(k, args) },
                    fmtNum = { x, nd -> i18n.fmtNum(x, nd) },
                    fmtInt = { x -> i18n.fmtInt(x) },
                    fmtDatetime = { sec -> i18n.fmtDatetime(sec) }
                )
                bos.toByteArray()
            }
            shareCacheFile("${a.nome}.pdf", "application/pdf", bytes)
        }
    }

    // --- Health Connect Integration ---

    fun syncSelectedToHealthConnect() {
        val a = _uiState.value.selectedActivity ?: run {
            showToast(t("toast.select_activity"))
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            showToast(t("hc.unavailable"))
            return
        }
        val app = getApplication<Application>()
        viewModelScope.launch {
            when (HealthConnectSync.availability(app)) {
                HealthConnectAvailability.UNAVAILABLE -> {
                    showToast(t("hc.unavailable"))
                    return@launch
                }
                HealthConnectAvailability.UPDATE_REQUIRED -> {
                    showToast(t("hc.update_required"))
                    return@launch
                }
                HealthConnectAvailability.AVAILABLE -> Unit
            }
            val granted = HealthConnectSync.hasAllPermissions(app)
            if (!granted) {
                _uiState.update { it.copy(requestHealthConnectPermissions = true) }
                return@launch
            }
            performHealthConnectWrite(a)
        }
    }

    fun onHealthConnectPermissionsResult(granted: Set<String>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val a = _uiState.value.selectedActivity ?: return
        if (granted.containsAll(HealthConnectSync.REQUIRED_PERMISSIONS)) {
            viewModelScope.launch { performHealthConnectWrite(a) }
        } else {
            showToast(t("hc.permission_denied"))
        }
    }

    private suspend fun performHealthConnectWrite(a: ActivityData) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val app = getApplication<Application>()
        try {
            val title = "${i18n.kindLabel(a.tipo, title = true)} · ${i18n.fmtNum(a.distanciaM / 1000.0, 2)} km"
            val notes = buildString {
                append("Sururu Milestone Pod")
                a.cadCorrida?.let { append(" · ${i18n.fmtNum(it, 0)} ${t("unit.spm")}") }
                a.derivadas.kvert?.let { append(" · Kvert ${i18n.fmtNum(it, 1)} kN/m") }
            }
            withContext(Dispatchers.IO) {
                HealthConnectSync.exportActivity(app, a, title, notes)
            }
            showToast(t("hc.synced_ok"))
        } catch (e: Exception) {
            _uiState.update {
                it.copy(alertDialog = AlertMessage(t("hc.sync_failed"), e.message ?: e::class.java.simpleName))
            }
        }
    }

    fun exportAllToTree(treeUri: Uri) {
        val st = _uiState.value
        val ds = st.dataset
        if (ds == null || ds.acts.isEmpty()) {
            showToast(t("toast.nothing_to_export"))
            return
        }
        runBusyTask("task.exporting") {
            val cr = getApplication<Application>().contentResolver
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)

            withContext(Dispatchers.IO) {
                fun writeDoc(parentUri: Uri, mime: String, name: String, bytes: ByteArray) {
                    val created = DocumentsContract.createDocument(cr, parentUri, mime, name)
                        ?: error("Cannot create $name")
                    cr.openOutputStream(created, "w")?.use { it.write(bytes) }
                        ?: error("Cannot open stream for $name")
                }

                writeDoc(
                    rootDocUri, "text/csv", "resumo_atividades.csv",
                    MilestoneExporters.buildSummaryCsv(ds.acts).toByteArray(Charsets.UTF_8)
                )
                writeDoc(
                    rootDocUri, "text/csv", "minutos.csv",
                    MilestoneExporters.buildMinutesCsv(ds.recs, ds.acts, st.prefs.fuso).toByteArray(Charsets.UTF_8)
                )
                writeDoc(
                    rootDocUri, "text/csv", "ajustes_modelo.csv",
                    MilestoneExporters.buildAdjustTemplate(ds.acts, st.prefs.fuso).toByteArray(Charsets.UTF_8)
                )
                val summary = MilestoneAnalyzer.summaryText(
                    acts = ds.acts,
                    shortActs = ds.shortActs,
                    recs = ds.recs,
                    minDistM = st.prefs.minDist,
                    tl = { k, a -> i18n.t(k, a) },
                    fmtNum = { x, nd -> i18n.fmtNum(x, nd) }
                )
                writeDoc(rootDocUri, "text/plain", "resumo.txt", summary.toByteArray(Charsets.UTF_8))

                val actsDirUri = DocumentsContract.createDocument(
                    cr, rootDocUri, DocumentsContract.Document.MIME_TYPE_DIR, "atividades"
                ) ?: error("Cannot create atividades folder")

                for (a in ds.acts) {
                    writeDoc(
                        actsDirUri, "application/vnd.garmin.tcx+xml", "${a.nome}.tcx",
                        MilestoneExporters.buildTcx(a).toByteArray(Charsets.UTF_8)
                    )
                    writeDoc(
                        actsDirUri, "application/octet-stream", "${a.nome}.fit",
                        MilestoneFit.buildFit(a)
                    )
                    val bmp = ActivityReportRenderer.renderPngBitmap(
                        a = a,
                        tl = { k, args -> i18n.t(k, args) },
                        fmtNum = { x, nd -> i18n.fmtNum(x, nd) },
                        fmtInt = { x -> i18n.fmtInt(x) },
                        fmtDatetime = { sec -> i18n.fmtDatetime(sec) }
                    )
                    val bos = java.io.ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
                    bmp.recycle()
                    writeDoc(actsDirUri, "image/png", "${a.nome}.png", bos.toByteArray())
                }
            }
            val folderName = queryDisplayName(getApplication(), rootDocUri) ?: "export"
            showToast(t("toast.exported", mapOf("folder" to folderName)))
        }
    }

    private suspend fun writeTextToUri(uri: Uri, text: String) {
        writeBytesToUri(uri, text.toByteArray(Charsets.UTF_8))
    }

    private suspend fun writeBytesToUri(uri: Uri, bytes: ByteArray) {
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri, "w")?.use {
                it.write(bytes)
            } ?: error("Failed to open output stream")
        }
    }

    private suspend fun writeBitmapToUri(uri: Uri, bmp: Bitmap) {
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri, "w")?.use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            } ?: error("Failed to open image stream")
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }
}
