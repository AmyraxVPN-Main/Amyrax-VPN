package libv2ray

import com.amyrax.desktop.system.OwnSystem
import java.io.File

object XrayEnvironment {
    internal const val ASSETS = "XRAY_LOCATION_ASSET"

    fun setAssetFolder(folder: File) {
        check(OwnSystem.setenv(ASSETS, folder.absolutePath)) { "The folder of the lists could not be told to the engines" }
    }
}
