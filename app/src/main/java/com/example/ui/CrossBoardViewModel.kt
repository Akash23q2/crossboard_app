package com.example.ui

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppInfoItem
import com.example.data.AppRepository
import com.example.data.DiscoveredServer
import com.example.data.FileItem
import com.example.data.HealthStatus
import com.example.data.PairingSessionState
import com.example.data.PreferencesManager
import com.example.data.ServerHealth
import com.example.data.SubnetScanState
import com.example.data.WsState
import com.example.network.AdbNotConnectedException
import com.example.network.CrossBoardClient
import com.example.network.ServerErrorFormatter
import com.example.network.SubnetScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class CrossBoardViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = PreferencesManager(application)
    private val client = CrossBoardClient(
        tokenProvider = { prefs.getAuthToken() },
        onUnauthorized = { reason -> handleUnauthorized(reason) }
    )
    private val appRepo = AppRepository(application.applicationContext)

    private val _serverUrl = MutableStateFlow(prefs.serverUrl)
    val serverUrl: StateFlow<String> = _serverUrl.asStateFlow()

    private val _serverHealth = MutableStateFlow(ServerHealth())
    val serverHealth: StateFlow<ServerHealth> = _serverHealth.asStateFlow()

    val wsState: StateFlow<WsState> = client.wsState

    private val _fetchedClipboard = MutableStateFlow("")
    val fetchedClipboard: StateFlow<String> = _fetchedClipboard.asStateFlow()

    private val _isFetchingClipboard = MutableStateFlow(false)
    val isFetchingClipboard: StateFlow<Boolean> = _isFetchingClipboard.asStateFlow()

    private val _isSendingClipboard = MutableStateFlow(false)
    val isSendingClipboard: StateFlow<Boolean> = _isSendingClipboard.asStateFlow()

    private val _isRemoteOpen = MutableStateFlow(false)
    val isRemoteOpen: StateFlow<Boolean> = _isRemoteOpen.asStateFlow()

    private val _isImmersiveTrackpad = MutableStateFlow(false)
    val isImmersiveTrackpad: StateFlow<Boolean> = _isImmersiveTrackpad.asStateFlow()

    private val _isQrScannerOpen = MutableStateFlow(false)
    val isQrScannerOpen: StateFlow<Boolean> = _isQrScannerOpen.asStateFlow()

    private val _sensitivity = MutableStateFlow(prefs.sensitivity)
    val sensitivity: StateFlow<Float> = _sensitivity.asStateFlow()

    private val _scale = MutableStateFlow(prefs.scale)
    val scale: StateFlow<Float> = _scale.asStateFlow()

    private val _reverseScroll = MutableStateFlow(prefs.reverseScroll)
    val reverseScroll: StateFlow<Boolean> = _reverseScroll.asStateFlow()

    private val _gestures = MutableStateFlow(prefs.getGestures())
    val gestures: StateFlow<Map<String, String>> = _gestures.asStateFlow()

    // File Browser
    private val _fileList = MutableStateFlow<List<FileItem>>(emptyList())
    val fileList: StateFlow<List<FileItem>> = _fileList.asStateFlow()

    private val _currentFolder = MutableStateFlow(".")
    val currentFolder: StateFlow<String> = _currentFolder.asStateFlow()

    private val _folderHistory = MutableStateFlow(listOf("."))
    val folderHistory: StateFlow<List<String>> = _folderHistory.asStateFlow()

    private val _isFilesLoading = MutableStateFlow(false)
    val isFilesLoading: StateFlow<Boolean> = _isFilesLoading.asStateFlow()

    private val _isUploadingFile = MutableStateFlow(false)
    val isUploadingFile: StateFlow<Boolean> = _isUploadingFile.asStateFlow()

    private val _uploadProgressText = MutableStateFlow<String?>(null)
    val uploadProgressText: StateFlow<String?> = _uploadProgressText.asStateFlow()

    private val _isDownloadingFile = MutableStateFlow(false)
    val isDownloadingFile: StateFlow<Boolean> = _isDownloadingFile.asStateFlow()

    private val _filesError = MutableStateFlow<String?>(null)
    val filesError: StateFlow<String?> = _filesError.asStateFlow()

    // Remote Cast & Apps
    private val _isCastDialogOpen = MutableStateFlow(false)
    val isCastDialogOpen: StateFlow<Boolean> = _isCastDialogOpen.asStateFlow()

    private val _appList = MutableStateFlow<List<AppInfoItem>>(emptyList())
    val appList: StateFlow<List<AppInfoItem>> = _appList.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _isSyncingAppsInfo = MutableStateFlow(false)
    val isSyncingAppsInfo: StateFlow<Boolean> = _isSyncingAppsInfo.asStateFlow()

    private val _isAdbDialogVisible = MutableStateFlow(false)
    val isAdbDialogVisible: StateFlow<Boolean> = _isAdbDialogVisible.asStateFlow()

    private val _adbDialogMessage = MutableStateFlow<String?>(null)
    val adbDialogMessage: StateFlow<String?> = _adbDialogMessage.asStateFlow()

    private val _isCastingActive = MutableStateFlow(false)
    val isCastingActive: StateFlow<Boolean> = _isCastingActive.asStateFlow()

    private val _screenOff = MutableStateFlow(prefs.castScreenOff)
    val screenOff: StateFlow<Boolean> = _screenOff.asStateFlow()

    // ── Background HTTP Bridge ─────────────────────────────────────────
    val deviceServerState: StateFlow<com.example.data.DeviceServerState> = com.example.service.CrossBoardBridgeManager.serverState
    val syncHistory: StateFlow<List<com.example.data.ClipboardSyncLog>> = com.example.service.CrossBoardBridgeManager.syncHistory
    val activePrompt: StateFlow<com.example.service.ClipboardConsentPrompt?> = com.example.service.CrossBoardBridgeManager.activePrompt

    // ── JWT Pairing Session ────────────────────────────────────────────
    private val _isPairDialogOpen = MutableStateFlow(false)
    val isPairDialogOpen: StateFlow<Boolean> = _isPairDialogOpen.asStateFlow()

    private val _pairingState = MutableStateFlow(
        PairingSessionState(
            isPaired = prefs.isPaired(),
            tokenVersion = prefs.getTokenVersion(),
            pairId = prefs.getPairId()
        )
    )
    val pairingState: StateFlow<PairingSessionState> = _pairingState.asStateFlow()

    // ── LAN Subnet Discovery ───────────────────────────────────────────
    private val _isSubnetScanDialogOpen = MutableStateFlow(false)
    val isSubnetScanDialogOpen: StateFlow<Boolean> = _isSubnetScanDialogOpen.asStateFlow()

    private val _subnetScanState = MutableStateFlow(SubnetScanState())
    val subnetScanState: StateFlow<SubnetScanState> = _subnetScanState.asStateFlow()

    private val _toastEvent = MutableStateFlow<Pair<String, Boolean>?>(null)
    val toastEvent: StateFlow<Pair<String, Boolean>?> = _toastEvent.asStateFlow()

    private val _useMonetDynamicColor = MutableStateFlow(prefs.useMonetDynamicColor)
    val useMonetDynamicColor: StateFlow<Boolean> = _useMonetDynamicColor.asStateFlow()

    private val _accentColorScheme = MutableStateFlow(
        com.example.ui.theme.AccentColorScheme.fromKey(prefs.accentColorScheme)
    )
    val accentColorScheme: StateFlow<com.example.ui.theme.AccentColorScheme> = _accentColorScheme.asStateFlow()

    private var healthPollingJob: Job? = null
    private var subnetScanJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        com.example.service.CrossBoardBridgeManager.initialize(application)
        com.example.service.CrossBoardServerService.start(application)
        startHealthPolling()
        registerNetworkChangeObserver(application)
    }

    /**
     * Observes network transitions (Wi-Fi <-> Hotspot <-> Cellular) without ever clearing or
     * revoking the stored pairing JWT. Session remains intact until the server explicitly denies it.
     */
    private fun registerNetworkChangeObserver(application: Application) {
        try {
            val cm = application.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    // Refresh health & local IP on network recovery while keeping JWT session intact
                    viewModelScope.launch {
                        delay(800L)
                        checkHealth()
                    }
                }

                override fun onLost(network: Network) {
                    // Never clear or revoke JWT session on network loss; only reflect health on next check
                }
            }
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        } catch (e: Exception) {
            Log.w("CrossBoardVM", "Unable to register network observer: ${e.message}")
        }
    }

    fun setUseMonetDynamicColor(enabled: Boolean) {
        prefs.useMonetDynamicColor = enabled
        _useMonetDynamicColor.value = enabled
        showToast(
            if (enabled) "Using system Monet dynamic accent" else "Using ${_accentColorScheme.value.label} accent",
            true
        )
    }

    fun setAccentColorScheme(scheme: com.example.ui.theme.AccentColorScheme) {
        prefs.accentColorScheme = scheme.key
        _accentColorScheme.value = scheme
        if (_useMonetDynamicColor.value) {
            prefs.useMonetDynamicColor = false
            _useMonetDynamicColor.value = false
        }
        showToast("Switched to ${scheme.label} accent", true)
    }

    fun showToast(msg: String, isSuccess: Boolean = true) {
        _toastEvent.value = Pair(msg, isSuccess)
    }

    fun clearToast() {
        _toastEvent.value = null
    }

    fun openQrScanner() {
        _isQrScannerOpen.value = true
    }

    fun closeQrScanner() {
        _isQrScannerOpen.value = false
    }

    fun openSubnetScanDialog() {
        _isQrScannerOpen.value = false
        _isSubnetScanDialogOpen.value = true
        val initialPort = extractPortFromUrl(_serverUrl.value) ?: SubnetScanner.DEFAULT_SERVER_PORT
        startSubnetScan(initialPort)
    }

    fun closeSubnetScanDialog() {
        stopSubnetScan()
        _isSubnetScanDialogOpen.value = false
    }

    fun startSubnetScan(port: Int = _subnetScanState.value.targetPort) {
        val safePort = port.coerceIn(1, 65535)
        subnetScanJob?.cancel()
        _subnetScanState.value = SubnetScanState(
            isScanning = true,
            scannedCount = 0,
            totalCount = 254,
            targetPort = safePort,
            discoveredServers = emptyList(),
            errorMessage = null,
            hasCompletedOnce = false
        )

        subnetScanJob = viewModelScope.launch {
            val result = SubnetScanner.scanSubnet(
                context = getApplication(),
                targetPort = safePort,
                authToken = prefs.getAuthToken(),
                listeningPort = prefs.devicePort,
                onProgress = { scanned, total ->
                    _subnetScanState.value = _subnetScanState.value.copy(
                        scannedCount = scanned,
                        totalCount = total
                    )
                },
                onServerFound = { server ->
                    val current = _subnetScanState.value.discoveredServers
                    if (current.none { it.ip == server.ip && it.port == server.port }) {
                        _subnetScanState.value = _subnetScanState.value.copy(
                            discoveredServers = (current + server).sortedBy { it.ip }
                        )
                    }
                }
            )

            _subnetScanState.value = _subnetScanState.value.copy(
                isScanning = false,
                hasCompletedOnce = true,
                errorMessage = result.exceptionOrNull()?.let {
                    ServerErrorFormatter.formatThrowable(it, "Could not scan local network")
                }
            )
        }
    }

    fun stopSubnetScan() {
        subnetScanJob?.cancel()
        subnetScanJob = null
        _subnetScanState.value = _subnetScanState.value.copy(isScanning = false)
    }

    fun selectDiscoveredServer(server: DiscoveredServer) {
        stopSubnetScan()
        _isSubnetScanDialogOpen.value = false

        val formatted = com.example.camera.formatServerUrl(server.url)
        val hasLocalJwt = prefs.isPaired()

        // KDE Connect-style gate: if Android has no JWT or the server denied access,
        // save target server URL and prompt the user to pair with this device first.
        if (!hasLocalJwt || server.accessDenied || !server.isPaired) {
            prefs.serverUrl = formatted
            _serverUrl.value = formatted
            val prompt = if (server.accessDenied) {
                "Access denied by ${server.name} (${server.ip}). Pair with this device first."
            } else {
                "Pair with ${server.name} (${server.ip}) first to connect."
            }
            _pairingState.value = _pairingState.value.copy(
                errorMessage = null,
                promptMessage = prompt
            )
            _isPairDialogOpen.value = true
            return
        }

        setServerUrl(formatted)
    }

    private fun extractPortFromUrl(url: String): Int? {
        return try {
            val hostPort = url.trim()
                .removePrefix("http://")
                .removePrefix("https://")
                .substringBefore("/")
            if (hostPort.contains(":")) {
                hostPort.substringAfterLast(":").toIntOrNull()?.takeIf { it in 1..65535 }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun openPairDialog() {
        _pairingState.value = _pairingState.value.copy(
            errorMessage = null,
            promptMessage = null
        )
        _isPairDialogOpen.value = true
    }

    fun closePairDialog() {
        _pairingState.value = _pairingState.value.copy(
            errorMessage = null,
            promptMessage = null
        )
        _isPairDialogOpen.value = false
    }

    fun submitPairCode(code: String) {
        val trimmed = code.trim()
        if (trimmed.isBlank() || _pairingState.value.isPairing) return

        viewModelScope.launch {
            _pairingState.value = _pairingState.value.copy(
                isPairing = true,
                errorMessage = null
            )

            val deviceName = buildString {
                val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
                val model = Build.MODEL?.trim().orEmpty()
                if (manufacturer.isNotEmpty() && !model.startsWith(manufacturer, ignoreCase = true)) {
                    append(manufacturer).append(' ')
                }
                append(model.ifEmpty { "Android Device" })
            }.trim()

            val result = client.pairDevice(
                baseUrl = _serverUrl.value,
                code = trimmed,
                deviceName = deviceName
            )

            if (result.isSuccess) {
                val paired = result.getOrThrow()
                prefs.savePairingSession(
                    token = paired.token,
                    version = paired.version,
                    pairId = paired.pairId
                )
                _pairingState.value = PairingSessionState(
                    isPaired = true,
                    tokenVersion = paired.version,
                    pairId = paired.pairId,
                    isPairing = false,
                    errorMessage = null,
                    wasRevoked = false
                )
                _isPairDialogOpen.value = false

                // Re-authenticate active WebSocket with the newly issued JWT
                if (wsState.value is WsState.Connected || wsState.value is WsState.Connecting || wsState.value is WsState.Error) {
                    client.connectWs(_serverUrl.value, forceReconnect = true)
                }
                checkHealth()

                val verSuffix = paired.version?.let { " (v$it)" } ?: ""
                showToast("Device paired$verSuffix", true)
            } else {
                val err = ServerErrorFormatter.formatThrowable(result.exceptionOrNull(), "Pairing failed")
                _pairingState.value = _pairingState.value.copy(
                    isPairing = false,
                    errorMessage = err
                )
            }
        }
    }

    fun unpairDevice() {
        prefs.clearPairingSession()
        client.disconnectWs()
        _pairingState.value = PairingSessionState(
            isPaired = false,
            tokenVersion = null,
            pairId = null,
            isPairing = false,
            errorMessage = null,
            wasRevoked = false
        )
        _isPairDialogOpen.value = false
        showToast("Device unpaired", true)
    }

    @Synchronized
    private fun handleUnauthorized(reason: String) {
        // Only treat as revocation if we currently hold a pairing session
        if (!prefs.isPaired() && !_pairingState.value.isPaired) return
        prefs.clearPairingSession()
        client.disconnectWs()
        _pairingState.value = PairingSessionState(
            isPaired = false,
            tokenVersion = null,
            pairId = null,
            isPairing = false,
            errorMessage = null,
            wasRevoked = true
        )
        showToast("Pairing expired or revoked — tap Pair to reconnect", false)
    }

    fun setServerUrl(newUrl: String) {
        val trimmed = newUrl.trim()
        if (trimmed.isEmpty()) return
        val formatted = com.example.camera.formatServerUrl(trimmed)
        prefs.serverUrl = formatted
        _serverUrl.value = formatted
        checkHealth()

        // Sync device apps via POST /device-apps right after QR scan
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val apps = appRepo.listApps(withIcons = true)
                _appList.value = apps
                val appsJson = appRepo.listJson(withIcons = true)
                val syncResult = client.sendDeviceApps(formatted, appsJson)
                if (syncResult.isSuccess) {
                    Log.d("CrossBoardVM", "Synced ${apps.size} device apps to $formatted/device-apps")
                } else {
                    Log.w("CrossBoardVM", "POST /device-apps response: ${syncResult.exceptionOrNull()?.message}")
                }
            } catch (e: Exception) {
                Log.e("CrossBoardVM", "Failed sending device apps after QR scan: ${e.message}")
            }
        }

        viewModelScope.launch {
            delay(1000L)
            if (_serverHealth.value.status != HealthStatus.ONLINE) {
                checkHealth()
            }
        }
        if (_isRemoteOpen.value) {
            client.connectWs(formatted)
        }
        showToast("Connected to $formatted", true)
    }

    fun startHealthPolling() {
        healthPollingJob?.cancel()
        healthPollingJob = viewModelScope.launch {
            checkHealth()
            delay(1500L)
            if (_serverHealth.value.status != HealthStatus.ONLINE) {
                checkHealth()
            }
            while (isActive) {
                delay(15000L)
                checkHealth()
            }
        }
    }

    fun checkHealth() {
        viewModelScope.launch {
            val url = _serverUrl.value
            val healthRes = client.checkHealth(url)
            val platformRes = client.getPlatform(url)

            if (healthRes.isSuccess) {
                val plat = platformRes.getOrNull() ?: ""
                _serverHealth.value = ServerHealth(
                    status = HealthStatus.ONLINE,
                    platform = plat,
                    lastChecked = System.currentTimeMillis(),
                    message = "server online"
                )
                com.example.service.CrossBoardBridgeManager.updateServerConnectionState(
                    connected = true,
                    serverUrl = url,
                    fromExternalPoll = true
                )
            } else {
                _serverHealth.value = ServerHealth(
                    status = HealthStatus.UNREACHABLE,
                    platform = "",
                    lastChecked = System.currentTimeMillis(),
                    message = "unreachable"
                )
                com.example.service.CrossBoardBridgeManager.updateServerConnectionState(
                    connected = false,
                    serverUrl = url,
                    fromExternalPoll = true
                )
            }
        }
    }

    // ── Clipboard operations ──────────────────────────────────────────

    fun fetchClipboard() {
        viewModelScope.launch {
            _isFetchingClipboard.value = true
            val res = client.getClipboard(_serverUrl.value)
            _isFetchingClipboard.value = false
            if (res.isSuccess) {
                _fetchedClipboard.value = res.getOrDefault("")
                showToast("Clipboard fetched", true)
            } else {
                showToast(
                    ServerErrorFormatter.formatThrowable(res.exceptionOrNull(), "Could not fetch clipboard"),
                    false
                )
            }
        }
    }

    fun sendClipboard(content: String) {
        viewModelScope.launch {
            _isSendingClipboard.value = true
            val res = client.sendClipboard(_serverUrl.value, content)
            _isSendingClipboard.value = false
            if (res.isSuccess) {
                showToast("Sent to server clipboard!", true)
            } else {
                showToast(
                    ServerErrorFormatter.formatThrowable(res.exceptionOrNull(), "Could not send clipboard"),
                    false
                )
            }
        }
    }

    // ── Local Bridge Server ───────────────────────────────────────────

    fun updateDevicePort(port: Int) {
        if (port in 1..65535) {
            com.example.service.CrossBoardBridgeManager.updatePort(port)
            showToast("Device port updated to $port", true)
        } else {
            showToast("Invalid port number", false)
        }
    }

    fun resolveConsentPrompt(requestId: String, allowed: Boolean) {
        if (allowed) {
            val clipboard = getApplication<Application>().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val text = if (clipboard.hasPrimaryClip()) {
                val clip = clipboard.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    clip.getItemAt(0).coerceToText(getApplication())?.toString() ?: ""
                } else ""
            } else ""
            com.example.service.CrossBoardBridgeManager.resolveRequest(requestId, text)
            showToast("Clipboard sent to PC", true)
        } else {
            com.example.service.CrossBoardBridgeManager.resolveRequest(requestId, "")
            showToast("Clipboard request denied", false)
        }
    }

    fun testPopupNotification() {
        val app = getApplication<Application>()
        if (com.example.service.OverlayNotificationManager.canDrawOverlays(app)) {
            com.example.service.OverlayNotificationManager.showClipboardReceivedPopup(
                context = app,
                clipboardContent = "https://github.com/CrossBoard/release/v2.4.0-signed.apk",
                clientIp = "192.168.1.50"
            )
            showToast("Popup notification displayed! Tap OK to dismiss.", true)
        } else {
            showToast("Please allow 'Display over other apps' permission first", false)
        }
    }

    fun simulateInboundClipboard(sampleText: String = "Hello from CrossBoard PC! [Simulated Alt+C]") {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val clipboard = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = android.content.ClipData.newPlainText("CrossBoard", sampleText)
            clipboard.setPrimaryClip(clip)

            com.example.service.OverlayNotificationManager.showClipboardReceivedPopup(
                context = app,
                clipboardContent = sampleText,
                clientIp = "192.168.1.50"
            )
            com.example.service.CrossBoardServerService.notifyClipboardUpdated(app, sampleText)
            showToast("Simulated Alt+C: Copied to Android clipboard & popup triggered", true)
        }
    }

    fun simulateOutboundRequest() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            showToast("Simulating Alt+V from PC...", true)
            val reqId = java.util.UUID.randomUUID().toString()
            com.example.service.CrossBoardServerService.showClipboardRequestNotification(
                app,
                reqId,
                "192.168.1.50"
            )
            com.example.service.OverlayNotificationManager.showClipboardConsentPopup(
                context = app,
                requestId = reqId,
                clientIp = "192.168.1.50",
                onAllow = { id -> resolveConsentPrompt(id, true) },
                onDeny = { id -> resolveConsentPrompt(id, false) }
            )
        }
    }

    fun testPushNotificationToServer(
        sampleTitle: String = "CrossBoard Test Notification",
        sampleText: String = "Test notification push from Android phone to desktop server"
    ) {
        viewModelScope.launch {
            val url = _serverUrl.value.trim()
            if (url.isBlank()) {
                showToast("Server URL not configured", false)
                return@launch
            }

            val app = getApplication<Application>()
            val appRepo = AppRepository(app)
            val icon = appRepo.getIconBase64ForPackage(app.packageName)

            val payload = com.example.data.PushNotificationPayload(
                packageName = app.packageName,
                appName = "CrossBoard",
                title = sampleTitle,
                text = sampleText,
                timestamp = System.currentTimeMillis(),
                icon = icon
            )

            showToast("Pushing notification to $url/pushnotification...", true)
            val result = client.pushNotification(url, payload)
            if (result.isSuccess) {
                com.example.service.CrossBoardNotificationListenerService.recordNotification(payload)
                showToast("Notification pushed to desktop", true)
            } else {
                showToast(
                    ServerErrorFormatter.formatThrowable(result.exceptionOrNull(), "Could not push notification"),
                    false
                )
            }
        }
    }

    fun clearSyncHistory() {
        com.example.service.CrossBoardBridgeManager.clearHistory()
        showToast("Sync history cleared", true)
    }

    // ── Remote control operations ─────────────────────────────────────

    fun toggleRemoteControl() {
        if (_isRemoteOpen.value) {
            client.disconnectWs()
            _isRemoteOpen.value = false
            _isImmersiveTrackpad.value = false
        } else {
            _isRemoteOpen.value = true
            client.connectWs(_serverUrl.value)
        }
    }

    fun ensureRemoteConnected() {
        if (wsState.value !is WsState.Connected && wsState.value !is WsState.Connecting) {
            client.connectWs(_serverUrl.value)
        }
    }

    fun setImmersiveTrackpad(enabled: Boolean) {
        _isImmersiveTrackpad.value = enabled
    }

    fun sendKey(key: String) {
        ensureRemoteConnected()
        client.sendKey(key)
    }

    fun sendType(text: String) {
        ensureRemoteConnected()
        client.sendType(text)
    }

    fun sendMouseMove(x: Float, y: Float, scale: Float) {
        ensureRemoteConnected()
        client.sendMouse(x, y, click = false, button = "left", scale = scale)
    }

    fun sendMouseClick(x: Float, y: Float, button: String, scale: Float) {
        ensureRemoteConnected()
        client.sendMouse(x, y, click = true, button = button, scale = scale)
    }

    fun sendScroll(deltaX: Int, deltaY: Int) {
        ensureRemoteConnected()
        client.sendScroll(deltaX, deltaY)
    }

    fun sendHotkey(keys: List<String>) {
        ensureRemoteConnected()
        client.sendHotkey(keys)
    }

    fun setSensitivity(value: Float) {
        _sensitivity.value = value
        prefs.sensitivity = value
    }

    fun setScale(value: Float) {
        _scale.value = value
        prefs.scale = value
    }

    fun setReverseScroll(value: Boolean) {
        _reverseScroll.value = value
        prefs.reverseScroll = value
    }

    fun saveGesture(key: String, combo: String) {
        prefs.saveGesture(key, combo)
        _gestures.value = prefs.getGestures()
    }

    // ── File browser operations ───────────────────────────────────────

    fun browseFolder(folder: String) {
        val target = if (folder.isBlank()) "." else folder
        _currentFolder.value = target
        _filesError.value = null

        if (target == ".") {
            _folderHistory.value = listOf(".")
        } else {
            val history = _folderHistory.value.toMutableList()
            if (history.isEmpty() || history.last() != target) {
                history.add(target)
                _folderHistory.value = history
            }
        }

        viewModelScope.launch {
            _isFilesLoading.value = true
            val res = client.listFiles(_serverUrl.value, target)
            _isFilesLoading.value = false
            if (res.isSuccess) {
                val items = res.getOrDefault(emptyList())
                _fileList.value = items
                _filesError.value = null
            } else {
                val errMsg = ServerErrorFormatter.formatThrowable(res.exceptionOrNull(), "Could not load files")
                _filesError.value = errMsg
                showToast(errMsg, false)
            }
        }
    }

    fun navigateBackFolder() {
        val history = _folderHistory.value.toMutableList()
        if (history.size > 1) {
            history.removeAt(history.lastIndex)
            _folderHistory.value = history
            val prev = history.last()
            _currentFolder.value = prev
            _filesError.value = null

            viewModelScope.launch {
                _isFilesLoading.value = true
                val res = client.listFiles(_serverUrl.value, prev)
                _isFilesLoading.value = false
                if (res.isSuccess) {
                    _fileList.value = res.getOrDefault(emptyList())
                    _filesError.value = null
                } else {
                    val errMsg = ServerErrorFormatter.formatThrowable(res.exceptionOrNull(), "Could not load files")
                    _filesError.value = errMsg
                    showToast(errMsg, false)
                }
            }
        }
    }

    fun downloadFile(item: FileItem) {
        if (_isDownloadingFile.value) {
            showToast("Another download is in progress", false)
            return
        }
        viewModelScope.launch {
            _isDownloadingFile.value = true
            val safeName = sanitizeFileName(item.name)
            showToast("Downloading $safeName...", true)
            try {
                val app = getApplication<Application>()
                val url = _serverUrl.value
                val downloadResult = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    downloadToPublicDownloadsQ(app, url, item.path, safeName)
                } else {
                    val downloadDir = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: app.cacheDir
                    val destFile = File(downloadDir, safeName)
                    client.downloadFile(url, item.path, destFile).map { "Saved to ${destFile.name}" }
                }

                if (downloadResult.isSuccess) {
                    showToast(downloadResult.getOrDefault("Saved to Downloads/$safeName"), true)
                } else {
                    showToast(
                        ServerErrorFormatter.formatThrowable(downloadResult.exceptionOrNull(), "Download failed"),
                        false
                    )
                }
            } catch (e: Exception) {
                showToast(ServerErrorFormatter.formatThrowable(e, "Download failed"), false)
            } finally {
                _isDownloadingFile.value = false
            }
        }
    }

    private suspend fun downloadToPublicDownloadsQ(
        app: Application,
        baseUrl: String,
        relativePath: String,
        safeName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val resolver = app.contentResolver
        val ext = safeName.substringAfterLast('.', "").lowercase()
        val mimeType = if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        } else {
            "application/octet-stream"
        }

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/CrossBoard")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext Result.failure(IllegalStateException("Unable to create file in Downloads"))

        try {
            val streamResult = resolver.openOutputStream(itemUri)?.use { out ->
                client.downloadFileToStream(baseUrl, relativePath, out)
            } ?: Result.failure(IllegalStateException("Unable to open Downloads output stream"))

            if (streamResult.isSuccess) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(itemUri, doneValues, null, null)
                Result.success("Saved to Downloads/CrossBoard/$safeName")
            } else {
                resolver.delete(itemUri, null, null)
                Result.failure(streamResult.exceptionOrNull() ?: IllegalStateException("Download failed"))
            }
        } catch (e: Exception) {
            try {
                resolver.delete(itemUri, null, null)
            } catch (_: Exception) {}
            Result.failure(e)
        }
    }

    fun uploadFileUri(uri: Uri, folder: String) {
        uploadFileUris(listOf(uri), folder)
    }

    fun uploadFileUris(uris: List<Uri>, folder: String) {
        if (uris.isEmpty()) return
        if (_isUploadingFile.value) {
            showToast("Upload already in progress", false)
            return
        }
        viewModelScope.launch {
            _isUploadingFile.value = true
            val app = getApplication<Application>()
            val total = uris.size
            var successCount = 0
            var lastError: String? = null
            var lastUploadedName = ""

            try {
                for ((index, uri) in uris.withIndex()) {
                    var tempFile: File? = null
                    try {
                        _uploadProgressText.value = if (total > 1) {
                            "Uploading ${index + 1}/$total..."
                        } else {
                            "Uploading..."
                        }
                        val (displayName, mimeType, copiedFile) = withContext(Dispatchers.IO) {
                            val rawName = resolveDisplayName(app, uri)
                                ?: "upload_${System.currentTimeMillis()}_${index + 1}"
                            val safeName = sanitizeFileName(rawName)
                            val detectedMime = app.contentResolver.getType(uri) ?: "application/octet-stream"
                            val scratchFile = File(app.cacheDir, "cb_upload_${System.currentTimeMillis()}_${index}_$safeName")
                            val input = app.contentResolver.openInputStream(uri)
                                ?: throw IllegalStateException("Unable to open selected file")
                            input.use { src ->
                                FileOutputStream(scratchFile).use { dst ->
                                    src.copyTo(dst)
                                }
                            }
                            Triple(safeName, detectedMime, scratchFile)
                        }
                        tempFile = copiedFile
                        if (total == 1) {
                            showToast("Uploading $displayName...", true)
                        }
                        val res = client.uploadFile(
                            baseUrl = _serverUrl.value,
                            file = copiedFile,
                            folder = folder,
                            mimeType = mimeType,
                            displayName = displayName
                        )
                        if (res.isSuccess) {
                            successCount++
                            lastUploadedName = displayName
                        } else {
                            lastError = ServerErrorFormatter.formatThrowable(res.exceptionOrNull(), "Upload failed")
                        }
                    } catch (e: Exception) {
                        lastError = ServerErrorFormatter.formatThrowable(e, "Upload failed")
                    } finally {
                        withContext(Dispatchers.IO) {
                            try {
                                tempFile?.delete()
                            } catch (_: Exception) {}
                        }
                    }
                }

                when {
                    successCount == total && total == 1 -> {
                        showToast("Uploaded $lastUploadedName", true)
                        browseFolder(folder)
                    }
                    successCount == total -> {
                        showToast("Uploaded $successCount files", true)
                        browseFolder(folder)
                    }
                    successCount > 0 -> {
                        val failed = total - successCount
                        showToast("Uploaded $successCount/$total files ($failed failed)", false)
                        browseFolder(folder)
                    }
                    else -> {
                        showToast(lastError ?: "Upload failed", false)
                    }
                }
            } finally {
                _uploadProgressText.value = null
                _isUploadingFile.value = false
            }
        }
    }

    fun uploadFile(file: File, folder: String) {
        viewModelScope.launch {
            _isUploadingFile.value = true
            try {
                showToast("Uploading ${file.name}...", true)
                val res = client.uploadFile(_serverUrl.value, file, folder)
                if (res.isSuccess) {
                    showToast("File uploaded successfully", true)
                    browseFolder(folder)
                } else {
                    showToast(
                        ServerErrorFormatter.formatThrowable(res.exceptionOrNull(), "Upload failed"),
                        false
                    )
                }
            } finally {
                _isUploadingFile.value = false
            }
        }
    }

    private fun resolveDisplayName(app: Application, uri: Uri): String? {
        var name: String? = null
        try {
            val projection = arrayOf(OpenableColumns.DISPLAY_NAME)
            app.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        name = cursor.getString(idx)
                    }
                }
            }
        } catch (_: Exception) {}
        return name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment
    }

    private fun sanitizeFileName(raw: String): String {
        val leaf = raw
            .replace('\\', '/')
            .substringAfterLast('/')
            .substringAfterLast(':')
            .replace(Regex("[\\u0000-\\u001F<>\"|?*]"), "_")
            .trim()
        return leaf.ifBlank { "file_${System.currentTimeMillis()}" }
    }

    // ── Remote Cast & App Launching (/cast/*) ───────────────────────────

    fun openCastDialog() {
        _isCastDialogOpen.value = true
        syncAppsInfoToServer()
    }

    fun closeCastDialog() {
        _isCastDialogOpen.value = false
    }

    fun syncAppsInfoToServer() {
        viewModelScope.launch {
            _isSyncingAppsInfo.value = true
            _isLoadingApps.value = _appList.value.isEmpty()
            val url = _serverUrl.value

            val apps = withContext(Dispatchers.IO) {
                appRepo.listApps(withIcons = true)
            }
            _appList.value = apps
            _isLoadingApps.value = false

            val json = withContext(Dispatchers.IO) {
                appRepo.listJson(withIcons = true)
            }

            val sendRes = client.sendDeviceApps(url, json)
            _isSyncingAppsInfo.value = false

            if (sendRes.isSuccess) {
                Log.d("CrossBoardVM", "Apps info successfully synced to /device-apps")
            } else {
                val err = sendRes.exceptionOrNull()?.message ?: ""
                Log.w("CrossBoardVM", "Failed posting device-apps: $err")
            }
        }
    }

    fun setScreenOff(enabled: Boolean) {
        prefs.castScreenOff = enabled
        _screenOff.value = enabled
    }

    fun dismissAdbDialog() {
        _isAdbDialogVisible.value = false
        _adbDialogMessage.value = null
    }

    fun castScreen(screenOff: Boolean = _screenOff.value) {
        viewModelScope.launch {
            val url = _serverUrl.value
            val res = client.castScreen(url, screenOff)
            if (res.isSuccess) {
                _isCastingActive.value = true
                val suffix = if (screenOff) " (screen off)" else ""
                showToast("Casting screen$suffix", true)
            } else {
                val err = res.exceptionOrNull()
                if (err is AdbNotConnectedException || ServerErrorFormatter.isAdbConnectionIssue(err?.message.orEmpty())) {
                    _adbDialogMessage.value = ServerErrorFormatter.formatThrowable(
                        err,
                        "Phone is not connected to your PC via ADB."
                    )
                    _isAdbDialogVisible.value = true
                } else {
                    showToast(ServerErrorFormatter.formatThrowable(err, "Could not start screen cast"), false)
                }
            }
        }
    }

    fun castApp(
        packageName: String,
        appName: String,
        screenOff: Boolean = _screenOff.value,
        isPortrait: Boolean = true
    ) {
        viewModelScope.launch {
            val url = _serverUrl.value
            val res = client.castApp(url, packageName, screenOff, isPortrait)
            if (res.isSuccess) {
                _isCastingActive.value = true
                val orient = if (isPortrait) "Portrait" else "Landscape"
                val suffix = if (screenOff) " · screen off" else ""
                showToast("Casting $appName ($orient$suffix)", true)
            } else {
                val err = res.exceptionOrNull()
                if (err is AdbNotConnectedException || ServerErrorFormatter.isAdbConnectionIssue(err?.message.orEmpty())) {
                    _adbDialogMessage.value = ServerErrorFormatter.formatThrowable(
                        err,
                        "Phone is not connected to your PC via ADB."
                    )
                    _isAdbDialogVisible.value = true
                } else {
                    showToast(ServerErrorFormatter.formatThrowable(err, "Could not cast $appName"), false)
                }
            }
        }
    }

    fun stopCast() {
        viewModelScope.launch {
            val url = _serverUrl.value
            client.stopCast(url)
            _isCastingActive.value = false
            showToast("Cast stopped", true)
        }
    }

    fun shutdownForExit() {
        healthPollingJob?.cancel()
        subnetScanJob?.cancel()
        networkCallback?.let { cb ->
            try {
                val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(cb)
            } catch (_: Exception) {}
        }
        networkCallback = null
        client.disconnectWs()
    }

    override fun onCleared() {
        super.onCleared()
        shutdownForExit()
    }
}
