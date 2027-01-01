package com.amyrax.desktop.runtime

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.security.keystore.DesktopKeyStoreProvider
import android.util.Log
import com.amyrax.desktop.net.SocksUrls
import com.amyrax.app.engine.EngineModeStore
import com.amyrax.app.logging.CrashReportStore
import com.amyrax.app.ui.theme.AppThemeStore
import com.amyrax.app.update.UpdateWatch
import java.io.File
import java.io.IOException
import libv2ray.XrayEnvironment

data class DesktopNotification(val id: Int, val title: String, val text: String)

class DataFolderException(val folder: File) : IOException("The data folder cannot be written to: $folder")

object DesktopRuntime {
    private val lock = Any()
    private var base: DesktopContext? = null
    private var application: Application? = null
    private val shown = LinkedHashMap<Int, DesktopNotification>()
    private val logFile by lazy { AppLogFile().apply { follow() } }

    var notifications: ((DesktopNotification?) -> Unit)? = null
        set(value) {
            field = value
            tell()
        }

    @Volatile
    var onCloseRequested: (() -> Unit)? = null

    fun start(dataDir: File, programDir: File): Context = synchronized(lock) {
        System.setProperty("http.keepAlive", "false")
        SocksUrls.install()
        val data = dataDir.absoluteFile
        application?.let { running ->
            if (base?.dataDir == data) return running
            stop()
        }
        data.mkdirs()
        if (!canWriteIn(data)) throw DataFolderException(data)
        Log.writeTo(File(data, "logs"))
        DesktopKeyStoreProvider.install(File(data, "keystore"))
        Application().also {
            val context = DesktopContext(it, data, programDir.absoluteFile)
            it.attach(context)
            base = context
            application = it
        }
    }

    fun startApp(dataDir: File, programDir: File): Context = start(dataDir, programDir).also {
        logFile
        XrayEnvironment.setAssetFolder(it.filesDir)
        CrashReportStore.install(it as Application)
        AppThemeStore.get(it)
        EngineModeStore.get(it)
        UpdateWatch.get(it).start()
    }

    fun flush(): Boolean = synchronized(lock) { base }?.flushPreferences() ?: true

    fun stop(closeLog: Boolean = true): Unit = synchronized(lock) {
        base?.flushPreferences()
        base?.close()
        base = null
        application = null
        synchronized(shown) { shown.clear() }
        if (closeLog) Log.writeTo(null)
    }

    private fun canWriteIn(folder: File): Boolean =
        runCatching { File.createTempFile("amyrax", ".tmp", folder).delete() }.isSuccess

    internal fun publish(notification: DesktopNotification) {
        synchronized(shown) {
            shown.remove(notification.id)
            shown[notification.id] = notification
        }
        tell()
    }

    internal fun withdraw(id: Int) {
        if (synchronized(shown) { shown.remove(id) } != null) tell()
    }

    internal fun requestClose() {
        onMain { onCloseRequested?.invoke() }
    }

    private fun tell() = onMain {
        notifications?.invoke(synchronized(shown) { shown.values.lastOrNull() })
    }

    private fun onMain(block: () -> Unit) {
        Handler(Looper.getMainLooper()).post(block)
    }
}
