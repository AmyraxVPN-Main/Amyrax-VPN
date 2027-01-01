package com.amyrax.desktop.apps

import android.content.Context
import android.content.SharedPreferences
import com.amyrax.desktop.net.tunnel.Split
import com.amyrax.desktop.net.tunnel.SplitMode

/** Which programs go through the tunnel, as the user has chosen. */
internal class ProgramRouting(
    private val preferences: SharedPreferences,
    private val always: List<String> = emptyList(),
    private val log: (String) -> Unit = {},
) : AutoCloseable {
    /** Programs of the menu are known by name and do not move with a new version, so there is nothing to look for. */
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context, always: List<String>, log: (String) -> Unit, onFound: () -> Unit) :
        this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE), always, log)

    var mode: SplitMode
        get() = preferences.getString("mode", null).let { word -> SplitMode.entries.firstOrNull { it.word == word } } ?: SplitMode.ALL
        set(value) = preferences.edit().putString("mode", value.word).apply()

    val selected: Set<String> get() = preferences.getStringSet("programs", null).orEmpty().filterTo(HashSet(), Split::isProgram)
    val effectiveMode: SplitMode get() = chosen().mode

    private fun chosen() = Split(mode, selected.toList()).normalised()

    @Synchronized
    fun select(path: String, selected: Boolean) {
        if (!Split.isProgram(path)) return
        val next = this.selected.filterNotTo(HashSet()) { Programs.key(it) == Programs.key(path) }
        if (selected) {
            if (next.size >= MAX_CHOSEN) return log("$MAX_CHOSEN programs are chosen, no more are taken")
            next += path
        }
        preferences.edit().putStringSet("programs", next).apply()
    }

    /** A program of the menu counts by its name and by its file: when it was not started from the menu only the file tells. */
    fun split(): Split {
        val chosen = chosen()
        if (chosen.mode == SplitMode.ALL) return chosen
        val first = if (chosen.mode == SplitMode.ONLY) always else emptyList()
        val files = chosen.apps.mapNotNull { Programs.entry(it)?.program }
        return Split(chosen.mode, (first + chosen.apps + files).distinct().take(MAX)).normalised()
    }

    @Suppress("UNUSED_PARAMETER")
    fun look(waitMs: Long = 0) = Unit

    override fun close() = Unit

    companion object {
        const val FILE = "programs"
        const val MAX = 512
        const val MAX_CHOSEN = 250
    }
}
