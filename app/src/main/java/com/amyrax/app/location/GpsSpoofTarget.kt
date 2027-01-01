package com.amyrax.app.location

import android.content.Context
import com.amyrax.app.profiles.CountryMetadata
import com.amyrax.app.profiles.ProfileStore
import com.amyrax.app.smart.SmartConnectStore
import com.amyrax.app.smart.SmartTarget
import com.amyrax.app.vpn.ExitIpInfoRepository
import java.util.Locale

internal object GpsSpoofTarget {
    /** The country the user asked for, or the one their own config is in. */
    fun chosen(context: Context, target: SmartTarget): String? = when (target) {
        SmartTarget.Automatic -> null
        is SmartTarget.Country -> twoLetter(target.code)
        is SmartTarget.OwnConfig -> ProfileStore(context).snapshot().allProfiles
            .firstOrNull { it.id == target.profileId }
            ?.let { twoLetter(it.country.countryCode) }
    }

    fun countryCode(chosen: String?, exitIpCountry: String?): String? = twoLetter(chosen) ?: twoLetter(exitIpCountry)

    fun fromContext(context: Context): String? {
        val app = context.applicationContext
        return countryCode(
            chosen = chosen(app, SmartConnectStore.get(app).snapshot().target),
            exitIpCountry = ExitIpInfoRepository.get(app).state.value.info?.countryCode,
        )
    }

    fun displayName(code: String?, persian: Boolean): String {
        val iso = twoLetter(code) ?: return ""
        val locale = if (persian) Locale("fa") else Locale.ENGLISH
        val localized = Locale("", iso).getDisplayCountry(locale).trim()
        if (localized.isNotEmpty() && !localized.equals(iso, ignoreCase = true)) return localized
        return CountryMetadata.resolve(iso, null).countryName
    }

    private fun twoLetter(raw: String?): String? {
        val value = raw?.trim()?.uppercase(Locale.US).orEmpty()
        return value.takeIf { it.length == 2 && it.all { ch -> ch in 'A'..'Z' } }
    }
}
