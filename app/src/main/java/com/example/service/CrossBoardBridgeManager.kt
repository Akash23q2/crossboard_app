package com.example.service

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.example.data.ClipboardSyncLog
import com.example.data.DeviceServerState
import com.example.data.PreferencesManager
import com.example.data.SyncDirection
import com.example.data.SyncStatus
import com.example.network.CrossBoardClient
import com.example.network.DeviceHttpServer
import com.example.network.NetworkUtils
import com.example.network.UdpDiscoveryResponder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class ClipboardConsentPrompt(
    val requestId: String,
    val clientIp: String,
    val timestamp: Long = System.currentTimeMillis()
)

object CrossBoardBridgeManager {

    private const val TAG = "CrossBoardBridge"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // Pending requests from incoming GET /getclipboard
    private val pendingRequests = ConcurrentHashMap<String, CompletableDeferred<String>>()

    private val _serverState = MutableStateFlow(DeviceServerState())
    val serverState: StateFlow<DeviceServerState> = _serverState.asStateFlow()

    private val _syncHistory = MutableStateFlow<List<ClipboardSyncLog>>(emptyList())
    val syncHistory: StateFlow<List<ClipboardSyncLog>> = _syncHistory.asStateFlow()

    private val _activePrompt = MutableStateFlow<ClipboardConsentPrompt?>(null)
    val activePrompt: StateFlow<ClipboardConsentPrompt?> = _activePrompt.asStateFlow()

    private val _exitAppEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val exitAppEvents: SharedFlow<Unit> = _exitAppEvents.asSharedFlow()

    private val _isServerConnected = MutableStateFlow(false)
    val isServerConnected: StateFlow<Boolean> = _isServerConnected.asStateFlow()

    @Volatile
    var isExitRequested: Boolean = false
        private set

    @Volatile
    private var lastConnectedServerUrl: String? = null

    @Volatile
    private var lastExternalHealthUpdateMs: Long = 0L

    private var backgroundHealthJob: Job? = null
    private var bgHealthClient: CrossBoardClient? = null

    fun resetExitState() {
        isExitRequested = false
    }

    fun requestAppExit() {
        isExitRequested = true
        stopServer()
        _exitAppEvents.tryEmit(Unit)
    }

    @Synchronized
    fun updateServerConnectionState(
        connected: Boolean,
        serverUrl: String? = null,
        fromExternalPoll: Boolean = false
    ) {
        if (fromExternalPoll) {
            lastExternalHealthUpdateMs = System.currentTimeMillis()
        }
        val wasConnected = _isServerConnected.value
        val previousUrl = lastConnectedServerUrl
        val normalizedUrl = serverUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }

        _isServerConnected.value = connected

        val app = appContext
        if (connected) {
            lastConnectedServerUrl = normalizedUrl ?: previousUrl
            val isNewServer = normalizedUrl != null && previousUrl != null && normalizedUrl != previousUrl
            if (!wasConnected || isNewServer) {
                app?.let { CrossBoardServerService.notifyServerConnected(it, normalizedUrl) }
            }
        } else if (wasConnected) {
            app?.let { CrossBoardServerService.dismissServerConnectedNotification(it) }
        }

        if (wasConnected != connected) {
            app?.let { CrossBoardServerService.refreshNotification(it) }
        }
    }

    private var httpServer: DeviceHttpServer? = null
    private var udpResponder: UdpDiscoveryResponder? = null
    private var appContext: Context? = null
    private var prefs: PreferencesManager? = null
    private var appRepo: com.example.data.AppRepository? = null

    fun initialize(context: Context) {
        val app = context.applicationContext
        appContext = app
        prefs = PreferencesManager(app)
        appRepo = com.example.data.AppRepository(app)

        val localIp = NetworkUtils.getLocalIpAddress(app)
        val port = prefs?.devicePort ?: 80

        val currentlyRunning = httpServer?.isRunning == true
        val activePort = if (currentlyRunning) _serverState.value.port else port

        _serverState.value = DeviceServerState(
            isRunning = currentlyRunning,
            port = activePort,
            localIp = localIp
        )
    }

    fun updatePort(port: Int) {
        val p = prefs ?: return
        p.devicePort = port
        _serverState.value = _serverState.value.copy(port = port)
        startServer(port)
        appContext?.let { CrossBoardServerService.start(it) }
    }

    fun refreshNetworkIp() {
        val app = appContext ?: return
        val localIp = NetworkUtils.getLocalIpAddress(app)
        _serverState.value = _serverState.value.copy(localIp = localIp)
    }

    @Synchronized
    fun startServer(port: Int = _serverState.value.port): Result<Int> {
        val app = appContext ?: return Result.failure(IllegalStateException("Context not initialized"))

        if (httpServer == null) {
            httpServer = DeviceHttpServer(
                onPostClipboard = { text, clientIp -> handlePostClipboard(app, text, clientIp) },
                onGetClipboardRequested = { clientIp -> handleGetClipboardRequest(app, clientIp) },
                getDeviceIp = { _serverState.value.localIp },
                getAuthToken = { prefs?.getAuthToken() },
                onGetDeviceApps = {
                    appRepo?.listJson(withIcons = true) ?: "[]"
                },
                onPushNotificationReceived = { body, clientIp ->
                    handleInboundPushNotification(app, body, clientIp)
                },
                onGetNotificationHistory = {
                    val list = CrossBoardNotificationListenerService.recentPushedNotifications.value
                    val arr = org.json.JSONArray()
                    for (item in list) {
                        arr.put(org.json.JSONObject().apply {
                            put("id", item.id)
                            put("package", item.packageName)
                            put("app_name", item.appName)
                            put("title", item.title)
                            put("text", item.text)
                            put("timestamp", item.timestamp)
                        })
                    }
                    arr.toString()
                }
            )
        }

        val result = httpServer!!.start(port)
        if (result.isSuccess) {
            val actualPort = result.getOrThrow()
            val localIp = NetworkUtils.getLocalIpAddress(app)
            _serverState.value = _serverState.value.copy(
                isRunning = true,
                port = actualPort,
                localIp = localIp
            )
            if (udpResponder == null) {
                udpResponder = UdpDiscoveryResponder(
                    getListeningPort = { _serverState.value.port },
                    getAuthToken = { prefs?.getAuthToken() }
                )
            }
            udpResponder?.start()
            startBackgroundHealthMonitor()
            Log.d(TAG, "Bridge server running on port $actualPort")
        } else {
            _serverState.value = _serverState.value.copy(isRunning = false)
        }
        return result
    }

    private fun startBackgroundHealthMonitor() {
        if (backgroundHealthJob?.isActive == true) return
        if (bgHealthClient == null) {
            bgHealthClient = CrossBoardClient(tokenProvider = { prefs?.getAuthToken() })
        }
        backgroundHealthJob = scope.launch {
            delay(2_000L)
            while (isActive && !isExitRequested) {
                val recentlyCheckedByUi = (System.currentTimeMillis() - lastExternalHealthUpdateMs) < 10_000L
                if (!recentlyCheckedByUi) {
                    val targetUrl = prefs?.serverUrl?.trim().orEmpty()
                    if (targetUrl.isNotEmpty()) {
                        val result = bgHealthClient?.checkHealth(targetUrl)
                        updateServerConnectionState(
                            connected = result?.isSuccess == true,
                            serverUrl = targetUrl,
                            fromExternalPoll = false
                        )
                    } else {
                        updateServerConnectionState(connected = false, serverUrl = null, fromExternalPoll = false)
                    }
                }
                delay(12_000L)
            }
        }
    }

    @Synchronized
    fun stopServer() {
        backgroundHealthJob?.cancel()
        backgroundHealthJob = null
        _isServerConnected.value = false
        lastConnectedServerUrl = null
        udpResponder?.stop()
        udpResponder = null
        httpServer?.stop()
        httpServer = null
        _serverState.value = _serverState.value.copy(isRunning = false)
        // Clear all pending requests
        pendingRequests.forEach { (_, deferred) ->
            deferred.complete("")
        }
        pendingRequests.clear()
        _activePrompt.value = null
    }

    // ── Handle Inbound POST /postclipboard (PC -> Phone) ─────────────

    private fun handlePostClipboard(context: Context, content: String, clientIp: String): Boolean {
        return try {
            mainHandler.post {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = ClipData.newPlainText("CrossBoard", content)
                clipboard.setPrimaryClip(clip)

                val preview = if (content.length > 50) content.take(50) + "…" else content
                try {
                    Toast.makeText(context, "CrossBoard: Copied from PC: \"$preview\"", Toast.LENGTH_SHORT).show()
                } catch (ignored: Exception) {}
            }

            // Log history
            addLog(
                ClipboardSyncLog(
                    direction = SyncDirection.INBOUND_FROM_PC,
                    content = content,
                    status = SyncStatus.SUCCESS,
                    note = "Received via POST /postclipboard from $clientIp"
                )
            )

            // Update persistent service notification with brief feedback
            CrossBoardServerService.notifyClipboardUpdated(context, content)

            // Trigger floating popup notification directly on screen over any app
            OverlayNotificationManager.showClipboardReceivedPopup(
                context = context,
                clipboardContent = content,
                clientIp = clientIp
            )

            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to copy to Android clipboard: ${e.message}")
            addLog(
                ClipboardSyncLog(
                    direction = SyncDirection.INBOUND_FROM_PC,
                    content = content,
                    status = SyncStatus.FAILED,
                    note = com.example.network.ServerErrorFormatter.formatThrowable(
                        e,
                        "Could not update clipboard"
                    )
                )
            )
            false
        }
    }

    private fun handleInboundPushNotification(context: Context, body: String, clientIp: String): Boolean {
        return try {
            val json = org.json.JSONObject(body)
            val title = json.optString("title", "Incoming Alert")
            val text = json.optString("text", json.optString("message", ""))
            val appName = json.optString("app_name", json.optString("appName", "CrossBoard"))
            val icon = json.optString("icon", "")

            CrossBoardNotificationListenerService.recordNotification(
                com.example.data.PushNotificationPayload(
                    packageName = json.optString("package", json.optString("package_name", "com.crossboard.remote")),
                    appName = appName,
                    title = title,
                    text = text,
                    icon = icon
                )
            )

            OverlayNotificationManager.showClipboardReceivedPopup(
                context = context,
                clipboardContent = "[$appName] $title: $text",
                clientIp = clientIp
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed handling push notification: ${e.message}")
            false
        }
    }

    // ── Handle Outbound GET /getclipboard (Phone -> PC) ──────────────

    private suspend fun handleGetClipboardRequest(context: Context, clientIp: String): String {
        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<String>()
        pendingRequests[requestId] = deferred

        // Present in-app dialog and heads-up notification
        _activePrompt.value = ClipboardConsentPrompt(requestId, clientIp)
        CrossBoardServerService.showClipboardRequestNotification(context, requestId, clientIp)

        // Show floating consent popup directly on screen over any app
        OverlayNotificationManager.showClipboardConsentPopup(
            context = context,
            requestId = requestId,
            clientIp = clientIp,
            onAllow = { reqId ->
                try {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val text = if (clipboard.hasPrimaryClip()) {
                        val clip = clipboard.primaryClip
                        if (clip != null && clip.itemCount > 0) {
                            clip.getItemAt(0).coerceToText(context)?.toString() ?: ""
                        } else ""
                    } else ""

                    if (text.isNotEmpty()) {
                        resolveRequest(reqId, text)
                    } else {
                        val intent = Intent(context, com.example.ui.TransparentClipboardReaderActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(com.example.ui.TransparentClipboardReaderActivity.EXTRA_REQUEST_ID, reqId)
                        }
                        context.startActivity(intent)
                    }
                } catch (e: Exception) {
                    val intent = Intent(context, com.example.ui.TransparentClipboardReaderActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra(com.example.ui.TransparentClipboardReaderActivity.EXTRA_REQUEST_ID, reqId)
                    }
                    context.startActivity(intent)
                }
            },
            onDeny = { reqId ->
                resolveRequest(reqId, "")
            }
        )

        return try {
            // Wait up to 25 seconds for user consent
            val response = withTimeoutOrNull(25000L) {
                deferred.await()
            }

            if (response != null) {
                if (response.isNotEmpty()) {
                    addLog(
                        ClipboardSyncLog(
                            direction = SyncDirection.OUTBOUND_TO_PC,
                            content = response,
                            status = SyncStatus.SUCCESS,
                            note = "Allowed by user for $clientIp"
                        )
                    )
                } else {
                    addLog(
                        ClipboardSyncLog(
                            direction = SyncDirection.OUTBOUND_TO_PC,
                            content = "",
                            status = SyncStatus.DENIED,
                            note = "Denied by user for $clientIp"
                        )
                    )
                }
                response
            } else {
                // Timeout
                Log.w(TAG, "Request $requestId timed out without response")
                addLog(
                    ClipboardSyncLog(
                        direction = SyncDirection.OUTBOUND_TO_PC,
                        content = "",
                        status = SyncStatus.TIMEOUT,
                        note = "Request timed out after 25s for $clientIp"
                    )
                )
                ""
            }
        } finally {
            pendingRequests.remove(requestId)
            if (_activePrompt.value?.requestId == requestId) {
                _activePrompt.value = null
            }
            CrossBoardServerService.dismissClipboardRequestNotification(context, requestId)
            OverlayNotificationManager.dismissCurrent()
        }
    }

    /**
     * Resolves a pending clipboard request (called by TransparentClipboardReaderActivity, Overlay or ActionReceiver)
     */
    fun resolveRequest(requestId: String, clipboardText: String) {
        val deferred = pendingRequests[requestId]
        if (deferred != null && !deferred.isCompleted) {
            deferred.complete(clipboardText)
        }
        if (_activePrompt.value?.requestId == requestId) {
            _activePrompt.value = null
        }
        OverlayNotificationManager.dismissCurrent()
        appContext?.let {
            CrossBoardServerService.dismissClipboardRequestNotification(it, requestId)
        }
    }

    private fun addLog(log: ClipboardSyncLog) {
        val current = _syncHistory.value.toMutableList()
        current.add(0, log)
        val trimmed = if (current.size > 50) current.take(50) else current
        _syncHistory.value = trimmed
    }

    fun clearHistory() {
        _syncHistory.value = emptyList()
    }
}
