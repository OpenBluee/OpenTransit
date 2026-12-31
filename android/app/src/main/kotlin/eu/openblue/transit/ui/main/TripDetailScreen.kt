package eu.openblue.transit.ui.main

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import eu.openblue.transit.data.TripReportItem
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.geometry.Offset
import eu.openblue.transit.data.LegItem
import eu.openblue.transit.data.NadSectionItem
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.StopItem
import eu.openblue.transit.data.TripExtraInfo
import eu.openblue.transit.data.TripStopItem
import eu.openblue.transit.service.AlightingAlarmController
import eu.openblue.transit.service.LiveTrackingStatus
import eu.openblue.transit.service.TrackedStop
import eu.openblue.transit.service.TrackedTripPayload
import eu.openblue.transit.service.TripTrackingController
import androidx.compose.ui.res.painterResource
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.LocalIsEnglish
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr
import eu.openblue.transit.ui.theme.trStatic
import kotlinx.coroutines.delay
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripDetailScreen(
    leg: LegItem,
    baseDateStr: String,
    nowMillis: Long,
    isLoadingStops: Boolean,
    tripStops: List<TripStopItem>?,
    onBack: () -> Unit,
    onOpenConnectionInfo: (eu.openblue.transit.data.TripInfo) -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val trip = leg.trip
    val tripIcon = tripIconFor(trip)
    val lineLabel = formatTripLabel(trip)
    val metroColor = pragueMetroColor(trip)
    val lineAccent = metroColor ?: WebColors.Accent
    val trackingKey = "${baseDateStr}:${trip?.tripId ?: -1}:${leg.departureStop.index}:${leg.arrivalStop.index}:${leg.departureTime}"

    val activeTracked by TripTrackingController.activeTrip.collectAsState()
    val trackingStatus by TripTrackingController.status.collectAsState()
    val isTrackingThisTrip = activeTracked?.trackingKey == trackingKey

    var permissionDeniedHint by remember { mutableStateOf(false) }

    val isRailTrip = trip != null && (trip.routeType == 2 || trip.routeType in 100..199)
    var tripExtraInfo by remember(trip?.tripId) { mutableStateOf<TripExtraInfo?>(null) }
    var loadingTripExtra by remember(trip?.tripId) { mutableStateOf(isRailTrip && (trip?.tripId ?: -1L) >= 0L) }
    LaunchedEffect(trip?.tripId, ActiveCountryState.code) {
        val tid = trip?.tripId ?: -1L
        if (tid >= 0L) {
            tripExtraInfo = runCatching {
                OpenTransitApi().apply { countryCode = ActiveCountryState.code }.getTripInfo(tid)
            }.getOrNull()
        }
        loadingTripExtra = false
    }

    // 1-second ticker while tracking this trip so the UI countdown matches the notification live
    var liveSecNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isTrackingThisTrip) {
        if (isTrackingThisTrip) {
            while (true) {
                liveSecNow = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val effectiveNow = if (isTrackingThisTrip) liveSecNow else nowMillis
    val effectiveDelaySec = if (isTrackingThisTrip) {
        trackingStatus.delaySeconds ?: trip?.liveDelaySeconds ?: 0
    } else {
        trip?.liveDelaySeconds ?: 0
    }
    val delayAdjustedNow = effectiveNow - (effectiveDelaySec * 1000L)

    // When opened from Live Map, leg has blank times & dummy stops — populate from full tripStops once loaded
    val effectiveDepTime = remember(leg.departureTime, tripStops) {
        leg.departureTime.ifBlank { tripStops?.firstOrNull()?.time ?: "" }
    }
    val effectiveArrTime = remember(leg.arrivalTime, tripStops) {
        leg.arrivalTime.ifBlank { tripStops?.lastOrNull()?.time ?: "" }
    }
    val effectiveDepStop = remember(leg.departureStop, tripStops) {
        if (leg.departureStop.index >= 0L) leg.departureStop
        else tripStops?.firstOrNull()?.let { StopItem(it.index, it.name, it.latitude, it.longitude, it.zoneId, it.platformCode) } ?: leg.departureStop
    }
    val effectiveArrStop = remember(leg.arrivalStop, tripStops) {
        if (leg.arrivalStop.index >= 0L) leg.arrivalStop
        else tripStops?.lastOrNull()?.let { StopItem(it.index, it.name, it.latitude, it.longitude, it.zoneId, it.platformCode) } ?: leg.arrivalStop
    }
    val effectiveDurationMinutes = remember(leg.durationMinutes, effectiveDepTime, effectiveArrTime, baseDateStr) {
        if (leg.durationMinutes > 0) leg.durationMinutes
        else {
            val dMs = parseScheduleEpochMs(baseDateStr, effectiveDepTime)
            val aMs = parseScheduleEpochMs(baseDateStr, effectiveArrTime)
            if (dMs != null && aMs != null && aMs >= dMs) ((aMs - dMs) / 60_000L).toInt() else 0
        }
    }

    val legLive = remember(baseDateStr, effectiveDepTime, effectiveArrTime, delayAdjustedNow) {
        computeLivePosition(baseDateStr, listOf(effectiveDepTime, effectiveArrTime), delayAdjustedNow)
    }
    val fullLive = remember(
        baseDateStr,
        tripStops,
        delayAdjustedNow,
        isTrackingThisTrip,
        trackingStatus.gpsActive,
        trackingStatus.isBoarded,
        trackingStatus.activeGeofenceStopIdx,
        trackingStatus.lastReachedStopIdx
    ) {
        if (tripStops.isNullOrEmpty()) return@remember null
        val startPos = tripStops.indexOfFirst { it.index == leg.departureStop.index }
        val endPos = if (startPos >= 0) {
            tripStops.withIndex().indexOfFirst { (i, s) -> i >= startPos && s.index == leg.arrivalStop.index }
        } else -1

        if (isTrackingThisTrip && trackingStatus.gpsActive && trackingStatus.isBoarded && startPos >= 0 && endPos >= startPos) {
            val rideLen = endPos - startPos
            val geoIdx = trackingStatus.activeGeofenceStopIdx
            val reachedIdx = trackingStatus.lastReachedStopIdx
            when {
                geoIdx in 0..rideLen -> LiveStopPosition(
                    isRunning = true,
                    isFinished = false,
                    atStopIndex = (startPos + geoIdx).coerceIn(0, tripStops.lastIndex),
                    betweenIndex = null,
                    fraction = 0f,
                    minutesToNextStop = null
                )
                reachedIdx >= rideLen -> LiveStopPosition(
                    isRunning = true,
                    isFinished = false,
                    atStopIndex = endPos.coerceIn(0, tripStops.lastIndex),
                    betweenIndex = null,
                    fraction = 1f,
                    minutesToNextStop = 0
                )
                reachedIdx in 0 until rideLen -> {
                    val curIdx = (startPos + reachedIdx).coerceIn(0, tripStops.lastIndex - 1)
                    val curMs = parseScheduleEpochMs(baseDateStr, tripStops[curIdx].time)
                    val nxtMs = parseScheduleEpochMs(baseDateStr, tripStops[curIdx + 1].time)
                    val frac = if (curMs != null && nxtMs != null && nxtMs > curMs) {
                        ((delayAdjustedNow - curMs).toFloat() / (nxtMs - curMs).toFloat()).coerceIn(0.15f, 0.9f)
                    } else 0.5f
                    val minLeft = nxtMs?.let { (((it - delayAdjustedNow) / 60_000L).toInt()).coerceAtLeast(0) }
                    LiveStopPosition(
                        isRunning = true,
                        isFinished = false,
                        atStopIndex = null,
                        betweenIndex = curIdx,
                        fraction = frac,
                        minutesToNextStop = minLeft
                    )
                }
                else -> computeLivePosition(baseDateStr, tripStops.map { it.time }, delayAdjustedNow)
            }
        } else {
            computeLivePosition(baseDateStr, tripStops.map { it.time }, delayAdjustedNow)
        }
    }

    fun buildTrackingPayload(): TrackedTripPayload? {
        val depMs = parseScheduleEpochMs(baseDateStr, effectiveDepTime) ?: return null
        val arrMs = parseScheduleEpochMs(baseDateStr, effectiveArrTime) ?: return null
        val boarding = TrackedStop(
            stopIndex = effectiveDepStop.index,
            name = effectiveDepStop.name,
            timeText = effectiveDepTime,
            epochMs = depMs,
            lat = effectiveDepStop.latitude,
            lon = effectiveDepStop.longitude,
            platformCode = effectiveDepStop.platformCode
        )
        val alighting = TrackedStop(
            stopIndex = effectiveArrStop.index,
            name = effectiveArrStop.name,
            timeText = effectiveArrTime,
            epochMs = arrMs,
            lat = effectiveArrStop.latitude,
            lon = effectiveArrStop.longitude,
            platformCode = effectiveArrStop.platformCode
        )

        val rideStops = if (!tripStops.isNullOrEmpty()) {
            val sPos = tripStops.indexOfFirst { it.index == effectiveDepStop.index }
            val ePos = if (sPos >= 0) {
                tripStops.withIndex().indexOfFirst { (i, s) -> i >= sPos && s.index == effectiveArrStop.index }
            } else -1
            if (sPos >= 0 && ePos > sPos) {
                tripStops.subList(sPos, ePos + 1).mapNotNull { st ->
                    val ms = parseScheduleEpochMs(baseDateStr, st.time) ?: return@mapNotNull null
                    TrackedStop(st.index, st.name, st.time, ms, st.latitude, st.longitude, st.platformCode)
                }
            } else listOf(boarding, alighting)
        } else listOf(boarding, alighting)

        return TrackedTripPayload(
            trackingKey = trackingKey,
            tripId = trip?.tripId ?: -1L,
            baseDateStr = baseDateStr,
            lineLabel = lineLabel,
            headsign = trip?.headsign ?: "",
            agencyName = trip?.agencyName ?: "",
            boardingStop = boarding,
            alightingStop = alighting,
            rideStops = if (rideStops.size >= 2) rideStops else listOf(boarding, alighting),
            initialDelaySeconds = trip?.liveDelaySeconds
        )
    }

    // Upgrade active notification with full intermediate stops as soon as tripStops finishes loading
    LaunchedEffect(tripStops, isTrackingThisTrip) {
        if (isTrackingThisTrip && !tripStops.isNullOrEmpty()) {
            buildTrackingPayload()?.let { p ->
                TripTrackingController.updateStopsIfMatching(trackingKey, p.rideStops)
            }
        }
    }

    var bgLaunchTimeMs by remember { mutableLongStateOf(0L) }

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted && System.currentTimeMillis() - bgLaunchTimeMs < 400L) {
            // System suppressed the dialog (previously denied) — open app settings directly
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
            context.startActivity(intent)
        }
    }

    fun startTrackingAndRequestAllTheTime() {
        val payload = buildTrackingPayload() ?: return
        TripTrackingController.startTracking(context, payload)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val hasBg = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (hasFine && !hasBg) {
                bgLaunchTimeMs = System.currentTimeMillis()
                backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        }
    }

    val fgLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        startTrackingAndRequestAllTheTime()
    }

    fun requestLocationAndStart() {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine) {
            fgLocationLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        } else {
            startTrackingAndRequestAllTheTime()
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedHint = false
            requestLocationAndStart()
        } else {
            permissionDeniedHint = true
        }
    }

    fun onToggleTracking() {
        if (isTrackingThisTrip) {
            TripTrackingController.stopTracking(context)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        permissionDeniedHint = false
        requestLocationAndStart()
    }

    val pulseTransition = rememberInfiniteTransition(label = "detailPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Reverse),
        label = "detailPulseAlpha"
    )

    val isVehicleActive = fullLive?.isRunning == true || legLive.isRunning

    Scaffold(
        containerColor = WebColors.MainBg,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WebColors.Surface1)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .size(40.dp)
                            .clickable(onClick = onBack)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(CoolIcons.ArrowLeft),
                                contentDescription = tr("Zpět", "Back"),
                                tint = WebColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Icon(
                        painter = painterResource(tripIcon),
                        contentDescription = null,
                        tint = metroColor ?: if (isVehicleActive) WebColors.Success else WebColors.Accent,
                        modifier = Modifier.size(22.dp)
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                lineLabel,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = WebColors.TextPrimary,
                                maxLines = 1
                            )
                            if (trip != null) {
                                Icon(
                                    painter = painterResource(CoolIcons.CircleInfo),
                                    contentDescription = tr("Informace o spoji", "Service info"),
                                    tint = WebColors.Accent,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onOpenConnectionInfo(trip) }
                                        .padding(2.dp)
                                )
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
                    }

                    if (isVehicleActive) {
                        Surface(
                            color = Color(0x2622C55E),
                            border = BorderStroke(1.dp, Color(0x6622C55E)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(WebColors.Success.copy(alpha = pulseAlpha.coerceAtLeast(0.45f)))
                                )
                                Text(
                                    if (legLive.isRunning) tr("Právě jede", "Running now") else tr("Na cestě", "En route"),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WebColors.Success
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = WebColors.Border)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Alighting sleep alarm card (GPS wake-up 1.2 km before target stop) + Live Arrival Share ("Jedu za tebou")
            var sharingLive by remember { mutableStateOf(false) }
            val liveShareScope = rememberCoroutineScope()
            val liveShareApi = remember { OpenTransitApi() }
            Surface(
                color = WebColors.Surface1,
                border = BorderStroke(1.dp, WebColors.Border),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.RadioTower),
                            contentDescription = null,
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Jedu za tebou (živý odkaz)", "Share live arrival"),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = WebColors.TextPrimary
                            )
                            Text(
                                text = tr("Pošli odkaz se živým příjezdem a zpožděním", "Send a web link with live ETA & delay"),
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = WebColors.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = Color(0xFF10B981),
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.clickable(enabled = !sharingLive) {
                            sharingLive = true
                            liveShareScope.launch {
                                val lineLbl = trip?.routeShortName?.ifBlank { trip.shortName } ?: "Spoj"
                                val shareUrl = runCatching {
                                    liveShareApi.createLiveShare(
                                        country = "cz",
                                        tripId = trip?.tripId ?: -1L,
                                        date = baseDateStr,
                                        line = lineLbl,
                                        headsign = trip?.headsign ?: effectiveArrStop.name,
                                        fromStop = effectiveDepStop.name,
                                        toStop = effectiveArrStop.name,
                                        departureTime = effectiveDepTime,
                                        arrivalTime = effectiveArrTime
                                    )
                                }.getOrNull()
                                sharingLive = false
                                if (shareUrl != null) {
                                    val shareText = "Jedu spojem $lineLbl (${effectiveDepStop.name} -> ${effectiveArrStop.name}, příjezd $effectiveArrTime). Sleduj můj živý příjezd: $shareUrl"
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Sdílet živý příjezd"))
                                }
                            }
                        }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                        ) {
                            if (sharingLive) {
                                CircularProgressIndicator(strokeWidth = 2.dp, color = Color(0xFF052E16), modifier = Modifier.size(13.dp))
                            } else {
                                Text(tr("Sdílet", "Share"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF052E16))
                            }
                        }
                    }
                }
            }

            // Alighting sleep alarm card (configurable GPS wake-up: 2.5 km / 1.2 km / 500 m before target stop)
            val alarmState by AlightingAlarmController.state.collectAsState()
            val thisTripId = trip?.tripId ?: -1L
            val isAlarmActiveHere = alarmState != null && alarmState?.tripId == thisTripId && alarmState?.stopName == effectiveArrStop.name
            val hasValidTargetCoords = effectiveArrStop.latitude != 0.0 || effectiveArrStop.longitude != 0.0
            val alarmPrefs = remember { context.getSharedPreferences("opentransit_prefs", Context.MODE_PRIVATE) }
            var alarmRadiusM by remember { mutableStateOf(alarmPrefs.getInt("alighting_alarm_distance_m", 1200)) }
            val radiusLabel = when {
                alarmRadiusM >= 2000 -> tr("2,5 km", "2.5 km")
                alarmRadiusM >= 1000 -> tr("1,2 km", "1.2 km")
                else -> "500 m"
            }
            if (hasValidTargetCoords) {
                Surface(
                    color = if (isAlarmActiveHere) Color(0xFF14291E) else WebColors.Surface1,
                    border = BorderStroke(1.dp, if (isAlarmActiveHere) Color(0xFF10B981) else WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                painter = painterResource(if (isAlarmActiveHere) CoolIcons.BellRing else CoolIcons.MobileVibrate),
                                contentDescription = null,
                                tint = if (isAlarmActiveHere) Color(0xFF34D399) else WebColors.AccentLight,
                                modifier = Modifier.size(19.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isAlarmActiveHere) {
                                        tr("Hlídání výstupu zapnuto", "Alighting alarm active")
                                    } else {
                                        tr("Hlídání výstupu (usínací budík)", "Alighting wake-up alarm")
                                    },
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WebColors.TextPrimary
                                )
                                val sub = if (isAlarmActiveHere) {
                                    val dm = alarmState?.distanceMeters
                                    val dStr = if (dm != null) {
                                        if (dm >= 1000) String.format(Locale.US, "%.1f km", dm / 1000.0) else "$dm m"
                                    } else tr("čekám na GPS…", "waiting for GPS…")
                                    "${effectiveArrStop.name} • ${tr("Zbývá", "Left")}: $dStr"
                                } else {
                                    tr("Probudí tě $radiusLabel před ${effectiveArrStop.name}", "Wakes you $radiusLabel before ${effectiveArrStop.name}")
                                }
                                Text(
                                    sub,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                    color = WebColors.TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                color = if (isAlarmActiveHere) Color(0xFFDC2626) else WebColors.Accent,
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.clickable {
                                    if (isAlarmActiveHere) {
                                        AlightingAlarmController.stop(context)
                                    } else {
                                        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                        if (!hasFine) {
                                            fgLocationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                                        } else {
                                            val lineLbl = trip?.routeShortName?.ifBlank { trip.shortName } ?: "Spoj"
                                            AlightingAlarmController.start(
                                                context = context,
                                                tripId = thisTripId,
                                                lineName = lineLbl,
                                                stopName = effectiveArrStop.name,
                                                targetLat = effectiveArrStop.latitude,
                                                targetLon = effectiveArrStop.longitude,
                                                radiusMeters = alarmRadiusM
                                            )
                                        }
                                    }
                                }
                            ) {
                                Text(
                                    text = if (isAlarmActiveHere) tr("Vypnout", "Stop") else tr("Zapnout", "Enable"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }

                        // 3-step distance selector: Dřív (2.5 km) / Středně (1.2 km) / Později (500 m)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val presets = listOf(
                                Triple(2500, tr("Dřív", "Earlier"), tr("2,5 km", "2.5 km")),
                                Triple(1200, tr("Středně", "Medium"), tr("1,2 km", "1.2 km")),
                                Triple(500, tr("Později", "Later"), "500 m")
                            )
                            presets.forEach { (meters, lbl, distTxt) ->
                                val selected = alarmRadiusM == meters
                                Surface(
                                    color = if (selected) WebColors.Accent.copy(alpha = 0.22f) else WebColors.Surface2,
                                    border = BorderStroke(1.dp, if (selected) WebColors.Accent else WebColors.Border),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            alarmRadiusM = meters
                                            alarmPrefs.edit().putInt("alighting_alarm_distance_m", meters).apply()
                                            if (isAlarmActiveHere) {
                                                val lineLbl = trip?.routeShortName?.ifBlank { trip.shortName } ?: "Spoj"
                                                AlightingAlarmController.start(
                                                    context = context,
                                                    tripId = thisTripId,
                                                    lineName = lineLbl,
                                                    stopName = effectiveArrStop.name,
                                                    targetLat = effectiveArrStop.latitude,
                                                    targetLon = effectiveArrStop.longitude,
                                                    radiusMeters = meters
                                                )
                                            }
                                        }
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(vertical = 5.dp, horizontal = 4.dp)
                                    ) {
                                        Text(
                                            lbl,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) WebColors.AccentLight else WebColors.TextPrimary,
                                            maxLines = 1
                                        )
                                        Text(
                                            distTxt,
                                            fontSize = 10.sp,
                                            color = WebColors.TextTertiary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Summary header card for this leg
            Surface(
                color = WebColors.Surface1,
                border = BorderStroke(1.dp, if (isVehicleActive || isTrackingThisTrip) Color(0x5522C55E) else WebColors.Border),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(effectiveDepTime.ifBlank { "…" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                            Text("→", fontSize = 16.sp, color = WebColors.TextTertiary)
                            Text(effectiveArrTime.ifBlank { "…" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                        }
                        Surface(color = WebColors.Surface2, shape = RoundedCornerShape(10.dp)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    painter = painterResource(CoolIcons.Clock),
                                    contentDescription = null,
                                    tint = WebColors.TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(formatDuration(effectiveDurationMinutes), fontSize = 13.sp, color = WebColors.TextSecondary)
                            }
                        }
                    }

                    Text(
                        "${effectiveDepStop.name} → ${effectiveArrStop.name}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = WebColors.TextPrimary
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!trip?.agencyName.isNullOrBlank()) {
                            Surface(color = WebColors.Surface2, shape = RoundedCornerShape(10.dp)) {
                                Text(
                                    trip.agencyName,
                                    fontSize = 12.sp,
                                    color = WebColors.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (trip?.liveDelaySeconds != null) {
                            LiveDelayPill(delaySeconds = trip.liveDelaySeconds)
                        }
                        val allDisruptions = remember(trip?.disruptions, tripExtraInfo?.disruptions) {
                            (trip?.disruptions.orEmpty() + tripExtraInfo?.disruptions.orEmpty()).distinctBy { it.id }
                        }
                        if (allDisruptions.any { it.isNad }) {
                            Surface(color = Color(0xFFFF5514), shape = RoundedCornerShape(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(CoolIcons.Bus),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        tr("NAD", "Replacement bus"),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                        if (!tripStops.isNullOrEmpty()) {
                            Surface(color = WebColors.Surface2, shape = RoundedCornerShape(10.dp)) {
                                Text(
                                    tr("${tripStops.size} zastávek celkem", "${tripStops.size} stops total"),
                                    fontSize = 12.sp,
                                    color = WebColors.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (!isVehicleActive && legLive.startsInMinutes != null) {
                            Surface(color = WebColors.AccentBg, shape = RoundedCornerShape(10.dp)) {
                                Text(
                                    tr("Odjezd za ${legLive.startsInMinutes} min", "Departs in ${legLive.startsInMinutes} min"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WebColors.AccentLight,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        } else if (!isVehicleActive && legLive.isFinished) {
                            Surface(color = WebColors.Surface3, shape = RoundedCornerShape(10.dp)) {
                                Text(
                                    tr("Spoj už dojel", "Service finished"),
                                    fontSize = 12.sp,
                                    color = WebColors.TextTertiary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Live countdown banner when tracking OR when vehicle is active
                    if (isTrackingThisTrip && activeTracked != null) {
                        val liveBanner = buildTrackedLiveCountdownBanner(activeTracked!!, trackingStatus, effectiveNow)
                        Surface(
                            color = Color(0x2222C55E),
                            border = BorderStroke(1.dp, Color(0x6622C55E)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(WebColors.Success.copy(alpha = pulseAlpha.coerceAtLeast(0.45f)))
                                    )
                                    Text(
                                        liveBanner,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = WebColors.Success
                                    )
                                }
                                if (trackingStatus.gpsActive) {
                                    val isEn = LocalIsEnglish.current
                                    val gpsLine = buildString {
                                        append(
                                            if (trackingStatus.isBoarded) {
                                                if (isEn) "GPS: Boarded" else "GPS: Nastoupeno"
                                            } else {
                                                if (isEn) "GPS: Waiting to board" else "GPS: Čekám na nástup"
                                            }
                                        )
                                        trackingStatus.delaySeconds?.let { sec ->
                                            val m = (sec / 60.0).roundToInt()
                                            append(" • ")
                                            append(when {
                                                m >= 1 -> if (isEn) "+$m min late" else "+$m min zpoždění"
                                                m <= -1 -> if (isEn) "$m min early" else "$m min náskok"
                                                else -> if (isEn) "on time" else "včas"
                                            })
                                        }
                                        if (trackingStatus.reportsSent > 0) {
                                            append(if (isEn) " • shared (${trackingStatus.reportsSent}×)" else " • sdíleno (${trackingStatus.reportsSent}×)")
                                        }
                                    }
                                    Text(gpsLine, fontSize = 11.5.sp, color = WebColors.TextSecondary)
                                }
                            }
                        }
                    } else if (isVehicleActive) {
                        val statusText = buildCollapsedLiveLabel(tripStops, fullLive, legLive)
                        Surface(
                            color = Color(0x2222C55E),
                            border = BorderStroke(1.dp, Color(0x6622C55E)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(WebColors.Success.copy(alpha = pulseAlpha.coerceAtLeast(0.45f)))
                                )
                                Text(
                                    statusText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WebColors.Success
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = WebColors.Border)

                    // Select / Track trip button -> persistent countdown notification
                    if (isTrackingThisTrip) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                color = WebColors.Surface2,
                                border = BorderStroke(1.dp, WebColors.Accent.copy(alpha = 0.55f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .clickable { TripTrackingController.openChangeExitPicker() }
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Icon(
                                        painter = painterResource(CoolIcons.MapPin),
                                        contentDescription = null,
                                        tint = WebColors.AccentLight,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        tr("Změnit cílovou zastávku", "Change destination stop"),
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = WebColors.TextPrimary
                                    )
                                }
                            }
                            Surface(
                                color = WebColors.DangerBg,
                                border = BorderStroke(1.dp, WebColors.DangerBorder),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .clickable(onClick = ::onToggleTracking)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Icon(
                                        painter = painterResource(CoolIcons.BellOff),
                                        contentDescription = null,
                                        tint = WebColors.DangerText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        tr("Ukončit sledování spoje", "Stop tracking trip"),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = WebColors.DangerText
                                    )
                                }
                            }
                        }
                    } else {
                        Button(
                            onClick = ::onToggleTracking,
                            colors = ButtonDefaults.buttonColors(containerColor = WebColors.Accent, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(42.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.BellRing),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Vybrat spoj (živá notifikace)", "Track trip (live notification)"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }

                    if (permissionDeniedHint) {
                        Text(
                            tr("Pro zobrazení živé notifikace povol oprávnění k oznámením v nastavení telefonu.", "Allow notification permission in system settings to show the live trip notification."),
                            fontSize = 12.sp,
                            color = WebColors.DangerText
                        )
                    }

                    if (isTrackingThisTrip && trackingStatus.eventLog.isNotEmpty()) {
                        HorizontalDivider(color = WebColors.Border)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                tr("LOG GEOFENCŮ (VJEZD / VÝJEZD)", "GEOFENCE LOG (ENTER / EXIT)"),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextTertiary,
                                letterSpacing = 0.5.sp
                            )
                            trackingStatus.eventLog.take(6).forEach { ev ->
                                val tag = when (ev.eventType) {
                                    "enter" -> tr("Vjezd", "Enter")
                                    "pass" -> tr("Průjezd", "Pass")
                                    else -> tr("Výjezd", "Exit")
                                }
                                val dMin = (ev.delaySeconds / 60.0).roundToInt()
                                val dStr = when {
                                    dMin >= 1 -> "+$dMin min"
                                    dMin <= -1 -> "$dMin min"
                                    else -> tr("včas", "on time")
                                }
                                Text(
                                    "${ev.timeText} • $tag: ${ev.stopName} ($dStr)",
                                    fontSize = 11.5.sp,
                                    color = when (ev.eventType) {
                                        "exit" -> WebColors.Success
                                        "pass" -> WebColors.AccentLight
                                        else -> WebColors.TextSecondary
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Full timetable card
            Surface(
                color = WebColors.Surface1,
                border = BorderStroke(1.dp, WebColors.Border),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        tr("JÍZDNÍ ŘÁD SPOJE", "TRIP TIMETABLE"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WebColors.TextSecondary,
                        letterSpacing = 0.5.sp
                    )
                    HorizontalDivider(color = WebColors.Border)

                    if (isLoadingStops && tripStops.isNullOrEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(color = WebColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(10.dp))
                            Text(tr("Načítám zastávky spoje…", "Loading trip stops…"), fontSize = 13.sp, color = WebColors.TextSecondary)
                        }
                    } else if (!tripStops.isNullOrEmpty()) {
                        val startPos = tripStops.indexOfFirst { it.index == leg.departureStop.index }
                        val endPos = if (startPos >= 0) {
                            tripStops.withIndex().indexOfFirst { (i, s) -> i >= startPos && s.index == leg.arrivalStop.index }
                        } else -1

                        val liveStopIdx = fullLive?.atStopIndex ?: fullLive?.betweenIndex ?: -1
                        val allNadSections = remember(trip?.disruptions, tripExtraInfo?.disruptions) {
                            (trip?.disruptions.orEmpty() + tripExtraInfo?.disruptions.orEmpty())
                                .filter { it.isNad }
                                .flatMap { it.nadSections }
                        }
                        val nadSegments = remember(tripStops, allNadSections) {
                            computeNadSegmentIndices(tripStops, allNadSections)
                        }
                        val nadOrange = Color(0xFFFF5514)

                        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            tripStops.forEachIndexed { idx, s ->
                                val kind = when {
                                    startPos >= 0 && endPos >= 0 && (idx < startPos || idx > endPos) -> StopRowKind.DIMMED
                                    startPos >= 0 && endPos >= 0 && idx > startPos && idx < endPos -> StopRowKind.INTERMEDIATE
                                    startPos >= 0 && endPos >= 0 && idx == endPos -> StopRowKind.ARRIVAL
                                    else -> StopRowKind.DEPARTURE
                                }

                                val isRiddenTop = startPos >= 0 && endPos >= 0 && idx > startPos && idx <= endPos
                                val isRiddenBottom = startPos >= 0 && endPos >= 0 && idx >= startPos && idx < endPos
                                val isNadTop = (idx - 1) in nadSegments
                                val isNadBottom = idx in nadSegments

                                val isPassedStop = when {
                                    fullLive?.isFinished == true -> true
                                    fullLive?.isRunning == true && liveStopIdx >= 0 -> idx <= liveStopIdx
                                    else -> false
                                }
                                val topPassed = when {
                                    fullLive?.isFinished == true -> true
                                    fullLive?.isRunning == true && fullLive.atStopIndex != null -> idx <= fullLive.atStopIndex
                                    fullLive?.isRunning == true && fullLive.betweenIndex != null -> idx <= fullLive.betweenIndex
                                    else -> false
                                }
                                val bottomPassed = when {
                                    fullLive?.isFinished == true -> true
                                    fullLive?.isRunning == true && fullLive.atStopIndex != null -> idx < fullLive.atStopIndex
                                    fullLive?.isRunning == true && fullLive.betweenIndex != null -> idx <= fullLive.betweenIndex
                                    else -> false
                                }

                                val topRailColor = when {
                                    isNadTop -> nadOrange
                                    metroColor != null && isRiddenTop -> metroColor.copy(alpha = 0.85f)
                                    topPassed -> WebColors.Success.copy(alpha = if (isRiddenTop) 0.9f else 0.45f)
                                    isRiddenTop -> WebColors.Accent.copy(alpha = 0.65f)
                                    else -> WebColors.Surface3
                                }
                                val bottomRailColor = when {
                                    isNadBottom -> nadOrange
                                    metroColor != null && isRiddenBottom -> metroColor.copy(alpha = 0.85f)
                                    bottomPassed -> WebColors.Success.copy(alpha = if (isRiddenBottom) 0.9f else 0.45f)
                                    isRiddenBottom -> WebColors.Accent.copy(alpha = 0.65f)
                                    else -> WebColors.Surface3
                                }

                                val roleBadge = when {
                                    startPos >= 0 && idx == startPos -> tr("Nástup", "Board")
                                    endPos >= 0 && idx == endPos -> tr("Výstup", "Exit")
                                    else -> null
                                }

                                LegStopRowView(
                                    time = s.time,
                                    name = s.name,
                                    platformCode = s.platformCode,
                                    zoneId = s.zoneId,
                                    latitude = s.latitude,
                                    longitude = s.longitude,
                                    kind = kind,
                                    hasTopRail = idx > 0,
                                    hasBottomRail = idx < tripStops.lastIndex,
                                    topRailColor = topRailColor,
                                    bottomRailColor = bottomRailColor,
                                    isPassed = metroColor == null && isPassedStop,
                                    isVehicleAtStop = fullLive?.isRunning == true && fullLive.atStopIndex == idx,
                                    pulseAlpha = pulseAlpha,
                                    roleBadge = roleBadge,
                                    stopFlags = s.stopFlags,
                                    accentColor = if (isNadTop || isNadBottom) nadOrange else lineAccent,
                                    colorArrivalDot = metroColor != null || isNadTop || isNadBottom
                                )

                                if (isNadBottom && idx < tripStops.lastIndex) {
                                    NadBusSegmentRow(accentColor = nadOrange)
                                }

                                if (fullLive?.isRunning == true && fullLive.betweenIndex == idx && idx < tripStops.lastIndex) {
                                    val nextStop = tripStops[idx + 1]
                                    val etaText = fullLive.minutesToNextStop?.let {
                                        tr("za $it min ${nextStop.name}", "in $it min ${nextStop.name}")
                                    } ?: nextStop.name
                                    LiveVehicleSegmentRow(
                                        fraction = fullLive.fraction,
                                        passedRailColor = metroColor ?: WebColors.Success,
                                        upcomingRailColor = if (isRiddenBottom) lineAccent.copy(alpha = 0.65f) else WebColors.Surface3,
                                        icon = tripIcon,
                                        label = tr("Právě na trase • $etaText", "En route • $etaText"),
                                        pulseAlpha = pulseAlpha
                                    )
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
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
                                roleBadge = tr("Nástup", "Board")
                            )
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
                                roleBadge = tr("Výstup", "Exit")
                            )
                        }
                    }
                }
            }

            // Custom user-authored vehicle layout (takes priority if saved for this bus/connection!)
            val customLayout = tripExtraInfo?.customLayout
            val composition = tripExtraInfo?.composition
            if (customLayout != null) {
                CustomLayoutCard(
                    layout = customLayout,
                    direction = trip?.headsign ?: ""
                )
            } else if (composition != null) {
                // Train composition & exact seat-map card (between route stops and service info!)
                TrainCompositionCard(composition = composition)
            }

            // Inline service info card below the train/vehicle layout
            if (trip != null) {
                InlineConnectionInfoCard(
                    trip = trip,
                    extraInfo = tripExtraInfo,
                    loadingExtra = loadingTripExtra
                )

                // Live community passenger reports on this connection
                val repScope = rememberCoroutineScope()
                val repApi = remember(ActiveCountryState.code) {
                    OpenTransitApi().apply { countryCode = ActiveCountryState.code }
                }
                val repClientId = remember { getAnonymousClientId(context) }
                var tripReports by remember(trip.tripId, baseDateStr) { mutableStateOf<List<TripReportItem>>(emptyList()) }
                var loadingReports by remember(trip.tripId, baseDateStr) { mutableStateOf(true) }
                var showReportDlg by remember { mutableStateOf(false) }
                val repVotes = remember { mutableStateMapOf<String, String>() }

                LaunchedEffect(trip.tripId, baseDateStr) {
                    loadingReports = true
                    runCatching { repApi.getTripReports(trip.tripId, ActiveCountryState.code, baseDateStr) }
                        .onSuccess { tripReports = it }
                    loadingReports = false
                }

                TripReportsSection(
                    reports = tripReports,
                    isLoading = loadingReports,
                    myVotes = repVotes,
                    onVote = { rep, action ->
                        repScope.launch {
                            runCatching { repApi.voteTripReport(rep.id, action, repClientId) }
                                .onSuccess { (updated, hidden) ->
                                    repVotes[rep.id] = action
                                    tripReports = if (hidden) {
                                        tripReports.filterNot { it.id == rep.id }
                                    } else if (updated != null) {
                                        tripReports.map { if (it.id == rep.id) updated else it }
                                    } else tripReports
                                }
                        }
                    },
                    onAddClick = { showReportDlg = true }
                )

                if (showReportDlg) {
                    val isCurrentlyTracking = TripTrackingController.activeTrip.collectAsState().value?.tripId == trip.tripId
                    WazeReportDialog(
                        isOnSite = isCurrentlyTracking,
                        onDismiss = { showReportDlg = false },
                        onSubmit = { catId, subId, note, onErr ->
                            repScope.launch {
                                runCatching {
                                    repApi.submitTripReport(
                                        tripId = trip.tripId,
                                        category = catId,
                                        subCategory = subId,
                                        note = note,
                                        onSite = isCurrentlyTracking,
                                        clientId = repClientId,
                                        country = ActiveCountryState.code,
                                        date = baseDateStr
                                    )
                                }.onSuccess { created ->
                                    repVotes[created.id] = "confirm"
                                    tripReports = listOf(created) + tripReports.filterNot { it.id == created.id }
                                    showReportDlg = false
                                }.onFailure { e ->
                                    onErr(e.message ?: trStatic("Nepodařilo se odeslat hlášení.", "Could not send report."))
                                }
                            }
                        }
                    )
                }
            }

            // Subtle "Copy connection code" button at the very bottom (for /edit-layout)
            val connCode = tripExtraInfo?.connectionCode
                ?: trip?.tripId?.takeIf { it >= 0L }?.let { "OT-CZ-$it" }
            if (connCode != null) {
                var copied by remember(connCode) { mutableStateOf(false) }
                LaunchedEffect(copied) {
                    if (copied) {
                        delay(2000L)
                        copied = false
                    }
                }
                Surface(
                    color = WebColors.Surface1,
                    border = BorderStroke(1.dp, if (copied) WebColors.AccentBorder else WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("OpenTransit code", connCode))
                            copied = true
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (copied) tr("Kód zkopírován!", "Code copied!") else tr("Kopírovat kód spoje", "Copy connection code"),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (copied) WebColors.AccentLight else WebColors.TextSecondary
                        )
                        Text(
                            text = connCode,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextTertiary
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

private fun buildTrackedLiveCountdownBanner(
    payload: TrackedTripPayload,
    status: LiveTrackingStatus,
    nowMs: Long
): String {
    fun fmt(sec: Long): String {
        val h = sec / 3600L
        val m = (sec % 3600L) / 60L
        val s = sec % 60L
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
    }

    val delayMs = (status.delaySeconds ?: 0) * 1000L
    val boardingMs = payload.boardingStop.epochMs + delayMs
    val alightingMs = payload.alightingStop.epochMs + delayMs
    val stops = if (payload.rideStops.size >= 2) payload.rideStops else listOf(payload.boardingStop, payload.alightingStop)

    val reachedFinal = (status.lastReachedStopIdx >= stops.lastIndex) ||
        (status.activeGeofenceStopIdx == stops.lastIndex) ||
        (!status.gpsActive && nowMs >= alightingMs)

    return when {
        !status.isBoarded -> {
            if (nowMs <= boardingMs) {
                val sec = ((boardingMs - nowMs) / 1000L).coerceAtLeast(0L)
                trStatic(
                    "Sledováno • Příjezd na ${payload.boardingStop.name} za ${fmt(sec)}",
                    "Tracking • Arriving at ${payload.boardingStop.name} in ${fmt(sec)}"
                )
            } else {
                val late = ((nowMs - boardingMs) / 1000L).coerceAtLeast(0L)
                trStatic(
                    "Sledováno • Zpoždění +${fmt(late)} (čekám na nástup)",
                    "Tracking • Delayed +${fmt(late)} (waiting to board)"
                )
            }
        }
        reachedFinal -> trStatic(
            "Sledováno • Jste v cíli (${payload.alightingStop.name})",
            "Tracking • Arrived at destination (${payload.alightingStop.name})"
        )
        status.activeGeofenceStopIdx in 0 until stops.lastIndex -> {
            val cur = stops[status.activeGeofenceStopIdx]
            val targetMs = cur.epochMs + delayMs
            val diff = kotlin.math.abs(targetMs - nowMs) / 1000L
            if (nowMs <= targetMs) trStatic(
                "Sledováno • Na zastávce ${cur.name} (odjezd za ${fmt(diff)})",
                "Tracking • At ${cur.name} (departs in ${fmt(diff)})"
            )
            else trStatic(
                "Sledováno • Na zastávce ${cur.name} (+${fmt(diff)})",
                "Tracking • At ${cur.name} (+${fmt(diff)})"
            )
        }
        else -> {
            val nextIdx = if (status.gpsActive) {
                (status.lastReachedStopIdx + 1).coerceIn(1, stops.lastIndex)
            } else {
                stops.indexOfFirst { (it.epochMs + delayMs) > nowMs }.let { if (it <= 0) stops.lastIndex else it }
            }
            val nextStop = stops[nextIdx]
            val targetNextMs = nextStop.epochMs + delayMs
            val diffNext = kotlin.math.abs(targetNextMs - nowMs) / 1000L
            if (nowMs > targetNextMs) {
                trStatic(
                    "Sledováno • ${nextStop.name} (+${fmt(diffNext)} po plánu)",
                    "Tracking • ${nextStop.name} (+${fmt(diffNext)} behind schedule)"
                )
            } else if (nextIdx == stops.lastIndex) {
                trStatic(
                    "Sledováno • Výstup ${nextStop.name} za ${fmt(diffNext)}",
                    "Tracking • Exit at ${nextStop.name} in ${fmt(diffNext)}"
                )
            } else {
                trStatic(
                    "Sledováno • Další: ${nextStop.name} za ${fmt(diffNext)}",
                    "Tracking • Next: ${nextStop.name} in ${fmt(diffNext)}"
                )
            }
        }
    }
}

private fun normalizeStationForNad(raw: String): String {
    val lowered = raw.trim().lowercase(Locale.ROOT)
        .replace("hlavní nádraží", "hl n")
        .replace("hlavni nadrazi", "hl n")
        .replace("hl. n.", "hl n")
        .replace("hl.n.", "hl n")
        .replace("nádraží", "")
        .replace("nadrazi", "")
    val nfd = Normalizer.normalize(lowered, Normalizer.Form.NFD)
    val sb = StringBuilder(nfd.length)
    for (ch in nfd) {
        if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
            sb.append(if (ch.isLetterOrDigit()) ch else ' ')
        }
    }
    return sb.toString().replace(Regex("\\s+"), " ").trim()
}

private fun findStopIndexForNad(stops: List<TripStopItem>, stationQuery: String): Int {
    val q = normalizeStationForNad(stationQuery)
    if (q.isEmpty()) return -1
    // Exact normalized match first
    val exact = stops.indexOfFirst { normalizeStationForNad(it.name) == q }
    if (exact >= 0) return exact
    // Prefix / containment match (e.g. "hradec kralove" matches "hradec kralove hl n",
    // while preferring exact station over "hradec kralove slezske predmesti")
    val qWithoutHl = q.removeSuffix(" hl n").trim()
    val hlMatch = stops.indexOfFirst {
        val n = normalizeStationForNad(it.name)
        n == "$qWithoutHl hl n" || n == qWithoutHl
    }
    if (hlMatch >= 0) return hlMatch
    return stops.indexOfFirst {
        val n = normalizeStationForNad(it.name)
        n.startsWith(q) || q.startsWith(n)
    }
}

private fun computeNadSegmentIndices(
    stops: List<TripStopItem>,
    sections: List<NadSectionItem>
): Set<Int> {
    if (stops.size < 2 || sections.isEmpty()) return emptySet()
    val segs = HashSet<Int>()
    for (sec in sections) {
        val iA = findStopIndexForNad(stops, sec.from)
        val iB = findStopIndexForNad(stops, sec.to)
        if (iA >= 0 && iB >= 0 && iA != iB) {
            val lo = minOf(iA, iB)
            val hi = maxOf(iA, iB)
            for (k in lo until hi) segs.add(k)
        }
    }
    return segs
}

@Composable
private fun NadBusSegmentRow(accentColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "NAD",
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            color = accentColor,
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
                drawLine(
                    color = accentColor,
                    start = Offset(cx, 0f),
                    end = Offset(cx, size.height),
                    strokeWidth = 3.dp.toPx()
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            color = accentColor,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.padding(vertical = 3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Icon(
                    painter = painterResource(CoolIcons.Bus),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = tr("Náhradní autobus (NAD)", "Replacement bus (NAD)"),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}
