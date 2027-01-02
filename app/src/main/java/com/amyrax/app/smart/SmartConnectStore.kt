// SPDX-License-Identifier: AGPL-3.0-only

package com.amyrax.app.smart

import android.content.Context
import com.amyrax.app.engine.EngineMode
import com.amyrax.app.engine.EngineModeStore
import com.amyrax.app.engine.direct.DirectEngineSettings
import com.amyrax.app.engine.direct.DirectEngineStore
import com.amyrax.app.engine.direct.DirectExitProvider
import com.amyrax.app.engine.direct.GateDirectory
import com.amyrax.app.engine.direct.OpenRungDirectory
import com.amyrax.app.engine.direct.RiseupDirectory
import com.amyrax.app.engine.pow.PowEngineSettings
import com.amyrax.app.engine.pow.PowEngineStore
import com.amyrax.app.engine.pow.PowRegions
import com.amyrax.app.engine.tor.TorEngineSettings
import com.amyrax.app.engine.tor.TorEngineStore
import com.amyrax.app.engine.tor.TorExitCountry
import com.amyrax.app.platform.PlatformFeatures
import com.amyrax.app.profiles.ProfileStore
import com.amyrax.app.profiles.ProxyProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the user picked on the one connection screen. */
data class SmartChoice(val target: SmartTarget = SmartTarget.Automatic, val goal: SmartGoal = SmartGoal.BALANCED) {
    companion object {
        /** What the four separate engines were set to, as one choice. */
        internal fun ofEngines(
            engine: EngineMode,
            direct: DirectEngineSettings,
            pow: PowEngineSettings,
            tor: TorEngineSettings,
            configId: String?,
        ): SmartChoice {
            val country = PowRegions.normalize(
                when (engine) {
                    EngineMode.DIRECT -> direct.requestedCountry
                    EngineMode.POW -> pow.exitCountryCode
                    EngineMode.TOR_WEBTUNNEL -> tor.exitCountryCode
                    EngineMode.XRAY_CF -> ""
                },
            )
            val config = configId.orEmpty().takeIf { engine.isXray && it != ProxyProfile.AUTO_ID }.orEmpty()
            val moreSites = (engine.isDirect && direct.exitProvider == DirectExitProvider.RISEUP) || (engine.isTor && tor.riseupExit)
            return SmartChoice(
                target = when {
                    config.isNotEmpty() -> SmartTarget.OwnConfig(config)
                    country.isNotEmpty() -> SmartTarget.Country(country)
                    else -> SmartTarget.Automatic
                },
                goal = when {
                    moreSites -> SmartGoal.MORE_SITES
                    engine.isTor && tor.fastExit -> SmartGoal.FASTEST
                    else -> SmartGoal.BALANCED
                },
            )
        }
    }
}

/** Keeps the user's choice and what each route has done on each network. */
class SmartConnectStore private constructor(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(load())
    val choice: StateFlow<SmartChoice> = mutable.asStateFlow()

    @Volatile private var memory = SmartMemory.decode(prefs.getString(KEY_MEMORY, null))

    fun snapshot(): SmartChoice = mutable.value

    @Synchronized
    fun choose(target: SmartTarget) = save(mutable.value.copy(target = cleaned(target)))

    @Synchronized
    fun choose(goal: SmartGoal) = save(mutable.value.copy(goal = goal))

    @Synchronized
    fun replace(value: SmartChoice) = save(value.copy(target = cleaned(value.target)))

    /** A deleted config cannot stay chosen. */
    @Synchronized
    fun dropMissingConfig() {
        val target = mutable.value.target
        if (target is SmartTarget.OwnConfig && cleaned(target) != target) choose(SmartTarget.Automatic)
    }

    private fun cleaned(target: SmartTarget): SmartTarget = when (target) {
        SmartTarget.Automatic -> target
        is SmartTarget.Country -> PowRegions.normalize(target.code).let {
            if (it.isEmpty()) SmartTarget.Automatic else SmartTarget.Country(it)
        }
        is SmartTarget.OwnConfig ->
            if (target.profileId != ProxyProfile.AUTO_ID && ProfileStore(app).snapshot().allProfiles.any { it.id == target.profileId }) {
                target
            } else {
                SmartTarget.Automatic
            }
    }

    private fun save(value: SmartChoice) {
        prefs.edit()
            .putString(KEY_COUNTRY, (value.target as? SmartTarget.Country)?.code.orEmpty())
            .putString(KEY_CONFIG, (value.target as? SmartTarget.OwnConfig)?.profileId.orEmpty())
            .putString(KEY_GOAL, value.goal.id)
            .putBoolean(KEY_SEEDED, true)
            .apply()
        mutable.value = value
    }

    fun catalog(): SmartCatalog {
        val openVpn = PlatformFeatures.OPENVPN_EXITS
        if (openVpn) {
            RiseupDirectory.loadCountries(app)
            GateDirectory.loadCountries(app)
        }
        val direct = DirectEngineStore.get(app).snapshot()
        return SmartCatalog(
            openVpn = openVpn,
            riseup = if (openVpn) RiseupDirectory.countries.value.codes() else emptySet(),
            psiphon = PowRegions.options(PowEngineStore.get(app).availableRegions()).codes(),
            gate = if (openVpn) GateDirectory.countries.value.codes() else emptySet(),
            tor = TorExitCountry.RECOMMENDED.codes(),
            openDirect = if (direct.openRung) OpenRungDirectory.countries.value.codes() else null,
        )
    }

    fun ranked(network: String?): List<SmartRoute> = snapshot().let {
        SmartPolicy.ranked(it.target, it.goal, catalog(), memory, network, today())
    }

    fun knows(network: String?): Boolean = memory.knows(network)

    /** Null when this network is known already. Then the best route from memory is simply taken. */
    fun trialFor(network: String?, routes: List<SmartRoute>, clock: () -> Long): SmartTrial? =
        if (snapshot().let { it.target == SmartTarget.Automatic } && SmartPolicy.wantsTrial(routes.map { memory.stats(network, it) }, today())) SmartTrial(routes, usableWillDo = snapshot().goal == SmartGoal.MORE_SITES, clock) else null

    fun betterThan(current: SmartRoute, grade: LinkGrade, network: String?, tried: Set<SmartRoute>): SmartRoute? =
        SmartPolicy.betterThan(current, grade, ranked(network), snapshot().goal, memory, network, today(), tried)

    fun score(route: SmartRoute, network: String?): Int =
        SmartPolicy.score(route, snapshot().goal, memory.stats(network, route), today())

    fun recordConnected(network: String?, route: SmartRoute) = record(network, route) { it.connected(today()) }

    fun recordMissed(network: String?, route: SmartRoute) = record(network, route) { it.missed(today()) }

    fun recordBroke(network: String?, route: SmartRoute) = record(network, route) { it.broke(today()) }

    fun recordQuality(network: String?, route: SmartRoute, quality: LinkQuality) {
        // No answer at all is as slow as it gets, so that the next connect starts elsewhere.
        val ping = quality.pingMs ?: if (quality.asked > 0) NO_ANSWER_MS else return
        record(network, route) { it.measured(ping, quality.jitterMs, today()) }
    }

    fun wantsSpeedTest(network: String?, route: SmartRoute, metered: Boolean): Boolean =
        SmartPolicy.wantsSpeedTest(memory.stats(network, route), today(), metered)

    fun recordSpeed(network: String?, route: SmartRoute, kbps: Long) = record(network, route) { it.tested(kbps, today()) }

    fun recordRan(network: String?, route: SmartRoute, kbps: Long) {
        if (kbps > (memory.stats(network, route)?.speed ?: 0L)) record(network, route) { it.ran(kbps, today()) }
    }

    @Synchronized
    private fun record(network: String?, route: SmartRoute, change: (RouteStats) -> RouteStats) {
        val next = memory.with(network, route, change)
        if (next === memory) return
        memory = next
        prefs.edit().putString(KEY_MEMORY, next.encode()).apply()
    }

    /** Before the four engines became one, each kept its own country. The one in use then carries over. */
    private fun load(): SmartChoice {
        if (prefs.getBoolean(KEY_SEEDED, false)) {
            val country = PowRegions.normalize(prefs.getString(KEY_COUNTRY, ""))
            val config = prefs.getString(KEY_CONFIG, "").orEmpty()
            return SmartChoice(
                target = when {
                    config.isNotEmpty() -> cleaned(SmartTarget.OwnConfig(config))
                    country.isNotEmpty() -> SmartTarget.Country(country)
                    else -> SmartTarget.Automatic
                },
                goal = SmartGoal.fromStored(prefs.getString(KEY_GOAL, null)),
            )
        }
        val seeded = SmartChoice.ofEngines(
            engine = EngineModeStore.get(app).snapshot(),
            direct = DirectEngineStore.get(app).snapshot(),
            pow = PowEngineStore.get(app).snapshot(),
            tor = TorEngineStore.get(app).snapshot(),
            configId = ProfileStore(app).snapshot().selectedId,
        )
        prefs.edit()
            .putString(KEY_COUNTRY, (seeded.target as? SmartTarget.Country)?.code.orEmpty())
            .putString(KEY_CONFIG, (seeded.target as? SmartTarget.OwnConfig)?.profileId.orEmpty())
            .putString(KEY_GOAL, seeded.goal.id)
            .putBoolean(KEY_SEEDED, true)
            .apply()
        return seeded
    }

    private fun Collection<String>.codes(): Set<String> = mapNotNullTo(LinkedHashSet()) { PowRegions.normalize(it).ifEmpty { null } }

    private fun today(): Long = System.currentTimeMillis() / DAY_MS

    companion object {
        private const val PREFS = "smart_connect_v1"
        private const val KEY_COUNTRY = "country"
        private const val KEY_CONFIG = "config"
        private const val KEY_GOAL = "goal"
        private const val KEY_SEEDED = "seeded"
        private const val KEY_MEMORY = "memory"
        private const val DAY_MS = 86_400_000L
        private const val NO_ANSWER_MS = 5_000L

        @Volatile private var instance: SmartConnectStore? = null

        fun get(context: Context): SmartConnectStore = instance ?: synchronized(this) {
            instance ?: SmartConnectStore(context.applicationContext).also { instance = it }
        }
    }
}
