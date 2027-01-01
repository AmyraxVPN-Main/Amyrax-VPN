package com.amyrax.desktop.net

import com.amyrax.app.logging.AppLogRepository
import com.amyrax.app.logging.LogSource
import java.io.File
import java.io.IOException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** The second way, for when the tunnel cannot be built: the proxy setting of the desktop. */
object SystemProxy : ProxySwitch {
    private const val WATCH_S = 5L

    @Volatile
    var onLost: (() -> Unit)? = null

    @Volatile
    var onBack: (() -> Unit)? = null

    private val desktops: List<ProxySetting> by lazy { listOf(KdeProxy, GnomeProxy).filter { it.isThere } }
    private val worker by lazy { ScheduledThreadPoolExecutor(1) { Thread(it, "proxy-watch").apply { isDaemon = true } } }
    private var saved: SavedProxy? = null
    private var watch: ScheduledFuture<*>? = null
    private var port = 0
    private var lost = false

    @Synchronized
    fun start(@Suppress("UNUSED_PARAMETER") programs: File, data: File) {
        if (System.getProperty("amyrax.systemProxy") == "off") {
            log("the proxy setting stays untouched (test option)")
            return
        }
        saved = SavedProxy(data).also { if (it.bringBack()) log("the proxy setting from before the last connection is back") }
    }

    @Synchronized
    override fun on(port: Int): Boolean {
        val saved = saved ?: return true
        if (desktops.isEmpty()) {
            log("this desktop has no proxy setting the app knows")
            return false
        }
        return try {
            if (this.port == 0) saved.keep(desktops, port)
            desktops.forEach { it.lead(port) }
            this.port = port
            lost = false
            if (watch == null) watch = worker.scheduleWithFixedDelay(::look, WATCH_S, WATCH_S, TimeUnit.SECONDS)
            true
        } catch (error: IOException) {
            log("the proxy setting could not be changed: ${error.message}")
            saved.bringBack()
            false
        }
    }

    @Synchronized
    override fun off(): Boolean {
        watch?.cancel(false)
        watch = null
        if (port == 0) return true
        port = 0
        return saved?.let { !it.isKept || it.bringBack() } ?: true
    }

    fun close() {
        off()
        synchronized(this) { saved?.close() }
    }

    /** A proxy of another program that programs would keep using beside the tunnel. */
    internal fun foreign(): Boolean = synchronized(this) { port == 0 } && desktops.any { it.leadsToThisComputer() }

    private fun look() {
        val changed = synchronized(this) {
            if (port == 0) return
            val leads = desktops.first().leadsTo(port)
            if (leads == !lost) return
            lost = !leads
            leads
        }
        if (changed) onBack?.invoke() else onLost?.invoke()
    }

    private fun log(line: String) = AppLogRepository.info(LogSource.TUN, "[Front] $line")
}

/** Where a desktop keeps its proxy. Values are kept as the text its own tool reads and writes. */
internal interface ProxySetting {
    val isThere: Boolean

    /** The commands that write the values of now again. */
    fun commands(): List<List<String>>

    fun lead(port: Int)

    fun leadsTo(port: Int): Boolean

    fun leadsToThisComputer(): Boolean
}

internal fun runTool(vararg command: String): String {
    val process = ProcessBuilder(*command).redirectErrorStream(true).start()
    process.outputStream.close()
    val text = process.inputStream.bufferedReader().readText()
    if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0) {
        process.destroyForcibly()
        throw IOException("${command.first()}: ${text.trim().take(200)}")
    }
    return text.trim()
}

internal fun findTool(vararg names: String): String? =
    names.firstOrNull { name -> System.getenv("PATH").orEmpty().split(':').any { File(it, name).canExecute() } }

/** KDE Plasma, and the browsers that ask it. */
internal object KdeProxy : ProxySetting {
    private const val GROUP = "Proxy Settings"
    private val KEYS = listOf("ProxyType", "httpProxy", "httpsProxy", "ftpProxy", "socksProxy", "NoProxyFor", "ReversedException")
    private val writer by lazy { findTool("kwriteconfig6", "kwriteconfig5") }
    private val file: File
        get() = File(System.getenv("XDG_CONFIG_HOME")?.takeIf { it.startsWith("/") } ?: "${System.getProperty("user.home")}/.config", "kioslaverc")

    override val isThere: Boolean
        get() = System.getenv("XDG_CURRENT_DESKTOP").orEmpty().contains("KDE", ignoreCase = true) && writer != null

    private fun values(): Map<String, String> {
        val lines = runCatching { file.readLines() }.getOrDefault(emptyList())
        return lines.dropWhile { it.trim() != "[$GROUP]" }.drop(1).takeWhile { !it.trim().startsWith("[") }
            .filter { '=' in it }.associate { it.substringBefore('=').substringBefore('[').trim() to it.substringAfter('=').trim() }
    }

    private fun write(key: String, value: String?) = listOf(writer!!, "--file", "kioslaverc", "--group", GROUP, "--key", key) +
        (if (value == null) listOf("--delete", "") else listOf("--", value))

    override fun commands(): List<List<String>> = values().let { now -> KEYS.map { write(it, now[it]) } } + listOf(TELL)

    override fun lead(port: Int) {
        val ours = mapOf(
            "httpProxy" to "http://127.0.0.1:$port", "httpsProxy" to "http://127.0.0.1:$port", "ftpProxy" to "", "socksProxy" to "",
            "NoProxyFor" to "localhost,127.0.0.0/8,::1,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16", "ReversedException" to "false", "ProxyType" to "1",
        )
        ours.forEach { (key, value) -> runTool(*write(key, value).toTypedArray()) }
        runCatching { runTool(*TELL.toTypedArray()) }
    }

    override fun leadsTo(port: Int) = values().let { it["ProxyType"] == "1" && it["httpsProxy"].orEmpty().trimEnd('/').endsWith("127.0.0.1:$port") }

    override fun leadsToThisComputer(): Boolean = values().let { now ->
        when (now["ProxyType"]) {
            "1" -> listOf("httpProxy", "httpsProxy", "socksProxy").any { key -> isHere(now[key].orEmpty()) }
            "2" -> true
            else -> false
        }
    }

    private fun isHere(address: String) =
        address.substringAfter("://").trim().let { it.startsWith("127.") || it.startsWith("localhost") || it.startsWith("[::1]") }

    private val TELL = listOf("dbus-send", "--type=signal", "/KIO/Scheduler", "org.kde.KIO.Scheduler.reparseSlaveConfiguration", "string:")
}

/** GNOME and the desktops that share its settings; browsers and GTK programs read them on other desktops too. */
internal object GnomeProxy : ProxySetting {
    private const val ROOT = "org.gnome.system.proxy"
    private val KEYS = listOf(
        ROOT to "ignore-hosts", ROOT to "use-same-proxy",
        "$ROOT.http" to "host", "$ROOT.http" to "port", "$ROOT.https" to "host", "$ROOT.https" to "port",
        "$ROOT.ftp" to "host", "$ROOT.ftp" to "port", "$ROOT.socks" to "host", "$ROOT.socks" to "port", ROOT to "mode",
    )

    override val isThere: Boolean by lazy { findTool("gsettings") != null && runCatching { get(ROOT, "mode") }.isSuccess }

    private fun get(schema: String, key: String) = runTool("gsettings", "get", schema, key)

    private fun set(schema: String, key: String, value: String) = listOf("gsettings", "set", schema, key, value)

    override fun commands(): List<List<String>> = KEYS.map { (schema, key) -> set(schema, key, get(schema, key)) }

    override fun lead(port: Int) {
        val ours = listOf("$ROOT.http" to "host", "$ROOT.https" to "host").map { set(it.first, it.second, "'127.0.0.1'") } +
            listOf("$ROOT.http" to "port", "$ROOT.https" to "port").map { set(it.first, it.second, "$port") } +
            listOf(
                set("$ROOT.socks", "host", "''"), set("$ROOT.ftp", "host", "''"),
                set(ROOT, "ignore-hosts", "['localhost', '127.0.0.0/8', '::1', '10.0.0.0/8', '172.16.0.0/12', '192.168.0.0/16']"),
                set(ROOT, "mode", "'manual'"),
            )
        ours.forEach { runTool(*it.toTypedArray()) }
    }

    override fun leadsTo(port: Int) = runCatching {
        get(ROOT, "mode") == "'manual'" && get("$ROOT.https", "host") == "'127.0.0.1'" && get("$ROOT.https", "port") == "$port"
    }.getOrDefault(false)

    override fun leadsToThisComputer(): Boolean = runCatching {
        when (get(ROOT, "mode")) {
            "'manual'" -> listOf("http", "https", "socks").any { get("$ROOT.$it", "host").trim('\'').let { host -> host.startsWith("127.") || host == "localhost" || host == "::1" } }
            "'auto'" -> true
            else -> false
        }
    }.getOrDefault(false)
}
