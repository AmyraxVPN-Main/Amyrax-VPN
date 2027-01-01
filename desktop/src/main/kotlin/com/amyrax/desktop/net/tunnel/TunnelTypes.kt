package com.amyrax.desktop.net.tunnel

import com.amyrax.desktop.system.OwnPrograms
import java.util.Locale

internal enum class TunnelProblem {
    DENIED,

    NO_ADMIN,

    MISSING,

    BLOCKED,

    OTHER_VPN,

    NO_TRAFFIC,

    LOST,

    FAILED,
}

internal data class TunnelOrder(val socksPort: Int, val udp: UdpWay, val own: List<String>, val split: Split = Split())

internal enum class SplitMode(val word: String) { ALL("all"), EXCEPT("except"), ONLY("only") }

internal data class Split(val mode: SplitMode = SplitMode.ALL, val apps: List<String> = emptyList()) {
    fun normalised(): Split {
        val full = apps.filter(::isProgram)
        if (mode == SplitMode.ALL || full.isEmpty()) return Split()
        // The helper does not tell small letters from capitals.
        return Split(mode, full.sortedWith(compareBy({ it.lowercase(Locale.ROOT) }, { it })).distinctBy { it.lowercase(Locale.ROOT) })
    }

    companion object {
        /** Something the helper can compare with a running program. */
        fun isProgram(path: String) = OwnPrograms.isProgram(path)
    }
}

internal enum class UdpWay(val word: String) { OFF("off"), ASSOCIATE("udp") }

internal enum class CheckResult {
    GOOD,

    NO_PAGE,

    ELSEWHERE,
}

internal sealed interface TunnelResult {
    data object Up : TunnelResult

    data object Cancelled : TunnelResult

    data class Failed(val problem: TunnelProblem) : TunnelResult
}

internal interface TunnelControl : AutoCloseable {
    val ready: Boolean

    val splits: Boolean get() = false

    fun launch(): TunnelProblem?

    fun start(order: TunnelOrder, cancelled: () -> Boolean): TunnelResult

    fun check(seconds: Int, cancelled: () -> Boolean): CheckResult

    fun hold(split: Split? = null, cancelled: () -> Boolean = { false }): Boolean

    fun flow(order: TunnelOrder, cancelled: () -> Boolean = { false }): Boolean

    fun stop()
}
