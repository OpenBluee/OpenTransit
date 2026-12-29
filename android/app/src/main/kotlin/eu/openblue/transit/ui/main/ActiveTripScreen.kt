package eu.openblue.transit.ui.main

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.TripReportItem
import eu.openblue.transit.data.TripStopItem
import eu.openblue.transit.service.LiveTrackingStatus
import eu.openblue.transit.service.TrackedStop
import eu.openblue.transit.service.TrackedTripPayload
import eu.openblue.transit.service.TripTrackingController
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.LocalIsEnglish
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr
import eu.openblue.transit.ui.theme.trStatic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.max

data class WazeReportSubOption(
    val id: String,
    val cs: String,
    val en: String,
    @DrawableRes val icon: Int
)

data class WazeReportCategory(
    val id: String,
    val cs: String,
    val en: String,
    val bg: Color,
    val fg: Color,
    @DrawableRes val icon: Int,
    val subs: List<WazeReportSubOption>
)

object WazeReportCatalog {
    val categories = listOf(
        WazeReportCategory(
            id = "crowded", cs = "Plný spoj", en = "Crowded",
            bg = Color(0xFFFF5514), fg = Color(0xFF101012), icon = CoolIcons.Armchair,
            subs = listOf(
                WazeReportSubOption("few_seats", "Málo míst", "Few seats", CoolIcons.Armchair),
                WazeReportSubOption("standing", "Jen stání", "Standing", CoolIcons.User),
                WazeReportSubOption("packed", "Narváno", "Packed", CoolIcons.Close),
                WazeReportSubOption("free_back", "Vzadu volno", "Space back", CoolIcons.ArrowLeft)
            )
        ),
        WazeReportCategory(
            id = "no_wifi", cs = "Wi-Fi", en = "Wi-Fi",
            bg = Color(0xFFFFD000), fg = Color(0xFF101012), icon = CoolIcons.Wifi,
            subs = listOf(
                WazeReportSubOption("down", "Nejde vůbec", "Down", CoolIcons.Wifi),
                WazeReportSubOption("no_net", "Bez internetu", "No internet", CoolIcons.Router),
                WazeReportSubOption("slow", "Pomalá", "Very slow", CoolIcons.Hourglass)
            )
        ),
        WazeReportCategory(
            id = "no_power", cs = "Zásuvky", en = "Sockets",
            bg = Color(0xFF00F0FF), fg = Color(0xFF101012), icon = CoolIcons.Plug,
            subs = listOf(
                WazeReportSubOption("dead", "Bez proudu", "No power", CoolIcons.Plug),
                WazeReportSubOption("partial", "Jen část", "Partial", CoolIcons.TriangleWarning),
                WazeReportSubOption("missing", "Nejsou tu", "None", CoolIcons.Close)
            )
        ),
        WazeReportCategory(
            id = "ac_issue", cs = "Klima", en = "AC / Heat",
            bg = Color(0xFF008CFF), fg = Color.White, icon = CoolIcons.Snowflake,
            subs = listOf(
                WazeReportSubOption("hot", "Vedro", "Too hot", CoolIcons.Gauge),
                WazeReportSubOption("cold", "Zima", "Too cold", CoolIcons.Snowflake),
                WazeReportSubOption("stuffy", "Nedýchatelno", "Stuffy", CoolIcons.CircleWarning)
            )
        ),
        WazeReportCategory(
            id = "platform_change", cs = "Nástupiště", en = "Platform",
            bg = Color(0xFFBB00FF), fg = Color.White, icon = CoolIcons.ArrowLeftRight,
            subs = listOf(
                WazeReportSubOption("track", "Jiná kolej", "New track", CoolIcons.ArrowLeftRight),
                WazeReportSubOption("moved", "Posunuto", "Moved stop", CoolIcons.MapPin),
                WazeReportSubOption("side", "Jiná strana", "Other side", CoolIcons.LogOut)
            )
        ),
        WazeReportCategory(
            id = "disruption", cs = "Porucha", en = "Incident",
            bg = Color(0xFFFF002B), fg = Color.White, icon = CoolIcons.TriangleWarning,
            subs = listOf(
                WazeReportSubOption("stopped", "Stojíme", "Stopped", CoolIcons.Clock),
                WazeReportSubOption("fault", "Závada", "Fault", CoolIcons.TriangleWarning),
                WazeReportSubOption("replacement", "Náhradní bus", "Bus repl.", CoolIcons.Bus),
                WazeReportSubOption("wc_closed", "Zavřené WC", "WC closed", CoolIcons.Toilet)
            )
        ),
        WazeReportCategory(
            id = "passenger_issue", cs = "Cestující", en = "Passenger",
            bg = Color(0xFFFF0088), fg = Color.White, icon = CoolIcons.CircleWarning,
            subs = listOf(
                WazeReportSubOption("loud", "Hluk", "Disruptive", CoolIcons.VolumeOff),
                WazeReportSubOption("aggressive", "Agresivita", "Aggressive", CoolIcons.CircleWarning),
                WazeReportSubOption("help", "Pomoc", "Needs help", CoolIcons.PhoneCall)
            )
        ),
        WazeReportCategory(
            id = "staff_issue", cs = "Posádka", en = "Crew",
            bg = Color(0xFF5500FF), fg = Color.White, icon = CoolIcons.User,
            subs = listOf(
                WazeReportSubOption("rude", "Nepříjemný", "Unpleasant", CoolIcons.User),
                WazeReportSubOption("unsafe", "Rychlá jízda", "Reckless", CoolIcons.Gauge),
                WazeReportSubOption("doors", "Dveře", "Missed doors", CoolIcons.LogIn)
            )
        )
    )

    fun byId(id: String): WazeReportCategory =
        categories.firstOrNull { it.id == id } ?: categories.first()
}

fun getAnonymousClientId(context: Context): String {
    val prefs = context.getSharedPreferences("opentransit_prefs", Context.MODE_PRIVATE)
    var id = prefs.getString("anon_client_id", null)
    if (id.isNullOrBlank()) {
        id = "and-" + UUID.randomUUID().toString().replace("-", "").take(14)
        prefs.edit().putString("anon_client_id", id).apply()
    }
    return id
}

private fun formatReportAge(iso: String, isEn: Boolean): String {
    return runCatching {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val clean = iso.substringBefore('.').removeSuffix("Z")
        val parsed = fmt.parse(clean)?.time ?: return@runCatching ""
        val min = max(0L, (System.currentTimeMillis() - parsed) / 60_000L)
        when {
            min < 1L -> if (isEn) "just now" else "právě teď"
            min < 60L -> if (isEn) "${min}m ago" else "před ${min} min"
            else -> if (isEn) "${min / 60}h ago" else "před ${min / 60} h"
        }
    }.getOrDefault("")
}

@Composable
fun ActiveTripScreen(
    trip: TrackedTripPayload,
    status: LiveTrackingStatus,
    nowMillis: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isEn = LocalIsEnglish.current
    val scope = rememberCoroutineScope()
    val api = remember(ActiveCountryState.code) {
        OpenTransitApi().apply { countryCode = ActiveCountryState.code }
    }
    val clientId = remember { getAnonymousClientId(context) }

    var reports by remember(trip.tripId) { mutableStateOf<List<TripReportItem>>(emptyList()) }
    var isLoadingReports by remember(trip.tripId) { mutableStateOf(true) }
    var showReportSheet by remember { mutableStateOf(false) }
    var showStopsList by remember { mutableStateOf(false) }
    val myVotes = remember { mutableStateMapOf<String, String>() }

    // Fetch & periodically refresh live reports for the active trip
    LaunchedEffect(trip.tripId, trip.baseDateStr) {
        while (true) {
            runCatching {
                api.getTripReports(trip.tripId, ActiveCountryState.code, trip.baseDateStr)
            }.onSuccess {
                reports = it
                isLoadingReports = false
            }.onFailure {
                isLoadingReports = false
            }
            delay(30_000L)
        }
    }

    val delayMs = (status.delaySeconds ?: 0) * 1000L
    val stops = trip.rideStops
    val nextIdx = (status.lastReachedStopIdx + 1).coerceIn(0, max(0, stops.lastIndex))
    val nextStop = stops.getOrNull(nextIdx) ?: trip.alightingStop
    val remainingStops = max(0, stops.lastIndex - status.lastReachedStopIdx)
    val progress = if (stops.size > 1) {
        ((status.lastReachedStopIdx + 1).toFloat() / stops.size.toFloat()).coerceIn(0.05f, 1f)
    } else 0.5f

    val nextEtaMin = max(0, (((nextStop.epochMs + delayMs) - nowMillis) / 60_000L).toInt())
    val exitEtaMin = max(0, (((trip.alightingStop.epochMs + delayMs) - nowMillis) / 60_000L).toInt())
    val delayMin = (status.delaySeconds ?: 0) / 60

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF00FF66))
                        )
                        Text(
                            text = tr("Aktuální spoj", "Active trip"),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = WebColors.TextPrimary
                        )
                        if (trip.chainTotal > 1) {
                            Surface(color = WebColors.Surface2, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = "${trip.chainIndex + 1}/${trip.chainTotal}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WebColors.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Surface(
                        color = Color(0x22FF002B),
                        border = BorderStroke(1.dp, Color(0x66FF002B)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable { TripTrackingController.stopTracking(context) }
                    ) {
                        Text(
                            text = tr("Ukončit", "Stop"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFF5C77),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Live Progress Card (notification & widget style)
            item {
                Surface(
                    color = WebColors.Surface1,
                    border = BorderStroke(1.dp, WebColors.BorderStrong),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(color = WebColors.Accent, shape = RoundedCornerShape(7.dp)) {
                                    Text(
                                        text = trip.lineLabel,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                    )
                                }
                                if (delayMin != 0) {
                                    Surface(
                                        color = if (delayMin > 0) Color(0xFFFF5514) else Color(0xFF00FF66),
                                        shape = RoundedCornerShape(7.dp)
                                    ) {
                                        Text(
                                            text = if (delayMin > 0) "+${delayMin} min" else "${delayMin} min",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF101012),
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            Surface(
                                color = if (status.hasGpsFix) Color(0xFF00FF66) else WebColors.Surface2,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = if (status.hasGpsFix) tr("Z MÍSTA", "ON-SITE") else "GPS…",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (status.hasGpsFix) Color(0xFF101012) else WebColors.TextTertiary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                                )
                            }
                        }

                        // Next stop + ETA
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("PŘÍŠTÍ ZASTÁVKA", "NEXT STOP"),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WebColors.TextTertiary,
                                    letterSpacing = 0.5.sp
                                )
                                Text(
                                    text = nextStop.name,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = WebColors.TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (nextEtaMin <= 0) tr("teď", "now") else tr("za $nextEtaMin min", "in ${nextEtaMin}m"),
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF008CFF)
                            )
                        }

                        LinearProgressIndicator(
                            progress = { progress },
                            color = WebColors.Accent,
                            trackColor = WebColors.Surface2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(99.dp))
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${tr("Výstup:", "Exit:")} ${trip.alightingStop.name}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = WebColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = tr("$remainingStops zast. • ${exitEtaMin} min", "$remainingStops stops • ${exitEtaMin}m"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextSecondary
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = WebColors.Surface2,
                                border = BorderStroke(1.dp, WebColors.Accent.copy(alpha = 0.55f)),
                                shape = RoundedCornerShape(7.dp),
                                modifier = Modifier.clickable { TripTrackingController.openChangeExitPicker() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(CoolIcons.MapPin),
                                        contentDescription = null,
                                        tint = WebColors.AccentLight,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = tr("Změnit", "Change"),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = WebColors.AccentLight
                                    )
                                }
                            }
                        }

                        // Upcoming transfer if full-trip tracking
                        val nextLeg = trip.upcomingLegs.firstOrNull()
                        if (nextLeg != null) {
                            Surface(
                                color = WebColors.Surface2,
                                border = BorderStroke(1.dp, WebColors.Border),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(CoolIcons.ArrowLeftRight),
                                        contentDescription = null,
                                        tint = Color(0xFFFF5514),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "${tr("Následuje", "Next leg")}: ${nextLeg.lineLabel} (${nextLeg.boardingStop.timeText})",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = WebColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Collapsible upcoming stops list
            if (stops.isNotEmpty()) {
                item {
                    Surface(
                        color = WebColors.Surface1,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(13.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showStopsList = !showStopsList }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("Zastávky na trase (${stops.size})", "Stops on route (${stops.size})"),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WebColors.TextPrimary
                                )
                                Icon(
                                    painter = painterResource(if (showStopsList) CoolIcons.ChevronUp else CoolIcons.ChevronDown),
                                    contentDescription = null,
                                    tint = WebColors.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (showStopsList) {
                                Column(
                                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    stops.forEachIndexed { idx, st ->
                                        val passed = idx <= status.lastReachedStopIdx
                                        val isNext = idx == nextIdx
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                                        ) {
                                            Text(
                                                text = st.timeText,
                                                fontSize = 12.sp,
                                                fontWeight = if (isNext) FontWeight.Bold else FontWeight.Medium,
                                                color = if (passed) WebColors.TextTertiary else WebColors.TextPrimary,
                                                modifier = Modifier.width(42.dp)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(if (isNext) 9.dp else 7.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        when {
                                                            passed -> WebColors.BorderStrong
                                                            isNext -> Color(0xFF00FF66)
                                                            idx == stops.lastIndex -> Color(0xFFFF5514)
                                                            else -> WebColors.Accent
                                                        }
                                                    )
                                            )
                                            Text(
                                                text = st.name,
                                                fontSize = 12.5.sp,
                                                fontWeight = if (isNext || idx == stops.lastIndex) FontWeight.Bold else FontWeight.Normal,
                                                color = if (passed) WebColors.TextTertiary else WebColors.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live Passenger Reports Feed
            item {
                TripReportsSection(
                    reports = reports,
                    isLoading = isLoadingReports,
                    myVotes = myVotes,
                    onVote = { rep, action ->
                        scope.launch {
                            runCatching { api.voteTripReport(rep.id, action, clientId) }
                                .onSuccess { (updated, hidden) ->
                                    myVotes[rep.id] = action
                                    reports = if (hidden) {
                                        reports.filterNot { it.id == rep.id }
                                    } else if (updated != null) {
                                        reports.map { if (it.id == rep.id) updated else it }
                                    } else reports
                                }
                        }
                    },
                    onAddClick = { showReportSheet = true }
                )
            }
        }

        // Waze-style Floating Report Button (bottom-right)
        Surface(
            color = Color(0xFFFF5514),
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 8.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp)
                .clickable { showReportSheet = true }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    painter = painterResource(CoolIcons.Plus),
                    contentDescription = null,
                    tint = Color(0xFF101012),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = tr("Nahlásit", "Report"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF101012)
                )
            }
        }
    }

    if (showReportSheet) {
        WazeReportDialog(
            isOnSite = true,
            onDismiss = { showReportSheet = false },
            onSubmit = { catId, subId, note, onError ->
                scope.launch {
                    runCatching {
                        api.submitTripReport(
                            tripId = trip.tripId,
                            category = catId,
                            subCategory = subId,
                            note = note,
                            onSite = true,
                            clientId = clientId,
                            country = ActiveCountryState.code,
                            date = trip.baseDateStr
                        )
                    }.onSuccess { created ->
                        myVotes[created.id] = "confirm"
                        reports = listOf(created) + reports.filterNot { it.id == created.id }
                        showReportSheet = false
                    }.onFailure { err ->
                        onError(err.message ?: trStatic("Nepodařilo se odeslat hlášení.", "Could not send report."))
                    }
                }
            }
        )
    }
}

@Composable
fun TripReportsSection(
    reports: List<TripReportItem>,
    isLoading: Boolean,
    myVotes: Map<String, String>,
    onVote: (TripReportItem, String) -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isEn = LocalIsEnglish.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("HLÁŠENÍ NA TOMTO SPOJI", "REPORTS ON THIS TRIP"),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = WebColors.TextTertiary,
                letterSpacing = 0.5.sp
            )
            Surface(
                color = Color(0xFFFF5514),
                shape = RoundedCornerShape(7.dp),
                modifier = Modifier.clickable { onAddClick() }
            ) {
                Text(
                    text = "+ ${tr("Nahlásit", "Report")}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF101012),
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }

        if (isLoading && reports.isEmpty()) {
            Text(
                text = tr("Načítám hlášení…", "Loading reports…"),
                fontSize = 12.sp,
                color = WebColors.TextTertiary
            )
        } else if (reports.isEmpty()) {
            Surface(
                color = WebColors.Surface1,
                border = BorderStroke(1.dp, WebColors.Border),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = tr("Vše v pořádku — žádná aktivní hlášení.", "All clear — no active passenger reports."),
                    fontSize = 12.5.sp,
                    color = WebColors.TextTertiary,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            reports.forEach { rep ->
                val cat = WazeReportCatalog.byId(rep.category)
                val subObj = cat.subs.firstOrNull { it.id == rep.subCategory }
                val catLabel = if (isEn) cat.en else cat.cs
                val subLabel = subObj?.let { if (isEn) it.en else it.cs } ?: rep.subCategory
                val title = if (!subLabel.isNullOrBlank()) "$catLabel · $subLabel" else catLabel
                val iconRes = subObj?.icon ?: cat.icon
                val myVote = myVotes[rep.id]

                Surface(
                    color = WebColors.Surface1,
                    border = BorderStroke(1.dp, WebColors.BorderStrong),
                    shape = RoundedCornerShape(13.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(cat.bg)
                                ) {
                                    Icon(
                                        painter = painterResource(iconRes),
                                        contentDescription = null,
                                        tint = cat.fg,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = title,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = WebColors.TextPrimary
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (rep.onSite) {
                                            Surface(color = Color(0xFF00FF66), shape = RoundedCornerShape(4.dp)) {
                                                Text(
                                                    text = tr("Z MÍSTA", "ON-SITE"),
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = Color(0xFF101012),
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        val age = formatReportAge(rep.createdAtUtc, isEn)
                                        if (age.isNotEmpty()) {
                                            Text(text = age, fontSize = 11.sp, color = WebColors.TextTertiary)
                                        }
                                    }
                                }
                            }
                        }

                        if (!rep.note.isNullOrBlank()) {
                            Text(
                                text = rep.note,
                                fontSize = 12.5.sp,
                                color = WebColors.TextSecondary,
                                modifier = Modifier.padding(start = 43.dp)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 43.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = if (myVote == "confirm") WebColors.Accent else WebColors.Surface2,
                                border = BorderStroke(1.dp, if (myVote == "confirm") WebColors.Accent else WebColors.BorderStrong),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onVote(rep, "confirm") }
                            ) {
                                Text(
                                    text = "${tr("Potvrdit", "Confirm")} (${rep.confirms})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (myVote == "confirm") Color.White else WebColors.TextPrimary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 7.dp)
                                )
                            }
                            Surface(
                                color = if (myVote == "resolve") Color(0xFF00FF66) else WebColors.Surface2,
                                border = BorderStroke(1.dp, if (myVote == "resolve") Color(0xFF00FF66) else WebColors.BorderStrong),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onVote(rep, "resolve") }
                            ) {
                                Text(
                                    text = "${tr("Už OK", "Resolved")} (${rep.resolved})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (myVote == "resolve") Color(0xFF101012) else WebColors.TextPrimary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 7.dp)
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
fun WazeReportDialog(
    isOnSite: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (category: String, subCategory: String?, note: String?, onError: (String) -> Unit) -> Unit
) {
    val isEn = LocalIsEnglish.current
    var selectedCat by remember { mutableStateOf<WazeReportCategory?>(null) }
    var selectedSub by remember { mutableStateOf<WazeReportSubOption?>(null) }
    var showNote by remember { mutableStateOf(false) }
    var noteText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.BorderStrong),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (selectedCat != null) {
                            Surface(
                                color = WebColors.Surface2,
                                border = BorderStroke(1.dp, WebColors.BorderStrong),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.clickable {
                                    selectedCat = null
                                    selectedSub = null
                                    showNote = false
                                    errorMsg = null
                                }
                            ) {
                                Text(
                                    text = "← ${tr("Zpět", "Back")}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = WebColors.TextPrimary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                        Text(
                            text = selectedCat?.let { if (isEn) it.en else it.cs }
                                ?: tr("Co se děje ve spoji?", "What's happening?"),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = WebColors.TextPrimary
                        )
                    }
                    Icon(
                        painter = painterResource(CoolIcons.Close),
                        contentDescription = null,
                        tint = WebColors.TextTertiary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { onDismiss() }
                    )
                }

                val cat = selectedCat
                if (cat == null) {
                    // Step 1: 4x2 circular Waze icons
                    WazeReportCatalog.categories.chunked(4).forEach { rowCats ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            rowCats.forEach { item ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            selectedCat = item
                                            selectedSub = null
                                            showNote = false
                                            errorMsg = null
                                        }
                                        .padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(item.bg)
                                    ) {
                                        Icon(
                                            painter = painterResource(item.icon),
                                            contentDescription = null,
                                            tint = item.fg,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = if (isEn) item.en else item.cs,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = WebColors.TextPrimary,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Step 2: Circular sub-option icons
                    cat.subs.chunked(3).forEach { rowSubs ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            rowSubs.forEach { sub ->
                                val isSel = selectedSub?.id == sub.id
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { selectedSub = if (isSel) null else sub }
                                        .padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(CircleShape)
                                            .background(cat.bg)
                                            .then(
                                                if (isSel) Modifier.border(3.dp, Color.White, CircleShape)
                                                else Modifier
                                            )
                                    ) {
                                        Icon(
                                            painter = painterResource(sub.icon),
                                            contentDescription = null,
                                            tint = cat.fg,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = if (isEn) sub.en else sub.cs,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        color = if (isSel) Color.White else WebColors.TextSecondary,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }

                    if (!showNote) {
                        Surface(
                            color = Color.Transparent,
                            border = BorderStroke(1.dp, WebColors.BorderStrong),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showNote = true }
                        ) {
                            Text(
                                text = "+ ${tr("Přidat volitelnou poznámku", "Add optional note")}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { if (it.length <= 120) noteText = it },
                            placeholder = {
                                Text(
                                    tr("Krátká poznámka (max 120 znaků)…", "Short note (max 120 chars)…"),
                                    fontSize = 12.5.sp,
                                    color = WebColors.TextTertiary
                                )
                            },
                            singleLine = false,
                            maxLines = 2,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = WebColors.Accent,
                                unfocusedBorderColor = WebColors.BorderStrong,
                                focusedTextColor = WebColors.TextPrimary,
                                unfocusedTextColor = WebColors.TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (!errorMsg.isNullOrBlank()) {
                        Text(
                            text = errorMsg!!,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFF002B)
                        )
                    }

                    Button(
                        onClick = {
                            if (isSending) return@Button
                            isSending = true
                            errorMsg = null
                            onSubmit(cat.id, selectedSub?.id, noteText.trim().ifBlank { null }) { err ->
                                isSending = false
                                errorMsg = err
                            }
                        },
                        enabled = !isSending,
                        colors = ButtonDefaults.buttonColors(containerColor = WebColors.Accent),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isSending) tr("Odesílám…", "Sending…")
                            else if (isOnSite) tr("Odeslat hlášení (Z místa)", "Send report (On-site)")
                            else tr("Odeslat hlášení", "Send report"),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChangeAlightingStopDialog(
    trip: TrackedTripPayload,
    status: LiveTrackingStatus,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val api = remember(ActiveCountryState.code) {
        OpenTransitApi().apply { countryCode = ActiveCountryState.code }
    }
    var fullStops by remember(trip.tripId) { mutableStateOf<List<TrackedStop>?>(null) }
    var loading by remember(trip.tripId) { mutableStateOf(true) }

    LaunchedEffect(trip.tripId, trip.baseDateStr) {
        loading = true
        val fetched = if (trip.tripId > 0L) {
            runCatching { api.getTripStops(trip.tripId) }.getOrNull()
        } else null
        if (!fetched.isNullOrEmpty()) {
            var prevMs = 0L
            val converted = fetched.mapNotNull { st ->
                var ms = parseScheduleEpochMs(trip.baseDateStr, st.time) ?: return@mapNotNull null
                if (prevMs > 0L && ms < prevMs - 6 * 3600_000L) {
                    ms += 24 * 3600_000L
                }
                prevMs = ms
                TrackedStop(
                    stopIndex = st.index,
                    name = st.name,
                    timeText = st.time,
                    epochMs = ms,
                    lat = st.latitude,
                    lon = st.longitude,
                    platformCode = st.platformCode
                )
            }
            fullStops = if (converted.size >= 2) converted else trip.rideStops
        } else {
            fullStops = trip.rideStops
        }
        loading = false
    }

    val allStops = fullStops ?: trip.rideStops
    val boardIdxInFull = remember(allStops, trip.boardingStop.stopIndex) {
        allStops.indexOfFirst { it.stopIndex == trip.boardingStop.stopIndex }.coerceAtLeast(0)
    }
    val currentStopIdxInFull = remember(allStops, boardIdxInFull, status.lastReachedStopIdx, trip.rideStops) {
        val reached = trip.rideStops.getOrNull(status.lastReachedStopIdx)
        if (reached != null) {
            allStops.indexOfFirst { it.stopIndex == reached.stopIndex }.coerceAtLeast(boardIdxInFull)
        } else {
            boardIdxInFull
        }
    }
    val candidateIndices = remember(allStops, currentStopIdxInFull) {
        ((currentStopIdxInFull + 1)..allStops.lastIndex).toList()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.BorderStrong),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Změnit cílovou zastávku", "Change destination stop"),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = WebColors.TextPrimary
                        )
                        Text(
                            text = "${trip.lineLabel} • ${tr("Nástup", "Board")}: ${trip.boardingStop.name}",
                            fontSize = 12.sp,
                            color = WebColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        color = WebColors.Surface2,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .size(32.dp)
                            .clickable(onClick = onDismiss)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(CoolIcons.Close),
                                contentDescription = tr("Zavřít", "Close"),
                                tint = WebColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (loading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.CircularProgressIndicator(
                            color = WebColors.Accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            tr("Načítám zastávky spoje…", "Loading trip stops…"),
                            fontSize = 13.sp,
                            color = WebColors.TextSecondary
                        )
                    }
                } else if (candidateIndices.isEmpty()) {
                    Text(
                        tr("Spoj už je na poslední zastávce.", "The vehicle is already at the final stop."),
                        fontSize = 13.sp,
                        color = WebColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(380.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(candidateIndices.size) { pos ->
                            val fullIdx = candidateIndices[pos]
                            val stop = allStops[fullIdx]
                            val isCurrentExit = stop.stopIndex == trip.alightingStop.stopIndex
                            val stopsAway = fullIdx - currentStopIdxInFull
                            Surface(
                                color = if (isCurrentExit) WebColors.Accent.copy(alpha = 0.16f) else WebColors.Surface2,
                                border = BorderStroke(
                                    1.dp,
                                    if (isCurrentExit) WebColors.Accent else WebColors.Border
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val sliced = allStops.subList(boardIdxInFull, fullIdx + 1)
                                        TripTrackingController.changeAlightingStop(context, stop, sliced)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = stop.timeText,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isCurrentExit) WebColors.AccentLight else WebColors.TextSecondary
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stop.name,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = WebColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(tr("+$stopsAway zast.", "+$stopsAway stops"))
                                                if (stop.platformCode.isNotBlank()) {
                                                    append(" • ${tr("nást.", "plat.")} ${stop.platformCode}")
                                                }
                                            },
                                            fontSize = 11.5.sp,
                                            color = WebColors.TextTertiary
                                        )
                                    }
                                    if (isCurrentExit) {
                                        Surface(
                                            color = WebColors.Accent,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = tr("Výstup", "Exit"),
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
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
    }
}
