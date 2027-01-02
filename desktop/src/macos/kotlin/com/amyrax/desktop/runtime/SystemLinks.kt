package com.amyrax.desktop.runtime

import android.net.LinkAddress
import java.io.File
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.nio.channels.DatagramChannel

internal fun systemLinks(): LinkSource = MacLinks()

private class MacLinks : LinkSource {
    // A connected UDP socket selects the system route without sending a packet.
    private fun source(target: String) = runCatching {
        DatagramChannel.open().use {
            it.connect(InetSocketAddress(target, 53))
            (it.localAddress as InetSocketAddress).address
        }
    }.getOrNull()

    override fun fingerprint(): InetAddress? = source("192.0.2.1") ?: source("2001:db8::1")

    private val wifi by lazy {
        runCatching {
            val process = ProcessBuilder("/usr/sbin/networksetup", "-listallhardwareports").start()
            val lines = process.inputStream.bufferedReader().readLines()
            process.waitFor()
            lines.dropWhile { !it.endsWith(": Wi-Fi") }.getOrNull(1)?.substringAfter("Device: ")
        }.getOrNull()
    }

    override fun read(): LinkState? {
        val local = fingerprint() ?: return null
        val adapter = NetworkInterface.getByInetAddress(local) ?: return null
        val addresses = adapter.interfaceAddresses.map { LinkAddress(it.address, it.networkPrefixLength.toInt()) }
        val servers = runCatching { File("/etc/resolv.conf").readLines() }.getOrDefault(emptyList())
            .mapNotNull { line -> DNS.find(line)?.groupValues?.get(1)?.let { runCatching { InetAddress.getByName(it) }.getOrNull() } }
        return LinkState(
            adapter = adapter.index.toLong(), index = adapter.index, name = adapter.name,
            kind = if (adapter.name == wifi) LinkKind.WIFI else LinkKind.ETHERNET,
            tunnel = adapter.isPointToPoint || adapter.name.startsWith("utun"),
            addresses = addresses, dns = servers, mtu = adapter.mtu, networkId = local.hostAddress,
            source4 = addresses.firstNotNullOfOrNull { it.address as? Inet4Address },
            source6 = addresses.firstNotNullOfOrNull { (it.address as? Inet6Address)?.takeUnless { ip -> ip.isLinkLocalAddress } },
        )
    }

    private companion object {
        val DNS = Regex("""^\s*nameserver\s+([0-9a-fA-F.:]+)(?:\s|$)""")
    }
}
