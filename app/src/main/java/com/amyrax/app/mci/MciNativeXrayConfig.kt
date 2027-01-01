package com.amyrax.app.mci

import com.amyrax.app.ai.AiRoutePlan
import com.amyrax.app.profiles.ProxyProfile
import com.amyrax.app.settings.AdvancedSettingsData


internal object MciNativeXrayConfig {
    fun build(
        edge: MciEdge = MciConfig.PRIMARY_EDGE,
        settings: AdvancedSettingsData = AdvancedSettingsData.DEFAULT,
        profile: ProxyProfile = ProxyProfile.ADVANCED_SETTINGS_TEMPLATE,
        runtimeOptions: MciXrayRuntimeOptions = MciXrayRuntimeOptions.DEFAULT,
        aiRoute: AiRoutePlan? = null,
        socksTunPort: Int? = null,
    ): String = MciXrayConfigBuilder.build(
        edge,
        settings,
        profile,
        nativeTun = true,
        runtimeOptions = runtimeOptions,
        aiRoute = aiRoute,
        socksTunPort = socksTunPort,
    )
}
