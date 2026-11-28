package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.camera.QrScannerDialog
import com.example.service.CrossBoardBridgeManager
import com.example.service.CrossBoardNotificationListenerService
import com.example.service.CrossBoardServerService
import com.example.service.OverlayNotificationManager
import kotlinx.coroutines.launch
import com.example.ui.CrossBoardViewModel
import com.example.ui.cast.AdbNotConnectedDialog
import com.example.ui.cast.CastDialog
import com.example.ui.components.ClipboardConsentDialog
import com.example.ui.components.CyberHeader
import com.example.ui.components.CyberToast
import com.example.ui.components.PairDeviceDialog
import com.example.ui.components.StreamlinedPermissionsDialog
import com.example.ui.components.SubnetScanDialog
import com.example.ui.sections.ClipboardSection
import com.example.ui.sections.FileBrowserSection
import com.example.ui.sections.QuickActionsSection
import com.example.ui.sections.RemoteControlSection
import com.example.ui.sections.SettingsSection
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.trackpad.ImmersiveTrackpadScreen

enum class MainSectionTab(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    CLIPBOARD("Clip", Icons.Filled.ContentPaste, Icons.Outlined.ContentPaste),
    REMOTE("Pad", Icons.Filled.TouchApp, Icons.Outlined.TouchApp),
    ACTIONS("Actions", Icons.Filled.Tune, Icons.Outlined.Tune),
    FILES("Files", Icons.Filled.Folder, Icons.Outlined.Folder),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

private fun hasAllNecessaryPermissions(context: Context): Boolean {
    val hasOverlay = OverlayNotificationManager.canDrawOverlays(context)
    val isBatteryExempt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    } else true
    val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else true
    val hasCamera = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED
    val hasNotifListener = CrossBoardNotificationListenerService.isNotificationAccessGranted(context)
    return hasOverlay && isBatteryExempt && hasNotif && hasCamera && hasNotifListener
}

class MainActivity : ComponentActivity() {

    private val viewModel: CrossBoardViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && !CrossBoardBridgeManager.isExitRequested) {
            CrossBoardServerService.start(applicationContext)
            CrossBoardServerService.refreshNotification(applicationContext)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        CrossBoardBridgeManager.resetExitState()

        // Ensure background HTTP server and persistent Exit notification are running
        CrossBoardServerService.start(applicationContext)

        // Request POST_NOTIFICATIONS on Android 13+ so the background Exit notification is visible
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Listen for Exit tapped from the background notification even while Activity is stopped
        lifecycleScope.launch {
            CrossBoardBridgeManager.exitAppEvents.collect {
                viewModel.shutdownForExit()
                finishAndRemoveTask()
            }
        }

        setContent {
            val useMonetDynamicColor by viewModel.useMonetDynamicColor.collectAsState()
            val accentColorScheme by viewModel.accentColorScheme.collectAsState()
            MyApplicationTheme(
                dynamicColor = useMonetDynamicColor,
                accentScheme = accentColorScheme
            ) {
                MainAppScreen(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isFinishing && !CrossBoardBridgeManager.isExitRequested) {
            if (!CrossBoardServerService.isRunning) {
                CrossBoardServerService.start(applicationContext)
            } else {
                CrossBoardServerService.refreshNotification(applicationContext)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !isFinishing && !CrossBoardBridgeManager.isExitRequested) {
            CrossBoardServerService.refreshNotification(applicationContext)
        }
    }
}

@Composable
fun MainAppScreen(viewModel: CrossBoardViewModel) {
    val serverUrl by viewModel.serverUrl.collectAsState()
    val serverHealth by viewModel.serverHealth.collectAsState()
    val wsState by viewModel.wsState.collectAsState()
    val fetchedClipboard by viewModel.fetchedClipboard.collectAsState()
    val isFetchingClipboard by viewModel.isFetchingClipboard.collectAsState()
    val isSendingClipboard by viewModel.isSendingClipboard.collectAsState()
    val isImmersiveTrackpad by viewModel.isImmersiveTrackpad.collectAsState()
    val isQrScannerOpen by viewModel.isQrScannerOpen.collectAsState()
    val isCastDialogOpen by viewModel.isCastDialogOpen.collectAsState()
    val isAdbDialogVisible by viewModel.isAdbDialogVisible.collectAsState()
    val isCastingActive by viewModel.isCastingActive.collectAsState()
    val screenOff by viewModel.screenOff.collectAsState()
    val appList by viewModel.appList.collectAsState()
    val isLoadingApps by viewModel.isLoadingApps.collectAsState()
    val isSyncingAppsInfo by viewModel.isSyncingAppsInfo.collectAsState()
    val sensitivity by viewModel.sensitivity.collectAsState()
    val scale by viewModel.scale.collectAsState()
    val reverseScroll by viewModel.reverseScroll.collectAsState()
    val gestures by viewModel.gestures.collectAsState()

    val fileList by viewModel.fileList.collectAsState()
    val currentFolder by viewModel.currentFolder.collectAsState()
    val folderHistory by viewModel.folderHistory.collectAsState()
    val isFilesLoading by viewModel.isFilesLoading.collectAsState()
    val isUploadingFile by viewModel.isUploadingFile.collectAsState()
    val isDownloadingFile by viewModel.isDownloadingFile.collectAsState()
    val filesError by viewModel.filesError.collectAsState()

    val deviceServerState by viewModel.deviceServerState.collectAsState()
    val syncHistory by viewModel.syncHistory.collectAsState()
    val activePrompt by viewModel.activePrompt.collectAsState()
    val isPairDialogOpen by viewModel.isPairDialogOpen.collectAsState()
    val pairingState by viewModel.pairingState.collectAsState()
    val isSubnetScanDialogOpen by viewModel.isSubnetScanDialogOpen.collectAsState()
    val subnetScanState by viewModel.subnetScanState.collectAsState()
    val useMonetDynamicColor by viewModel.useMonetDynamicColor.collectAsState()
    val accentColorScheme by viewModel.accentColorScheme.collectAsState()

    val toastEvent by viewModel.toastEvent.collectAsState()
    var isPermissionsDialogOpen by remember { mutableStateOf(false) }

    if (isImmersiveTrackpad) {
        ImmersiveTrackpadScreen(
            sensitivity = sensitivity,
            scale = scale,
            reverseScroll = reverseScroll,
            gestures = gestures,
            onClose = { viewModel.setImmersiveTrackpad(false) },
            onMouseMove = { x, y, sc -> viewModel.sendMouseMove(x, y, sc) },
            onMouseClick = { x, y, btn, sc -> viewModel.sendMouseClick(x, y, btn, sc) },
            onScroll = { dx, dy -> viewModel.sendScroll(dx, dy) },
            onHotkey = { keys -> viewModel.sendHotkey(keys) },
            onSendKey = { key -> viewModel.sendKey(key) }
        )
    } else {
        var selectedTab by remember { mutableStateOf(MainSectionTab.CLIPBOARD) }
        var isTrackpadTouching by remember { mutableStateOf(false) }

        LaunchedEffect(selectedTab) {
            if (selectedTab != MainSectionTab.REMOTE) {
                isTrackpadTouching = false
            }
        }

        BackHandler(enabled = selectedTab != MainSectionTab.CLIPBOARD) {
            selectedTab = MainSectionTab.CLIPBOARD
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier.fillMaxSize()
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 720.dp)
                            .statusBarsPadding()
                            .padding(horizontal = 10.dp)
                            .verticalScroll(
                                state = rememberScrollState(),
                                enabled = !isTrackpadTouching
                            )
                    ) {
                        val context = LocalContext.current
                        val lifecycleOwner = LocalLifecycleOwner.current
                        var hasAllPermissions by remember {
                            mutableStateOf(hasAllNecessaryPermissions(context))
                        }

                        DisposableEffect(lifecycleOwner, isPermissionsDialogOpen) {
                            hasAllPermissions = hasAllNecessaryPermissions(context)
                            val observer = LifecycleEventObserver { _, event ->
                                if (event == Lifecycle.Event.ON_RESUME) {
                                    hasAllPermissions = hasAllNecessaryPermissions(context)
                                }
                            }
                            lifecycleOwner.lifecycle.addObserver(observer)
                            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                        }

                        CyberHeader(
                            serverHealth = serverHealth,
                            isPaired = pairingState.isPaired,
                            hasPermissionsReady = hasAllPermissions,
                            onOpenPermissions = { isPermissionsDialogOpen = true },
                            onOpenPairDialog = { viewModel.openPairDialog() },
                            onOpenQrScanner = { viewModel.openQrScanner() },
                            onOpenCast = { viewModel.openCastDialog() },
                            isCastingActive = isCastingActive,
                            onStopCast = { viewModel.stopCast() },
                            onRefreshHealth = { viewModel.checkHealth() }
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        when (selectedTab) {
                            MainSectionTab.CLIPBOARD -> {
                                ClipboardSection(
                                    fetchedClipboard = fetchedClipboard,
                                    isLoadingFetched = isFetchingClipboard,
                                    isSending = isSendingClipboard,
                                    onFetchClipboard = { viewModel.fetchClipboard() },
                                    onSendClipboard = { content -> viewModel.sendClipboard(content) },
                                    onShowToast = { msg, ok -> viewModel.showToast(msg, ok) }
                                )
                            }
                            MainSectionTab.REMOTE -> {
                                RemoteControlSection(
                                    wsState = wsState,
                                    sensitivity = sensitivity,
                                    scale = scale,
                                    reverseScroll = reverseScroll,
                                    gestures = gestures,
                                    onEnsureConnected = { viewModel.ensureRemoteConnected() },
                                    onModeChange = { },
                                    onSensitivityChange = { viewModel.setSensitivity(it) },
                                    onScaleChange = { viewModel.setScale(it) },
                                    onReverseScrollChange = { viewModel.setReverseScroll(it) },
                                    onGestureChange = { k, v -> viewModel.saveGesture(k, v) },
                                    onSendKey = { viewModel.sendKey(it) },
                                    onSendType = { viewModel.sendType(it) },
                                    onSendMouseMove = { x, y, sc -> viewModel.sendMouseMove(x, y, sc) },
                                    onSendMouseClick = { x, y, btn, sc -> viewModel.sendMouseClick(x, y, btn, sc) },
                                    onSendScroll = { dx, dy -> viewModel.sendScroll(dx, dy) },
                                    onSendHotkey = { keys -> viewModel.sendHotkey(keys) },
                                    onToggleImmersiveTrackpad = { viewModel.setImmersiveTrackpad(true) },
                                    onTrackpadTouchActiveChanged = { active -> isTrackpadTouching = active }
                                )
                            }
                            MainSectionTab.ACTIONS -> {
                                QuickActionsSection(
                                    wsState = wsState,
                                    onEnsureConnected = { viewModel.ensureRemoteConnected() },
                                    onSendKey = { viewModel.sendKey(it) },
                                    onSendHotkey = { keys -> viewModel.sendHotkey(keys) }
                                )
                            }
                            MainSectionTab.FILES -> {
                                FileBrowserSection(
                                    fileList = fileList,
                                    currentFolder = currentFolder,
                                    canGoBack = folderHistory.size > 1,
                                    isLoading = isFilesLoading,
                                    isUploading = isUploadingFile,
                                    isDownloading = isDownloadingFile,
                                    filesError = filesError,
                                    onBrowseFolder = { viewModel.browseFolder(it) },
                                    onNavigateBack = { viewModel.navigateBackFolder() },
                                    onDownloadFile = { viewModel.downloadFile(it) },
                                    onUploadUri = { uri, folder -> viewModel.uploadFileUri(uri, folder) },
                                    onShowToast = { msg, ok -> viewModel.showToast(msg, ok) }
                                )
                            }
                            MainSectionTab.SETTINGS -> {
                                SettingsSection(
                                    serverUrl = serverUrl,
                                    serverHealth = serverHealth,
                                    serverState = deviceServerState,
                                    syncHistory = syncHistory,
                                    useMonetDynamicColor = useMonetDynamicColor,
                                    selectedAccentScheme = accentColorScheme,
                                    hasAllPermissions = hasAllPermissions,
                                    onUpdateServerUrl = { viewModel.setServerUrl(it) },
                                    onRefreshHealth = { viewModel.checkHealth() },
                                    onOpenQrScanner = { viewModel.openQrScanner() },
                                    onOpenSubnetScan = { viewModel.openSubnetScanDialog() },
                                    onToggleMonetDynamicColor = { viewModel.setUseMonetDynamicColor(it) },
                                    onSelectAccentScheme = { viewModel.setAccentColorScheme(it) },
                                    onUpdatePort = { viewModel.updateDevicePort(it) },
                                    onOpenPermissions = { isPermissionsDialogOpen = true },
                                    onSimulateInbound = { viewModel.simulateInboundClipboard(it) },
                                    onSimulateOutbound = { viewModel.simulateOutboundRequest() },
                                    onTestPopup = { viewModel.testPopupNotification() },
                                    onTestPushNotification = { viewModel.testPushNotificationToServer() },
                                    onClearHistory = { viewModel.clearSyncHistory() },
                                    onShowToast = { msg, ok -> viewModel.showToast(msg, ok) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(28.dp))

                        Text(
                            text = "CrossBoard · Android Bridge",
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 0.8.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(bottom = 104.dp)
                        )
                    }

                    CyberToast(
                        message = toastEvent?.first,
                        isSuccess = toastEvent?.second ?: true,
                        onDismiss = { viewModel.clearToast() },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 84.dp)
                    )

                    FloatingBottomNavBar(
                        selectedTab = selectedTab,
                        onSelectTab = { tab ->
                            selectedTab = tab
                            if (tab == MainSectionTab.REMOTE || tab == MainSectionTab.ACTIONS) {
                                viewModel.ensureRemoteConnected()
                            }
                            if (tab == MainSectionTab.FILES && fileList.isEmpty()) {
                                viewModel.browseFolder(currentFolder)
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 10.dp, vertical = 12.dp)
                    )
                }
            }

            if (isQrScannerOpen) {
                QrScannerDialog(
                    onDismiss = { viewModel.closeQrScanner() },
                    onUrlSelected = { scannedUrl -> viewModel.setServerUrl(scannedUrl) },
                    currentUrl = serverUrl,
                    onOpenSubnetScan = { viewModel.openSubnetScanDialog() }
                )
            }

            SubnetScanDialog(
                isOpen = isSubnetScanDialogOpen,
                scanState = subnetScanState,
                onDismiss = { viewModel.closeSubnetScanDialog() },
                onStartScan = { port -> viewModel.startSubnetScan(port) },
                onStopScan = { viewModel.stopSubnetScan() },
                onSelectServer = { server -> viewModel.selectDiscoveredServer(server) }
            )

            StreamlinedPermissionsDialog(
                isOpen = isPermissionsDialogOpen,
                onDismiss = { isPermissionsDialogOpen = false },
                onShowToast = { msg, ok -> viewModel.showToast(msg, ok) },
                onTestPushNotification = { viewModel.testPushNotificationToServer() }
            )

            PairDeviceDialog(
                isOpen = isPairDialogOpen,
                pairingState = pairingState,
                onDismiss = { viewModel.closePairDialog() },
                onSubmitCode = { code -> viewModel.submitPairCode(code) },
                onUnpair = { viewModel.unpairDevice() }
            )

            if (activePrompt != null) {
                ClipboardConsentDialog(
                    prompt = activePrompt!!,
                    onResolve = { reqId, allowed -> viewModel.resolveConsentPrompt(reqId, allowed) }
                )
            }

            CastDialog(
                isOpen = isCastDialogOpen,
                onDismiss = { viewModel.closeCastDialog() },
                appList = appList,
                isLoadingApps = isLoadingApps,
                isSyncingAppsInfo = isSyncingAppsInfo,
                screenOff = screenOff,
                onScreenOffChange = { viewModel.setScreenOff(it) },
                isCastingActive = isCastingActive,
                onStopCast = { viewModel.stopCast() },
                onCastScreen = { scOff -> viewModel.castScreen(scOff) },
                onCastApp = { pkg, name, scOff, isPort -> viewModel.castApp(pkg, name, scOff, isPort) },
                onRefreshApps = { viewModel.syncAppsInfoToServer() }
            )

            AdbNotConnectedDialog(
                isOpen = isAdbDialogVisible,
                onDismiss = { viewModel.dismissAdbDialog() }
            )
        }
    }
}

@Composable
private fun FloatingBottomNavBar(
    selectedTab: MainSectionTab,
    onSelectTab: (MainSectionTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("floating_bottom_nav_bar"),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MainSectionTab.values().forEach { tab ->
                val isSelected = selectedTab == tab
                val pillBg by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    animationSpec = tween(200),
                    label = "floating_tab_bg"
                )
                val contentTint by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(200),
                    label = "floating_tab_content"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(pillBg)
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 2.dp, vertical = 6.dp)
                        .testTag("tab_${tab.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.title,
                            tint = contentTint,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = tab.title,
                            color = contentTint,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
