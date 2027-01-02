package com.amyrax.desktop.system

internal object OwnPackage {
    val SUFFIX = if (System.getProperty("os.arch") == "aarch64") "macos-arm64" else "macos-x64"
    val TYPES = listOf("zip")
}
