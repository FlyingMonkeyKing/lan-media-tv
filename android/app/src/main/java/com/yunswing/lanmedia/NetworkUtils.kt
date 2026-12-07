package com.yunswing.lanmedia

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {
    /** Prefer Wi‑Fi / Ethernet IPv4; skip loopback and link-local. */
    fun lanIpv4Addresses(): List<String> {
        val results = mutableListOf<String>()
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return results
        for (iface in interfaces) {
            if (!iface.isUp || iface.isLoopback) continue
            for (addr in iface.inetAddresses) {
                if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                    results.add(addr.hostAddress ?: continue)
                }
            }
        }
        return results.distinct()
    }

    fun preferredLanIp(): String? {
        val all = lanIpv4Addresses()
        return all.firstOrNull { it.startsWith("192.168.") }
            ?: all.firstOrNull { it.startsWith("10.") }
            ?: all.firstOrNull { it.startsWith("172.") }
            ?: all.firstOrNull()
    }
}
