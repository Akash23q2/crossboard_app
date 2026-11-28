package com.example.network

import android.content.Context
import android.util.Log
import com.example.data.DiscoveredServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Dual-layer LAN discovery for finding CrossBoard PC servers on the local Wi-Fi subnet:
 * 1) Instant UDP broadcast probe on port 45454 (~700ms) followed by unicast HTTP /discover
 *    verification with the stored JWT so the server can recognize the paired phone & update its IP.
 * 2) Bounded parallel /24 HTTP sweep probing GET /discover on the target port (~2-3s).
 *
 * Strictly confined to private RFC-1918 local IPv4 subnets. Never broadcasts JWTs over UDP broadcast.
 */
object SubnetScanner {

    private const val TAG = "SubnetScanner"
    const val DISCOVERY_UDP_PORT = 45454
    const val DISCOVERY_MAGIC = "CROSSBOARD_DISCOVER_V1"
    const val DEFAULT_SERVER_PORT = 8080

    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(450, TimeUnit.MILLISECONDS)
            .readTimeout(650, TimeUnit.MILLISECONDS)
            .writeTimeout(450, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .build()
    }

    suspend fun scanSubnet(
        context: Context? = null,
        targetPort: Int = DEFAULT_SERVER_PORT,
        authToken: String? = null,
        listeningPort: Int = 80,
        onProgress: (scanned: Int, total: Int) -> Unit = { _, _ -> },
        onServerFound: (DiscoveredServer) -> Unit
    ): Result<List<DiscoveredServer>> = withContext(Dispatchers.IO) {
        val safePort = targetPort.coerceIn(1, 65535)
        val localIp = NetworkUtils.getLocalIpAddress(context)
        val subnetPrefix = NetworkUtils.getLocalSubnetPrefix(context)
        val cleanJwt = authToken?.trim()?.takeIf { it.isNotEmpty() }

        val discoveredMap = ConcurrentHashMap<String, DiscoveredServer>()

        fun registerFound(server: DiscoveredServer) {
            val key = "${server.ip}:${server.port}"
            if (discoveredMap.putIfAbsent(key, server) == null) {
                onServerFound(server)
            }
        }

        // Phase 1: Fast UDP broadcast discovery (< 750ms).
        // When a server answers UDP, immediately follow up with unicast HTTP GET /discover
        // carrying the stored JWT so the server can verify pairing & update the phone's IP.
        try {
            val udpHits = discoverViaUdp(
                subnetPrefix = subnetPrefix,
                localIp = localIp,
                fallbackPort = safePort,
                hasLocalJwt = cleanJwt != null
            )
            for (udpServer in udpHits) {
                val verified = probeHttpHost(
                    ip = udpServer.ip,
                    port = udpServer.port,
                    authToken = cleanJwt,
                    listeningPort = listeningPort,
                    method = "UDP"
                ) ?: udpServer
                registerFound(verified)
            }
        } catch (e: Exception) {
            Log.d(TAG, "UDP discovery phase skipped/ended: ${e.message}")
        }

        if (subnetPrefix == null) {
            return@withContext if (discoveredMap.isNotEmpty()) {
                Result.success(discoveredMap.values.sortedBy { it.ip })
            } else {
                Result.failure(IllegalStateException("Connect to a local Wi-Fi network to scan your subnet"))
            }
        }

        // Phase 2: Parallel /24 HTTP sweep probing GET /discover on private RFC-1918 hosts
        val hosts = (1..254)
            .map { hostOctet -> "$subnetPrefix.$hostOctet" }
            .filter { ip -> ip != localIp && NetworkUtils.isPrivateIpv4(ip) }

        val total = hosts.size
        val completed = AtomicInteger(0)
        val semaphore = Semaphore(48)

        onProgress(0, total)

        coroutineScope {
            hosts.map { ip ->
                async(Dispatchers.IO) {
                    if (!isActive) return@async
                    semaphore.withPermit {
                        if (!isActive) return@withPermit
                        if (!discoveredMap.containsKey("$ip:$safePort")) {
                            probeHttpHost(
                                ip = ip,
                                port = safePort,
                                authToken = cleanJwt,
                                listeningPort = listeningPort,
                                method = "LAN"
                            )?.let { registerFound(it) }
                        }
                        val count = completed.incrementAndGet()
                        if (count % 4 == 0 || count == total) {
                            onProgress(count, total)
                        }
                    }
                }
            }.awaitAll()
        }

        Result.success(discoveredMap.values.sortedBy { it.ip })
    }

    private fun discoverViaUdp(
        subnetPrefix: String?,
        localIp: String,
        fallbackPort: Int,
        hasLocalJwt: Boolean
    ): List<DiscoveredServer> {
        val found = mutableListOf<DiscoveredServer>()
        val seenKeys = mutableSetOf<String>()

        val probeJson = JSONObject().apply {
            put("type", "crossboard_discover")
            put("magic", DISCOVERY_MAGIC)
            put("role", "client")
            put("platform", "android")
        }.toString()
        val payloadBytes = probeJson.toByteArray(StandardCharsets.UTF_8)

        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.soTimeout = 200

            val targets = buildList {
                if (subnetPrefix != null) {
                    add("$subnetPrefix.255")
                }
                add("255.255.255.255")
            }

            for (target in targets) {
                try {
                    val packet = DatagramPacket(
                        payloadBytes,
                        payloadBytes.size,
                        InetAddress.getByName(target),
                        DISCOVERY_UDP_PORT
                    )
                    socket.send(packet)
                } catch (_: Exception) {
                }
            }

            val buffer = ByteArray(2048)
            val deadline = System.currentTimeMillis() + 750L
            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                    val senderIp = packet.address?.hostAddress ?: continue
                    if (senderIp == localIp || !NetworkUtils.isPrivateIpv4(senderIp)) continue
                    val raw = String(packet.data, 0, packet.length, StandardCharsets.UTF_8).trim()
                    val parsed = parseServerAnnouncement(
                        rawJson = raw,
                        ip = senderIp,
                        defaultPort = fallbackPort,
                        method = "UDP",
                        httpStatusCode = 200,
                        hasLocalJwt = hasLocalJwt
                    )
                    if (parsed != null && seenKeys.add("${parsed.ip}:${parsed.port}")) {
                        found.add(parsed)
                    }
                } catch (_: SocketTimeoutException) {
                    // Continue waiting until deadline
                } catch (_: Exception) {
                    break
                }
            }
        }
        return found
    }

    private fun probeHttpHost(
        ip: String,
        port: Int,
        authToken: String?,
        listeningPort: Int,
        method: String
    ): DiscoveredServer? {
        val url = "http://$ip:$port/discover"
        val requestBuilder = Request.Builder()
            .url(url)
            .header("is_app", "true")
            .header("X-Is-App", "true")
            .header("X-Device-Port", listeningPort.toString())
            .header("X-Device-Name", NetworkUtils.getDeviceDisplayName())
            .get()

        if (!authToken.isNullOrBlank()) {
            requestBuilder.header("Authorization", "Bearer $authToken")
        }

        return try {
            probeClient.newCall(requestBuilder.build()).execute().use { response ->
                val code = response.code
                // Accept 2xx (discovered) as well as 401/403 (discovered, but access denied -> prompt to pair)
                if (!response.isSuccessful && code != 401 && code != 403) return null
                val body = response.body?.string()?.trim() ?: return null
                parseServerAnnouncement(
                    rawJson = body,
                    ip = ip,
                    defaultPort = port,
                    method = method,
                    httpStatusCode = code,
                    hasLocalJwt = !authToken.isNullOrBlank()
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseServerAnnouncement(
        rawJson: String,
        ip: String,
        defaultPort: Int,
        method: String,
        httpStatusCode: Int = 200,
        hasLocalJwt: Boolean = false
    ): DiscoveredServer? {
        if (!rawJson.startsWith("{")) return null
        return try {
            val json = JSONObject(rawJson)
            val app = json.optString("app", json.optString("service", "")).trim()
            val isCrossBoardFlag = json.optBoolean("crossboard", false)
            if (!app.equals("CrossBoard", ignoreCase = true) && !isCrossBoardFlag) {
                return null
            }

            // Ignore other Android client devices when searching for PC servers
            val role = json.optString("role", "").trim().lowercase()
            val isAppClient = json.optBoolean("is_app", false)
            if (role == "client" || isAppClient) {
                return null
            }

            val announcedPort = when {
                json.has("port") -> json.optInt("port", defaultPort)
                json.has("listening_port") -> json.optInt("listening_port", defaultPort)
                else -> defaultPort
            }.takeIf { it in 1..65535 } ?: defaultPort

            val name = json.optString("name").takeIf { it.isNotBlank() }
                ?: json.optString("hostname").takeIf { it.isNotBlank() }
                ?: json.optString("device_name").takeIf { it.isNotBlank() }
                ?: "CrossBoard PC"

            val platform = json.optString("platform", "").trim()

            // Determine pairing/authorization status from HTTP code and JSON flags
            val explicitlyDenied = httpStatusCode == 401 ||
                httpStatusCode == 403 ||
                json.optBoolean("access_denied", false) ||
                json.optBoolean("pair_required", false) ||
                (json.has("authorized") && !json.optBoolean("authorized", true)) ||
                (json.has("paired") && !json.optBoolean("paired", true))

            val isPaired = hasLocalJwt && !explicitlyDenied
            val accessDenied = hasLocalJwt && explicitlyDenied

            DiscoveredServer(
                ip = ip,
                port = announcedPort,
                url = "http://$ip:$announcedPort",
                name = name.take(64),
                platform = platform.take(32),
                discoveryMethod = method,
                isPaired = isPaired,
                accessDenied = accessDenied
            )
        } catch (_: Exception) {
            null
        }
    }
}
