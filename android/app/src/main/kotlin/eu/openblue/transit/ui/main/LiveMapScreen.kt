package eu.openblue.transit.ui.main

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import eu.openblue.transit.data.LegItem
import eu.openblue.transit.data.LiveVehicleItem
import eu.openblue.transit.data.NavPlaceResult
import eu.openblue.transit.data.NavPlanResponse
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.PublicToiletItem
import eu.openblue.transit.data.StopItem
import eu.openblue.transit.data.TripInfo
import eu.openblue.transit.ui.theme.AppleMotion
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.applePressable
import eu.openblue.transit.ui.theme.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun LiveMapScreen(
    countryCode: String,
    onOpenTrip: (LegItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = remember { OpenTransitApi() }
    val appLang = remember { if (Locale.getDefault().language.equals("en", ignoreCase = true)) "en" else "cs" }

    var selectedMode by remember { mutableStateOf("all") }
    var vehicles by remember { mutableStateOf<List<LiveVehicleItem>>(emptyList()) }
    var totalInCountry by remember { mutableIntStateOf(0) }
    var totalInView by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var selectedVehicle by remember { mutableStateOf<LiveVehicleItem?>(null) }
    var viewportTick by remember { mutableIntStateOf(0) }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    // Navigation & Public WC state
    val isOpenWcApp = eu.openblue.transit.BuildConfig.IS_OPEN_WC
    var userLocation by remember { mutableStateOf<Pair<Double, Double>?>(getLastKnownLocation(context)) }
    var showSearchOverlay by remember { mutableStateOf(false) }
    var showToilets by remember { mutableStateOf(isOpenWcApp) }
    var showNouzovka by remember { mutableStateOf(false) }
    var toilets by remember { mutableStateOf<List<PublicToiletItem>>(emptyList()) }
    var toiletsLoading by remember { mutableStateOf(false) }
    var selectedToilet by remember { mutableStateOf<PublicToiletItem?>(null) }
    var lastToiletFetchCenter by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var lastToiletFetchNouzovka by remember { mutableStateOf(false) }
    var lastToiletRefreshTick by remember { mutableIntStateOf(-1) }
    var showAddToiletDialog by remember { mutableStateOf(false) }
    var addingToilet by remember { mutableStateOf(false) }
    var toiletRefreshTick by remember { mutableIntStateOf(0) }
    val clientId = remember {
        android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "android"
    }

    var navDestination by remember { mutableStateOf<NavPlaceResult?>(null) }
    var navMode by remember { mutableStateOf("transit") } // "transit", "walk", "bike"
    var navIncludeBikes by remember { mutableStateOf(true) }
    var navPlan by remember { mutableStateOf<NavPlanResponse?>(null) }
    var navLoading by remember { mutableStateOf(false) }
    var navError by remember { mutableStateOf<String?>(null) }

    var isNavigating by remember { mutableStateOf(false) }
    var activeSegmentIdx by remember { mutableIntStateOf(0) }
    var activeStepIdx by remember { mutableIntStateOf(0) }
    var followUserGps by remember { mutableStateOf(true) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var isRerouting by remember { mutableStateOf(false) }
    var lastRerouteMs by remember { mutableStateOf(0L) }
    var lastSpokenKey by remember { mutableStateOf("") }

    var useDarkMap by remember { mutableStateOf(true) }
    val streetTileSource = remember { createEsriWorldStreetTileSource() }
    val darkMapColorFilter = remember { createDarkModeMapColorFilter() }

    val mapView = remember { createLiveVehiclesMapView(context, countryCode, streetTileSource, darkMapColorFilter) }
    val badgeCache = remember { HashMap<String, BitmapDrawable>() }
    val toiletPinCache = remember { HashMap<String, BitmapDrawable>() }
    val userPuckDrawable = remember { createUserLocationPuckDrawable(context) }
    val destPinDrawable = remember { createDestPinDrawable(context) }

    LaunchedEffect(useDarkMap) {
        mapView.overlayManager.tilesOverlay.setColorFilter(if (useDarkMap) darkMapColorFilter else null)
        val bg = AndroidColor.parseColor(if (useDarkMap) "#16181E" else "#E9ECEF")
        mapView.setBackgroundColor(bg)
        mapView.overlayManager.tilesOverlay.loadingBackgroundColor = bg
        mapView.invalidate()
    }

    // Text-to-Speech for turn-by-turn voice guidance
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(isNavigating) {
        var engine: TextToSpeech? = null
        if (isNavigating) {
            engine = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val targetLoc = if (appLang == "en") Locale.US else Locale("cs", "CZ")
                    engine?.language = targetLoc
                }
            }
            ttsEngine = engine
        }
        onDispose {
            engine?.stop()
            engine?.shutdown()
            ttsEngine = null
        }
    }

    // Live GPS updates while on map (faster 1.5s updates during active navigation, 8s otherwise)
    DisposableEffect(isNavigating) {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val lm = if (fine || coarse) context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager else null
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                userLocation = location.latitude to location.longitude
            }
            @Deprecated("Deprecated in API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        if (lm != null) {
            val minTime = if (isNavigating) 1500L else 8000L
            val minDist = if (isNavigating) 2f else 10f
            runCatching {
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, minTime, minDist, listener, Looper.getMainLooper())
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, minTime * 2, minDist, listener, Looper.getMainLooper())
                }
            }
        }
        onDispose {
            runCatching { lm?.removeUpdates(listener) }
        }
    }

    // Center on country change (if user hasn't explicitly centered on GPS in same country)
    LaunchedEffect(countryCode) {
        selectedVehicle = null
        val userLoc = getLastKnownLocation(context)
        if (userLoc != null) userLocation = userLoc
        val defaultCenter = defaultCenterForCountry(countryCode)
        if (userLoc != null && isNearCountry(userLoc.first, userLoc.second, countryCode)) {
            mapView.controller.setZoom(13.0)
            mapView.controller.setCenter(GeoPoint(userLoc.first, userLoc.second))
        } else {
            mapView.controller.setZoom(defaultCenter.third)
            mapView.controller.setCenter(GeoPoint(defaultCenter.first, defaultCenter.second))
        }
        viewportTick++
    }

    // Attach map pan/zoom listener
    DisposableEffect(mapView) {
        val listener = object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                viewportTick++
                return false
            }
            override fun onZoom(event: ZoomEvent?): Boolean {
                viewportTick++
                return false
            }
        }
        mapView.addMapListener(listener)
        onDispose {
            mapView.removeMapListener(listener)
            mapView.onPause()
        }
    }

    // Fetch live vehicles on viewport/mode/country change (debounced) + every 15s (paused during active turn-by-turn nav)
    LaunchedEffect(countryCode, selectedMode, viewportTick, refreshTrigger, isNavigating) {
        if (isNavigating) return@LaunchedEffect
        if (viewportTick > 0) delay(350)
        while (true) {
            isLoading = vehicles.isEmpty()
            runCatching {
                val bb = mapView.boundingBox
                val hasBox = bb != null && (bb.latNorth - bb.latSouth) > 0.001 && (bb.lonEast - bb.lonWest) > 0.001
                val resp = api.fetchLiveVehicles(
                    country = countryCode,
                    minLat = if (hasBox) bb.latSouth else null,
                    maxLat = if (hasBox) bb.latNorth else null,
                    minLon = if (hasBox) bb.lonWest else null,
                    maxLon = if (hasBox) bb.lonEast else null,
                    mode = selectedMode,
                    limit = 350
                )
                vehicles = resp.vehicles
                totalInCountry = resp.totalWithGps
                totalInView = resp.totalInView
                val curSel = selectedVehicle
                if (curSel != null) {
                    resp.vehicles.firstOrNull { it.tripId == curSel.tripId }?.let { updated ->
                        selectedVehicle = updated
                    }
                }
            }
            isLoading = false
            delay(15_000)
        }
    }

    // Fetch public toilets when WC layer is toggled on or map pans > 250m (skip redundant re-fetches on zoom!)
    LaunchedEffect(showToilets, showNouzovka, viewportTick, toiletRefreshTick) {
        if (!showToilets) {
            toilets = emptyList()
            selectedToilet = null
            lastToiletFetchCenter = null
            return@LaunchedEffect
        }
        delay(350)
        val center = mapView.mapCenter
        val qLat = center?.latitude ?: userLocation?.first ?: 50.08
        val qLon = center?.longitude ?: userLocation?.second ?: 14.43
        val prevCenter = lastToiletFetchCenter
        val movedMeters = if (prevCenter != null) haversineMeters(prevCenter.first, prevCenter.second, qLat, qLon) else Double.MAX_VALUE
        val forceRefresh = toiletRefreshTick != lastToiletRefreshTick || showNouzovka != lastToiletFetchNouzovka
        if (!forceRefresh && toilets.isNotEmpty() && movedMeters < 250.0) {
            return@LaunchedEffect
        }
        toiletsLoading = true
        val fetched = runCatching {
            if (isOpenWcApp) {
                api.fetchOpenWcToilets(qLat, qLon, radiusMeters = 1800, nouzovka = showNouzovka)
            } else {
                api.fetchPublicToilets(qLat, qLon, radiusMeters = 1800)
            }
        }.getOrNull()
        if (fetched != null && (fetched.isNotEmpty() || movedMeters > 1800.0 || forceRefresh)) {
            toilets = fetched
            lastToiletFetchCenter = qLat to qLon
            lastToiletFetchNouzovka = showNouzovka
            lastToiletRefreshTick = toiletRefreshTick
        }
        toiletsLoading = false
    }

    // Plan door-to-door route whenever destination / mode / Nextbike toggle changes
    LaunchedEffect(navDestination, navMode, navIncludeBikes, countryCode) {
        val dest = navDestination ?: return@LaunchedEffect
        navLoading = true
        navError = null
        val origin = userLocation ?: mapView.mapCenter?.let { it.latitude to it.longitude }
        if (origin == null) {
            navError = if (appLang == "en") "Could not determine starting location." else "Nepodařilo se určit výchozí polohu."
            navLoading = false
            return@LaunchedEffect
        }
        val planned = runCatching {
            api.planNavigation(
                fromLat = origin.first,
                fromLon = origin.second,
                toLat = dest.lat,
                toLon = dest.lon,
                mode = navMode,
                country = countryCode,
                includeBikes = navIncludeBikes,
                lang = appLang
            )
        }.getOrNull()
        navLoading = false
        if (planned == null) {
            navPlan = null
            navError = when (navMode) {
                "transit" -> if (appLang == "en") "No transit connection found nearby. Try Walk or Nextbike." else "V okolí není MHD spojení. Zkus Pěšky nebo Nextbike."
                "bike" -> if (appLang == "en") "Nextbike isn't available on this route (no pickup station with bikes or no return station in the same city)." else "Nextbike není na této trase dostupný (chybí stanice s volným kolem u startu nebo vratná stanice ve stejném městě)."
                else -> if (appLang == "en") "Could not calculate route." else "Trasu se nepodařilo spočítat."
            }
        } else {
            navPlan = planned
            activeSegmentIdx = 0
            activeStepIdx = 0
            // Fit map to route bounds
            val allPts = planned.segments.flatMap { it.coordinates }
            if (allPts.size >= 2) {
                val minLat = allPts.minOf { it.first }
                val maxLat = allPts.maxOf { it.first }
                val minLon = allPts.minOf { it.second }
                val maxLon = allPts.maxOf { it.second }
                val padLat = ((maxLat - minLat) * 0.25).coerceAtLeast(0.002)
                val padLon = ((maxLon - minLon) * 0.25).coerceAtLeast(0.002)
                runCatching {
                    mapView.zoomToBoundingBox(
                        BoundingBox(maxLat + padLat, maxLon + padLon, minLat - padLat, minLon - padLon),
                        true,
                        80
                    )
                }
            }
        }
    }

    // Active turn-by-turn GPS tracking, auto-advance, transit stop countdown & auto-reroute
    LaunchedEffect(isNavigating, userLocation, navPlan, activeSegmentIdx, activeStepIdx) {
        if (!isNavigating) return@LaunchedEffect
        val plan = navPlan ?: return@LaunchedEffect
        val loc = userLocation ?: return@LaunchedEffect
        val seg = plan.segments.getOrNull(activeSegmentIdx) ?: return@LaunchedEffect

        if (followUserGps) {
            mapView.controller.animateTo(GeoPoint(loc.first, loc.second))
            if (mapView.zoomLevelDouble < 16.0) {
                mapView.controller.setZoom(16.5)
            }
        }

        if (seg.kind != "transit") {
            val steps = seg.steps
            if (steps.isNotEmpty()) {
                val nextIdx = (activeStepIdx + 1).coerceAtMost(steps.lastIndex)
                if (nextIdx > activeStepIdx) {
                    val dNext = haversineMeters(loc.first, loc.second, steps[nextIdx].lat, steps[nextIdx].lon)
                    if (dNext < 22.0) {
                        activeStepIdx = nextIdx
                    }
                } else {
                    // Check if arrived at end of segment
                    val endPt = seg.coordinates.lastOrNull()
                    if (endPt != null && haversineMeters(loc.first, loc.second, endPt.first, endPt.second) < 25.0) {
                        if (activeSegmentIdx < plan.segments.lastIndex) {
                            activeSegmentIdx++
                            activeStepIdx = 0
                        }
                    }
                }
            }
            // Auto-reroute if drifted > 55m from polyline
            val offDist = distanceToPolylineMeters(loc.first, loc.second, seg.coordinates)
            val nowMs = System.currentTimeMillis()
            val dest = navDestination
            if (offDist > 55.0 && dest != null && !isRerouting && nowMs - lastRerouteMs > 15_000L) {
                isRerouting = true
                lastRerouteMs = nowMs
                val updated = runCatching {
                    api.planNavigation(
                        fromLat = loc.first,
                        fromLon = loc.second,
                        toLat = dest.lat,
                        toLon = dest.lon,
                        mode = navMode,
                        country = countryCode,
                        includeBikes = navIncludeBikes,
                        lang = appLang
                    )
                }.getOrNull()
                if (updated != null) {
                    navPlan = updated
                    activeSegmentIdx = 0
                    activeStepIdx = 0
                }
                isRerouting = false
            }
        } else {
            // Transit segment: advance to next segment when within 65m of destination stop
            val alightPt = seg.intermediateStops.lastOrNull()
            if (alightPt != null && haversineMeters(loc.first, loc.second, alightPt.lat, alightPt.lon) < 65.0) {
                if (activeSegmentIdx < plan.segments.lastIndex) {
                    activeSegmentIdx++
                    activeStepIdx = 0
                }
            }
        }
    }

    // Voice guidance announcement on step/segment change
    LaunchedEffect(isNavigating, voiceEnabled, activeSegmentIdx, activeStepIdx, navPlan) {
        if (!isNavigating || !voiceEnabled) return@LaunchedEffect
        val plan = navPlan ?: return@LaunchedEffect
        val seg = plan.segments.getOrNull(activeSegmentIdx) ?: return@LaunchedEffect
        val step = seg.steps.getOrNull(activeStepIdx)
        val key = "$activeSegmentIdx:$activeStepIdx:${step?.instruction ?: seg.title}"
        if (key == lastSpokenKey) return@LaunchedEffect
        lastSpokenKey = key
        val speech = if (seg.kind == "transit") {
            if (appLang == "en") "Board ${seg.lineName ?: "transit"} towards ${seg.headsign ?: seg.toStop ?: ""}"
            else "Nastup na ${seg.lineName ?: "spoj"} směr ${seg.headsign ?: seg.toStop ?: ""}"
        } else {
            step?.instruction ?: seg.title
        }
        runCatching {
            ttsEngine?.speak(speech, TextToSpeech.QUEUE_FLUSH, null, key)
        }
    }

    // Redraw all map overlays: long-press listener, route polylines, vehicles, WC pins, user puck, destination pin
    LaunchedEffect(vehicles, selectedVehicle, toilets, selectedToilet, navPlan, navDestination, userLocation, isNavigating) {
        mapView.overlays.clear()

        // Long-press anywhere on map to navigate there
        mapView.overlays.add(
            MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean = false
                override fun longPressHelper(p: GeoPoint?): Boolean {
                    if (p != null && !isNavigating) {
                        selectedVehicle = null
                        selectedToilet = null
                        navDestination = NavPlaceResult(
                            name = if (appLang == "en") "Pinned location" else "Vybraný bod na mapě",
                            subtitle = String.format(Locale.US, "%.5f, %.5f", p.latitude, p.longitude),
                            lat = p.latitude,
                            lon = p.longitude,
                            type = "poi"
                        )
                        return true
                    }
                    return false
                }
            })
        )

        // Route polylines (if planned)
        navPlan?.segments?.forEach { seg ->
            if (seg.coordinates.size >= 2) {
                val poly = Polyline(mapView).apply {
                    setPoints(seg.coordinates.map { GeoPoint(it.first, it.second) })
                    outlinePaint.strokeWidth = when (seg.kind) {
                        "transit" -> 11f
                        "bike" -> 9f
                        else -> 8f
                    }
                    outlinePaint.color = when {
                        seg.kind == "walk" -> AndroidColor.parseColor("#38BDF8")
                        seg.kind == "bike" -> AndroidColor.parseColor("#10B981")
                        seg.mode == "tram" -> AndroidColor.parseColor("#FF5514")
                        seg.mode == "metro" -> AndroidColor.parseColor("#00AA44")
                        else -> AndroidColor.parseColor("#0055FF")
                    }
                    if (seg.kind == "walk") {
                        outlinePaint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(18f, 12f), 0f)
                    }
                }
                mapView.overlays.add(poly)
            }
        }

        // Live transit vehicles (hide during active turn-by-turn nav to keep map crisp)
        if (!isNavigating) {
            val selId = selectedVehicle?.tripId
            vehicles.forEach { v ->
                val isSel = v.tripId == selId
                val label = shortVehicleBadge(v)
                val fillColor = vehicleColorInt(v.routeType)
                val isDelayed = v.delayMinutes >= 5
                val cacheKey = "$label|$fillColor|$isDelayed|$isSel"
                val icon = badgeCache.getOrPut(cacheKey) {
                    createVehicleBadgeDrawable(context, label, fillColor, isDelayed, isSel)
                }
                val marker = Marker(mapView).apply {
                    position = GeoPoint(v.lat, v.lon)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    this.icon = icon
                    title = label
                    setOnMarkerClickListener { _, _ ->
                        selectedToilet = null
                        selectedVehicle = v
                        mapView.controller.animateTo(GeoPoint(v.lat, v.lon))
                        true
                    }
                }
                mapView.overlays.add(marker)
            }
        }

        // Public WC pins
        val selToiletId = selectedToilet?.id
        toilets.forEach { t ->
            val isSel = t.id == selToiletId
            val tKey = "${t.source}|${t.fee ?: "unk"}|$isSel"
            val tIcon = toiletPinCache.getOrPut(tKey) {
                createToiletPinDrawable(context, t.fee, isSel, t.source)
            }
            val m = Marker(mapView).apply {
                position = GeoPoint(t.lat, t.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = tIcon
                title = t.name
                setOnMarkerClickListener { _, _ ->
                    selectedVehicle = null
                    selectedToilet = t
                    mapView.controller.animateTo(GeoPoint(t.lat, t.lon))
                    true
                }
            }
            mapView.overlays.add(m)
        }

        // Destination pin
        navDestination?.let { dest ->
            val dm = Marker(mapView).apply {
                position = GeoPoint(dest.lat, dest.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = destPinDrawable
                title = dest.name
            }
            mapView.overlays.add(dm)
        }

        // Live user location blue puck
        userLocation?.let { loc ->
            val um = Marker(mapView).apply {
                position = GeoPoint(loc.first, loc.second)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = userPuckDrawable
                title = if (appLang == "en") "My location" else "Moje poloha"
            }
            mapView.overlays.add(um)
        }

        mapView.invalidate()
    }

    fun launchNearestToiletNavigation() {
        showSearchOverlay = false
        showToilets = true
        selectedVehicle = null
        scope.launch {
            val origin = userLocation ?: mapView.mapCenter?.let { it.latitude to it.longitude } ?: (50.08 to 14.43)
            toiletsLoading = true
            val found = runCatching {
                if (isOpenWcApp) api.fetchOpenWcToilets(origin.first, origin.second, radiusMeters = 2500, nouzovka = showNouzovka)
                else api.fetchPublicToilets(origin.first, origin.second, radiusMeters = 2500)
            }.getOrDefault(emptyList())
            toiletsLoading = false
            toilets = found
            val nearest = found.firstOrNull()
            if (nearest != null) {
                selectedToilet = null
                navMode = "walk"
                navDestination = NavPlaceResult(
                    name = nearest.name,
                    subtitle = "${formatNavDistance(nearest.distanceMeters)} | WC",
                    lat = nearest.lat,
                    lon = nearest.lon,
                    type = "poi"
                )
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            update = { it.onResume() },
            modifier = Modifier.fillMaxSize()
        )

        if (isNavigating && navPlan != null) {
            // ACTIVE TURN-BY-TURN NAVIGATION HUD
            val plan = navPlan!!
            val seg = plan.segments.getOrNull(activeSegmentIdx) ?: plan.segments.last()
            val curStep = seg.steps.getOrNull(activeStepIdx)
            val nextStep = seg.steps.getOrNull(activeStepIdx + 1)

            val distToNext = remember(userLocation, curStep, nextStep, seg) {
                val loc = userLocation
                val target = nextStep ?: curStep
                if (loc != null && target != null) {
                    haversineMeters(loc.first, loc.second, target.lat, target.lon).roundToInt()
                } else {
                    curStep?.distanceMeters ?: seg.distanceMeters
                }
            }

            // Compute remaining transit stops by GPS proximity
            val (remStops, nextStopName) = remember(userLocation, seg) {
                if (seg.kind != "transit" || seg.intermediateStops.isEmpty()) {
                    null to null
                } else {
                    val loc = userLocation
                    if (loc == null) {
                        (seg.intermediateStops.size - 1).coerceAtLeast(1) to seg.intermediateStops.getOrNull(1)?.name
                    } else {
                        var closestIdx = 0
                        var bestD = Double.MAX_VALUE
                        seg.intermediateStops.forEachIndexed { idx, st ->
                            val d = haversineMeters(loc.first, loc.second, st.lat, st.lon)
                            if (d < bestD) {
                                bestD = d
                                closestIdx = idx
                            }
                        }
                        val rem = (seg.intermediateStops.lastIndex - closestIdx).coerceAtLeast(1)
                        val nxt = seg.intermediateStops.getOrNull((closestIdx + 1).coerceAtMost(seg.intermediateStops.lastIndex))?.name
                        rem to nxt
                    }
                }
            }

            val remSec = remember(plan, activeSegmentIdx, activeStepIdx) {
                val laterSegs = plan.segments.drop(activeSegmentIdx + 1).sumOf { it.durationSeconds }
                val curRem = if (seg.steps.isNotEmpty()) {
                    seg.steps.drop(activeStepIdx).sumOf { it.durationSeconds }
                } else seg.durationSeconds
                (laterSegs + curRem).coerceAtLeast(60)
            }
            val remMeters = remember(plan, activeSegmentIdx, activeStepIdx) {
                val laterDist = plan.segments.drop(activeSegmentIdx + 1).sumOf { it.distanceMeters }
                val curDist = if (seg.steps.isNotEmpty()) {
                    seg.steps.drop(activeStepIdx).sumOf { it.distanceMeters }
                } else seg.distanceMeters
                (laterDist + curDist).coerceAtLeast(10)
            }

            LiveNavigationTopBanner(
                segment = seg,
                step = curStep,
                nextStep = nextStep,
                distanceToNextManeuverMeters = distToNext,
                remainingTransitStops = remStops,
                nextTransitStopName = nextStopName,
                isRerouting = isRerouting,
                onPrevStep = {
                    if (activeStepIdx > 0) {
                        activeStepIdx--
                    } else if (activeSegmentIdx > 0) {
                        activeSegmentIdx--
                        activeStepIdx = (plan.segments[activeSegmentIdx].steps.lastIndex).coerceAtLeast(0)
                    }
                },
                onNextStep = {
                    if (activeStepIdx < seg.steps.lastIndex) {
                        activeStepIdx++
                    } else if (activeSegmentIdx < plan.segments.lastIndex) {
                        activeSegmentIdx++
                        activeStepIdx = 0
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(10.dp)
            )

            LiveNavigationBottomBar(
                remainingSeconds = remSec,
                remainingMeters = remMeters,
                voiceEnabled = voiceEnabled,
                onToggleVoice = { voiceEnabled = !voiceEnabled },
                onRecenter = {
                    followUserGps = true
                    userLocation?.let { loc ->
                        mapView.controller.animateTo(GeoPoint(loc.first, loc.second))
                        mapView.controller.setZoom(16.5)
                    }
                },
                onStop = {
                    isNavigating = false
                    lastSpokenKey = ""
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(10.dp)
            )
        } else {
            // NORMAL MAP + SEARCH BAR + PUBLIC WC TOGGLE + VEHICLE FILTERS
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Google-Maps-style top Search Bar + WC quick toggle
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        color = WebColors.Surface1.copy(alpha = 0.96f),
                        border = BorderStroke(1.dp, WebColors.BorderStrong),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .applePressable(pressedScale = 0.97f) { showSearchOverlay = true }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.Search),
                                contentDescription = null,
                                tint = WebColors.AccentLight,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = navDestination?.name ?: tr("Kam chceš jít? (adresa, zastávka, WC…)", "Where to? (address, stop, WC…)"),
                                fontSize = 13.5.sp,
                                fontWeight = if (navDestination != null) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (navDestination != null) WebColors.TextPrimary else WebColors.TextTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (navDestination != null) {
                                Icon(
                                    painter = painterResource(CoolIcons.Close),
                                    contentDescription = tr("Zrušit cíl", "Clear destination"),
                                    tint = WebColors.TextSecondary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable {
                                            navDestination = null
                                            navPlan = null
                                            navError = null
                                        }
                                )
                            }
                        }
                    }

                    // Public WC highlight toggle pill
                    val wcPillBg by animateColorAsState(
                        targetValue = if (showToilets) Color(0xFF10B981) else WebColors.Surface1.copy(alpha = 0.96f),
                        animationSpec = tween(220),
                        label = "wcPillBg"
                    )
                    val wcPillBorder by animateColorAsState(
                        targetValue = if (showToilets) Color(0xFF10B981) else WebColors.BorderStrong,
                        animationSpec = tween(220),
                        label = "wcPillBorder"
                    )
                    Surface(
                        color = wcPillBg,
                        border = BorderStroke(1.dp, wcPillBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.applePressable(pressedScale = 0.92f) { showToilets = !showToilets }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 11.dp)
                        ) {
                            if (toiletsLoading) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = if (showToilets) Color(0xFF052E16) else Color(0xFF10B981),
                                    modifier = Modifier.size(15.dp)
                                )
                            } else {
                                Icon(
                                    painter = painterResource(CoolIcons.Toilet),
                                    contentDescription = tr("Veřejné WC", "Public toilets"),
                                    tint = if (showToilets) Color(0xFF052E16) else Color(0xFF34D399),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = "WC",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (showToilets) Color(0xFF052E16) else WebColors.TextPrimary
                            )
                        }
                    }
                }

                // Hide vehicle filter strip smoothly when route preview sheet is active
                AnimatedVisibility(
                    visible = navDestination == null,
                    enter = expandVertically(animationSpec = AppleMotion.SizeSpringSpec) + fadeIn(animationSpec = tween(200)),
                    exit = shrinkVertically(animationSpec = AppleMotion.SizeSpringSpec) + fadeOut(animationSpec = tween(150))
                ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val modes = listOf(
                            Triple("all", tr("Vše", "All"), CoolIcons.Map),
                            Triple("train", tr("Vlaky", "Trains"), CoolIcons.Train),
                            Triple("bus", tr("Busy", "Buses"), CoolIcons.Bus),
                            Triple("tram", tr("Tramvaje", "Trams"), CoolIcons.Tram),
                            Triple("metro", "Metro", CoolIcons.Subway)
                        )
                        modes.forEach { (id, label, iconRes) ->
                            val active = selectedMode == id
                            val modeBg by animateColorAsState(
                                targetValue = if (active) WebColors.Accent else WebColors.Surface1.copy(alpha = 0.94f),
                                animationSpec = tween(200),
                                label = "mapModeBg"
                            )
                            val modeBorder by animateColorAsState(
                                targetValue = if (active) WebColors.Accent else WebColors.BorderStrong,
                                animationSpec = tween(200),
                                label = "mapModeBorder"
                            )
                            Surface(
                                color = modeBg,
                                border = BorderStroke(1.dp, modeBorder),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.applePressable(pressedScale = 0.93f) { selectedMode = id }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(iconRes),
                                        contentDescription = null,
                                        tint = if (active) Color.White else WebColors.TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (active) Color.White else WebColors.TextPrimary
                                    )
                                }
                            }
                        }
                    }

                    // Live status pill + Nearest WC shortcut + Locate/Refresh
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            color = WebColors.Surface1.copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, WebColors.BorderStrong),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = WebColors.Accent,
                                        modifier = Modifier.size(12.dp)
                                    )
                                } else {
                                    val liveDotPulse by rememberInfiniteTransition(label = "mapLiveDot").animateFloat(
                                        initialValue = 0.38f,
                                        targetValue = 1f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(1100, easing = LinearEasing),
                                            repeatMode = RepeatMode.Reverse
                                        ),
                                        label = "mapLiveDotAlpha"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF00FF66).copy(alpha = liveDotPulse))
                                    )
                                }
                                val shownText = if (showToilets) {
                                    tr("${toilets.size} WC v okolí | $totalInView vozidel", "${toilets.size} WCs nearby | $totalInView vehicles")
                                } else if (totalInView > vehicles.size) {
                                    tr("${vehicles.size} z $totalInView ve výřezu", "${vehicles.size} of $totalInView in view")
                                } else {
                                    tr("$totalInView ve výřezu | $totalInCountry živě", "$totalInView in view | $totalInCountry live")
                                }
                                Text(
                                    text = shownText,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WebColors.TextPrimary
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AnimatedVisibility(
                                visible = showToilets,
                                enter = fadeIn(animationSpec = tween(200)) + scaleIn(initialScale = 0.9f, animationSpec = spring(0.75f, 480f)),
                                exit = fadeOut(animationSpec = tween(140)) + scaleOut(targetScale = 0.9f, animationSpec = tween(140))
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (isOpenWcApp) {
                                        Surface(
                                            color = if (showNouzovka) Color(0xFFDC2626) else Color(0xFF450A0A),
                                            border = BorderStroke(1.dp, Color(0xFFEF4444)),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.applePressable(pressedScale = 0.92f) { showNouzovka = !showNouzovka }
                                        ) {
                                            Text(
                                                text = tr("Nouzovka", "SOS"),
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                    Surface(
                                        color = Color(0xFF1E1B4B),
                                        border = BorderStroke(1.dp, Color(0xFF818CF8)),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.applePressable(pressedScale = 0.92f) { showAddToiletDialog = true }
                                    ) {
                                        Text(
                                            text = tr("+ WC", "+ WC"),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFC7D2FE),
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)
                                        )
                                    }
                                    Surface(
                                        color = Color(0xFF0E2A22),
                                        border = BorderStroke(1.dp, Color(0xFF10B981)),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.applePressable(pressedScale = 0.92f) { launchNearestToiletNavigation() }
                                    ) {
                                        Text(
                                            text = tr("Nejbližší WC", "Nearest WC"),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF34D399),
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                            Surface(
                                color = WebColors.Surface1.copy(alpha = 0.94f),
                                border = BorderStroke(1.dp, WebColors.BorderStrong),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.applePressable(pressedScale = 0.88f) {
                                    scope.launch {
                                        val loc = userLocation ?: getLastKnownLocation(context)
                                        if (loc != null) {
                                            userLocation = loc
                                            mapView.controller.animateTo(GeoPoint(loc.first, loc.second))
                                            mapView.controller.setZoom(15.0)
                                        } else {
                                            val def = defaultCenterForCountry(countryCode)
                                            mapView.controller.animateTo(GeoPoint(def.first, def.second))
                                            mapView.controller.setZoom(def.third)
                                        }
                                        viewportTick++
                                    }
                                }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(CoolIcons.Locate),
                                        contentDescription = tr("Moje poloha", "My location"),
                                        tint = WebColors.AccentLight,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            val styleBtnBg by animateColorAsState(
                                targetValue = if (!useDarkMap) WebColors.Accent else WebColors.Surface1.copy(alpha = 0.94f),
                                animationSpec = tween(220),
                                label = "mapStyleBg"
                            )
                            Surface(
                                color = styleBtnBg,
                                border = BorderStroke(1.dp, if (!useDarkMap) WebColors.Accent else WebColors.BorderStrong),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.applePressable(pressedScale = 0.88f) { useDarkMap = !useDarkMap }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(CoolIcons.Layers),
                                        contentDescription = tr("Přepnout styl mapy", "Toggle map style"),
                                        tint = if (!useDarkMap) Color.White else WebColors.TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            val refreshSpin by animateFloatAsState(
                                targetValue = refreshTrigger * 360f,
                                animationSpec = spring(dampingRatio = 0.68f, stiffness = 300f),
                                label = "mapRefreshSpin"
                            )
                            Surface(
                                color = WebColors.Surface1.copy(alpha = 0.94f),
                                border = BorderStroke(1.dp, WebColors.BorderStrong),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.applePressable(pressedScale = 0.88f) { refreshTrigger++ }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(CoolIcons.RotateRight),
                                        contentDescription = tr("Obnovit", "Refresh"),
                                        tint = WebColors.TextPrimary,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .rotate(refreshSpin)
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }

            // Bottom sheet priority with Apple spring slide-up/down: Route Preview > Selected Toilet > Selected Vehicle
            val dest = navDestination
            val selWc = selectedToilet
            val sel = selectedVehicle

            var cachedDest by remember { mutableStateOf(dest) }
            if (dest != null) cachedDest = dest
            var cachedWc by remember { mutableStateOf(selWc) }
            if (selWc != null) cachedWc = selWc
            var cachedVeh by remember { mutableStateOf(sel) }
            if (sel != null) cachedVeh = sel

            AnimatedVisibility(
                visible = dest != null,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = AppleMotion.ModalSlideSpec) + fadeIn(animationSpec = tween(200)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = AppleMotion.ModalSlideSpec) + fadeOut(animationSpec = tween(150)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                val d = cachedDest
                if (d != null) {
                    NavRoutePreviewSheet(
                        destinationName = d.name,
                        selectedMode = navMode,
                        includeBikes = navIncludeBikes,
                        plan = navPlan,
                        isLoading = navLoading,
                        errorText = navError,
                        onSelectMode = { navMode = it },
                        onToggleBikes = { navIncludeBikes = !navIncludeBikes },
                        onStartNavigation = {
                            if (navPlan != null) {
                                activeSegmentIdx = 0
                                activeStepIdx = 0
                                followUserGps = true
                                lastSpokenKey = ""
                                isNavigating = true
                            }
                        },
                        onClose = {
                            navDestination = null
                            navPlan = null
                            navError = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            AnimatedVisibility(
                visible = dest == null && selWc != null,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = AppleMotion.ModalSlideSpec) + fadeIn(animationSpec = tween(200)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = AppleMotion.ModalSlideSpec) + fadeOut(animationSpec = tween(150)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                val w = cachedWc
                if (w != null) {
                    PublicToiletBottomCard(
                        toilet = w,
                        onNavigateWalk = {
                            selectedToilet = null
                            navMode = "walk"
                            navDestination = NavPlaceResult(
                                name = w.name,
                                subtitle = "${formatNavDistance(w.distanceMeters)} | WC",
                                lat = w.lat,
                                lon = w.lon,
                                type = "poi"
                            )
                        },
                        onNavigateTransit = {
                            selectedToilet = null
                            navMode = "transit"
                            navDestination = NavPlaceResult(
                                name = w.name,
                                subtitle = "${formatNavDistance(w.distanceMeters)} | WC",
                                lat = w.lat,
                                lon = w.lon,
                                type = "poi"
                            )
                        },
                        onVote = { action ->
                            val cid = w.communityId
                            if (cid != null) {
                                scope.launch {
                                    runCatching { api.voteCommunityToilet(cid, action, clientId) }
                                    if (action == "gone") selectedToilet = null
                                    toiletRefreshTick++
                                }
                            }
                        },
                        onDismiss = { selectedToilet = null },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            AnimatedVisibility(
                visible = dest == null && selWc == null && sel != null,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = AppleMotion.ModalSlideSpec) + fadeIn(animationSpec = tween(200)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = AppleMotion.ModalSlideSpec) + fadeOut(animationSpec = tween(150)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                val v = cachedVeh
                if (v != null) {
                    LiveVehicleBottomCard(
                        vehicle = v,
                        onDismiss = { selectedVehicle = null },
                        onOpenDetail = {
                            val tripInfo = TripInfo(
                                tripId = v.tripId,
                                shortName = v.shortName,
                                routeShortName = v.routeShortName.ifBlank { v.line },
                                routeType = v.routeType,
                                agencyName = v.agencyName,
                                wheelchairAccessible = false,
                                headsign = v.headsign,
                                routeId = "",
                                liveDelaySeconds = v.delaySeconds,
                                liveDelayStopName = sourceDisplayName(v.source),
                                liveLatitude = v.lat,
                                liveLongitude = v.lon
                            )
                            val dummyStop = StopItem(
                                index = -1L,
                                name = v.headsign.ifBlank { v.line },
                                latitude = v.lat,
                                longitude = v.lon
                            )
                            val leg = LegItem(
                                isTransfer = false,
                                departureTime = "",
                                arrivalTime = "",
                                durationMinutes = 0,
                                departureStop = dummyStop,
                                arrivalStop = dummyStop,
                                trip = tripInfo
                            )
                            onOpenTrip(leg)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Fullscreen place & WC search overlay with Apple modal fade + scale bloom
        AnimatedVisibility(
            visible = showSearchOverlay,
            enter = fadeIn(animationSpec = tween(200)) + scaleIn(initialScale = 0.96f, animationSpec = spring(0.86f, 440f)),
            exit = fadeOut(animationSpec = tween(150)) + scaleOut(targetScale = 0.97f, animationSpec = tween(150))
        ) {
            MapPlaceSearchOverlay(
                api = api,
                countryCode = countryCode,
                userLocation = userLocation,
                onSelectDestination = { place ->
                    showSearchOverlay = false
                    selectedVehicle = null
                    selectedToilet = null
                    navDestination = place
                },
                onFindNearestToilet = { launchNearestToiletNavigation() },
                onClose = { showSearchOverlay = false },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Add community public WC dialog
        if (showAddToiletDialog) {
            val mapCtr = mapView.mapCenter
            val targetLat = mapCtr?.latitude ?: userLocation?.first ?: 50.08
            val targetLon = mapCtr?.longitude ?: userLocation?.second ?: 14.43
            AddCommunityToiletDialog(
                defaultLat = targetLat,
                defaultLon = targetLon,
                isUsingGps = false,
                isSubmitting = addingToilet,
                onSubmit = { name, fee, charge, wheelchair, hours, changing, note ->
                    scope.launch {
                        addingToilet = true
                        val created = runCatching {
                            api.addCommunityToilet(name, targetLat, targetLon, fee, charge, wheelchair, hours, changing, note, clientId)
                        }.getOrNull()
                        addingToilet = false
                        if (created != null) {
                            showAddToiletDialog = false
                            showToilets = true
                            toiletRefreshTick++
                        }
                    }
                },
                onDismiss = { showAddToiletDialog = false }
            )
        }
    }
}

@Composable
private fun LiveVehicleBottomCard(
    vehicle: LiveVehicleItem,
    onDismiss: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tripInfo = remember(vehicle) {
        TripInfo(
            tripId = vehicle.tripId,
            shortName = vehicle.shortName,
            routeShortName = vehicle.routeShortName.ifBlank { vehicle.line },
            routeType = vehicle.routeType,
            agencyName = vehicle.agencyName,
            wheelchairAccessible = false,
            headsign = vehicle.headsign,
            routeId = ""
        )
    }
    val label = formatTripLabel(tripInfo)
    val badgeColor = Color(vehicleColorInt(vehicle.routeType))
    val delayColor = when {
        vehicle.delayMinutes >= 5 -> Color(0xFFFF002B)
        vehicle.delayMinutes >= 1 -> Color(0xFFFF5514)
        else -> Color(0xFF00FF66)
    }
    val delayText = when {
        vehicle.source.equals("idsjmk", ignoreCase = true) -> "GPS live"
        vehicle.delayMinutes > 0 -> "+${vehicle.delayMinutes} min"
        vehicle.delayMinutes < 0 -> "${vehicle.delayMinutes} min"
        else -> tr("Včas", "On time")
    }

    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.BorderStrong),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = badgeColor,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                painter = painterResource(tripIconFor(tripInfo)),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        color = delayColor,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = delayText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (delayColor == Color(0xFF00FF66)) Color.Black else Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Icon(
                    painter = painterResource(CoolIcons.Close),
                    contentDescription = tr("Zavřít", "Close"),
                    tint = WebColors.TextSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { onDismiss() }
                )
            }

            if (vehicle.headsign.isNotBlank()) {
                Text(
                    text = tr("Směr ${vehicle.headsign}", "Towards ${vehicle.headsign}"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = WebColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = listOfNotNull(
                        vehicle.agencyName.ifBlank { null },
                        sourceDisplayName(vehicle.source).ifBlank { null }
                    ).joinToString(" • "),
                    fontSize = 11.5.sp,
                    color = WebColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(10.dp))
                Surface(
                    color = WebColors.Accent,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.clickable { onOpenDetail() }
                ) {
                    Text(
                        text = tr("Detail spoje", "Trip details"),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

private fun sourceDisplayName(source: String): String = when (source.lowercase()) {
    "czptt" -> "SŽ / ČD live"
    "pid" -> "PID live"
    "jdf" -> "CIS JŘ live"
    "idzk" -> "IDZK live"
    "idsjmk" -> "IDS JMK GPS"
    "zsr-sk" -> "ZSSK live"
    "ovapi-nl", "ovapi-nl-rail" -> "OVapi NL"
    "gps" -> "OpenTransit GPS"
    else -> source
}

private fun shortVehicleBadge(v: LiveVehicleItem): String {
    val raw = v.routeShortName.ifBlank { v.line.ifBlank { v.shortName } }.trim()
    return if (raw.length > 10) raw.take(10) else raw.ifBlank { "•" }
}

private fun vehicleColorInt(routeType: Int): Int = when {
    routeType == 2 || routeType in 100..199 -> AndroidColor.parseColor("#0044FF") // OpenBlue Primary
    routeType == 0 || routeType in 900..999 -> AndroidColor.parseColor("#FF5514") // OpenBlue Secondary Orange
    routeType == 1 || routeType in 400..405 -> AndroidColor.parseColor("#00AA44") // Spectrum Green
    else -> AndroidColor.parseColor("#008CFF") // Spectrum Cyan (Bus/Trolleybus)
}

private fun createVehicleBadgeDrawable(
    context: Context,
    label: String,
    fillColor: Int,
    isDelayed: Boolean,
    isSelected: Boolean
): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = (if (isSelected) 12.5f else 10.5f) * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val textW = textPaint.measureText(label)
    val padH = (if (isSelected) 8f else 6f) * density
    val height = ((if (isSelected) 24f else 20f) * density).toInt()
    val width = (textW + padH * 2).toInt().coerceAtLeast(height)
    val strokeW = (if (isSelected) 2.5f else if (isDelayed) 2f else 1.2f) * density

    val bmp = Bitmap.createBitmap(width + 6, height + 6, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val rect = RectF(3f, 3f, width + 3f, height + 3f)
    val radius = height / 2f

    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor
        style = Paint.Style.FILL
    }
    canvas.drawRoundRect(rect, radius, radius, bgPaint)

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = when {
            isSelected -> AndroidColor.WHITE
            isDelayed -> AndroidColor.parseColor("#FF002B")
            else -> AndroidColor.parseColor("#181818")
        }
        style = Paint.Style.STROKE
        strokeWidth = strokeW
    }
    canvas.drawRoundRect(rect, radius, radius, borderPaint)

    val textY = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(label, rect.centerX(), textY, textPaint)
    return BitmapDrawable(context.resources, bmp)
}

private fun createEsriWorldStreetTileSource(): OnlineTileSourceBase = object : OnlineTileSourceBase(
    "EsriWorldStreetMap", 0, 19, 256, "",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        return "${baseUrl}$z/$y/$x"
    }
}

/**
 * Google/Apple Maps-style dark mode filter: inverts luminance while rotating hue 180 deg
 * so parks stay dark green, water stays deep blue, roads stay high-contrast, and labels stay crisp white.
 */
private fun createDarkModeMapColorFilter(): android.graphics.ColorMatrixColorFilter {
    val invert = android.graphics.ColorMatrix(
        floatArrayOf(
            -0.88f, 0f, 0f, 0f, 238f,
            0f, -0.88f, 0f, 0f, 240f,
            0f, 0f, -0.88f, 0f, 246f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    // Hue rotate 180 degrees to restore natural blue water / green parks / warm highways after invert
    val hue180 = android.graphics.ColorMatrix(
        floatArrayOf(
            -0.574f, 1.430f, 0.144f, 0f, 0f,
            0.426f, 0.430f, 0.144f, 0f, 0f,
            0.426f, 1.430f, -0.856f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    val sat = android.graphics.ColorMatrix().apply { setSaturation(0.72f) }
    val combined = android.graphics.ColorMatrix()
    combined.postConcat(invert)
    combined.postConcat(hue180)
    combined.postConcat(sat)
    return android.graphics.ColorMatrixColorFilter(combined)
}

private fun createLiveVehiclesMapView(
    context: Context,
    countryCode: String,
    initialTileSource: OnlineTileSourceBase,
    initialColorFilter: android.graphics.ColorFilter?
): MapView {
    val def = defaultCenterForCountry(countryCode)
    return MapView(context).apply {
        setTileSource(initialTileSource)
        isTilesScaledToDpi = true
        setMultiTouchControls(true)
        setBackgroundColor(AndroidColor.parseColor("#16181E"))
        overlayManager.tilesOverlay.loadingBackgroundColor = AndroidColor.parseColor("#16181E")
        overlayManager.tilesOverlay.loadingLineColor = AndroidColor.parseColor("#222632")
        overlayManager.tilesOverlay.setColorFilter(initialColorFilter)
        controller.setZoom(def.third)
        controller.setCenter(GeoPoint(def.first, def.second))
    }
}

private fun defaultCenterForCountry(code: String): Triple<Double, Double, Double> = when (code.lowercase()) {
    "sk" -> Triple(48.72, 19.65, 8.5)
    "nl" -> Triple(52.15, 5.29, 9.0)
    "ch" -> Triple(47.00, 8.20, 9.0)
    "lu" -> Triple(49.61, 6.13, 11.0)
    "dk" -> Triple(55.85, 11.20, 8.5)
    "ee" -> Triple(59.43, 24.75, 10.0)
    "ie" -> Triple(53.35, -6.26, 9.5)
    else -> Triple(50.08, 14.43, 11.5) // Prague / CZ
}

private fun isNearCountry(lat: Double, lon: Double, code: String): Boolean = when (code.lowercase()) {
    "cz" -> lat in 48.5..51.1 && lon in 12.0..18.9
    "sk" -> lat in 47.7..49.65 && lon in 16.8..22.6
    "nl" -> lat in 50.7..53.6 && lon in 3.3..7.3
    "ch" -> lat in 45.8..47.9 && lon in 5.9..10.5
    "lu" -> lat in 49.4..50.2 && lon in 5.7..6.6
    "dk" -> lat in 54.5..57.8 && lon in 8.0..15.2
    "ee" -> lat in 57.5..59.7 && lon in 21.7..28.3
    "ie" -> lat in 51.4..55.4 && lon in -10.5..-5.9
    else -> false
}

internal fun getLastKnownLocation(context: Context): Pair<Double, Double>? {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (!fine && !coarse) return null
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    for (p in providers) {
        val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull()
        if (loc != null) return loc.latitude to loc.longitude
    }
    return null
}
