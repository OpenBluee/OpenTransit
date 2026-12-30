package eu.openblue.transit.ui.main

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import eu.openblue.transit.data.JourneyItem
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.TripStopItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import org.osmdroid.tileprovider.MapTileProviderBasic
import android.graphics.Color as AndroidColor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JourneyMapDialog(
    originName: String,
    targetName: String,
    journey: JourneyItem,
    tripStopsCache: Map<Long, List<TripStopItem>>,
    overlays: MapOverlayData,
    showIredo: Boolean,
    showPid: Boolean,
    showIdsJmk: Boolean,
    showIdol: Boolean,
    showMetro: Boolean,
    onToggleIredo: () -> Unit,
    onTogglePid: () -> Unit,
    onToggleIdsJmk: () -> Unit,
    onToggleIdol: () -> Unit,
    onToggleMetro: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val mapView = remember {
        createDarkEsriMapView(context)
    }
    var walkRoutes by remember(journey) { mutableStateOf<Map<String, Pair<Int, List<GeoPoint>>>>(emptyMap()) }
    var segmentShapesByTripId by remember(journey) { mutableStateOf<Map<Long, Map<Pair<Long, Long>, List<GeoPoint>>>>(emptyMap()) }

    LaunchedEffect(journey) {
        val api = OpenTransitApi()
        val fetched = mutableMapOf<String, Pair<Int, List<GeoPoint>>>()
        journey.legs.filter { it.isTransfer }.forEach { leg ->
            val fLat = leg.departureStop.latitude
            val fLon = leg.departureStop.longitude
            val tLat = leg.arrivalStop.latitude
            val tLon = leg.arrivalStop.longitude
            if (fLat != 0.0 && fLon != 0.0 && tLat != 0.0 && tLon != 0.0) {
                val prof = if (leg.isBike) "bike" else "foot"
                val key = "$prof:$fLat,$fLon->$tLat,$tLon"
                runCatching {
                    val (distM, coords) = api.getWalkRoute(fLat, fLon, tLat, tLon, profile = prof)
                    if (coords.size >= 2) {
                        fetched[key] = distM to coords.map { GeoPoint(it.first, it.second) }
                    }
                }
            }
        }
        if (fetched.isNotEmpty()) {
            walkRoutes = fetched
        }
        val fetchedShapes = mutableMapOf<Long, Map<Pair<Long, Long>, List<GeoPoint>>>()
        journey.legs.mapNotNull { if (!it.isTransfer) it.trip?.tripId else null }.filter { it >= 0L }.distinct().forEach { tid ->
            runCatching {
                val segs = api.getTripSegmentShapes(tid)
                if (segs.isNotEmpty()) {
                    fetchedShapes[tid] = segs.mapValues { (_, pts) -> pts.map { GeoPoint(it.first, it.second) } }
                }
            }
        }
        if (fetchedShapes.isNotEmpty()) {
            segmentShapesByTripId = fetchedShapes
        }
    }

    DisposableEffect(Unit) {
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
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
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.86f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.Map),
                                contentDescription = null,
                                tint = WebColors.Accent,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    "$originName → $targetName",
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WebColors.TextPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    "${journey.departureTime} – ${journey.arrivalTime} (${formatDuration(journey.durationMinutes)})",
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
                                    contentDescription = tr("Zavřít mapu", "Close map"),
                                    tint = WebColors.TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Toggle pills only for systems used on this trip
                    if (journey.hasMetro || journey.hasPid || journey.hasIdsJmk || journey.hasIdol || journey.hasIredo) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (journey.hasMetro) {
                                MapTogglePill(
                                    label = "Metro",
                                    icon = CoolIcons.Subway,
                                    active = showMetro,
                                    activeBg = Color(0x2E0099FF),
                                    activeBorder = WebColors.Accent,
                                    activeFg = WebColors.AccentLight,
                                    onClick = onToggleMetro
                                )
                            }
                            if (journey.hasPid) {
                                MapTogglePill(
                                    label = tr("Zóny PID", "PID Zones"),
                                    icon = CoolIcons.Hexagon,
                                    active = showPid,
                                    activeBg = Color(0x2EEF4444),
                                    activeBorder = WebColors.PidBorder,
                                    activeFg = WebColors.PidFg,
                                    onClick = onTogglePid
                                )
                            }
                            if (journey.hasIdsJmk) {
                                MapTogglePill(
                                    label = tr("Zóny IDS JMK", "IDS JMK Zones"),
                                    icon = CoolIcons.Hexagon,
                                    active = showIdsJmk,
                                    activeBg = Color(0x2E10B981),
                                    activeBorder = WebColors.IdsJmkBorder,
                                    activeFg = WebColors.IdsJmkFg,
                                    onClick = onToggleIdsJmk
                                )
                            }
                            if (journey.hasIdol) {
                                MapTogglePill(
                                    label = tr("Zóny IDOL", "IDOL Zones"),
                                    icon = CoolIcons.Hexagon,
                                    active = showIdol,
                                    activeBg = Color(0x2EF59E0B),
                                    activeBorder = WebColors.IdolBorder,
                                    activeFg = WebColors.IdolFg,
                                    onClick = onToggleIdol
                                )
                            }
                            if (journey.hasIredo) {
                                MapTogglePill(
                                    label = tr("Zóny IREDO", "IREDO Zones"),
                                    icon = CoolIcons.Layers,
                                    active = showIredo,
                                    activeBg = Color(0x2E0099FF),
                                    activeBorder = WebColors.Accent,
                                    activeFg = WebColors.AccentLight,
                                    onClick = onToggleIredo
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = WebColors.Border)

                // Map body + floating legend
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        factory = { mapView },
                        modifier = Modifier.fillMaxSize(),
                        update = { mv ->
                            renderMapOverlays(
                                context = context,
                                mapView = mv,
                                journey = journey,
                                tripStopsCache = tripStopsCache,
                                walkRoutes = walkRoutes,
                                segmentShapesByTripId = segmentShapesByTripId,
                                overlays = overlays,
                                showIredo = showIredo && journey.hasIredo,
                                showPid = showPid && journey.hasPid,
                                showIdsJmk = showIdsJmk && journey.hasIdsJmk,
                                showIdol = showIdol && journey.hasIdol,
                                showMetro = showMetro && journey.hasMetro
                            )
                        }
                    )

                    // Floating legend matching styles.css .map-legend
                    Surface(
                        color = Color(0xE0121212),
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, bottom = 14.dp, end = 10.dp)
                    ) {
                        FlowRow(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LegendLineItem(tr("Trasa spoje", "Route"), WebColors.Accent, dashed = false)
                            if (journey.hasWalk) {
                                LegendLineItem(tr("Přesun pěšky", "Walk"), Color(0xFF94A3B8), dashed = true)
                            }
                            if (journey.hasIredo) {
                                LegendSwatchItem("IREDO", Color(0x593B82F6), Color(0xFF60A5FA))
                            }
                            if (journey.hasPid) {
                                LegendSwatchItem("PID", Color(0x47EF4444), Color(0xFFF87171))
                            }
                            if (journey.hasIdsJmk) {
                                LegendSwatchItem("IDS JMK", Color(0x4710B981), Color(0xFF34D399))
                            }
                            if (journey.hasIdol) {
                                LegendSwatchItem("IDOL", Color(0x47F59E0B), Color(0xFFFBBF24))
                            }
                            if (journey.hasMetro) {
                                val (metroColors, metroLabel) = when (ActiveCountryState.code) {
                                    "nl" -> listOf(WebColors.ObGreen, WebColors.ObOrange, WebColors.ObSky, WebColors.ObRed) to "Metro NL (50–54, A–E)"
                                    "ch" -> listOf(WebColors.ObSky, WebColors.ObRed) to "Metro Lausanne (M1 / M2)"
                                    "dk" -> listOf(WebColors.ObGreen, WebColors.ObYellow, WebColors.ObRed, WebColors.ObSky) to "Metro København (M1–M4)"
                                    else -> listOf(WebColors.ObGreen, WebColors.ObYellow, WebColors.ObRed) to "Metro A / B / C"
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        metroColors.forEach { c ->
                                            Box(Modifier.size(8.dp).clip(RoundedCornerShape(10.dp)).background(c))
                                        }
                                    }
                                    Text(metroLabel, fontSize = 11.5.sp, color = WebColors.TextSecondary)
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
private fun MapTogglePill(
    label: String,
    icon: Int,
    active: Boolean,
    activeBg: Color,
    activeBorder: Color,
    activeFg: Color,
    onClick: () -> Unit
) {
    Surface(
        color = if (active) activeBg else WebColors.Surface2,
        border = BorderStroke(1.dp, if (active) activeBorder else WebColors.Border),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = if (active) activeFg else WebColors.Accent,
                modifier = Modifier.size(15.dp)
            )
            Text(
                label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) activeFg else WebColors.TextPrimary
            )
        }
    }
}

@Composable
private fun LegendLineItem(label: String, color: Color, dashed: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (dashed) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.width(5.dp).height(3.dp).background(color, RoundedCornerShape(10.dp)))
                Box(Modifier.width(5.dp).height(3.dp).background(color, RoundedCornerShape(10.dp)))
                Box(Modifier.width(4.dp).height(3.dp).background(color, RoundedCornerShape(10.dp)))
            }
        } else {
            Box(Modifier.width(16.dp).height(3.dp).background(color, RoundedCornerShape(10.dp)))
        }
        Text(label, fontSize = 11.5.sp, color = WebColors.TextSecondary)
    }
}

@Composable
private fun LegendSwatchItem(label: String, fill: Color, stroke: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier
                .size(12.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(fill)
                .border(1.5.dp, stroke, RoundedCornerShape(10.dp))
        )
        Text(label, fontSize = 11.5.sp, color = WebColors.TextSecondary)
    }
}

private fun createDarkEsriMapView(context: Context): MapView {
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

    return MapView(context).apply {
        setTileSource(esriDarkBase)
        setMultiTouchControls(true)
        setBackgroundColor(AndroidColor.parseColor("#121212"))
        overlayManager.tilesOverlay.loadingBackgroundColor = AndroidColor.parseColor("#121212")
        overlayManager.tilesOverlay.loadingLineColor = AndroidColor.parseColor("#1E1E1E")
        controller.setZoom(9.0)
        controller.setCenter(GeoPoint(50.08, 14.43))
    }
}

private fun renderMapOverlays(
    context: Context,
    mapView: MapView,
    journey: JourneyItem,
    tripStopsCache: Map<Long, List<TripStopItem>>,
    walkRoutes: Map<String, Pair<Int, List<GeoPoint>>>,
    segmentShapesByTripId: Map<Long, Map<Pair<Long, Long>, List<GeoPoint>>> = emptyMap(),
    overlays: MapOverlayData,
    showIredo: Boolean,
    showPid: Boolean,
    showIdsJmk: Boolean,
    showIdol: Boolean,
    showMetro: Boolean
) {
    mapView.overlays.clear()

    // Add Esri Dark Gray labels overlay (matching web's second tileLayer)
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
    val refProvider = MapTileProviderBasic(context, esriDarkLabels)
    val refOverlay = TilesOverlay(refProvider, context).apply {
        loadingBackgroundColor = AndroidColor.TRANSPARENT
        loadingLineColor = AndroidColor.TRANSPARENT
    }
    mapView.overlays.add(refOverlay)

    val density = context.resources.displayMetrics.density

    // 1. IREDO polygons
    if (showIredo) {
        overlays.iredoZones.filter { it.allowed && it.polygon.size >= 3 }.forEach { z ->
            val poly = Polygon(mapView).apply {
                points = z.polygon.map { GeoPoint(it.lat, it.lon) }
                title = z.name
                outlinePaint.color = if (z.isEndpoint) AndroidColor.parseColor("#F260A5FA") else AndroidColor.parseColor("#BF3B82F6")
                outlinePaint.strokeWidth = (if (z.isEndpoint) 2f else 1.5f) * density
                fillPaint.color = if (z.isEndpoint) AndroidColor.parseColor("#523B82F6") else AndroidColor.parseColor("#243B82F6")
            }
            mapView.overlays.add(poly)
        }
    }

    // 2. PID polygons (with inner ring holes!)
    if (showPid) {
        overlays.pidZones.filter { it.isActive && it.polygon.size >= 3 }.reversed().forEach { z ->
            val poly = Polygon(mapView).apply {
                points = z.polygon.map { GeoPoint(it.lat, it.lon) }
                if (z.hole != null && z.hole.size >= 3) {
                    holes = listOf(z.hole.map { GeoPoint(it.lat, it.lon) })
                }
                title = "PID pásmo ${z.zone}"
                outlinePaint.color = AndroidColor.parseColor("#E6F87171")
                outlinePaint.strokeWidth = 2f * density
                fillPaint.color = AndroidColor.parseColor("#29EF4444")
            }
            mapView.overlays.add(poly)
        }
    }

    // 3. IDS JMK polygons
    if (showIdsJmk) {
        overlays.idsJmkZones.filter { it.isActive && it.polygon.size >= 3 }.forEach { z ->
            val poly = Polygon(mapView).apply {
                points = z.polygon.map { GeoPoint(it.lat, it.lon) }
                title = "IDS JMK zóna ${z.zone}"
                outlinePaint.color = AndroidColor.parseColor("#E634D399")
                outlinePaint.strokeWidth = 2f * density
                fillPaint.color = AndroidColor.parseColor("#2910B981")
            }
            mapView.overlays.add(poly)
        }
    }

    // 4. IDOL polygons
    if (showIdol) {
        overlays.idolZones.filter { it.isActive && it.polygon.size >= 3 }.forEach { z ->
            val poly = Polygon(mapView).apply {
                points = z.polygon.map { GeoPoint(it.lat, it.lon) }
                title = "IDOL zóna ${z.zone}"
                outlinePaint.color = AndroidColor.parseColor("#E6FBBF24")
                outlinePaint.strokeWidth = 2f * density
                fillPaint.color = AndroidColor.parseColor("#29F59E0B")
            }
            mapView.overlays.add(poly)
        }
    }

    // 5. Prague Metro A / B / C lines
    if (showMetro) {
        overlays.metroLines.forEach { line ->
            val pts = line.stations.filter { it.lat != 0.0 && it.lon != 0.0 }.map { GeoPoint(it.lat, it.lon) }
            if (pts.size >= 2) {
                val parsedColor = runCatching { AndroidColor.parseColor(line.color) }.getOrDefault(AndroidColor.CYAN)
                val pl = Polyline(mapView).apply {
                    setPoints(pts)
                    title = "Metro ${line.line}"
                    outlinePaint.color = parsedColor
                    outlinePaint.strokeWidth = 4f * density
                }
                mapView.overlays.add(pl)

                val dotIcon = createCircleMarkerDrawable(context, 4f, parsedColor, AndroidColor.parseColor("#121212"), 1.5f)
                line.stations.filter { it.lat != 0.0 && it.lon != 0.0 }.forEach { st ->
                    val m = Marker(mapView).apply {
                        position = GeoPoint(st.lat, st.lon)
                        title = "${st.name} (Metro ${line.line})"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = dotIcon
                    }
                    mapView.overlays.add(m)
                }
            }
        }
    }

    // 6. Route legs + stop circle markers
    val allPoints = mutableListOf<GeoPoint>()
    val endpointIcon = createCircleMarkerDrawable(context, 7f, AndroidColor.parseColor("#0099FF"), AndroidColor.WHITE, 2f)
    val midIcon = createCircleMarkerDrawable(context, 4f, AndroidColor.parseColor("#38BDF8"), AndroidColor.WHITE, 1f)

    journey.legs.forEach { leg ->
        if (leg.isTransfer) {
            val fLat = leg.departureStop.latitude
            val fLon = leg.departureStop.longitude
            val tLat = leg.arrivalStop.latitude
            val tLon = leg.arrivalStop.longitude
            val prof = if (leg.isBike) "bike" else "foot"
            val key = "$prof:$fLat,$fLon->$tLat,$tLon"
            val cachedWalk = walkRoutes[key]
            val pts = cachedWalk?.second ?: listOf(leg.departureStop, leg.arrivalStop)
                .filter { it.latitude != 0.0 && it.longitude != 0.0 }
                .map { GeoPoint(it.latitude, it.longitude) }
            if (pts.size >= 2) {
                val walkLine = Polyline(mapView).apply {
                    setPoints(pts)
                    title = if (leg.isBike) {
                        val km = if (cachedWalk != null && cachedWalk.first > 0) String.format(java.util.Locale.US, " • %.1f km", cachedWalk.first / 1000.0) else ""
                        "Sdílené kolo / koloběžka$km (cca ${leg.durationMinutes} min • nemusí být volné)"
                    } else if (cachedWalk != null && cachedWalk.first > 0) {
                        "Pěší přesun • ${cachedWalk.first} m (cca ${leg.durationMinutes} min)"
                    } else {
                        "Pěší přesun • cca ${leg.durationMinutes} min"
                    }
                    outlinePaint.color = AndroidColor.parseColor(if (leg.isBike) "#F0F59E0B" else "#E694A3B8")
                    outlinePaint.strokeWidth = (if (leg.isBike) 4f else 3.5f) * density
                    outlinePaint.pathEffect = DashPathEffect(floatArrayOf(7f * density, 6f * density), 0f)
                }
                mapView.overlays.add(walkLine)
                allPoints.addAll(pts)
            }
            return@forEach
        }

        val tripId = leg.trip?.tripId ?: -1L
        val cachedStops = if (tripId >= 0) tripStopsCache[tripId] else null
        val segStops: List<TripStopItem> = if (!cachedStops.isNullOrEmpty()) {
            val startPos = cachedStops.indexOfFirst { it.index == leg.departureStop.index }
            val endPos = if (startPos >= 0) {
                cachedStops.withIndex().indexOfFirst { (i, s) -> i >= startPos && s.index == leg.arrivalStop.index }
            } else -1
            if (startPos >= 0 && endPos >= startPos) {
                cachedStops.subList(startPos, endPos + 1)
            } else {
                listOf(
                    TripStopItem(leg.departureStop.index, leg.departureStop.name, leg.departureTime, leg.departureStop.latitude, leg.departureStop.longitude, leg.departureStop.zoneId, leg.departureStop.platformCode),
                    TripStopItem(leg.arrivalStop.index, leg.arrivalStop.name, leg.arrivalTime, leg.arrivalStop.latitude, leg.arrivalStop.longitude, leg.arrivalStop.zoneId, leg.arrivalStop.platformCode)
                )
            }
        } else {
            listOf(
                TripStopItem(leg.departureStop.index, leg.departureStop.name, leg.departureTime, leg.departureStop.latitude, leg.departureStop.longitude, leg.departureStop.zoneId, leg.departureStop.platformCode),
                TripStopItem(leg.arrivalStop.index, leg.arrivalStop.name, leg.arrivalTime, leg.arrivalStop.latitude, leg.arrivalStop.longitude, leg.arrivalStop.zoneId, leg.arrivalStop.platformCode)
            )
        }

        val metroComposeColor = pragueMetroColor(leg.trip)
        val legLineColorInt = if (metroComposeColor != null) {
            AndroidColor.rgb(
                (metroComposeColor.red * 255).toInt(),
                (metroComposeColor.green * 255).toInt(),
                (metroComposeColor.blue * 255).toInt()
            )
        } else {
            AndroidColor.parseColor("#F20099FF")
        }
        val legEndpointIcon = if (metroComposeColor != null) {
            createCircleMarkerDrawable(context, 7f, legLineColorInt, AndroidColor.WHITE, 2f)
        } else endpointIcon
        val legMidIcon = if (metroComposeColor != null) {
            createCircleMarkerDrawable(context, 4.5f, legLineColorInt, AndroidColor.WHITE, 1.2f)
        } else midIcon

        val tripShapes = if (tripId >= 0L) segmentShapesByTripId[tripId].orEmpty() else emptyMap()
        var usedCommunityShape = false
        val validStops = segStops.filter { it.latitude != 0.0 && it.longitude != 0.0 }
        val pts = mutableListOf<GeoPoint>()
        for (i in validStops.indices) {
            val cur = validStops[i]
            if (i == 0) {
                pts.add(GeoPoint(cur.latitude, cur.longitude))
            } else {
                val prev = validStops[i - 1]
                val segPts = tripShapes[prev.index to cur.index]
                if (segPts != null && segPts.size >= 2) {
                    usedCommunityShape = true
                    for (k in 1 until segPts.size) pts.add(segPts[k])
                } else {
                    pts.add(GeoPoint(cur.latitude, cur.longitude))
                }
            }
        }
        if (pts.size >= 2) {
            val baseSnippet = leg.trip?.headsign ?: ""
            val communityNote = if (usedCommunityShape) eu.openblue.transit.ui.theme.trStatic("Přesná trasa (komunita)", "Exact route (community)") else ""
            val routeLine = Polyline(mapView).apply {
                setPoints(pts)
                title = formatTripLabel(leg.trip)
                snippet = listOf(baseSnippet, communityNote).filter { it.isNotBlank() }.joinToString(" • ")
                outlinePaint.color = legLineColorInt
                outlinePaint.strokeWidth = 4f * density
            }
            mapView.overlays.add(routeLine)
            allPoints.addAll(pts)
        }

        segStops.forEachIndexed { idx, s ->
            if (s.latitude == 0.0 || s.longitude == 0.0) return@forEachIndexed
            val isEndpoint = idx == 0 || idx == segStops.lastIndex
            val details = buildString {
                append(s.time)
                if (s.platformCode.isNotBlank()) append(" • ${s.platformCode}")
                if (s.zoneId.isNotBlank()) append(" • ${s.zoneId}")
            }
            val m = Marker(mapView).apply {
                position = GeoPoint(s.latitude, s.longitude)
                title = s.name
                snippet = details
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = if (isEndpoint) legEndpointIcon else legMidIcon
            }
            mapView.overlays.add(m)
        }

        val liveLat = leg.trip?.liveLatitude
        val liveLon = leg.trip?.liveLongitude
        if (liveLat != null && liveLon != null && liveLat != 0.0 && liveLon != 0.0) {
            val dMin = leg.trip.liveDelaySeconds?.let { kotlin.math.round(it / 60.0).toInt() } ?: 0
            val dText = when {
                dMin >= 1 -> "+$dMin min"
                dMin <= -1 -> "$dMin min"
                else -> "Včas"
            }
            val liveColor = when {
                dMin >= 5 -> AndroidColor.parseColor("#EF4444")
                dMin >= 1 -> AndroidColor.parseColor("#F59E0B")
                else -> AndroidColor.parseColor("#22C55E")
            }
            val liveIcon = createCircleMarkerDrawable(context, 9f, liveColor, AndroidColor.WHITE, 2.5f)
            val livePt = GeoPoint(liveLat, liveLon)
            val liveMarker = Marker(mapView).apply {
                position = livePt
                title = "${formatTripLabel(leg.trip)} (LIVE GPS)"
                snippet = buildString {
                    append("Stav: $dText")
                    if (!leg.trip.liveDelayStopName.isNullOrBlank()) append(" • Naposledy: ${leg.trip.liveDelayStopName}")
                }
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = liveIcon
            }
            mapView.overlays.add(liveMarker)
            allPoints.add(livePt)
        }
    }

    if (allPoints.isNotEmpty() && mapView.tag != journey.departureTime + journey.arrivalTime) {
        mapView.tag = journey.departureTime + journey.arrivalTime
        mapView.post {
            if (allPoints.size == 1) {
                mapView.controller.setZoom(13.0)
                mapView.controller.setCenter(allPoints.first())
            } else {
                val bb = BoundingBox.fromGeoPoints(allPoints).increaseByScale(1.22f)
                mapView.zoomToBoundingBox(bb, false)
            }
        }
    }

    mapView.invalidate()
}

private fun createCircleMarkerDrawable(
    context: Context,
    radiusDp: Float,
    fillColor: Int,
    strokeColor: Int,
    strokeDp: Float
): BitmapDrawable {
    val d = context.resources.displayMetrics.density
    val r = radiusDp * d
    val s = strokeDp * d
    val size = ((r + s) * 2 + 2).toInt().coerceAtLeast(8)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = size / 2f
    val cy = size / 2f
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = s
        color = strokeColor
    }
    canvas.drawCircle(cx, cy, r, fillPaint)
    canvas.drawCircle(cx, cy, r, strokePaint)
    return BitmapDrawable(context.resources, bmp)
}

