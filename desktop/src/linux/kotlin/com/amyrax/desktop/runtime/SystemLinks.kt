package com.amyrax.desktop.runtime

import android.net.LinkAddress
import com.amyrax.desktop.net.underlay.SocketTie
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.nio.channels.DatagramChannel
import java.util.concurrent.TimeUnit

internal fun systemLinks(): LinkSource = SystemLinks()

/** The network below the tunnel, read from the kernel; NetworkManager adds the name and the DNS servers. */
internal class SystemLinks(private val otherTunnels: OtherTunnels = OtherTunnels()) : LinkSource {
    internal data class Route(val name: String, val gateway: InetAddress?, val metric: Long)

    private data class Way(val index: Int, val name: String, val gateway: InetAddress?, val source: InetAddress?, val vpn: Boolean)

    private data class Fingerprint(val way: Way, val gatewayMac: String?)

    override fun fingerprint(): Any? = way()?.let { Fingerprint(it, mac(it)) }

    override fun read(): LinkState? {
        val way = way() ?: return null
        val adapter = NetworkInterface.getByName(way.name) ?: return null
        val addresses = adapter.interfaceAddresses.map { LinkAddress(it.address, it.networkPrefixLength.toInt()) }
        val facts = NetworkManager.facts(way.name)
        return LinkState(
            adapter = way.index.toLong(),
            name = way.name,
            kind = when {
                facts?.type == "wifi" || kind(way.name) == "wlan" -> LinkKind.WIFI
                facts?.type in setOf("gsm", "cdma") || kind(way.name) == "wwan" -> LinkKind.CELLULAR
                else -> LinkKind.ETHERNET
            },
            tunnel = way.vpn,
            gateway = way.gateway,
            gatewayMac = mac(way),
            networkName = facts?.name,
            networkId = facts?.id,
            addresses = addresses,
            dns = facts?.dns?.ifEmpty { null } ?: resolvers(),
            mtu = runCatching { adapter.mtu }.getOrDefault(0),
            downKbps = speed(way.name),
            upKbps = speed(way.name),
            metered = facts?.metered ?: false,
            index = way.index,
            source4 = addresses.firstNotNullOfOrNull { entry -> (entry.address as? Inet4Address)?.takeIf { way.source !is Inet4Address || it == way.source } },
            source6 = addresses.firstNotNullOfOrNull { entry -> (entry.address as? Inet6Address)?.takeIf(::isGlobal) }?.takeIf { hasDefault6(way.name) },
            type = type(way.name),
            otherVpn = way.vpn,
        )
    }

    /** What the kernel would use now. When that is our own tunnel, what it uses without it. */
    private fun way(): Way? {
        otherTunnels.leading()?.let(NetworkInterface::getByName)?.let { tunnel ->
            return wayOf(tunnel, tunnel.interfaceAddresses.map { it.address }.firstOrNull { it is Inet4Address })
        }
        val now = chosen(TARGET4) ?: chosen(TARGET6)
        if (now != null && !isOurs(now.first.name)) return wayOf(now.first, now.second)
        val below = defaults4().filterNot { isOurs(it.name) }.minByOrNull { it.metric }
            ?: defaults6().filterNot { isOurs(it.name) }.minByOrNull { it.metric } ?: return null
        val adapter = NetworkInterface.getByName(below.name) ?: return null
        return wayOf(adapter, (chosen(TARGET4, adapter.index) ?: chosen(TARGET6, adapter.index))?.second)
    }

    private fun wayOf(adapter: NetworkInterface, source: InetAddress?): Way {
        val gateway = (defaults4() + defaults6()).filter { it.name == adapter.name }.minByOrNull { it.metric }?.gateway
        return Way(adapter.index, adapter.name, gateway, source, isVpn(adapter.name))
    }

    /** Asks the kernel for the way to an address; nothing is sent. */
    private fun chosen(target: InetAddress, only: Int? = null): Pair<NetworkInterface, InetAddress>? = try {
        DatagramChannel.open().use { channel ->
            only?.let { SocketTie.tie(channel, it) }
            channel.connect(InetSocketAddress(target, 53))
            val source = (channel.localAddress as InetSocketAddress).address
            NetworkInterface.getByInetAddress(source)?.takeUnless { it.isLoopback }?.let { it to source }
        }
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    private fun defaults4() = runCatching { File("/proc/net/route").readLines() }.getOrDefault(emptyList()).mapNotNull(::default4)

    private fun defaults6() = runCatching { File("/proc/net/ipv6_route").readLines() }.getOrDefault(emptyList()).mapNotNull(::default6)

    private fun hasDefault6(name: String) = defaults6().any { it.name == name }

    private fun isGlobal(address: Inet6Address) = !address.isLinkLocalAddress && !address.isLoopbackAddress && address.address[0].toInt() and 0xfe != 0xfc

    /** Only IPv4 routers are listed in a file; without it a network counts as the same one longer. */
    private fun mac(way: Way): String? {
        val gateway = (way.gateway as? Inet4Address)?.hostAddress ?: return null
        val lines = runCatching { File("/proc/net/arp").readLines() }.getOrDefault(emptyList())
        return lines.map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { it.size >= 6 && it[0] == gateway && it[5] == way.name }?.get(3)?.takeIf { it != "00:00:00:00:00:00" }
    }

    internal companion object {
        private val TARGET4: InetAddress = InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, 1))
        private val TARGET6: InetAddress = InetAddress.getByName("2001:db8::1")
        private const val ETHERNET = 1
        private const val PPP = 512
        private const val UP = 1

        fun isOurs(name: String) = name == SocketTie.TUNNEL_NAME

        fun default4(line: String): Route? {
            val words = line.trim().split(Regex("\\s+"))
            if (words.size < 8 || words[1] != "00000000" || words[7] != "00000000" || (words[3].toIntOrNull(16) ?: 0) and UP == 0) return null
            val gateway = words[2].chunked(2).reversed().map { it.toInt(16).toByte() }.toByteArray()
            return Route(words[0], InetAddress.getByAddress(gateway).takeUnless { it.isAnyLocalAddress }, words[6].toLongOrNull() ?: 0)
        }

        fun default6(line: String): Route? {
            val words = line.trim().split(Regex("\\s+"))
            if (words.size < 10 || words[0].any { it != '0' } || words[1] != "00" || words[9] == "lo") return null
            val gateway = words[4].chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            return Route(words[9], InetAddress.getByAddress(gateway).takeUnless { it.isAnyLocalAddress }, words[5].toLongOrNull(16) ?: 0)
        }

        private fun about(name: String, file: String) = runCatching { File("/sys/class/net/$name/$file").readText().trim() }.getOrNull()

        private fun type(name: String) = about(name, "type")?.toIntOrNull() ?: ETHERNET

        private fun kind(name: String) = about(name, "uevent")?.lines()?.firstOrNull { it.startsWith("DEVTYPE=") }?.substringAfter('=')

        /** Tunnel adapters have no wire; the dial-in of a home line has none either and is still the real network. */
        fun isVpn(name: String): Boolean {
            if (File("/sys/class/net/$name/tun_flags").exists() || kind(name) == "wireguard") return true
            return type(name).let { it != ETHERNET && it != PPP } && kind(name) != "wwan"
        }

        private fun speed(name: String): Int = about(name, "speed")?.toIntOrNull()?.takeIf { it > 0 }?.times(1_000) ?: 0

        /** Without NetworkManager. A server on this computer only passes questions on, maybe into the tunnel. */
        fun resolvers(files: List<File> = listOf(File("/run/systemd/resolve/resolv.conf"), File("/etc/resolv.conf"))): List<InetAddress> =
            files.firstNotNullOfOrNull { file ->
                runCatching { file.readLines() }.getOrDefault(emptyList())
                    .filter { it.trim().startsWith("nameserver") }
                    .mapNotNull { line -> runCatching { InetAddress.getByName(line.trim().split(Regex("\\s+"))[1]) }.getOrNull() }
                    .filterNot { it.isLoopbackAddress || it.hostAddress.startsWith("198.18.") }.ifEmpty { null }
            }.orEmpty()
    }
}

/**
 * Some VPN programs mark packets instead of changing the usual way, and the kernel then names the real adapter when it is
 * asked. What gives them away is a tunnel adapter with a default route in a table of its own.
 */
internal class OtherTunnels(
    private val present: () -> List<String> = ::presentTunnels,
    private val defaults: () -> Set<String> = ::adaptersWithDefault,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private var seen: List<String> = emptyList()
    private var found: String? = null
    private var looks = 0
    private var lookedAt = 0L

    /** Looks only when a tunnel comes or goes, and a few times more, because its routes come a little later. */
    @Synchronized
    fun leading(): String? {
        val now = present()
        if (now != seen) {
            seen = now
            found = null
            looks = 0
        }
        if (now.isEmpty() || found != null || looks >= LOOKS || looks > 0 && clock() - lookedAt < PAUSE_MS) return found
        looks++
        lookedAt = clock()
        val leading = defaults()
        found = now.firstOrNull { it in leading }
        return found
    }

    companion object {
        private const val LOOKS = 8
        private const val PAUSE_MS = 900L

        private fun presentTunnels(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { !it.isLoopback && !SystemLinks.isOurs(it.name) && SystemLinks.isVpn(it.name) && it.isUp }.map { it.name }.sorted()
        }.getOrDefault(emptyList())

        private fun adaptersWithDefault(): Set<String> = listOf("-4", "-6").flatMapTo(HashSet()) { family ->
            try {
                val process = ProcessBuilder("ip", family, "route", "show", "table", "all", "default").redirectError(ProcessBuilder.Redirect.DISCARD).start()
                process.outputStream.close()
                adaptersIn(process.inputStream.bufferedReader().readText())
            } catch (_: IOException) {
                emptySet()
            }
        }

        fun adaptersIn(routes: String): Set<String> =
            routes.lines().filter { it.startsWith("default ") }.mapNotNullTo(HashSet()) { Regex(" dev (\\S+)").find(it)?.groupValues?.get(1) }
    }
}

internal class NetworkFacts(val type: String, val id: String?, val name: String?, val metered: Boolean, val dns: List<InetAddress>)

internal object NetworkManager {
    private const val FIELDS = "GENERAL.TYPE,GENERAL.CON-UUID,GENERAL.CONNECTION,GENERAL.METERED,IP4.DNS,IP6.DNS"

    @Volatile
    private var missing = false

    fun facts(adapter: String): NetworkFacts? {
        if (missing) return null
        val text = try {
            val process = ProcessBuilder("nmcli", "-t", "-e", "no", "-f", FIELDS, "device", "show", adapter)
                .redirectError(ProcessBuilder.Redirect.DISCARD).apply { environment()["LC_ALL"] = "C" }.start()
            process.outputStream.close()
            val text = process.inputStream.bufferedReader().readText()
            if (!process.waitFor(4, TimeUnit.SECONDS)) process.destroyForcibly()
            text
        } catch (_: IOException) {
            missing = true
            return null
        }
        return read(text)
    }

    fun read(text: String): NetworkFacts? {
        val lines = text.lines().filter { ':' in it }.map { it.substringBefore(':') to it.substringAfter(':').trim() }
        fun one(name: String) = lines.firstOrNull { it.first == name }?.second?.ifEmpty { null }
        val type = one("GENERAL.TYPE") ?: return null
        val dns = lines.filter { it.first.startsWith("IP4.DNS") || it.first.startsWith("IP6.DNS") }
            .mapNotNull { runCatching { InetAddress.getByName(it.second) }.getOrNull() }
        return NetworkFacts(type, one("GENERAL.CON-UUID"), one("GENERAL.CONNECTION"), one("GENERAL.METERED").orEmpty().startsWith("yes"), dns)
    }
}
