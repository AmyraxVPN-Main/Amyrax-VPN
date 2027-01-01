package com.amyrax.app.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.amyrax.app.engine.pow.PowEngineSettings
import com.amyrax.app.settings.SniCatalog

internal class SniSelectionModel(private val saved: SavedStateHandle) : ViewModel() {
    val extended = saved.getStateFlow("extended", false)

    fun reopen(applied: String?) {
        if (applied in SniCatalog.all && applied !in SniCatalog.initial) showFullList(true)
    }

    fun showFullList(enabled: Boolean) {
        saved["extended"] = enabled
    }
}

internal fun selectedSniDomain(applied: String?): String? =
    applied?.takeUnless { it == PowEngineSettings.MASQUE_SNI_AUTO }

internal fun prioritizeSni(names: List<String>, choice: String?): List<String> {
    if (choice == null || names.firstOrNull() == choice || choice !in names) return names
    return listOf(choice) + (names - choice)
}
