// Copyright (c) 2026 Amyrax VPN
// SPDX-License-Identifier: AGPL-3.0-only
// Third-party rights and attributions are preserved.

package com.amyrax.app.widget

import android.Manifest
import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.amyrax.app.R
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.core.ConnectionStateStore
import com.amyrax.app.core.VpnController
import com.amyrax.app.location.GpsSpoofTarget
import com.amyrax.app.profiles.CountryMetadata
import com.amyrax.app.settings.AdvancedSettingsStore
import com.amyrax.app.settings.CONNECTION_MODE_PROXY
import com.amyrax.app.smart.SmartConnectStore
import com.amyrax.app.smart.SmartGoal
import com.amyrax.app.ui.CountryFlagResources
import com.amyrax.app.ui.DrawerLanguage
import com.amyrax.app.ui.LanguageStore
import com.amyrax.app.ui.MainActivity
import com.amyrax.app.vpn.ConnectionMetricsStore
import com.amyrax.app.vpn.ExitIpInfoRepository
import com.amyrax.app.vpn.LivePing
import com.amyrax.app.vpn.TrafficStatsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class AmyraxHomeWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        updateAll(context)
        syncSamples(context.applicationContext)
    }

    override fun onEnabled(context: Context) {
        syncSamples(context.applicationContext)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        syncSamples(context.applicationContext)
    }

    override fun onDisabled(context: Context) {
        syncSamples(context.applicationContext)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        updateAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TOGGLE -> toggle(context)
            ACTION_GOAL -> chooseGoal(context.applicationContext, SmartGoal.fromStored(intent.getStringExtra(EXTRA_GOAL)))
        }
    }

    companion object {
        private const val METERS_EVERY_MS = 4_000L
        private const val ACTION_TOGGLE = "com.amyrax.app.widget.TOGGLE"
        private const val ACTION_GOAL = "com.amyrax.app.widget.GOAL"
        private const val EXTRA_GOAL = "goal"

        /** Below this height there is only room for the button and the numbers. */
        private const val GOALS_FROM_DP = 190

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var sampleJob: Job? = null
        @Volatile private var bound = false

        fun bind(app: Application) {
            if (bound) return
            bound = true
            runCatching {
                ContextCompat.registerReceiver(
                    app,
                    object : BroadcastReceiver() {
                        override fun onReceive(context: Context, intent: Intent) {
                            syncSamples(app)
                        }
                    },
                    IntentFilter().apply {
                        addAction(Intent.ACTION_SCREEN_ON)
                        addAction(Intent.ACTION_SCREEN_OFF)
                    },
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            }
            scope.launch {
                ConnectionStateStore.shown.collect {
                    updateAll(app)
                    syncSamples(app)
                }
            }
            scope.launch {
                SmartConnectStore.get(app).choice.collect { updateAll(app) }
            }
            scope.launch {
                LanguageStore.get(app).language.collect { updateAll(app) }
            }
            scope.launch {
                // While the app is open the speed is read every second; the home screen does not need it that often.
                TrafficStatsStore.stats.collect {
                    pushMeters(app)
                    delay(METERS_EVERY_MS)
                }
            }
            scope.launch {
                ConnectionMetricsStore.metrics.collect { pushMeters(app) }
            }
            scope.launch {
                ExitIpInfoRepository.get(app).state.collect { updateAll(app) }
            }
        }

        fun updateAll(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, AmyraxHomeWidgetProvider::class.java))
            for (id in ids) {
                manager.updateAppWidget(id, render(app, manager, id))
            }
        }

        private fun render(context: Context, manager: AppWidgetManager, widgetId: Int): RemoteViews {
            val state = ConnectionStateStore.shown.value
            val goal = SmartConnectStore.get(context).snapshot().goal
            val persian = persian(context)
            val views = views(context, persian)
            showState(views, state, persian)
            applyLabels(views, persian)
            applyMeters(views)
            applyCountry(context, views, persian)
            val heightDp = manager.getAppWidgetOptions(widgetId).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            views.setViewVisibility(R.id.widget_goals, if (heightDp in 1 until GOALS_FROM_DP) View.GONE else View.VISIBLE)
            views.setOnClickPendingIntent(R.id.widget_button, pending(context, toggleIntent(context), 1))
            views.setOnClickPendingIntent(R.id.widget_body, openApp(context))
            GoalViews.entries.forEach { place ->
                val on = place.goal == goal
                views.setViewVisibility(place.on, if (on) View.VISIBLE else View.GONE)
                views.setViewVisibility(place.off, if (on) View.GONE else View.VISIBLE)
                views.setOnClickPendingIntent(place.frame, pending(context, goalIntent(context, place.goal), 11 + place.ordinal))
            }
            return views
        }

        private enum class GoalViews(val goal: SmartGoal, val frame: Int, val on: Int, val off: Int) {
            BEST(SmartGoal.BALANCED, R.id.widget_goal_balanced, R.id.widget_goal_balanced_on, R.id.widget_goal_balanced_off),
            FAST(SmartGoal.FASTEST, R.id.widget_goal_fastest, R.id.widget_goal_fastest_on, R.id.widget_goal_fastest_off),
            SITES(SmartGoal.MORE_SITES, R.id.widget_goal_sites, R.id.widget_goal_sites_on, R.id.widget_goal_sites_off),
        }

        private fun persian(context: Context) = LanguageStore.get(context).language.value == DrawerLanguage.PERSIAN

        private fun views(context: Context, persian: Boolean) =
            RemoteViews(context.packageName, if (persian) R.layout.widget_home_rtl else R.layout.widget_home)

        /** The home screen itself turns the ring while a connection is made, so the app has nothing to draw. */
        private fun showState(views: RemoteViews, state: ConnectionState, persian: Boolean) {
            val busy = state == ConnectionState.CONNECTING || state == ConnectionState.DISCONNECTING
            views.setViewVisibility(R.id.widget_busy, if (busy) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_power, if (busy) View.GONE else View.VISIBLE)
            views.setImageViewResource(
                R.id.widget_waves,
                if (state == ConnectionState.CONNECTED) R.drawable.widget_waves_on else R.drawable.widget_waves,
            )
            views.setImageViewResource(
                R.id.widget_power,
                when (state) {
                    ConnectionState.CONNECTED -> R.drawable.widget_power_on
                    ConnectionState.ERROR -> R.drawable.widget_power_failed
                    else -> R.drawable.widget_power
                },
            )
            views.setImageViewResource(
                R.id.widget_status_dot,
                when (state) {
                    ConnectionState.DISCONNECTED -> R.drawable.widget_dot_off
                    ConnectionState.CONNECTED -> R.drawable.widget_dot_on
                    ConnectionState.ERROR -> R.drawable.widget_dot_failed
                    else -> R.drawable.widget_dot_busy
                },
            )
            val on = state == ConnectionState.CONNECTED || state == ConnectionState.CONNECTING
            views.setContentDescription(
                R.id.widget_button,
                if (on) say(persian, "Disconnect", "قطع اتصال") else say(persian, "Connect", "اتصال"),
            )
            views.setTextViewText(
                R.id.widget_status,
                when (state) {
                    ConnectionState.DISCONNECTED -> say(persian, "Not connected", "وصل نیستی")
                    ConnectionState.CONNECTING -> say(persian, "Connecting…", "در حال اتصال…")
                    ConnectionState.CONNECTED -> say(persian, "Connected", "وصلی")
                    ConnectionState.DISCONNECTING -> say(persian, "Disconnecting…", "در حال قطع…")
                    ConnectionState.ERROR -> say(persian, "Could not connect", "وصل نشد")
                },
            )
        }

        private fun applyLabels(views: RemoteViews, persian: Boolean) {
            views.setTextViewText(R.id.widget_place_label, say(persian, "Location", "لوکیشن"))
            views.setTextViewText(R.id.widget_ping_label, say(persian, "Ping", "پینگ"))
            views.setTextViewText(R.id.widget_down_label, say(persian, "Download", "دانلود"))
            views.setTextViewText(R.id.widget_up_label, say(persian, "Upload", "آپلود"))
            GoalViews.entries.forEach { place ->
                val name = when (place) {
                    GoalViews.BEST -> say(persian, "Best", "بهترین")
                    GoalViews.FAST -> say(persian, "Fastest", "سریع‌ترین")
                    GoalViews.SITES -> say(persian, "More sites", "سایت‌های بیشتر")
                }
                views.setTextViewText(place.on, name)
                views.setTextViewText(place.off, name)
            }
        }

        private fun say(persian: Boolean, english: String, fa: String) = if (persian) fa else english

        private fun samplesWanted(app: Context): Boolean {
            if (ConnectionStateStore.state.value != ConnectionState.CONNECTED) return false
            val power = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (power != null && !power.isInteractive) return false
            val ids = runCatching {
                AppWidgetManager.getInstance(app)
                    .getAppWidgetIds(ComponentName(app, AmyraxHomeWidgetProvider::class.java))
            }.getOrNull()
            return ids != null && ids.isNotEmpty()
        }

        private fun syncSamples(app: Context) {
            if (!samplesWanted(app)) {
                sampleJob?.cancel()
                sampleJob = null
                return
            }
            if (sampleJob?.isActive == true) return
            sampleJob = scope.launch(Dispatchers.IO) {
                delay(LivePing.SETTLE_MS)
                // Checked every round too, in case a broadcast was missed.
                while (isActive && samplesWanted(app)) {
                    val measuredAt = ConnectionMetricsStore.metrics.value.measuredAtMs
                    val fresh = measuredAt != null && System.currentTimeMillis() - measuredAt < 7_000L
                    if (!fresh) {
                        LivePing.awaitChipSlot(app) {
                            ConnectionStateStore.state.value == ConnectionState.CONNECTED
                        }
                        if (!samplesWanted(app)) break
                        val sample = runCatching { LivePing.measure(app) }.getOrNull()
                        if (sample != null) ConnectionMetricsStore.publishLivePing(sample)
                    }
                    delay(LivePing.INTERVAL_MS)
                }
            }
        }

        private fun pushMeters(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, AmyraxHomeWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = views(context, persian(context))
            applyMeters(views)
            for (id in ids) manager.partiallyUpdateAppWidget(id, views)
        }

        private fun applyMeters(views: RemoteViews) {
            val connected = ConnectionStateStore.shown.value == ConnectionState.CONNECTED
            val ping = ConnectionMetricsStore.metrics.value.latencyMs
            views.setTextViewText(
                R.id.widget_ping_value,
                if (connected && ping != null && ping > 0L) "$ping ms" else "—",
            )
            val stats = TrafficStatsStore.stats.value
            views.setTextViewText(
                R.id.widget_down_value,
                if (connected) rate(stats.downloadBytesPerSecond) else "—",
            )
            views.setTextViewText(
                R.id.widget_up_value,
                if (connected) rate(stats.uploadBytesPerSecond) else "—",
            )
        }

        private fun applyCountry(context: Context, views: RemoteViews, persian: Boolean) {
            val country = widgetCountry(context, persian)
            views.setTextViewText(R.id.widget_country_name, country.name)
            if (country.flagRes != null) {
                views.setViewVisibility(R.id.widget_country_flag, View.VISIBLE)
                views.setImageViewResource(R.id.widget_country_flag, country.flagRes)
            } else {
                views.setViewVisibility(R.id.widget_country_flag, View.GONE)
            }
        }

        private fun widgetCountry(context: Context, persian: Boolean): WidgetCountry {
            if (ConnectionStateStore.state.value == ConnectionState.CONNECTED) {
                val exit = ExitIpInfoRepository.get(context).state.value.info
                val fromExit = exit?.let { CountryMetadata.resolve(it.countryCode, it.country) }?.takeIf { it.isKnown }
                if (fromExit != null) return named(fromExit.countryCode, persian)
            }
            val chosen = GpsSpoofTarget.chosen(context, SmartConnectStore.get(context).snapshot().target)
                ?: return WidgetCountry(if (persian) "خودکار" else "Automatic", null)
            return named(chosen, persian)
        }

        private fun named(code: String?, persian: Boolean): WidgetCountry {
            val name = GpsSpoofTarget.displayName(code, persian).ifBlank { "—" }
            return WidgetCountry(name, CountryFlagResources.drawableFor(code))
        }

        private fun rate(bytesPerSecond: Long): String {
            val value = bytesPerSecond.coerceAtLeast(0L).toDouble()
            if (value < 1.0) return "0 KB/s"
            return when {
                value >= 1_048_576.0 -> String.format(Locale.US, "%.1f MB/s", value / 1_048_576.0)
                value >= 10_240.0 -> String.format(Locale.US, "%.0f KB/s", value / 1_024.0)
                else -> String.format(Locale.US, "%.2f KB/s", value / 1_024.0)
            }
        }

        private fun toggle(context: Context) {
            when (ConnectionStateStore.shown.value) {
                ConnectionState.CONNECTED,
                ConnectionState.CONNECTING,
                -> disconnect(context)
                ConnectionState.DISCONNECTING -> Unit
                ConnectionState.DISCONNECTED,
                ConnectionState.ERROR,
                -> connect(context)
            }
        }

        private fun connect(context: Context) {
            val app = context.applicationContext
            if (needsPermission(app)) {
                openPermissionFlow(context)
                return
            }
            if (!ConnectionStateStore.tryBeginConnect()) return
            runCatching { VpnController.start(app) }
                .onFailure { ConnectionStateStore.markError() }
        }

        private fun disconnect(context: Context) {
            val app = context.applicationContext
            if (!ConnectionStateStore.tryBeginDisconnect()) return
            runCatching { VpnController.stop(app) }
                .onFailure { ConnectionStateStore.markDisconnected() }
        }

        private fun chooseGoal(context: Context, goal: SmartGoal) {
            val store = SmartConnectStore.get(context)
            if (store.snapshot().goal == goal) return
            store.choose(goal)
            runCatching { VpnController.applySmart(context) }
        }

        private fun needsPermission(context: Context): Boolean {
            val proxyMode = AdvancedSettingsStore(context).snapshot().connectionMode == CONNECTION_MODE_PROXY
            val needsVpn = !proxyMode && VpnService.prepare(context) != null
            val needsNotification =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
            return needsVpn || needsNotification
        }

        private fun openPermissionFlow(context: Context) {
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_CONNECT_FROM_QUICK_TILE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            context.startActivity(intent)
        }

        private fun openApp(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return pending(context, intent, 2, activity = true)
        }

        private fun toggleIntent(context: Context): Intent =
            Intent(context, AmyraxHomeWidgetProvider::class.java).setAction(ACTION_TOGGLE)

        private fun goalIntent(context: Context, goal: SmartGoal): Intent =
            Intent(context, AmyraxHomeWidgetProvider::class.java)
                .setAction(ACTION_GOAL)
                .putExtra(EXTRA_GOAL, goal.id)

        private fun pending(
            context: Context,
            intent: Intent,
            requestCode: Int,
            activity: Boolean = false,
        ): PendingIntent {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            return if (activity) {
                PendingIntent.getActivity(context, requestCode, intent, flags)
            } else {
                PendingIntent.getBroadcast(context, requestCode, intent, flags)
            }
        }
    }
}

private data class WidgetCountry(
    val name: String,
    val flagRes: Int?,
)
