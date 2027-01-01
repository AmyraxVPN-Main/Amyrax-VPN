package com.amyrax.desktop.net.tunnel

/** The way to the helper: lines in both directions. */
internal interface HelperLink {
    /** `null` when the other side has gone. */
    fun readLine(): String?

    fun writeLine(text: String, limitMs: Int = 5_000): Boolean

    fun close()
}

internal interface HelperProcess : AutoCloseable {
    val pid: Long

    fun exitCode(): Int?
}

internal sealed interface StartOutcome {
    class Started(val link: HelperLink, val process: HelperProcess) : StartOutcome

    class Refused(val problem: TunnelProblem) : StartOutcome
}
