package com.amyrax.desktop

import com.amyrax.desktop.shell.AppShell

fun main() {
    System.setProperty("http.keepAlive", "false")
    System.setProperty("sun.awt.noerasebackground", "true")
    AppShell().run()
}
