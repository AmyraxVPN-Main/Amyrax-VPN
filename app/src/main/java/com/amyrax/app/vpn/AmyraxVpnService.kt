// Copyright (c) 2026 Amyrax VPN
// SPDX-License-Identifier: AGPL-3.0-only
// Third-party rights and attributions are preserved.

package com.amyrax.app.vpn

import android.app.Notification
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.net.VpnService
import android.os.SystemClock
import android.system.OsConstants
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.amyrax.app.R
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.core.ConnectedSession
import com.amyrax.app.core.ConnectionStateStore
import com.amyrax.app.engine.EngineMode
import com.amyrax.app.engine.EngineModeStore
import com.amyrax.app.engine.direct.DirectHealth
import com.amyrax.app.engine.direct.DirectCheck
import com.amyrax.app.engine.direct.DirectConnectionCoordinator
import com.amyrax.app.engine.direct.DirectEngineStore
import com.amyrax.app.engine.direct.DirectPhase
import com.amyrax.app.engine.direct.DirectStatusStore
import com.amyrax.app.engine.tor.TorConnectionCoordinator
import com.amyrax.app.engine.tor.TorDaemon
import com.amyrax.app.engine.tor.TorEngineStore
import com.amyrax.app.engine.tor.TorPhase
import com.amyrax.app.engine.tor.TorTunRelayConfig
import com.amyrax.app.engine.tor.TorStatusStore
import com.amyrax.app.engine.pow.PowConnectionCoordinator
import com.amyrax.app.engine.pow.PowLiveExit
import com.amyrax.app.engine.pow.PowSocksConnectOnly
import com.amyrax.app.engine.pow.PowEngineStore
import com.amyrax.app.engine.pow.PowPhase
import com.amyrax.app.engine.pow.PowStatusStore
import com.amyrax.app.engine.pow.PowCoreConfig
import com.amyrax.app.engine.pow.PowTun2Socks
import com.amyrax.app.engine.pow.PowTunRelayConfig
import com.amyrax.app.location.GpsSpoofRuntime
import com.amyrax.app.location.GpsSpoofTarget
import com.amyrax.app.logging.AppLogRepository
import com.amyrax.app.logging.LogSource
import com.amyrax.app.mci.MciConfig
import com.amyrax.app.mci.DomesticSocksSplit
import com.amyrax.app.mci.MciEdge
import com.amyrax.app.mci.MciXrayCore
import com.amyrax.app.auto.AutoBootstrapStore
import com.amyrax.app.auto.AutoConfigBootstrapper
import com.amyrax.app.auto.AutoRankedEntry
import com.amyrax.app.auto.AutoStage
import com.amyrax.app.auto.AutoStageState
import com.amyrax.app.platform.LocalPortBusyException
import com.amyrax.app.platform.LocalPorts
import com.amyrax.app.profiles.CountryMetadata
import com.amyrax.app.profiles.DirectCompatProfileParser
import com.amyrax.app.profiles.ProfileStore
import com.amyrax.app.profiles.ProxyProfile
import com.amyrax.app.profiles.RouteTransferMeasurementMode
import com.amyrax.app.profiles.RouteTransferProbe
import com.amyrax.app.settings.AdvancedSettingsData
import com.amyrax.app.settings.AdvancedSettingsStore
import com.amyrax.app.settings.BatterySettingsStore
import com.amyrax.app.settings.TunBackend
import com.amyrax.app.settings.TunBackendStore
import com.amyrax.app.settings.NetworkGuardStore
import com.amyrax.app.settings.CONNECTION_MODE_PROXY
import com.amyrax.app.settings.CONNECTION_MODE_TUNNEL
import com.amyrax.app.smart.LinkGrade
import com.amyrax.app.smart.LinkQuality
import com.amyrax.app.smart.SmartConnectStore
import com.amyrax.app.smart.SmartGoal
import com.amyrax.app.smart.SmartMiss
import com.amyrax.app.smart.SmartMissReader
import com.amyrax.app.smart.SmartPass
import com.amyrax.app.smart.SmartPolicy
import com.amyrax.app.smart.SmartRoute
import com.amyrax.app.smart.SmartRouteKind
import com.amyrax.app.smart.SmartRouteSettings
import com.amyrax.app.smart.SmartStatusStore
import com.amyrax.app.smart.SmartTarget
import com.amyrax.app.smart.SmartTrial
import com.amyrax.app.smart.SmartTry
import com.amyrax.app.ui.DrawerLanguage
import com.amyrax.app.ui.CountryFlagResources
import com.amyrax.app.ui.LanguageStore
import com.amyrax.app.ui.MainActivity
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

class AmyraxVpnService : VpnService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = routeLifecycle.mutex
    private val generation = AtomicLong(0L)
    private val runtimeHealthSuccesses = AtomicLong(0L)
    private val batterySettings by lazy { BatterySettingsStore.get(this) }
    private val autoBootstrapper by lazy { AutoConfigBootstrapper(applicationContext) }
    @Volatile private var activeAutoUri: String? = null
    @Volatile private var connectJob: Job? = null
    @Volatile private var healthJob: Job? = null
    @Volatile private var statsJob: Job? = null
    @Volatile private var lastNotifiedCountry: String? = null
    @Volatile private var notificationTrafficJob: Job? = null
    @Volatile private var notificationTrafficToken = -1L
    @Volatile private var notificationTrafficLive = false
    private val notificationTrafficLock = Any()
    private val notificationTrafficMeter = NotificationTrafficMeter()
    private val persianNotificationResources by lazy { notificationResourcesFor(Locale.forLanguageTag("fa")) }
    private val englishNotificationResources by lazy { notificationResourcesFor(Locale.ENGLISH) }
    @Volatile private var latencyJob: Job? = null
    @Volatile private var adaptiveLearningJob: Job? = null
    @Volatile private var networkWatchJob: Job? = null
    @Volatile private var routeProbeJob: Job? = null
    @Volatile private var activeRouteProbeId: String? = null
    @Volatile private var activeRouteProbeStartId: Int? = null
    @Volatile private var resourcesActive = false
    @Volatile private var activeEdge: MciEdge? = null
    @Volatile private var activeCandidate: AdaptiveCandidate? = null
    @Volatile private var activeFingerprint: NetworkFingerprint? = null
    @Volatile private var activeSignature: String? = null
    @Volatile private var activeConnectionMode = CONNECTION_MODE_TUNNEL
    @Volatile private var sessionTunBackend = TunBackend.HEV
    @Volatile private var activeEngine = EngineMode.XRAY_CF
    @Volatile private var activeRoute: SmartRoute? = null
    @Volatile private var smartNetwork: String? = null
    @Volatile private var smartWatchJob: Job? = null
    @Volatile private var smartOrigin: SmartRoute? = null
    @Volatile private var smartMovedAtMs = 0L
    private val smartTried = java.util.concurrent.ConcurrentHashMap.newKeySet<SmartRoute>()
    @Volatile private var aiRoutePlan: com.amyrax.app.ai.AiRoutePlan? = null
    @Volatile private var aiRouteJob: Job? = null
    private val killSwitchFd = AtomicReference<ParcelFileDescriptor?>()
    @Volatile private var autoReconnectAttempts = 0
    @Volatile private var autoReconnectJob: Job? = null
    @Volatile private var directExitJob: Job? = null
    @Volatile private var torExitJob: Job? = null
    @Volatile private var directRepair: Job? = null
    private val routingChanges = SupervisorJob(serviceScope.coroutineContext[Job])
    private val disconnectGate = VpnDisconnectGate()
    @Volatile private var destroyed = false
    @Volatile private var releasedByDisconnect = false
    private val aiRouteController by lazy { com.amyrax.app.ai.AiRouteController(this) }

    private lateinit var nativeTunEngine: XrayNativeTunEngine
    private lateinit var proxyCore: MciXrayCore
    private lateinit var connectivityProbe: VpnConnectivityProbe
    private lateinit var tunConnectivityProbe: VpnConnectivityProbe
    private lateinit var dnsProbe: SocksDnsProbe
    private lateinit var adaptiveProbe: AdaptiveConnectionProbe
    private lateinit var adaptiveProfileStore: AdaptiveProfileStore
    private lateinit var connectEdgePoolStore: ConnectEdgePoolStore
    private lateinit var adaptivePlanner: AdaptiveCandidatePlanner
    private lateinit var fingerprintResolver: NetworkFingerprintResolver
    private lateinit var advancedSettingsStore: AdvancedSettingsStore
    private lateinit var profileStore: ProfileStore
    private lateinit var latencyTester: com.amyrax.app.profiles.ProfileLatencyTester
    private lateinit var engineModeStore: EngineModeStore
    private lateinit var smartStore: SmartConnectStore
    private lateinit var torEngineStore: TorEngineStore
    private lateinit var torCoordinator: TorConnectionCoordinator
    private lateinit var powEngineStore: PowEngineStore
    private lateinit var powCoordinator: PowConnectionCoordinator
    private lateinit var directCoordinator: DirectConnectionCoordinator
    private lateinit var networkGuardStore: NetworkGuardStore

    override fun onCreate() {
        super.onCreate()
        AppLogRepository.info(LogSource.SERVICE, "Connection service created")
        GpsSpoofRuntime.attach(this)
        createNotificationChannel()
        nativeTunEngine = XrayNativeTunEngine(this)
        proxyCore = MciXrayCore(this)
        connectivityProbe = VpnConnectivityProbe(::activeProbeStats)
        tunConnectivityProbe = VpnConnectivityProbe(::activeStats)
        dnsProbe = SocksDnsProbe()
        adaptiveProbe = AdaptiveConnectionProbe(connectivityProbe, tunConnectivityProbe, dnsProbe)
        adaptiveProfileStore = AdaptiveProfileStore(this)
        connectEdgePoolStore = ConnectEdgePoolStore(this)
        adaptivePlanner = AdaptiveCandidatePlanner(adaptiveProfileStore, connectEdgePoolStore)
        fingerprintResolver = NetworkFingerprintResolver(this)
        advancedSettingsStore = AdvancedSettingsStore(this)
        profileStore = ProfileStore(this)
        latencyTester = com.amyrax.app.profiles.ProfileLatencyTester(this)
        engineModeStore = EngineModeStore.get(this)
        smartStore = SmartConnectStore.get(this)
        torEngineStore = TorEngineStore.get(this)
        torCoordinator = TorConnectionCoordinator(
            service = this,
            daemon = TorDaemon(this),
            engineStore = torEngineStore,
            fingerprintResolver = fingerprintResolver,
        )
        powEngineStore = PowEngineStore.get(this)
        powCoordinator = PowConnectionCoordinator(this)
        powCoordinator.notificationSink = { connected ->
            runCatching { updateNotification(connected) }
        }
        directCoordinator = DirectConnectionCoordinator(this)
        directCoordinator.onMissedExitRetry = {
            serviceScope.launch(Dispatchers.Main) {
                if (activeEngine.isDirect && !disconnectGate.isStopping() && resourcesActive &&
                    ConnectionStateStore.state.value == ConnectionState.CONNECTED && directCoordinator.canChangeExit()
                ) {
                    changeDirectExit()
                }
            }
        }
        networkGuardStore = NetworkGuardStore.get(this)
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            screenOnReceiver,
            android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_ON),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        TunPacketFilter.applyFlags(networkGuardStore.snapshot())
        serviceScope.launch {
            networkGuardStore.settings.collect { flags ->
                TunPacketFilter.applyFlags(flags)
            }
        }
        MonthlyTrafficStore.get(this)
        AutoConnectCoordinator.ensureWatching(this)
        serviceScope.launch {
            combine(
                ExitIpInfoRepository.get(this@AmyraxVpnService).state,
                PowStatusStore.status,
                ConnectionStateStore.state,
            ) { _, _, connection ->
                if (connection == ConnectionState.CONNECTED) connectedCountry()?.countryCode else null
            }
                .distinctUntilChanged()
                .collect { code ->
                    if (ConnectionStateStore.state.value != ConnectionState.CONNECTED) {
                        lastNotifiedCountry = null
                        return@collect
                    }
                    if (code == lastNotifiedCountry) return@collect
                    lastNotifiedCountry = code
                    updateNotification(true)
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_TOGGLE -> requestPauseToggle()
            ACTION_DISCONNECT -> requestDisconnect()
            ACTION_CLOSE -> requestDisconnect(closeAppTasks = true)
            ACTION_APPLY_SMART -> requestApplySmart()
            ACTION_APPLY_DIRECT_EXIT -> requestApplyDirectExit()
            ACTION_REFRESH_LATENCY -> requestLatencyRefresh()
            ACTION_ROUTE_MTU_PROBE -> requestRouteMtuProbe(intent.getStringExtra(EXTRA_ROUTE_PROBE_ID), startId)
            ACTION_CANCEL_ROUTE_MTU_PROBE -> cancelRouteMtuProbe(intent.getStringExtra(EXTRA_ROUTE_PROBE_ID), startId)
            ACTION_APPLY_NETWORK_GUARD -> applyNetworkGuard()
            ACTION_APPLY_DIRECT_WHITELIST -> requestApplyDirectWhitelist()
            ACTION_NETWORK_REPLACED -> requestNetworkRecovery()
            ACTION_CONNECT, VpnService.SERVICE_INTERFACE, null -> {
                val unattended = intent?.getBooleanExtra(AutoConnectCoordinator.EXTRA_UNATTENDED, false) == true
                val start = ConnectRetry.startFor(intent?.action, unattended, ::hasVpnConsent)
                requestConnect(persistent = start.persistent, byUser = start.byUser)
            }
        }
        val guard = networkGuardStore.snapshot()
        return if (
            NetworkGuardPolicy.stayAliveOnSwipe(ConnectionStateStore.state.value) ||
            guard.killSwitch ||
            guard.autoConnect
        ) {
            Service.START_STICKY
        } else {
            Service.START_NOT_STICKY
        }
    }
    
    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    override fun onRevoke() {
        requestDisconnect()
        super.onRevoke()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (NetworkGuardPolicy.stayAliveOnSwipe(ConnectionStateStore.state.value)) {
            AppLogRepository.info(LogSource.SERVICE, "App task removed; keeping the connection")
            super.onTaskRemoved(rootIntent)
            return
        }
        AppLogRepository.info(LogSource.SERVICE, "App task removed; closing because the connection is idle")
        requestDisconnect()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        destroyed = true
        smartWatchJob?.cancel()
        AppLogRepository.info(LogSource.SERVICE, "Connection service stopping")
        ConnectRescueStore.hide()
        SmartStatusStore.clear()
        generation.incrementAndGet()
        connectJob?.cancel()
        directExitJob?.cancel()
        healthJob?.cancel()
        statsJob?.cancel()
        latencyJob?.cancel()
        adaptiveLearningJob?.cancel()
        networkWatchJob?.cancel()
        autoReconnectJob?.cancel()
        val interruptedRouteProbeId = activeRouteProbeId
        routeProbeJob?.cancel()
        runCatching { unregisterReceiver(screenOnReceiver) }
        stopNotificationTraffic(resetCounters = true)
        val workers = serviceScope.coroutineContext[Job]
        if (activeEngine.isPow && !releasedByDisconnect) runCatching { powCoordinator.signalStop() }
        powCoordinator.notificationSink = null
        serviceScope.cancel()
        routeLifecycle.retire(workers) {
            if (!releasedByDisconnect) {
                try {
                    cleanupRoute()
                } catch (error: Throwable) {
                    AppLogRepository.error(LogSource.SERVICE, "Retired VPN service cleanup failed", error)
                    throw error
                }
            }
        }
        if (!ConnectionStateStore.settlePendingError() && ConnectionStateStore.state.value != ConnectionState.ERROR) {
            ConnectionStateStore.markDisconnected()
        }
        interruptedRouteProbeId?.let {
            RouteMtuProbeCoordinator.unregisterCancellation(it)
            RouteMtuProbeCoordinator.fail(it, CancellationException("VPN service stopped"))
        }
        activeRouteProbeId = null
        activeRouteProbeStartId = null
        routeProbeJob = null
        super.onDestroy()
    }

    private fun requestRouteMtuProbe(requestId: String?, startId: Int) {
        val id = requestId?.takeIf(String::isNotBlank)
        val request = id?.let(RouteMtuProbeCoordinator::request)
        if (id == null || request == null) {
            if (routeProbeJob?.isActive == true) {
                activeRouteProbeStartId = startId
            } else if (!resourcesActive && connectJob?.isActive != true) {
                finishIdleForegroundStart(startId)
            }
            return
        }
        if (destroyed || disconnectGate.isStopping() || resourcesActive || connectJob?.isActive == true) {
            RouteMtuProbeCoordinator.fail(id, RouteProbeBusyException("VPN service is already busy"))
            return
        }
        if (routeProbeJob?.isActive == true) {
            activeRouteProbeStartId = startId
            RouteMtuProbeCoordinator.fail(id, RouteProbeBusyException("VPN service is already busy"))
            return
        }
        if (ConnectionStateStore.state.value !in setOf(ConnectionState.DISCONNECTED, ConnectionState.ERROR)) {
            finishIdleForegroundStart(startId)
            RouteMtuProbeCoordinator.fail(id, RouteProbeBusyException("Disconnect before native MTU validation"))
            return
        }
        activeConnectionMode = CONNECTION_MODE_TUNNEL
        try {
            startForegroundNotification(connected = false)
        } catch (error: Throwable) {
            RouteMtuProbeCoordinator.fail(id, error)
            stopSelfResult(startId)
            return
        }
        activeRouteProbeId = id
        activeRouteProbeStartId = startId
        releasedByDisconnect = false
        val job = serviceScope.launch(start = CoroutineStart.LAZY) {
            var completedResult: RouteNativeMtuProbeResult? = null
            var completionError: Throwable? = null
            try {
                routeLifecycle.awaitRetirement()
                completedResult = lifecycleMutex.withLock { performRouteMtuProbe(request) }
            } catch (cancelled: CancellationException) {
                completionError = cancelled
            } catch (error: Throwable) {
                AppLogRepository.warning(LogSource.TUN, "Native Route Speed MTU probe failed", error)
                completionError = error
            } finally {
                val runningJob = coroutineContext[Job]
                withContext(NonCancellable) {
                    lifecycleMutex.withLock {
                        if (activeRouteProbeId == id) runCatching { nativeTunEngine.stop() }
                    }
                    val stopStartId = activeRouteProbeStartId ?: startId
                    if (activeRouteProbeId == id) {
                        activeRouteProbeId = null
                        activeRouteProbeStartId = null
                    }
                    if (routeProbeJob === runningJob) routeProbeJob = null
                    RouteMtuProbeCoordinator.unregisterCancellation(id)
                    val stopped = stopSelfResult(stopStartId)
                    if (stopped && connectJob?.isActive != true && !resourcesActive) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                    }
                    when (val error = completionError) {
                        is CancellationException -> RouteMtuProbeCoordinator.cancel(id)
                        null -> RouteMtuProbeCoordinator.complete(id, checkNotNull(completedResult))
                        else -> RouteMtuProbeCoordinator.fail(id, error)
                    }
                }
            }
        }
        routeProbeJob = job
        RouteMtuProbeCoordinator.registerCancellation(id) { job.cancel() }
        job.start()
    }

    private suspend fun performRouteMtuProbe(
        request: RouteNativeMtuProbeRequest,
    ): RouteNativeMtuProbeResult {
        val underlyingNetwork = checkNotNull(request.underlyingNetwork) {
            "Native MTU validation has no underlying network"
        }
        val currentNetwork = fingerprintResolver.captureAdaptiveContext()
        check(
            currentNetwork.fingerprint.exactStorageKey() == request.expectedNetworkKey &&
                currentNetwork.network?.networkHandle == underlyingNetwork.networkHandle,
        ) {
            "Network changed before native MTU validation"
        }
        val connectivityManager = getSystemService(ConnectivityManager::class.java)
        check(connectivityManager.getNetworkCapabilities(underlyingNetwork) != null) {
            "Underlying network disappeared before native MTU validation"
        }
        val existingVpnNetworks = vpnNetworks(connectivityManager).toSet()
        val candidate = request.candidate
        val settings = prepareSessionPort(candidate.settings.copy(connectionMode = CONNECTION_MODE_TUNNEL).validated())
        runInterruptible {
            nativeTunEngine.start(
                edge = candidate.edge,
                settings = settings,
                profile = request.profile,
                runtimeOptions = candidate.runtimeOptions.copy(quietLogging = true),
                backend = TunBackendStore(this).selected(),
            ) { establishRouteProbeTun(settings, underlyingNetwork) }
        }
        val vpnNetwork = awaitRouteProbeNetwork(connectivityManager, existingVpnNetworks)
        delay(ROUTE_MTU_PROBE_WARMUP_MS)
        val before = nativeTunEngine.stats()
        val dns = dnsProbe.verifyOnNetwork(settings, vpnNetwork)
        val http = tunConnectivityProbe.verifyTunCandidate(vpnNetwork)
        val transfer = RouteTransferProbe().measure(
            measurementMode = RouteTransferMeasurementMode.NATIVE_TUN,
            network = vpnNetwork,
            config = request.transferConfig,
        )
        var after = nativeTunEngine.stats()
        repeat(2) {
            if (after.txBytes <= before.txBytes || after.rxBytes <= before.rxBytes) {
                delay(ROUTE_STATS_SETTLE_MS)
                after = nativeTunEngine.stats()
            }
        }
        val txDelta = (after.txBytes - before.txBytes).coerceAtLeast(0L)
        val rxDelta = (after.rxBytes - before.rxBytes).coerceAtLeast(0L)
        val transferAccepted = transfer.success
        val networkAfterProbe = fingerprintResolver.captureAdaptiveContext()
        val networkStable = networkAfterProbe.fingerprint.exactStorageKey() == request.expectedNetworkKey &&
            networkAfterProbe.network?.networkHandle == underlyingNetwork.networkHandle &&
            connectivityManager.getNetworkCapabilities(underlyingNetwork) != null
        val accepted = http.success && dns.success && transferAccepted && txDelta > 0L && rxDelta > 0L && networkStable
        val detail = buildString {
            append("nativeMtu=${settings.tunMtu}")
            append(" http=${http.succeededTargets}/${http.attemptedTargets}")
            append(" dns=${dns.answerCount}@${dns.latencyMs ?: -1}ms")
            append(" upload=${transfer.uploadBytes}@${transfer.uploadKbps}Kbps")
            append(" download=${transfer.downloadBytes}@${transfer.downloadKbps}Kbps")
            append(" txDelta=$txDelta rxDelta=$rxDelta networkStable=$networkStable accepted=$accepted")
            transfer.endpointFailure?.let { append(" endpoint=${it.kind}:${it.statusCode}") }
            transfer.candidateFailure?.let { append(" failure=[$it]") }
        }
        AppLogRepository.info(LogSource.TUN, "Route Speed native result candidate=${candidate.id} $detail")
        return RouteNativeMtuProbeResult(
            accepted = accepted,
            transfer = transfer,
            httpSucceeded = http.succeededTargets,
            httpAttempted = http.attemptedTargets,
            httpDetail = http.detail,
            dnsSucceeded = dns.success,
            dnsLatencyMs = dns.latencyMs.takeIf { dns.success },
            dnsAnswers = dns.answerCount,
            txDelta = txDelta,
            rxDelta = rxDelta,
            detail = detail,
        )
    }

    private fun establishRouteProbeTun(
        settings: AdvancedSettingsData,
        underlyingNetwork: Network,
    ): android.os.ParcelFileDescriptor? {
        return Builder()
            .setSession("Amyrax VPN MTU probe")
            .setBlocking(false)
            .setMtu(settings.tunMtu)
            .addAddress(settings.tunAddress, 32)
            .routeAroundPrivateLan(settings.tunRoute)
            .addDnsServer(settings.nativeDns)
            .addDisallowedApplication(packageName)
            .apply {
                setUnderlyingNetworks(arrayOf(underlyingNetwork))
                if (settings.ipv4Only) allowFamily(OsConstants.AF_INET)
            }
            .establish()
    }

    private suspend fun awaitRouteProbeNetwork(
        connectivityManager: ConnectivityManager,
        existingVpnNetworks: Set<Network>,
    ): Network {
        val deadline = SystemClock.elapsedRealtime() + ROUTE_VPN_NETWORK_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            val available = vpnNetworks(connectivityManager)
            available.firstOrNull { it !in existingVpnNetworks }?.let { return it }
            delay(ROUTE_VPN_NETWORK_POLL_MS)
        }
        error("Android did not expose a new Route MTU VPN network")
    }

    private fun vpnNetworks(connectivityManager: ConnectivityManager): List<Network> =
        connectivityManager.allNetworks.filter { network ->
            connectivityManager.getNetworkCapabilities(network)
                ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }

    private fun finishIdleForegroundStart(startId: Int) {
        val foregroundStarted = runCatching { startForegroundNotification(connected = false) }.isSuccess
        val stopped = stopSelfResult(startId)
        if (foregroundStarted && stopped) stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun cancelRouteMtuProbe(requestId: String?, startId: Int) {
        val id = requestId
        if (id == null || activeRouteProbeId != id) {
            if (!resourcesActive && connectJob?.isActive != true && routeProbeJob?.isActive != true) {
                stopSelfResult(startId)
            }
            return
        }
        activeRouteProbeStartId = startId
        routeProbeJob?.cancel()
    }

    @Volatile private var queuedConnect: ConnectRetry.Start? = null

    @Synchronized
    private fun requestConnect(persistent: Boolean = false, byUser: Boolean = false) {
        if (destroyed) return
        if (disconnectGate.queueConnect()) {
            if (byUser || queuedConnect?.byUser != true) queuedConnect = ConnectRetry.Start(persistent, byUser)
            AppLogRepository.info(LogSource.SERVICE, "Connect queued until the current disconnect finishes")
            return
        }
        VpnPauseStore.clear()
        activeRouteProbeId?.let {
            routeProbeJob?.cancel()
        }
        if (resourcesActive || connectJob?.isActive == true) return
        releasedByDisconnect = false
        val settings = advancedSettingsStore.snapshot()
        activeConnectionMode = settings.connectionMode
        smartNetwork = smartNetworkKey()
        val ranked = smartStore.ranked(smartNetwork)
        val pass = SmartPass(ranked, endless = persistent)
        smartTrial = if (persistent) null else smartStore.trialFor(smartNetwork, ranked, SystemClock::elapsedRealtime)
        forgetMoves()
        useRoute(pass.current.route, previous = null)
        sessionTunBackend = TunBackendStore(this).selected()
        if (!isProxyMode() && !activeEngine.isDirect) {
            AppLogRepository.info(LogSource.TUN, "[TUN] Selected backend: ${sessionTunBackend.label}")
        }
        ConnectRescueStore.hide()
        NetworkGuardStore.clearUserStopped()
        autoReconnectJob?.cancel()
        if (byUser) autoReconnectAttempts = 0
        AppLogRepository.info(
            LogSource.SERVICE,
            "Connection requested route=${pass.current.route.key} mode=$activeConnectionMode",
        )
        if (activeEngine.isXray) {
            profileStore.clearActive()
        }
        ConnectionStateStore.markConnecting()
        runCatching { getSystemService(NotificationManager::class.java).cancel(FAILURE_NOTIFICATION_ID) }
        try {
            startForegroundNotification(connected = false)
        } catch (error: Throwable) {
            Log.e(TAG, "foreground start failed", error)
            AppLogRepository.error(LogSource.SERVICE, "Foreground service start failed", error)
            ConnectionStateStore.markError()
            stopSelf()
            return
        }

        val token = generation.incrementAndGet()
        connectKind = if (persistent) PendingConnect.UNATTENDED else PendingConnect.BY_HAND
        val job = serviceScope.launch(start = CoroutineStart.LAZY) {
            try {
                routeLifecycle.awaitRetirement()
                var first = true
                val attempt: suspend () -> Unit = {
                    lifecycleMutex.withLock {
                        if (generation.get() != token || destroyed) return@withLock
                        if (!first) {
                            cleanupRoute(holdVpn = true)
                            resourcesActive = false
                        }
                        first = false
                        PowSocksConnectOnly.setTrafficPaused(false)
                        DomesticSocksSplit.setTrafficPaused(false)
                        connectEngine(token, settings) { profileStore.selectedProfile() }
                    }
                }
                if (persistent) {
                    reconnectLoop.bringBack(
                        isFinal = { it is TunBackendStartException || it is LocalPortBusyException },
                        spareBattery = true,
                        pauseMs = { usual -> smartPauseMs(pass, usual) },
                    ) { tryRoute(token, pass, attempt) }
                } else {
                    connectSmart(token, pass, attempt)
                }
            } catch (_: CancellationException) {
                if (activeEngine.isDirect && token != generation.get()) return@launch
                ConnectRescueStore.hide()
                if (
                    activeEngine.isTor &&
                    ConnectionStateStore.state.value != ConnectionState.CONNECTING
                ) {
                    TorStatusStore.reset()
                }
                if (
                    activeEngine.isPow &&
                    ConnectionStateStore.state.value != ConnectionState.CONNECTING
                ) {
                    PowStatusStore.reset()
                }
                if (activeEngine.isDirect && ConnectionStateStore.state.value != ConnectionState.CONNECTING) {
                    DirectStatusStore.reset()
                }
            } catch (noRoute: NoRouteException) {
                XrayFailureStore.set(
                    ConnectRetry.statusMessage(noRoute, noNetwork = deviceHasNoNetwork())
                        .takeIf { it == ConnectFailure.NO_NETWORK || it.startsWith(ClockFault.MARK) }.orEmpty(),
                )
                lifecycleMutex.withLock { failClosedLocked(token) }
            } catch (error: Throwable) {
                if (activeEngine.isDirect && token != generation.get()) return@launch
                ConnectRescueStore.hide()
                if (error is TunBackendStartException || error is LocalPortBusyException) {
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(this@AmyraxVpnService, error.message, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                val status = ConnectRetry.statusMessage(error, noNetwork = deviceHasNoNetwork())
                if (activeEngine.isTor) {
                    TorStatusStore.update(TorPhase.FAILED, 0, status.ifBlank { "Tor connect failed" })
                }
                if (activeEngine.isPow) {
                    PowStatusStore.update(PowPhase.FAILED, 0, status.ifBlank { "PoW connect failed" })
                }
                if (activeEngine.isDirect) {
                    DirectStatusStore.update(DirectPhase.FAILED, 0, status.ifBlank { "Direct connect failed" })
                }
                if (!activeEngine.isTor && !activeEngine.isPow && !activeEngine.isDirect) XrayFailureStore.set(status)
                Log.e(TAG, "connection worker failed", error)
                AppLogRepository.error(LogSource.SERVICE, "Connection worker failed", error)
                lifecycleMutex.withLock {
                    failClosedLocked(token)
                }
            }
        }
        connectJob = job
        job.invokeOnCompletion { if (connectJob === job) connectJob = null }
        job.start()
    }

    /**
     * Takes the routes in turn, best first, until one is up. Every route but the last gets a limited
     * time; those that needed longer come back once more at the end.
     */
    private suspend fun connectSmart(token: Long, pass: SmartPass, attempt: suspend () -> Unit) {
        var tried = 1
        while (true) {
            try {
                val spare = if (smartTrial?.settled == false) TRIAL_SPARE_MS else 0L
                withinBudget(token, pass.current.budgetMs?.plus(spare)) { reconnectLoop.firstConnect(attempt) }
                return
            } catch (miss: Throwable) {
                if (miss is CancellationException && miss !is TimeoutCancellationException) throw miss
                if (generation.get() != token || destroyed) throw miss
                val weighed = miss is WeighedException
                val turn = if (missOf(miss) == SmartMiss.HOPELESS) null else smartTrial?.after(pass.current.route)
                if (turn != null) {
                    if (!weighed) smartStore.recordMissed(smartNetwork, pass.current.route)
                    giveTurn(token, pass, turn)
                    tried++
                    continue
                }
                val hopeless = missOf(miss) == SmartMiss.HOPELESS
                if (movePast(token, pass, miss)) {
                    tried++
                    continue
                }
                throw if (hopeless || tried == 1) miss else java.io.IOException(ConnectFailure.NO_ROUTE, miss)
            }
        }
    }

    /** The route is up, but another may be better; it is remembered and may come back. */
    private class WeighedException : java.io.IOException("weighed, others have their turn")

    @Volatile private var smartTrial: SmartTrial? = null

    private suspend fun giveTurn(token: Long, pass: SmartPass, turn: SmartTry) {
        val before = pass.current.route
        lifecycleMutex.withLock {
            if (generation.get() != token || destroyed) throw CancellationException("stale connect generation")
            cleanupRoute()
            resourcesActive = false
            pass.turnTo(turn)
            useRoute(turn.route, previous = before)
            SmartStatusStore.comparing()
        }
        AppLogRepository.info(
            LogSource.SERVICE,
            if (smartTrial?.settled == true) "The strongest route here is ${turn.route.key}" else "Comparing with ${turn.route.key}",
        )
    }

    /**
     * Measures the route that has just come up and is not in use yet. On a network that is not known this decides
     * whether it stays; everywhere it is what the next connect goes by.
     */
    private suspend fun weighRoute() {
        val trial = smartTrial?.takeIf { !it.settled } ?: return
        val route = activeRoute ?: return
        val pings = coroutineScope {
            List(TRIAL_PINGS) { n -> async { delay(n * 250L); LivePing.firstAnswer(this@AmyraxVpnService, LINK_PROOF_MS) } }.map { it.await() }
        }
        val port = LivePing.socksEndpoint(this).second
        val kbps = withContext(Dispatchers.IO) {
            runCatching {
                com.amyrax.app.engine.tor.TorThroughputProbe.measureCappedKbps(port, bytes = 1_500_000, maxMs = 3_000).toLong()
            }.getOrNull()
        }?.takeIf { it > 0L }
        coroutineContext.ensureActive()
        val quality = LinkQuality.of(pings).copy(kbps = kbps)
        smartStore.recordQuality(smartNetwork, route, quality)
        kbps?.let { smartStore.recordSpeed(smartNetwork, route, it) }
        AppLogRepository.info(
            LogSource.SERVICE,
            "Weighed ${route.key}: ping=${quality.pingMs ?: "-"} ms lost=${quality.lost}/${quality.asked} speed=${kbps ?: "-"} KB/s",
        )
        if (trial.keeps(route, quality)) return
        smartStore.recordConnected(smartNetwork, route)
        throw WeighedException()
    }

    /** One turn of the route whose turn it is. After a miss the next turn belongs to another route. */
    private suspend fun tryRoute(token: Long, pass: SmartPass, attempt: suspend () -> Unit) {
        try {
            withinBudget(token, pass.current.budgetMs, attempt)
        } catch (miss: Exception) {
            if (miss is CancellationException && miss !is TimeoutCancellationException) throw miss
            coroutineContext.ensureActive()
            if (generation.get() != token || destroyed) throw CancellationException("stale connect generation")
            movePast(token, pass, miss)
            throw miss
        }
    }

    private class RouteTimeUpException : java.io.IOException("the route took too long")

    private suspend fun withinBudget(token: Long, budgetMs: Long?, work: suspend () -> Unit) {
        if (budgetMs == null) return work()
        val done = withTimeoutOrNull(budgetMs) {
            work()
            true
        }
        if (done == true) return
        coroutineContext.ensureActive()
        // The time can run out in the very moment the route comes up.
        if (generation.get() == token && resourcesActive && ConnectionStateStore.state.value == ConnectionState.CONNECTED) return
        throw RouteTimeUpException()
    }

    private fun missOf(miss: Throwable): SmartMiss = SmartMissReader.read(
        message = miss.message.orEmpty(),
        timeUp = miss is RouteTimeUpException,
        noNetwork = deviceHasNoNetwork() || miss.message.orEmpty().startsWith(ConnectFailure.NO_NETWORK),
        noVpnPermission = !hasVpnConsent(),
        localPortBusy = miss is LocalPortBusyException || miss is TunBackendStartException,
        clockWrong = ConnectRetry.statusMessage(miss, noNetwork = false).startsWith(ClockFault.MARK),
        networkChanged = ReconnectLoop.isNetworkChange(miss),
    )

    /** Notes the miss and makes the next route the active one. False when there is none left. */
    private suspend fun movePast(token: Long, pass: SmartPass, miss: Throwable): Boolean {
        val failed = pass.current.route
        val kind = missOf(miss)
        if (kind != SmartMiss.HOPELESS) smartStore.recordMissed(smartNetwork, failed)
        val next = pass.next(kind)?.route
        lifecycleMutex.withLock {
            if (generation.get() != token || destroyed) throw CancellationException("stale connect generation")
            cleanupRoute(holdVpn = true)
            resourcesActive = false
            if (next != null && next != failed) useRoute(next, previous = failed)
        }
        ConnectRescueStore.hide()
        AppLogRepository.warning(
            LogSource.SERVICE,
            "Route ${failed.key} did not connect ($kind)" + if (next == null) "" else ", next is ${next.key}",
        )
        return next != null
    }

    /** Another route is waiting, so there is nothing to wait for. Once all had their turn the usual pauses apply. */
    private fun smartPauseMs(pass: SmartPass, usual: Long): Long = if (pass.round == 1) SMART_MOVE_PAUSE_MS else usual

    private fun useRoute(route: SmartRoute, previous: SmartRoute?) {
        SmartRouteSettings.apply(this, route, smartStore.snapshot().goal)
        activeRoute = route
        activeEngine = route.engine
        engineModeStore.followRoute(route.engine)
        XrayFailureStore.clear()
        when {
            route.engine.isTor -> TorStatusStore.reset()
            route.engine.isPow -> PowStatusStore.reset()
            route.engine.isDirect -> DirectStatusStore.reset()
        }
        SmartStatusStore.trying(route, previous)
    }

    private fun smartNetworkKey(): String? =
        runCatching { fingerprintResolver.capture() }.getOrNull()?.takeIf { it.networkHandle >= 0L }?.exactStorageKey()

    private fun forgetMoves() {
        smartTried.clear()
        smartOrigin = null
        smartMovedAtMs = 0L
    }

    /** The user picked another location, config or goal while connected or connecting. */
    private fun requestApplySmart() {
        if (destroyed || disconnectGate.isStopping()) return
        val state = ConnectionStateStore.state.value
        if (state != ConnectionState.CONNECTED && state != ConnectionState.CONNECTING) return
        val ranked = smartStore.ranked(smartNetworkKey())
        val active = activeRoute
        forgetMoves()
        if (state == ConnectionState.CONNECTED && resourcesActive) {
            if (active == ranked.first()) return
            // An engine that already works here only has to change its exit.
            val near = ranked.firstOrNull { it.engine == activeEngine }
            if (near != null && (near == ranked.first() || activeEngine.isDirect) && changesExitLive(near)) {
                AppLogRepository.info(LogSource.SERVICE, "Changing the exit from ${active?.key} to ${near.key}")
                SmartRouteSettings.apply(this, near, smartStore.snapshot().goal)
                activeRoute = near
                SmartStatusStore.up(near)
                when {
                    near.engine.isDirect -> requestApplyDirectExit()
                    near.engine.isTor -> requestApplyTorExit()
                    else -> requestSwitchProfile()
                }
                if (ConnectionStateStore.state.value == ConnectionState.CONNECTED) startSmartWatch(generation.get())
                return
            }
        }
        routeProbeJob?.cancel()
        scheduleRuntimeRecovery(
            generation.get(), "The chosen connection changed", penalizeCandidate = false,
            replacePendingConnect = true, routes = ranked, asked = true,
        )
    }

    private fun changesExitLive(route: SmartRoute): Boolean = when {
        route.engine.isDirect -> directCoordinator.canChangeExit() && !DirectStatusStore.status.value.openRung
        route.engine.isTor -> torCoordinator.isDaemonRunning()
        route.engine.isXray -> true
        else -> false
    }

    /** Measures the route that came up, remembers it, and moves on when it is poor and a better one is known. */
    private fun startSmartWatch(token: Long) {
        smartWatchJob?.cancel()
        val route = activeRoute ?: return
        val network = smartNetwork
        val job = serviceScope.launch {
            fun mine() = token == generation.get() && resourcesActive && !destroyed && activeRoute == route
            val receivedBefore = activeStats().rxBytes
            delay(SMART_SETTLE_MS)
            if (!mine()) return@launch
            if (!exitArrived(route)) {
                if (!mine()) return@launch
                AppLogRepository.warning(LogSource.SERVICE, "The exit of ${route.key} did not come")
                smartStore.recordMissed(network, route)
                smartTried += route
                val next = smartStore.ranked(network).firstOrNull { it !in smartTried }
                if (next != null) {
                    moveTo(token, next, route, "its exit did not come", backFirst = false)
                    return@launch
                }
            }
            val window = ArrayDeque<Long?>()
            while (window.size < SMART_FIRST_PINGS) {
                if (window.isNotEmpty()) delay(SMART_PING_GAP_MS)
                window += pingLink(::mine) ?: return@launch
            }
            val answers = LinkQuality.of(window.map { it.takeIf { ms -> ms != NO_ANSWER } })
            val idle = activeStats().rxBytes - receivedBefore < SmartPolicy.UNUSED_BYTES
            val first = if (answers.pingMs == null || !idle) answers else answers.copy(kbps = testSpeed(route, network))
            if (!mine()) return@launch
            smartStore.recordQuality(network, route, first)
            SmartStatusStore.measured(route, first)
            AppLogRepository.info(
                LogSource.SERVICE,
                "Route ${route.key}: ping=${first.pingMs ?: "-"} ms jitter=${first.jitterMs} ms lost=${first.lost}/${first.asked} " +
                    "speed=${first.kbps ?: "-"} KB/s " +
                    "${first.grade} score=${smartStore.score(route, network)}",
            )
            // Slow is no reason to leave: another route has another address and would break what is open.
            if (serverless(route) && leaveForBetter(token, route, LinkGrade.POOR, network)) return@launch
            var poor = 0
            while (true) {
                val lit = isScreenInteractive()
                delayOrScreenOn(screenOnSignal, lit, if (lit) SMART_WATCH_MS else SMART_WATCH_DARK_MS)
                if (!mine()) return@launch
                if (!isScreenInteractive() || deviceHasNoNetwork() || engineIsBusy()) continue
                val answer = pingLink(::mine) ?: if (mine()) continue else return@launch
                window += answer
                while (window.size > SMART_WINDOW) window.removeFirst()
                val now = LinkQuality.of(window.map { it.takeIf { ms -> ms != NO_ANSWER } })
                SmartStatusStore.measured(route, now)
                smartStore.recordRan(network, route, TrafficStatsStore.stats.value.downloadBytesPerSecond / 1024L)
                poor = if (gradeOf(route, now) == LinkGrade.POOR) poor + 1 else 0
                if (poor < SMART_POOR_ROUNDS) continue
                poor = 0
                smartStore.recordQuality(network, route, now)
                if (!serverless(route)) continue
                smartStore.recordBroke(network, route)
                if (leaveForBetter(token, route, LinkGrade.POOR, network)) return@launch
            }
        }
        smartWatchJob = job
        job.invokeOnCompletion { if (smartWatchJob === job) smartWatchJob = null }
    }

    /** A short download, at most 1.5 MB. Null when it is not due; Tor tests its bridges by itself. */
    private suspend fun testSpeed(route: SmartRoute, network: String?): Long? {
        if (route.engine.isTor || !isScreenInteractive()) return null
        val networks = getSystemService(ConnectivityManager::class.java)
        val metered = networks?.activeNetwork?.let(networks::getNetworkCapabilities)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) != true
        if (!smartStore.wantsSpeedTest(network, route, metered)) return null
        val port = LivePing.socksEndpoint(this).second
        val kbps = withContext(Dispatchers.IO) {
            runCatching { com.amyrax.app.engine.tor.TorThroughputProbe.measureCappedKbps(port, bytes = 1_500_000, maxMs = 2_500).toLong() }.getOrNull()
        }?.takeIf { it > 0L } ?: return null
        coroutineContext.ensureActive()
        smartStore.recordSpeed(network, route, kbps)
        return kbps
    }

    /** Milliseconds, [NO_ANSWER], or null when this is not the moment to ask. */
    private suspend fun pingLink(mine: () -> Boolean): Long? {
        LivePing.awaitChipSlot(this) { mine() }
        if (!mine() || VpnPauseStore.isPaused()) return null
        val ms = runCatching { LivePing.measureQuick(this) }.getOrNull()
        coroutineContext.ensureActive()
        return if (mine() && !VpnPauseStore.isPaused()) ms ?: NO_ANSWER else null
    }

    private fun engineIsBusy(): Boolean = when {
        activeEngine.isPow -> powCoordinator.isRetuning() || powCoordinator.isAwaitingNetworkRestore()
        activeEngine.isDirect -> directCoordinator.changingExit
        else -> false
    }

    /** Direct can fall back to a connection without any server; blocked addresses stay closed on it. */
    private fun serverless(route: SmartRoute): Boolean {
        val status = DirectStatusStore.status.value
        return route.engine.isDirect && !status.usingWireGuard && !status.openRung &&
            DirectEngineStore.get(this).snapshot().wireGuardOverDirect
    }

    private fun gradeOf(route: SmartRoute, quality: LinkQuality): LinkGrade =
        if (serverless(route)) LinkGrade.POOR else quality.grade

    private suspend fun exitArrived(route: SmartRoute): Boolean {
        val particular = route.country.isNotEmpty() || smartStore.snapshot().goal == SmartGoal.MORE_SITES
        return when (route.kind) {
            SmartRouteKind.DIRECT_RISEUP, SmartRouteKind.DIRECT_PSIPHON, SmartRouteKind.DIRECT_GATE -> {
                val status = withTimeoutOrNull(SMART_EXIT_WAIT_MS) {
                    DirectStatusStore.status.first { it.pendingExit == null && (it.missedExit != null || it.exitCountryCode.isNotEmpty()) }
                } ?: return false
                status.missedExit == null && (route.country.isEmpty() || status.exitCountryCode.equals(route.country, ignoreCase = true))
            }
            SmartRouteKind.POW_CHAIN -> !particular ||
                withTimeoutOrNull(SMART_EXIT_WAIT_MS) { PowLiveExit.path.first { it.warpInstead.isEmpty() } } != null
            else -> true
        }
    }

    /** At most one move in [SMART_REST_MS]; if the new route is no better, back to where it came from. */
    private fun leaveForBetter(token: Long, route: SmartRoute, grade: LinkGrade, network: String?): Boolean {
        if (grade != LinkGrade.POOR || !isScreenInteractive()) return false
        val origin = smartOrigin
        if (origin != null) {
            smartOrigin = null
            if (smartStore.score(origin, network) <= smartStore.score(route, network)) return false
            moveTo(token, origin, route, "it is no better than ${origin.key}")
            smartOrigin = null
            return true
        }
        val now = SystemClock.elapsedRealtime()
        if (smartMovedAtMs != 0L) {
            if (now - smartMovedAtMs < SMART_REST_MS) return false
            smartTried.clear()
        }
        smartTried += route
        val better = smartStore.betterThan(route, grade, network, smartTried) ?: return false
        moveTo(token, better, route, "the link is poor")
        return true
    }

    /** [backFirst]: the old route worked, only slowly, so it is the first to return to when [next] fails. */
    private fun moveTo(token: Long, next: SmartRoute, from: SmartRoute, why: String, backFirst: Boolean = true) {
        AppLogRepository.info(LogSource.SERVICE, "Moving from ${from.key} to ${next.key}: $why")
        smartOrigin = from.takeIf { backFirst }
        smartMovedAtMs = SystemClock.elapsedRealtime()
        smartTried += next
        val rest = smartStore.ranked(smartNetwork).filter { it != next && it != from }
        scheduleRuntimeRecovery(
            token, "moving to ${next.key}: $why", penalizeCandidate = false,
            routes = if (backFirst) listOf(next, from) + rest else listOf(next) + rest + from,
            firstBudgetMs = SMART_TRIAL_MS.takeIf { backFirst },
        )
    }

    private fun requestPauseToggle() {
        if (ConnectionStateStore.state.value != ConnectionState.CONNECTED || !resourcesActive) {
            AppLogRepository.info(LogSource.SERVICE, "Pause ignored; not connected")
            return
        }
        val nowPaused = VpnPauseStore.toggle()
        AppLogRepository.info(LogSource.SERVICE, if (nowPaused) "Tunnel paused (direct)" else "Tunnel resumed")
        if (nowPaused) directRepair?.cancel()
        changeRouting {
            val paused = VpnPauseStore.isPaused()
            try {
                applyPauseRouting(paused)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                AppLogRepository.error(LogSource.SERVICE, "Pause apply failed; reverting", error)
                VpnPauseStore.setPaused(!paused)
                PowSocksConnectOnly.setTrafficPaused(!paused)
                DomesticSocksSplit.setTrafficPaused(!paused)
                // Without a word the button would only jump back.
                if (error is com.amyrax.app.engine.pow.PowPauseUnavailable) {
                    serviceScope.launch(Dispatchers.Main) {
                        runCatching {
                            val persian = LanguageStore.get(this@AmyraxVpnService).snapshot() == DrawerLanguage.PERSIAN
                            val text = if (persian) "با این خروجی در حالت پروکسی، توقف موقت کار نمی‌کند." else error.message
                            android.widget.Toast.makeText(this@AmyraxVpnService, text, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            updateNotification(connected = true)
        }
    }

    private fun changeRouting(change: suspend () -> Unit) {
        serviceScope.launch(routingChanges) {
            lifecycleMutex.withLock {
                if (resourcesActive && !destroyed && !disconnectGate.isStopping()) change()
            }
        }
    }

    private suspend fun applyPauseRouting(paused: Boolean) {
        PowSocksConnectOnly.setTrafficPaused(paused)
        DomesticSocksSplit.setTrafficPaused(paused)
        when {
            activeEngine.isPow || activeEngine.isTor -> {
                if (activeEngine.isPow) powCoordinator.pauseTraffic(paused)
                AppLogRepository.info(
                    LogSource.SERVICE,
                    if (paused) "Pause applied (PoW/Tor SOCKS direct-only)" else "Resume applied (PoW/Tor tunnel restored)",
                )
            }
            activeEngine.isDirect -> {
                val settings = advancedSettingsStore.snapshot().withSessionPort()
                if (isProxyMode()) {
                    // Rebuild process config on the same session path.
                    directCoordinator.reloadForPause(settings, proxyMode = true)
                } else {
                    runInterruptible { directCoordinator.reloadKeepingTun(settings) }
                }
                AppLogRepository.info(
                    LogSource.SERVICE,
                    "Direct config reloaded pause=$paused (default route plain/direct)",
                )
            }
            else -> {
                val edge = activeEdge
                val candidate = activeCandidate
                if (edge == null || candidate == null) {
                    error("Pause: missing active edge/candidate while connected")
                }
                val profile = profileStore.activeProfile() ?: profileStore.selectedProfile()
                if (isProxyMode()) {
                    proxyCore.start(edge, candidate.settings, profile, candidate.runtimeOptions)
                } else {
                    runInterruptible {
                        nativeTunEngine.reloadKeepingTun(
                            edge,
                            candidate.settings,
                            profile,
                            candidate.runtimeOptions,
                            aiRoute = aiRoutePlan,
                        )
                    }
                }
                AppLogRepository.info(
                    LogSource.SERVICE,
                    if (paused) "Xray reloaded: all traffic -> direct (pause)" else "Xray reloaded: tunnel routing restored",
                )
            }
        }
    }

    private fun requestApplyDirectWhitelist() {
        if (ConnectionStateStore.state.value != ConnectionState.CONNECTED || !resourcesActive) {
            AppLogRepository.info(LogSource.SERVICE, "Direct whitelist apply skipped; not connected")
            return
        }
        changeRouting {
            try {
                applyDirectWhitelistRouting()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                AppLogRepository.error(LogSource.SERVICE, "Direct whitelist apply failed", error)
            }
        }
    }

    private suspend fun applyDirectWhitelistRouting() {
        val hosts = com.amyrax.app.settings.DirectDomainWhitelist.snapshotOrEmpty()
        AppLogRepository.info(
            LogSource.SERVICE,
            "Applying direct whitelist (${hosts.size}): ${hosts.take(8).joinToString()}",
        )
        when {
            activeEngine.isPow || activeEngine.isTor -> {
                AppLogRepository.info(LogSource.SERVICE, "Whitelist live for PoW/Tor SOCKS (no reload)")
            }
            activeEngine.isDirect -> {
                val settings = advancedSettingsStore.snapshot().withSessionPort()
                if (isProxyMode()) {
                    directCoordinator.reloadForPause(settings, proxyMode = true)
                } else {
                    runInterruptible { directCoordinator.reloadKeepingTun(settings) }
                }
            }
            else -> {
                val edge = activeEdge
                val candidate = activeCandidate
                if (edge == null || candidate == null) {
                    AppLogRepository.warning(LogSource.SERVICE, "Whitelist apply: missing edge/candidate")
                    return
                }
                val profile = profileStore.activeProfile() ?: profileStore.selectedProfile()
                if (isProxyMode()) {
                    proxyCore.start(edge, candidate.settings, profile, candidate.runtimeOptions)
                } else {
                    runInterruptible {
                        nativeTunEngine.reloadKeepingTun(
                            edge,
                            candidate.settings,
                            profile,
                            candidate.runtimeOptions,
                            aiRoute = aiRoutePlan,
                        )
                    }
                }
            }
        }
    }

    private fun endPause() {
        VpnPauseStore.clear()
        PowSocksConnectOnly.setTrafficPaused(false)
        DomesticSocksSplit.setTrafficPaused(false)
    }

    @Synchronized
    private fun requestDisconnect(closeAppTasks: Boolean = false) {
        if (destroyed) return
        endPause()
        AppLogRepository.info(LogSource.SERVICE, "Disconnect requested")
        NetworkGuardStore.markUserStopped()
        autoReconnectJob?.cancel()
        ConnectRescueStore.hide()
        SmartStatusStore.clear()
        smartWatchJob?.cancel()
        if (disconnectGate.repeatStop(closeAppTasks)) {
            AppLogRepository.info(LogSource.SERVICE, "Disconnect already in progress")
            if (activeEngine.isPow) runCatching { powCoordinator.signalStop() }
            return
        }
        activeRouteProbeId?.let {
            routeProbeJob?.cancel()
        }
        ConnectionStateStore.tryBeginDisconnect()
        val stopToken = generation.incrementAndGet()
        disconnectGate.begin(stopToken, closeAppTasks)
        if (activeEngine.isPow) runCatching { powCoordinator.signalStop() }
        if (activeEngine.isTor) runCatching { torCoordinator.signalStop() }
        val changes = listOfNotNull(routeProbeJob, connectJob, directExitJob).distinct()
        val checks =
            listOfNotNull(healthJob, statsJob, latencyJob, adaptiveLearningJob, networkWatchJob, torExitJob) - changes.toSet()
        (changes + checks).forEach { it.cancel() }
        routingChanges.cancelChildren()
        val job = serviceScope.launch {
            try {
                changes.joinAll()
                awaitChecks(checks)
                routeLifecycle.awaitRetirement()
                healthJob = null
                statsJob = null
                latencyJob = null
                adaptiveLearningJob = null
                networkWatchJob = null
                lifecycleMutex.withLock {
                    if (generation.get() != stopToken || destroyed) return@launch
                    cleanupRoute()
                    resourcesActive = false
                    releasedByDisconnect = true
                }
                AppLogRepository.info(LogSource.SERVICE, "Disconnected; connection resources released")
                withContext(Dispatchers.Main.immediate) { finishDisconnect(stopToken) }
            } catch (error: Throwable) {
                if (!isActive) {
                    AppLogRepository.info(LogSource.SERVICE, "Disconnect teardown interrupted")
                    return@launch
                }
                AppLogRepository.error(LogSource.SERVICE, "Disconnect teardown failed", error)
                resourcesActive = false
                withContext(Dispatchers.Main.immediate) { finishDisconnect(stopToken) }
            }
        }
        serviceScope.launch {
            delay(DISCONNECT_DRAIN_WARNING_MS)
            if (!job.isCompleted) warnDisconnectStillDraining(stopToken)
        }
    }

    private suspend fun awaitChecks(checks: List<Job>) {
        if (withTimeoutOrNull(DISCONNECT_CHECKS_MS) { checks.joinAll() } == null) {
            AppLogRepository.info(LogSource.SERVICE, "A check is still waiting for the network; stopping without it")
        }
    }

    @Synchronized
    private fun warnDisconnectStillDraining(stopToken: Long) {
        if (destroyed || generation.get() != stopToken || !disconnectGate.isStopping(stopToken)) return
        AppLogRepository.warning(LogSource.SERVICE, "Disconnect still draining; keeping reconnect queued")
        if (activeEngine.isPow) runCatching { powCoordinator.signalStop() }
    }

    @Synchronized
    private fun finishDisconnect(stopToken: Long) {
        val completion = disconnectGate.finish(stopToken) ?: return
        if (destroyed || generation.get() != stopToken) return
        ConnectionStateStore.markDisconnected()
        if (completion.reconnect) {
            AppLogRepository.info(LogSource.SERVICE, "Running the connect that was queued during disconnect")
            val queued = queuedConnect
            queuedConnect = null
            requestConnect(persistent = queued?.persistent == true, byUser = queued?.byUser == true)
            return
        }
        queuedConnect = null
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        if (completion.closeTasks) {
            runCatching { finishAppTasks() }
        }
        stopSelf()
    }

    private fun finishAppTasks() {
        getSystemService(ActivityManager::class.java).appTasks.forEach { task ->
            runCatching { task.finishAndRemoveTask() }
        }
    }

    private fun requestSwitchProfile() {
        if (!activeEngine.isXray) return
        val selected = profileStore.selectedProfile()
        val active = profileStore.activeProfile()
        if (active?.id == selected.id) {
            AppLogRepository.info(LogSource.SERVICE, "Profile switch skipped; ${selected.name} is already active")
            return
        }
        if (ConnectionStateStore.state.value != ConnectionState.CONNECTED || !resourcesActive) {
            AppLogRepository.info(LogSource.SERVICE, "Profile switch deferred; ${selected.name} is selected for the next connection")
            return
        }

        AppLogRepository.info(LogSource.SERVICE, "Switching active profile to ${selected.name}")
        val token = generation.incrementAndGet()
        ConnectionStateStore.markConnecting()
        runCatching { updateNotification(connected = false) }

        val checks = listOfNotNull(healthJob, statsJob, latencyJob, adaptiveLearningJob, networkWatchJob)
        checks.forEach { it.cancel() }
        startSwitchJob(token, active, checks)
    }

    private fun startSwitchJob(token: Long, previous: ProxyProfile?, checks: List<Job>) {
        val job = serviceScope.launch {
            var failed: ProxyProfile? = null
            try {
                awaitChecks(checks)
                healthJob = null
                statsJob = null
                latencyJob = null
                adaptiveLearningJob = null
                networkWatchJob = null
                lifecycleMutex.withLock {
                    cleanupRoute(holdVpn = true)
                    resourcesActive = false
                    profileStore.clearActive()
                    val settings = advancedSettingsStore.snapshot()
                    val latestSelection = profileStore.selectedProfile()
                    AppLogRepository.info(LogSource.SERVICE, "Reconnecting with ${latestSelection.name}")
                    val up = try {
                        connectXray(token, settings, latestSelection, failClosed = false)
                    } catch (miss: Exception) {
                        if (miss is CancellationException && miss !is TimeoutCancellationException) throw miss
                        coroutineContext.ensureActive()
                        AppLogRepository.error(LogSource.SERVICE, "Profile switch failed", miss)
                        false
                    }
                    if (!up && token == generation.get()) {
                        cleanupRoute(holdVpn = true)
                        resourcesActive = false
                        failed = latestSelection
                    }
                }
            } catch (_: CancellationException) {
                
            } catch (error: Throwable) {
                Log.e(TAG, "profile switch failed", error)
                AppLogRepository.error(LogSource.SERVICE, "Profile switch failed", error)
                lifecycleMutex.withLock {
                    failClosedLocked(token)
                }
            }
            failed?.let { returnFromFailedSwitch(token, previous, it) }
        }
        switchPrevious = previous
        connectKind = PendingConnect.SWITCH
        connectJob = job
        job.invokeOnCompletion { if (connectJob === job) connectJob = null }
    }

    private fun requestApplyTorExit() {
        if (!engineModeStore.snapshot().isTor) return
        val state = ConnectionStateStore.state.value
        if (state != ConnectionState.CONNECTED && state != ConnectionState.CONNECTING) {
            AppLogRepository.info(LogSource.TOR, "Exit country saved for the next Tor connection")
            return
        }
        val raw = torEngineStore.snapshot()
        val torSettings = if (raw.validated().exitCountryCode.isNotEmpty() && !raw.exitStrict) {
            raw.copy(exitStrict = true).validated().also { torEngineStore.save(it) }
        } else {
            raw
        }
        val country = torSettings.validated().exitCountryCode.ifBlank { if (torSettings.fastExit) "fast" else "auto" }
        if (state == ConnectionState.CONNECTED && torCoordinator.isDaemonRunning()) {
            val token = generation.get()
            val previous = torExitJob
            previous?.cancel()
            val job = serviceScope.launch(start = CoroutineStart.LAZY) {
                // Two at once could leave the older country in Tor.
                previous?.join()
                if (token != generation.get()) return@launch
                runCatching { torCoordinator.applyExitCountry(torSettings) }.onFailure {
                    if (!isActive || token != generation.get()) return@onFailure
                    AppLogRepository.error(LogSource.TOR, "Live ExitNodes={$country} failed", it)
                    if (!torCoordinator.isDaemonRunning()) {
                        scheduleRuntimeRecovery(token, "Tor exit change failed", penalizeCandidate = false)
                    }
                }
            }
            torExitJob = job
            job.invokeOnCompletion { if (torExitJob === job) torExitJob = null }
            job.start()
            return
        }
        AppLogRepository.info(LogSource.TOR, "Reconnecting Tor engine for ExitNodes={$country}")
        reconnectForExit(EngineMode.TOR_WEBTUNNEL, "Tor exit country changed")
        TorStatusStore.update(TorPhase.STARTING, 0, "Reconnecting for ExitNodes={$country}")
    }

    private fun reconnectForExit(engine: EngineMode, reason: String) {
        ConnectRescueStore.hide()
        activeEngine = engine
        routeProbeJob?.cancel()
        scheduleRuntimeRecovery(generation.get(), reason, penalizeCandidate = false, replacePendingConnect = true, asked = true)
    }

    private fun requestLatencyRefresh() {
        if (
            ConnectionStateStore.state.value != ConnectionState.CONNECTED ||
            !resourcesActive
        ) {
            return
        }

        latencyJob?.cancel()
        ConnectionMetricsStore.beginLatencyMeasurement()
        val job = serviceScope.launch {
            try {
                LivePing.awaitChipSlot(this@AmyraxVpnService) {
                    resourcesActive &&
                        ConnectionStateStore.state.value == ConnectionState.CONNECTED
                }
                if (!resourcesActive) return@launch
                val sample = runCatching { LivePing.measure(this@AmyraxVpnService) }.getOrNull()
                ensureActive()
                if (sample != null) ConnectionMetricsStore.publishLivePing(sample)
                else ConnectionMetricsStore.finishLatencyMeasurement()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppLogRepository.warning(LogSource.SERVICE, "Latency sampling failed", error)
                ConnectionMetricsStore.finishLatencyMeasurement()
            }
        }
        latencyJob = job
        job.invokeOnCompletion { if (latencyJob === job) latencyJob = null }
    }

    private fun prepareSessionPort(settings: AdvancedSettingsData): AdvancedSettingsData {
        val userPort = settings.socksPort.takeIf { settings.connectionMode == CONNECTION_MODE_PROXY }
        LocalPorts.prepare(this, userPort, settings.socksPort)
        return settings.withSessionPort()
    }

    private fun AdvancedSettingsData.withSessionPort() = copy(socksPort = LocalPorts.of(socksPort))

    private suspend fun connectXray(
        token: Long,
        settings: AdvancedSettingsData,
        profile: ProxyProfile,
        recovering: Boolean = false,
        failClosed: Boolean = true,
        blameServer: Boolean = true,
    ): Boolean {
        if (!profile.isAuto) {
            AutoBootstrapStore.reset()
            activeAutoUri = null
            com.amyrax.app.auto.XrayLiveFlow.beginManual(profile.name)
            com.amyrax.app.auto.XrayLiveFlow.start(com.amyrax.app.auto.XrayFlowStageId.CONNECT, profile.name)
            return connectRoutes(token, settings, profile, failClosed = failClosed)
        }
        return connectAuto(token, settings, recovering, failClosed, blameServer)
    }

    private suspend fun connectEngine(
        token: Long,
        settings: AdvancedSettingsData,
        recovering: Boolean = false,
        blameServer: Boolean = true,
        profile: () -> ProxyProfile,
    ) {
        when {
            activeEngine.isTor -> connectTorEngine(token, settings)
            activeEngine.isPow -> connectPowEngine(token, settings)
            activeEngine.isDirect -> connectDirectEngine(token, settings)
            else -> if (!connectXray(token, settings, profile(), recovering, failClosed = false, blameServer = blameServer)) throw NoRouteException()
        }
    }

    private class NoRouteException : java.io.IOException("no route worked")

    private val reconnectLoop by lazy {
        ReconnectLoop(
            network = { runCatching { fingerprintResolver.capture() }.getOrNull()?.takeIf { it.networkHandle >= 0L } },
            same = NetworkFingerprint::isSameUnderlyingNetwork,
            screenOn = ::isScreenInteractive,
            waiting = ConnectionStateStore::reconnectWaits,
            clock = SystemClock::elapsedRealtime,
            onMiss = { miss, nextInMs ->
                AppLogRepository.warning(LogSource.SERVICE, "Not connected yet, next try in ${nextInMs / 1_000} s", miss)
                if (activeEngine.isXray) com.amyrax.app.auto.XrayLiveFlow.failRunning("وصل نشد؛ دوباره امتحان می‌شود")
            },
        )
    }

    private var autoSpeedJob: kotlinx.coroutines.Job? = null

    private fun scheduleAutoSpeedRanking(
        token: Long,
        snapshot: UnderlyingNetworkSnapshot,
        settings: AdvancedSettingsData,
        systemDns: List<java.net.InetAddress>,
    ) {
        autoSpeedJob?.cancel()
        val power = getSystemService(PowerManager::class.java)
        fun wanted() = token == generation.get() && power?.isInteractive != false
        autoSpeedJob = serviceScope.launch {
            delay(AUTO_SPEED_DELAY_MS)
            if (!wanted()) return@launch
            com.amyrax.app.auto.XrayLiveFlow.start(com.amyrax.app.auto.XrayFlowStageId.SPEED_RANK, "دانلود ۲۵۶KB از کانفیگ‌های برتر")
            val self = coroutineContext[Job]
            val watcher = launch {
                while (wanted()) delay(1_000)
                self?.cancel()
            }
            try {
                runCatching { autoBootstrapper.measureSpeeds(snapshot, settings, systemDns, ::wanted) }
            } finally {
                watcher.cancel()
                com.amyrax.app.auto.XrayLiveFlow.done(com.amyrax.app.auto.XrayFlowStageId.SPEED_RANK)
            }
        }
    }

    private suspend fun connectAuto(
        token: Long,
        settings: AdvancedSettingsData,
        recovering: Boolean,
        failClosed: Boolean,
        blameServer: Boolean,
    ): Boolean {
        AutoBootstrapStore.begin()
        com.amyrax.app.auto.XrayLiveFlow.reset()
        if (recovering && blameServer) com.amyrax.app.auto.XrayLiveFlow.branch("پایش سلامت", "کانفیگ فعلی جواب نداد", "۳ کانفیگ بعدی")
        val snapshot = fingerprintResolver.captureAdaptiveContext()
        val systemDns = runCatching {
            val cm = getSystemService(android.net.ConnectivityManager::class.java)
            snapshot.network?.let { cm?.getLinkProperties(it)?.dnsServers }.orEmpty()
                .filterIsInstance<java.net.Inet4Address>()
        }.getOrDefault(emptyList())
        val failedUri = autoFailedUri(activeAutoUri, recovering, blameServer)
        val keptUri = activeAutoUri.takeIf { recovering && !blameServer }
        activeAutoUri = null
        if (failedUri != null) {
            autoBootstrapper.recordFailure(snapshot, failedUri)
            AppLogRepository.warning(LogSource.ADAPTIVE, "AUTO config failed health check; trying the next cached configs")
        }

        val failedRoutes = FailedRoutes()
        suspend fun tryEntries(uris: List<String>, patient: Boolean, lastTry: Boolean): Boolean {
            for (uri in uris) {
                coroutineContext.ensureActive()
                if (token != generation.get()) throw CancellationException("stale connect generation")
                val candidate = autoBootstrapper.profileFor(uri, snapshot, systemDns) ?: continue
                AutoBootstrapStore.stage(AutoStage.CONNECT, AutoStageState.RUNNING, candidate.name.removePrefix("Auto · "))
                com.amyrax.app.auto.XrayLiveFlow.start(com.amyrax.app.auto.XrayFlowStageId.CONNECT, candidate.name.removePrefix("Auto · "))
                AppLogRepository.info(LogSource.ADAPTIVE, "AUTO connecting with ${candidate.name}")
                if (connectRoutes(token, settings, candidate, failClosed = false, allowRescue = false, patient = patient, failedRoutes = failedRoutes)) {
                    activeAutoUri = uri
                    autoBootstrapper.recordSuccess(snapshot, uri)
                    AutoBootstrapStore.stage(AutoStage.CONNECT, AutoStageState.DONE)
                    scheduleAutoSpeedRanking(token, snapshot, settings, systemDns)
                    return true
                }
                if (lastTry) autoBootstrapper.recordFailure(snapshot, uri)
                com.amyrax.app.auto.XrayLiveFlow.branch("اتصال", candidate.name.removePrefix("Auto · "), "کانفیگ بعدی")
            }
            return false
        }

        val cached = autoReconnectOrder(autoBootstrapper.healthy(snapshot).map(AutoRankedEntry::uri), failedUri, keptUri)
        if (cached.isNotEmpty()) {
            AppLogRepository.info(LogSource.ADAPTIVE, "AUTO using ${cached.size} cached configs for this network")
            listOf(AutoStage.OPERATOR, AutoStage.LIST, AutoStage.CLEAN_IP, AutoStage.TEST).forEach {
                AutoBootstrapStore.stage(it, AutoStageState.SKIPPED)
            }
            com.amyrax.app.auto.XrayLiveFlow.AUTO_STAGES.forEach {
                com.amyrax.app.auto.XrayLiveFlow.skip(it, "از رتبه‌بندی ذخیره‌شده‌ی این شبکه (${cached.size})")
            }
            val tries = com.amyrax.app.auto.savedServerTries(cached.take(AUTO_FAILOVER_TRIES))
            if (tries.any { tryEntries(listOf(it.uri), it.patient, it.last) }) return true
            AppLogRepository.warning(LogSource.ADAPTIVE, "AUTO cached configs failed; re-bootstrapping")
            AutoBootstrapStore.begin()
            com.amyrax.app.auto.XrayLiveFlow.branch("کانفیگ‌های ذخیره‌شده", "هیچ‌کدام وصل نشد", "جستجوی تازه")
        }

        cleanupRoute(holdVpn = true)
        val ranked = autoBootstrapper.bootstrap(snapshot, settings, systemDns)
            .map(AutoRankedEntry::uri)
            .filter { it != failedUri }
        val best = ranked.take(AUTO_FAILOVER_TRIES)
        if (tryEntries(best, patient = false, lastTry = false)) return true
        if (tryEntries(best, patient = true, lastTry = true)) return true
        if (AutoBootstrapStore.snapshot.value.error.isBlank()) {
            AutoBootstrapStore.fail("اتصال به کانفیگ‌های تست‌شده ناموفق بود؛ دوباره تلاش کنید یا کانفیگ خودتان را وارد کنید")
        }
        AppLogRepository.error(LogSource.SERVICE, "AUTO found no working config for this network")
        if (failClosed) failClosedLocked(token)
        return false
    }

    private suspend fun connectRoutes(
        token: Long,
        settings: AdvancedSettingsData,
        profile: ProxyProfile,
        failClosed: Boolean = true,
        allowRescue: Boolean = true,
        patient: Boolean = false,
        failedRoutes: FailedRoutes = FailedRoutes(),
    ): Boolean {
        activeConnectionMode = settings.connectionMode
        var lastFailure: Throwable? = null
        var bestReport: AdaptiveProbeReport? = null
        val networkContext = fingerprintResolver.captureAdaptiveContext()
        val fingerprint = networkContext.fingerprint
        val signature = adaptivePlanner.signature(settings, profile)
        val savedChampionId = adaptiveProfileStore.savedRoute(fingerprint, profile, signature)?.id
        val savedBackupId = adaptiveProfileStore.savedBackupRoute(fingerprint, profile, signature)?.id
        val learnedWinnerId = adaptiveProfileStore.winner(fingerprint, profile, signature)
        fun routeSource(candidate: AdaptiveCandidate): String = when (candidate.id) {
            savedChampionId -> "SAVED_CHAMPION"
            savedBackupId -> "SAVED_BACKUP"
            AdaptiveCandidatePlanner.CONNECT_LAST_GOOD_ID -> "CONNECT_LAST_GOOD"
            learnedWinnerId -> "LEARNED_WINNER"
            else -> "ADAPTIVE_FALLBACK"
        }
        fun persistWorkingPool(pool: ConnectPoolSelection, candidate: AdaptiveCandidate) {
            val workingEdge = candidate.edge.takeIf(::persistableConnectEdge)
            if (workingEdge != null) {
                connectEdgePoolStore.saveChampion(fingerprint, profile.id, workingEdge)
            }
            val usedPoolEdge = pool.edges.any { edge ->
                canonicalEndpointKey(edge.address, edge.port) ==
                    canonicalEndpointKey(candidate.edge.address, candidate.edge.port)
            }
            val poolToSave = poolWithChampionFirst(
                pool = if (usedPoolEdge) pool.edges else emptyList(),
                champion = workingEdge,
            )
            if (poolToSave.isEmpty()) return
            connectEdgePoolStore.save(fingerprint, profile.id, poolToSave)
            AppLogRepository.info(
                LogSource.ADAPTIVE,
                "Saved connect edge pool profile=${profile.id} operator=${fingerprint.learningKey()} " +
                    "source=${pool.source} champion=${workingEdge?.let { "${it.address}:${it.port}" } ?: "none"} " +
                    "edges=${poolToSave.joinToString { "${it.address}:${it.port}" }}",
            )
        }
        suspend fun tryCandidateBatch(
            candidates: List<AdaptiveCandidate>,
            pool: ConnectPoolSelection,
            rescueGeneration: Long = 0L,
            progressOffset: Int = 0,
        ): Boolean {
            val progressTotal = progressOffset + candidates.size
            for ((index, candidate) in candidates.withIndex()) {
                coroutineContext.ensureActive()
                if (token != generation.get()) throw CancellationException("stale connect generation")
                ConnectionStateStore.updateConnectRouteProgress(progressOffset + index + 1, progressTotal)
                try {
                    cleanupRoute(holdVpn = true)
                    val edge = candidate.edge
                    if (rescueGeneration != 0L) {
                        ConnectRescueStore.update(rescueGeneration) { current ->
                            current.copy(
                                phase = ConnectRescuePhase.RETRYING,
                                retryIndex = index + 1,
                                retryTotal = candidates.size,
                                currentTarget = "${edge.address}:${edge.port}",
                                foundCount = pool.edges.size,
                            )
                        }
                    }
                    val candidateSettings = prepareSessionPort(candidate.settings)
                    val source = routeSource(candidate)
                    val routeAttempt =
                        "ROUTE TRY source=$source position=${index + 1}/${candidates.size} " +
                            "id=${candidate.id} label=${candidate.label} edge=${edge.address}:${edge.port} " +
                            "resolver=${AdaptiveDnsResolvers.idFor(candidate.settings.dnsResolverUrl)}"
                    when (source) {
                        "SAVED_CHAMPION", "LEARNED_WINNER", "CONNECT_LAST_GOOD" ->
                            AppLogRepository.success(LogSource.ADAPTIVE, routeAttempt)
                        "SAVED_BACKUP" ->
                            AppLogRepository.warning(LogSource.ADAPTIVE, routeAttempt)
                        else -> AppLogRepository.info(LogSource.ADAPTIVE, routeAttempt)
                    }
                    Log.i(TAG, "starting adaptive candidate ${candidate.id} ${edge.role}=${edge.address}:${edge.port}")
                    AppLogRepository.info(
                        LogSource.ADAPTIVE,
                        "Candidate ${index + 1}/${candidates.size} start ${candidate.summary()}",
                    )
                    activeConnectionMode = candidateSettings.connectionMode
                    if (isProxyMode()) {
                        val timing = proxyCore.start(edge, candidateSettings, profile, candidate.runtimeOptions)
                        AppLogRepository.info(
                            LogSource.PROXY,
                            "Local SOCKS5 ready ${candidateSettings.socksAddress}:${candidateSettings.socksPort} " +
                                "config=${timing.configPrepareMs}ms core=${timing.coreStartupMs}ms ready=${timing.proxyReadyMs}ms",
                        )
                    } else {
                        aiRoutePlan = runCatching { aiRouteController.planFor(profile, edge) }.getOrNull()
                        runInterruptible {
                            nativeTunEngine.start(
                                edge = edge,
                                settings = candidateSettings,
                                profile = profile,
                                runtimeOptions = candidate.runtimeOptions,
                                aiRoute = aiRoutePlan,
                                backend = sessionTunBackend,
                            ) { establishTun(candidateSettings) }
                        }
                    }
                    delay(ADAPTIVE_PROBE_WARMUP_MS)
                    val report = adaptiveProbe.verify(candidate.copy(settings = candidateSettings))
                    if (bestReport == null || report.score > bestReport!!.score) bestReport = report
                    AppLogRepository.info(LogSource.ADAPTIVE, "Candidate ${candidate.id} result ${report.detail()}")
                    check(report.accepted) { report.detail() }
                    weighRoute()
                    coroutineContext.ensureActive()
                    if (token != generation.get()) throw CancellationException("stale connect generation")

                    resourcesActive = true
                    runtimeHealthSuccesses.set(0L)
                    activeEdge = edge
                    activeCandidate = candidate.copy(settings = candidateSettings)
                    activeFingerprint = fingerprint
                    activeSignature = signature
                    profileStore.markActive(
                        profile.id,
                        com.amyrax.app.profiles.ProfileEndpoint(edge.address, edge.port),
                    )
                    if (!ConnectionStateStore.markConnected()) {
                        cleanupRoute()
                        resourcesActive = false
                        return true
                    }
                    persistWorkingPool(pool, candidate)
                    if (activeEngine.isXray) publishXrayConnected(profile, candidate, candidateSettings)
                    startAiRouteMaintenance(candidateSettings)
                    if (rescueGeneration != 0L) {
                        ConnectRescueStore.update(rescueGeneration) { current ->
                            current.copy(
                                phase = ConnectRescuePhase.SUCCEEDED,
                                retryIndex = index + 1,
                                retryTotal = candidates.size,
                                currentTarget = "${edge.address}:${edge.port}",
                                foundCount = pool.edges.size.coerceAtLeast(1),
                            )
                        }
                    }
                    adaptiveProfileStore.recordWinner(
                        network = fingerprint,
                        profile = profile,
                        signature = signature,
                        candidate = candidate,
                        score = report.score,
                    )
                    AppLogRepository.info(
                        LogSource.ADAPTIVE,
                        "Stored probe winner ${candidate.id} fingerprint=${fingerprint.key} " +
                            "cohort=${fingerprint.learningKey()} score=${report.score}",
                    )
                    Log.i(TAG, "adaptive connectivity gate passed on ${candidate.id}: ${report.detail()}")
                    AppLogRepository.info(
                        LogSource.SERVICE,
                        "Connected with ${candidate.label}: score=${report.score}, ${report.http.detail}",
                    )
                    AppLogRepository.success(
                        LogSource.ADAPTIVE,
                        "ROUTE ACTIVE source=${routeSource(candidate)} id=${candidate.id} " +
                            "label=${candidate.label} score=${report.score} edge=${edge.address}:${edge.port}",
                    )
                    runCatching { updateNotification(connected = true) }
                        .onFailure { Log.w(TAG, "connected notification update failed", it) }
                    startHealthMonitor(token)
                    startStatsMonitor(token)
                    startAdaptiveLearningMonitor(token, candidate, fingerprint, profile, signature, report.score)
                    startNetworkWatch(token, fingerprint)
                    onSessionUp()
                    return true
                } catch (cancelled: CancellationException) {
                    cleanupRoute(holdVpn = token == generation.get())
                    resourcesActive = false
                    throw cancelled
                } catch (error: Throwable) {
                    if (error is TunBackendStartException || error is LocalPortBusyException || error is WeighedException) throw error
                    lastFailure = error
                    if (failedRoutes.isNew(profile.id, candidate.id)) {
                        adaptiveProfileStore.recordFailure(fingerprint, profile, signature, candidate.id)
                    }
                    Log.w(TAG, "adaptive candidate ${candidate.id} failed", error)
                    AppLogRepository.warning(LogSource.ADAPTIVE, "Candidate ${candidate.id} rejected", error)
                    cleanupRoute(holdVpn = true)
                    resourcesActive = false
                    if (index + 1 < candidates.size) {
                        val next = candidates[index + 1]
                        val reason = error.message
                            ?.substringBefore('\n')
                            ?.take(220)
                            ?.ifBlank { error.javaClass.simpleName }
                            ?: error.javaClass.simpleName
                        AppLogRepository.warning(
                            LogSource.ADAPTIVE,
                            "ROUTE SWITCH from=${routeSource(candidate)}:${candidate.id} " +
                                "to=${routeSource(next)}:${next.id} reason=[$reason]",
                        )
                        val settleDelayMs = candidateRouteSettleDelayMs(fingerprint.transport)
                        delay(settleDelayMs)
                        AppLogRepository.debug(
                            LogSource.ADAPTIVE,
                            "Underlying ${fingerprint.transport} route settled for ${settleDelayMs}ms " +
                                "before candidate ${index + 2}/${candidates.size}",
                        )
                    }
                }
            }
            return false
        }

        AppLogRepository.info(LogSource.SERVICE, "Selected ${profile.protocol.name} profile: ${profile.name}")
        AppLogRepository.info(LogSource.ADAPTIVE, "Session=$token network fingerprint ${fingerprint.summary()}")
        AppLogRepository.debug(
            LogSource.ADAPTIVE,
            "ROUTE COLOR LEGEND green=SAVED/ACTIVE amber=BACKUP/SWITCH blue=ADAPTIVE red=FAILED",
        )
        if (savedChampionId != null) {
            AppLogRepository.success(
                LogSource.ADAPTIVE,
                "ROUTE SAVED_CHAMPION ready id=$savedChampionId fingerprint=${fingerprint.learningKey()}",
            )
        }
        if (savedBackupId != null) {
            AppLogRepository.warning(
                LogSource.ADAPTIVE,
                "ROUTE SAVED_BACKUP ready id=$savedBackupId fingerprint=${fingerprint.learningKey()}",
            )
        }
        val plan = adaptivePlanner.connectPlan(settings, fingerprint, profile, patient = patient)
        AppLogRepository.info(
            LogSource.ADAPTIVE,
            "Connect edge pool source=${plan.pool.source} profile=${profile.id} " +
                "operator=${fingerprint.learningKey()} " +
                "edges=${plan.pool.edges.joinToString { "${it.address}:${it.port}" }.ifEmpty { "hardcoded-default" }}",
        )
        AppLogRepository.info(
            LogSource.ADAPTIVE,
            "Planner signature=$signature candidates=${plan.candidates.joinToString(",") { it.id }}",
        )
        if (tryCandidateBatch(plan.candidates, plan.pool)) return true

        val pinnedIdentity = if (profile.usesAdvancedSettingsIdentity()) {
            null
        } else {
            DirectCompatProfileParser.parse(profile)?.identity
        }
        if (pinnedIdentity?.pinnedToOwnAddress == true) {
            AppLogRepository.warning(
                LogSource.ADAPTIVE,
                "ECH/REALITY profile failed on its own address; clean-IP rescue skipped (it would break the handshake)",
            )
            Log.e(TAG, "pinned-address profile failed", lastFailure)
            AppLogRepository.error(
                LogSource.SERVICE,
                "All adaptive candidates failed; best=${bestReport?.detail() ?: "none"}",
                lastFailure,
            )
            if (failClosed) failClosedLocked(token)
            return false
        }
        if (!allowRescue) {
            AppLogRepository.warning(LogSource.ADAPTIVE, "Candidates for ${profile.name} failed; rescue skipped")
            if (failClosed) failClosedLocked(token)
            return false
        }

        AppLogRepository.info(
            LogSource.ADAPTIVE,
            "Connect edge pool exhausted; searching for clean Cloudflare IPs",
        )
        val rescueGeneration = ConnectRescueStore.begin()
        if (activeEngine.isXray) {
            com.amyrax.app.auto.XrayLiveFlow.branch("همه مسیرها", "هیچ کاندیدی وصل نشد", "نجات با IP تمیز")
            com.amyrax.app.auto.XrayLiveFlow.start(com.amyrax.app.auto.XrayFlowStageId.RESCUE, "جستجوی IP تمیز Cloudflare")
        }
        val rescuedEdges = latencyTester.discoverConnectEdgePool(
            settings = settings,
            profile = profile,
            networkContext = networkContext,
            profileSignature = signature,
            rescueGeneration = rescueGeneration,
        )
        val triedEndpoints = plan.candidates
            .filter { it.id != AdaptiveCandidatePlanner.MCI_DIRECT_COMPAT_ID }
            .map { canonicalEndpointKey(it.edge.address, it.edge.port) }
            .toSet()
        val freshEdges = rescuedEdges.filter { edge ->
            canonicalEndpointKey(edge.address, edge.port) !in triedEndpoints
        }
        if (freshEdges.isNotEmpty()) {
            val rescuePlan = adaptivePlanner.connectPlan(
                base = settings,
                network = fingerprint,
                profile = profile,
                poolOverride = freshEdges,
                includeSavedRoutes = false,
            )
            AppLogRepository.info(
                LogSource.ADAPTIVE,
                "Connect rescue retry edges=${freshEdges.joinToString { "${it.address}:${it.port}" }} " +
                    "candidates=${rescuePlan.candidates.joinToString(",") { it.id }}",
            )
            if (tryCandidateBatch(
                    rescuePlan.candidates,
                    rescuePlan.pool,
                    rescueGeneration,
                    progressOffset = plan.candidates.size,
                )
            ) return true
        } else {
            AppLogRepository.warning(
                LogSource.ADAPTIVE,
                "Connect rescue found no new Cloudflare edges after the exhausted pool",
            )
        }
        ConnectRescueStore.update(rescueGeneration) { current ->
            current.copy(phase = ConnectRescuePhase.FAILED, foundCount = freshEdges.size)
        }

        Log.e(TAG, "all adaptive candidates failed", lastFailure)
        AppLogRepository.error(
            LogSource.SERVICE,
            "All adaptive candidates failed; best=${bestReport?.detail() ?: "none"}",
            lastFailure,
        )
        if (failClosed) failClosedLocked(token)
        return false
    }

    @Volatile private var firstPageMs = 0L

    /** The engine says it is up. "Connected" is only said once a page has really come through it. */
    private suspend fun proveLink() {
        repeat(LINK_PROOF_TRIES) { tried ->
            val ms = LivePing.firstAnswer(this, LINK_PROOF_MS + tried * LINK_PROOF_MORE_MS)
            coroutineContext.ensureActive()
            if (ms != null) {
                AppLogRepository.info(LogSource.SERVICE, "The first page came through in $ms ms")
                firstPageMs = ms
                proveAbroad()
                return
            }
            AppLogRepository.warning(LogSource.SERVICE, "${activeEngine.id} is up but no page comes through (${tried + 1}/$LINK_PROOF_TRIES)")
        }
        throw java.io.IOException("The tunnel is up but nothing comes through it")
    }

    /** Someone who asked for an address abroad is not told "connected" on one at home; the next route has its turn. */
    private suspend fun proveAbroad() {
        val wanted = smartStore.snapshot()
        if (activeRoute == null || SmartPolicy.suits(wanted.target, wanted.goal, "IR")) return
        var seen = LivePing.exitCountries(this)
        if (seen.isEmpty()) seen = LivePing.exitCountries(this)
        coroutineContext.ensureActive()
        AppLogRepository.info(LogSource.SERVICE, "The exit is in ${seen.joinToString(" / ").ifEmpty { "an unknown country" }}")
        if (seen.any { !SmartPolicy.suits(wanted.target, wanted.goal, it) }) throw java.io.IOException("The exit is not abroad")
        // The exit services have no servers at home, so nothing is wrong when nobody could tell. Cloudflare's own exit may be there.
        if (seen.isEmpty() && activeRoute?.kind == SmartRouteKind.POW_DOUBLE) throw java.io.IOException("Nobody could tell where the exit is")
    }

    private var linkWatchJob: Job? = null
    private val healthNudge = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    /** Keeps "connected" honest while it lasts, and has a dead route repaired within seconds instead of minutes. */
    private fun startLinkWatch(token: Long) {
        linkWatchJob?.cancel()
        healthNudge.tryReceive()
        val judge = LinkJudge()
        judge.learn(firstPageMs)
        val job = serviceScope.launch {
            while (true) {
                val lit = isScreenInteractive()
                delayOrScreenOn(screenOnSignal, lit, if (!lit) LINK_LOOK_DARK_MS else if (judge.doubts) LINK_DOUBT_MS else LINK_LOOK_MS)
                if (token != generation.get() || !resourcesActive) return@launch
                if (VpnPauseStore.isPaused() || ConnectionStateStore.state.value != ConnectionState.CONNECTED) {
                    judge.reset()
                    healsNow(false)
                    continue
                }
                if (deviceHasNoNetwork()) {
                    healsNow(true)
                    continue
                }
                val stats = activeStats()
                val down = if (activeEngine.isPow) powCoordinator.tunnelIsGone() else !activeCoreRunning()
                if (judge.look(down, stats.txBytes, stats.rxBytes)) {
                    val patience = judge.patienceMs().coerceAtLeast(if (activeEngine.isTor) LivePing.TOR_TIMEOUT_MS else 0)
                    val ms = LivePing.firstAnswer(this@AmyraxVpnService, patience)
                    if (token != generation.get() || !resourcesActive) return@launch
                    if (VpnPauseStore.isPaused()) continue
                    if (judge.answered(ms, activeStats().rxBytes)) {
                        AppLogRepository.warning(LogSource.SERVICE, "Nothing comes through ${activeRoute?.key ?: activeEngine.id} any more; repairing it")
                        if (activeEngine.isPow) powCoordinator.notifyPathLost("no answer while in use") else healthNudge.trySend(Unit)
                    }
                }
                healsNow(judge.healing)
            }
        }
        linkWatchJob = job
        job.invokeOnCompletion {
            if (linkWatchJob === job) {
                linkWatchJob = null
                ConnectionStateStore.heals(false)
            }
        }
    }

    private fun healsNow(now: Boolean) {
        if (ConnectionStateStore.healing.value == now) return
        ConnectionStateStore.heals(now)
        runCatching { updateNotification(connected = !now) }
    }

    private suspend fun connectTorEngine(token: Long, settings: AdvancedSettingsData) {
        coroutineContext.ensureActive()
        if (token != generation.get()) throw CancellationException("stale connect generation")
        torCoordinator.connect(settings, sessionTunBackend) { candidateSettings ->
            establishTun(candidateSettings)
        }
        proveLink()
        weighRoute()
        coroutineContext.ensureActive()
        if (token != generation.get()) throw CancellationException("stale connect generation")
        resourcesActive = true
        if (!ConnectionStateStore.markConnected()) {
            cleanupRoute()
            resourcesActive = false
            return
        }
        runCatching { updateNotification(connected = true) }
            .onFailure { Log.w(TAG, "connected notification update failed", it) }
        if (!isProxyMode()) startStatsMonitor(token)
        startHealthMonitor(token)
        onSessionUp()
        AppLogRepository.success(LogSource.TOR, "Tor / WebTunnel engine is active")
    }

    private suspend fun connectPowEngine(token: Long, settings: AdvancedSettingsData) {
        coroutineContext.ensureActive()
        if (token != generation.get()) throw CancellationException("stale connect generation")
        activeEngine = EngineMode.POW
        powCoordinator.connect(settings, sessionTunBackend) { address, mtu ->
            establishPowTun(address, mtu)
        }
        proveLink()
        weighRoute()
        coroutineContext.ensureActive()
        if (token != generation.get()) throw CancellationException("stale connect generation")
        resourcesActive = true
        if (!ConnectionStateStore.markConnected()) {
            cleanupRoute()
            resourcesActive = false
            return
        }
        runCatching { updateNotification(connected = true) }
            .onFailure { Log.w(TAG, "connected notification update failed", it) }
        if (!isProxyMode()) startStatsMonitor(token)
        startHealthMonitor(token)
        onSessionUp()
        AppLogRepository.success(LogSource.POW, "PoW engine is active")
    }

    private suspend fun connectDirectEngine(token: Long, settings: AdvancedSettingsData) {
        coroutineContext.ensureActive()
        if (token != generation.get()) throw CancellationException("stale connect generation")
        activeEngine = EngineMode.DIRECT
        DirectStatusStore.reset()
        runCatching { torCoordinator.stop() }
        runCatching { powCoordinator.stop() }
        runCatching { nativeTunEngine.stop() }
        runCatching { proxyCore.stop() }
        val session = prepareSessionPort(settings)
        val needsExit = activeRoute?.kind?.engine?.isDirect == true && activeRoute?.kind != SmartRouteKind.DIRECT
        directCoordinator.connect(session, isProxyMode(), exitRequired = needsExit) { establishTun(session) }
        if (needsExit) {
            // The exit is what this route is for. Connected without it, the address would change under open pages.
            if (directCoordinator.exitOnTheWay) {
                directCoordinator.awaitExitStart()
                directCoordinator.changeExit(session, isProxyMode())
            }
            if (DirectStatusStore.status.value.missedExit != null) throw java.io.IOException("The exit did not come up")
            // The exit was asked for its country when it was taken.
            if (DirectStatusStore.status.value.exitCountryCode.isEmpty()) proveAbroad()
        }
        weighRoute()
        coroutineContext.ensureActive()
        if (token != generation.get()) throw CancellationException("stale connect generation")
        resourcesActive = true
        if (!ConnectionStateStore.markConnected()) {
            cleanupRoute()
            resourcesActive = false
            return
        }
        directCoordinator.markConnected()
        runCatching { updateNotification(connected = true) }
            .onFailure { Log.w(TAG, "connected notification update failed", it) }
        if (!isProxyMode()) startStatsMonitor(token)
        startHealthMonitor(token)
        onSessionUp()
        AppLogRepository.success(LogSource.XRAY, DirectStatusStore.status.value.detail)
        if (directCoordinator.exitOnTheWay) changeDirectExit()
    }

    private fun requestApplyDirectExit() {
        if (!activeEngine.isDirect || disconnectGate.isStopping()) return
        val state = ConnectionStateStore.state.value
        if (state != ConnectionState.CONNECTED && state != ConnectionState.CONNECTING) return
        if (state == ConnectionState.CONNECTED && resourcesActive && directCoordinator.canChangeExit()) {
            changeDirectExit()
            return
        }
        scheduleRuntimeRecovery(
            generation.get(), "Direct exit selection changed",
            penalizeCandidate = false, replacePendingConnect = true, asked = true,
        )
    }

    private fun changeDirectExit() {
        val token = generation.get()
        val previous = directExitJob
        previous?.cancel()
        DirectStatusStore.setExit(pending = DirectEngineStore.get(this).snapshot().exitProvider)
        val job = serviceScope.launch(start = CoroutineStart.LAZY) {
            try {
                previous?.join()
                lifecycleMutex.withLock {
                    if (token != generation.get() || !resourcesActive) return@launch
                    directCoordinator.beginExitChange(advancedSettingsStore.snapshot().withSessionPort(), isProxyMode())
                }
                directCoordinator.awaitExitStart()
                var changed = false
                while (!changed) {
                    if (directCoordinator.exitOnTheWay) VpnPauseStore.paused.first { !it }
                    lifecycleMutex.withLock {
                        if (token != generation.get() || !resourcesActive) return@launch
                        if (directCoordinator.exitOnTheWay && VpnPauseStore.isPaused()) return@withLock
                        directCoordinator.changeExit(advancedSettingsStore.snapshot().withSessionPort(), isProxyMode())
                        changed = true
                        runCatching { updateNotification(connected = true) }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppLogRepository.warning(LogSource.XRAY, "Direct exit change failed", error)
                scheduleRuntimeRecovery(token, "Direct exit change failed", penalizeCandidate = false)
            }
        }
        directExitJob = job
        job.invokeOnCompletion { if (directExitJob === job) directExitJob = null }
        job.start()
    }

    private fun establishTun(
        settings: AdvancedSettingsData,
    ): android.os.ParcelFileDescriptor? {
        val routing = AppRoutingPreferences.snapshot(this)
        val torRelay = activeEngine.isTor
        val openRung = activeEngine.isDirect && directCoordinator.usingOpenRung
        val dns = if (torRelay) TorTunRelayConfig.MAP_DNS else settings.nativeDns
        AppLogRepository.debug(
            LogSource.TUN,
            "Establish request mtu=${settings.tunMtu} address=${settings.tunAddress} route=${settings.tunRoute} " +
                "dns=$dns ipv4Only=${settings.ipv4Only || torRelay} " +
                "routing=${routing.mode.name.lowercase()} selected=${routing.selectedPackages.size}",
        )
        val builder = Builder()
            .setSession(getString(R.string.app_name))
            .setBlocking(false)
            .setMtu(settings.tunMtu)
            .addAddress(settings.tunAddress, 32)
            .apply { if (openRung) addRoute("0.0.0.0", 0) else routeAroundPrivateLan(settings.tunRoute) }
            .addDnsServer(dns)
            .apply { if (settings.ipv4Only || torRelay) allowFamily(OsConstants.AF_INET) }
        AppRoutingPreferences.applyTo(builder, this)
        tunShape = TunShape(settings.tunAddress, 32, dns, settings.tunMtu)
        return attachPacketFilter(builder.establish(), settings.tunMtu)
    }

    private fun establishPowTun(
        address: PowTun2Socks.PrivateAddress,
        mtu: Int,
    ): android.os.ParcelFileDescriptor? {
        val routing = AppRoutingPreferences.snapshot(this)
        val tunMtu = PowTunRelayConfig.mtuForChain(mtu, ceiling = PowTunRelayConfig.MAX_CUSTOM_MTU)
        AppLogRepository.debug(
            LogSource.TUN,
            "PoW TUN mtu=$tunMtu address=${address.ipAddress}/${address.prefixLength} " +
                "router=${address.router} routing=${routing.mode.name.lowercase()} " +
                "selected=${routing.selectedPackages.size}",
        )
        val builder = Builder()
            .setSession(getString(R.string.app_name))
            .setBlocking(false)
            .setMtu(tunMtu)
            .addAddress(address.ipAddress, address.prefixLength)
            .routeAroundPrivateLan("0.0.0.0/0")
            .addDnsServer(address.router)
            .allowFamily(OsConstants.AF_INET)
        AppRoutingPreferences.applyTo(builder, this)
        tunShape = TunShape(address.ipAddress, address.prefixLength, address.router, tunMtu)
        return attachPacketFilter(builder.establish(), tunMtu)
    }

    private fun Builder.routeAroundPrivateLan(configured: String): Builder {
        TunLanBypass.routesFor(configured).forEach { (address, prefix) ->
            addRoute(address, prefix)
        }
        return this
    }

    private fun attachPacketFilter(
        pfd: ParcelFileDescriptor?,
        mtu: Int,
    ): ParcelFileDescriptor? {
        val adopted = adoptEstablishedTun(pfd) ?: return null
        TunPacketFilter.applyFlags(networkGuardStore.snapshot())
        val rejectQuic = activeEngine.isDirect && !directCoordinator.usingOpenRung && !VpnPauseStore.isPaused() &&
            DirectEngineStore.get(this).snapshot().blockQuic
        return runCatching { TunPacketFilter.attach(adopted, mtu, rejectQuic) }
            .onFailure { error ->
                AppLogRepository.warning(LogSource.TUN, "Packet filter unavailable; passing TUN through", error)
            }
            .getOrDefault(adopted)
    }

    private fun startAiRouteMaintenance(settings: AdvancedSettingsData) {
        if (isProxyMode()) return
        aiRouteJob?.cancel()
        val plan = aiRoutePlan
        val job = serviceScope.launch {
            delay(AI_ROUTE_SETTLE_MS)
            runCatching {
                aiRouteController.verifyAfterConnect(plan, settings.socksAddress, settings.socksPort)
            }
        }
        aiRouteJob = job
        job.invokeOnCompletion { if (aiRouteJob === job) aiRouteJob = null }
    }

    private suspend fun cleanupRoute(holdVpn: Boolean = false) {
        val armed = holdVpn && holdsLine()
        if (armed) {
            establishKillSwitchTun()
        }
        LanShareProxy.stop()
        profileStore.clearActive()
        aiRouteJob?.cancel()
        aiRouteJob = null
        aiRoutePlan = null
        adaptiveLearningJob?.cancel()
        adaptiveLearningJob = null
        networkWatchJob?.cancel()
        networkWatchJob = null
        if (statsJob?.isActive == true) {
            runCatching { TrafficStatsStore.update(activeStats(), SystemClock.elapsedRealtime()) }
        }
        statsJob?.cancel()
        statsJob = null
        stopNotificationTraffic(resetCounters = true)
        latencyJob?.cancel()
        latencyJob = null
        val exitChange = torExitJob
        exitChange?.cancel()
        runCatching { torCoordinator.stop() }
        if (exitChange != null) {
            withContext(NonCancellable) { withTimeoutOrNull(DISCONNECT_CHECKS_MS) { exitChange.join() } }
            runCatching { torCoordinator.stop() }
        }
        runCatching { directCoordinator.stop() }
        runCatching { powCoordinator.stop() }
        runCatching { nativeTunEngine.stop() }
            .onFailure { AppLogRepository.warning(LogSource.TUN, "Native TUN stop failed", it) }
        runCatching { proxyCore.stop() }
            .onFailure { AppLogRepository.warning(LogSource.XRAY, "Xray stop failed", it) }
        TunPacketFilter.stop()
        activeEdge = null
        activeCandidate = null
        activeFingerprint = null
        activeSignature = null
        runtimeHealthSuccesses.set(0L)
        ConnectionMetricsStore.reset()
        TrafficStatsStore.reset()
        runCatching { MonthlyTrafficStore.get(this).flush() }
        if (!armed) {
            closeKillSwitchTun()
            NetworkGuardStore.setBlocking(false)
        }
    }

    private fun activeStats(): TunStats = when {
        isProxyMode() -> TunStats.ZERO
        activeEngine.isTor -> torCoordinator.tunStats()
        activeEngine.isPow -> powCoordinator.tunStats()
        activeEngine.isDirect -> directCoordinator.tunStats()
        else -> nativeTunEngine.stats()
    }

    private fun activeProbeStats(): TunStats = when {
        isProxyMode() -> TunStats.ZERO
        activeEngine.isTor -> TunStats.ZERO
        activeEngine.isPow -> TunStats.ZERO
        activeEngine.isDirect -> TunStats.ZERO
        else -> nativeTunEngine.probeStats()
    }

    private fun activeCoreRunning(): Boolean = when {
        activeEngine.isTor && isProxyMode() -> torCoordinator.isDaemonRunning()
        activeEngine.isTor -> torCoordinator.isDaemonRunning() && torCoordinator.isRelayRunning()
        activeEngine.isPow && isProxyMode() -> powCoordinator.isOuterRunning() && powCoordinator.isRunning()
        activeEngine.isPow -> powCoordinator.isRunning()
        activeEngine.isDirect -> directCoordinator.isRunning()
        isProxyMode() -> proxyCore.isRunning()
        else -> nativeTunEngine.isRunning()
    }

    private fun isProxyMode(): Boolean = activeConnectionMode == CONNECTION_MODE_PROXY

    private fun activeModeLabel(): String = if (isProxyMode()) "proxy" else "tunnel"

    private fun startAdaptiveLearningMonitor(
        token: Long,
        candidate: AdaptiveCandidate,
        fingerprint: NetworkFingerprint,
        profile: ProxyProfile,
        signature: String,
        initialScore: Int,
    ) {
        adaptiveLearningJob?.cancel()
        val initialStats = activeStats()
        val job = serviceScope.launch {
            delay(ADAPTIVE_STABILITY_WINDOW_MS)
            if (token != generation.get() || !resourcesActive || activeCandidate?.id != candidate.id) return@launch
            val currentNetwork = fingerprintResolver.captureAdaptive()
            if (!currentNetwork.isSameUnderlyingNetwork(fingerprint)) {
                AppLogRepository.warning(
                    LogSource.ADAPTIVE,
                    "Learning skipped for ${candidate.id}; network changed ${fingerprint.key}->${currentNetwork.key}",
                )
                return@launch
            }
            val currentStats = activeStats()
            val stable = if (candidate.settings.connectionMode == CONNECTION_MODE_PROXY) {
                try {
                    val checked = candidate.settings.withSessionPort()
                    val http = connectivityProbe.verifyRuntime(
                        socksPort = LocalPorts.checked(MciConfig.LOCAL_SOCKS_PORT, checked.socksPort),
                    )
                    val dns = dnsProbe.verify(checked)
                    AppLogRepository.debug(
                        LogSource.ADAPTIVE,
                        "Proxy stability gate candidate=${candidate.id} http=${http.success} dns=${dns.success} " +
                            "detail=[${http.detail}; ${dns.detail}]",
                    )
                    http.success && dns.success
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    AppLogRepository.warning(LogSource.ADAPTIVE, "Proxy stability gate failed", error)
                    false
                }
            } else {
                currentStats.hasBidirectionalGrowthSince(initialStats) || runtimeHealthSuccesses.get() >= 2L
            }
            if (!activeCoreRunning()) {
                adaptiveProfileStore.recordFailure(fingerprint, profile, signature, candidate.id)
                AppLogRepository.warning(
                    LogSource.ADAPTIVE,
                    "Candidate ${candidate.id} was not learned because the ${activeModeLabel()} core stopped",
                )
                return@launch
            }
            if (!stable) {
                AppLogRepository.info(
                    LogSource.ADAPTIVE,
                    "Learning deferred for ${candidate.id}; ${activeModeLabel()} stability gate was not satisfied",
                )
                return@launch
            }
            adaptiveProfileStore.recordWinner(currentNetwork, profile, signature, candidate, initialScore)
            if (currentNetwork.learningKey() != fingerprint.learningKey()) {
                adaptiveProfileStore.recordWinner(fingerprint, profile, signature, candidate, initialScore)
            }
            AppLogRepository.info(
                LogSource.ADAPTIVE,
                "Learned stable candidate ${candidate.id} mode=${candidate.settings.connectionMode} " +
                    "network=${currentNetwork.key} cohort=${currentNetwork.learningKey()} score=$initialScore " +
                    "healthPasses=${runtimeHealthSuccesses.get()} tx=${currentStats.txBytes - initialStats.txBytes} " +
                    "rx=${currentStats.rxBytes - initialStats.rxBytes}",
            )
        }
        adaptiveLearningJob = job
        job.invokeOnCompletion { if (adaptiveLearningJob === job) adaptiveLearningJob = null }
    }

    private fun startNetworkWatch(token: Long, initial: NetworkFingerprint) {
        networkWatchJob?.cancel()
        val job = serviceScope.launch {
            var mismatchKey: String? = null
            var mismatchCount = 0
            var observedIdentity = "${initial.carrierClass}|${initial.networkAsn}|${initial.networkProvider}"
            while (true) {
                val screenOnSeen = screenOnSignal
                val screenOn = isScreenInteractive()
                delayOrScreenOn(
                    screenOnSeen,
                    screenOn,
                    networkWatchWaitMs(screenOn, mismatchCount > 0, NETWORK_WATCH_INTERVAL_MS, NETWORK_WATCH_SCREEN_OFF_MS),
                )
                if (token != generation.get() || !resourcesActive) return@launch
                if (VpnPauseStore.isPaused()) continue
                val current = fingerprintResolver.captureAdaptive()
                if (current.isSameUnderlyingNetwork(initial)) {
                    val currentIdentity = "${current.carrierClass}|${current.networkAsn}|${current.networkProvider}"
                    if (currentIdentity != observedIdentity) {
                        observedIdentity = currentIdentity
                        AppLogRepository.info(
                            LogSource.ADAPTIVE,
                            "Underlying network metadata updated without reconnect carrier=${current.carrierClass} " +
                                "asn=${current.networkAsn} provider=${current.networkProvider}",
                        )
                    }
                    mismatchKey = null
                    mismatchCount = 0
                    if (LanShareProxy.isRunning) LanShareProxy.refreshAdvertisedAddress()
                    continue
                }
                val currentMismatchKey = "${current.networkHandle}:${current.key}"
                if (mismatchKey == currentMismatchKey) {
                    mismatchCount += 1
                } else {
                    mismatchKey = currentMismatchKey
                    mismatchCount = 1
                }
                AppLogRepository.debug(
                    LogSource.ADAPTIVE,
                    "Underlying network mismatch sample=$mismatchCount old=${initial.key} new=${current.key} transport=${current.transport}",
                )
                if (mismatchCount >= NETWORK_CHANGE_CONFIRMATIONS) {
                    val carries = LivePing.firstAnswer(this@AmyraxVpnService, LINK_NETWORK_MS) != null
                    if (token != generation.get() || !resourcesActive) return@launch
                    AppLogRepository.info(
                        LogSource.ADAPTIVE,
                        "Underlying network changed old=${initial.key} new=${current.key}; the route ${if (carries) "still works" else "has to come back"}",
                    )
                    if (carries) startNetworkWatch(token, current)
                    else scheduleRuntimeRecovery(token, "underlying network changed", penalizeCandidate = false)
                    return@launch
                }
            }
        }
        networkWatchJob = job
        job.invokeOnCompletion { if (networkWatchJob === job) networkWatchJob = null }
    }

    private fun startStatsMonitor(token: Long) {
        statsJob?.cancel()
        TrafficStatsStore.reset()
        val job = serviceScope.launch {
            while (true) {
                if (token != generation.get() || !resourcesActive) return@launch
                val screenOnSeen = screenOnSignal
                val screenOn = isScreenInteractive()
                TrafficStatsStore.update(activeStats(), SystemClock.elapsedRealtime())
                if (screenOn) {
                    delay(STATS_WATCHED_MS)
                    withTimeoutOrNull(STATS_INTERVAL_MS - STATS_WATCHED_MS) { TrafficStatsStore.watched.first { it } }
                } else {
                    delayOrScreenOn(screenOnSeen, screenOn, STATS_INTERVAL_SCREEN_OFF_MS)
                }
            }
        }
        statsJob = job
        job.invokeOnCompletion { if (statsJob === job) statsJob = null }
    }

    @Volatile private var screenOnSignal = kotlinx.coroutines.CompletableDeferred<Unit>()

    private suspend fun delayOrScreenOn(signal: kotlinx.coroutines.CompletableDeferred<Unit>, screenOn: Boolean, ms: Long) {
        if (screenOn) delay(ms) else withTimeoutOrNull(ms) { signal.await() }
    }

    @Volatile private var lastPrewarmAt = 0L

    private fun publishXrayConnected(profile: ProxyProfile, candidate: AdaptiveCandidate, s: AdvancedSettingsData) {
        val flow = com.amyrax.app.auto.XrayLiveFlow
        val identity = candidate.runtimeOptions.identityOverride
        val type = when {
            identity?.usesEch == true -> "ECH"
            identity?.finalmask?.isNotBlank() == true -> "fm+cs"
            candidate.edge.address.contains(':') -> "IPv6"
            else -> identity?.network ?: "built-in"
        }
        if (flow.isRunning(com.amyrax.app.auto.XrayFlowStageId.RESCUE)) flow.done(com.amyrax.app.auto.XrayFlowStageId.RESCUE, candidate.edge.address)
        flow.done(
            com.amyrax.app.auto.XrayFlowStageId.CONNECT,
            profile.name.removePrefix("Auto · "),
            listOf(
                "type" to type,
                "server" to "${candidate.edge.address}:${candidate.edge.port}",
                "route" to candidate.id,
            ) + xrayConfigSpecs(profile, candidate, s),
        )
        flow.done(
            com.amyrax.app.auto.XrayFlowStageId.DNS_ROUTING,
            AdaptiveDnsResolvers.idFor(s.dnsResolverUrl),
            listOf(
                "DoH" to AdaptiveDnsResolvers.idFor(s.dnsResolverUrl),
                "Iran direct" to s.iranDirect.toString(),
                "IPv6" to if (s.ipv4Only) "block" else "allow",
                "mode" to s.connectionMode,
            ),
        )
        flow.start(com.amyrax.app.auto.XrayFlowStageId.HEALTH, "هر ۳۰ ثانیه در بیکاری")
        flow.finish(profile.name.removePrefix("Auto · "))
    }

    private fun xrayConfigSpecs(profile: ProxyProfile, candidate: AdaptiveCandidate, s: AdvancedSettingsData): List<Pair<String, String>> {
        val id = candidate.runtimeOptions.identityOverride ?: runCatching { profile.runtimeIdentity(s) }.getOrNull() ?: return emptyList()
        val opts = candidate.runtimeOptions
        val fragment = when {
            id.finalmask.isNotBlank() -> "fm: " + id.finalmask.take(180)
            opts.finalmaskEnabled && id.usesTls -> "fragment ${s.finalmaskPacket} · len ${s.finalmaskLength} · delay ${s.finalmaskDelayMs}"
            else -> ""
        }
        val path = when (id.network) {
            "grpc" -> id.serviceName
            else -> id.path
        }
        return listOf(
            "protocol" to id.protocol.name.lowercase(),
            "network" to id.network + if (id.network == "xhttp" && id.xhttpMode.isNotBlank()) " (${id.xhttpMode})" else "",
            "security" to id.security.ifBlank { "none" },
            "ECH" to if (id.usesEch) "yes" else "no",
            "fingerprint" to id.fingerprint,
            "SNI" to id.sni,
            "ALPN" to id.alpn,
            "host" to id.host.ifBlank { id.authority },
            "path" to path,
            "fragment" to fragment,
            "cipher suites" to id.cipherSuites,
            "Mux" to if (opts.muxEnabledOverride ?: s.muxEnabled) "on · ${s.muxConcurrency}" else "off",
            "port" to candidate.edge.port.toString(),
            "flow" to id.flow,
            "REALITY sid" to (if (id.usesReality) id.realityShortId else ""),
            "header" to id.headerType,
        ).filter { it.second.isNotBlank() }
    }

    private val screenOnReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            val waiting = screenOnSignal
            screenOnSignal = kotlinx.coroutines.CompletableDeferred()
            waiting.complete(Unit)
            // The health loop would take up to one slow step to do this.
            if (resourcesActive && activeEngine.isDirect) runCatching { directCoordinator.setBackgroundIdle(false) }
            if (resourcesActive && activeEngine.isPow) runCatching { com.amyrax.app.engine.pow.AetherNative.setIdle(false) }
            maybePrewarm("screen-on")
        }
    }

    private fun maybePrewarm(reason: String) {
        if (!resourcesActive || ConnectionStateStore.state.value != ConnectionState.CONNECTED) return
        if (activeEngine.isTor || activeEngine.isPow || activeEngine.isDirect) return
        if (!advancedSettingsStore.snapshot().prewarm) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastPrewarmAt < PREWARM_MIN_GAP_MS) return
        lastPrewarmAt = now
        serviceScope.launch {
            val (host, port) = LivePing.socksEndpoint(this@AmyraxVpnService)
            val ms = runCatching { LivePing.measureChip(host, port, PREWARM_TIMEOUT_MS) }.getOrNull()
            AppLogRepository.debug(LogSource.SERVICE, "Pre-warm $reason ${ms ?: -1} ms")
            com.amyrax.app.auto.XrayLiveFlow.fact(com.amyrax.app.auto.XrayFlowStageId.HEALTH, "Pre-warm", if (ms != null) "$ms ms" else "—")
        }
    }

    private fun isScreenInteractive(): Boolean = runCatching {
        getSystemService(PowerManager::class.java)?.isInteractive ?: true
    }.getOrDefault(true)

    private suspend fun coreHasEnded(): Boolean =
        !activeCoreRunning() && lifecycleMutex.withLock { resourcesActive && !activeCoreRunning() }

    private fun startHealthMonitor(token: Long) {
        healthJob?.cancel()
        val job = serviceScope.launch {
            val guard = RuntimeHealthGuard(MciConfig.RUNTIME_HEALTH_MAX_FAILURES)
            var nextDelayMs = POST_CONNECT_HEALTH_DELAY_MS
            val xrayTraffic = XrayTrafficWatch(activeStats(), activeProbeStats())
            val directHealth = DirectHealth()
            while (true) {
                var left = nextDelayMs
                var waited = 0L
                var nudged = false
                val xrayIdleWait = activeEngine.isXray && nextDelayMs > MciConfig.HEALTH_CHECK_INTERVAL_MS
                while (left > 0L) {
                    val step = minOf(left, CORE_WATCH_MS)
                    nudged = withTimeoutOrNull(step) { healthNudge.receive() } != null
                    left -= step
                    waited += step
                    if (token != generation.get() || !resourcesActive) return@launch
                    if (nudged) {
                        guard.suspect()
                        directHealth.doubt()
                        break
                    }
                    if ((activeEngine.isTor || xrayIdleWait) && !activeCoreRunning()) break
                    if (xrayIdleWait && xrayIdleWaitOver(waited, isScreenInteractive(), MciConfig.HEALTH_CHECK_INTERVAL_MS)) break
                }

                if (activeEngine.isTor) {
                    if (VpnPauseStore.isPaused()) {
                        nextDelayMs = CORE_WATCH_MS
                        continue
                    }
                    if (!activeCoreRunning()) {
                        if (torExitJob != null) {
                            nextDelayMs = 2_000L
                            continue
                        }
                        AppLogRepository.warning(LogSource.TOR, "Tor engine process exited; recovering")
                        scheduleRuntimeRecovery(token, "Tor engine process exited", penalizeCandidate = false)
                        return@launch
                    }
                    if (!torCoordinator.watchdogDue(waited) && !nudged) {
                        torCoordinator.networkStep(isScreenInteractive())
                        nextDelayMs = torCoordinator.watchdogStepMs(CORE_WATCH_MS)
                        continue
                    }
                    if (!torCoordinator.watchdogTick(isScreenInteractive())) {
                        if (token != generation.get() || !resourcesActive) return@launch
                        AppLogRepository.warning(LogSource.TOR, "Tor watchdog: no stream gets through; recovering")
                        scheduleRuntimeRecovery(token, "Tor watchdog failed", penalizeCandidate = false)
                        return@launch
                    }
                    val doubts = torCoordinator.watchdogDoubts && isScreenInteractive()
                    nextDelayMs = torCoordinator.watchdogAgainIn(
                        if (doubts) TOR_WATCHDOG_DOUBT_MS else TOR_WATCHDOG_INTERVAL_MS,
                        CORE_WATCH_MS,
                    )
                    continue
                }
                if (activeEngine.isPow) {
                    if (
                        powCoordinator.isAwaitingNetworkRestore() ||
                        powCoordinator.isRetuning()
                    ) {
                        nextDelayMs = 2_000L
                        continue
                    }
                    nextDelayMs = MciConfig.HEALTH_CHECK_INTERVAL_MS
                    continue
                }
                if (activeEngine.isDirect) {
                    if (directCoordinator.usingOpenRung && !directCoordinator.maintainOpenRungLease()) {
                        scheduleRuntimeRecovery(token, "OpenDirect relay lease expired or changed", penalizeCandidate = false)
                        return@launch
                    }
                    val background = !isScreenInteractive()
                    directCoordinator.setBackgroundIdle(background)
                    nextDelayMs = if (background) 15_000L else 10_000L
                    if (directCoordinator.changingExit) {
                        nextDelayMs = 2_000L
                        continue
                    }
                    if (VpnPauseStore.isPaused()) {
                        if (!coreHasEnded()) continue
                        scheduleRuntimeRecovery(token, "Direct core exited during the pause", penalizeCandidate = false)
                        return@launch
                    }
                    val network = runCatching { fingerprintResolver.capture() }.getOrNull()
                    val suspended = if (network != null && network.networkHandle >= 0 &&
                        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                        val cm = getSystemService(ConnectivityManager::class.java)
                        val link = Network.fromNetworkHandle(network.networkHandle)
                        cm.getNetworkCapabilities(link)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED) == false
                    } else false
                    if (network != null && (network.networkHandle < 0 || suspended)) {
                        directHealth.radioUnavailable()
                        continue
                    }
                    val key = network?.takeIf { it.networkHandle >= 0 }?.let { "${it.networkHandle}/${it.key}/${it.validated}/${it.captivePortal}" }
                    val alive = activeCoreRunning()
                    val check = directHealth.plan(SystemClock.elapsedRealtime(), key, directCoordinator.foreignTraffic(), background)
                    if (alive && check == DirectCheck.RECEIVING) {
                        guard.recordHealthy()
                        continue
                    }
                    if (alive && check == DirectCheck.PASSIVE) continue
                    val settings = advancedSettingsStore.snapshot().withSessionPort()
                    val result = if (alive) directCoordinator.verify(settings, tryLightCheck = check == DirectCheck.LIGHT)
                        else DirectConnectionCoordinator.ProbeResult(false, "Direct component exited")
                    if (token != generation.get() || !resourcesActive) return@launch
                    if (directCoordinator.changingExit || VpnPauseStore.isPaused()) continue
                    directHealth.checked(SystemClock.elapsedRealtime(), check, result.ok, directCoordinator.foreignTraffic(afterProbe = true))
                    if (result.ok) {
                        guard.recordHealthy()
                        continue
                    }
                    AppLogRepository.warning(LogSource.XRAY, "Direct payload check failed: ${result.detail}")
                    if (guard.recordFailure(coreRunning = alive) == RuntimeHealthAction.RECOVER) {
                        val repaired = lifecycleMutex.withLock {
                            if (token != generation.get() || !resourcesActive) return@launch
                            if (VpnPauseStore.isPaused()) return@withLock null
                            try {
                                coroutineScope {
                                    val work = async { directCoordinator.repair(settings, isProxyMode(), result)?.ok == true }
                                    directRepair = work
                                    if (VpnPauseStore.isPaused()) work.cancel()
                                    work.await()
                                }
                            } catch (cancelled: CancellationException) {
                                ensureActive()
                                null
                            } catch (e: Exception) {
                                AppLogRepository.warning(LogSource.XRAY, "Direct layer repair failed", e)
                                false
                            } finally {
                                directRepair = null
                            }
                        }
                        if (repaired == null) continue
                        if (repaired) {
                            guard.recordHealthy()
                            runCatching { updateNotification(connected = true) }
                            directHealth.checked(SystemClock.elapsedRealtime(), DirectCheck.FULL, true, directCoordinator.foreignTraffic(afterProbe = true))
                            if (directCoordinator.exitOnTheWay) changeDirectExit()
                        } else {
                            scheduleRuntimeRecovery(token, result.detail, penalizeCandidate = false)
                            return@launch
                        }
                    }
                    nextDelayMs = 10_000L
                    continue
                }

                if (coreHasEnded()) {
                    AppLogRepository.warning(LogSource.SERVICE, "Active ${activeModeLabel()} core exited; recovering")
                    scheduleRuntimeRecovery(token, "active ${activeModeLabel()} core exited", penalizeCandidate = false)
                    return@launch
                }
                if (VpnPauseStore.isPaused()) {
                    nextDelayMs = MciConfig.HEALTH_CHECK_INTERVAL_MS
                    continue
                }

                val currentStats = activeStats()
                xrayTraffic.tick(currentStats, activeProbeStats())
                val hasUplink = xrayTraffic.uplink
                val hasDownlink = xrayTraffic.downlink
                if (hasDownlink) {
                    guard.recordHealthy()
                    runtimeHealthSuccesses.incrementAndGet()
                    nextDelayMs = MciConfig.HEALTH_CHECK_INTERVAL_MS
                    AppLogRepository.debug(
                        LogSource.TUN,
                        "Runtime user traffic healthy tx=${currentStats.txBytes} rx=${currentStats.rxBytes}",
                    )
                    continue
                }

                val settings = activeCandidate?.settings ?: advancedSettingsStore.snapshot().withSessionPort()
                val control = try {
                    adaptiveProbe.verifyRuntimeControl(
                        settings = settings,
                        socksPort = LocalPorts.checked(MciConfig.LOCAL_SOCKS_PORT, settings.socksPort),
                        proxyMode = isProxyMode(),
                        failures = guard.consecutiveFailures,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    RuntimeControl(false, null, "${error.javaClass.simpleName}: ${error.message.orEmpty()}")
                }
                xrayTraffic.probed(activeProbeStats())
                // The pause began under this check.
                if (VpnPauseStore.isPaused()) continue

                if (control.healthy) {
                    guard.recordHealthy()
                    runtimeHealthSuccesses.incrementAndGet()
                    ConnectionMetricsStore.updateLatency(control.latencyMs)
                    nextDelayMs = xrayNextCheckMs(
                        isScreenInteractive(), hasUplink, MciConfig.HEALTH_CHECK_INTERVAL_MS, XRAY_IDLE_HEALTH_INTERVAL_MS,
                    )
                    AppLogRepository.debug(
                        LogSource.SERVICE,
                        "Runtime control gate passed uplinkOnly=$hasUplink ${control.detail}",
                    )
                    continue
                }

                val failureDetail = if (hasUplink) {
                    "user TUN uplink advanced without downlink and control gate failed; ${control.detail}"
                } else {
                    control.detail
                }

                when (guard.recordFailure(coreRunning = true)) {
                    RuntimeHealthAction.KEEP_CONNECTED -> {
                        nextDelayMs = MciConfig.RUNTIME_HEALTH_RETRY_DELAY_MS
                        AppLogRepository.warning(
                            LogSource.SERVICE,
                            "Transient health failure ${guard.consecutiveFailures}/${MciConfig.RUNTIME_HEALTH_MAX_FAILURES}; ${activeModeLabel()} kept active: $failureDetail",
                        )
                    }
                    RuntimeHealthAction.RECOVER -> {
                        AppLogRepository.warning(
                            LogSource.SERVICE,
                            "Runtime health failed ${guard.consecutiveFailures} times; reconnecting: $failureDetail",
                        )
                        scheduleRuntimeRecovery(token, failureDetail)
                        return@launch
                    }
                }
            }
        }
        healthJob = job
        job.invokeOnCompletion { if (healthJob === job) healthJob = null }
    }

    
    private fun scheduleRuntimeRecovery(
        failedToken: Long,
        reason: String,
        penalizeCandidate: Boolean = true,
        replacePendingConnect: Boolean = false,
        routes: List<SmartRoute>? = null,
        firstBudgetMs: Long? = null,
        /** The user chose something else and wants to see it happen. Anything else goes on behind "connected". */
        asked: Boolean = false,
    ) {
        if (destroyed || disconnectGate.isStopping()) return
        val recoveryToken = failedToken + 1L
        if (!generation.compareAndSet(failedToken, recoveryToken)) return
        smartWatchJob?.cancel()
        val lost = activeRoute
        val network = smartNetworkKey()
        smartTrial = null
        val pass = SmartPass(routes ?: routesAfterLoss(lost, network), endless = true, firstBudgetMs = firstBudgetMs ?: SMART_BACK_MS)
        smartNetwork = network ?: smartNetwork
        SmartStatusStore.trying(pass.current.route, previous = lost?.takeIf { it != pass.current.route })
        endPause()
        val pendingConnect = if (replacePendingConnect) connectJob else null
        pendingConnect?.cancel()
        val pendingExit = directExitJob
        pendingExit?.cancel()

        val failedEdge = activeEdge
        val failedCandidate = activeCandidate
        val failedFingerprint = activeFingerprint
        val failedSignature = activeSignature
        val profile = profileStore.activeProfile() ?: profileStore.selectedProfile()
        val selectedAtFailure = profileStore.selectedProfile().id
        if (activeEngine.isXray) {
            com.amyrax.app.auto.XrayLiveFlow.fail(com.amyrax.app.auto.XrayFlowStageId.HEALTH, reason)
            com.amyrax.app.auto.XrayLiveFlow.branch("پایش سلامت", reason, "اتصال دوباره / کانفیگ بعدی")
        }
        if (activeEngine.isXray && penalizeCandidate && failedCandidate != null && failedFingerprint != null && failedSignature != null) {
            adaptiveProfileStore.recordFailure(failedFingerprint, profile, failedSignature, failedCandidate.id)
            AppLogRepository.warning(
                LogSource.ADAPTIVE,
                "Runtime failure recorded candidate=${failedCandidate.id} network=${failedFingerprint.key} reason=$reason",
            )
        }
        if (asked) ConnectionStateStore.markConnecting() else ConnectionStateStore.beginMending()
        runCatching { updateNotification(connected = false) }
        AppLogRepository.warning(
            LogSource.SERVICE,
            "Self-healing connection${failedEdge?.let { " from ${it.role}" }.orEmpty()}: $reason",
        )

        connectKind = PendingConnect.RECOVERY
        val job = serviceScope.launch(start = CoroutineStart.LAZY) {
            try {
                pendingConnect?.join()
                pendingExit?.join()
                lifecycleMutex.withLock {
                    if (recoveryToken != generation.get()) return@launch
                    endPause()
                    cleanupRoute(holdVpn = true)
                    resourcesActive = false
                    if (pass.current.route != activeRoute) useRoute(pass.current.route, previous = lost)
                    delay(MciConfig.RUNTIME_RECOVERY_BACKOFF_MS)
                }
                reconnectLoop.bringBack(
                    isFinal = { it is TunBackendStartException || it is LocalPortBusyException },
                    spareBattery = true,
                    pauseMs = { usual -> smartPauseMs(pass, usual) },
                ) {
                    tryRoute(recoveryToken, pass) {
                        lifecycleMutex.withLock {
                            if (recoveryToken != generation.get()) throw CancellationException("stale recovery generation")
                            cleanupRoute(holdVpn = true)
                            resourcesActive = false
                            connectEngine(recoveryToken, advancedSettingsStore.snapshot(), recovering = true, blameServer = penalizeCandidate) {
                                profileStore.selectedProfile().takeIf { it.id != selectedAtFailure } ?: profile
                            }
                        }
                    }
                }
            } catch (_: CancellationException) {
                
            } catch (error: Exception) {
                Log.e(TAG, "runtime recovery failed", error)
                AppLogRepository.error(LogSource.SERVICE, "Runtime recovery failed", error)
                val status = ConnectRetry.statusMessage(error, noNetwork = deviceHasNoNetwork())
                lifecycleMutex.withLock {
                    if (recoveryToken == generation.get()) when {
                        activeEngine.isDirect -> DirectStatusStore.update(DirectPhase.FAILED, 0, status)
                        activeEngine.isTor -> TorStatusStore.update(TorPhase.FAILED, 0, status)
                        activeEngine.isPow -> PowStatusStore.update(PowPhase.FAILED, 0, status)
                        else -> XrayFailureStore.set(status)
                    }
                    failClosedLocked(recoveryToken)
                }
            }
        }
        connectJob = job
        job.invokeOnCompletion { if (connectJob === job) connectJob = null }
        job.start()
    }

    /** The lost route gets the first try, unless this is another network where better ones are known. */
    private fun routesAfterLoss(lost: SmartRoute?, network: String?): List<SmartRoute> {
        val ranked = smartStore.ranked(network)
        val moved = network != null && network != smartNetwork && smartStore.knows(network)
        return if (lost == null || moved || lost !in ranked) ranked else listOf(lost) + (ranked - lost)
    }

    private fun hasVpnConsent(): Boolean =
        advancedSettingsStore.snapshot().connectionMode == CONNECTION_MODE_PROXY ||
            runCatching { VpnService.prepare(this) == null }.getOrDefault(false)

    private fun deviceHasNoNetwork(): Boolean =
        runCatching { fingerprintResolver.capture() }.getOrNull()?.let { it.networkHandle < 0L } == true

    private fun returnFromFailedSwitch(token: Long, previous: ProxyProfile?, failed: ProxyProfile) {
        val backTo = ConnectRetry.profileAfterFailedSwitch(previous?.id, failed.id, profileStore.selectedProfile().id) { id ->
            profileStore.snapshot().allProfiles.any { it.id == id }
        }
        val selectedAgain = backTo != null && runCatching { profileStore.select(backTo) }.isSuccess
        if (selectedAgain) {
            smartStore.choose(if (backTo == ProxyProfile.AUTO_ID) SmartTarget.Automatic else SmartTarget.OwnConfig(backTo))
            activeRoute = if (backTo == ProxyProfile.AUTO_ID) SmartRoute(SmartRouteKind.XRAY_AUTO) else {
                SmartRoute(SmartRouteKind.XRAY_OWN, profileId = backTo)
            }
        }
        AppLogRepository.warning(
            LogSource.SERVICE,
            "Profile switch to ${failed.name} did not connect; " +
                if (selectedAgain) "going back to ${previous?.name}" else "trying the selected profile until it connects",
        )
        if (selectedAgain) {
            serviceScope.launch(Dispatchers.Main) {
                runCatching {
                    val persian = com.amyrax.app.ui.LanguageStore.get(this@AmyraxVpnService).snapshot() ==
                        com.amyrax.app.ui.DrawerLanguage.PERSIAN
                    val text = com.amyrax.app.ui.ConnectFailureCopy.text(
                        persian, com.amyrax.app.ui.ConnectFailureCopy.NEW_CONFIG,
                    )
                    android.widget.Toast.makeText(this@AmyraxVpnService, text, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
        scheduleRuntimeRecovery(token, "The new config did not connect", penalizeCandidate = false)
    }

    private val connectRestartPacer = RestartPacer()
    @Volatile private var connectRestartJob: Job? = null

    private fun restartPendingConnect() {
        if (connectJob?.isActive != true || disconnectGate.isStopping()) return
        if (connectRestartJob?.isActive == true) return
        val pauseMs = connectRestartPacer.nextPauseMs(SystemClock.elapsedRealtime())
        val job = serviceScope.launch(start = CoroutineStart.LAZY) {
            delay(pauseMs)
            restartConnectNow()
        }
        connectRestartJob = job
        job.start()
    }

    @Volatile private var connectKind = PendingConnect.RECOVERY
    @Volatile private var switchPrevious: ProxyProfile? = null

    private suspend fun restartConnectNow() {
        if (destroyed || disconnectGate.isStopping()) return
        if (ConnectionStateStore.state.value != ConnectionState.CONNECTING) return
        val pending = connectJob?.takeIf { it.isActive } ?: return
        val kind = connectKind
        val previous = switchPrevious
        val token = generation.get()
        val reason = "network adapter or address changed while connecting"
        if (ConnectRetry.restartsWithoutEnd(kind)) {
            scheduleRuntimeRecovery(token, reason, penalizeCandidate = false, replacePendingConnect = true)
            return
        }
        AppLogRepository.warning(LogSource.SERVICE, "Starting the connect again: $reason")
        pending.cancel()
        pending.join()
        lifecycleMutex.withLock {
            if (token != generation.get()) return
            cleanupRoute(holdVpn = true)
            resourcesActive = false
        }
        // Something else has restarted or ended it meanwhile.
        if (destroyed || token != generation.get() || disconnectGate.isStopping()) return
        if (ConnectionStateStore.state.value != ConnectionState.CONNECTING) return
        if (kind == PendingConnect.SWITCH) startSwitchJob(token, previous, emptyList()) else requestConnect()
    }

    private fun requestNetworkRecovery() {
        if (ConnectionStateStore.state.value == ConnectionState.CONNECTING) {
            restartPendingConnect()
            return
        }
        if (!resourcesActive || ConnectionStateStore.state.value != ConnectionState.CONNECTED) return
        if (activeEngine.isPow) {
            if (!powCoordinator.isRetuning()) powCoordinator.notifyPathLost("network address changed")
            return
        }
        scheduleRuntimeRecovery(generation.get(), "network adapter or address changed", penalizeCandidate = false)
    }

    private fun shouldHoldKillSwitch(): Boolean =
        NetworkGuardPolicy.holdOnFailure(networkGuardStore.snapshot().killSwitch, isProxyMode())

    /** While a session mends itself its interface stays, so apps neither lose their network nor go out past the VPN. */
    private fun holdsLine(): Boolean =
        shouldHoldKillSwitch() || (ConnectionStateStore.mending.value && !isProxyMode())

    /** The interface the apps have now: address, prefix, DNS server and MTU. */
    private class TunShape(val address: String, val prefix: Int, val dns: String, val mtu: Int)

    @Volatile private var tunShape: TunShape? = null

    private fun adoptEstablishedTun(pfd: ParcelFileDescriptor?): ParcelFileDescriptor? {
        if (pfd == null) return null
        val previous = killSwitchFd.getAndSet(null)
        if (previous != null && previous !== pfd && previous.fd != pfd.fd) {
            runCatching { previous.close() }
        }
        NetworkGuardStore.setBlocking(false)
        return pfd
    }

    private fun establishKillSwitchTun(): Boolean {
        if (isProxyMode()) return false
        return runCatching {
            // The same address and DNS server as before: to the apps it is still the same network.
            val shape = tunShape ?: TunShape("10.255.255.1", 32, "192.0.2.1", 1280)
            val builder = Builder()
                .setSession("${getString(R.string.app_name)} Kill Switch")
                .setBlocking(true)
                .setMtu(shape.mtu)
                .addAddress(shape.address, shape.prefix)
                .apply { if (activeEngine.isDirect && directCoordinator.usingOpenRung) addRoute("0.0.0.0", 0) else routeAroundPrivateLan("0.0.0.0/0") }
                .addDnsServer(shape.dns)
                .allowFamily(OsConstants.AF_INET)
                .apply {
                    if (shouldHoldKillSwitch()) addDisallowedApplication(packageName)
                    else AppRoutingPreferences.applyTo(this, this@AmyraxVpnService)
                }
            val next = builder.establish() ?: return@runCatching false
            val previous = killSwitchFd.getAndSet(next)
            if (previous != null && previous !== next && previous.fd != next.fd) {
                runCatching { previous.close() }
            }
            if (!holdsLine()) {
                closeKillSwitchTun()
                return@runCatching false
            }
            AppLogRepository.info(LogSource.TUN, "The VPN interface is held while the route comes back")
            true
        }.getOrElse {
            AppLogRepository.error(LogSource.TUN, "Kill switch TUN failed", it)
            false
        }
    }

    private fun closeKillSwitchTun() {
        val held = killSwitchFd.getAndSet(null)
        runCatching { held?.close() }
    }

    private suspend fun failClosedLocked(token: Long) {
        if (token != generation.get()) return
        cleanupRoute(holdVpn = shouldHoldKillSwitch())
        resourcesActive = false
        if (token != generation.get()) return
        ConnectionStateStore.markError()
        SmartStatusStore.clear()
        if (activeEngine.isXray) com.amyrax.app.auto.XrayLiveFlow.failRunning("اتصال ناموفق بود")
        val held = shouldHoldKillSwitch() && killSwitchFd.get() != null
        if (held) {
            NetworkGuardStore.setBlocking(true)
            runCatching { updateKillSwitchNotification() }
            maybeScheduleAutoReconnect()
        } else {
            stopForeground(STOP_FOREGROUND_REMOVE)
            runCatching { updateFailureNotification() }
            stopSelf()
        }
    }

    @Volatile private var autoReconnectFailingSinceMs = 0L

    private fun maybeScheduleAutoReconnect() {
        autoReconnectJob?.cancel()
        if (!networkGuardStore.snapshot().autoConnect) return
        if (NetworkGuardStore.userStoppedThisProcess) return
        val now = SystemClock.elapsedRealtime()
        if (autoReconnectAttempts == 0) autoReconnectFailingSinceMs = now
        val screenOnSeen = screenOnSignal
        val screenOn = isScreenInteractive()
        val usualMs = ConnectRetry.autoReconnectPauseMs(autoReconnectAttempts)
        val delayMs = ConnectRetry.screenOffPauseMs(usualMs, now - autoReconnectFailingSinceMs, screenOn)
        autoReconnectAttempts += 1
        val job = serviceScope.launch {
            if (delayMs > usualMs) delayOrScreenOn(screenOnSeen, screenOn, delayMs) else delay(delayMs)
            if (resourcesActive || connectJob?.isActive == true) return@launch
            if (!networkGuardStore.snapshot().autoConnect) return@launch
            if (NetworkGuardStore.userStoppedThisProcess) return@launch
            val state = ConnectionStateStore.state.value
            if (state != ConnectionState.ERROR && state != ConnectionState.DISCONNECTED) return@launch
            requestConnect()
        }
        autoReconnectJob = job
    }

    private fun onSessionUp() {
        NetworkGuardStore.setBlocking(false)
        activeRoute?.let { route ->
            smartStore.recordConnected(smartNetwork, route)
            SmartStatusStore.up(route)
            startSmartWatch(generation.get())
        }
        startLinkWatch(generation.get())
        autoReconnectAttempts = 0
        autoReconnectJob?.cancel()
        startLanShare()
        if (!activeEngine.isTor) {
            val token = generation.get()
            serviceScope.launch {
                delay(BRIDGE_REFRESH_DELAY_MS)
                if (token != generation.get() || !resourcesActive || VpnPauseStore.isPaused()) return@launch
                runCatching {
                    com.amyrax.app.engine.tor.TorBridgeRefresh.throughEngine(torEngineStore, lanShareUpstreamPort()) {
                        token == generation.get() && resourcesActive
                    }
                }.onFailure { AppLogRepository.debug(LogSource.TOR, "New bridges did not come: ${it.message}") }
            }
        }
    }

    private fun lanShareUpstreamPort(): Int = when {
        activeEngine.isPow -> powCoordinator.socksPort().takeIf { it > 0 } ?: PowCoreConfig.SOCKS_PORT
        activeEngine.isDirect -> directCoordinator.socksPort()
        activeEngine.isTor -> torCoordinator.publicSocksPort().takeIf { it > 0 }
            ?: torEngineStore.snapshot().socksPort
        else -> LocalPorts.of(advancedSettingsStore.snapshot().socksPort)
    }

    private fun startLanShare() {
        val guard = networkGuardStore.snapshot()
        if (!guard.lanShare || !resourcesActive) {
            LanShareProxy.stop()
            return
        }
        runCatching {
            LanShareProxy.start(
                listenPort = guard.lanSharePort,
                mode = guard.lanShareMode,
                upstreamHost = "127.0.0.1",
                upstreamPort = lanShareUpstreamPort(),
                protect = { socket -> protectOutbound(socket) },
            )
        }.onFailure { error ->
            AppLogRepository.warning(LogSource.SERVICE, "LAN share failed", error)
            LanShareStatus.update(LanShareEndpoint(port = guard.lanSharePort, detail = error.message.orEmpty(), mode = guard.lanShareMode))
        }
    }

    private fun applyNetworkGuard() {
        TunPacketFilter.applyFlags(networkGuardStore.snapshot())
        serviceScope.launch {
            if (!networkGuardStore.snapshot().killSwitch) closeKillSwitchTun()
            lifecycleMutex.withLock {
                if (resourcesActive) {
                    startLanShare()
                } else {
                    LanShareProxy.stop()
                }
                if (
                    !resourcesActive &&
                    connectJob?.isActive != true &&
                    NetworkGuardStore.blocking.value &&
                    !networkGuardStore.snapshot().killSwitch
                ) {
                    NetworkGuardStore.setBlocking(false)
                    ConnectionStateStore.markDisconnected()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private fun updateKillSwitchNotification() {
        stopNotificationTraffic()
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ID,
            buildNotification(R.string.vpn_kill_switch_notification),
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL,
            getString(R.string.vpn_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.vpn_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun startForegroundNotification(connected: Boolean) {
        val notification = buildNotification(
            connectionNotificationText(connected),
            trafficSnapshot(connected),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(connected: Boolean) {
        val live = connected && !VpnPauseStore.isPaused()
        if (!live) stopNotificationTraffic()
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ID,
            buildNotification(
                connectionNotificationText(connected),
                trafficSnapshot(connected),
            ),
        )
        if (live) startNotificationTraffic()
    }

    private fun trafficSnapshot(connected: Boolean): NotificationTraffic? =
        if (connected) notificationTrafficMeter.last else null

    private fun startNotificationTraffic() {
        synchronized(notificationTrafficLock) {
            val token = generation.get()
            notificationTrafficLive = true
            if (notificationTrafficJob?.isActive == true && notificationTrafficToken == token) return
            notificationTrafficJob?.cancel()
            notificationTrafficToken = token
            val uid = android.os.Process.myUid()
            val job = serviceScope.launch {
                while (true) {
                    if (token != generation.get() || !resourcesActive || !notificationTrafficLive) return@launch
                    val screenOnSeen = screenOnSignal
                    val interactive = isScreenInteractive()
                    if (
                        ConnectionStateStore.state.value == ConnectionState.CONNECTED &&
                        !VpnPauseStore.isPaused() &&
                        interactive
                    ) {
                        val traffic = notificationTrafficMeter.sample(
                            activeStats(),
                            android.net.TrafficStats.getUidRxBytes(uid),
                            android.net.TrafficStats.getUidTxBytes(uid),
                            SystemClock.elapsedRealtime(),
                        )
                        val notification = buildNotification(connectionNotificationText(true), traffic)
                        synchronized(notificationTrafficLock) {
                            if (notificationTrafficLive && notificationTrafficToken == token) {
                                runCatching {
                                    getSystemService(NotificationManager::class.java)
                                        .notify(NOTIFICATION_ID, notification)
                                }
                            }
                        }
                    }
                    delayOrScreenOn(
                        screenOnSeen,
                        interactive,
                        notificationWaitMs(
                            interactive,
                            batterySettings.snapshot().slowNotification,
                            NOTIFICATION_TRAFFIC_INTERVAL_MS,
                            BATTERY_NOTIFICATION_INTERVAL_MS,
                            STATS_INTERVAL_SCREEN_OFF_MS,
                        ),
                    )
                }
            }
            notificationTrafficJob = job
            job.invokeOnCompletion {
                synchronized(notificationTrafficLock) {
                    if (notificationTrafficJob === job) notificationTrafficJob = null
                }
            }
        }
    }

    private fun stopNotificationTraffic(resetCounters: Boolean = false) {
        synchronized(notificationTrafficLock) {
            notificationTrafficLive = false
            notificationTrafficToken = -1L
            notificationTrafficJob?.cancel()
            notificationTrafficJob = null
        }
        if (resetCounters) notificationTrafficMeter.reset()
    }

    private fun connectionNotificationText(connected: Boolean): Int = when {
        connected && VpnPauseStore.isPaused() && isProxyMode() -> R.string.proxy_paused_notification
        connected && VpnPauseStore.isPaused() -> R.string.vpn_paused_notification
        !connected && ConnectionStateStore.mending.value -> R.string.vpn_keeping_notification
        isProxyMode() && connected -> R.string.proxy_connected_notification
        isProxyMode() -> R.string.proxy_connecting_notification
        connected -> R.string.vpn_connected_notification
        else -> R.string.vpn_connecting_notification
    }

    private fun updateFailureNotification() {
        stopNotificationTraffic()
        getSystemService(NotificationManager::class.java).notify(FAILURE_NOTIFICATION_ID, buildFailureNotification())
    }

    private fun buildFailureNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val persian = LanguageStore.get(this).snapshot() == DrawerLanguage.PERSIAN
        val copy = if (persian) persianNotificationResources else englishNotificationResources
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_amyrax)
            .setContentTitle(copy.getString(R.string.vpn_failed_notification))
            .setContentIntent(openApp)
            .setColor(ContextCompat.getColor(this, R.color.notification_accent))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
    }

    private fun buildNotification(textRes: Int, traffic: NotificationTraffic? = null): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val disconnect = PendingIntent.getService(
            this,
            NOTIFICATION_DISCONNECT_REQUEST,
            Intent(this, AmyraxVpnService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val close = PendingIntent.getService(
            this,
            NOTIFICATION_CLOSE_REQUEST,
            Intent(this, AmyraxVpnService::class.java).setAction(ACTION_CLOSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pause = PendingIntent.getService(
            this,
            NOTIFICATION_PAUSE_REQUEST,
            Intent(this, AmyraxVpnService::class.java).setAction(ACTION_PAUSE_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val engineStatus = textRes == R.string.vpn_connected_notification ||
            textRes == R.string.proxy_connected_notification
        val persian = LanguageStore.get(this).snapshot() == DrawerLanguage.PERSIAN
        val copy = if (persian) persianNotificationResources else englishNotificationResources
        val message = if (engineStatus) {
            copy.getString(R.string.notification_engine_connected, engineShortName())
        } else {
            copy.getString(textRes)
        }
        val country = connectedCountryFor(textRes)?.let { metadata ->
            val label = GpsSpoofTarget.displayName(metadata.countryCode, persian).ifBlank { metadata.countryName }
            VpnNotificationCountry(label, CountryFlagResources.drawableFor(metadata.countryCode))
        }
        val connectedAt = ConnectionStateStore.connectedSince.value?.let {
            ConnectedSession.startedAt(it, SystemClock.elapsedRealtime(), System.currentTimeMillis())
        }
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_amyrax)
            .setVpnContent(this, message, country, traffic, showRates = engineStatus)
            .setContentIntent(openApp)
            .setColor(ContextCompat.getColor(this, R.color.notification_accent))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(connectedAt != null)
            .setUsesChronometer(connectedAt != null)
            .apply { if (connectedAt != null) setWhen(connectedAt) }
            .addAction(
                R.drawable.ic_notification_disconnect,
                copy.getString(R.string.notification_disconnect),
                disconnect,
            )
            .addAction(
                R.drawable.ic_notification_pause,
                copy.getString(if (VpnPauseStore.isPaused()) R.string.notification_resume else R.string.notification_pause),
                pause,
            )
            .addAction(
                R.drawable.ic_notification_close,
                copy.getString(R.string.notification_close),
                close,
            )
            .build()
    }

    private fun engineShortName(): String {
        val engine = engineModeStore.snapshot()
        return when {
            engine.isTor -> "Tor"
            engine.isPow -> "PoW"
            engine.isDirect -> "Direct"
            else -> "Xray"
        }
    }

    private fun notificationResourcesFor(locale: Locale) =
        createConfigurationContext(Configuration(resources.configuration).apply { setLocale(locale) }).resources

    private fun connectedCountryFor(textRes: Int): CountryMetadata? {
        if (textRes != R.string.vpn_connected_notification && textRes != R.string.proxy_connected_notification) {
            return null
        }
        return connectedCountry()
    }

    private fun connectedCountry(): CountryMetadata? {
        val engine = engineModeStore.snapshot()
        if (engine.isDirect) {
            val verified = DirectStatusStore.status.value.exitCountryCode
            if (verified.isNotEmpty()) return CountryMetadata.resolve(verified, null)
        }
        val exitState = ExitIpInfoRepository.get(this).state.value
        if (exitState.profileId == currentExitLookupId()) {
            val fromExit = exitState.info
                ?.let { CountryMetadata.resolve(it.countryCode, it.country) }
                ?.takeIf { it.isKnown }
            if (fromExit != null) return fromExit
        }
        val raw = when {
            // The chosen country only while it is in use.
            engine.isPow -> PowStatusStore.status.value.exitRegion.ifBlank {
                if (PowLiveExit.warpOnly) "" else powEngineStore.snapshot().exitCountryCode
            }
            engine.isTor -> if (TorStatusStore.exitFallback.value.isEmpty()) torEngineStore.snapshot().exitCountryCode else ""
            engine.isDirect -> ""
            else -> profileStore.selectedProfile().country.countryCode
        }
        return CountryMetadata.resolve(raw, null).takeIf { it.isKnown }
    }

    private fun currentExitLookupId(): String {
        val engine = engineModeStore.snapshot()
        val powWarpOnly = engine.isPow && PowLiveExit.warpOnly
        val exitCountry = when {
            engine.isTor -> torEngineStore.snapshot().exitCountryCode
            powWarpOnly -> ""
            engine.isPow -> powEngineStore.snapshot().exitCountryCode
            else -> ""
        }
        return ExitIpInfoRepository.lookupId(
            profileId = profileStore.selectedProfile().id,
            torEngine = engine.isTor,
            exitCountryCode = exitCountry,
            powEngine = engine.isPow,
            powWarpOnly = powWarpOnly,
            directModeKey = DirectStatusStore.status.value.exitLookupKey.takeIf { engine.isDirect },
        )
    }

    fun protectSocket(fd: Int): Boolean = protectOutbound(fd)

    fun protectOutbound(fd: Int): Boolean {
        if (!SocketProtectGate.isEnabled(this)) return true
        return protect(fd)
    }

    fun protectOutbound(socket: java.net.Socket): Boolean {
        if (!SocketProtectGate.isEnabled(this)) return true
        return protect(socket)
    }

    fun onEvent(json: String) {
        if (activeEngine.isPow) powCoordinator.onNativeEvent(json)
    }

    companion object {
        private val routeLifecycle = VpnRouteLifecycle(CoroutineScope(SupervisorJob() + Dispatchers.IO))
        private const val DISCONNECT_DRAIN_WARNING_MS = 5_000L
        private const val DISCONNECT_CHECKS_MS = 2_000L
        private const val NO_ANSWER = -1L
        private const val LINK_PROOF_TRIES = 3
        private const val LINK_LOOK_MS = 2_000L
        private const val LINK_LOOK_DARK_MS = 30_000L
        private const val LINK_DOUBT_MS = 400L
        private const val LINK_PROOF_MS = 6_000
        private const val LINK_PROOF_MORE_MS = 4_000
        private const val LINK_NETWORK_MS = 6_000
        private const val TRIAL_PINGS = 3

        /** Being measured does not count against the time a route has to come up. */
        private const val TRIAL_SPARE_MS = 12_000L
        private const val SMART_SETTLE_MS = 2_500L
        private const val SMART_FIRST_PINGS = 4
        private const val SMART_PING_GAP_MS = 700L
        private const val SMART_WATCH_MS = 45_000L
        private const val SMART_WATCH_DARK_MS = 1_800_000L
        private const val SMART_WINDOW = 6
        private const val SMART_POOR_ROUNDS = 3
        private const val SMART_EXIT_WAIT_MS = 60_000L
        private const val SMART_TRIAL_MS = 45_000L

        /** A route that was up a moment ago comes back sooner than this, or not at all. */
        private const val SMART_BACK_MS = 45_000L
        private const val SMART_REST_MS = 600_000L
        private const val SMART_MOVE_PAUSE_MS = 1_000L
        const val ACTION_CONNECT = "com.amyrax.app.CONNECT"
        const val ACTION_DISCONNECT = "com.amyrax.app.DISCONNECT"
        const val ACTION_PAUSE_TOGGLE = "com.amyrax.app.PAUSE_TOGGLE"
        const val ACTION_CLOSE = "com.amyrax.app.CLOSE"
        const val ACTION_APPLY_SMART = "com.amyrax.app.APPLY_SMART"
        const val ACTION_APPLY_DIRECT_EXIT = "com.amyrax.app.APPLY_DIRECT_EXIT"
        const val ACTION_APPLY_NETWORK_GUARD = "com.amyrax.app.APPLY_NETWORK_GUARD"
        const val ACTION_APPLY_DIRECT_WHITELIST = "com.amyrax.app.APPLY_DIRECT_WHITELIST"
        const val ACTION_NETWORK_REPLACED = "com.amyrax.app.NETWORK_REPLACED"
        const val ACTION_ROUTE_MTU_PROBE = "com.amyrax.app.ROUTE_MTU_PROBE"
        const val ACTION_CANCEL_ROUTE_MTU_PROBE = "com.amyrax.app.CANCEL_ROUTE_MTU_PROBE"
        const val ACTION_REFRESH_LATENCY = "com.amyrax.app.REFRESH_LATENCY"
        const val EXTRA_ROUTE_PROBE_ID = "route_probe_id"

        private const val TAG = "AVPN"
        private const val AUTO_FAILOVER_TRIES = 3
        private const val AUTO_SPEED_DELAY_MS = 20_000L
        private const val NOTIFICATION_CHANNEL = "amyrax_mci_vpn"
        private const val NOTIFICATION_ID = 1001
        private const val FAILURE_NOTIFICATION_ID = 1011
        private const val NOTIFICATION_DISCONNECT_REQUEST = 1002
        private const val NOTIFICATION_PAUSE_REQUEST = 1004
        private const val NOTIFICATION_CLOSE_REQUEST = 1003
        private const val STATS_INTERVAL_MS = 5_000L
        private const val STATS_WATCHED_MS = 1_000L
        private const val NOTIFICATION_TRAFFIC_INTERVAL_MS = 1_000L
        private const val BATTERY_NOTIFICATION_INTERVAL_MS = 3_000L
        private const val STATS_INTERVAL_SCREEN_OFF_MS = 15_000L
        private const val ADAPTIVE_STABILITY_WINDOW_MS = 60_000L
        private const val ADAPTIVE_PROBE_WARMUP_MS = 800L
        private const val TOR_WATCHDOG_INTERVAL_MS = 60_000L
        private const val CORE_WATCH_MS = 10_000L
        private const val TOR_WATCHDOG_DOUBT_MS = 15_000L
        private const val POST_CONNECT_HEALTH_DELAY_MS = 8_000L
        private const val PREWARM_MIN_GAP_MS = 60_000L
        private const val PREWARM_TIMEOUT_MS = 4_000
        private const val NETWORK_WATCH_INTERVAL_MS = 3_000L
        private const val NETWORK_WATCH_SCREEN_OFF_MS = 15_000L
        private const val XRAY_IDLE_HEALTH_INTERVAL_MS = 120_000L
        private const val BRIDGE_REFRESH_DELAY_MS = 60_000L
        private const val NETWORK_CHANGE_CONFIRMATIONS = 2
        private const val AI_ROUTE_SETTLE_MS = 2_500L
        private const val ROUTE_MTU_PROBE_WARMUP_MS = 300L
        private const val ROUTE_STATS_SETTLE_MS = 50L
        private const val ROUTE_VPN_NETWORK_TIMEOUT_MS = 5_000L
        private const val ROUTE_VPN_NETWORK_POLL_MS = 50L

    }
}

