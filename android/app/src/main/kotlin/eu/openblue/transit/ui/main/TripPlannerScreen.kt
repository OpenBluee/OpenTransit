package eu.openblue.transit.ui.main

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import eu.openblue.transit.data.JourneyItem
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.StopItem
import eu.openblue.transit.service.TrackedStop
import eu.openblue.transit.service.TrackedTripPayload
import eu.openblue.transit.service.TripTrackingController
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr
import eu.openblue.transit.ui.theme.trStatic
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private fun parsePlannedEpochMin(dateStr: String, timeStr: String): Long? {
    val m = Regex("""^(\d{2}):(\d{2})(?:\s*\(\+(\d+)d\))?$""").find(timeStr.trim()) ?: return null
    val date = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return null
    val h = m.groupValues[1].toLong()
    val min = m.groupValues[2].toLong()
    val extraDays = m.groupValues[3].toLongOrNull() ?: 0L
    val dt = date.plusDays(extraDays).atTime(h.toInt().coerceIn(0, 23), min.toInt().coerceIn(0, 59))
    return ChronoUnit.MINUTES.between(LocalDateTime.of(2020, 1, 1, 0, 0), dt)
}

private fun parsePlannedEpochMs(dateStr: String, timeStr: String): Long {
    val m = Regex("""^(\d{2}):(\d{2})(?:\s*\(\+(\d+)d\))?$""").find(timeStr.trim())
    val date = runCatching { LocalDate.parse(dateStr) }.getOrElse { LocalDate.now() }
    val h = m?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 23) ?: 0
    val min = m?.groupValues?.get(2)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
    val extraDays = m?.groupValues?.get(3)?.toLongOrNull() ?: 0L
    val dt = date.plusDays(extraDays).atTime(h, min)
    return dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

private fun formatPlannedDur(mins: Int): String {
    val abs = kotlin.math.abs(mins)
    val h = abs / 60
    val m = abs % 60
    return if (h > 0) "${h}h ${m}m" else "$m min"
}

private fun formatShortDateStr(dateStr: String): String {
    val p = dateStr.split("-")
    return if (p.size == 3) "${p[2].toIntOrNull() ?: p[2]}. ${p[1].toIntOrNull() ?: p[1]}." else dateStr
}

@Composable
fun TripPlannerSection(
    state: MainUiState,
    vm: MainScreenViewModel,
    nowMillis: Long,
    onPickNextLeg: (fromStop: StopItem?, departureIso: String?, country: String) -> Unit,
    onOpenFullMap: (JourneyItem) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { TripPlannerStore.ensureLoaded(context) }

    val trips = TripPlannerStore.trips
    val activeTrip = TripPlannerStore.activeTrip()
    val legs = activeTrip.legs

    var editingName by remember(activeTrip.id) { mutableStateOf(activeTrip.name) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importCodeInput by remember { mutableStateOf("") }
    var importBusy by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var isSharing by remember { mutableStateOf(false) }
    var isStartingTrack by remember { mutableStateOf(false) }
    val activeTracked by TripTrackingController.activeTrip.collectAsState()
    val isTrackingThisPlan = activeTracked?.trackingKey?.startsWith("plan_${activeTrip.id}_") == true

    var pendingTrackPayload by remember { mutableStateOf<TrackedTripPayload?>(null) }
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        pendingTrackPayload?.let { p ->
            TripTrackingController.startTracking(context, p)
            pendingTrackPayload = null
        }
    }

    // Drag & Drop state (ZERO arrow buttons — pure drag & drop!)
    var draggingLegId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val itemHeights = remember { mutableStateMapOf<String, Int>() }

    val plannerApi = remember { OpenTransitApi() }
    val pendingDeepLink = TripPlannerStore.pendingDeepLinkCode
    var deepLinkPreview by remember { mutableStateOf<SavedPlannedTrip?>(null) }
    var deepLinkLoading by remember { mutableStateOf(false) }
    var deepLinkFailed by remember { mutableStateOf(false) }

    LaunchedEffect(pendingDeepLink) {
        if (pendingDeepLink.isNullOrBlank()) {
            deepLinkPreview = null
            deepLinkLoading = false
            deepLinkFailed = false
            return@LaunchedEffect
        }
        deepLinkLoading = true
        deepLinkFailed = false
        val raw = plannerApi.fetchSharedTrip(pendingDeepLink)
        val parsed = raw?.let { TripPlannerStore.parseSharedTripPreview(it) }
        deepLinkLoading = false
        if (parsed != null) {
            deepLinkPreview = parsed
        } else {
            deepLinkPreview = null
            deepLinkFailed = true
        }
    }

    fun triggerPickNextLeg() {
        if (legs.isNotEmpty()) {
            val last = legs.last()
            val arrMin = parsePlannedEpochMin(last.dateStr, last.arrivalTime)
            val depIso = if (arrMin != null) {
                LocalDateTime.of(2020, 1, 1, 0, 0)
                    .plusMinutes(arrMin + 5)
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
            } else null
            onPickNextLeg(last.arrivalStop, depIso, last.country)
        } else {
            onPickNextLeg(null, null, ActiveCountryState.code)
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        // 1-click Import banner when opened from an opentransit.tadeasnosek.cz / transit.open-blue.eu link
        if (deepLinkLoading) {
            Surface(
                color = WebColors.AccentBg,
                border = BorderStroke(1.dp, WebColors.AccentBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = WebColors.AccentLight, modifier = Modifier.size(16.dp))
                    Text(tr("Načítám sdílenou cestu…", "Loading shared trip…"), fontSize = 13.sp, color = WebColors.TextPrimary)
                }
            }
        } else if (deepLinkPreview != null) {
            val preview = deepLinkPreview!!
            Surface(
                color = WebColors.AccentBg,
                border = BorderStroke(1.5.dp, WebColors.Accent),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tr("Sdílená cesta k importu", "Shared trip ready to import"),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = WebColors.AccentLight
                            )
                            Text(
                                "${preview.name} (${tr("${preview.legs.size} spojů", "${preview.legs.size} legs")})",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = WebColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            painterResource(CoolIcons.Close),
                            contentDescription = tr("Zavřít", "Dismiss"),
                            tint = WebColors.TextSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable {
                                    deepLinkPreview = null
                                    TripPlannerStore.clearPendingDeepLink()
                                }
                        )
                    }
                    Button(
                        onClick = {
                            val saved = TripPlannerStore.commitImportedTrip(context, preview)
                            deepLinkPreview = null
                            Toast.makeText(
                                context,
                                trStatic("Cesta „${saved.name}“ importována!", "Imported \"${saved.name}\"!"),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = WebColors.Accent, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(painterResource(CoolIcons.Download), null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Importovat cestu", "Import trip"), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (deepLinkFailed) {
            Surface(
                color = Color(0x22EF4444),
                border = BorderStroke(1.dp, Color(0x66EF4444)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Text(
                        tr("Sdílenou cestu se nepodařilo načíst.", "Could not load shared trip."),
                        fontSize = 12.5.sp,
                        color = Color(0xFFFCA5A5),
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        painterResource(CoolIcons.Close),
                        contentDescription = null,
                        tint = Color(0xFFFCA5A5),
                        modifier = Modifier.size(16.dp).clickable {
                            deepLinkFailed = false
                            TripPlannerStore.clearPendingDeepLink()
                        }
                    )
                }
            }
        }

        // Header Card: trip switcher + rename + share/map/delete + full-trip track button
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.BorderStrong),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(3.dp).background(WebColors.Accent))
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                // Trip switcher chips + New + Import
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    trips.forEach { trItem ->
                        val isSel = trItem.id == activeTrip.id
                        Surface(
                            color = if (isSel) WebColors.Accent else WebColors.Surface2,
                            border = BorderStroke(1.dp, if (isSel) WebColors.Accent else WebColors.BorderStrong),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable {
                                TripPlannerStore.selectTrip(trItem.id)
                            }
                        ) {
                            Text(
                                "${trItem.name} (${trItem.legs.size})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSel) Color.White else WebColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable {
                            TripPlannerStore.createTrip(context, trStatic("Cesta ${trips.size + 1}", "Trip ${trips.size + 1}"))
                        }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Icon(painterResource(CoolIcons.Plus), null, tint = WebColors.AccentLight, modifier = Modifier.size(13.dp))
                            Text(tr("Nová", "New"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextPrimary)
                        }
                    }
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable {
                            importCodeInput = ""
                            importError = null
                            showImportDialog = true
                        }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Icon(painterResource(CoolIcons.Download), null, tint = WebColors.AccentLight, modifier = Modifier.size(13.dp))
                            Text(tr("Import", "Import"), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextPrimary)
                        }
                    }
                }

                // Active trip rename + share + map + delete
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = editingName,
                        onValueChange = {
                            editingName = it
                            TripPlannerStore.renameActiveTrip(context, it)
                        },
                        singleLine = true,
                        placeholder = { Text(tr("Název cesty", "Trip name"), fontSize = 13.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = WebColors.Accent,
                            unfocusedBorderColor = WebColors.Border,
                            focusedTextColor = WebColors.TextPrimary,
                            unfocusedTextColor = WebColors.TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    if (legs.isNotEmpty()) {
                        Surface(
                            color = WebColors.Surface2,
                            border = BorderStroke(1.dp, WebColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable(enabled = !isSharing) {
                                isSharing = true
                                scope.launch {
                                    val id = plannerApi.createSharedTrip(TripPlannerStore.exportActiveTripJson())
                                    isSharing = false
                                    if (id != null) {
                                        val url = "${plannerApi.shareBaseUrl}/?trip=$id"
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("OpenTransit Trip", url))
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, activeTrip.name)
                                            putExtra(Intent.EXTRA_TEXT, "${activeTrip.name}\n$url")
                                        }
                                        context.startActivity(Intent.createChooser(sendIntent, trStatic("Sdílet cestu", "Share trip")))
                                    } else {
                                        Toast.makeText(context, trStatic("Nepodařilo se vytvořit odkaz", "Failed to create share link"), Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        ) {
                            if (isSharing) {
                                CircularProgressIndicator(strokeWidth = 2.dp, color = WebColors.AccentLight, modifier = Modifier.padding(10.dp).size(18.dp))
                            } else {
                                Icon(painterResource(CoolIcons.LogOut), contentDescription = tr("Sdílet", "Share"), tint = WebColors.AccentLight, modifier = Modifier.padding(10.dp).size(18.dp))
                            }
                        }
                        Surface(
                            color = WebColors.AccentBg,
                            border = BorderStroke(1.dp, WebColors.AccentBorder),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable {
                                val fakeJourney = JourneyItem(
                                    departureTime = legs.first().departureTime,
                                    arrivalTime = legs.last().arrivalTime,
                                    durationMinutes = legs.sumOf { it.durationMinutes },
                                    transfers = (legs.size - 1).coerceAtLeast(0),
                                    iredoFromZone = null, iredoToZone = null, iredoTariff = null,
                                    pidTariff = null, idsJmkTariff = null, idolFromZone = null,
                                    idolToZone = null, idolZones = emptyList(), idolTariff = null,
                                    cdTariff = null, regioJetQuery = null, regioJetTariff = null,
                                    tariffSplitStop = null,
                                    legs = legs.map { it.toLegItem() }
                                )
                                onOpenFullMap(fakeJourney)
                            }
                        ) {
                            Icon(painterResource(CoolIcons.Map), contentDescription = tr("Mapa", "Map"), tint = WebColors.AccentLight, modifier = Modifier.padding(10.dp).size(18.dp))
                        }
                    }
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable { TripPlannerStore.deleteActiveTrip(context) }
                    ) {
                        Icon(painterResource(CoolIcons.Trash), contentDescription = tr("Smazat", "Delete"), tint = Color(0xFFFCA5A5), modifier = Modifier.padding(10.dp).size(18.dp))
                    }
                }

                // Summary + Full-Trip Live Notification Tracking button
                if (legs.isNotEmpty()) {
                    val firstMin = parsePlannedEpochMin(legs.first().dateStr, legs.first().departureTime)
                    val lastMin = parsePlannedEpochMin(legs.last().dateStr, legs.last().arrivalTime)
                    val spanTxt = if (firstMin != null && lastMin != null && lastMin >= firstMin) {
                        " • ${formatPlannedDur((lastMin - firstMin).toInt())}"
                    } else ""
                    val countriesTxt = legs.map { it.country.uppercase() }.distinct().joinToString(" → ")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tr("${legs.size} spojů$spanTxt • $countriesTxt", "${legs.size} legs$spanTxt • $countriesTxt"),
                            fontSize = 12.sp,
                            color = WebColors.TextSecondary
                        )
                        if (legs.size > 1) {
                            Text(
                                tr("Přetáhni pro pořadí", "Drag to reorder"),
                                fontSize = 11.5.sp,
                                color = WebColors.TextTertiary
                            )
                        }
                    }

                    Surface(
                        color = if (isTrackingThisPlan) WebColors.Orange else WebColors.Accent,
                        border = BorderStroke(1.dp, if (isTrackingThisPlan) WebColors.Orange else WebColors.Accent),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isStartingTrack) {
                                if (isTrackingThisPlan) {
                                    TripTrackingController.stopTracking(context)
                                } else {
                                    isStartingTrack = true
                                    scope.launch {
                                        val builtPayloads = mutableListOf<TrackedTripPayload>()
                                        for ((idx, leg) in legs.withIndex()) {
                                            val bStop = TrackedStop(
                                                stopIndex = leg.departureStop.index,
                                                name = leg.departureStop.name,
                                                timeText = leg.departureTime,
                                                epochMs = parsePlannedEpochMs(leg.dateStr, leg.departureTime),
                                                lat = leg.departureStop.latitude,
                                                lon = leg.departureStop.longitude,
                                                platformCode = leg.departureStop.platformCode
                                            )
                                            val aStop = TrackedStop(
                                                stopIndex = leg.arrivalStop.index,
                                                name = leg.arrivalStop.name,
                                                timeText = leg.arrivalTime,
                                                epochMs = parsePlannedEpochMs(leg.dateStr, leg.arrivalTime),
                                                lat = leg.arrivalStop.latitude,
                                                lon = leg.arrivalStop.longitude,
                                                platformCode = leg.arrivalStop.platformCode
                                            )
                                            plannerApi.countryCode = leg.country
                                            val fullStops = runCatching { plannerApi.getTripStops(leg.trip.tripId) }.getOrDefault(emptyList())
                                            val rideStops = if (fullStops.size >= 2) {
                                                val sIdx = fullStops.indexOfFirst { it.index == leg.departureStop.index || (it.name == leg.departureStop.name && it.time == leg.departureTime) }
                                                val eIdx = fullStops.indexOfLast { it.index == leg.arrivalStop.index || (it.name == leg.arrivalStop.name && it.time == leg.arrivalTime) }
                                                if (sIdx >= 0 && eIdx > sIdx) {
                                                    fullStops.subList(sIdx, eIdx + 1).map { ts ->
                                                        TrackedStop(
                                                            stopIndex = ts.index,
                                                            name = ts.name,
                                                            timeText = ts.time,
                                                            epochMs = parsePlannedEpochMs(leg.dateStr, ts.time),
                                                            lat = ts.latitude,
                                                            lon = ts.longitude,
                                                            platformCode = ts.platformCode
                                                        )
                                                    }
                                                } else listOf(bStop, aStop)
                                            } else listOf(bStop, aStop)

                                            val lineLbl = leg.trip.routeShortName.ifBlank { leg.trip.shortName }.ifBlank { "Spoj" }
                                            builtPayloads.add(
                                                TrackedTripPayload(
                                                    trackingKey = "plan_${activeTrip.id}_$idx",
                                                    tripId = leg.trip.tripId,
                                                    baseDateStr = leg.dateStr,
                                                    lineLabel = lineLbl,
                                                    headsign = leg.trip.headsign,
                                                    agencyName = leg.trip.agencyName,
                                                    boardingStop = bStop,
                                                    alightingStop = aStop,
                                                    rideStops = rideStops,
                                                    chainIndex = idx,
                                                    chainTotal = legs.size,
                                                    tripPlanName = activeTrip.name
                                                )
                                            )
                                        }

                                        var chained: TrackedTripPayload? = null
                                        val tail = mutableListOf<TrackedTripPayload>()
                                        for (i in builtPayloads.lastIndex downTo 0) {
                                            val cur = builtPayloads[i].copy(upcomingLegs = tail.toList())
                                            tail.add(0, cur)
                                            chained = cur
                                        }
                                        isStartingTrack = false
                                        val root = chained ?: return@launch
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                        ) {
                                            pendingTrackPayload = root
                                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            TripTrackingController.startTracking(context, root)
                                            Toast.makeText(
                                                context,
                                                trStatic("Sledování celé cesty spuštěno (${legs.size} úseků)", "Full-trip tracking started (${legs.size} legs)"),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            if (isStartingTrack) {
                                CircularProgressIndicator(strokeWidth = 2.dp, color = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(tr("Načítám zastávky…", "Loading stops…"), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            } else if (isTrackingThisPlan) {
                                val curIdx = (activeTracked?.chainIndex ?: 0) + 1
                                val curTot = activeTracked?.chainTotal ?: legs.size
                                Icon(painterResource(CoolIcons.BellOff), null, tint = WebColors.OrangeInk, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    tr("Sleduji cestu (Úsek $curIdx/$curTot) • Ukončit", "Tracking trip (Leg $curIdx/$curTot) • Stop"),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WebColors.OrangeInk
                                )
                            } else {
                                Icon(painterResource(CoolIcons.BellRing), null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    tr("Sledovat celou cestu v notifikaci (${legs.size} úseků)", "Track full trip in notification (${legs.size} legs)"),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        // Timeline of draggable REAL LegRow cards (1:1 with Search!) + automatic layovers
        if (legs.isEmpty()) {
            Surface(
                color = WebColors.Surface1,
                border = BorderStroke(1.dp, WebColors.Border),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(20.dp)
                ) {
                    Icon(painterResource(CoolIcons.Route), null, tint = WebColors.Accent, modifier = Modifier.size(28.dp))
                    Text(
                        tr("Cesta je zatím prázdná", "No connections in this trip yet"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WebColors.TextPrimary
                    )
                    Text(
                        tr("Přidej spoje jeden po druhém přes vyhledávání níže (i přes různé země), nebo klepni na „+ Do cesty“ u libovolného výsledku.", "Add connections one by one using Search below (even across countries), or tap '+ Plan' on any search result."),
                        fontSize = 12.sp,
                        color = WebColors.TextSecondary
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                legs.forEachIndexed { idx, leg ->
                    if (idx > 0) {
                        val prev = legs[idx - 1]
                        val prevArr = parsePlannedEpochMin(prev.dateStr, prev.arrivalTime)
                        val curDep = parsePlannedEpochMin(leg.dateStr, leg.departureTime)
                        val diff = if (prevArr != null && curDep != null) (curDep - prevArr).toInt() else null
                        val (dotColor, txtColor, label) = when {
                            diff == null -> Triple(WebColors.Accent, WebColors.TextSecondary, tr("Přestup", "Transfer"))
                            diff < 0 -> Triple(Color(0xFFEF4444), Color(0xFFF87171), tr("Nestíhá se (−${formatPlannedDur(diff)})", "Missed by ${formatPlannedDur(diff)}"))
                            diff < 5 -> Triple(Color(0xFFF59E0B), Color(0xFFFBBF24), tr("Těsný přestup: ${formatPlannedDur(diff)}", "Tight transfer: ${formatPlannedDur(diff)}"))
                            else -> Triple(WebColors.Accent, WebColors.TextSecondary, tr("Přestup ${formatPlannedDur(diff)}", "${formatPlannedDur(diff)} layover"))
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = txtColor)
                            if (prev.country != leg.country) {
                                Surface(
                                    color = WebColors.AccentBg,
                                    border = BorderStroke(1.dp, WebColors.AccentBorder),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        "${prev.country.uppercase()} → ${leg.country.uppercase()}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = WebColors.AccentLight,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }

                    val isDragging = draggingLegId == leg.id
                    val legItem = remember(leg) { leg.toLegItem() }

                    Surface(
                        color = WebColors.Surface1,
                        border = BorderStroke(if (isDragging) 1.5.dp else 1.dp, if (isDragging) WebColors.Orange else WebColors.BorderStrong),
                        shape = RoundedCornerShape(10.dp),
                        shadowElevation = if (isDragging) 10.dp else 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 10f else 0f)
                            .graphicsLayer {
                                if (isDragging) {
                                    translationY = dragOffsetY
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                }
                            }
                            .onGloballyPositioned { coords ->
                                itemHeights[leg.id] = coords.size.height
                            }
                            .pointerInput(leg.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { draggingLegId = leg.id; dragOffsetY = 0f },
                                    onDragEnd = { draggingLegId = null; dragOffsetY = 0f },
                                    onDragCancel = { draggingLegId = null; dragOffsetY = 0f },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetY += dragAmount.y
                                        val curList = TripPlannerStore.activeTrip().legs
                                        val curIdx = curList.indexOfFirst { it.id == leg.id }
                                        if (curIdx >= 0) {
                                            val myH = (itemHeights[leg.id] ?: 180).toFloat()
                                            val threshold = myH * 0.65f
                                            if (dragOffsetY > threshold && curIdx < curList.lastIndex) {
                                                TripPlannerStore.moveLeg(context, curIdx, curIdx + 1)
                                                dragOffsetY -= myH
                                            } else if (dragOffsetY < -threshold && curIdx > 0) {
                                                TripPlannerStore.moveLeg(context, curIdx, curIdx - 1)
                                                dragOffsetY += myH
                                            }
                                        }
                                    }
                                )
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Vertical drag handle on the left (pure drag & drop, NO arrow buttons)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .width(24.dp)
                                    .padding(vertical = 22.dp)
                                    .pointerInput(leg.id) {
                                        detectVerticalDragGestures(
                                            onDragStart = { draggingLegId = leg.id; dragOffsetY = 0f },
                                            onDragEnd = { draggingLegId = null; dragOffsetY = 0f },
                                            onDragCancel = { draggingLegId = null; dragOffsetY = 0f },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                dragOffsetY += dragAmount
                                                val curList = TripPlannerStore.activeTrip().legs
                                                val curIdx = curList.indexOfFirst { it.id == leg.id }
                                                if (curIdx >= 0) {
                                                    val myH = (itemHeights[leg.id] ?: 180).toFloat()
                                                    val threshold = myH * 0.65f
                                                    if (dragOffsetY > threshold && curIdx < curList.lastIndex) {
                                                        TripPlannerStore.moveLeg(context, curIdx, curIdx + 1)
                                                        dragOffsetY -= myH
                                                    } else if (dragOffsetY < -threshold && curIdx > 0) {
                                                        TripPlannerStore.moveLeg(context, curIdx, curIdx - 1)
                                                        dragOffsetY += myH
                                                    }
                                                }
                                            }
                                        )
                                    }
                            ) {
                                repeat(3) {
                                    Box(Modifier.width(10.dp).height(2.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x55FFFFFF)))
                                }
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(top = 8.dp, bottom = 10.dp, end = 10.dp)
                            ) {
                                // Subtle top meta strip: country + date + remove
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Surface(
                                        color = WebColors.Orange,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            leg.country.uppercase(),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = WebColors.OrangeInk,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                    Text(
                                        formatShortDateStr(leg.dateStr),
                                        fontSize = 11.sp,
                                        color = WebColors.TextTertiary
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Icon(
                                        painterResource(CoolIcons.Close),
                                        contentDescription = tr("Odebrat", "Remove"),
                                        tint = WebColors.TextTertiary,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { TripPlannerStore.removeLeg(context, leg.id) }
                                    )
                                }

                                // Exact same LegRow component as Search Results & Departures!
                                LegRow(
                                    leg = legItem,
                                    baseDateStr = leg.dateStr,
                                    nowMillis = nowMillis,
                                    tripStops = state.tripStopsCache[leg.trip.tripId],
                                    onOpenTripDetail = {
                                        vm.setCountry(leg.country)
                                        vm.openTripDetail(legItem)
                                    },
                                    onOpenConnectionInfo = { tripInfo ->
                                        vm.setCountry(leg.country)
                                        vm.openConnectionInfo(tripInfo)
                                    },
                                    onPreloadTripStops = {
                                        vm.preloadTripStops(leg.trip.tripId)
                                    },
                                    cardColor = WebColors.Surface2,
                                    cardShape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // "+ Add next leg" button -> jumps straight to the real Search tab!
        Button(
            onClick = { triggerPickNextLeg() },
            colors = ButtonDefaults.buttonColors(containerColor = WebColors.Accent, contentColor = Color.White),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(painterResource(CoolIcons.Plus), null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (legs.isNotEmpty()) {
                    tr("Přidat další spoj (z ${legs.last().arrivalStop.name})", "Add next leg (from ${legs.last().arrivalStop.name})")
                } else {
                    tr("Přidat první spoj", "Add first connection")
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { if (!importBusy) showImportDialog = false },
            containerColor = WebColors.Surface1,
            title = {
                Text(tr("Importovat sdílenou cestu", "Import shared trip"), color = WebColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr("Vlož odkaz na cestu nebo 8znakový kód:", "Paste a trip link or 8-character code:"),
                        color = WebColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = importCodeInput,
                        onValueChange = { importCodeInput = it; importError = null },
                        singleLine = true,
                        placeholder = { Text("https://…/?trip=abcd1234", fontSize = 13.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = WebColors.Accent,
                            unfocusedBorderColor = WebColors.Border,
                            focusedTextColor = WebColors.TextPrimary,
                            unfocusedTextColor = WebColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (importError != null) {
                        Text(importError!!, color = Color(0xFFF87171), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !importBusy && importCodeInput.isNotBlank(),
                    onClick = {
                        val code = TripPlannerStore.extractShareCode(importCodeInput)
                        if (code.isBlank()) {
                            importError = trStatic("Neplatný odkaz nebo kód", "Invalid link or code")
                            return@TextButton
                        }
                        importBusy = true
                        scope.launch {
                            val raw = plannerApi.fetchSharedTrip(code)
                            importBusy = false
                            val imported = if (raw != null) TripPlannerStore.importSharedTripJson(context, raw) else null
                            if (imported != null) {
                                showImportDialog = false
                                Toast.makeText(
                                    context,
                                    trStatic("Cesta „${imported.name}“ importována!", "Imported \"${imported.name}\"!"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                importError = trStatic("Cestu se nepodařilo načíst", "Could not load shared trip")
                            }
                        }
                    }
                ) {
                    Text(if (importBusy) tr("Načítám…", "Loading…") else tr("Importovat", "Import"), color = WebColors.AccentLight, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(enabled = !importBusy, onClick = { showImportDialog = false }) {
                    Text(tr("Zrušit", "Cancel"), color = WebColors.TextSecondary)
                }
            }
        )
    }
}
