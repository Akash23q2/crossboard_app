package com.example.network

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketException
import java.nio.charset.StandardCharsets

/**
 * Lightweight UDP discovery responder running on the Android app (port 45454)
 * so CrossBoard desktop servers can discover this phone on the local subnet,
 * verify the stored pairing JWT, and automatically update the phone's dynamic IP.
 *
 * Replies are strictly sent via unicast back to RFC-1918 private LAN senders only.
 */
class UdpDiscoveryResponder(
    private val getListeningPort: () -> Int,
    private val getAuthToken: () -> String? = { null },
    private val getDeviceName: () -> String = { NetworkUtils.getDeviceDisplayName() }
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var socket: DatagramSocket? = null
    private var listenJob: Job? = null

    val isRunning: Boolean
        get() = socket != null && socket?.isClosed == false

    @Synchronized
    fun start(udpPort: Int = SubnetScanner.DISCOVERY_UDP_PORT) {
        if (isRunning) return
        stop()

        try {
            val dgSocket = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress("0.0.0.0", udpPort))
            }
            socket = dgSocket

            listenJob = scope.launch {
                val buffer = ByteArray(1024)
                Log.d(TAG, "Listening for CrossBoard UDP discovery probes on port $udpPort")
                while (isActive && !dgSocket.isClosed) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        dgSocket.receive(packet)
                        val senderAddr = packet.address ?: continue
                        val senderIp = senderAddr.hostAddress ?: continue
                        if (!NetworkUtils.isPrivateIpv4(senderIp)) continue

                        val raw = String(packet.data, 0, packet.length, StandardCharsets.UTF_8).trim()
                        if (!shouldRespondToProbe(raw)) continue

                        val storedJwt = getAuthToken()?.trim().orEmpty()
                        val hasJwt = storedJwt.isNotEmpty()

                        val replyJson = JSONObject().apply {
                            put("status", "ok")
                            put("app", "CrossBoard")
                            put("role", "client")
                            put("platform", "android")
                            put("device_name", getDeviceName())
                            put("is_app", true)
                            put("listening_port", getListeningPort())
                            put("paired", hasJwt)
                            put("token", storedJwt)
                            if (hasJwt) {
                                put("token_type", "Bearer")
                            }
                        }.toString()

                        val replyBytes = replyJson.toByteArray(StandardCharsets.UTF_8)
                        val replyPacket = DatagramPacket(
                            replyBytes,
                            replyBytes.size,
                            senderAddr,
                            packet.port
                        )
                        dgSocket.send(replyPacket)
                    } catch (_: SocketException) {
                        break
                    } catch (e: Exception) {
                        if (isActive) {
                            Log.w(TAG, "UDP discovery listener error: ${e.message}")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not bind UDP discovery responder on port $udpPort: ${e.message}")
            stop()
        }
    }

    @Synchronized
    fun stop() {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
        listenJob?.cancel()
        listenJob = null
    }

    private fun shouldRespondToProbe(raw: String): Boolean {
        if (raw.isEmpty()) return false
        if (raw.equals(SubnetScanner.DISCOVERY_MAGIC, ignoreCase = true)) {
            return true
        }
        if (!raw.startsWith("{")) return false
        return try {
            val json = JSONObject(raw)
            val type = json.optString("type", "")
            val magic = json.optString("magic", "")
            val isDiscover = type.equals("crossboard_discover", ignoreCase = true) ||
                magic.equals(SubnetScanner.DISCOVERY_MAGIC, ignoreCase = true)
            if (!isDiscover) return false

            // Ignore client-to-client probes so Android phones don't reply to themselves
            val role = json.optString("role", "").lowercase()
            role != "client"
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val TAG = "UdpDiscoveryResponder"
    }
}
