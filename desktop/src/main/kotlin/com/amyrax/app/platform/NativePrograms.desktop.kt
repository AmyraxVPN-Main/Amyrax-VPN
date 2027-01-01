package com.amyrax.app.platform

import android.content.Context
import com.amyrax.desktop.system.OwnPrograms
import java.io.File

internal object NativePrograms {
    private val names = mapOf(
        "libxray.so" to OwnPrograms.XRAY,
        "libtor.so" to OwnPrograms.TOR,
        "libwebtunnel.so" to OwnPrograms.PLUGIN,
        "libbyedpi.so" to OwnPrograms.BYEDPI,
        "libovpnexec.so" to OwnPrograms.OPENVPN,
        "libopenvpn.so" to OwnPrograms.OPENVPN,
    )

    fun file(context: Context, library: String): File =
        OwnPrograms.file(File(context.applicationInfo.nativeLibraryDir), names[library] ?: error("No program for $library"))
}
