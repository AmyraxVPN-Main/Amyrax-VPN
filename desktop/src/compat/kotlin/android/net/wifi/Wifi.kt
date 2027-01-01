package android.net.wifi

import com.amyrax.desktop.runtime.DesktopNetworks

class WifiInfo internal constructor(name: String?) {
    val ssid: String = if (name.isNullOrBlank()) "<unknown ssid>" else "\"$name\""
}

class WifiManager internal constructor(private val networks: DesktopNetworks) {
    val connectionInfo: WifiInfo get() = networks.wifiInfo() ?: WifiInfo(null)
}
