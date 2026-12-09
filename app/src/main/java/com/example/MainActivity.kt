package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.health.HealthConnectSync
import com.example.ui.SururuTab
import com.example.ui.SururuViewModel
import com.example.ui.screens.AboutDialog
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.ActivitySidebarPane
import com.example.ui.screens.AdjustActivityDialog
import com.example.ui.screens.AssignShoeDialog
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.PodScannerDialog
import com.example.ui.screens.PodScreen
import com.example.ui.screens.PreferencesDialog
import com.example.ui.screens.RunComparisonDialog
import com.example.ui.screens.ShoesDialog
import com.example.ui.screens.SplitsScreen
import com.example.ui.theme.SururuTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SururuApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SururuApp(vm: SururuViewModel = viewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val i18n = vm.i18n

    val requiredBlePermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    var pendingBleAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val blePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val action = pendingBleAction
        pendingBleAction = null
        if (grants.values.all { it }) {
            action?.invoke()
        } else {
            vm.showToast(i18n.t("err.pod_not_found"))
        }
    }

    fun runWithBlePermission(action: () -> Unit) {
        val allGranted = requiredBlePermissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) {
            action()
        } else {
            pendingBleAction = action
            blePermLauncher.launch(requiredBlePermissions)
        }
    }

    // Document launchers
    val openDataLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importFromUri(uri)
    }

    val isDark = when (state.prefs.tema) {
        "claro" -> false
        "escuro" -> true
        else -> isSystemInDarkTheme()
    }

    val saveChartLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        if (uri != null) vm.exportChartPng(uri, dark = isDark)
    }

    val exportTcxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/xml")
    ) { uri ->
        if (uri != null) vm.exportTcx(uri)
    }

    val exportFitLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) vm.exportFit(uri)
    }

    val exportPngLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        if (uri != null) vm.exportActivityPng(uri)
    }

    val exportPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) vm.exportPdfReport(uri)
    }

    val exportAllLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) vm.exportAllToTree(uri)
    }

    var pendingLiveAfterNotif by remember { mutableStateOf(false) }
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        if (pendingLiveAfterNotif) {
            pendingLiveAfterNotif = false
            vm.toggleLiveMonitor()
        }
    }

    fun startLiveWithPermissions() {
        runWithBlePermission {
            if (!state.liveRunning &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingLiveAfterNotif = true
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                vm.toggleLiveMonitor()
            }
        }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        HealthConnectPermissionEffect(
            trigger = state.requestHealthConnectPermissions,
            onHandled = vm::clearHealthConnectPermissionRequest,
            onResult = vm::onHealthConnectPermissionsResult
        )
    }

    LaunchedEffect(state.shareIntent) {
        val intent = state.shareIntent ?: return@LaunchedEffect
        vm.clearShareIntent()
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            vm.showToast(e.message ?: e::class.java.simpleName)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearToast()
    }

    var menuExpanded by remember { mutableStateOf(false) }
    var showActivitySheet by remember { mutableStateOf(false) }
    var showDesktopSidebar by remember { mutableStateOf(true) }
    var showPrefsDialog by remember { mutableStateOf(false) }
    var showAdjustDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showShoesDialog by remember { mutableStateOf(false) }
    var showAssignShoeDialog by remember { mutableStateOf(false) }
    var showCompareDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = state.activeTab != SururuTab.ACTIVITY) {
        vm.selectTab(SururuTab.ACTIVITY)
    }

    val layoutDir = if (state.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
        SururuTheme(
            themeMode = state.prefs.tema,
            dynamicColor = state.prefs.coresDinamicas
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val showNavRail = maxWidth >= 600.dp
                val showMasterDetail = maxWidth >= 840.dp

                val tabs = remember(state.langVersion) {
                    listOf(
                        Triple(SururuTab.ACTIVITY, i18n.t("page.activity"), Icons.Rounded.DirectionsRun),
                        Triple(SururuTab.SPLITS, i18n.t("page.splits"), Icons.Rounded.FormatListBulleted),
                        Triple(SururuTab.HISTORY, i18n.t("page.history"), Icons.Rounded.CalendarMonth),
                        Triple(SururuTab.POD, i18n.t("page.pod"), Icons.Rounded.Bluetooth)
                    )
                }

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            navigationIcon = {
                                val acts = state.dataset?.acts.orEmpty()
                                if (acts.isNotEmpty() && (state.activeTab == SururuTab.ACTIVITY || state.activeTab == SururuTab.SPLITS)) {
                                    IconButton(
                                        onClick = {
                                            if (showMasterDetail) showDesktopSidebar = !showDesktopSidebar
                                            else showActivitySheet = true
                                        },
                                        modifier = Modifier.testTag("sidebar_toggle_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Menu,
                                            contentDescription = i18n.t("header.sidebar_tip")
                                        )
                                    }
                                }
                            },
                            title = {
                                Text(
                                    text = "Sururu",
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            actions = {
                                FilledTonalButton(
                                    onClick = { runWithBlePermission { vm.syncSessions(setClock = false) } },
                                    enabled = !state.isBusy,
                                    modifier = Modifier
                                        .padding(end = 4.dp)
                                        .testTag("top_sync_button")
                                ) {
                                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(i18n.t("header.sync"), maxLines = 1)
                                }

                                Box {
                                    IconButton(
                                        onClick = { menuExpanded = true },
                                        modifier = Modifier.testTag("top_overflow_menu_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = i18n.t("header.menu_tip")
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.open")) },
                                            onClick = {
                                                menuExpanded = false
                                                openDataLauncher.launch(arrayOf("*/*"))
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.use_default")) },
                                            onClick = {
                                                menuExpanded = false
                                                vm.useDefaultSource()
                                            }
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.adjust")) },
                                            onClick = {
                                                menuExpanded = false
                                                if (state.selectedActivity == null) {
                                                    vm.showToast(i18n.t("toast.select_activity"))
                                                } else {
                                                    showAdjustDialog = true
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.save_chart")) },
                                            onClick = {
                                                menuExpanded = false
                                                if (state.activeTab == SururuTab.POD) {
                                                    vm.showToast(i18n.t("toast.no_chart"))
                                                } else {
                                                    saveChartLauncher.launch(i18n.t("dialog.chart_filename"))
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.export_tcx")) },
                                            onClick = {
                                                menuExpanded = false
                                                val sel = state.selectedActivity
                                                if (sel == null) vm.showToast(i18n.t("toast.select_activity"))
                                                else exportTcxLauncher.launch("${sel.nome}.tcx")
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.export_fit")) },
                                            onClick = {
                                                menuExpanded = false
                                                val sel = state.selectedActivity
                                                if (sel == null) vm.showToast(i18n.t("toast.select_activity"))
                                                else exportFitLauncher.launch("${sel.nome}.fit")
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.export_png")) },
                                            onClick = {
                                                menuExpanded = false
                                                val sel = state.selectedActivity
                                                if (sel == null) vm.showToast(i18n.t("toast.select_activity"))
                                                else exportPngLauncher.launch("${sel.nome}.png")
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.export_pdf")) },
                                            onClick = {
                                                menuExpanded = false
                                                val sel = state.selectedActivity
                                                if (sel == null) vm.showToast(i18n.t("toast.select_activity"))
                                                else exportPdfLauncher.launch("${sel.nome}.pdf")
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.share_pdf")) },
                                            onClick = {
                                                menuExpanded = false
                                                vm.sharePdfReport()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.export_all")) },
                                            onClick = {
                                                menuExpanded = false
                                                if (state.dataset == null) vm.showToast(i18n.t("toast.nothing_to_export"))
                                                else exportAllLauncher.launch(null)
                                            }
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.compare")) },
                                            onClick = {
                                                menuExpanded = false
                                                val acts = state.dataset?.acts.orEmpty()
                                                if (state.selectedActivity == null || acts.size < 2) {
                                                    vm.showToast(i18n.t("compare.need_two"))
                                                } else {
                                                    showCompareDialog = true
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.shoes")) },
                                            onClick = {
                                                menuExpanded = false
                                                showShoesDialog = true
                                            }
                                        )
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                            DropdownMenuItem(
                                                text = { Text(i18n.t("menu.health_connect")) },
                                                onClick = {
                                                    menuExpanded = false
                                                    vm.syncSelectedToHealthConnect()
                                                }
                                            )
                                        }
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.prefs")) },
                                            onClick = {
                                                menuExpanded = false
                                                showPrefsDialog = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(i18n.t("menu.about")) },
                                            onClick = {
                                                menuExpanded = false
                                                showAboutDialog = true
                                            }
                                        )
                                    }
                                }
                            }
                        )
                    },
                    bottomBar = {
                        Column {
                            AnimatedVisibility(visible = state.isBusy) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                                        Text(
                                            text = state.busyDetail ?: state.busyTitle.orEmpty(),
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { vm.cancelTask() },
                                            modifier = Modifier.testTag("busy_cancel_btn")
                                        ) {
                                            Text(i18n.t("busy.cancel"))
                                        }
                                    }
                                }
                            }
                            if (!showNavRail) {
                                NavigationBar {
                                    tabs.forEach { (tab, label, icon) ->
                                        NavigationBarItem(
                                            selected = state.activeTab == tab,
                                            onClick = { vm.selectTab(tab) },
                                            icon = { Icon(icon, contentDescription = label) },
                                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (showNavRail) {
                            NavigationRail {
                                tabs.forEach { (tab, label, icon) ->
                                    NavigationRailItem(
                                        selected = state.activeTab == tab,
                                        onClick = { vm.selectTab(tab) },
                                        icon = { Icon(icon, contentDescription = label) },
                                        label = { Text(label, maxLines = 1) },
                                        modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                                    )
                                }
                            }
                            val acts = state.dataset?.acts.orEmpty()
                            if (showMasterDetail && showDesktopSidebar && acts.isNotEmpty() &&
                                (state.activeTab == SururuTab.ACTIVITY || state.activeTab == SururuTab.SPLITS)
                            ) {
                                VerticalDivider()
                                ActivitySidebarPane(
                                    acts = acts,
                                    selectedActivity = state.selectedActivity,
                                    filterIdx = state.activityFilter,
                                    onFilterChange = vm::setActivityFilter,
                                    onSelect = vm::selectActivity,
                                    i18n = i18n,
                                    modifier = Modifier.width(290.dp).fillMaxHeight()
                                )
                                VerticalDivider()
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            when (state.activeTab) {
                                SururuTab.ACTIVITY -> {
                                    val selAct = state.selectedActivity
                                    val assignedShoe = selAct?.let { vm.resolvedShoeFor(it) }
                                    ActivityScreen(
                                        state = state,
                                        i18n = i18n,
                                        onSyncClick = { runWithBlePermission { vm.syncSessions(setClock = false) } },
                                        onOpenFileClick = { openDataLauncher.launch(arrayOf("*/*")) },
                                        onOpenActivityList = if (!showMasterDetail && !state.dataset?.acts.isNullOrEmpty()) {
                                            { showActivitySheet = true }
                                        } else null,
                                        onSelectPreset = vm::selectPreset,
                                        onSetChartMode = vm::setChartMode,
                                        onSetXAxisMode = vm::setXAxisMode,
                                        onToggleNormalize = vm::setNormalize,
                                        onToggleBand = vm::setShowBand,
                                        onChangeSmooth = vm::setSmoothWindow,
                                        onToggleSeries = vm::toggleSeries,
                                        onSelectScatterX = vm::setScatterX,
                                        onSelectScatterY = vm::setScatterY,
                                        onSelectScatterColor = vm::setScatterColor,
                                        onSaveChartClick = { saveChartLauncher.launch(i18n.t("dialog.chart_filename")) },
                                        assignedShoeName = assignedShoe?.name,
                                        canCompare = (state.dataset?.acts?.size ?: 0) >= 2,
                                        onOpenAssignShoe = {
                                            if (state.prefs.shoes.isEmpty()) showShoesDialog = true else showAssignShoeDialog = true
                                        },
                                        onOpenCompare = { showCompareDialog = true },
                                        onExportPdf = {
                                            if (selAct == null) vm.showToast(i18n.t("toast.select_activity"))
                                            else exportPdfLauncher.launch("${selAct.nome}.pdf")
                                        },
                                        onShareFit = vm::shareActivityFit,
                                        onShareTcx = vm::shareActivityTcx,
                                        onSharePng = vm::shareActivityPng,
                                        onSharePdf = vm::sharePdfReport,
                                        onSyncHealthConnect = vm::syncSelectedToHealthConnect
                                    )
                                }

                                SururuTab.SPLITS -> SplitsScreen(
                                    state = state,
                                    i18n = i18n,
                                    onSaveChartClick = { saveChartLauncher.launch(i18n.t("dialog.chart_filename")) }
                                )

                                SururuTab.HISTORY -> HistoryScreen(
                                    state = state,
                                    i18n = i18n,
                                    onSetHistoryFilter = vm::setHistoryFilter,
                                    onToggleNormalize = vm::setHistoryNormalize,
                                    onChangeSmooth = vm::setHistorySmooth,
                                    onToggleHistorySeries = vm::toggleHistorySeries,
                                    onSaveChartClick = { saveChartLauncher.launch(i18n.t("dialog.chart_filename")) }
                                )

                                SururuTab.POD -> PodScreen(
                                    state = state,
                                    i18n = i18n,
                                    onReadInfo = { runWithBlePermission { vm.readPodInfo() } },
                                    onSync = { setClk -> runWithBlePermission { vm.syncSessions(setClock = setClk) } },
                                    onSetClockOnly = { runWithBlePermission { vm.setClockOnly() } },
                                    onCheckStatus = { runWithBlePermission { vm.checkPodStatus() } },
                                    onTestLed = { g, r -> runWithBlePermission { vm.testLeds(g, r) } },
                                    onToggleLive = { startLiveWithPermissions() },
                                    onOpenScanner = { runWithBlePermission { vm.openPodScanner() } },
                                    onCopyLog = vm::copyLog
                                )
                            }
                        }
                    }
                }

                if (showActivitySheet) {
                    val acts = state.dataset?.acts.orEmpty()
                    ModalBottomSheet(onDismissRequest = { showActivitySheet = false }) {
                        ActivitySidebarPane(
                            acts = acts,
                            selectedActivity = state.selectedActivity,
                            filterIdx = state.activityFilter,
                            onFilterChange = vm::setActivityFilter,
                            onSelect = { act ->
                                vm.selectActivity(act)
                                showActivitySheet = false
                            },
                            i18n = i18n,
                            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.75f)
                        )
                    }
                }

                if (showPrefsDialog) {
                    PreferencesDialog(
                        prefs = state.prefs,
                        availableLanguages = state.availableLanguages,
                        detectedLanguageName = state.detectedLanguageName,
                        i18n = i18n,
                        onDismiss = { showPrefsDialog = false },
                        onSave = { updated ->
                            showPrefsDialog = false
                            vm.savePreferences(updated)
                        }
                    )
                }

                if (showAdjustDialog) {
                    val sel = state.selectedActivity
                    if (sel != null) {
                        AdjustActivityDialog(
                            activity = sel,
                            i18n = i18n,
                            onDismiss = { showAdjustDialog = false },
                            onApply = { s, e ->
                                if (vm.applyAdjustment(s, e)) {
                                    showAdjustDialog = false
                                }
                            },
                            onClearAll = {
                                showAdjustDialog = false
                                vm.clearAllAdjustments()
                            }
                        )
                    }
                }

                if (showAboutDialog) {
                    AboutDialog(i18n = i18n, onDismiss = { showAboutDialog = false })
                }

                if (state.showPodScannerDialog) {
                    PodScannerDialog(
                        isScanning = state.isScanningPods,
                        pods = state.scannedPods,
                        includeAll = state.scanIncludeAll,
                        scanError = state.scanError,
                        savedAddress = state.prefs.address,
                        i18n = i18n,
                        onToggleIncludeAll = { vm.restartPodScan(it) },
                        onRescan = { vm.restartPodScan(state.scanIncludeAll) },
                        onSelectPod = { vm.selectScannedPod(it) },
                        onClearSavedAddress = { vm.savePreferences(state.prefs.copy(address = "")) },
                        onDismiss = { vm.closePodScanner() }
                    )
                }

                if (showShoesDialog) {
                    ShoesDialog(
                        prefs = state.prefs,
                        allActivities = state.dataset?.acts.orEmpty(),
                        i18n = i18n,
                        onSaveShoe = vm::saveShoe,
                        onToggleRetire = vm::toggleRetireShoe,
                        onSetDefault = vm::setDefaultShoe,
                        onDeleteShoe = vm::deleteShoe,
                        onDismiss = { showShoesDialog = false }
                    )
                }

                if (showAssignShoeDialog) {
                    val sel = state.selectedActivity
                    if (sel != null) {
                        AssignShoeDialog(
                            activity = sel,
                            prefs = state.prefs,
                            i18n = i18n,
                            onAssign = { shoeId ->
                                vm.assignShoeToActivity(sel.nome, shoeId)
                                showAssignShoeDialog = false
                            },
                            onOpenShoesManager = { showShoesDialog = true },
                            onDismiss = { showAssignShoeDialog = false }
                        )
                    }
                }

                if (showCompareDialog) {
                    val sel = state.selectedActivity
                    val acts = state.dataset?.acts.orEmpty()
                    if (sel != null && acts.size >= 2) {
                        RunComparisonDialog(
                            primary = sel,
                            allActivities = acts,
                            prefs = state.prefs,
                            i18n = i18n,
                            onDismiss = { showCompareDialog = false }
                        )
                    }
                }

                state.alertDialog?.let { alert ->
                    AlertDialog(
                        onDismissRequest = vm::dismissAlert,
                        title = { Text(alert.title) },
                        text = { Text(alert.detail) },
                        confirmButton = {
                            TextButton(onClick = vm::dismissAlert) { Text("OK") }
                        }
                    )
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.P)
@Composable
private fun HealthConnectPermissionEffect(
    trigger: Boolean,
    onHandled: () -> Unit,
    onResult: (Set<String>) -> Unit
) {
    val launcher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        onResult(granted)
    }
    LaunchedEffect(trigger) {
        if (trigger) {
            onHandled()
            launcher.launch(HealthConnectSync.REQUIRED_PERMISSIONS)
        }
    }
}
