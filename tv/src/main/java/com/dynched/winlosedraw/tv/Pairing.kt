package com.dynched.winlosedraw.tv

import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * QR pairing content. The TV shows this in its QR code; the phone app scans
 * it and connects to the address inside:
 *
 *     guesstures://192.168.1.20:45678
 */
object Pairing {

    const val SCHEME = "guesstures://"

    fun qrContent(host: String, port: Int): String = "$SCHEME$host:$port"

    /** IPv4 addresses of this TV on local networks, Wi-Fi / Ethernet first. */
    fun localIpv4(): List<String> {
        val result = ArrayList<String>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return result
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback) continue
                val name = ni.name ?: ""
                val found = ArrayList<String>()
                val addresses = ni.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        addr.hostAddress?.let { found.add(it) }
                    }
                }
                // Wi-Fi and Ethernet are the normal paths; put them before
                // cellular or VPN addresses.
                if (name.startsWith("wlan") || name.startsWith("eth")) {
                    result.addAll(0, found)
                } else {
                    result.addAll(found)
                }
            }
        } catch (_: Exception) {
        }
        return result
    }
}
