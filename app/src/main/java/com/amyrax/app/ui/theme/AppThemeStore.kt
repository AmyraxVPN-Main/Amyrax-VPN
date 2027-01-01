package com.amyrax.app.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The colour of the app. The names stay as older versions stored them. */
enum class AppTheme {
    /** Violet, the colour of the logo. */
    CLASSIC,

    /** Lime. */
    NEON,

    /** Coral. */
    SOLARIS,
}

/** How bright the app is drawn. */
enum class ThemeLook { LIGHT, DIM, DARK }

/** What the user chose: one of the looks, or whatever the phone uses. */
enum class ThemeMode {
    SYSTEM, LIGHT, DIM, DARK;

    fun look(systemDark: Boolean): ThemeLook = when (this) {
        SYSTEM -> if (systemDark) ThemeLook.DARK else ThemeLook.LIGHT
        LIGHT -> ThemeLook.LIGHT
        DIM -> ThemeLook.DIM
        DARK -> ThemeLook.DARK
    }
}

class AppThemeStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val mutableTheme = MutableStateFlow(named(KEY, AppTheme.CLASSIC))
    private val mutableMode = MutableStateFlow(named(MODE, ThemeMode.SYSTEM))
    val theme: StateFlow<AppTheme> = mutableTheme.asStateFlow()
    val mode: StateFlow<ThemeMode> = mutableMode.asStateFlow()

    fun set(theme: AppTheme) {
        prefs.edit().putString(KEY, theme.name).apply()
        mutableTheme.value = theme
        AmyraxThemeState.theme = theme
    }

    fun set(mode: ThemeMode) {
        prefs.edit().putString(MODE, mode.name).apply()
        mutableMode.value = mode
        AmyraxThemeState.mode = mode
    }

    private inline fun <reified T : Enum<T>> named(key: String, default: T): T {
        val stored = prefs.getString(key, null)
        return enumValues<T>().firstOrNull { it.name == stored } ?: default
    }

    companion object {
        private const val PREFS = "amyrax_app_theme"
        private const val KEY = "theme"
        private const val MODE = "mode"

        @Volatile
        private var instance: AppThemeStore? = null

        fun get(context: Context): AppThemeStore {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: AppThemeStore(context.applicationContext).also {
                    AmyraxThemeState.theme = it.theme.value
                    AmyraxThemeState.mode = it.mode.value
                    instance = it
                }
            }
        }
    }
}
