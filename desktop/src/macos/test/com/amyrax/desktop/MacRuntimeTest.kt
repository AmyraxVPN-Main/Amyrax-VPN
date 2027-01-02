package com.amyrax.desktop

import com.amyrax.app.engine.direct.DirectNative
import com.amyrax.app.engine.pow.AetherNative
import com.amyrax.app.platform.PlatformFeatures
import com.amyrax.app.smart.SmartCatalog
import com.amyrax.app.smart.SmartGoal
import com.amyrax.app.smart.SmartPolicy
import com.amyrax.app.smart.SmartRouteKind
import com.amyrax.app.smart.SmartTarget
import com.amyrax.desktop.net.ProxyFront
import com.amyrax.desktop.shell.AppFolders
import com.amyrax.desktop.system.OwnPrograms
import libv2ray.Libv2ray
import libv2ray.LoopbackPorts
import libv2ray.XrayProcess
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class MacRuntimeTest {
    private val runtime = File(System.getProperty("amyrax.runtime"))

    @Test fun proxyOnly() {
        assertFalse(PlatformFeatures.PER_APP_ROUTING)
        assertFalse(PlatformFeatures.WHOLE_COMPUTER)
        val catalog = SmartCatalog(openVpn = PlatformFeatures.OPENVPN_EXITS)
        val choices = SmartPolicy.candidates(SmartTarget.Automatic, SmartGoal.MORE_SITES, catalog)
        assertTrue(choices.isNotEmpty())
        assertFalse(choices.any { it.kind in setOf(SmartRouteKind.DIRECT_RISEUP, SmartRouteKind.TOR_RISEUP) })
    }

    @Test fun nativePrograms() {
        val folders = AppFolders.find(property = { if (it == "compose.application.resources.dir") runtime.path else System.getProperty(it) })
        assertEquals(emptyList<String>(), folders.missing())
        assertTrue(AetherNative.available)
        assertFalse(AetherNative.isRunning())
        assertFalse(DirectNative.isRunning())
        val helper = ProcessBuilder(runtime.resolve("amyrax-proxy").path, "--self-test").start()
        assertEquals(0, helper.waitFor())
    }

    @Test fun localRequestThroughXray() {
        val saved = Libv2ray.program
        Libv2ray.program = { runtime.resolve(OwnPrograms.XRAY) }
        try {
            val port = LoopbackPorts.free()
            val config = """{"inbounds":[{"listen":"127.0.0.1","port":$port,"protocol":"socks"}],"outbounds":[{"protocol":"freedom"}]}"""
            val engine = XrayProcess.start(config) { _, _ -> }
            try {
                engine.awaitStarted()
                ProxyFront(isBlocked = { false }).use { front ->
                    front.open(0)
                    front.attach(port)
                    ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                        server.soTimeout = 5000
                        Socket("127.0.0.1", front.port).use { client ->
                            client.soTimeout = 5000
                            val address = "127.0.0.1:${server.localPort}"
                            client.getOutputStream().write("GET http://$address/test HTTP/1.1\r\nHost: $address\r\n\r\n".toByteArray())
                            server.accept().use { peer ->
                                peer.soTimeout = 5000
                                assertEquals("GET /test HTTP/1.1", peer.getInputStream().bufferedReader().readLine())
                                peer.getOutputStream().write("HTTP/1.1 204 No Content\r\n\r\n".toByteArray())
                                assertEquals("HTTP/1.1 204 No Content", client.getInputStream().bufferedReader().readLine())
                            }
                        }
                    }
                }
            } finally { engine.stop() }
        } finally { Libv2ray.program = saved }
    }
}
