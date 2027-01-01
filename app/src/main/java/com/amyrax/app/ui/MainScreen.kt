// Copyright (c) 2026 Amyrax VPN
// SPDX-License-Identifier: AGPL-3.0-only
// Third-party rights and attributions are preserved.

package com.amyrax.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowDown
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrax.app.core.ConnectionState
import com.amyrax.app.engine.EngineModeStore
import com.amyrax.app.platform.PlatformFeatures
import com.amyrax.app.platform.platformText
import com.amyrax.app.profiles.ProfileCountryRepository
import com.amyrax.app.profiles.ProfileEndpoint
import com.amyrax.app.profiles.ProfileLatencyCache
import com.amyrax.app.profiles.ProfileStore
import com.amyrax.app.profiles.ProxyProfile
import com.amyrax.app.settings.AdvancedSettingsStore
import com.amyrax.app.settings.BatterySettingsStore
import com.amyrax.app.smart.SmartConnectStore
import com.amyrax.app.smart.SmartTarget
import com.amyrax.app.ui.theme.AmyraxColors
import com.amyrax.app.update.AppRelease
import com.amyrax.app.update.AppUpdateManager
import com.amyrax.app.update.UpdateCheckResult
import com.amyrax.app.update.UpdateUiState
import com.amyrax.app.update.UpdateWatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MainScreen(
    state: ConnectionState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onChoiceChanged: () -> Unit,
    onMinimize: () -> Unit,
    onCloseApp: () -> Unit,
) {
    val context = LocalContext.current
    val profileStore = remember(context) { ProfileStore(context) }
    val profileLatencyCache = remember(context) { ProfileLatencyCache(context) }
    val countryRepository = remember(context) { ProfileCountryRepository.get(context) }
    val advancedSettings = remember(context) { AdvancedSettingsStore(context) }
    val batteryStore = remember(context) { BatterySettingsStore.get(context) }
    val batterySettings by batteryStore.settings.collectAsStateWithLifecycle()
    val engineModeStore = remember(context) { EngineModeStore.get(context) }
    val engineMode by engineModeStore.mode.collectAsStateWithLifecycle()
    val smartStore = remember(context) { SmartConnectStore.get(context) }
    val smartChoice by smartStore.choice.collectAsStateWithLifecycle()
    val sniMakerController = remember(context.applicationContext) { SniMakerController(context) }
    val routeSpeedTestController = remember(context.applicationContext) { RouteSpeedTestController.get(context) }
    val updateManager = remember(context.applicationContext) { AppUpdateManager(context.applicationContext) }
    var selectedDestination by rememberSaveable { mutableStateOf(DrawerDestination.HOME) }
    var powSettingsBack by rememberSaveable { mutableStateOf(DrawerDestination.SETTINGS) }
    var torSettingsBack by rememberSaveable { mutableStateOf(DrawerDestination.SETTINGS) }
    var directSettingsBack by rememberSaveable { mutableStateOf(DrawerDestination.SETTINGS) }
    var xraySettingsBack by rememberSaveable { mutableStateOf(DrawerDestination.SETTINGS) }
    val languageStore = remember(context) { LanguageStore.get(context) }
    val selectedLanguage by languageStore.language.collectAsStateWithLifecycle()
    val settingsRevision by com.amyrax.app.settings.SettingsBackup.revision.collectAsStateWithLifecycle()
    val frame = rememberFrame()
    val sidebar = frame.bar == FrameBar.SIDEBAR
    val motion = remember(context) { platformAnimates(context) } &&
        !(PlatformFeatures.BATTERY_MANAGEMENT && batterySettings.staticHomeEffects)
    val arrival = rememberArrival(frame, motion)
    val glass = rememberGlassState()
    WatchGlass(glass, selectedDestination)
    val backdrop = rememberGlassBackdrop()
    val scope = rememberCoroutineScope()
    val homeRemoteFocus = remember { HomeRemoteFocus() }
    var homeProfile by remember { mutableStateOf(profileStore.selectedProfile()) }
    var homeCountry by remember { mutableStateOf(homeProfile.country) }
    var homeLocationVisible by remember { mutableStateOf(false) }
    var directOptionsUnlocked by rememberSaveable { mutableStateOf(false) }
    var homeConfigsLibrary by remember { mutableStateOf(profileStore.snapshot()) }
    var homeConfigLatencies by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    val activeProfileId = remember(state, settingsRevision, homeLocationVisible, selectedDestination, homeConfigsLibrary) {
        if (state == ConnectionState.CONNECTED) profileStore.activeProfile()?.id else null
    }
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var updateDialogVisible by remember { mutableStateOf(false) }
    var awaitingDownloadPermission by remember { mutableStateOf<AppRelease?>(null) }
    var backPromptVisible by remember { mutableStateOf(false) }
    var backPromptConnected by remember { mutableStateOf(false) }

    val updates = remember(context) { UpdateWatch.get(context) }
    val updateOpened by updates.opened.collectAsStateWithLifecycle()

    suspend fun performUpdateCheck(asked: Boolean) {
        updateState = UpdateUiState.Checking
        updateState = try {
            when (val result = updates.check()) {
                UpdateCheckResult.Current -> UpdateUiState.UpToDate
                is UpdateCheckResult.Available -> {
                    if (asked || updates.mayAsk(result.release)) updateDialogVisible = true
                    UpdateUiState.Available(result.release)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            UpdateUiState.Error(error.message ?: "Could not check GitHub Releases")
        }
    }

    DisposableEffect(sniMakerController) {
        onDispose {
            sniMakerController.close()
        }
    }
    LifecycleStartEffect(updates) {
        updates.visible = true
        onStopOrDispose { updates.visible = false }
    }
    KeepAdsFresh(state == ConnectionState.CONNECTED)
    LaunchedEffect(updateOpened) {
        // The first look at every start; a tap on the notification leads to the new version itself.
        if (updateState !is UpdateUiState.Downloading && (updateOpened || updateState == UpdateUiState.Idle)) performUpdateCheck(asked = updateOpened)
        if (updateOpened) updates.shown()
    }
    val goBack: () -> Unit = { selectedDestination = parentPage(selectedDestination, sidebar) }
    val checkForUpdates: () -> Unit = {
        if (updateState != UpdateUiState.Checking && updateState !is UpdateUiState.Downloading) {
            scope.launch { performUpdateCheck(asked = true) }
        }
    }
    fun downloadUpdate(release: AppRelease) {
        if (updateState !is UpdateUiState.Downloading) {
            scope.launch {
                updateDialogVisible = true
                updateState = UpdateUiState.Downloading(release, 0)
                updateState = try {
                    val fileName = updateManager.downloadUpdate(release) { progress ->
                        updateState = UpdateUiState.Downloading(release, progress)
                    }
                    UpdateUiState.Ready(release, fileName)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    UpdateUiState.Error(error.message ?: "The update could not be downloaded", release)
                }
            }
        }
    }
    val downloadPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val release = awaitingDownloadPermission
        awaitingDownloadPermission = null
        if (release != null) {
            if (granted) downloadUpdate(release)
            else updateState = UpdateUiState.Error("Allow storage access to save the APK in Downloads.", release)
        }
    }
    val beginUpdate: (AppRelease) -> Unit = { release ->
        if (awaitingDownloadPermission == null && updateState !is UpdateUiState.Downloading) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            ) {
                awaitingDownloadPermission = release
                updateDialogVisible = true
                downloadPermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                downloadUpdate(release)
            }
        }
    }

    BackHandler(enabled = selectedDestination != DrawerDestination.HOME) {
        selectedDestination = if (
            selectedDestination == DrawerDestination.POW_SETTINGS
        ) {
            powSettingsBack
        } else if (selectedDestination == DrawerDestination.TOR_SETTINGS) {
            torSettingsBack
        } else if (selectedDestination == DrawerDestination.DIRECT_SETTINGS) {
            directSettingsBack
        } else if (selectedDestination == DrawerDestination.ADVANCED_SETTINGS) {
            xraySettingsBack
        } else {
            parentPage(selectedDestination, sidebar)
        }
    }
    BackHandler(
        enabled = selectedDestination == DrawerDestination.HOME &&
            !homeLocationVisible &&
            !updateDialogVisible,
    ) {
        val connected = state == ConnectionState.CONNECTED
        if (backPromptVisible && backPromptConnected == connected) {
            backPromptVisible = false
            if (connected) onMinimize() else onCloseApp()
        } else {
            backPromptConnected = connected
            backPromptVisible = true
        }
    }

    LaunchedEffect(backPromptVisible, backPromptConnected) {
        if (backPromptVisible) {
            delay(DOUBLE_BACK_WINDOW_MS)
            backPromptVisible = false
        }
    }

    LaunchedEffect(selectedDestination, state, settingsRevision, smartChoice) {
        val library = profileStore.snapshot()
        homeConfigsLibrary = library
        homeConfigLatencies = profileLatencyCache.snapshot(library.allProfiles.mapTo(hashSetOf(), ProxyProfile::id))
        val nextProfile = if (state == ConnectionState.CONNECTED) {
            profileStore.activeProfile() ?: profileStore.selectedProfile()
        } else {
            profileStore.selectedProfile()
        }
        homeProfile = nextProfile
        homeCountry = nextProfile.country
        val settings = advancedSettings.snapshot().validated()
        val endpoint = if (state == ConnectionState.CONNECTED) {
            profileStore.activeEndpoint()
        } else {
            null
        } ?: ProfileEndpoint(settings.primaryAddress, settings.primaryPort)
        homeCountry = countryRepository.resolve(nextProfile, endpoint).country
    }

    LaunchedEffect(selectedDestination) {
        if (selectedDestination != DrawerDestination.HOME) return@LaunchedEffect
        if (!KeyboardNavigationState.value) return@LaunchedEffect
        delay(80)
        runCatching { homeRemoteFocus.connect.requestFocus() }
    }

    CompositionLocalProvider(
        LocalHomePersian provides (selectedLanguage == DrawerLanguage.PERSIAN),
        LocalHomeRemoteFocus provides homeRemoteFocus,
        LocalFrame provides frame,
        LocalArrival provides arrival,
        LocalGlass provides glass,
    ) {
    LocalizedFonts {
        val tab = HomeTab.entries.firstOrNull { it.destination == selectedDestination }
        val tabs = frame.bar == FrameBar.TABS
        val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val tabSpace = if (tabs) TabBarHeight + TabBarMargin * 2 else 0.dp
        val pageDirection = LocalLayoutDirection.current
        val places = Locations(
            target = smartChoice.target, library = homeConfigsLibrary, latencies = homeConfigLatencies, connected = state == ConnectionState.CONNECTED,
            onSelect = { target ->
                homeLocationVisible = false
                if (target != smartChoice.target) {
                    smartStore.choose(target)
                    onChoiceChanged()
                }
            },
            onManage = {
                homeLocationVisible = false
                selectedDestination = DrawerDestination.CONFIGS
            },
        )
        Box(modifier = Modifier.fillMaxSize().background(AmyraxColors.Background)) {
            BesideBar(
                bar = if (tabs) null else ({
                    SideBar(
                        selectedDestination, { selectedDestination = it }, sidebar, motion,
                        Modifier.arrives(arrival, if (selectedLanguage == DrawerLanguage.PERSIAN) 28.dp else (-28).dp),
                    )
                }),
                persian = selectedLanguage == DrawerLanguage.PERSIAN,
            ) {
            val pages: @Composable (DrawerDestination) -> Unit = { page ->
            val top = if (sidebar) SidePlaces.any { it.destination == page } else HomeTab.entries.any { it.destination == page }
            CompositionLocalProvider(LocalLayoutDirection provides pageDirection, LocalTopPlace provides top, LocalTabSpace provides if (top) tabSpace else 0.dp) {
            when (page) {
                DrawerDestination.CONFIGS -> ConfigsScreen(
                    onMenuClick = goBack,
                    connectionState = state,
                    activeProfileId = activeProfileId,
                    activeEndpoint = if (state == ConnectionState.CONNECTED) profileStore.activeEndpoint() else null,
                    onChoiceChanged = onChoiceChanged,
                )
                DrawerDestination.SNI_SCANNER -> SniScannerScreen(onMenuClick = goBack)
                DrawerDestination.SNI_MAKER -> SniMakerScreen(
                    onMenuClick = goBack,
                    controller = sniMakerController,
                )
                DrawerDestination.ROUTE_SPEED_TEST -> RouteSpeedTestScreen(
                    controller = routeSpeedTestController,
                    onBackClick = goBack,
                )
                DrawerDestination.LIVE_LOGS -> LiveLogsScreen(onMenuClick = goBack)
                DrawerDestination.APP_BYPASS -> AppBypassScreen(onMenuClick = goBack)
                DrawerDestination.BATTERY -> BatteryManagementScreen(onMenuClick = goBack)
                DrawerDestination.SETTINGS -> SettingsScreen(
                    onMenuClick = goBack,
                    language = selectedLanguage,
                    onLanguage = languageStore::set,
                    onAdvancedSettingsClick = {
                        xraySettingsBack = DrawerDestination.SETTINGS
                        selectedDestination = DrawerDestination.ADVANCED_SETTINGS
                    },
                    onPowSettingsClick = {
                        powSettingsBack = DrawerDestination.SETTINGS
                        selectedDestination = DrawerDestination.POW_SETTINGS
                    },
                    onTorSettingsClick = {
                        torSettingsBack = DrawerDestination.SETTINGS
                        selectedDestination = DrawerDestination.TOR_SETTINGS
                    },
                    onDirectSettingsClick = {
                        directSettingsBack = DrawerDestination.SETTINGS
                        selectedDestination = DrawerDestination.DIRECT_SETTINGS
                    },
                )
                DrawerDestination.ADVANCED_SETTINGS -> XraySettingsScreen(
                    onBack = { selectedDestination = xraySettingsBack },
                )
                DrawerDestination.POW_SETTINGS -> PowSettingsScreen(
                    onBack = { selectedDestination = powSettingsBack },
                )
                DrawerDestination.TOR_SETTINGS -> TorSettingsScreen(
                    onBack = { selectedDestination = torSettingsBack },
                )
                DrawerDestination.DIRECT_SETTINGS -> DirectSettingsScreen(
                    onBack = { selectedDestination = directSettingsBack },
                    unlocked = directOptionsUnlocked,
                    onUnlock = { directOptionsUnlocked = true },
                )
                DrawerDestination.SUPPORT -> SupportScreen(
                    onMenuClick = goBack,
                    updateState = updateState,
                    onCheckForUpdate = checkForUpdates,
                    onUpdate = beginUpdate,
                )
                DrawerDestination.TOOLS -> ToolsScreen(onOpen = { selectedDestination = it })
                else -> HomeScreen(
                    state = state,
                    profile = if (homeCountry.isKnown) homeProfile.copy(country = homeCountry) else homeProfile,
                    choice = smartChoice,
                    configName = homeConfigsLibrary.allProfiles
                        .firstOrNull { it.id == (smartChoice.target as? SmartTarget.OwnConfig)?.profileId }
                        ?.name.orEmpty(),
                    motion = motion,
                    bottomSpace = tabSpace,
                    places = places,
                    onPrimaryAction = when (state) {
                        ConnectionState.CONNECTED, ConnectionState.CONNECTING -> onDisconnect
                        ConnectionState.DISCONNECTING -> ({})
                        ConnectionState.DISCONNECTED, ConnectionState.ERROR -> onConnect
                    },
                    onLogs = { selectedDestination = DrawerDestination.LIVE_LOGS },
                    onLocation = { homeLocationVisible = true },
                    onGoal = { goal ->
                        smartStore.choose(goal)
                        onChoiceChanged()
                    },
                )
            }
            }
            }
            PageHost(
                target = selectedDestination,
                modifier = Modifier.fillMaxSize().then(if (tabs) Modifier.glassBackdrop(backdrop, glass.tier) else Modifier)
                    // The home page moves its own parts.
                    .graphicsLayer { alpha = if (selectedDestination == DrawerDestination.HOME) 1f else 0.4f + 0.6f * arrival.share },
                content = pages,
            )
            if (motion) WarmPages(
                busy = state == ConnectionState.CONNECTING || selectedDestination != DrawerDestination.HOME,
                // A window may become wide at any moment, and then its first picture has to be there at once.
                wide = if (PlatformFeatures.PHONE || !tabs) null else ({
                    CompositionLocalProvider(LocalFrame provides frame.copy(bar = FrameBar.SIDEBAR, home = HomeLayout.LIST_BESIDE)) {
                        SideBar(selectedDestination, {}, wide = true, motion = false)
                        LocationPane(places, columns = 1, Modifier.width(380.dp).fillMaxHeight())
                    }
                }),
                page = pages,
            )
            }
            if (tabs) {
                AnimatedVisibility(
                    visible = tab != null,
                    enter = fadeIn(AmyraxMotion.standard()) + slideInVertically(spring(0.78f, Spring.StiffnessMediumLow)) { it },
                    exit = fadeOut(AmyraxMotion.quick()) + slideOutVertically(AmyraxMotion.standard()) { it },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).padding(bottom = navigation + TabBarMargin).zIndex(10f)
                        .graphicsLayer { alpha = arrival.share; translationY = 24.dp.toPx() * (1f - arrival.share) },
                ) {
                    var shown by remember { mutableStateOf(HomeTab.HOME) }
                    if (tab != null) shown = tab
                    HomeTabBar(shown, { selectedDestination = it.destination }, backdrop, motion)
                }
            }
            HomeLocationDialog(
                visible = homeLocationVisible,
                places = places,
                onDismissRequest = { homeLocationVisible = false },
            )
            AppUpdateDialog(
                state = updateState,
                visible = updateDialogVisible,
                onUpdate = beginUpdate,
                onDismiss = {
                    (updateState as? UpdateUiState.Available)?.let { updates.postpone(it.release) }
                    updateDialogVisible = false
                },
            )
            DoubleBackPrompt(
                visible = backPromptVisible,
                connected = backPromptConnected,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navigation + (if (tab != null) tabSpace else 0.dp) + 16.dp)
                    .zIndex(100f),
            )
        }
    }
    }
}

/** The page, and beside it the bar when the window has one: on the right in Persian, on the left in English. */
@Composable
private fun BesideBar(bar: (@Composable () -> Unit)?, persian: Boolean, page: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides if (persian) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Row(Modifier.fillMaxSize()) {
            if (bar != null) bar()
            // The bar already stands clear of a notch on its side. The page stays the same one with and without a bar.
            val clear = if (bar != null) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier
            Box(Modifier.weight(1f).fillMaxHeight().then(clear)) { page() }
        }
    }
}

@Composable
private fun DoubleBackPrompt(
    visible: Boolean,
    connected: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = if (connected) AmyraxColors.Connected else AmyraxColors.Accent
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(AmyraxMotion.standard()) + slideInVertically(spring(0.72f, Spring.StiffnessMediumLow)) { it },
        exit = fadeOut(AmyraxMotion.quick()) + slideOutVertically(AmyraxMotion.standard()) { it / 2 },
    ) {
        Row(
            modifier = Modifier
                .shadow(18.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.4f), spotColor = Color.Black.copy(alpha = 0.4f))
                .background(AmyraxColors.Surface, CircleShape)
                .border(1.dp, AmyraxColors.CardBorder, CircleShape)
                .padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(40.dp).background(accent.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(
                    if (connected) Icons.Outlined.KeyboardDoubleArrowDown else Icons.Outlined.PowerSettingsNew,
                    contentDescription = null, tint = accent, modifier = Modifier.size(21.dp),
                )
            }
            Column {
                Text(
                    if (connected) homeText("The VPN stays on", "اتصال روشن می‌مونه") else homeText("Close the app", "بستن برنامه"),
                    color = AmyraxColors.TextPrimary, fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, fontFamily = homeLocalizedFont(),
                )
                Text(
                    if (connected) homeText(platformText("Press back again to minimize"), platformText("برای کوچک کردن، دوباره برگشت رو بزن"))
                    else homeText(platformText("Press back again to exit completely"), platformText("برای خروج کامل، دوباره برگشت رو بزن")),
                    color = AmyraxColors.TextSecondary, fontSize = 12.sp, lineHeight = 18.sp, fontFamily = homeLocalizedFont(),
                )
            }
        }
    }
}

/** Room that the floating tabs need at the end of a page. */
internal val LocalTabSpace = staticCompositionLocalOf { 0.dp }

/** Where "back" leads. The tools have a page of their own, except where the side bar lists them. */
internal fun parentPage(page: DrawerDestination, sidebar: Boolean): DrawerDestination = when (page) {
    DrawerDestination.SNI_SCANNER, DrawerDestination.SNI_MAKER, DrawerDestination.ROUTE_SPEED_TEST, DrawerDestination.LIVE_LOGS,
    DrawerDestination.APP_BYPASS, DrawerDestination.BATTERY, DrawerDestination.SUPPORT ->
        if (sidebar) DrawerDestination.HOME else DrawerDestination.TOOLS
    else -> DrawerDestination.HOME
}

private const val DOUBLE_BACK_WINDOW_MS = 2_200L
