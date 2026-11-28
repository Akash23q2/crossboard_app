package com.example.network

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets

class DeviceHttpServer(
    private val onPostClipboard: suspend (text: String, clientIp: String) -> Boolean,
    private val onGetClipboardRequested: suspend (clientIp: String) -> String,
    private val getDeviceIp: () -> String,
    private val getAuthToken: () -> String? = { null },
    private val onGetDeviceApps: (suspend () -> String)? = null,
    private val onPushNotificationReceived: (suspend (body: String, clientIp: String) -> Boolean)? = null,
    private val onGetNotificationHistory: (() -> String)? = null
) {

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private val serverScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    val isRunning: Boolean
        get() = serverSocket?.isBound == true && serverSocket?.isClosed == false

    var currentPort: Int = 80
        private set

    fun start(port: Int): Result<Int> {
        if (isRunning && currentPort == port) {
            return Result.success(port)
        }
        stop()

        return try {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress("0.0.0.0", port))
            serverSocket = socket
            currentPort = socket.localPort

            serverJob = serverScope.launch {
                Log.d("DeviceHttpServer", "Listening on port $currentPort (0.0.0.0:$currentPort)")
                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        launch {
                            handleConnection(client)
                        }
                    } catch (e: SocketException) {
                        // Socket closed gracefully
                        break
                    } catch (e: Exception) {
                        if (isActive) {
                            Log.e("DeviceHttpServer", "Error accepting client: ${e.message}")
                        }
                    }
                }
            }

            Result.success(currentPort)
        } catch (e: Exception) {
            Log.e("DeviceHttpServer", "Failed to bind port $port: ${e.message}")
            stop()
            Result.failure(e)
        }
    }

    fun stop() {
        try {
            serverSocket?.close()
        } catch (ignored: Exception) {}
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        Log.d("DeviceHttpServer", "Device HTTP server stopped")
    }

    private suspend fun handleConnection(client: Socket) = withContext(Dispatchers.IO) {
        val clientIp = client.inetAddress?.hostAddress ?: "unknown"
        try {
            client.soTimeout = 30000 // 30s timeout

            val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))
            val output = client.getOutputStream()

            // 1. Read Request Line
            val requestLine = reader.readLine()
            if (requestLine.isNullOrBlank()) {
                client.close()
                return@withContext
            }

            val parts = requestLine.trim().split(" ")
            if (parts.size < 2) {
                sendResponse(output, 400, "Bad Request", "text/plain", "Invalid HTTP request line")
                client.close()
                return@withContext
            }

            val method = parts[0].uppercase()
            val rawPath = parts[1]
            val path = rawPath.substringBefore('?')

            // 2. Read Headers
            var contentLength = 0
            var contentType = ""
            var headerLine = reader.readLine()
            while (!headerLine.isNullOrEmpty()) {
                val colonIdx = headerLine.indexOf(':')
                if (colonIdx > 0) {
                    val headerName = headerLine.substring(0, colonIdx).trim().lowercase()
                    val headerVal = headerLine.substring(colonIdx + 1).trim()
                    if (headerName == "content-length") {
                        contentLength = headerVal.toIntOrNull() ?: 0
                    } else if (headerName == "content-type") {
                        contentType = headerVal
                    }
                }
                headerLine = reader.readLine()
            }

            // 3. Read Body if present
            val body = if (contentLength > 0) {
                val charBuffer = CharArray(contentLength)
                var totalRead = 0
                while (totalRead < contentLength) {
                    val read = reader.read(charBuffer, totalRead, contentLength - totalRead)
                    if (read == -1) break
                    totalRead += read
                }
                String(charBuffer, 0, totalRead)
            } else {
                ""
            }

            Log.d("DeviceHttpServer", "Incoming $method $path from $clientIp (${body.length} chars)")

            // 4. Handle Endpoints
            when {
                // Preflight CORS
                method == "OPTIONS" -> {
                    sendCorsPreflight(output)
                }

                // POST /postclipboard: PC sent clipboard text (Alt+C)
                method == "POST" && (path == "/postclipboard" || path == "/postclipboard/") -> {
                    val success = onPostClipboard(body, clientIp)
                    if (success) {
                        sendResponse(output, 200, "OK", "text/plain; charset=utf-8", "OK")
                    } else {
                        sendResponse(output, 500, "Internal Error", "text/plain; charset=utf-8", "Failed to update phone clipboard")
                    }
                }

                // GET /getclipboard: PC requesting clipboard text (Alt+V)
                method == "GET" && (path == "/getclipboard" || path == "/getclipboard/") -> {
                    val clipboardText = onGetClipboardRequested(clientIp)
                    sendResponse(output, 200, "OK", "text/plain; charset=utf-8", clipboardText)
                }

                // POST or GET /device-apps: Synchronize or query device apps list
                (path == "/device-apps" || path == "/device-apps/") -> {
                    if (method == "POST") {
                        val responseJson = if (body.isNotBlank() && (body.trim().startsWith("[") || body.trim().startsWith("{"))) {
                            """
                            {
                                "status": "ok",
                                "message": "Device apps received successfully",
                                "bytes_received": ${body.length},
                                "endpoint": "/device-apps"
                            }
                            """.trimIndent()
                        } else {
                            onGetDeviceApps?.invoke() ?: "[]"
                        }
                        sendResponse(output, 200, "OK", "application/json; charset=utf-8", responseJson)
                    } else if (method == "GET") {
                        val appsJson = onGetDeviceApps?.invoke() ?: "[]"
                        sendResponse(output, 200, "OK", "application/json; charset=utf-8", appsJson)
                    } else {
                        sendResponse(output, 405, "Method Not Allowed", "text/plain", "Use GET or POST")
                    }
                }

                // POST or GET /pushnotification: Inbound push notification from server or query
                (path == "/pushnotification" || path == "/pushnotification/") -> {
                    if (method == "POST") {
                        val success = onPushNotificationReceived?.invoke(body, clientIp) ?: true
                        val responseJson = if (success) {
                            """
                            {
                                "status": "ok",
                                "message": "Notification received successfully",
                                "endpoint": "/pushnotification"
                            }
                            """.trimIndent()
                        } else {
                            """{"status":"error","message":"Failed to process notification"}"""
                        }
                        sendResponse(output, 200, "OK", "application/json; charset=utf-8", responseJson)
                    } else if (method == "GET") {
                        val historyJson = onGetNotificationHistory?.invoke() ?: "[]"
                        sendResponse(output, 200, "OK", "application/json; charset=utf-8", historyJson)
                    } else {
                        sendResponse(output, 405, "Method Not Allowed", "text/plain", "Use POST or GET")
                    }
                }

                // Subnet Discovery endpoint (PC -> Phone HTTP subnet scan)
                (method == "GET" || method == "POST") && (path == "/discover" || path == "/discover/") -> {
                    val isLocalRequester = NetworkUtils.isPrivateIpv4(clientIp) ||
                        clientIp == "127.0.0.1" ||
                        clientIp == "::1"
                    val storedJwt = if (isLocalRequester) getAuthToken()?.trim().orEmpty() else ""
                    val hasJwt = storedJwt.isNotEmpty()

                    val json = org.json.JSONObject().apply {
                        put("status", "ok")
                        put("app", "CrossBoard")
                        put("role", "client")
                        put("platform", "android")
                        put("device_name", NetworkUtils.getDeviceDisplayName())
                        put("is_app", true)
                        put("listening_port", currentPort)
                        put("paired", hasJwt)
                        put("token", storedJwt)
                        if (hasJwt) {
                            put("token_type", "Bearer")
                        }
                    }.toString()
                    sendResponse(output, 200, "OK", "application/json; charset=utf-8", json)
                }

                // Health & Identification
                method == "GET" && (path == "/health" || path == "/" || path == "/device/info") -> {
                    val ip = getDeviceIp()
                    val deviceName = org.json.JSONObject.quote(NetworkUtils.getDeviceDisplayName())
                    val json = """
                        {
                            "status": "ok",
                            "app": "CrossBoard",
                            "role": "client",
                            "platform": "android",
                            "device_name": $deviceName,
                            "is_app": true,
                            "device_ip": "$ip",
                            "listening_port": $currentPort
                        }
                    """.trimIndent()
                    sendResponse(output, 200, "OK", "application/json; charset=utf-8", json)
                }

                else -> {
                    sendResponse(output, 404, "Not Found", "text/plain", "Endpoint not found: $path")
                }
            }

        } catch (e: Exception) {
            Log.w("DeviceHttpServer", "Error handling request from $clientIp: ${e.message}")
        } finally {
            try {
                client.close()
            } catch (ignored: Exception) {}
        }
    }

    private fun sendCorsPreflight(output: OutputStream) {
        val raw = StringBuilder()
            .append("HTTP/1.1 204 No Content\r\n")
            .append("Access-Control-Allow-Origin: *\r\n")
            .append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            .append("Access-Control-Allow-Headers: Content-Type, Authorization, is_app, X-Is-App\r\n")
            .append("Connection: close\r\n\r\n")
            .toString()
        output.write(raw.toByteArray(StandardCharsets.UTF_8))
        output.flush()
    }

    private fun sendResponse(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        contentType: String,
        body: String
    ) {
        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
        val header = StringBuilder()
            .append("HTTP/1.1 $statusCode $statusText\r\n")
            .append("Content-Type: $contentType\r\n")
            .append("Content-Length: ${bodyBytes.size}\r\n")
            .append("Access-Control-Allow-Origin: *\r\n")
            .append("Connection: close\r\n\r\n")
            .toString()

        output.write(header.toByteArray(StandardCharsets.UTF_8))
        if (bodyBytes.isNotEmpty()) {
            output.write(bodyBytes)
        }
        output.flush()
    }
}
