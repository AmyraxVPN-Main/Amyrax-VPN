package com.amyrax.desktop.system

/** The files of a release that are for this system: `AmyraxVPN-1.0.0-<suffix>.<type>`, the first type there is. */
internal object OwnPackage {
    const val SUFFIX = "windows-x64"
    val TYPES = listOf("msi", "exe", "zip")
}
