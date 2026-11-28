package com.example.data

sealed interface WsState {
    data object Disconnected : WsState
    data object Connecting : WsState
    data object Connected : WsState
    data class Error(val message: String) : WsState
}

enum class HealthStatus {
    UNKNOWN,
    ONLINE,
    ERROR,
    UNREACHABLE
}

data class ServerHealth(
    val status: HealthStatus = HealthStatus.UNKNOWN,
    val platform: String = "",
    val lastChecked: Long = 0L,
    val message: String = "checking..."
)

data class FileItem(
    val name: String,
    val isDirectory: Boolean,
    val path: String
)

data class TrackpadFeedback(
    val title: String,
    val detail: String,
    val timestamp: Long = System.currentTimeMillis()
)

enum class SyncDirection {
    INBOUND_FROM_PC,  // PC pressed Alt+C -> POST /postclipboard
    OUTBOUND_TO_PC    // PC pressed Alt+V -> GET /getclipboard
}

enum class SyncStatus {
    SUCCESS,
    DENIED,
    TIMEOUT,
    FAILED
}

data class ClipboardSyncLog(
    val id: String = java.util.UUID.randomUUID().toString(),
    val direction: SyncDirection,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val status: SyncStatus = SyncStatus.SUCCESS,
    val note: String = ""
)

data class DeviceServerState(
    val isRunning: Boolean = false,
    val port: Int = 80,
    val localIp: String = ""
)

data class PushNotificationPayload(
    val id: String = java.util.UUID.randomUUID().toString(),
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val subText: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val icon: String = "",
    val isClearable: Boolean = true
)

data class PairingResult(
    val token: String,
    val version: Int? = null,
    val pairId: String? = null,
    val message: String = "Paired successfully"
)

data class PairingSessionState(
    val isPaired: Boolean = false,
    val tokenVersion: Int? = null,
    val pairId: String? = null,
    val isPairing: Boolean = false,
    val errorMessage: String? = null,
    val wasRevoked: Boolean = false,
    val promptMessage: String? = null
)

data class DiscoveredServer(
    val ip: String,
    val port: Int,
    val url: String = "http://$ip:$port",
    val name: String = "CrossBoard Server",
    val platform: String = "",
    val discoveryMethod: String = "LAN",
    val isPaired: Boolean = false,
    val accessDenied: Boolean = false
)

data class SubnetScanState(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val totalCount: Int = 254,
    val targetPort: Int = 8080,
    val discoveredServers: List<DiscoveredServer> = emptyList(),
    val errorMessage: String? = null,
    val hasCompletedOnce: Boolean = false
)
