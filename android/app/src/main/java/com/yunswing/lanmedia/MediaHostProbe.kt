package com.yunswing.lanmedia

import java.net.Inet4Address
import java.net.NetworkInterface

/** 探测局域网里可用的 MediaDesk（/api/health） */
object MediaHostProbe {
    data class Candidate(val host: String, val port: Int)

    fun findReachable(
        savedHost: String,
        savedPort: Int,
    ): Candidate? {
        val port = if (savedPort > 0) savedPort else BuildConfig.DEFAULT_PORT
        val hosts = linkedSetOf<String>()
        if (savedHost.isNotBlank()) hosts += savedHost.trim()
        hosts += BuildConfig.DEFAULT_HOST
        hosts += "192.168.31.29"
        hosts += "192.168.31.28"
        // 同网段只扫一小段，避免电视上卡太久（单次探测 600ms）
        for (ifaceHost in localIpv4Hosts()) {
            val prefix = ifaceHost.substringBeforeLast('.', missingDelimiterValue = "")
            if (prefix.startsWith("192.168.") || prefix.startsWith("10.")) {
                for (last in listOf(29, 28, 1, 2, 3, 4, 5, 10, 20, 30, 50, 100, 101)) {
                    hosts += "$prefix.$last"
                }
            }
        }
        for (host in hosts) {
            if (LanApi(host, port, connectTimeoutSec = 1, readTimeoutSec = 2).health()) {
                return Candidate(host, port)
            }
        }
        return null
    }

    private fun localIpv4Hosts(): List<String> = buildList {
        runCatching {
            val en = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (en.hasMoreElements()) {
                val nif = en.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val a = addrs.nextElement()
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        add(a.hostAddress ?: continue)
                    }
                }
            }
        }
    }
}
