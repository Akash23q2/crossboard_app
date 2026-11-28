package com.example.network

import android.content.Context
import android.os.Build
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

object NetworkUtils {

    /**
     * Resolves the device's local IPv4 address on the active Wi-Fi / Ethernet interface.
     */
    fun getLocalIpAddress(context: Context? = null): String {
        try {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            var fallbackIp: String? = null

            for (intf in interfaces) {
                if (intf.isLoopback || !intf.isUp) continue
                val addrs = Collections.list(intf.inetAddresses)
                for (addr in addrs) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val host = addr.hostAddress ?: continue
                        // Prioritize Wi-Fi (wlan) or Ethernet (eth) interfaces
                        val name = intf.name.lowercase()
                        if (name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("ap") || name.startsWith("en")) {
                            return host
                        }
                        if (fallbackIp == null) {
                            fallbackIp = host
                        }
                    }
                }
            }
            if (fallbackIp != null) return fallbackIp
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return "127.0.0.1"
    }

    /**
     * Checks whether an IPv4 address is strictly within RFC-1918 private LAN ranges
     * (10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16), excluding loopback and link-local addresses.
     */
    fun isPrivateIpv4(ip: String): Boolean {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val (a, b, _, _) = octets
        return when {
            a == 10 -> true
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            else -> false
        }
    }

    /**
     * Extracts the /24 subnet prefix (e.g. "192.168.1") for the active private LAN IPv4 address.
     */
    fun getLocalSubnetPrefix(context: Context? = null): String? {
        val localIp = getLocalIpAddress(context)
        if (!isPrivateIpv4(localIp)) return null
        val parts = localIp.split('.')
        return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}" else null
    }

    fun getDeviceDisplayName(): String {
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        return buildString {
            if (manufacturer.isNotEmpty() && !model.startsWith(manufacturer, ignoreCase = true)) {
                append(manufacturer).append(' ')
            }
            append(model.ifEmpty { "Android Device" })
        }.trim()
    }
}
