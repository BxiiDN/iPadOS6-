package com.bxiidn.ipados6.core.engine

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address
import java.net.InetAddress

/**
 * Name lookups for oneios-tool on the tablet. The tool is a static Android binary: bionic's static libc has no netd
 * client, so its getaddrinfo finds nothing. Its resolver (iPadOS6's patch, engine/oneios-ipad/apply.py) then takes
 * ONEIOS_HOSTS, the addresses of the hosts it needs as Android resolved them for the app, and ONEIOS_DNS, the active
 * network's DNS servers as Android reports them, for any other name (an AEA archive's key service, say).
 */
object NetEnv {
    private val HOSTS = listOf("updates.cdn-apple.com", "appldnld.apple.com", "wkms-public.apple.com", "github.com", "objects.githubusercontent.com")

    fun of(context: Context): Map<String, String> {
        val env = HashMap<String, String>()
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val dns = runCatching { cm?.getLinkProperties(cm.activeNetwork)?.dnsServers }.getOrNull().orEmpty()
            .mapNotNull { it.hostAddress?.substringBefore('%') }
        if (dns.isNotEmpty()) env["ONEIOS_DNS"] = dns.joinToString(",")
        val hosts = HOSTS.mapNotNull { h ->
            runCatching { InetAddress.getAllByName(h).filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress } }
                .getOrNull()?.takeIf { it.isNotEmpty() }?.let { "$h=${it.joinToString(",")}" }
        }
        if (hosts.isNotEmpty()) env["ONEIOS_HOSTS"] = hosts.joinToString(";")
        return env
    }
}
