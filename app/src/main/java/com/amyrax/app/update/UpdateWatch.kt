package com.amyrax.app.update

import android.content.Context
import com.amyrax.app.core.Brand
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.core.ConnectionStateStore
import com.amyrax.app.platform.hideUpdateNotice
import com.amyrax.app.platform.showUpdateNotice
import com.amyrax.app.ui.DrawerLanguage
import com.amyrax.app.ui.LanguageStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Looks for a new version by itself, twice a day while the connection is up, and tells about it once. Whoever has the
 * app open sees it there; otherwise a notification says so.
 */
internal class UpdateWatch private constructor(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val found = MutableStateFlow<AppRelease?>(null)
    private val wanted = MutableStateFlow(false)
    private var watching: Job? = null

    /** The version to update to, once one is known. */
    val release: StateFlow<AppRelease?> = found.asStateFlow()

    /** Set when the notification was tapped. */
    val opened: StateFlow<Boolean> = wanted.asStateFlow()

    /** The app is on the screen, so it needs no notification. */
    @Volatile var visible = false

    @Synchronized
    fun start() {
        if (watching != null) return
        watching = scope.launch {
            ConnectionStateStore.state.map { it == ConnectionState.CONNECTED }.distinctUntilChanged().collectLatest { connected ->
                if (!connected) return@collectLatest
                delay(SETTLE_MS)
                while (true) {
                    val rest = prefs.getLong(KEY_CHECKED, 0L) + EVERY_MS - System.currentTimeMillis()
                    if (rest in 1L..EVERY_MS) delay(rest)
                    val checked = runCatching { check() }.isSuccess
                    delay(if (checked) EVERY_MS else RETRY_MS)
                }
            }
        }
    }

    suspend fun check(): UpdateCheckResult {
        val result = AppUpdateManager(app).checkForUpdate()
        prefs.edit().putLong(KEY_CHECKED, System.currentTimeMillis()).apply()
        found.value = (result as? UpdateCheckResult.Available)?.release
        if (!visible) found.value?.let(::tell)
        return result
    }

    /** "Later" holds for this version for a few days; the page of the app keeps showing it. */
    fun postpone(release: AppRelease) {
        prefs.edit().putString(KEY_LATER, release.version).putLong(KEY_LATER_AT, System.currentTimeMillis()).apply()
    }

    fun mayAsk(release: AppRelease): Boolean =
        prefs.getString(KEY_LATER, null) != release.version ||
            System.currentTimeMillis() - prefs.getLong(KEY_LATER_AT, 0L) !in 0L..LATER_MS

    fun askedFromNotification() {
        wanted.value = true
        hideUpdateNotice(app)
    }

    fun shown() {
        wanted.value = false
    }

    private fun tell(release: AppRelease) {
        if (prefs.getString(KEY_TOLD, null) == release.version) return
        val persian = LanguageStore.get(app).snapshot() == DrawerLanguage.PERSIAN
        val shown = showUpdateNotice(
            app,
            channel = if (persian) "نسخهٔ جدید" else "New versions",
            title = if (persian) "نسخهٔ جدید \u2066${Brand.NAME}\u2069 اومد" else "A new version of ${Brand.NAME}",
            text = if (persian) "نسخهٔ \u2066${release.version}\u2069 آماده‌ست؛ برای به‌روزرسانی بزن"
            else "Version ${release.version} is ready. Tap to update.",
        )
        if (shown) prefs.edit().putString(KEY_TOLD, release.version).apply()
    }

    companion object {
        private const val PREFS = "app_update_state"
        private const val KEY_CHECKED = "checked_at"
        private const val KEY_LATER = "later_version"
        private const val KEY_LATER_AT = "later_at"
        private const val KEY_TOLD = "told_version"
        private const val SETTLE_MS = 90_000L
        private const val EVERY_MS = 12 * 3_600_000L
        private const val RETRY_MS = 3_600_000L
        private const val LATER_MS = 3 * 86_400_000L

        @Volatile private var instance: UpdateWatch? = null

        fun get(context: Context): UpdateWatch = instance ?: synchronized(this) {
            instance ?: UpdateWatch(context.applicationContext).also { instance = it }
        }
    }
}
