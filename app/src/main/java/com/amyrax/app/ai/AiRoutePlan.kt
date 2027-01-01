package com.amyrax.app.ai

import com.amyrax.app.mci.MciEdge
import com.amyrax.app.profiles.ProxyProfile

data class AiRoutePlan(
    val profile: ProxyProfile,
    val edge: MciEdge,
    val domains: List<String> = AiRouteDomains.RULES,
) {
    val isUsable: Boolean
        get() = domains.isNotEmpty() && profile.id.isNotBlank()
}
