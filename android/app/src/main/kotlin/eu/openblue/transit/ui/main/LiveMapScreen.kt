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
import android.location.LocationManager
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
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.StopItem
import eu.openblue.transit.data.TripInfo
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.TilesOverlay

@Composable
internal fun LiveMapScreen(
    countryCode: String,
    onOpenTrip: (LegItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = remember { OpenTransitApi() }

    var selectedMode by remember { mutableStateOf("all") }
    var vehicles by remember { mutableStateOf<List<LiveVehicleItem>>(emptyList()) }
    var totalInCountry by remember { mutableIntStateOf(0) }
    var totalInView by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var selectedVehicle by remember { mutableStateOf<LiveVehicleItem?>(null) }
    var viewportTick by remember { mutableIntStateOf(0) }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    val mapView = remember { createLiveVehiclesMapView(context, countryCode) }
    val badgeCache = remember { HashMap<String, BitmapDrawable>() }
    val labelsOverlay = remember { createEsriDarkLabelsOverlay(context) }

    // Center on country change (if user hasn't explicitly centered on GPS in same country)
    LaunchedEffect(countryCode) {
        selectedVehicle = null
        val userLoc = getLastKnownLocation(context)
        val defaultCenter = defaultCenterForCountry(countryCode)
        if (userLoc != null && isNearCountry(userLoc.first, userLoc.second, countryCode)) {
            mapView.controller.setZoom(12.5)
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

    // Fetch live vehicles on viewport/mode/country change (debounced) + every 15s
    LaunchedEffect(countryCode, selectedMode, viewportTick, refreshTrigger) {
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
                // Keep selected vehicle updated with latest coordinates/delay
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

    // Redraw markers whenever vehicles or selection changes
    LaunchedEffect(vehicles, selectedVehicle) {
        mapView.overlays.clear()
        mapView.overlays.add(labelsOverlay)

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
                    selectedVehicle = v
                    true
                }
            }
            mapView.overlays.add(marker)
        }
        mapView.invalidate()
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            update = { it.onResume() },
            modifier = Modifier.fillMaxSize()
        )

        // Top floating controls: mode filters + live count
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
                    Surface(
                        color = if (active) WebColors.Accent else WebColors.Surface1.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, if (active) WebColors.Accent else WebColors.BorderStrong),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable { selectedMode = id }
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

            // Live status pill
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
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF00FF66))
                            )
                        }
                        val shownText = if (totalInView > vehicles.size) {
                            tr(
                                "${vehicles.size} z $totalInView ve výřezu ($totalInCountry živě)",
                                "${vehicles.size} of $totalInView in view ($totalInCountry live)"
                            )
                        } else {
                            tr(
                                "$totalInView ve výřezu • $totalInCountry živě",
                                "$totalInView in view • $totalInCountry live"
                            )
                        }
                        Text(
                            text = shownText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary
                        )
                    }
                }

                // My location + refresh buttons
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = WebColors.Surface1.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, WebColors.BorderStrong),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable {
                            scope.launch {
                                val loc = getLastKnownLocation(context)
                                if (loc != null) {
                                    mapView.controller.animateTo(GeoPoint(loc.first, loc.second))
                                    mapView.controller.setZoom(13.5)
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

                    Surface(
                        color = WebColors.Surface1.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, WebColors.BorderStrong),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable { refreshTrigger++ }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.RotateRight),
                                contentDescription = tr("Obnovit", "Refresh"),
                                tint = WebColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Empty hint when country has no GPS vehicles right now
        if (!isLoading && totalInCountry == 0) {
            Surface(
                color = WebColors.Surface1.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, WebColors.BorderStrong),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Text(
                    text = tr(
                        "Pro tuto zemi momentálně nejsou dostupné živé GPS polohy vozidel.",
                        "No live GPS vehicle positions available for this country right now."
                    ),
                    fontSize = 13.sp,
                    color = WebColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }

        // Bottom card for selected vehicle
        val sel = selectedVehicle
        if (sel != null) {
            LiveVehicleBottomCard(
                vehicle = sel,
                onDismiss = { selectedVehicle = null },
                onOpenDetail = {
                    val tripInfo = TripInfo(
                        tripId = sel.tripId,
                        shortName = sel.shortName,
                        routeShortName = sel.routeShortName.ifBlank { sel.line },
                        routeType = sel.routeType,
                        agencyName = sel.agencyName,
                        wheelchairAccessible = false,
                        headsign = sel.headsign,
                        routeId = "",
                        liveDelaySeconds = sel.delaySeconds,
                        liveDelayStopName = sourceDisplayName(sel.source),
                        liveLatitude = sel.lat,
                        liveLongitude = sel.lon
                    )
                    val dummyStop = StopItem(
                        index = -1L,
                        name = sel.headsign.ifBlank { sel.line },
                        latitude = sel.lat,
                        longitude = sel.lon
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
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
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

private fun createLiveVehiclesMapView(context: Context, countryCode: String): MapView {
    val esriDarkBase = object : OnlineTileSourceBase(
        "EsriDarkGrayBase", 0, 16, 256, "",
        arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/")
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            val z = MapTileIndex.getZoom(pMapTileIndex)
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            return "${baseUrl}$z/$y/$x"
        }
    }
    val def = defaultCenterForCountry(countryCode)
    return MapView(context).apply {
        setTileSource(esriDarkBase)
        setMultiTouchControls(true)
        setBackgroundColor(AndroidColor.parseColor("#121212"))
        overlayManager.tilesOverlay.loadingBackgroundColor = AndroidColor.parseColor("#121212")
        overlayManager.tilesOverlay.loadingLineColor = AndroidColor.parseColor("#1E1E1E")
        controller.setZoom(def.third)
        controller.setCenter(GeoPoint(def.first, def.second))
    }
}

private fun createEsriDarkLabelsOverlay(context: Context): TilesOverlay {
    val esriDarkLabels = object : OnlineTileSourceBase(
        "EsriDarkGrayRef", 0, 16, 256, "",
        arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/")
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            val z = MapTileIndex.getZoom(pMapTileIndex)
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            return "${baseUrl}$z/$y/$x"
        }
    }
    return TilesOverlay(MapTileProviderBasic(context, esriDarkLabels), context).apply {
        loadingBackgroundColor = AndroidColor.TRANSPARENT
        loadingLineColor = AndroidColor.TRANSPARENT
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

private fun getLastKnownLocation(context: Context): Pair<Double, Double>? {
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
