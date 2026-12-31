package eu.openblue.transit.ui.main

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import eu.openblue.transit.R
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.openblue.transit.data.AgeProfile
import eu.openblue.transit.data.JourneyItem
import eu.openblue.transit.data.LegItem
import eu.openblue.transit.data.StopItem
import eu.openblue.transit.data.SystemKey
import eu.openblue.transit.data.TripInfo
import eu.openblue.transit.data.TripMatchCandidate
import eu.openblue.transit.data.TripStopItem
import eu.openblue.transit.service.AutoDetectController
import eu.openblue.transit.service.TripTrackingController
import eu.openblue.transit.ui.theme.AppleModalScreen
import eu.openblue.transit.ui.theme.AppleMotion
import eu.openblue.transit.ui.theme.ApplePopoverBloom
import eu.openblue.transit.ui.theme.ApplePushOverlay
import eu.openblue.transit.ui.theme.ApplePushScreen
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.LocalIsEnglish
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.applePressable
import eu.openblue.transit.ui.theme.formatDurationLocalized
import eu.openblue.transit.ui.theme.formatTransfersLocalized
import eu.openblue.transit.ui.theme.tr
import eu.openblue.transit.ui.theme.trStatic
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

@Composable
fun MainScreen(
    vm: MainScreenViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(10_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    // 30-second silent background live-delay refresh while route results are loaded
    LaunchedEffect(state.response?.baseDateStr, state.response != null) {
        if (state.response != null) {
            while (true) {
                delay(30_000L)
                vm.refreshLiveDelays()
            }
        }
    }

    val mainListState = rememberLazyListState()
    val context = LocalContext.current
    val legalPrefs = remember(context) { context.getSharedPreferences("opentransit_prefs", android.content.Context.MODE_PRIVATE) }
    var legalAccepted by remember(legalPrefs) { mutableStateOf(legalPrefs.getInt("legal_accepted_version", 0) >= 1) }
    val activeConnectionInfo = state.activeConnectionInfo
    val activeDetail = state.activeTripDetail
    val autoDetectState by AutoDetectController.state.collectAsState()
    val trackedTrip by TripTrackingController.activeTrip.collectAsState()
    val trackedStatus by TripTrackingController.status.collectAsState()

    var activeBottomTab by remember { mutableIntStateOf(if (TripTrackingController.activeTrip.value != null) 2 else 0) } // 0 = Search, 1 = Plan, 2 = Active trip
    var pickingForPlanner by remember { mutableStateOf(false) }
    var plannerMapJourney by remember { mutableStateOf<JourneyItem?>(null) }
    LaunchedEffect(Unit) { TripPlannerStore.ensureLoaded(context) }
    LaunchedEffect(trackedTrip?.trackingKey) {
        if (trackedTrip != null) {
            pickingForPlanner = false
            activeBottomTab = 2
        } else if (activeBottomTab == 2) {
            activeBottomTab = 0
        }
    }
    val pendingDeepLink = TripPlannerStore.pendingDeepLinkCode
    LaunchedEffect(pendingDeepLink) {
        if (!pendingDeepLink.isNullOrBlank()) {
            pickingForPlanner = false
            vm.closeResults()
            vm.closeDepartureBoard()
            vm.closeSettings()
            vm.closeTripDetail()
            vm.closeConnectionInfo()
            activeBottomTab = 1
        }
    }
    val activePlanTrip = TripPlannerStore.activeTrip()
    val pendingSharedTicket by eu.openblue.transit.data.SharedTicketBus.pendingUri.collectAsState()
    LaunchedEffect(pendingSharedTicket) {
        if (pendingSharedTicket != null) {
            activeBottomTab = 4 // Switch straight to Tickets tab to import shared PDF/QR
        }
    }

    val hasOverlayScreen = state.showResultsScreen ||
        state.showDepartureBoard ||
        state.showSettings ||
        state.showOnboarding ||
        activeDetail != null ||
        activeConnectionInfo != null ||
        autoDetectState.exitPickerCandidate != null
    val baseScale by animateFloatAsState(
        targetValue = if (hasOverlayScreen) 0.965f else 1f,
        animationSpec = AppleMotion.DepthScaleSpec,
        label = "appleBaseDepthScale"
    )
    val baseAlpha by animateFloatAsState(
        targetValue = if (hasOverlayScreen) 0.72f else 1f,
        animationSpec = AppleMotion.FastFadeSpec,
        label = "appleBaseDepthAlpha"
    )

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Scaffold(
            modifier = Modifier.graphicsLayer {
                scaleX = baseScale
                scaleY = baseScale
                alpha = baseAlpha
            },
            containerColor = WebColors.MainBg,
            topBar = {
                WebNavbar(
                    statusText = state.serverStatus,
                    isOffline = state.isOffline,
                    autoDetectActive = autoDetectState.isRunning,
                    onOpenSettings = vm::openSettings
                )
            },
            bottomBar = {
                MainBottomNavBar(
                    activeTab = activeBottomTab,
                    planLegsCount = activePlanTrip.legs.size,
                    hasActiveTrip = trackedTrip != null,
                    onSelectTab = { tab ->
                        if (tab == 1) pickingForPlanner = false
                        activeBottomTab = tab
                    }
                )
            }
        ) { innerPadding ->
            AnimatedContent(
                targetState = activeBottomTab,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(210)) + scaleIn(initialScale = 0.985f, animationSpec = tween(210)))
                        .togetherWith(fadeOut(animationSpec = tween(150)))
                },
                label = "appleTabSwitch"
            ) { currentTab ->
            if (currentTab == 2 && trackedTrip != null) {
                ActiveTripScreen(
                    trip = trackedTrip!!,
                    status = trackedStatus,
                    nowMillis = nowMillis,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            } else if (currentTab == 3) {
                LiveMapScreen(
                    countryCode = ActiveCountryState.code,
                    onOpenTrip = { leg -> vm.openTripDetail(leg) },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            } else if (currentTab == 4) {
                TicketsScreen(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            } else {
            LazyColumn(
                state = mainListState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Spacer(Modifier.height(4.dp))
                    UpdateAvailableBanner(state = state, vm = vm)
                    LegacyAppUninstallBanner()
                    ActiveTrackedTripBanner(vm = vm)
                    if (activeBottomTab == 0) {
                        if (pickingForPlanner) {
                            Surface(
                                color = WebColors.AccentBg,
                                border = BorderStroke(1.dp, WebColors.AccentBorder),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            painter = painterResource(CoolIcons.Route),
                                            contentDescription = null,
                                            tint = WebColors.AccentLight,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = tr(
                                                "Přidáváš do „${activePlanTrip.name}“ — vyhledej a klepni na „+ Do cesty“",
                                                "Adding to \"${activePlanTrip.name}\" — search & tap '+ Plan'"
                                            ),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = WebColors.TextPrimary
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Surface(
                                        color = WebColors.Surface2,
                                        border = BorderStroke(1.dp, WebColors.Border),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.clickable {
                                            pickingForPlanner = false
                                            activeBottomTab = 1
                                        }
                                    ) {
                                        Text(
                                            text = tr("Zpět", "Back"),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = WebColors.TextPrimary,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                        SearchCard(state = state, vm = vm)
                    } else {
                        TripPlannerSection(
                            state = state,
                            vm = vm,
                            nowMillis = nowMillis,
                            onPickNextLeg = { fromStop, depIso, country ->
                                vm.prefillForPlanner(fromStop, depIso, country)
                                pickingForPlanner = true
                                activeBottomTab = 0
                            },
                            onOpenFullMap = { plannerMapJourney = it }
                        )
                    }
                }

                if (activeBottomTab == 0 && autoDetectState.pendingCandidate != null) {
                    item {
                        AutoDetectCard()
                    }
                }

                if (activeBottomTab == 0 && state.errorMessage != null && !state.showResultsScreen) {
                    item {
                        ErrorBanner(state.errorMessage!!)
                    }
                }

                item {
                    val legalCtx = LocalContext.current
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("OpenTransit • ", fontSize = 12.sp, color = WebColors.TextTertiary)
                            Image(
                                painter = painterResource(id = R.drawable.openblue_logo),
                                contentDescription = "OpenBlue",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text("OpenBlue", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextSecondary)
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                tr("ZOOÚ", "Privacy"),
                                fontSize = 11.5.sp,
                                color = WebColors.TextTertiary,
                                modifier = Modifier.clickable {
                                    runCatching {
                                        legalCtx.startActivity(
                                            android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse("https://transit.open-blue.eu/privacy")
                                            )
                                        )
                                    }
                                }
                            )
                            Text("·", fontSize = 11.5.sp, color = WebColors.TextTertiary)
                            Text(
                                tr("Podmínky", "Terms"),
                                fontSize = 11.5.sp,
                                color = WebColors.TextTertiary,
                                modifier = Modifier.clickable {
                                    runCatching {
                                        legalCtx.startActivity(
                                            android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse("https://transit.open-blue.eu/terms")
                                            )
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
            }
            }

            plannerMapJourney?.let { mj ->
                JourneyMapDialog(
                    originName = mj.legs.firstOrNull()?.departureStop?.name ?: "",
                    targetName = mj.legs.lastOrNull()?.arrivalStop?.name ?: "",
                    journey = mj,
                    tripStopsCache = state.tripStopsCache,
                    overlays = state.mapOverlays,
                    showIredo = false,
                    showPid = false,
                    showIdsJmk = false,
                    showIdol = false,
                    showMetro = false,
                    onToggleIredo = {},
                    onTogglePid = {},
                    onToggleIdsJmk = {},
                    onToggleIdol = {},
                    onToggleMetro = {},
                    onDismiss = { plannerMapJourney = null }
                )
            }

        val currentResp = state.response

        val activePricingIdx = state.activePricingIndex
        val activePricingJourney = if (activePricingIdx != null) currentResp?.journeys?.getOrNull(activePricingIdx) else null
        if (activePricingIdx != null && activePricingJourney != null && currentResp != null) {
            PricingDialog(
                originName = currentResp.origin.name,
                targetName = currentResp.target.name,
                journey = activePricingJourney,
                ageProfile = state.ageProfile,
                selectedCdClass = state.selectedCdClasses[activePricingIdx] ?: "2",
                selectedRjClass = state.selectedRjClasses[activePricingIdx],
                onSelectCdClass = { vm.selectCdClass(activePricingIdx, it) },
                onSelectRjClass = { vm.selectRjClass(activePricingIdx, it) },
                onDismiss = vm::closePricing
            )
        }

        val activeMapIdx = state.activeMapIndex
        val activeMapJourney = if (activeMapIdx != null) currentResp?.journeys?.getOrNull(activeMapIdx) else null
        if (activeMapIdx != null && activeMapJourney != null && currentResp != null) {
            JourneyMapDialog(
                originName = currentResp.origin.name,
                targetName = currentResp.target.name,
                journey = activeMapJourney,
                tripStopsCache = state.tripStopsCache,
                overlays = state.mapOverlays,
                showIredo = state.showIredoZones,
                showPid = state.showPidZones,
                showIdsJmk = state.showIdsJmkZones,
                showIdol = state.showIdolZones,
                showMetro = state.showMetroLines,
                onToggleIredo = vm::toggleMapIredo,
                onTogglePid = vm::toggleMapPid,
                onToggleIdsJmk = vm::toggleMapIdsJmk,
                onToggleIdol = vm::toggleMapIdol,
                onToggleMetro = vm::toggleMapMetro,
                onDismiss = vm::closeMap
            )
        }
    }

        ApplePushScreen(visible = state.showResultsScreen) {
            ResultsScreen(
                state = state,
                vm = vm,
                nowMillis = nowMillis,
                handleBack = activeDetail == null && activeConnectionInfo == null && !state.showSettings && !state.showDepartureBoard,
                onBack = vm::closeResults,
                onAddedToPlan = if (pickingForPlanner) {
                    {
                        pickingForPlanner = false
                        vm.closeResults()
                        activeBottomTab = 1
                    }
                } else null
            )
        }

        ApplePushScreen(visible = state.showDepartureBoard) {
            DepartureBoardScreen(
                board = state.departureBoard,
                queryIso = state.departureIso,
                fallbackStopName = state.selectedFrom?.name ?: state.fromQuery,
                nowMillis = nowMillis,
                tripStopsCache = state.tripStopsCache,
                state = state,
                vm = vm,
                isLoading = state.isLoadingDepartures,
                errorMessage = state.departureBoardError,
                handleBack = activeDetail == null && activeConnectionInfo == null && !state.showSettings,
                onRefresh = vm::refreshDepartureBoard,
                onOpenTripDetail = vm::openTripDetail,
                onOpenConnectionInfo = vm::openConnectionInfo,
                onPreloadTripStops = vm::preloadTripStops,
                onBack = vm::closeDepartureBoard
            )
        }

        AppleModalScreen(visible = state.showSettings) {
            SettingsScreen(
                state = state,
                vm = vm,
                onBack = vm::closeSettings
            )
        }

        AppleModalScreen(visible = state.showOnboarding) {
            OnboardingScreen(
                state = state,
                vm = vm,
                onFinish = vm::completeOnboarding
            )
        }
        if (!state.showOnboarding && !legalAccepted) {
            LegalConsentDialog(
                onAccept = {
                    legalPrefs.edit().putInt("legal_accepted_version", 1).apply()
                    legalAccepted = true
                }
            )
        }

        ApplePushOverlay(targetState = activeDetail) { detail ->
            val tid = detail.leg.trip?.tripId ?: -1L
            TripDetailScreen(
                leg = detail.leg,
                baseDateStr = detail.baseDateStr,
                nowMillis = nowMillis,
                isLoadingStops = tid >= 0 && tid in state.loadingTrips,
                tripStops = if (tid >= 0) state.tripStopsCache[tid] else null,
                onBack = vm::closeTripDetail,
                onOpenConnectionInfo = vm::openConnectionInfo
            )
        }

        ApplePushOverlay(targetState = activeConnectionInfo) { connInfo ->
            ConnectionInfoScreen(
                trip = connInfo,
                onBack = vm::closeConnectionInfo
            )
        }

        val exitPickerCand = autoDetectState.exitPickerCandidate
        ApplePushOverlay(targetState = exitPickerCand) { cand ->
            AutoDetectExitPickerScreen(
                candidate = cand,
                onSelectExitStop = { stopPos ->
                    AutoDetectController.confirmCandidateWithExitStop(context, stopPos)
                },
                onBack = { AutoDetectController.closeExitStopPicker() }
            )
        }

        val changeExitOpen by TripTrackingController.changeExitPickerOpen.collectAsState()
        val currentTrackedForExit = trackedTrip
        if (changeExitOpen && currentTrackedForExit != null) {
            ChangeAlightingStopDialog(
                trip = currentTrackedForExit,
                status = trackedStatus,
                onDismiss = { TripTrackingController.closeChangeExitPicker() }
            )
        }
    }
}

@Composable
private fun AutoDetectExitPickerScreen(
    candidate: TripMatchCandidate,
    onSelectExitStop: (Int) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val boardPos = remember(candidate) {
        candidate.stops.indexOfFirst { it.index == candidate.boardingStopIndex }
            .let { if (it in 0 until candidate.stops.lastIndex) it else 0 }
    }
    val boardingStop = candidate.stops.getOrNull(boardPos)
    val upcomingStops = remember(candidate, boardPos) {
        candidate.stops.mapIndexedNotNull { idx, stop ->
            if (idx > boardPos) idx to stop else null
        }
    }

    val accentColor = remember(candidate.routeType, candidate.line, candidate.agencyName) {
        metroLineColor(candidate.routeType, candidate.line, candidate.agencyName) ?: WebColors.Accent
    }
    val vehicleIcon = remember(candidate.routeType) {
        when (candidate.routeType) {
            0, in 900..999 -> CoolIcons.Tram
            1, in 400..405 -> CoolIcons.Subway
            2, in 100..199 -> CoolIcons.Train
            else -> CoolIcons.Bus
        }
    }
    val lineLabel = remember(candidate) {
        AutoDetectController.formatCandidateLineLabel(candidate)
    }

    Scaffold(
        containerColor = WebColors.MainBg,
        topBar = {
            Surface(
                color = WebColors.Surface1,
                border = BorderStroke(1.dp, WebColors.Border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .size(36.dp)
                            .clickable(onClick = onBack)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(CoolIcons.ArrowLeft),
                                contentDescription = tr("Zpět", "Back"),
                                tint = WebColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tr("Kde budeš vystupovat?", "Where are you getting off?"),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = WebColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            tr("Vyber výstupní zastávku pro spuštění sledování", "Choose your exit stop to start live tracking"),
                            fontSize = 12.sp,
                            color = WebColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Detected trip summary card
            item {
                Surface(
                    color = WebColors.Surface1,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = accentColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(vehicleIcon),
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    lineLabel,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WebColors.TextPrimary
                                )
                                val delaySec = candidate.liveDelaySeconds
                                if (delaySec != null && delaySec >= 60) {
                                    Surface(
                                        color = Color(0x22EF4444),
                                        border = BorderStroke(1.dp, Color(0x66EF4444)),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            "+${delaySec / 60} min",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFFFCA5A5),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            if (candidate.headsign.isNotBlank()) {
                                Text(
                                    tr("směr ${candidate.headsign}", "towards ${candidate.headsign}"),
                                    fontSize = 12.5.sp,
                                    color = WebColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (boardingStop != null) {
                                Text(
                                    tr("Nástup: ${boardingStop.name} (${boardingStop.time})", "Board: ${boardingStop.name} (${boardingStop.time})"),
                                    fontSize = 11.5.sp,
                                    color = WebColors.TextTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Upcoming stops card
            item {
                Surface(
                    color = WebColors.Surface1,
                    border = BorderStroke(1.dp, WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Current boarding stop header row (non-clickable reference)
                        if (boardingStop != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    boardingStop.time,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = WebColors.TextTertiary,
                                    modifier = Modifier.width(46.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accentColor)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        boardingStop.name,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = WebColors.TextTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        tr("Aktuální nástup", "Current boarding stop"),
                                        fontSize = 11.sp,
                                        color = accentColor.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            HorizontalDivider(color = WebColors.Border)
                        }

                        upcomingStops.forEachIndexed { listIdx, (origIdx, stop) ->
                            val isLast = listIdx == upcomingStops.lastIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectExitStop(origIdx) }
                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    stop.time,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WebColors.TextPrimary,
                                    modifier = Modifier.width(46.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(if (isLast) 11.dp else 9.dp)
                                        .clip(CircleShape)
                                        .background(if (isLast) accentColor else WebColors.Surface1)
                                        .border(2.dp, accentColor, CircleShape)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            stop.name,
                                            fontSize = 14.5.sp,
                                            fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium,
                                            color = WebColors.TextPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (!stop.platformCode.isNullOrBlank()) {
                                            Surface(
                                                color = WebColors.Surface2,
                                                border = BorderStroke(1.dp, WebColors.Border),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text(
                                                    stop.platformCode,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = WebColors.TextSecondary,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (isLast) {
                                        Text(
                                            tr("Konečná zastávka", "Terminus"),
                                            fontSize = 11.sp,
                                            color = WebColors.TextTertiary
                                        )
                                    }
                                }
                                Icon(
                                    painter = painterResource(CoolIcons.ChevronRight),
                                    contentDescription = null,
                                    tint = WebColors.TextTertiary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (!isLast) {
                                HorizontalDivider(
                                    color = WebColors.Border.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(start = 72.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultsScreen(
    state: MainUiState,
    vm: MainScreenViewModel,
    nowMillis: Long,
    handleBack: Boolean,
    onBack: () -> Unit,
    onAddedToPlan: (() -> Unit)? = null
) {
    BackHandler(enabled = handleBack, onBack = onBack)

    val resultsListState = rememberLazyListState()
    val resp = state.response
    val titleFrom = resp?.origin?.name ?: state.selectedFrom?.name ?: state.fromQuery
    val titleTo = resp?.target?.name ?: state.selectedTo?.name ?: state.toQuery
    val isPinned = state.selectedFrom != null && state.selectedTo != null &&
        state.favoriteRoutes.any { it.fromIndex == state.selectedFrom.index && it.toIndex == state.selectedTo.index }

    Scaffold(
        containerColor = WebColors.MainBg,
        topBar = {
            Surface(color = WebColors.Surface1, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            color = WebColors.Surface2,
                            border = BorderStroke(1.dp, WebColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable(onClick = onBack)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.ArrowLeft),
                                contentDescription = tr("Zpět na vyhledávání", "Back to search"),
                                tint = WebColors.TextPrimary,
                                modifier = Modifier.padding(8.dp).size(20.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$titleFrom → $titleTo",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = WebColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(if (state.mode == "arrive") tr("Příjezd ", "Arrival ") else tr("Odjezd ", "Departure "))
                                    append(formatDisplayDateTime(state.departureIso))
                                    if (resp != null && !state.isLoading) append(" • ${resp.queryMs} ms")
                                },
                                fontSize = 11.5.sp,
                                color = WebColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (state.selectedFrom != null && state.selectedTo != null) {
                            Surface(
                                color = if (isPinned) Color(0x20FACC15) else WebColors.Surface2,
                                border = BorderStroke(1.dp, if (isPinned) Color(0x88FACC15) else WebColors.Border),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.clickable { vm.toggleFavoriteCurrentRoute() }
                            ) {
                                Icon(
                                    painter = painterResource(if (isPinned) CoolIcons.StarFilled else CoolIcons.Star),
                                    contentDescription = if (isPinned) tr("Odebrat z oblíbených", "Remove from favorites") else tr("Připnout trasu", "Pin route"),
                                    tint = if (isPinned) Color(0xFFFACC15) else WebColors.TextSecondary,
                                    modifier = Modifier.padding(8.dp).size(20.dp)
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = WebColors.Border)
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            state = resultsListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            if (state.errorMessage != null) {
                item {
                    ErrorBanner(state.errorMessage)
                }
            }

            if (state.isLoading) {
                items(3) {
                    SkeletonJourneyCard()
                }
            }

            if (resp != null && !state.isLoading) {
                item {
                    PagerButton(
                        text = tr("Dřívější spoje", "Earlier connections"),
                        icon = CoolIcons.ChevronUp,
                        loading = state.isLoadingEarlier,
                        onClick = vm::loadEarlier
                    )
                }

                itemsIndexed(resp.journeys) { idx, journey ->
                    Box(
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(260),
                            placementSpec = AppleMotion.PushSlideSpec
                        )
                    ) {
                        JourneyCard(
                            journey = journey,
                            baseDateStr = resp.baseDateStr,
                            nowMillis = nowMillis,
                            tripStopsCache = state.tripStopsCache,
                            onOpenTripDetail = vm::openTripDetail,
                            onOpenConnectionInfo = vm::openConnectionInfo,
                            onPreloadTripStops = vm::preloadTripStops,
                            onOpenMap = { vm.openMap(idx) },
                            onOpenPricing = { vm.openPricing(idx) },
                            onAddedToPlan = onAddedToPlan
                        )
                    }
                }

                item {
                    PagerButton(
                        text = tr("Pozdější spoje", "Later connections"),
                        icon = CoolIcons.ChevronDown,
                        loading = state.isLoadingLater,
                        onClick = vm::loadLater
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun WebNavbar(
    statusText: String,
    isOffline: Boolean,
    autoDetectActive: Boolean,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(WebColors.MainBg)
            .statusBarsPadding()
    ) {
        // Signature OpenBlue 3dp split brand bar (72% cobalt blue | 28% orange)
        Row(modifier = Modifier.fillMaxWidth().height(3.dp)) {
            Box(Modifier.weight(0.72f).fillMaxSize().background(WebColors.Accent))
            Box(Modifier.weight(0.28f).fillMaxSize().background(WebColors.Orange))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_app_logo),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        "OpenTransit",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = WebColors.TextPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "by",
                            fontSize = 10.sp,
                            color = WebColors.TextTertiary
                        )
                        Image(
                            painter = painterResource(id = R.drawable.openblue_logo),
                            contentDescription = "OpenBlue",
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            "OpenBlue",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextSecondary
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isOffline) {
                    Surface(
                        color = WebColors.Orange,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            tr("Offline", "Offline"),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = WebColors.OrangeInk,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                var showLastTripHomeDialog by remember { mutableStateOf(false) }
                var showTopWrappedDialog by remember { mutableStateOf(false) }
                val topCtx = LocalContext.current

                Surface(
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .size(36.dp)
                        .applePressable(pressedScale = 0.88f) { showTopWrappedDialog = true }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(CoolIcons.Gauge),
                            contentDescription = tr("Statistiky cest", "Travel stats"),
                            tint = WebColors.ObSky,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (showTopWrappedDialog) {
                    val topWrappedStats = remember { eu.openblue.transit.data.TravelStatsStore.computeStats(topCtx) }
                    TravelStatsDialog(
                        stats = topWrappedStats,
                        onDismiss = { showTopWrappedDialog = false }
                    )
                }

                Surface(
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .size(36.dp)
                        .applePressable(pressedScale = 0.88f) { showLastTripHomeDialog = true }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(CoolIcons.Moon),
                            contentDescription = tr("Poslední spoj domů", "Last trip home"),
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (showLastTripHomeDialog) {
                    LastTripHomeDialog(
                        countryCode = ActiveCountryState.code,
                        onDismiss = { showLastTripHomeDialog = false }
                    )
                }

                Surface(
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, if (autoDetectActive) WebColors.Accent.copy(alpha = 0.6f) else WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .size(36.dp)
                        .applePressable(pressedScale = 0.88f, onClick = onOpenSettings)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(CoolIcons.Settings),
                            contentDescription = tr("Nastavení", "Settings"),
                            tint = if (autoDetectActive) WebColors.Accent else WebColors.TextPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = WebColors.Border, thickness = 1.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchCard(state: MainUiState, vm: MainScreenViewModel) {
    val context = LocalContext.current
    var pendingGpsAction by remember { mutableStateOf<String?>(null) }

    fun fetchCurrentCoords(onResult: (Double, Double) -> Unit, onFail: () -> Unit) {
        val lm = context.getSystemService(LocationManager::class.java)
        if (lm == null) {
            onFail()
            return
        }
        try {
            @SuppressLint("MissingPermission")
            val lastGps = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            @SuppressLint("MissingPermission")
            val lastNet = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            val bestLast = listOfNotNull(lastGps, lastNet)
                .filter { System.currentTimeMillis() - it.time < 5 * 60_000L }
                .minByOrNull { it.accuracy }

            if (bestLast != null) {
                onResult(bestLast.latitude, bestLast.longitude)
                return
            }

            val provider = when {
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> null
            }
            if (provider == null) {
                val anyLast = lastGps ?: lastNet
                if (anyLast != null) onResult(anyLast.latitude, anyLast.longitude) else onFail()
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                @SuppressLint("MissingPermission")
                lm.getCurrentLocation(provider, CancellationSignal(), context.mainExecutor) { loc ->
                    if (loc != null) onResult(loc.latitude, loc.longitude)
                    else {
                        val fallback = lastGps ?: lastNet
                        if (fallback != null) onResult(fallback.latitude, fallback.longitude) else onFail()
                    }
                }
            } else {
                @SuppressLint("MissingPermission")
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(
                    provider,
                    object : LocationListener {
                        override fun onLocationChanged(loc: Location) {
                            onResult(loc.latitude, loc.longitude)
                        }
                    },
                    Looper.getMainLooper()
                )
            }
        } catch (_: Exception) {
            onFail()
        }
    }

    fun executeGpsAction(action: String) {
        if (action == "nearest") {
            vm.setFindingNearestStop(true)
            fetchCurrentCoords(
                onResult = { lat, lon -> vm.findNearestStop(lat, lon) },
                onFail = { vm.setFindingNearestStop(false) }
            )
        } else if (action == "departures") {
            fetchCurrentCoords(
                onResult = { lat, lon -> vm.openDepartureBoardForCoords(lat, lon) },
                onFail = { vm.openDepartureBoard(-1L) }
            )
        }
    }

    val gpsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val action = pendingGpsAction
        pendingGpsAction = null
        if (ok && action != null) {
            executeGpsAction(action)
        }
    }

    fun runWithLocationPermission(action: String) {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasFine || hasCoarse) {
            executeGpsAction(action)
        } else {
            pendingGpsAction = action
            gpsPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.BorderStrong),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = AppleMotion.SizeSpringSpec)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(WebColors.Accent))
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var activeTab by remember { mutableIntStateOf(0) } // 0 = Spojení, 1 = Odjezdy
            var showDateTimeDialog by remember { mutableStateOf(false) }
            val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

            if (showDateTimeDialog) {
                OpenTransitDateTimeDialog(
                    currentIso = state.departureIso,
                    is24Hour = is24Hour,
                    showModeToggle = activeTab == 0,
                    mode = state.mode,
                    onModeChange = vm::setMode,
                    onConfirm = { iso ->
                        vm.setDepartureIso(iso)
                        showDateTimeDialog = false
                    },
                    onDismiss = { showDateTimeDialog = false }
                )
            }

            // Top segmented tabs: Spojení | Odjezdy | Spoj (Apple iOS sliding spring pill)
            Surface(
                color = WebColors.Surface2,
                border = BorderStroke(1.dp, WebColors.BorderStrong),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(3.dp)
                ) {
                    val segmentWidth = maxWidth / 3f
                    val pillOffset by animateDpAsState(
                        targetValue = segmentWidth * activeTab,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
                        label = "searchSegmentPillOffset"
                    )
                    Box(
                        modifier = Modifier
                            .offset(x = pillOffset)
                            .width(segmentWidth)
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(WebColors.Accent)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        listOf(
                            Triple(0, tr("Spojení", "Routes"), CoolIcons.Search),
                            Triple(1, tr("Odjezdy", "Departures"), CoolIcons.CalendarClock),
                            Triple(2, tr("Spoj", "Trips"), CoolIcons.Train)
                        ).forEach { (tabIdx, tabLabel, tabIcon) ->
                            val selected = activeTab == tabIdx
                            val tabTint by animateColorAsState(
                                targetValue = if (selected) Color.White else WebColors.TextSecondary,
                                animationSpec = tween(200),
                                label = "searchSegmentTint"
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .applePressable(pressedScale = 0.95f) { activeTab = tabIdx }
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Icon(
                                        painter = painterResource(tabIcon),
                                        contentDescription = null,
                                        tint = tabTint,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = tabLabel,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = tabTint
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(
                        initialOffsetX = { w -> dir * (w / 7) },
                        animationSpec = AppleMotion.PushSlideSpec
                    ) + fadeIn(animationSpec = tween(200)))
                        .togetherWith(
                            slideOutHorizontally(
                                targetOffsetX = { w -> -dir * (w / 9) },
                                animationSpec = AppleMotion.PushSlideSpec
                            ) + fadeOut(animationSpec = tween(140))
                        )
                },
                label = "searchModeBodyTransition"
            ) { currentSearchTab ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (currentSearchTab == 1) {
                // Simplified Odjezdy tab: just Zastávka + Čas
                Surface(
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            UnifiedStopInputRow(
                                placeholder = tr("Zastávka", "Stop"),
                                leadingIcon = CoolIcons.MapPin,
                                query = state.fromQuery,
                                onQueryChange = vm::onFromQueryChange,
                                trailingAction = {
                                    if (state.isFindingNearestStop) {
                                        CircularProgressIndicator(
                                            color = WebColors.Accent,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else {
                                        Icon(
                                            painter = painterResource(CoolIcons.Locate),
                                            contentDescription = tr("Nejbližší zastávka podle GPS", "Nearest stop by GPS"),
                                            tint = WebColors.Accent,
                                            modifier = Modifier
                                                .size(19.dp)
                                                .clickable { runWithLocationPermission("nearest") }
                                        )
                                    }
                                }
                            )
                            if (state.fromSuggestions.isNotEmpty()) {
                                FloatingStopSuggestionsPopup(
                                    suggestions = state.fromSuggestions,
                                    onSelect = vm::selectFrom
                                )
                            }
                        }

                        HorizontalDivider(color = WebColors.Border)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clickable { showDateTimeDialog = true }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.Clock),
                                contentDescription = null,
                                tint = WebColors.TextTertiary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = formatDisplayDateTime(state.departureIso, is24Hour),
                                fontSize = 14.sp,
                                color = WebColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                color = WebColors.Surface3,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.clickable(onClick = vm::setNow)
                            ) {
                                Text(
                                    text = tr("Nyní", "Now"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WebColors.Accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        val selFrom = state.selectedFrom
                        if (selFrom != null) {
                            vm.openDepartureBoard(selFrom.index, state.departureIso)
                        } else {
                            runWithLocationPermission("departures")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WebColors.Accent,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    Icon(
                        painter = painterResource(CoolIcons.CalendarClock),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Zobrazit odjezdy", "Show departures"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            } else if (currentSearchTab == 2) {
                TripSearchTabContent(
                    dateIso = state.departureIso,
                    onOpenDateTimeDialog = { showDateTimeDialog = true },
                    onOpenTrip = { leg -> vm.openTripDetail(leg) }
                )
            } else {
            // Unified single-card From / To / Time input (matching reference design)
            Surface(
                color = WebColors.Surface2,
                border = BorderStroke(1.dp, WebColors.Border),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Row 1: From
                            Box(modifier = Modifier.fillMaxWidth()) {
                                UnifiedStopInputRow(
                                    placeholder = tr("Odkud", "From"),
                                    leadingIcon = CoolIcons.CircleDot,
                                    query = state.fromQuery,
                                    onQueryChange = vm::onFromQueryChange,
                                    trailingAction = {
                                        if (state.isFindingNearestStop) {
                                            CircularProgressIndicator(
                                                color = WebColors.Accent,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        } else {
                                            Icon(
                                                painter = painterResource(CoolIcons.Locate),
                                                contentDescription = tr("Nejbližší zastávka podle GPS", "Nearest stop by GPS"),
                                                tint = WebColors.Accent,
                                                modifier = Modifier
                                                    .size(19.dp)
                                                    .clickable { runWithLocationPermission("nearest") }
                                            )
                                        }
                                    }
                                )
                                if (state.fromSuggestions.isNotEmpty()) {
                                    FloatingStopSuggestionsPopup(
                                        suggestions = state.fromSuggestions,
                                        onSelect = vm::selectFrom
                                    )
                                }
                            }

                            HorizontalDivider(
                                color = WebColors.Border,
                                modifier = Modifier.padding(
                                    start = 46.dp,
                                    end = if (state.viaSlots.isEmpty()) 44.dp else 14.dp
                                )
                            )

                            // Intermediate (Via) stop rows placed directly between Odkud and Kam, preserving order
                            state.viaSlots.forEachIndexed { idx, slot ->
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    UnifiedStopInputRow(
                                        placeholder = if (state.viaSlots.size > 1) tr("Přes zastávku ${idx + 1}", "Via stop ${idx + 1}") else tr("Přes zastávku", "Via stop"),
                                        leadingIcon = CoolIcons.MapPinPlus,
                                        query = slot.query,
                                        onQueryChange = { q -> vm.onViaSlotQueryChange(slot.id, q) },
                                        trailingAction = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                if (state.viaSlots.size < 5) {
                                                    Icon(
                                                        painter = painterResource(CoolIcons.Plus),
                                                        contentDescription = tr("Přidat další průjezdní zastávku", "Add another via stop"),
                                                        tint = WebColors.Accent,
                                                        modifier = Modifier
                                                            .size(20.dp)
                                                            .clickable { vm.addViaSlot(afterSlotId = slot.id) }
                                                    )
                                                }
                                                Icon(
                                                    painter = painterResource(CoolIcons.Close),
                                                    contentDescription = tr("Odebrat průjezdní zastávku", "Remove via stop"),
                                                    tint = WebColors.TextTertiary,
                                                    modifier = Modifier
                                                        .size(18.dp)
                                                        .clickable { vm.removeViaSlot(slot.id) }
                                                )
                                            }
                                        }
                                    )
                                    if (slot.suggestions.isNotEmpty()) {
                                        FloatingStopSuggestionsPopup(
                                            suggestions = slot.suggestions,
                                            onSelect = { stop -> vm.selectViaSlot(slot.id, stop) }
                                        )
                                    }
                                }

                                HorizontalDivider(
                                    color = WebColors.Border,
                                    modifier = Modifier.padding(start = 46.dp, end = 14.dp)
                                )
                            }

                            // Last row: To (pin icon)
                            Box(modifier = Modifier.fillMaxWidth()) {
                                UnifiedStopInputRow(
                                    placeholder = tr("Kam", "To"),
                                    leadingIcon = CoolIcons.MapPin,
                                    query = state.toQuery,
                                    onQueryChange = vm::onToQueryChange,
                                    trailingEndPadding = if (state.viaSlots.isEmpty()) 34.dp else 0.dp
                                )
                                if (state.toSuggestions.isNotEmpty()) {
                                    FloatingStopSuggestionsPopup(
                                        suggestions = state.toSuggestions,
                                        onSelect = vm::selectTo
                                    )
                                }
                            }
                        }

                        // Floating blue Swap icon in the left seam (spring 180° flip on tap)
                        var swapSpinCount by remember { mutableIntStateOf(0) }
                        val swapRotation by animateFloatAsState(
                            targetValue = swapSpinCount * 180f,
                            animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
                            label = "swapStopsSpin"
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 7.dp, top = 34.dp)
                                .size(28.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .applePressable(pressedScale = 0.86f) {
                                    swapSpinCount += 1
                                    vm.swapStops()
                                }
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.ArrowDownUp),
                                contentDescription = tr("Prohodit zastávky", "Swap stops"),
                                tint = WebColors.Accent,
                                modifier = Modifier
                                    .size(20.dp)
                                    .rotate(swapRotation)
                            )
                        }

                        // Floating blue + icon on the right seam when no intermediate stops exist yet
                        if (state.viaSlots.isEmpty()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(end = 9.dp, top = 34.dp)
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .applePressable(pressedScale = 0.86f) { vm.addViaSlot() }
                            ) {
                                Icon(
                                    painter = painterResource(CoolIcons.Plus),
                                    contentDescription = tr("Přidat průjezdní zastávku", "Add via stop"),
                                    tint = WebColors.Accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = WebColors.Border)

                    // Row 3: Compact Time row (🕒 Odjezd • 11. 12. 22:54   [Nyní])
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clickable { showDateTimeDialog = true }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.Clock),
                            contentDescription = null,
                            tint = WebColors.TextTertiary,
                            modifier = Modifier.size(20.dp)
                        )
                        Surface(
                            color = WebColors.Surface3,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable {
                                vm.setMode(if (state.mode == "arrive") "depart" else "arrive")
                            }
                        ) {
                            Text(
                                text = if (state.mode == "arrive") tr("Příjezd", "Arrival") else tr("Odjezd", "Departure"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = formatDisplayDateTime(state.departureIso, is24Hour),
                            fontSize = 14.sp,
                            color = WebColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            color = WebColors.Surface3,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable(onClick = vm::setNow)
                        ) {
                            Text(
                                text = tr("Nyní", "Now"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.Accent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Primary actions: clean expansion arrow + "Filtrování" label + Search button
            val hasAdvancedActive = state.hasCustomFilters || state.selectedVias.isNotEmpty() || state.ageProfile != AgeProfile.ADULT
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val filterTint = if (state.showFilters || hasAdvancedActive) WebColors.Accent else WebColors.TextSecondary
                val filterChevronRot by animateFloatAsState(
                    targetValue = if (state.showFilters) 180f else 0f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 440f),
                    label = "filterChevronRot"
                )
                Row(
                    modifier = Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .applePressable(pressedScale = 0.94f, onClick = vm::toggleFilters)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        painter = painterResource(CoolIcons.ChevronDown),
                        contentDescription = tr("Filtrování", "Filters"),
                        tint = filterTint,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(filterChevronRot)
                    )
                    Text(
                        tr("Filtrování", "Filters"),
                        fontSize = 13.5.sp,
                        fontWeight = if (state.showFilters || hasAdvancedActive) FontWeight.SemiBold else FontWeight.Medium,
                        color = filterTint
                    )
                }

                Button(
                    onClick = vm::search,
                    enabled = !state.isLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WebColors.Accent,
                        contentColor = Color.White,
                        disabledContainerColor = WebColors.Accent.copy(alpha = 0.6f),
                        disabledContentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 26.dp),
                    modifier = Modifier.height(42.dp)
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            painter = painterResource(CoolIcons.Search),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Vyhledat", "Search"), fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                }
            }

            // Expandable advanced options (Age + Filters)
            AnimatedVisibility(
                visible = state.showFilters,
                enter = expandVertically(animationSpec = AppleMotion.SizeSpringSpec) + fadeIn(animationSpec = tween(200)),
                exit = shrinkVertically(animationSpec = AppleMotion.SizeSpringSpec) + fadeOut(animationSpec = tween(150))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HorizontalDivider(color = WebColors.Border)

                    WebSelectField(
                        label = tr("VĚK CESTUJÍCÍHO", "PASSENGER AGE"),
                        selectedLabel = state.ageProfile.localizedLabel(LocalIsEnglish.current),
                        options = AgeProfile.entries.map { it to it.localizedLabel(LocalIsEnglish.current) },
                        onSelect = vm::setAgeProfile,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Transport modes filter
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            tr("DOPRAVNÍ PROSTŘEDKY", "TRANSPORT MODES"),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = WebColors.TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val modeChips = listOf(
                                Triple("train", tr("Vlak", "Train"), CoolIcons.Train),
                                Triple("bus", tr("Bus", "Bus"), CoolIcons.Bus),
                                Triple("tram", tr("Tram", "Tram"), CoolIcons.Tram),
                                Triple("metro", tr("Metro", "Metro"), CoolIcons.Subway)
                            )
                            modeChips.forEach { (key, label, icon) ->
                                val active = key in state.allowedModes
                                Surface(
                                    color = if (active) WebColors.Accent else WebColors.Surface2,
                                    border = BorderStroke(1.dp, if (active) WebColors.Accent else WebColors.Border),
                                    shape = RoundedCornerShape(9.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clickable { vm.toggleTransportMode(key) }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(icon),
                                            contentDescription = null,
                                            tint = if (active) Color.White else WebColors.TextSecondary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            label,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            color = if (active) Color.White else WebColors.TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WebSelectField(
                            label = tr("MAX. PŘESTUPŮ", "MAX TRANSFERS"),
                            selectedLabel = when (state.maxTransfers) {
                                0 -> tr("Jen přímé", "Direct only")
                                1 -> tr("Max. 1 přestup", "Max 1")
                                2 -> tr("Max. 2 přestupy", "Max 2")
                                3 -> tr("Max. 3 přestupy", "Max 3")
                                else -> tr("Bez omezení", "Any")
                            },
                            options = listOf(
                                -1 to tr("Bez omezení", "Any"),
                                0 to tr("Jen přímé", "Direct only"),
                                1 to tr("Max. 1 přestup", "Max 1"),
                                2 to tr("Max. 2 přestupy", "Max 2"),
                                3 to tr("Max. 3 přestupy", "Max 3")
                            ),
                            onSelect = vm::setMaxTransfers,
                            modifier = Modifier.weight(1f)
                        )
                        WebSelectField(
                            label = tr("RYCHLOST CHŮZE", "WALK SPEED"),
                            selectedLabel = when {
                                state.walkSpeed > 1.1 -> tr("Pomalá", "Slow")
                                state.walkSpeed < 0.9 -> tr("Rychlá", "Fast")
                                else -> tr("Normální", "Normal")
                            },
                            options = listOf(
                                1.35 to tr("Pomalá", "Slow"),
                                1.0 to tr("Normální", "Normal"),
                                0.75 to tr("Rychlá", "Fast")
                            ),
                            onSelect = vm::setWalkSpeed,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WebSelectField(
                            label = tr("POČET SPOJŮ", "RESULTS"),
                            selectedLabel = when (state.count) {
                                1 -> tr("1 spoj", "1 route")
                                5 -> tr("5 spojů", "5 routes")
                                else -> tr("3 spoje", "3 routes")
                            },
                            options = listOf(1 to tr("1 spoj", "1 route"), 3 to tr("3 spoje", "3 routes"), 5 to tr("5 spojů", "5 routes")),
                            onSelect = vm::setCount,
                            modifier = Modifier.weight(1f)
                        )
                        WebSelectField(
                            label = tr("MAX. CHŮZE", "MAX WALK"),
                            selectedLabel = "${state.maxWalk} min",
                            options = listOf(5 to "5 min", 10 to "10 min", 15 to "15 min", 25 to "25 min"),
                            onSelect = vm::setMaxWalk,
                            modifier = Modifier.weight(1f)
                        )
                        WebSelectField(
                            label = tr("MIN. PŘESTUP", "MIN TRANSFER"),
                            selectedLabel = "${state.minTransfer} min",
                            options = listOf(0 to "0 min", 2 to "2 min", 5 to "5 min", 10 to "10 min"),
                            onSelect = vm::setMinTransfer,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Extra toggles: Wheelchair, Shared bikes, Catchable by running
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val toggleChips = listOf(
                            Triple(CoolIcons.Wheelchair, tr("Bezbariérové", "Wheelchair"), state.wheelchair to { vm.setWheelchair(!state.wheelchair) }),
                            Triple(CoolIcons.Bike, tr("Kola", "Bikes"), state.includeBikes to { vm.setIncludeBikes(!state.includeBikes) }),
                            Triple(CoolIcons.Running, tr("Doběhnutím", "Running"), state.includeRunning to { vm.setIncludeRunning(!state.includeRunning) })
                        )
                        toggleChips.forEach { (icon, label, pair) ->
                            val (checked, onToggle) = pair
                            val chipBg by animateColorAsState(
                                targetValue = if (checked) WebColors.AccentBg else WebColors.Surface2,
                                animationSpec = tween(180),
                                label = "filterChipBg"
                            )
                            val chipBorder by animateColorAsState(
                                targetValue = if (checked) WebColors.Accent else WebColors.Border,
                                animationSpec = tween(180),
                                label = "filterChipBorder"
                            )
                            Surface(
                                color = chipBg,
                                border = BorderStroke(1.dp, chipBorder),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .applePressable(pressedScale = 0.94f, onClick = onToggle)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(icon),
                                        contentDescription = null,
                                        tint = if (checked) WebColors.Accent else WebColors.TextSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        label,
                                        fontSize = 11.sp,
                                        fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                                        color = if (checked) WebColors.TextPrimary else WebColors.TextSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    if (state.hasCustomFilters) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.End)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { vm.resetFilters() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.Close),
                                contentDescription = null,
                                tint = WebColors.TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                tr("Obnovit výchozí filtry", "Reset filters"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextSecondary
                            )
                        }
                    }
                }
            }
            }
            }
            }

            // Rychlé zkratky (Domů / Práce / Připnout trasu)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, if (state.homeStop != null) WebColors.Accent.copy(alpha = 0.45f) else WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.clickable { vm.onHomeShortcutClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(painter = painterResource(CoolIcons.House), contentDescription = null, tint = WebColors.Accent, modifier = Modifier.size(15.dp))
                        Text(
                            state.homeStop?.let { tr("Domů (${it.name})", "Home (${it.name})") } ?: tr("Nastavit Domů", "Set Home"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.homeStop != null) {
                            Icon(painter = painterResource(CoolIcons.Close),
                                contentDescription = tr("Smazat Domů", "Clear Home"),
                                tint = WebColors.TextTertiary,
                                modifier = Modifier.size(14.dp).clickable { vm.clearHomeStop() }
                            )
                        }
                    }
                }

                Surface(
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, if (state.workStop != null) WebColors.Accent.copy(alpha = 0.45f) else WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.clickable { vm.onWorkShortcutClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(painter = painterResource(CoolIcons.Briefcase), contentDescription = null, tint = WebColors.Accent, modifier = Modifier.size(15.dp))
                        Text(
                            state.workStop?.let { tr("Práce (${it.name})", "Work (${it.name})") } ?: tr("Nastavit Práce", "Set Work"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.workStop != null) {
                            Icon(painter = painterResource(CoolIcons.Close),
                                contentDescription = tr("Smazat Práce", "Clear Work"),
                                tint = WebColors.TextTertiary,
                                modifier = Modifier.size(14.dp).clickable { vm.clearWorkStop() }
                            )
                        }
                    }
                }

                if (state.selectedFrom != null && state.selectedTo != null) {
                    val isPinned = state.favoriteRoutes.any {
                        it.fromIndex == state.selectedFrom.index && it.toIndex == state.selectedTo.index
                    }
                    Surface(
                        color = if (isPinned) Color(0x20FACC15) else WebColors.Surface2,
                        border = BorderStroke(1.dp, if (isPinned) Color(0x88FACC15) else WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable { vm.toggleFavoriteCurrentRoute() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                painter = painterResource(if (isPinned) CoolIcons.StarFilled else CoolIcons.Star),
                                contentDescription = null,
                                tint = if (isPinned) Color(0xFFFACC15) else WebColors.TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                if (isPinned) tr("V oblíbených", "Pinned") else tr("Připnout", "Pin"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isPinned) Color(0xFFFDE047) else WebColors.TextPrimary
                            )
                        }
                    }
                }
            }

            if (state.favoriteRoutes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = WebColors.Border)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tr("★ Oblíbené:", "★ Favorites:"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFACC15)
                        )
                        state.favoriteRoutes.forEach { fav ->
                            Surface(
                                color = WebColors.Surface2,
                                border = BorderStroke(1.dp, Color(0x44FACC15)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.clickable { vm.applyRecentRoute(fav) }
                            ) {
                                Text(
                                    "${fav.fromName} → ${fav.toName}",
                                    fontSize = 12.sp,
                                    color = WebColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Nedávné trasy (matching .recent-wrap)
            if (state.recentRoutes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = WebColors.Border)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tr("Nedávné:", "Recent:"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextTertiary
                        )
                        state.recentRoutes.forEach { rec ->
                            Surface(
                                color = WebColors.Surface2,
                                border = BorderStroke(1.dp, WebColors.Border),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.clickable { vm.applyRecentRoute(rec) }
                            ) {
                                Text(
                                    "${rec.fromName} → ${rec.toName}",
                                    fontSize = 12.sp,
                                    color = WebColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun LegacyAppUninstallBanner() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val legacyPkg = "com.example.opentransit"

    fun checkInstalled(): Boolean {
        return try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(legacyPkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    var legacyInstalled by remember { mutableStateOf(checkInstalled()) }
    var dismissed by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                legacyInstalled = checkInstalled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!legacyInstalled || dismissed) return

    Surface(
        color = Color(0x22F59E0B),
        border = BorderStroke(1.dp, Color(0x88F59E0B)),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(CoolIcons.CircleInfo),
                    contentDescription = null,
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("Stará verze OpenTransit je stále nainstalovaná", "Old OpenTransit version is still installed"),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = WebColors.TextPrimary
                    )
                    Text(
                        tr("OpenTransit v2.0.0 používá nový balíček. Původní aplikaci můžete bezpečně odinstalovat, ať nemáte dvě ikony.", "OpenTransit v2.0.0 uses a new package ID. You can safely uninstall the old app to avoid duplicate icons."),
                        fontSize = 11.5.sp,
                        color = WebColors.TextSecondary
                    )
                }
                Icon(
                    painter = painterResource(CoolIcons.Close),
                    contentDescription = tr("Zavřít", "Close"),
                    tint = WebColors.TextTertiary,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { dismissed = true }
                )
            }

            Button(
                onClick = {
                    try {
                        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$legacyPkg")).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        try {
                            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$legacyPkg")).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(fallback)
                        } catch (_: Exception) { }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFF59E0B),
                    contentColor = Color(0xFF111827)
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.fillMaxWidth().height(38.dp)
            ) {
                Text(
                    tr("Odinstalovat starou verzi", "Uninstall old version"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun UpdateAvailableBanner(state: MainUiState, vm: MainScreenViewModel) {
    val update = state.availableUpdate ?: return
    val context = LocalContext.current
    val sizeMb = if (update.apkSizeBytes > 0) String.format(Locale.US, "%.1f MB", update.apkSizeBytes / (1024.0 * 1024.0)) else ""

    Surface(
        color = Color(0x220099FF),
        border = BorderStroke(1.dp, Color(0x880099FF)),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(CoolIcons.Download),
                    contentDescription = null,
                    tint = WebColors.Accent,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("Nová verze OpenTransit v${update.versionName}${if (sizeMb.isNotBlank()) " ($sizeMb)" else ""}", "New version OpenTransit v${update.versionName}${if (sizeMb.isNotBlank()) " ($sizeMb)" else ""}"),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = WebColors.TextPrimary
                    )
                    if (update.releaseNotes.isNotBlank()) {
                        Text(
                            update.releaseNotes,
                            fontSize = 11.5.sp,
                            color = WebColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!state.isDownloadingUpdate) {
                    Icon(
                        painter = painterResource(CoolIcons.Close),
                        contentDescription = tr("Zavřít", "Close"),
                        tint = WebColors.TextTertiary,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = vm::dismissUpdate)
                    )
                }
            }

            if (state.updateError != null) {
                Text(
                    state.updateError,
                    fontSize = 11.5.sp,
                    color = WebColors.DangerText
                )
            }

            Button(
                onClick = { vm.downloadAndInstallUpdate(context) },
                enabled = !state.isDownloadingUpdate,
                colors = ButtonDefaults.buttonColors(
                    containerColor = WebColors.Accent,
                    contentColor = Color.White,
                    disabledContainerColor = WebColors.Accent.copy(alpha = 0.6f),
                    disabledContentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.fillMaxWidth().height(38.dp)
            ) {
                if (state.isDownloadingUpdate) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Stahuji aktualizaci… ${state.updateProgress} %", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    Text(tr("Stáhnout a nainstalovat", "Download & install"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ActiveTrackedTripBanner(vm: MainScreenViewModel) {
    val context = LocalContext.current
    val activeTrip by TripTrackingController.activeTrip.collectAsState()
    val status by TripTrackingController.status.collectAsState()
    val payload = activeTrip ?: return

    val stops = payload.rideStops
    val nextStopName = when {
        status.activeGeofenceStopIdx in stops.indices -> tr("Na zastávce: ${stops[status.activeGeofenceStopIdx].name}", "At stop: ${stops[status.activeGeofenceStopIdx].name}")
        status.isBoarded -> {
            val idx = (status.lastReachedStopIdx + 1).coerceIn(0, stops.lastIndex)
            tr("Další: ${stops[idx].name} (${stops[idx].timeText})", "Next: ${stops[idx].name} (${stops[idx].timeText})")
        }
        else -> tr("Nástup: ${payload.boardingStop.name} (${payload.boardingStop.timeText})", "Board: ${payload.boardingStop.name} (${payload.boardingStop.timeText})")
    }

    Surface(
        color = Color(0x2222C55E),
        border = BorderStroke(1.dp, Color(0x8822C55E)),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clickable {
                val leg = LegItem(
                    isTransfer = false,
                    departureTime = payload.boardingStop.timeText,
                    arrivalTime = payload.alightingStop.timeText,
                    durationMinutes = (((payload.alightingStop.epochMs - payload.boardingStop.epochMs) / 60_000L).toInt()).coerceAtLeast(1),
                    departureStop = StopItem(
                        index = payload.boardingStop.stopIndex,
                        name = payload.boardingStop.name,
                        latitude = payload.boardingStop.lat,
                        longitude = payload.boardingStop.lon,
                        platformCode = payload.boardingStop.platformCode
                    ),
                    arrivalStop = StopItem(
                        index = payload.alightingStop.stopIndex,
                        name = payload.alightingStop.name,
                        latitude = payload.alightingStop.lat,
                        longitude = payload.alightingStop.lon,
                        platformCode = payload.alightingStop.platformCode
                    ),
                    trip = TripInfo(
                        tripId = payload.tripId,
                        shortName = "",
                        routeShortName = payload.lineLabel.substringAfter(" ", payload.lineLabel),
                        routeType = 3,
                        agencyName = payload.agencyName,
                        wheelchairAccessible = false,
                        headsign = payload.headsign,
                        routeId = "",
                        liveDelaySeconds = status.delaySeconds
                    )
                )
                vm.openTripDetail(leg)
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(WebColors.Success)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        tr("Živě sledováno • ${payload.lineLabel}", "Live tracking • ${payload.lineLabel}"),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = WebColors.TextPrimary,
                        maxLines = 1
                    )
                    if (status.delaySeconds != null) {
                        LiveDelayPill(delaySeconds = status.delaySeconds!!)
                    }
                }
                Text(
                    nextStopName,
                    fontSize = 12.sp,
                    color = WebColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = WebColors.Surface2,
                border = BorderStroke(1.dp, WebColors.Border),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.clickable { TripTrackingController.stopTracking(context) }
            ) {
                Text(
                    tr("Ukončit", "Stop"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = WebColors.DangerText,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun AutoDetectCard() {
    val context = LocalContext.current
    val detectState by AutoDetectController.state.collectAsState()
    var bgLaunchTimeMs by remember { mutableLongStateOf(0L) }

    val bgLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted && System.currentTimeMillis() - bgLaunchTimeMs < 400L) {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
            context.startActivity(intent)
        }
    }

    fun startServiceAndRequestBg() {
        AutoDetectController.start(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val hasBg = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (hasFine && !hasBg) {
                bgLaunchTimeMs = System.currentTimeMillis()
                bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        }
    }

    val fgPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val locOk = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locOk) {
            startServiceAndRequestBg()
        }
    }

    fun onToggleAutoDetect(enable: Boolean) {
        if (!enable) {
            AutoDetectController.stop(context)
            return
        }
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed += Manifest.permission.ACCESS_FINE_LOCATION
            needed += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isNotEmpty()) {
            fgPermLauncher.launch(needed.toTypedArray())
        } else {
            startServiceAndRequestBg()
        }
    }

    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, if (detectState.isRunning) WebColors.Accent.copy(alpha = 0.5f) else WebColors.Border),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(CoolIcons.RadioTower),
                    contentDescription = null,
                    tint = if (detectState.isRunning) WebColors.Accent else WebColors.TextTertiary,
                    modifier = Modifier.size(21.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("Auto-detekce jízdy", "Auto-detect rides"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WebColors.TextPrimary
                    )
                    Text(
                        detectState.statusText,
                        fontSize = 11.5.sp,
                        color = if (detectState.isRunning) WebColors.Accent else WebColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = detectState.isRunning,
                    onCheckedChange = ::onToggleAutoDetect,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = WebColors.Accent,
                        uncheckedThumbColor = WebColors.TextSecondary,
                        uncheckedTrackColor = WebColors.Surface2,
                        uncheckedBorderColor = WebColors.Border
                    )
                )
            }

            val cand = detectState.pendingCandidate
            if (cand != null) {
                HorizontalDivider(color = WebColors.Border)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr("Jedeš linkou ${cand.line}${if (cand.headsign.isNotBlank()) " směr ${cand.headsign}" else ""}?", "Riding line ${cand.line}${if (cand.headsign.isNotBlank()) " towards ${cand.headsign}" else ""}?"),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = WebColors.TextPrimary
                    )
                    Text(
                        tr("Nástup: ${cand.boardingStopName} (${cand.boardingTime}) • Další: ${cand.nextStopName} (${cand.nextStopTime})", "Board: ${cand.boardingStopName} (${cand.boardingTime}) • Next: ${cand.nextStopName} (${cand.nextStopTime})"),
                        fontSize = 12.sp,
                        color = WebColors.TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { AutoDetectController.confirmCandidate(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = WebColors.Success, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f).height(38.dp)
                        ) {
                            Text(tr("Ano, sledovat", "Yes, track"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Surface(
                            color = WebColors.Surface2,
                            border = BorderStroke(1.dp, WebColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(38.dp)
                                .clickable { AutoDetectController.dismissCandidate(context) }
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(tr("Ne", "No"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ErrorBanner(message: String) {
    Surface(
        color = WebColors.DangerBg,
        border = BorderStroke(1.dp, WebColors.DangerBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x33EF4444)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(CoolIcons.CircleWarning),
                    contentDescription = null,
                    tint = WebColors.DangerText,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(message, fontSize = 14.sp, color = WebColors.DangerText, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
internal fun SkeletonJourneyCard() {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse),
        label = "shimmerAlpha"
    )
    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().alpha(alpha)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.width(130.dp).height(24.dp).clip(RoundedCornerShape(10.dp)).background(WebColors.Surface2))
                Box(Modifier.width(110.dp).height(22.dp).clip(RoundedCornerShape(10.dp)).background(WebColors.Surface2))
            }
            Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(10.dp)).background(WebColors.Surface2))
            Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(WebColors.Surface2))
        }
    }
}

@Composable
private fun PagerButton(
    text: String,
    icon: Int,
    loading: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = WebColors.Surface2,
        border = BorderStroke(1.dp, WebColors.Border),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clickable(enabled = !loading, onClick = onClick)
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxSize()
        ) {
            if (loading) {
                CircularProgressIndicator(color = WebColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            } else {
                Icon(painter = painterResource(icon), contentDescription = null, tint = WebColors.TextSecondary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextSecondary)
        }
    }
}

@Composable
private fun UnifiedStopInputRow(
    placeholder: String,
    leadingIcon: Int,
    query: String,
    onQueryChange: (String) -> Unit,
    trailingEndPadding: androidx.compose.ui.unit.Dp = 12.dp,
    trailingAction: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(start = 14.dp, end = trailingEndPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painter = painterResource(leadingIcon),
            contentDescription = null,
            tint = WebColors.TextTertiary,
            modifier = Modifier.size(20.dp)
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(placeholder, fontSize = 15.sp, color = WebColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = WebColors.TextPrimary, fontSize = 15.sp),
                cursorBrush = SolidColor(WebColors.Accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                painter = painterResource(CoolIcons.Close),
                contentDescription = "Vymazat",
                tint = WebColors.TextTertiary,
                modifier = Modifier
                    .size(17.dp)
                    .clickable { onQueryChange("") }
            )
        }
        if (trailingAction != null) {
            trailingAction()
        }
    }
}

@Composable
private fun FloatingStopSuggestionsPopup(
    suggestions: List<StopItem>,
    onSelect: (StopItem) -> Unit
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val view = androidx.compose.ui.platform.LocalView.current
    val yOffsetPx = with(density) { 48.dp.roundToPx() }
    var anchorTopPx by remember { mutableIntStateOf(0) }

    // Measure exact window Y of this input so the popup NEVER overlaps the soft keyboard (IME).
    Box(
        modifier = Modifier
            .size(0.dp)
            .onGloballyPositioned { coords ->
                anchorTopPx = coords.positionInWindow().y.toInt()
            }
    )

    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
    val bottomObstaclePx = maxOf(imeBottomPx, navBottomPx)
    val marginPx = with(density) { 12.dp.roundToPx() }
    val rootHeightPx = view.rootView.height.takeIf { it > 0 }
        ?: with(density) { androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp.roundToPx() }
    val availablePx = (rootHeightPx - bottomObstaclePx - (anchorTopPx + yOffsetPx) - marginPx)
        .coerceAtLeast(with(density) { 104.dp.roundToPx() })
    val maxPopupHeight = with(density) { availablePx.toDp() }.coerceAtMost(320.dp)

    Popup(
        alignment = Alignment.TopStart,
        offset = IntOffset(0, yOffsetPx),
        properties = PopupProperties(focusable = false, clippingEnabled = true)
    ) {
        ApplePopoverBloom {
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.Border),
            shape = RoundedCornerShape(10.dp),
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxPopupHeight)
                    .verticalScroll(rememberScrollState())
            ) {
                suggestions.forEachIndexed { i, stop ->
                    val (typeIcon, typeTint) = when (stop.stopType) {
                        "city" -> CoolIcons.City to WebColors.Accent
                        "train" -> CoolIcons.Train to Color(0xFF60A5FA)
                        "metro" -> CoolIcons.Subway to Color(0xFF34D399)
                        "tram" -> CoolIcons.Tram to Color(0xFFFBBF24)
                        else -> CoolIcons.Bus to WebColors.TextTertiary
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(stop) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(typeIcon),
                            contentDescription = null,
                            tint = typeTint,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stop.name,
                                fontSize = 13.5.sp,
                                fontWeight = if (stop.stopType == "city") FontWeight.SemiBold else FontWeight.Normal,
                                color = WebColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (stop.stopType == "city" && stop.stopCount > 0) {
                                Text(
                                    tr("Celá obec / město (${stop.stopCount} zastávek)", "Entire town / city (${stop.stopCount} stops)"),
                                    fontSize = 11.sp,
                                    color = WebColors.TextTertiary
                                )
                            }
                        }
                    }
                    if (i < suggestions.lastIndex) {
                        HorizontalDivider(color = WebColors.Border)
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun WebStopAutocomplete(
    label: String?,
    placeholder: String,
    leadingIcon: Int,
    query: String,
    suggestions: List<StopItem>,
    onQueryChange: (String) -> Unit,
    onSelect: (StopItem) -> Unit,
    labelStartPadding: androidx.compose.ui.unit.Dp = 0.dp,
    trailingAction: (@Composable () -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) {
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = WebColors.TextSecondary,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(start = labelStartPadding)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(WebColors.Surface2)
                .border(1.dp, WebColors.Border, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(leadingIcon),
                contentDescription = null,
                tint = WebColors.TextTertiary,
                modifier = Modifier.size(19.dp)
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(placeholder, fontSize = 14.sp, color = WebColors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = WebColors.TextPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(WebColors.Accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    painter = painterResource(CoolIcons.Close),
                    contentDescription = "Vymazat",
                    tint = WebColors.TextTertiary,
                    modifier = Modifier
                        .size(17.dp)
                        .clickable { onQueryChange("") }
                )
            }
            if (trailingAction != null) {
                trailingAction()
            }
        }

        if (suggestions.isNotEmpty()) {
            Surface(
                color = WebColors.Surface2,
                border = BorderStroke(1.dp, WebColors.Border),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    suggestions.forEachIndexed { i, stop ->
                        val (typeIcon, typeTint) = when (stop.stopType) {
                            "city" -> CoolIcons.City to WebColors.Accent
                            "train" -> CoolIcons.Train to Color(0xFF60A5FA)
                            "metro" -> CoolIcons.Subway to Color(0xFF34D399)
                            "tram" -> CoolIcons.Tram to Color(0xFFFBBF24)
                            else -> CoolIcons.Bus to WebColors.TextTertiary
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(stop) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(typeIcon),
                                contentDescription = null,
                                tint = typeTint,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                stop.name,
                                fontSize = 14.sp,
                                color = WebColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (stop.stopType == "city") {
                                Surface(
                                    color = Color(0x260099FF),
                                    border = BorderStroke(1.dp, Color(0x550099FF)),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        if (stop.stopCount > 0) "obec • ${stop.stopCount} zast." else "obec",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = WebColors.Accent,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            } else if (stop.zoneId.isNotBlank()) {
                                Surface(
                                    color = Color(0x290099FF),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        stop.zoneId,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = WebColors.Accent,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        if (i < suggestions.lastIndex) {
                            HorizontalDivider(color = WebColors.Border)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> WebSelectField(
    label: String?,
    selectedLabel: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 42.dp,
    bgColor: Color = WebColors.Surface2
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) {
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = WebColors.TextSecondary,
                letterSpacing = 0.5.sp
            )
        }
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgColor)
                    .border(1.dp, WebColors.Border, RoundedCornerShape(10.dp))
                    .clickable { expanded = true }
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    selectedLabel,
                    fontSize = 13.5.sp,
                    color = WebColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    painter = painterResource(CoolIcons.ChevronDown),
                    contentDescription = null,
                    tint = WebColors.TextTertiary,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = WebColors.Surface2
            ) {
                options.forEach { (value, text) ->
                    DropdownMenuItem(
                        text = { Text(text, fontSize = 13.5.sp, color = WebColors.TextPrimary) },
                        onClick = {
                            expanded = false
                            onSelect(value)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun WebSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 42.dp
) {
    Surface(
        color = WebColors.Surface2,
        border = BorderStroke(1.dp, WebColors.Border),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .height(height)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
            Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextSecondary)
        }
    }
}

@Composable
private fun LegalConsentDialog(
    onAccept: () -> Unit
) {
    val ctx = LocalContext.current
    var privacyChecked by remember { mutableStateOf(false) }
    var termsChecked by remember { mutableStateOf(false) }
    val canContinue = privacyChecked && termsChecked

    fun openUrl(url: String) {
        runCatching {
            ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        }
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.BorderStrong),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Signature OpenBlue top bar
                Row(modifier = Modifier.fillMaxWidth().height(3.dp)) {
                    Box(modifier = Modifier.weight(0.72f).fillMaxHeight().background(WebColors.Accent))
                    Box(modifier = Modifier.weight(0.28f).fillMaxHeight().background(WebColors.Orange))
                }
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_app_logo),
                            contentDescription = "OpenTransit",
                            modifier = Modifier.size(28.dp)
                        )
                        Column {
                            Text(
                                tr("Zásady a podmínky používání", "Privacy & Terms of Service"),
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = WebColors.TextPrimary
                            )
                            Text(
                                tr("Před pokračováním prosím potvrď oba dokumenty", "Please accept both documents to continue"),
                                fontSize = 12.5.sp,
                                color = WebColors.TextSecondary
                            )
                        }
                    }

                    // Checkbox 1: Privacy Policy (ZOOÚ)
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, if (privacyChecked) WebColors.Accent else WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { privacyChecked = !privacyChecked }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = privacyChecked,
                                onCheckedChange = { privacyChecked = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = WebColors.Accent,
                                    uncheckedColor = WebColors.TextTertiary,
                                    checkmarkColor = Color.White
                                )
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    tr(
                                        "Seznámil(a) jsem se se Zásadami ochrany osobních údajů (ZOOÚ).",
                                        "I have read the Privacy Policy."
                                    ),
                                    fontSize = 13.sp,
                                    color = WebColors.TextPrimary
                                )
                                Text(
                                    tr("Přečíst ZOOÚ →", "Read Privacy Policy →"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF4D80FF),
                                    modifier = Modifier.clickable { openUrl("https://transit.open-blue.eu/privacy") }
                                )
                            }
                        }
                    }

                    // Checkbox 2: Terms of Service (ToS)
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, if (termsChecked) WebColors.Accent else WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { termsChecked = !termsChecked }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = termsChecked,
                                onCheckedChange = { termsChecked = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = WebColors.Accent,
                                    uncheckedColor = WebColors.TextTertiary,
                                    checkmarkColor = Color.White
                                )
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    tr(
                                        "Souhlasím s Podmínkami používání (ToS) aplikace OpenTransit.",
                                        "I agree to the OpenTransit Terms of Service."
                                    ),
                                    fontSize = 13.sp,
                                    color = WebColors.TextPrimary
                                )
                                Text(
                                    tr("Přečíst podmínky →", "Read Terms of Service →"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF4D80FF),
                                    modifier = Modifier.clickable { openUrl("https://transit.open-blue.eu/terms") }
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onAccept,
                        enabled = canContinue,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WebColors.Accent,
                            contentColor = Color.White,
                            disabledContainerColor = WebColors.Surface3,
                            disabledContentColor = WebColors.TextTertiary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text(
                            tr("Pokračovat", "Continue"),
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JourneyCard(
    journey: JourneyItem,
    baseDateStr: String,
    nowMillis: Long,
    tripStopsCache: Map<Long, List<TripStopItem>>,
    onOpenTripDetail: (LegItem) -> Unit,
    onOpenConnectionInfo: (TripInfo) -> Unit,
    onPreloadTripStops: (Long) -> Unit,
    onOpenMap: () -> Unit,
    onOpenPricing: () -> Unit,
    onAddedToPlan: (() -> Unit)? = null
) {
    val orderedSystems = remember(journey) {
        MainScreenViewModel.getOrderedSystems(journey).filter { sys ->
            when (sys) {
                SystemKey.IREDO -> journey.hasIredo
                SystemKey.PID -> journey.hasPid
                SystemKey.IDS_JMK -> journey.hasIdsJmk
                SystemKey.IDOL -> journey.hasIdol
                SystemKey.CD -> journey.cdTariff != null
                SystemKey.REGIOJET -> journey.regioJetTariff != null || journey.regioJetQuery != null
                SystemKey.FLIXBUS -> journey.flixBusTariff != null
                SystemKey.MHD_TRUTNOV -> journey.mhdTrutnovTariff != null
            }
        }
    }

    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.BorderStrong),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = AppleMotion.SizeSpringSpec)
    ) {
        Column {
            // Dark uncolored header bar with crisp border
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WebColors.Surface1)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(journey.departureTime, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                    Text("→", fontSize = 16.sp, color = WebColors.TextTertiary)
                    Text(journey.arrivalTime, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (journey.requiresBike) {
                        Surface(
                            color = Color(0x29F59E0B),
                            border = BorderStroke(1.dp, Color(0x80F59E0B)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    painter = painterResource(CoolIcons.TriangleWarning),
                                    contentDescription = null,
                                    tint = Color(0xFFF59E0B),
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(tr("Kolo / koloběžka (nemusí být volné)", "Shared bike / scooter (availability may vary)"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFCD34D))
                            }
                        }
                    }
                    if (journey.requiresRunning) {
                        Surface(
                            color = Color(0x29FF7B00),
                            border = BorderStroke(1.dp, Color(0x73FF7B00)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    painter = painterResource(CoolIcons.Running),
                                    contentDescription = null,
                                    tint = Color(0xFFFF7B00),
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(tr("Během to stihneš", "Catchable by running"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFDBA74))
                            }
                        }
                    }
                    MetaPill(icon = CoolIcons.Clock, text = formatDurationLocalized(journey.durationMinutes, LocalIsEnglish.current))
                    MetaPill(icon = CoolIcons.Repeat, text = formatTransfersLocalized(journey.transfers, LocalIsEnglish.current))

                    // Mapa button (.map-btn)
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable(onClick = onOpenMap)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.Map),
                                contentDescription = null,
                                tint = WebColors.Accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(tr("Mapa", "Map"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextPrimary)
                        }
                    }

                    // + Plan button (adds journey legs into active Trip Planner)
                    val ctxForPlan = LocalContext.current
                    var addedToPlan by remember(journey) { mutableStateOf(false) }
                    Surface(
                        color = if (addedToPlan) WebColors.ObGreen else WebColors.Surface2,
                        border = BorderStroke(1.dp, if (addedToPlan) WebColors.ObGreen else WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable {
                            TripPlannerStore.addJourney(ctxForPlan, journey, baseDateStr, ActiveCountryState.code)
                            addedToPlan = true
                            onAddedToPlan?.invoke()
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                painter = painterResource(if (addedToPlan) CoolIcons.Check else CoolIcons.Plus),
                                contentDescription = null,
                                tint = if (addedToPlan) WebColors.OrangeInk else WebColors.AccentLight,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                if (addedToPlan) tr("Přidáno", "Added") else tr("Do cesty", "Plan"),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (addedToPlan) WebColors.OrangeInk else WebColors.TextPrimary
                            )
                        }
                    }

                    val fareCtx = LocalContext.current
                    val isEnCard = LocalIsEnglish.current
                    var reminderAt by remember(journey.departureTime) { mutableStateOf<String?>(null) }

                    // One-tap "Time to leave" departure reminder
                    Surface(
                        color = if (reminderAt != null) Color(0xFF1E1B4B) else WebColors.Surface2,
                        border = BorderStroke(1.dp, if (reminderAt != null) Color(0xFF818CF8) else WebColors.Border),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable {
                            val firstLeg = journey.legs.firstOrNull { !it.isTransfer } ?: journey.legs.firstOrNull()
                            val lastLeg = journey.legs.lastOrNull { !it.isTransfer } ?: journey.legs.lastOrNull()
                            if (firstLeg != null && lastLeg != null) {
                                val lineLbl = firstLeg.trip?.routeShortName?.ifBlank { firstLeg.trip.shortName } ?: "Spoj"
                                val scheduled = eu.openblue.transit.service.DepartureReminderReceiver.scheduleReminder(
                                    context = fareCtx,
                                    fromStop = firstLeg.departureStop.name,
                                    toStop = lastLeg.arrivalStop.name,
                                    lineName = lineLbl,
                                    departureHHMM = journey.departureTime,
                                    leadMinutes = 12
                                )
                                reminderAt = scheduled
                                eu.openblue.transit.data.TravelStatsStore.recordJourney(fareCtx, journey)
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.CalendarClock),
                                contentDescription = null,
                                tint = if (reminderAt != null) Color(0xFFC7D2FE) else WebColors.TextSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = reminderAt?.let { tr("V $it", "At $it") } ?: tr("Připomenout", "Remind"),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (reminderAt != null) Color(0xFFC7D2FE) else WebColors.TextPrimary
                            )
                        }
                    }

                    val userProfile = eu.openblue.transit.data.FareProfileStore.load(fareCtx)
                    val personalized = userProfile.personalizedPriceLabel(journey, isEnCard)
                    if (personalized != null) {
                        Surface(
                            color = Color(0xFF0E2A22),
                            border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.7f)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    painter = painterResource(CoolIcons.Ticket),
                                    contentDescription = null,
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "${personalized.first} | ${personalized.second}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF34D399),
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    orderedSystems.forEach { sys ->
                        if (sys == SystemKey.FLIXBUS && journey.flixBusTariff != null) {
                            val fb = journey.flixBusTariff
                            val isFull = fb.status == "full"
                            val lbl = if (isFull) tr("FlixBus • Vyprodáno", "FlixBus • Sold out")
                                else "FlixBus ${fb.displayPrice}".trim()
                            SystemPill(sys, labelOverride = lbl, isAlert = isFull)
                        } else if (sys == SystemKey.MHD_TRUTNOV && journey.mhdTrutnovTariff != null) {
                            SystemPill(sys, labelOverride = "MHD Trutnov ${formatCzk(journey.mhdTrutnovTariff.cardPriceCzk)}")
                        } else {
                            SystemPill(sys)
                        }
                    }
                }
            }

            HorizontalDivider(color = WebColors.Border)

            // Live Transfer Guard ("Stihnu přestup?") for multi-leg journeys
            val transitOnlyLegs = journey.legs.filter { !it.isTransfer }
            if (transitOnlyLegs.size >= 2 && journey.delayWarning == null) {
                var worstMarginMin: Int? = null
                var worstTransferStop: String? = null
                for (i in 0 until transitOnlyLegs.lastIndex) {
                    val a = transitOnlyLegs[i]
                    val b = transitOnlyLegs[i + 1]
                    val arrParts = a.arrivalTime.split(":")
                    val depParts = b.departureTime.split(":")
                    if (arrParts.size >= 2 && depParts.size >= 2) {
                        val aMin = (arrParts[0].toIntOrNull() ?: 0) * 60 + (arrParts[1].toIntOrNull() ?: 0) + ((a.trip?.liveDelaySeconds ?: 0) / 60)
                        var bMin = (depParts[0].toIntOrNull() ?: 0) * 60 + (depParts[1].toIntOrNull() ?: 0) + ((b.trip?.liveDelaySeconds ?: 0) / 60)
                        if (bMin < aMin - 360) bMin += 1440
                        val margin = bMin - aMin
                        if (worstMarginMin == null || margin < worstMarginMin) {
                            worstMarginMin = margin
                            worstTransferStop = a.arrivalStop.name
                        }
                    }
                }
                if (worstMarginMin != null) {
                    val (bgCol, brdCol, txtCol, msg) = when {
                        worstMarginMin < 1 -> listOf(
                            Color(0xFF3F1219), Color(0xFFEF4444), Color(0xFFFCA5A5),
                            tr("Přestup na $worstTransferStop pravděpodobně ujede (${worstMarginMin} min)", "Transfer at $worstTransferStop likely missed (${worstMarginMin} min)")
                        )
                        worstMarginMin <= 4 -> listOf(
                            Color(0xFF3B240C), Color(0xFFF59E0B), Color(0xFFFDE68A),
                            tr("Natěsno na přestup ($worstTransferStop): jen $worstMarginMin min", "Tight transfer ($worstTransferStop): only $worstMarginMin min")
                        )
                        else -> listOf(
                            Color(0xFF0E2A22), Color(0xFF10B981).copy(alpha = 0.5f), Color(0xFF34D399),
                            tr("Přestup stíháš ($worstTransferStop): +$worstMarginMin min rezerva", "Transfer safe ($worstTransferStop): +$worstMarginMin min margin")
                        )
                    }
                    Surface(
                        color = bgCol as Color,
                        border = BorderStroke(1.dp, brdCol as Color),
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                painter = painterResource(if (worstMarginMin <= 4) CoolIcons.TriangleWarning else CoolIcons.CircleCheck),
                                contentDescription = null,
                                tint = txtCol as Color,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = msg as String,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = txtCol,
                                maxLines = 2
                            )
                        }
                    }
                }
            }

            val dw = journey.delayWarning
            if (dw != null) {
                Surface(
                    color = WebColors.ObRed,
                    border = BorderStroke(1.dp, WebColors.ObRed),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(painter = painterResource(CoolIcons.TriangleWarning), contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                            Text(dw.message, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 17.sp)
                        }
                        if (dw.alternative != null) {
                            Text(
                                tr("Další spoj z ${dw.transferStop}: ${dw.alternative.line} (${dw.alternative.departureTime} → ${dw.alternative.arrivalTime})", "Next connection from ${dw.transferStop}: ${dw.alternative.line} (${dw.alternative.departureTime} → ${dw.alternative.arrivalTime})"),
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.padding(start = 24.dp)
                            )
                        }
                    }
                }
            }

            // Legs list (.legs-list)
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                journey.legs.forEachIndexed { legIdx, leg ->
                    val tripId = leg.trip?.tripId ?: -1L
                    LegRow(
                        leg = leg,
                        baseDateStr = baseDateStr,
                        nowMillis = nowMillis,
                        tripStops = if (tripId >= 0) tripStopsCache[tripId] else null,
                        onOpenTripDetail = { onOpenTripDetail(leg) },
                        onOpenConnectionInfo = onOpenConnectionInfo,
                        onPreloadTripStops = { if (tripId >= 0) onPreloadTripStops(tripId) }
                    )
                    if (leg.isTransfer) {
                        val warn = computeTransferWarning(journey.legs, legIdx)
                        if (warn != null) {
                            TransferWarningBanner(warn)
                        }
                    }
                }
            }

            // Big accent pricing button at bottom of card (.card-pricing-footer)
            if (journey.hasAnyTariff) {
                Column(modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) {
                    HorizontalDivider(color = WebColors.Border)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onOpenPricing,
                        colors = ButtonDefaults.buttonColors(containerColor = WebColors.Accent, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(42.dp)
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.Banknote),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Zobrazit ceny", "Show fares"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaPill(icon: Int, text: String) {
    Surface(
        color = WebColors.Surface2,
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = WebColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(text, fontSize = 13.sp, color = WebColors.TextSecondary)
        }
    }
}

@Composable
private fun SystemPill(sys: SystemKey, labelOverride: String? = null, isAlert: Boolean = false) {
    val (bg, fg) = when (sys) {
        SystemKey.IREDO -> WebColors.IredoBg to WebColors.IredoFg
        SystemKey.PID -> WebColors.PidBg to WebColors.PidFg
        SystemKey.IDS_JMK -> WebColors.IdsJmkBg to WebColors.IdsJmkFg
        SystemKey.IDOL -> WebColors.IdolBg to WebColors.IdolFg
        SystemKey.CD -> WebColors.CdBg to WebColors.CdFg
        SystemKey.REGIOJET -> WebColors.RjBg to WebColors.RjFg
        SystemKey.FLIXBUS -> if (isAlert) WebColors.ObRed to Color.White else WebColors.Success to Color.Black
        SystemKey.MHD_TRUTNOV -> Color(0xFF008CFF) to Color.White
    }
    Surface(color = bg, shape = RoundedCornerShape(10.dp)) {
        Text(
            labelOverride ?: sys.pillLabel,
            color = fg,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

internal data class LiveStopPosition(
    val atStopIndex: Int? = null,
    val betweenIndex: Int? = null,
    val fraction: Float = 0.5f,
    val isRunning: Boolean = false,
    val isFinished: Boolean = false,
    val startsInMinutes: Int? = null,
    val remainingToEndMinutes: Int? = null,
    val minutesToNextStop: Int? = null
)

private val scheduleTimeRegex = Regex("^(\\d{2}):(\\d{2})(?:\\s*\\(\\+(\\d+)d\\))?$")

internal fun parseScheduleEpochMs(baseDateStr: String, timeStr: String): Long? {
    val m = scheduleTimeRegex.matchEntire(timeStr.trim()) ?: return null
    val h = m.groupValues[1].toInt()
    val min = m.groupValues[2].toInt()
    val extraDays = m.groupValues[3].toIntOrNull() ?: 0
    val baseDate = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(baseDateStr) }.getOrNull() ?: return null
    val cal = Calendar.getInstance().apply {
        time = baseDate
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.MINUTE, extraDays * 1440 + h * 60 + min)
    }
    return cal.timeInMillis
}

internal fun computeLivePosition(
    baseDateStr: String,
    stopTimes: List<String>,
    nowMillis: Long
): LiveStopPosition {
    if (stopTimes.size < 2) return LiveStopPosition()
    val times = stopTimes.map { parseScheduleEpochMs(baseDateStr, it) ?: return LiveStopPosition() }
    val first = times.first()
    val last = times.last()

    if (nowMillis < first) {
        val diffMin = ((first - nowMillis + 59_999L) / 60_000L).toInt()
        return LiveStopPosition(
            startsInMinutes = if (diffMin in 1..60) diffMin else null
        )
    }

    if (nowMillis > last) {
        val endedAgoMs = nowMillis - last
        return LiveStopPosition(
            isFinished = endedAgoMs in 1..(12L * 3600_000L)
        )
    }

    val remEndMin = ((last - nowMillis + 59_999L) / 60_000L).toInt().coerceAtLeast(0)
    for (i in 0 until times.lastIndex) {
        val t0 = times[i]
        val t1 = times[i + 1]
        if (nowMillis in t0..t1) {
            val segDur = t1 - t0
            if (segDur <= 0L || (nowMillis - t0) <= 20_000L) {
                return LiveStopPosition(
                    atStopIndex = i,
                    isRunning = true,
                    remainingToEndMinutes = remEndMin
                )
            }
            if ((t1 - nowMillis) <= 20_000L) {
                return LiveStopPosition(
                    atStopIndex = i + 1,
                    isRunning = true,
                    remainingToEndMinutes = remEndMin
                )
            }
            val frac = ((nowMillis - t0).toFloat() / segDur.toFloat()).coerceIn(0.15f, 0.85f)
            val toNextMin = ((t1 - nowMillis + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
            return LiveStopPosition(
                betweenIndex = i,
                fraction = frac,
                isRunning = true,
                remainingToEndMinutes = remEndMin,
                minutesToNextStop = toNextMin
            )
        }
    }

    return LiveStopPosition(atStopIndex = times.lastIndex, isRunning = true, remainingToEndMinutes = 0)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LegRow(
    leg: LegItem,
    baseDateStr: String,
    nowMillis: Long,
    tripStops: List<TripStopItem>?,
    onOpenTripDetail: () -> Unit,
    onOpenConnectionInfo: (TripInfo) -> Unit,
    onPreloadTripStops: () -> Unit,
    onOpenMap: (() -> Unit)? = null,
    cardColor: Color = WebColors.Surface2,
    cardShape: RoundedCornerShape = RoundedCornerShape(10.dp)
) {
    if (leg.isTransfer) {
        if (leg.isBike) {
            val bi = leg.bikeInfo
            val kmTxt = if (bi != null && bi.distanceMeters > 0) String.format(java.util.Locale.US, " · %.1f km", bi.distanceMeters / 1000.0) else ""
            val availTxt = bi?.let { if (it.bikesAvailable > 0) "${it.bikesAvailable} volných" else "momentálně 0 volných" }
            Surface(
                color = WebColors.ObOrange,
                border = BorderStroke(1.dp, WebColors.ObOrange),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(CoolIcons.Bike),
                        contentDescription = null,
                        tint = WebColors.OrangeInk,
                        modifier = Modifier.size(18.dp).padding(top = 1.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            tr("Sdílené kolo / koloběžka asi ${leg.durationMinutes} min$kmTxt (${leg.departureStop.name} → ${leg.arrivalStop.name})", "Shared bike / scooter ~${leg.durationMinutes} min$kmTxt (${leg.departureStop.name} → ${leg.arrivalStop.name})"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = WebColors.OrangeInk
                        )
                        val sub = if (bi != null && bi.startStation.isNotBlank()) {
                            "${bi.provider}: ${bi.startStation}${if (availTxt != null) " ($availTxt)" else ""} → ${bi.endStation} • Nemusí být vždy volné"
                        } else {
                            "Nemusí být vždy volné"
                        }
                        Text(sub, fontSize = 11.5.sp, color = Color(0xCCFDE68A))
                    }
                }
            }
            return
        }
        val sameStation = leg.departureStop.name == leg.arrivalStop.name
        val isRun = leg.isRunning
        val walkLabel = if (sameStation) {
            if (isRun) tr("Rychlý přestup v rámci zastávky (${leg.durationMinutes} min)", "Quick transfer at stop (${leg.durationMinutes} min)")
            else tr("Přestup v rámci zastávky (${leg.durationMinutes} min)", "Transfer at stop (${leg.durationMinutes} min)")
        } else {
            if (isRun) tr("Během asi ${leg.durationMinutes} min (${leg.departureStop.name} → ${leg.arrivalStop.name})", "Run ~${leg.durationMinutes} min (${leg.departureStop.name} → ${leg.arrivalStop.name})")
            else tr("Přesun pěšky asi ${leg.durationMinutes} min (${leg.departureStop.name} → ${leg.arrivalStop.name})", "Walk ~${leg.durationMinutes} min (${leg.departureStop.name} → ${leg.arrivalStop.name})")
        }
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(if (isRun) CoolIcons.Running else CoolIcons.Footprints),
                contentDescription = null,
                tint = if (isRun) Color(0xFFFF7B00) else WebColors.TextTertiary,
                modifier = Modifier.size(17.dp)
            )
            Text(walkLabel, fontSize = 13.sp, color = if (isRun) Color(0xFFFED7AA) else WebColors.TextSecondary)
        }
        return
    }

    val trip = leg.trip
    val tripIcon = tripIconFor(trip)
    val lineLabel = formatTripLabel(trip)
    val metroColor = pragueMetroColor(trip)
    val lineAccent = metroColor ?: WebColors.Accent

    val legLive = remember(baseDateStr, leg.departureTime, leg.arrivalTime, nowMillis) {
        computeLivePosition(baseDateStr, listOf(leg.departureTime, leg.arrivalTime), nowMillis)
    }
    val fullLive = remember(baseDateStr, tripStops, nowMillis) {
        if (!tripStops.isNullOrEmpty()) computeLivePosition(baseDateStr, tripStops.map { it.time }, nowMillis) else null
    }

    val shouldPreload = legLive.isRunning || (legLive.startsInMinutes != null && legLive.startsInMinutes <= 45)
    LaunchedEffect(trip?.tripId, shouldPreload) {
        if (shouldPreload && tripStops == null && (trip?.tripId ?: -1L) >= 0) {
            onPreloadTripStops()
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "livePulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulseAlpha"
    )

    val isVehicleActiveOnRoute = fullLive?.isRunning == true || legLive.isRunning

    Surface(
        color = cardColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (legLive.isRunning) Color(0x6622C55E) else WebColors.Border
        ),
        shape = cardShape,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenTripDetail)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Leg header (.leg-card-header)
            if (onOpenMap != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            painter = painterResource(tripIcon),
                            contentDescription = null,
                            tint = metroColor ?: if (legLive.isRunning) WebColors.Success else WebColors.Accent,
                            modifier = Modifier.size(19.dp)
                        )
                        Surface(
                            color = WebColors.Surface3,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                lineLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                maxLines = 1
                            )
                        }
                        if (trip?.liveDelaySeconds != null) {
                            LiveDelayPill(delaySeconds = trip.liveDelaySeconds)
                        }
                        if (trip != null && trip.disruptions.isNotEmpty()) {
                            Surface(
                                color = Color(0x26F59E0B),
                                border = BorderStroke(1.dp, Color(0x7AF59E0B)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.clickable { onOpenConnectionInfo(trip) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(painter = painterResource(CoolIcons.TriangleWarning), contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(12.dp))
                                    Text(tr("Výluka", "Disruption"), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFBBF24))
                                }
                            }
                        }
                        if (!trip?.headsign.isNullOrBlank()) {
                            Text(
                                tr("směr ${trip.headsign}", "towards ${trip.headsign}"),
                                fontSize = 12.sp,
                                color = WebColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        if (trip != null) {
                            Icon(
                                painter = painterResource(CoolIcons.CircleInfo),
                                contentDescription = "Informace o spoji",
                                tint = WebColors.Accent,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenConnectionInfo(trip) }
                                    .padding(2.dp)
                            )
                        }
                    }

                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable(onClick = onOpenMap)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.Map),
                                contentDescription = tr("Mapa", "Map"),
                                tint = WebColors.Accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(tr("Mapa", "Map"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextPrimary)
                        }
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (onOpenMap == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(tripIcon),
                        contentDescription = null,
                        tint = metroColor ?: if (legLive.isRunning) WebColors.Success else WebColors.Accent,
                        modifier = Modifier.size(19.dp)
                    )
                    Surface(
                        color = WebColors.Surface3,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            lineLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (trip?.liveDelaySeconds != null) {
                        LiveDelayPill(delaySeconds = trip.liveDelaySeconds)
                    }
                    if (trip != null && trip.disruptions.isNotEmpty()) {
                        Surface(
                            color = Color(0x26F59E0B),
                            border = BorderStroke(1.dp, Color(0x7AF59E0B)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable { onOpenConnectionInfo(trip) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(painter = painterResource(CoolIcons.TriangleWarning), contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(12.dp))
                                Text(tr("Výluka", "Disruption"), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFBBF24))
                            }
                        }
                    }
                    if (!trip?.headsign.isNullOrBlank()) {
                        Text(
                            tr("směr ${trip.headsign}", "towards ${trip.headsign}"),
                            fontSize = 12.sp,
                            color = WebColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (trip != null) {
                        Icon(
                            painter = painterResource(CoolIcons.CircleInfo),
                            contentDescription = "Informace o spoji",
                            tint = WebColors.Accent,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenConnectionInfo(trip) }
                                .padding(2.dp)
                        )
                    }
                }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isVehicleActiveOnRoute) {
                        Surface(
                            color = Color(0x2622C55E),
                            border = BorderStroke(1.dp, Color(0x6622C55E)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(WebColors.Success.copy(alpha = pulseAlpha.coerceAtLeast(0.45f)))
                                )
                                Text(
                                    if (legLive.isRunning) tr("Právě jede", "Running now") else tr("Na cestě k tobě", "On the way"),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WebColors.PlatformFg
                                )
                            }
                        }
                    } else if (legLive.startsInMinutes != null) {
                        Surface(
                            color = WebColors.AccentBg,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                tr("Odjezd za ${legLive.startsInMinutes} min", "Departs in ${legLive.startsInMinutes} min"),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.AccentLight,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    } else if (legLive.isFinished) {
                        Surface(
                            color = WebColors.Surface3,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                tr("Už dojel", "Finished"),
                                fontSize = 11.sp,
                                color = WebColors.TextTertiary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (!trip?.agencyName.isNullOrBlank()) {
                        Text(
                            trip.agencyName,
                            fontSize = 12.sp,
                            color = WebColors.TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Text(
                        formatDuration(leg.durationMinutes),
                        fontSize = 12.sp,
                        color = WebColors.TextTertiary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Surface(
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("Detail", fontSize = 12.sp, color = WebColors.TextSecondary, maxLines = 1, softWrap = false)
                            Icon(
                                painter = painterResource(CoolIcons.ChevronRight),
                                contentDescription = null,
                                tint = WebColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Endpoints (.leg-endpoints) connected by a continuous vertical line
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                val depRailColor = when {
                    metroColor != null -> metroColor.copy(alpha = 0.85f)
                    legLive.isFinished -> WebColors.Success.copy(alpha = 0.7f)
                    legLive.isRunning -> WebColors.Success
                    else -> WebColors.Accent.copy(alpha = 0.6f)
                }
                val arrRailColor = when {
                    metroColor != null -> metroColor.copy(alpha = 0.85f)
                    legLive.isFinished -> WebColors.Success.copy(alpha = 0.7f)
                    legLive.isRunning -> WebColors.Accent.copy(alpha = 0.55f)
                    else -> WebColors.Accent.copy(alpha = 0.6f)
                }

                LegStopRowView(
                    time = leg.departureTime,
                    name = leg.departureStop.name,
                    platformCode = leg.departureStop.platformCode,
                    zoneId = leg.departureStop.zoneId,
                    latitude = leg.departureStop.latitude,
                    longitude = leg.departureStop.longitude,
                    kind = StopRowKind.DEPARTURE,
                    hasTopRail = false,
                    hasBottomRail = true,
                    bottomRailColor = depRailColor,
                    isPassed = metroColor == null && (legLive.isRunning || legLive.isFinished),
                    isVehicleAtStop = legLive.isRunning && legLive.atStopIndex == 0,
                    pulseAlpha = pulseAlpha,
                    accentColor = lineAccent,
                    colorArrivalDot = metroColor != null
                )

                if (legLive.isRunning && legLive.atStopIndex == null) {
                    val liveSummaryText = buildCollapsedLiveLabel(tripStops, fullLive, legLive)
                    LiveVehicleSegmentRow(
                        fraction = legLive.fraction,
                        passedRailColor = metroColor ?: WebColors.Success,
                        upcomingRailColor = lineAccent.copy(alpha = 0.55f),
                        icon = tripIcon,
                        label = liveSummaryText,
                        pulseAlpha = pulseAlpha
                    )
                }

                LegStopRowView(
                    time = leg.arrivalTime,
                    name = leg.arrivalStop.name,
                    platformCode = leg.arrivalStop.platformCode,
                    zoneId = leg.arrivalStop.zoneId,
                    latitude = leg.arrivalStop.latitude,
                    longitude = leg.arrivalStop.longitude,
                    kind = StopRowKind.ARRIVAL,
                    hasTopRail = true,
                    hasBottomRail = false,
                    topRailColor = arrRailColor,
                    isPassed = metroColor == null && legLive.isFinished,
                    isVehicleAtStop = legLive.isRunning && legLive.atStopIndex == 1,
                    pulseAlpha = pulseAlpha,
                    accentColor = lineAccent,
                    colorArrivalDot = metroColor != null
                )
            }
        }
    }
}

internal data class TransferWarningInfo(
    val message: String,
    val isDanger: Boolean
)

private fun parseTimeToMinutesOnly(timeStr: String): Int? {
    val m = scheduleTimeRegex.matchEntire(timeStr.trim()) ?: return null
    val h = m.groupValues[1].toInt()
    val min = m.groupValues[2].toInt()
    val extraDays = m.groupValues[3].toIntOrNull() ?: 0
    return extraDays * 1440 + h * 60 + min
}

private fun computeTransferWarning(legs: List<LegItem>, idx: Int): TransferWarningInfo? {
    val prevLeg = (idx - 1 downTo 0).map { legs[it] }.firstOrNull { !it.isTransfer } ?: return null
    val nextLeg = (idx until legs.size).map { legs[it] }.firstOrNull { !it.isTransfer } ?: return null
    val delaySec = prevLeg.trip?.liveDelaySeconds ?: return null
    val delayMin = (delaySec / 60.0).roundToInt()
    if (delayMin <= 0) return null

    val prevArr = parseTimeToMinutesOnly(prevLeg.arrivalTime) ?: return null
    val nextDep = parseTimeToMinutesOnly(nextLeg.departureTime) ?: return null
    val walkMin = if (legs[idx].isTransfer) legs[idx].durationMinutes else 0
    val buffer = nextDep - (prevArr + delayMin)

    return when {
        buffer < walkMin -> TransferWarningInfo(
            message = trStatic("Pozor: zpoždění (+$delayMin min) pravděpodobně nestihne přestup!", "Warning: delay (+$delayMin min) will likely miss the transfer!"),
            isDanger = true
        )
        buffer <= walkMin + 2 -> TransferWarningInfo(
            message = trStatic("Těsný přestup kvůli zpoždění (+$delayMin min) — zbývá jen $buffer min.", "Tight transfer due to delay (+$delayMin min) — only $buffer min left."),
            isDanger = false
        )
        else -> null
    }
}

@Composable
private fun TransferWarningBanner(info: TransferWarningInfo) {
    val bg = if (info.isDanger) Color(0x24EF4444) else Color(0x24F59E0B)
    val border = if (info.isDanger) Color(0x66EF4444) else Color(0x66F59E0B)
    val fg = if (info.isDanger) Color(0xFFFCA5A5) else Color(0xFFFCD34D)
    Surface(
        color = bg,
        border = BorderStroke(1.dp, border),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(CoolIcons.TriangleWarning),
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp)
            )
            Text(info.message, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = fg)
        }
    }
}

@Composable
internal fun LiveDelayPill(delaySeconds: Int) {
    val mins = (delaySeconds / 60.0).roundToInt()
    val (bg, border, fg, label) = when {
        mins >= 5 -> listOf(Color(0x2EEF4444), Color(0x73EF4444), Color(0xFFF87171), "+$mins min")
        mins >= 1 -> listOf(Color(0x2EF59E0B), Color(0x73F59E0B), Color(0xFFFBBF24), "+$mins min")
        mins <= -1 -> listOf(Color(0x2938BDF8), Color(0x6638BDF8), Color(0xFF38BDF8), "$mins min")
        else -> listOf(Color(0x2922C55E), Color(0x6622C55E), Color(0xFF4ADE80), tr("Včas", "On time"))
    }
    Surface(
        color = bg as Color,
        border = BorderStroke(1.dp, border as Color),
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            label as String,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = fg as Color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

internal fun buildCollapsedLiveLabel(
    tripStops: List<TripStopItem>?,
    fullLive: LiveStopPosition?,
    legLive: LiveStopPosition
): String {
    val remPart = legLive.remainingToEndMinutes?.let {
        if (it > 0) trStatic("zbývá $it min", "$it min left")
        else trStatic("dojezd každou chvíli", "arriving shortly")
    } ?: trStatic("v provozu", "running")
    if (!tripStops.isNullOrEmpty() && fullLive != null && fullLive.isRunning) {
        val atIdx = fullLive.atStopIndex
        if (atIdx != null && atIdx in tripStops.indices) {
            return trStatic("U zastávky ${tripStops[atIdx].name} • $remPart", "At ${tripStops[atIdx].name} • $remPart")
        }
        val bIdx = fullLive.betweenIndex
        if (bIdx != null && bIdx in 0 until tripStops.lastIndex) {
            return trStatic("Mezi ${tripStops[bIdx].name} → ${tripStops[bIdx + 1].name} • $remPart", "Between ${tripStops[bIdx].name} → ${tripStops[bIdx + 1].name} • $remPart")
        }
    }
    return trStatic("Právě na trase • $remPart", "En route • $remPart")
}

@Composable
internal fun LiveVehicleSegmentRow(
    fraction: Float,
    passedRailColor: Color,
    upcomingRailColor: Color,
    icon: Int,
    label: String,
    pulseAlpha: Float
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            tr("TEĎ", "NOW"),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = WebColors.Success,
            letterSpacing = 0.5.sp,
            modifier = Modifier.width(48.dp)
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .width(18.dp)
                .fillMaxHeight()
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val markerY = (size.height * fraction).coerceIn(6.dp.toPx(), (size.height - 6.dp.toPx()).coerceAtLeast(6.dp.toPx()))
                val railW = 2.5.dp.toPx()

                drawLine(
                    color = passedRailColor,
                    start = Offset(cx, 0f),
                    end = Offset(cx, markerY),
                    strokeWidth = railW
                )
                drawLine(
                    color = upcomingRailColor,
                    start = Offset(cx, markerY),
                    end = Offset(cx, size.height),
                    strokeWidth = railW
                )
                drawCircle(
                    color = WebColors.Success.copy(alpha = pulseAlpha * 0.45f),
                    radius = 8.dp.toPx(),
                    center = Offset(cx, markerY)
                )
                drawCircle(
                    color = WebColors.Success,
                    radius = 4.5.dp.toPx(),
                    center = Offset(cx, markerY)
                )
                drawCircle(
                    color = Color.White,
                    radius = 1.8.dp.toPx(),
                    center = Offset(cx, markerY)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 4.dp)
        ) {
            Surface(
                color = Color(0x2222C55E),
                border = BorderStroke(1.dp, Color(0x6622C55E)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        painter = painterResource(icon),
                        contentDescription = null,
                        tint = WebColors.PlatformFg,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        label,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WebColors.PlatformFg,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

internal enum class StopRowKind { DEPARTURE, ARRIVAL, INTERMEDIATE, DIMMED }

@Composable
internal fun LegStopRowView(
    time: String,
    name: String,
    platformCode: String,
    zoneId: String,
    kind: StopRowKind,
    latitude: Double = 0.0,
    longitude: Double = 0.0,
    hasTopRail: Boolean = false,
    hasBottomRail: Boolean = false,
    topRailColor: Color = WebColors.Accent.copy(alpha = 0.6f),
    bottomRailColor: Color = WebColors.Accent.copy(alpha = 0.6f),
    isPassed: Boolean = false,
    isVehicleAtStop: Boolean = false,
    pulseAlpha: Float = 0.6f,
    roleBadge: String? = null,
    stopFlags: Int = 0,
    accentColor: Color = WebColors.Accent,
    colorArrivalDot: Boolean = false
) {
    val dotRadiusDp = when (kind) {
        StopRowKind.DEPARTURE, StopRowKind.ARRIVAL -> 4.2.dp
        StopRowKind.INTERMEDIATE, StopRowKind.DIMMED -> 3.dp
    }
    val dotColor = when {
        isVehicleAtStop -> WebColors.Success
        isPassed && kind != StopRowKind.DIMMED -> WebColors.Success
        kind == StopRowKind.DEPARTURE -> accentColor
        kind == StopRowKind.ARRIVAL -> if (colorArrivalDot) accentColor else WebColors.TextSecondary
        kind == StopRowKind.INTERMEDIATE -> accentColor.copy(alpha = 0.85f)
        else -> WebColors.Surface3
    }
    val timeColor = when (kind) {
        StopRowKind.DEPARTURE -> WebColors.TextPrimary
        StopRowKind.ARRIVAL, StopRowKind.INTERMEDIATE -> WebColors.TextSecondary
        StopRowKind.DIMMED -> WebColors.TextTertiary
    }
    val nameColor = when {
        isVehicleAtStop -> WebColors.Success
        kind == StopRowKind.DEPARTURE || kind == StopRowKind.ARRIVAL -> WebColors.TextPrimary
        kind == StopRowKind.INTERMEDIATE -> WebColors.TextSecondary
        else -> WebColors.TextTertiary
    }
    val fontSize = when (kind) {
        StopRowKind.INTERMEDIATE, StopRowKind.DIMMED -> 13.sp
        else -> 14.sp
    }
    val timeWeight = when (kind) {
        StopRowKind.DEPARTURE, StopRowKind.ARRIVAL -> FontWeight.SemiBold
        else -> FontWeight.Normal
    }
    val nameWeight = when {
        isVehicleAtStop -> FontWeight.Bold
        kind == StopRowKind.DEPARTURE || kind == StopRowKind.ARRIVAL -> FontWeight.Medium
        else -> FontWeight.Normal
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            time,
            fontSize = fontSize,
            fontWeight = timeWeight,
            color = timeColor,
            modifier = Modifier
                .width(48.dp)
                .padding(vertical = 4.dp)
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .width(18.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val railW = 2.5.dp.toPx()

                if (hasTopRail) {
                    drawLine(
                        color = topRailColor,
                        start = Offset(cx, 0f),
                        end = Offset(cx, cy),
                        strokeWidth = railW
                    )
                }
                if (hasBottomRail) {
                    drawLine(
                        color = bottomRailColor,
                        start = Offset(cx, cy),
                        end = Offset(cx, size.height),
                        strokeWidth = railW
                    )
                }

                val r = dotRadiusDp.toPx()
                if (isVehicleAtStop) {
                    drawCircle(
                        color = WebColors.Success.copy(alpha = pulseAlpha * 0.45f),
                        radius = r + 4.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                }
                drawCircle(
                    color = dotColor,
                    radius = r,
                    center = Offset(cx, cy)
                )
                if (isVehicleAtStop) {
                    drawCircle(
                        color = Color.White,
                        radius = 1.6.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                name,
                fontSize = fontSize,
                fontWeight = nameWeight,
                color = nameColor,
                modifier = Modifier.weight(1f, fill = false)
            )
            ForeignStopFlag(
                lat = latitude,
                lon = longitude,
                selectedCountry = ActiveCountryState.code
            )
            if (roleBadge != null) {
                Surface(color = WebColors.AccentBg, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        roleBadge,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WebColors.AccentLight,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
            if ((stopFlags and 1) != 0) {
                Icon(
                    painter = painterResource(CoolIcons.Close),
                    contentDescription = tr("Zastávka na znamení", "Request stop"),
                    tint = Color(0xFF7DD3FC),
                    modifier = Modifier.size(14.dp)
                )
            }
            if ((stopFlags and 2) != 0) {
                Icon(
                    painter = painterResource(CoolIcons.PhoneCall),
                    contentDescription = tr("Zastávka na zavolání", "On-demand stop"),
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier.size(14.dp)
                )
            }
            if ((stopFlags and 4) != 0) {
                Icon(
                    painter = painterResource(CoolIcons.LogIn),
                    contentDescription = tr("Pouze pro nástup", "Boarding only"),
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier.size(14.dp)
                )
            }
            if ((stopFlags and 8) != 0) {
                Icon(
                    painter = painterResource(CoolIcons.LogOut),
                    contentDescription = tr("Pouze pro výstup", "Alighting only"),
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier.size(14.dp)
                )
            }
            if (isVehicleAtStop) {
                Surface(color = WebColors.Success, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        tr("Teď zde", "Here now"),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            if (platformCode.isNotBlank()) {
                Surface(color = WebColors.PlatformBg, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        platformCode,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WebColors.PlatformFg,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                    )
                }
            }
            if (zoneId.isNotBlank()) {
                Surface(color = WebColors.Surface3, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        zoneId,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WebColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PricingDialog(
    originName: String,
    targetName: String,
    journey: JourneyItem,
    ageProfile: AgeProfile,
    selectedCdClass: String,
    selectedRjClass: String?,
    onSelectCdClass: (String) -> Unit,
    onSelectRjClass: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.Border),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
        ) {
            Column {
                // Header (.map-modal-header)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.Banknote),
                            contentDescription = null,
                            tint = WebColors.Accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                tr("Jízdné: $originName → $targetName", "Fares: $originName → $targetName"),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextPrimary
                            )
                            Text(
                                "${journey.departureTime} – ${journey.arrivalTime} (${formatDuration(journey.durationMinutes)}) • ${ageProfile.label}",
                                fontSize = 12.sp,
                                color = WebColors.TextSecondary
                            )
                        }
                    }

                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(onClick = onDismiss)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(CoolIcons.Close),
                                contentDescription = tr("Zavřít ceník", "Close fares"),
                                tint = WebColors.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = WebColors.Border)

                // Body (.pricing-modal-body)
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    var totalCard = 0.0
                    var totalCash = 0.0
                    var hasAnyComputed = false

                    val ordered = MainScreenViewModel.getOrderedSystems(journey)
                    ordered.forEach { sys ->
                        when (sys) {
                            SystemKey.IREDO -> {
                                val irList = journey.iredoTickets.ifEmpty { listOfNotNull(journey.iredoTariff) }
                                if (irList.isNotEmpty()) {
                                    irList.forEachIndexed { idx, ir ->
                                        val base = ir.fares.find { "plná" in it.tariffName.lowercase() || "základní" in it.tariffName.lowercase() }
                                            ?: ir.fares.firstOrNull()
                                        val half = ir.fares.find { "50" in it.tariffName.lowercase() || "zlevn" in it.tariffName.lowercase() }
                                        if (base != null) {
                                            hasAnyComputed = true
                                            val cardP = when {
                                                ageProfile.freeAll -> 0.0
                                                ageProfile.halfDiscount -> half?.cardPriceCzk ?: floor(base.cardPriceCzk * 0.5)
                                                else -> base.cardPriceCzk
                                            }
                                            val cashP = when {
                                                ageProfile.freeAll -> 0.0
                                                ageProfile.halfDiscount -> half?.cashPriceCzk ?: floor(base.cashPriceCzk * 0.5)
                                                else -> base.cashPriceCzk
                                            }
                                            val tName = when {
                                                ageProfile.freeAll -> tr("Dítě do 6 let (zdarma)", "Child under 6 (free)")
                                                ageProfile.halfDiscount -> half?.tariffName ?: "Zlevněná 50 % (${ageProfile.label})"
                                                else -> base.tariffName
                                            }
                                            totalCard += cardP
                                            totalCash += cashP
                                            val routePrefix = if (irList.size > 1) "(${idx + 1}/${irList.size}) " else ""
                                            val iredoCtx = LocalContext.current
                                            val iredoInstalled = remember(iredoCtx) {
                                                iredoCtx.packageManager.getLaunchIntentForPackage("cz.oredo.iredo.app") != null
                                            }
                                            var showIredoGuide by remember(ir.fromZoneName, ir.toZoneName) { mutableStateOf(false) }
                                            TicketCard(
                                                sys = SystemKey.IREDO,
                                                priceAnnotated = buildAnnotatedString {
                                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(cardP)) }
                                                    withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) { append(tr(" (BČK / app) • ", " (card / app) • ")) }
                                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(cashP)) }
                                                    withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) { append(tr(" (hotově)", " (cash)")) }
                                                },
                                                routeText = "$routePrefix${ir.fromZoneName} → ${ir.toZoneName}",
                                                leftLabel = tr("Tarif: ", "Tariff: "),
                                                leftValue = tName,
                                                rightLabel = tr("Platnost: ", "Validity: "),
                                                rightValue = "${base.validity} (${ir.tariffUnits} ${tr("jednic", "units")})",
                                                classRow = {
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        FlowRow(
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            Surface(
                                                                color = WebColors.IredoBg,
                                                                shape = RoundedCornerShape(8.dp),
                                                                modifier = Modifier.clickable {
                                                                    val launch = iredoCtx.packageManager.getLaunchIntentForPackage("cz.oredo.iredo.app")
                                                                    if (launch != null) {
                                                                        runCatching { iredoCtx.startActivity(launch) }
                                                                    } else {
                                                                        val marketOk = runCatching {
                                                                            iredoCtx.startActivity(
                                                                                android.content.Intent(
                                                                                    android.content.Intent.ACTION_VIEW,
                                                                                    android.net.Uri.parse("market://details?id=cz.oredo.iredo.app")
                                                                                )
                                                                            )
                                                                        }.isSuccess
                                                                        if (!marketOk) {
                                                                            runCatching {
                                                                                iredoCtx.startActivity(
                                                                                    android.content.Intent(
                                                                                        android.content.Intent.ACTION_VIEW,
                                                                                        android.net.Uri.parse("https://play.google.com/store/apps/details?id=cz.oredo.iredo.app")
                                                                                    )
                                                                                )
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                                ) {
                                                                    Text(
                                                                        if (iredoInstalled) tr("Otevřít aplikaci IREDO", "Open IREDO app")
                                                                        else tr("Stáhnout aplikaci IREDO", "Get IREDO app"),
                                                                        fontSize = 12.5.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = WebColors.IredoFg
                                                                    )
                                                                    Icon(
                                                                        painter = painterResource(CoolIcons.ChevronRight),
                                                                        contentDescription = null,
                                                                        tint = WebColors.IredoFg,
                                                                        modifier = Modifier.size(14.dp)
                                                                    )
                                                                }
                                                            }

                                                            Surface(
                                                                color = WebColors.Surface3,
                                                                border = BorderStroke(1.dp, WebColors.Border),
                                                                shape = RoundedCornerShape(8.dp),
                                                                modifier = Modifier.clickable { showIredoGuide = !showIredoGuide }
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                                ) {
                                                                    Text(
                                                                        tr("Jak koupit jízdenku", "How to buy"),
                                                                        fontSize = 12.5.sp,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        color = WebColors.TextPrimary
                                                                    )
                                                                    Icon(
                                                                        painter = painterResource(if (showIredoGuide) CoolIcons.ChevronUp else CoolIcons.ChevronDown),
                                                                        contentDescription = null,
                                                                        tint = WebColors.TextSecondary,
                                                                        modifier = Modifier.size(14.dp)
                                                                    )
                                                                }
                                                            }
                                                        }

                                                        if (showIredoGuide) {
                                                            Surface(
                                                                color = WebColors.Surface1,
                                                                border = BorderStroke(1.dp, WebColors.Border),
                                                                shape = RoundedCornerShape(8.dp),
                                                                modifier = Modifier.fillMaxWidth()
                                                            ) {
                                                                Column(
                                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                                                ) {
                                                                    Text(
                                                                        tr("Návod ke koupi v aplikaci IREDO:", "How to buy in the IREDO app:"),
                                                                        fontSize = 12.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = WebColors.TextPrimary
                                                                    )
                                                                    Text(
                                                                        tr("1. Otevři aplikaci IREDO a dole klepni na Jízdenky.", "1. Open the IREDO app and tap Tickets at the bottom."),
                                                                        fontSize = 12.sp,
                                                                        color = WebColors.TextSecondary
                                                                    )
                                                                    Text(
                                                                        tr("2. Zvol Koupit jízdenku.", "2. Tap Buy ticket."),
                                                                        fontSize = 12.sp,
                                                                        color = WebColors.TextSecondary
                                                                    )
                                                                    Text(
                                                                        tr(
                                                                            "3. Jako počáteční a cílové místo zadej ${ir.fromZoneName} → ${ir.toZoneName}.",
                                                                            "3. Enter origin and destination: ${ir.fromZoneName} → ${ir.toZoneName}."
                                                                        ),
                                                                        fontSize = 12.sp,
                                                                        color = WebColors.TextSecondary
                                                                    )
                                                                    Text(
                                                                        tr(
                                                                            "4. Vyber tarif ($tName), zaplať a před nástupem jízdenku aktivuj.",
                                                                            "4. Choose tariff ($tName), pay, and activate the ticket before boarding."
                                                                        ),
                                                                        fontSize = 12.sp,
                                                                        color = WebColors.TextSecondary
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    if (irList.size > 1 && !journey.iredoSplitStop.isNullOrBlank()) {
                                        Text(
                                            tr("Rozděleno na ${irList.size} jízdenky IREDO (bod rozdělení: ${journey.iredoSplitStop})", "Split into ${irList.size} IREDO tickets (split stop: ${journey.iredoSplitStop})"),
                                            fontSize = 11.5.sp,
                                            color = WebColors.TextSecondary
                                        )
                                    }
                                } else if (!journey.iredoFromZone.isNullOrBlank() && !journey.iredoToZone.isNullOrBlank()) {
                                    LoadingTicketCard(tr("Načítám jízdenku IREDO (${journey.iredoFromZone} → ${journey.iredoToZone})…", "Loading IREDO fare (${journey.iredoFromZone} → ${journey.iredoToZone})…"))
                                }
                            }

                            SystemKey.PID -> {
                                val pid = journey.pidTariff
                                if (pid != null && pid.fares.isNotEmpty()) {
                                    hasAnyComputed = true
                                    val base = pid.fares.first()
                                    val half = pid.fares.find { "50" in it.tariffName.lowercase() || "zvýhodn" in it.tariffName.lowercase() }
                                    val isFree = ageProfile.freeAll || (pid.isPragueOnly && (ageProfile == AgeProfile.CHILD_12 || ageProfile == AgeProfile.SENIOR))
                                    val appP = when {
                                        isFree -> 0.0
                                        ageProfile.halfDiscount -> half?.appPriceCzk ?: floor(base.appPriceCzk * 0.5)
                                        else -> base.appPriceCzk
                                    }
                                    val paperP = when {
                                        isFree -> 0.0
                                        ageProfile.halfDiscount -> half?.paperPriceCzk ?: floor(base.paperPriceCzk * 0.5)
                                        else -> base.paperPriceCzk
                                    }
                                    val tName = when {
                                        isFree -> "${ageProfile.label} (zdarma)"
                                        ageProfile.halfDiscount -> half?.tariffName ?: "Zvýhodněná 50 % (${ageProfile.label})"
                                        else -> base.tariffName
                                    }
                                    totalCard += appP
                                    totalCash += paperP
                                    TicketCard(
                                        sys = SystemKey.PID,
                                        priceAnnotated = buildAnnotatedString {
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(appP)) }
                                            withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) { append(" (Lítačka) • ") }
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(paperP)) }
                                            withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) { append(tr(" (papírová)", " (paper)")) }
                                        },
                                        routeText = if (pid.isPragueOnly) tr("Praha (P)", "Prague (P)") else "${tr("Pásma", "Zones")} ${pid.zones.joinToString(", ")}",
                                        leftLabel = tr("Tarif: ", "Tariff: "),
                                        leftValue = tName,
                                        rightLabel = tr("Platnost: ", "Validity: "),
                                        rightValue = base.validity
                                    )
                                }
                            }

                            SystemKey.IDS_JMK -> {
                                val jmk = journey.idsJmkTariff
                                if (jmk != null && jmk.fares.isNotEmpty()) {
                                    hasAnyComputed = true
                                    val base = jmk.fares.first()
                                    val p = when {
                                        ageProfile.freeAll -> 0.0
                                        ageProfile.halfDiscount -> floor(base.priceCzk / 2.0)
                                        else -> base.priceCzk
                                    }
                                    val tName = when {
                                        ageProfile.freeAll -> tr("Dítě do 6 let (zdarma)", "Child under 6 (free)")
                                        ageProfile.halfDiscount -> "Zlevněná 50 % (${ageProfile.label})"
                                        else -> base.tariffName
                                    }
                                    totalCard += p
                                    totalCash += p
                                    TicketCard(
                                        sys = SystemKey.IDS_JMK,
                                        priceAnnotated = buildAnnotatedString {
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(p)) }
                                        },
                                        routeText = if (jmk.isBrnoOnly) "Brno (100, 101)" else "Zóny ${jmk.zones.joinToString(", ")}",
                                        leftLabel = "Tarif: ",
                                        leftValue = tName,
                                        rightLabel = "Platnost: ",
                                        rightValue = base.validity
                                    )
                                }
                            }

                            SystemKey.IDOL -> {
                                val idol = journey.idolTariff
                                if (idol != null) {
                                    hasAnyComputed = true
                                    val cardP = when {
                                        ageProfile.freeAll -> 0.0
                                        ageProfile.halfDiscount -> (idol.cardPriceCzk * 0.5).roundToInt().toDouble()
                                        else -> idol.cardPriceCzk
                                    }
                                    val cashP = when {
                                        ageProfile.freeAll -> 0.0
                                        ageProfile.halfDiscount -> (idol.cashPriceCzk * 0.5).roundToInt().toDouble()
                                        else -> idol.cashPriceCzk
                                    }
                                    val tName = when {
                                        ageProfile.freeAll -> tr("Dítě do 6 let (zdarma)", "Child under 6 (free)")
                                        ageProfile.halfDiscount -> "Zlevněná 50 % (${ageProfile.label})"
                                        else -> idol.tariffName
                                    }
                                    totalCard += cardP
                                    totalCash += cashP
                                    TicketCard(
                                        sys = SystemKey.IDOL,
                                        priceAnnotated = buildAnnotatedString {
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(cardP)) }
                                            withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) { append(" (Opuscard / Idolka) • ") }
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(cashP)) }
                                            withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) { append(" (hotově)") }
                                        },
                                        routeText = "${idol.fromZoneName} → ${idol.toZoneName}",
                                        leftLabel = "Tarif: ",
                                        leftValue = tName,
                                        rightLabel = "Platnost: ",
                                        rightValue = "${idol.validity} (${idol.tariffUnits} jednic)"
                                    )
                                } else if (!journey.idolFromZone.isNullOrBlank() && !journey.idolToZone.isNullOrBlank()) {
                                    LoadingTicketCard("Načítám jízdenku IDOL (${journey.idolFromZone} → ${journey.idolToZone})…")
                                }
                            }

                            SystemKey.CD -> {
                                val cd = journey.cdTariff
                                if (cd != null) {
                                    hasAnyComputed = true
                                    val mult = if (selectedCdClass == "1") 1.5 else 1.0
                                    val p = (cd.flexiPriceCzk * mult * ageProfile.cdFactor).roundToInt().toDouble()
                                    val in25 = if (ageProfile.freeAll) 0.0 else (cd.in25PriceCzk * mult * (if (ageProfile.halfDiscount) ageProfile.cdFactor else 1.0)).roundToInt().toDouble()
                                    totalCard += p
                                    totalCash += p
                                    TicketCard(
                                        sys = SystemKey.CD,
                                        priceAnnotated = buildAnnotatedString {
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(p)) }
                                            if (ageProfile == AgeProfile.ADULT) {
                                                withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) {
                                                    append(" (IN 25: ${formatCzk(in25)})")
                                                }
                                            }
                                        },
                                        routeText = "${cd.fromStation} → ${cd.toStation}",
                                        leftLabel = "Tarif: ",
                                        leftValue = "${ageProfile.cdLabel} (${cd.distanceKm} km)",
                                        rightLabel = "Platnost: ",
                                        rightValue = cd.validity,
                                        classRow = {
                                            val cdCtx = LocalContext.current
                                            val mujVlakInstalled = remember(cdCtx) {
                                                cdCtx.packageManager.getLaunchIntentForPackage("cz.cd.mujvlak") != null ||
                                                    cdCtx.packageManager.getLaunchIntentForPackage("cz.cd.mujvlak.an") != null
                                            }
                                            val cdWebUrl = tr(
                                                "https://www.cd.cz/spojeni-a-jizdenka/",
                                                "https://www.cd.cz/en/spojeni-a-jizdenka/"
                                            )
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    tr(
                                                        "Flexi základní tarif • Vázaná jízdenka na cd.cz / v Můj vlak bývá levnější.",
                                                        "Flexi basic fare • Train-bound tickets on cd.cz / Můj vlak are often cheaper."
                                                    ),
                                                    fontSize = 11.5.sp,
                                                    color = WebColors.TextTertiary
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(tr("Třída:", "Class:"), fontSize = 12.sp, color = WebColors.TextSecondary)
                                                    WebSelectField(
                                                        label = null,
                                                        selectedLabel = if (selectedCdClass == "1") tr("1. třída", "1st class") else tr("2. třída", "2nd class"),
                                                        options = listOf("2" to tr("2. třída", "2nd class"), "1" to tr("1. třída", "1st class")),
                                                        onSelect = onSelectCdClass,
                                                        height = 34.dp,
                                                        bgColor = Color(0xFF16181D),
                                                        modifier = Modifier.width(150.dp)
                                                    )
                                                }
                                                Surface(
                                                    color = WebColors.CdBg,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.clickable {
                                                        val launch = cdCtx.packageManager.getLaunchIntentForPackage("cz.cd.mujvlak")
                                                            ?: cdCtx.packageManager.getLaunchIntentForPackage("cz.cd.mujvlak.an")
                                                        if (launch != null) {
                                                            runCatching { cdCtx.startActivity(launch) }
                                                        } else {
                                                            runCatching {
                                                                cdCtx.startActivity(
                                                                    android.content.Intent(
                                                                        android.content.Intent.ACTION_VIEW,
                                                                        android.net.Uri.parse(cdWebUrl)
                                                                    )
                                                                )
                                                            }
                                                        }
                                                    }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            if (mujVlakInstalled) tr("Koupit v aplikaci Můj vlak", "Buy in Můj vlak app")
                                                            else tr("Koupit jízdenku na cd.cz", "Buy ticket on cd.cz"),
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = WebColors.CdFg
                                                        )
                                                        Icon(
                                                            painter = painterResource(CoolIcons.ChevronRight),
                                                            contentDescription = null,
                                                            tint = WebColors.CdFg,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            }

                            SystemKey.REGIOJET -> {
                                val rj = journey.regioJetTariff?.takeIf { journey.regioJetTariffKey == null || journey.regioJetTariffKey == ageProfile.rjTariff }
                                if (rj != null) {
                                    hasAnyComputed = true
                                    val classes = rj.classes
                                    val activeCls = classes.find { it.key == selectedRjClass } ?: classes.firstOrNull()
                                    val p = activeCls?.priceCzk ?: rj.priceFromCzk
                                    totalCard += p
                                    totalCash += p
                                    TicketCard(
                                        sys = SystemKey.REGIOJET,
                                        priceAnnotated = buildAnnotatedString {
                                            if (activeCls != null) {
                                                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(p)) }
                                            } else if (rj.priceToCzk > rj.priceFromCzk) {
                                                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append("od ${formatCzk(rj.priceFromCzk)}") }
                                                withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) { append(" (do ${formatCzk(rj.priceToCzk)})") }
                                            } else {
                                                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(rj.priceFromCzk)) }
                                            }
                                        },
                                        routeText = "${rj.fromStation} → ${rj.toStation}",
                                        leftLabel = "Tarif: ",
                                        leftValue = ageProfile.label,
                                        rightLabel = tr("Spoj: ", "Train: "),
                                        rightValue = "${rj.departureTime} → ${rj.arrivalTime}",
                                        classRow = {
                                            val rjCtx = LocalContext.current
                                            val rjInstalled = remember(rjCtx) {
                                                rjCtx.packageManager.getLaunchIntentForPackage("cz.studentagency.regiojet") != null
                                            }
                                            val rjWebUrl = rj.bookingUrl.ifBlank { "https://regiojet.cz/" }
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                if (classes.isNotEmpty()) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Text(tr("Třída:", "Class:"), fontSize = 12.sp, color = WebColors.TextSecondary)
                                                        WebSelectField(
                                                            label = null,
                                                            selectedLabel = "${activeCls?.name ?: ""} (${formatCzk(p)})",
                                                            options = classes.map { it.key to "${it.name} (${formatCzk(it.priceCzk)})" },
                                                            onSelect = onSelectRjClass,
                                                            height = 34.dp,
                                                            bgColor = Color(0xFF16181D),
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                }
                                                Surface(
                                                    color = WebColors.RjBg,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.clickable {
                                                        val launch = rjCtx.packageManager.getLaunchIntentForPackage("cz.studentagency.regiojet")
                                                        if (launch != null) {
                                                            runCatching { rjCtx.startActivity(launch) }
                                                        } else {
                                                            runCatching {
                                                                rjCtx.startActivity(
                                                                    android.content.Intent(
                                                                        android.content.Intent.ACTION_VIEW,
                                                                        android.net.Uri.parse(rjWebUrl)
                                                                    )
                                                                )
                                                            }
                                                        }
                                                    }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            if (rjInstalled) tr("Koupit v aplikaci RegioJet", "Buy in RegioJet app")
                                                            else tr("Koupit jízdenku na regiojet.cz", "Buy ticket on regiojet.cz"),
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = WebColors.RjFg
                                                        )
                                                        Icon(
                                                            painter = painterResource(CoolIcons.ChevronRight),
                                                            contentDescription = null,
                                                            tint = WebColors.RjFg,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    )
                                } else if (journey.regioJetQuery != null) {
                                    LoadingTicketCard("Načítám jízdenku RegioJet (${journey.regioJetQuery.fromName} → ${journey.regioJetQuery.toName})…")
                                }
                            }

                            SystemKey.FLIXBUS -> {
                                val flix = journey.flixBusTariff
                                if (flix != null) {
                                    val isFull = flix.status == "full"
                                    if (!isFull && flix.currency == "CZK") {
                                        hasAnyComputed = true
                                        totalCard += flix.price
                                        totalCash += flix.price
                                    }
                                    val flixCtx = LocalContext.current
                                    val feeStr = when (flix.currency) {
                                        "CZK" -> "${kotlin.math.round(flix.priceWithFee).toInt()} Kč"
                                        "EUR" -> String.format(java.util.Locale.GERMANY, "%.2f €", flix.priceWithFee)
                                        "CHF" -> String.format(java.util.Locale.US, "CHF %.2f", flix.priceWithFee)
                                        "DKK" -> "${kotlin.math.round(flix.priceWithFee).toInt()} kr"
                                        else -> "${flix.priceWithFee} ${flix.currency}"
                                    }
                                    TicketCard(
                                        sys = SystemKey.FLIXBUS,
                                        priceAnnotated = buildAnnotatedString {
                                            if (isFull) {
                                                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.ObRed)) {
                                                    append(tr("Vyprodáno", "Sold out"))
                                                }
                                            } else {
                                                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) {
                                                    append(flix.displayPrice)
                                                }
                                                if (flix.priceWithFee > flix.price) {
                                                    withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) {
                                                        append(tr(" (vč. poplatku $feeStr)", " (incl. fee $feeStr)"))
                                                    }
                                                }
                                            }
                                        },
                                        routeText = "${flix.fromCity} → ${flix.toCity}",
                                        leftLabel = tr("Tarif: ", "Fare: "),
                                        leftValue = tr("Dynamická živá cena (1 dospělý)", "Dynamic live fare (1 adult)"),
                                        rightLabel = tr("Spoj: ", "Ride: "),
                                        rightValue = "${flix.departureTime} → ${flix.arrivalTime}",
                                        classRow = {
                                            val flixInstalled = remember(flixCtx) {
                                                flixCtx.packageManager.getLaunchIntentForPackage("de.flixbus.app") != null
                                            }
                                            val flixWebUrl = flix.bookingUrl.ifBlank { "https://www.flixbus.cz/" }
                                            Surface(
                                                color = WebColors.Success,
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.clickable {
                                                    if (flixInstalled) {
                                                        val deepOk = flix.bookingUrl.isNotBlank() && runCatching {
                                                            flixCtx.startActivity(
                                                                android.content.Intent(
                                                                    android.content.Intent.ACTION_VIEW,
                                                                    android.net.Uri.parse(flix.bookingUrl)
                                                                ).setPackage("de.flixbus.app")
                                                            )
                                                        }.isSuccess
                                                        if (!deepOk) {
                                                            val launch = flixCtx.packageManager.getLaunchIntentForPackage("de.flixbus.app")
                                                            if (launch != null) runCatching { flixCtx.startActivity(launch) }
                                                        }
                                                    } else {
                                                        runCatching {
                                                            flixCtx.startActivity(
                                                                android.content.Intent(
                                                                    android.content.Intent.ACTION_VIEW,
                                                                    android.net.Uri.parse(flixWebUrl)
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        if (flixInstalled) tr("Koupit v aplikaci FlixBus", "Buy in FlixBus app")
                                                        else tr("Koupit jízdenku na flixbus.cz", "Buy ticket on flixbus.cz"),
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.Black
                                                    )
                                                    Icon(
                                                        painter = painterResource(CoolIcons.ChevronRight),
                                                        contentDescription = null,
                                                        tint = Color.Black,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                    )
                                }
                            }

                            SystemKey.MHD_TRUTNOV -> {
                                val mt = journey.mhdTrutnovTariff
                                if (mt != null) {
                                    hasAnyComputed = true
                                    val cardP = when {
                                        ageProfile.freeAll -> 0.0
                                        ageProfile == AgeProfile.CHILD_12 -> mt.childCardPriceCzk
                                        else -> mt.cardPriceCzk
                                    }
                                    val cashP = when {
                                        ageProfile.freeAll -> 0.0
                                        ageProfile == AgeProfile.CHILD_12 -> mt.childCashPriceCzk
                                        else -> mt.cashPriceCzk
                                    }
                                    val tLabel = when {
                                        ageProfile.freeAll -> tr("Dítě do 6 let (zdarma)", "Child under 6 (free)")
                                        ageProfile == AgeProfile.CHILD_12 -> tr("Děti 6–15 let (50 %)", "Child 6–15 (50%)")
                                        ageProfile == AgeProfile.SENIOR -> tr("Základní 15+ (senioři 70+ zdarma)", "Standard 15+ (70+ free)")
                                        else -> tr("Základní (15+ let)", "Standard (15+)")
                                    }
                                    totalCard += cardP
                                    totalCash += cashP
                                    val zoneShortCs = if (mt.zone == 1) "I. pásmo" else "II. pásmo"
                                    val zoneShortEn = if (mt.zone == 1) "Zone I (I. pásmo)" else "Zone II (II. pásmo)"
                                    TicketCard(
                                        sys = SystemKey.MHD_TRUTNOV,
                                        priceAnnotated = buildAnnotatedString {
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(cardP)) }
                                            withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) { append(tr(" (karta / IREDO) | ", " (card / IREDO) | ")) }
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(formatCzk(cashP)) }
                                            withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) { append(tr(" (hotově)", " (cash)")) }
                                        },
                                        routeText = mt.zoneLabel.ifBlank { zoneShortCs },
                                        leftLabel = tr("Tarif: ", "Tariff: "),
                                        leftValue = tLabel,
                                        rightLabel = tr("Platnost: ", "Validity: "),
                                        rightValue = "${mt.validity} (${mt.stopsCount} ${tr("zast.", "stops")})",
                                        classRow = {
                                            Surface(
                                                color = WebColors.Surface2,
                                                border = BorderStroke(1.dp, WebColors.Border),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        tr("Jak koupit v autobuse:", "How to buy on the bus:"),
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = WebColors.TextPrimary
                                                    )
                                                    Text(
                                                        tr(
                                                            "Na terminálu v autobuse vyberte $zoneShortCs a přiložte platební kartu nebo IREDO kartu. Hotově koupíte jízdenku u řidiče (${formatCzk(cashP)}).",
                                                            "Select $zoneShortEn on the bus terminal and tap your bank card or IREDO card. Cash tickets are sold by the driver (${formatCzk(cashP)})."
                                                        ),
                                                        fontSize = 12.sp,
                                                        color = WebColors.TextSecondary
                                                    )
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Combined summary card (.pricing-summary-card)
                    if (hasAnyComputed) {
                        Surface(
                            color = WebColors.SummaryBg,
                            border = BorderStroke(1.dp, WebColors.SummaryBorder),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("Celkem za cestu", fontSize = 13.sp, color = WebColors.TextSecondary)
                                    Text(
                                        buildAnnotatedString {
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary, fontSize = 16.sp)) {
                                                append(formatCzk(totalCard))
                                            }
                                            withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) {
                                                append(" (karta / app) • ")
                                            }
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary, fontSize = 16.sp)) {
                                                append(formatCzk(totalCash))
                                            }
                                            withStyle(SpanStyle(color = WebColors.TextSecondary, fontSize = 12.sp)) {
                                                append(" (hotově / papírová)")
                                            }
                                        }
                                    )
                                }
                                if (!journey.tariffSplitStop.isNullOrBlank()) {
                                    Text(
                                        buildAnnotatedString {
                                            withStyle(SpanStyle(color = WebColors.TextSecondary)) { append("Přestupní bod IREDO ↔ PID: ") }
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(journey.tariffSplitStop) }
                                        },
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TicketCard(
    sys: SystemKey,
    priceAnnotated: androidx.compose.ui.text.AnnotatedString,
    routeText: String,
    leftLabel: String,
    leftValue: String,
    rightLabel: String,
    rightValue: String,
    classRow: (@Composable () -> Unit)? = null
) {
    Surface(
        color = WebColors.Surface2,
        border = BorderStroke(1.dp, WebColors.Border),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SystemPill(sys)
                Text(priceAnnotated, fontSize = 15.sp)
            }
            Text(routeText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = WebColors.TextPrimary)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = WebColors.TextSecondary)) { append(leftLabel) }
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(leftValue) }
                    },
                    fontSize = 13.sp
                )
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = WebColors.TextSecondary)) { append(rightLabel) }
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)) { append(rightValue) }
                    },
                    fontSize = 13.sp
                )
            }
            if (classRow != null) {
                classRow()
            }
        }
    }
}

@Composable
private fun LoadingTicketCard(text: String) {
    val pulse = rememberInfiniteTransition(label = "ticketSkel")
    val alpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse),
        label = "ticketSkelAlpha"
    )
    Surface(
        color = WebColors.Surface2,
        border = BorderStroke(1.dp, WebColors.Border),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(64.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(WebColors.Surface3.copy(alpha = alpha))
                )
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(WebColors.Surface3.copy(alpha = alpha))
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(WebColors.Surface3.copy(alpha = alpha))
            )
            Text(
                text,
                fontSize = 11.5.sp,
                color = WebColors.TextTertiary
            )
        }
    }
}

@Composable
internal fun OpenTransitDateTimeDialog(
    currentIso: String,
    is24Hour: Boolean,
    showModeToggle: Boolean,
    mode: String,
    onModeChange: (String) -> Unit,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isoFmt = remember { SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US) }
    val initialCal = remember(currentIso) {
        Calendar.getInstance().apply {
            time = runCatching { isoFmt.parse(currentIso) }.getOrNull() ?: Date()
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }
    val todayCal = remember { Calendar.getInstance() }
    val todayYear = todayCal.get(Calendar.YEAR)
    val todayMonth = todayCal.get(Calendar.MONTH)
    val todayDay = todayCal.get(Calendar.DAY_OF_MONTH)

    var selYear by remember { mutableIntStateOf(initialCal.get(Calendar.YEAR)) }
    var selMonth by remember { mutableIntStateOf(initialCal.get(Calendar.MONTH)) }
    var selDay by remember { mutableIntStateOf(initialCal.get(Calendar.DAY_OF_MONTH)) }
    var selHour24 by remember { mutableIntStateOf(initialCal.get(Calendar.HOUR_OF_DAY)) }
    var selMinute by remember { mutableIntStateOf(initialCal.get(Calendar.MINUTE)) }

    var viewYear by remember { mutableIntStateOf(selYear) }
    var viewMonth by remember { mutableIntStateOf(selMonth) }

    val isEnDialog = LocalIsEnglish.current
    val monthNames = remember(isEnDialog) {
        if (isEnDialog) listOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        ) else listOf(
            "Leden", "Únor", "Březen", "Duben", "Květen", "Červen",
            "Červenec", "Srpen", "Září", "Říjen", "Listopad", "Prosinec"
        )
    }
    val weekDays = remember(isEnDialog) {
        if (isEnDialog) listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
        else listOf("Po", "Út", "St", "Čt", "Pá", "So", "Ne")
    }

    fun applyCalendar(cal: Calendar) {
        selYear = cal.get(Calendar.YEAR)
        selMonth = cal.get(Calendar.MONTH)
        selDay = cal.get(Calendar.DAY_OF_MONTH)
        selHour24 = cal.get(Calendar.HOUR_OF_DAY)
        selMinute = cal.get(Calendar.MINUTE)
        viewYear = selYear
        viewMonth = selMonth
    }

    fun formatPreviewTime(): String {
        return if (is24Hour) {
            String.format(Locale.US, "%02d:%02d", selHour24, selMinute)
        } else {
            val h12 = when (val h = selHour24 % 12) {
                0 -> 12
                else -> h
            }
            val amPm = if (selHour24 < 12) "AM" else "PM"
            String.format(Locale.US, "%d:%02d %s", h12, selMinute, amPm)
        }
    }

    // Build calendar cells for viewYear / viewMonth (Monday-first)
    val monthCells = remember(viewYear, viewMonth) {
        val c = Calendar.getInstance().apply {
            set(viewYear, viewMonth, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val daysInMonth = c.getActualMaximum(Calendar.DAY_OF_MONTH)
        // Calendar.MONDAY == 2 .. Calendar.SUNDAY == 1 -> map to 0..6
        val firstDow = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val list = mutableListOf<Int?>()
        repeat(firstDow) { list.add(null) }
        for (d in 1..daysInMonth) list.add(d)
        while (list.size % 7 != 0) list.add(null)
        list
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.Border),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header: Title + Selected Preview Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.CalendarClock),
                            contentDescription = null,
                            tint = WebColors.Accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            tr("Datum a čas", "Date & time"),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = WebColors.TextPrimary
                        )
                    }
                    Surface(
                        color = Color(0x220099FF),
                        border = BorderStroke(1.dp, WebColors.AccentBorder),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "${selDay}. ${selMonth + 1}. • ${formatPreviewTime()}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.AccentLight,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }

                // Optional Odjezd / Příjezd toggle
                if (showModeToggle) {
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().padding(3.dp)) {
                            listOf("depart" to tr("Odjezd", "Departure"), "arrive" to tr("Příjezd", "Arrival")).forEach { (key, label) ->
                                val active = mode == key
                                Surface(
                                    color = if (active) WebColors.Accent else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onModeChange(key) }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 7.dp)
                                    ) {
                                        Text(
                                            label,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (active) Color.White else WebColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick shortcuts row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val quickActions = listOf(
                        tr("Nyní", "Now") to { applyCalendar(Calendar.getInstance()) },
                        "+15m" to {
                            applyCalendar(Calendar.getInstance().apply { add(Calendar.MINUTE, 15) })
                        },
                        "+30m" to {
                            applyCalendar(Calendar.getInstance().apply { add(Calendar.MINUTE, 30) })
                        },
                        tr("Zítra", "Tomorrow") to {
                            val c = Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, 1)
                                set(Calendar.HOUR_OF_DAY, selHour24)
                                set(Calendar.MINUTE, selMinute)
                            }
                            applyCalendar(c)
                        }
                    )
                    quickActions.forEach { (label, action) ->
                        Surface(
                            color = WebColors.Surface2,
                            border = BorderStroke(1.dp, WebColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClick = action)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 6.dp)
                            ) {
                                Text(
                                    label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WebColors.TextSecondary
                                )
                            }
                        }
                    }
                }

                // Calendar card
                Surface(
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Month switcher
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                color = WebColors.Surface3,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .size(32.dp)
                                    .clickable {
                                        if (viewMonth == 0) {
                                            viewMonth = 11
                                            viewYear -= 1
                                        } else {
                                            viewMonth -= 1
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(CoolIcons.ArrowLeft),
                                        contentDescription = tr("Předchozí měsíc", "Previous month"),
                                        tint = WebColors.TextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                "${monthNames[viewMonth]} $viewYear",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextPrimary
                            )
                            Surface(
                                color = WebColors.Surface3,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .size(32.dp)
                                    .clickable {
                                        if (viewMonth == 11) {
                                            viewMonth = 0
                                            viewYear += 1
                                        } else {
                                            viewMonth += 1
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(CoolIcons.ChevronRight),
                                        contentDescription = tr("Další měsíc", "Next month"),
                                        tint = WebColors.TextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        // Weekday headers
                        Row(modifier = Modifier.fillMaxWidth()) {
                            weekDays.forEach { d ->
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.weight(1f).padding(vertical = 2.dp)
                                ) {
                                    Text(
                                        d,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = WebColors.TextTertiary
                                    )
                                }
                            }
                        }

                        // Day grid rows
                        monthCells.chunked(7).forEach { week ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                week.forEach { day ->
                                    if (day == null) {
                                        Spacer(Modifier.weight(1f).height(34.dp))
                                    } else {
                                        val isSelected = viewYear == selYear && viewMonth == selMonth && day == selDay
                                        val isToday = viewYear == todayYear && viewMonth == todayMonth && day == todayDay
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(34.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (isSelected) WebColors.Accent else Color.Transparent)
                                                .then(
                                                    if (!isSelected && isToday) {
                                                        Modifier.border(1.dp, WebColors.Accent, RoundedCornerShape(10.dp))
                                                    } else Modifier
                                                )
                                                .clickable {
                                                    selYear = viewYear
                                                    selMonth = viewMonth
                                                    selDay = day
                                                }
                                        ) {
                                            Text(
                                                text = day.toString(),
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
                                                color = when {
                                                    isSelected -> Color.White
                                                    isToday -> WebColors.AccentLight
                                                    else -> WebColors.TextPrimary
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Time stepper card (respects system 12h / 24h)
                Surface(
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Hour stepper
                            val displayHour = if (is24Hour) {
                                String.format(Locale.US, "%02d", selHour24)
                            } else {
                                val h12 = selHour24 % 12
                                String.format(Locale.US, "%02d", if (h12 == 0) 12 else h12)
                            }
                            TimeUnitStepper(
                                value = displayHour,
                                label = tr("Hodiny", "Hours"),
                                onIncrement = { selHour24 = (selHour24 + 1) % 24 },
                                onDecrement = { selHour24 = (selHour24 + 23) % 24 }
                            )

                            Text(
                                ":",
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                color = WebColors.TextSecondary,
                                modifier = Modifier.padding(bottom = 14.dp)
                            )

                            // Minute stepper
                            TimeUnitStepper(
                                value = String.format(Locale.US, "%02d", selMinute),
                                label = tr("Minuty", "Minutes"),
                                onIncrement = { selMinute = (selMinute + 1) % 60 },
                                onDecrement = { selMinute = (selMinute + 59) % 60 }
                            )

                            // AM / PM toggle when system is in 12-hour format
                            if (!is24Hour) {
                                val isPm = selHour24 >= 12
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(start = 4.dp, bottom = 14.dp)
                                ) {
                                    listOf(false to "AM", true to "PM").forEach { (pmFlag, text) ->
                                        val active = isPm == pmFlag
                                        Surface(
                                            color = if (active) WebColors.Accent else WebColors.Surface3,
                                            border = BorderStroke(1.dp, if (active) WebColors.Accent else WebColors.Border),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .width(48.dp)
                                                .height(34.dp)
                                                .clickable {
                                                    if (pmFlag && selHour24 < 12) selHour24 += 12
                                                    else if (!pmFlag && selHour24 >= 12) selHour24 -= 12
                                                }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (active) Color.White else WebColors.TextSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Quick minute pills (:00, :15, :30, :45)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0, 15, 30, 45).forEach { m ->
                                val active = selMinute == m
                                Surface(
                                    color = if (active) Color(0x280099FF) else WebColors.Surface3,
                                    border = BorderStroke(1.dp, if (active) WebColors.Accent else WebColors.Border),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { selMinute = m }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 5.dp)
                                    ) {
                                        Text(
                                            String.format(Locale.US, ":%02d", m),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (active) WebColors.AccentLight else WebColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clickable(onClick = onDismiss)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                tr("Zrušit", "Cancel"),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextSecondary
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val picked = Calendar.getInstance().apply {
                                set(selYear, selMonth, selDay, selHour24, selMinute, 0)
                                set(Calendar.MILLISECOND, 0)
                            }
                            onConfirm(isoFmt.format(picked.time))
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WebColors.Accent,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                    ) {
                        Text(
                            tr("Potvrdit", "Confirm"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeUnitStepper(
    value: String,
    label: String,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            color = WebColors.Surface3,
            border = BorderStroke(1.dp, WebColors.Border),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .width(68.dp)
                .height(30.dp)
                .clickable(onClick = onIncrement)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(CoolIcons.ChevronUp),
                    contentDescription = tr("Přidat", "Increase"),
                    tint = WebColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.AccentBorder),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .width(68.dp)
                .height(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    value,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = WebColors.TextPrimary
                )
            }
        }
        Surface(
            color = WebColors.Surface3,
            border = BorderStroke(1.dp, WebColors.Border),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .width(68.dp)
                .height(30.dp)
                .clickable(onClick = onDecrement)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(CoolIcons.ChevronDown),
                    contentDescription = tr("Ubrat", "Decrease"),
                    tint = WebColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Text(
            label,
            fontSize = 10.5.sp,
            color = WebColors.TextTertiary
        )
    }
}

internal fun formatDisplayDateTime(iso: String, is24Hour: Boolean = true): String {
    val inFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
    val pattern = if (is24Hour) "dd. MM. yyyy  HH:mm" else "dd. MM. yyyy  h:mm a"
    val outFmt = SimpleDateFormat(pattern, if (is24Hour) Locale.forLanguageTag("cs-CZ") else Locale.US)
    val d = runCatching { inFmt.parse(iso) }.getOrNull() ?: return iso
    return outFmt.format(d)
}

internal fun metroLineColor(routeType: Int, line: String, agencyName: String): Color? {
    if (routeType != 1 && routeType != 401) return null
    val raw = line.trim().removePrefix("Metro ").removePrefix("metro ").uppercase()
    val isRet = agencyName.contains("RET", ignoreCase = true)
    return when (raw) {
        // Amsterdam GVB (OpenBlue Spectrum)
        "50" -> WebColors.ObGreen
        "51" -> WebColors.ObOrange
        "52" -> WebColors.ObSky
        "53" -> WebColors.ObRed
        "54" -> WebColors.ObYellow
        // Rotterdam RET & Prague DPP (OpenBlue Spectrum)
        "A" -> WebColors.ObGreen
        "B" -> WebColors.ObYellow
        "C" -> WebColors.ObRed
        "D" -> WebColors.ObSky
        "E" -> WebColors.ObBlue
        else -> null
    }
}

internal fun pragueMetroColor(trip: TripInfo?): Color? {
    if (trip == null) return null
    return metroLineColor(trip.routeType, trip.routeShortName.ifBlank { trip.shortName }, trip.agencyName)
}

internal fun tripIconFor(trip: TripInfo?): Int = when (trip?.routeType) {
    0, in 900..999 -> CoolIcons.Tram
    1, in 400..405 -> CoolIcons.Subway
    2, in 100..199 -> CoolIcons.Train
    3, 11, in 200..299, in 700..800 -> CoolIcons.Bus
    else -> CoolIcons.Bus
}

internal fun formatTripLabel(trip: TripInfo?): String {
    if (trip == null) return trStatic("Spoj", "Trip")
    val rt = trip.routeType
    return when {
        rt == 2 || rt in 100..199 -> {
            val rsn = trip.routeShortName.trim()
            val sn  = trip.shortName.trim()
            when {
                rsn.isNotBlank() && sn.isNotBlank() -> {
                    val rsnLow = rsn.lowercase()
                    val snLow  = sn.lowercase()
                    when {
                        snLow == rsnLow || snLow.startsWith("$rsnLow ") -> sn
                        rsnLow.startsWith("$snLow ") -> rsn
                        else -> {
                            val rParts = rsn.split(Regex("\\s+"))
                            val sParts = sn.split(Regex("\\s+"))
                            if (rParts.size > 1 && sParts.size > 1 && rParts[0].equals(sParts[0], ignoreCase = true)) {
                                "$sn ${rParts.drop(1).joinToString(" ")}"
                            } else {
                                "$rsn $sn"
                            }
                        }
                    }
                }
                else -> sn.ifBlank { rsn.ifBlank { trip.routeId.ifBlank { trStatic("Vlak", "Train") } } }
            }
        }
        else -> {
            val prefix = when {
                rt == 0 || rt in 900..999 -> "Tram "
                rt == 1 || rt in 400..405 -> "Metro "
                rt == 11 || rt == 800 -> trStatic("Trolejbus ", "Trolleybus ")
                rt == 3 || rt in 200..299 || rt in 700..799 -> "Bus "
                else -> ""
            }
            val num = trip.routeShortName.ifBlank { trip.shortName.ifBlank { trip.routeId } }
            if (num.isNotBlank()) "$prefix$num" else trStatic("Spoj", "Trip")
        }
    }
}

internal fun formatDuration(minutes: Int): String = formatDurationLocalized(minutes)

private fun formatCzk(value: Double): String {
    return String.format(Locale.forLanguageTag("cs-CZ"), "%.2f Kč", value)
}


@Composable
private fun MainBottomNavBar(
    activeTab: Int,
    planLegsCount: Int,
    hasActiveTrip: Boolean,
    onSelectTab: (Int) -> Unit
) {
    Surface(
        color = WebColors.MainBg,
        border = BorderStroke(1.dp, WebColors.BorderStrong),
        shape = RoundedCornerShape(0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        val items = buildList {
            add(Triple(0, tr("Vyhledat", "Search"), CoolIcons.Search))
            add(Triple(1, tr("Plánovač", "Plan"), CoolIcons.Route))
            add(Triple(3, tr("Mapa", "Map"), CoolIcons.Map))
            add(Triple(4, tr("Jízdenky", "Tickets"), CoolIcons.Ticket))
            if (hasActiveTrip) add(Triple(2, tr("Aktuální", "Live"), CoolIcons.Train))
        }
        val selectedPos = items.indexOfFirst { it.first == activeTab }.coerceAtLeast(0)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            val gap = 6.dp
            val slotWidth = (maxWidth - gap * (items.size - 1)) / items.size
            val pillOffset by animateDpAsState(
                targetValue = (slotWidth + gap) * selectedPos,
                animationSpec = spring(dampingRatio = 0.76f, stiffness = 440f),
                label = "bottomNavPillOffset"
            )
            // Apple sliding highlight pill
            Box(
                modifier = Modifier
                    .offset(x = pillOffset)
                    .width(slotWidth)
                    .height(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(WebColors.Accent)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { (idx, label, iconRes) ->
                    val selected = activeTab == idx
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.12f else 1f,
                        animationSpec = AppleMotion.TabBounceSpec,
                        label = "tabIconScale"
                    )
                    val tintColor by animateColorAsState(
                        targetValue = if (selected) Color.White else WebColors.TextSecondary,
                        animationSpec = tween(200),
                        label = "tabTint"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .applePressable(pressedScale = 0.92f) { onSelectTab(idx) }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 2.dp)
                        ) {
                            if (idx == 2) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .graphicsLayer { scaleX = iconScale; scaleY = iconScale }
                                        .clip(CircleShape)
                                        .background(Color(0xFF00FF66))
                                )
                            } else {
                                Icon(
                                    painter = painterResource(iconRes),
                                    contentDescription = label,
                                    tint = tintColor,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer { scaleX = iconScale; scaleY = iconScale }
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                if (idx == 1 && planLegsCount > 0) "$label ($planLegsCount)" else label,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = tintColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
