package com.amyrax.app.vpn

internal data class AdaptiveGateDecision(
    val accepted: Boolean,
    val mode: String,
)

/** Nobody can use a connection on which a page needs this long to begin. */
internal const val UNUSABLE_ANSWER_MS = 7_000L
internal const val SLOW_ANSWER_MS = 3_500L
internal const val GOOD_ANSWER_MS = 1_800L

internal fun decideAdaptiveGate(
    http: ProbeResult,
    dns: DnsProbeResult,
    tun: ProbeResult?,
    score: Int,
    patient: Boolean = true,
): AdaptiveGateDecision {
    val strongHttp = http.succeededTargets >= 2
    val httpWithDns = http.succeededTargets >= 1 && dns.success
    val tunReady = tun == null || tun.success || tun.hasSuccessfulPayload()
    val mode = when {
        strongHttp && dns.success && tunReady -> when {
            tun == null -> "dual-http+dns"
            tun.success -> "dual-http+dns+tun"
            else -> "dual-http+dns+tun-payload"
        }
        strongHttp && tunReady -> when {
            tun == null -> "dual-http+dns-degraded"
            tun.success -> "dual-http+tun+dns-degraded"
            else -> "dual-http+tun-payload+dns-degraded"
        }
        httpWithDns && tunReady -> when {
            tun == null -> "http+dns"
            tun.success -> "http+dns+tun"
            else -> "http+dns+tun-payload"
        }
        else -> "rejected"
    }
    val accepted = when (mode) {
        "dual-http+dns", "dual-http+dns+tun", "dual-http+dns+tun-payload",
        "dual-http+dns-degraded", "dual-http+tun+dns-degraded",
        "dual-http+tun-payload+dns-degraded" -> score >= 65
        "http+dns", "http+dns+tun", "http+dns+tun-payload" -> score >= 45
        else -> false
    }
    val answer = http.latencyMs ?: Long.MAX_VALUE
    val usable = when {
        answer > UNUSABLE_ANSWER_MS -> false
        patient -> true
        // Other servers are still waiting for their turn, so one that barely works is passed over.
        else -> answer <= SLOW_ANSWER_MS && (dns.success || answer <= GOOD_ANSWER_MS)
    }
    return AdaptiveGateDecision(accepted = accepted && usable, mode = if (accepted && !usable) "too-slow" else mode)
}

internal fun isRuntimeControlHealthy(
    proxyMode: Boolean,
    http: ProbeResult,
    dns: DnsProbeResult,
    tun: ProbeResult?,
): Boolean {
    val tunReady = tun == null || tun.success || tun.hasSuccessfulPayload()
    val dnsReady = dns.success || (!proxyMode && http.success && tunReady)
    return http.success && dnsReady && tunReady
}

internal fun isSavedTimeFresh(savedAtMs: Long, nowMs: Long, ttlMs: Long): Boolean =
    savedAtMs > 0L && nowMs - savedAtMs in 0L..ttlMs

internal fun candidateRouteSettleDelayMs(transport: String): Long = when (transport) {
    "cellular" -> 1_500L
    "wifi" -> 750L
    "ethernet" -> 500L
    else -> 1_000L
}

internal fun nextFailureCount(
    previousAtMs: Long,
    previousCount: Int,
    nowMs: Long,
    streakWindowMs: Long,
): Int = if (previousAtMs > 0L && nowMs - previousAtMs in 0L until streakWindowMs) {
    previousCount + 1
} else {
    1
}

internal fun isFailureCoolingDown(
    failedAtMs: Long,
    failureCount: Int,
    nowMs: Long,
    cooldownMs: Long,
    threshold: Int,
): Boolean = failureCount >= threshold &&
    failedAtMs > 0L && nowMs - failedAtMs in 0L until cooldownMs
