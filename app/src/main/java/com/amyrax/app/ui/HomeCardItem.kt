package com.amyrax.app.ui

import com.amyrax.app.profiles.CountryMetadata
import java.util.Locale

internal fun homeCountryName(country: CountryMetadata, persian: Boolean): String? {
    val code = country.countryCode ?: return null
    return (if (persian) SHORT_PERSIAN[code] else SHORT_ENGLISH[code])
        ?: Locale("", code).getDisplayCountry(if (persian) Locale("fa") else Locale.ENGLISH)
            .ifBlank { country.countryName }
}

private val SHORT_PERSIAN = mapOf("US" to "آمریکا", "AE" to "امارات", "GB" to "بریتانیا", "CZ" to "چک", "BA" to "بوسنی")
private val SHORT_ENGLISH = mapOf("US" to "USA", "AE" to "UAE", "GB" to "UK", "CZ" to "Czechia", "BA" to "Bosnia")
