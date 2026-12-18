package eu.openblue.transit.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.openblue.transit.data.DepartureBoardResponse
import eu.openblue.transit.data.JourneyItem
import eu.openblue.transit.data.LegItem
import eu.openblue.transit.data.TripInfo
import eu.openblue.transit.data.TripStopItem
import androidx.compose.ui.res.painterResource
import android.text.format.DateFormat
import androidx.compose.ui.platform.LocalContext
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr

@Composable
fun DepartureBoardScreen(
    board: DepartureBoardResponse?,
    queryIso: String,
    fallbackStopName: String,
    nowMillis: Long,
    tripStopsCache: Map<Long, List<TripStopItem>>,
    state: MainUiState,
    vm: MainScreenViewModel,
    isLoading: Boolean,
    errorMessage: String?,
    handleBack: Boolean,
    onRefresh: () -> Unit,
    onOpenTripDetail: (LegItem) -> Unit,
    onOpenConnectionInfo: (TripInfo) -> Unit,
    onPreloadTripStops: (Long) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(enabled = handleBack, onBack = onBack)

    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val listState = rememberLazyListState()
    val defaultDepTitle = tr("Odjezdy", "Departures")
    val stopTitle = board?.stopName?.ifBlank { fallbackStopName.ifBlank { defaultDepTitle } }
        ?: fallbackStopName.ifBlank { defaultDepTitle }
    var activeMapJourney by remember { mutableStateOf<JourneyItem?>(null) }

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
                                text = stopTitle,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = WebColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val depPrefix = tr("Odjezdy ", "Departures ")
                            val zoneLabel = tr(" • zóna ", " • zone ")
                            val sub = buildString {
                                append(depPrefix)
                                append(formatDisplayDateTime(board?.queryTime?.ifBlank { queryIso } ?: queryIso, is24Hour))
                                if (!board?.zoneId.isNullOrBlank()) {
                                    append("$zoneLabel${board.zoneId}")
                                }
                            }
                            Text(
                                text = sub,
                                fontSize = 11.5.sp,
                                color = WebColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Surface(
                            color = WebColors.Surface2,
                            border = BorderStroke(1.dp, WebColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .size(36.dp)
                                .clickable(enabled = !isLoading, onClick = onRefresh)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        color = WebColors.Accent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(CoolIcons.RotateRight),
                                        contentDescription = tr("Obnovit odjezdy", "Refresh departures"),
                                        tint = WebColors.TextPrimary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = WebColors.Border)
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            if (errorMessage != null) {
                item {
                    ErrorBanner(errorMessage)
                }
            }

            if (isLoading && board == null) {
                items(3) {
                    SkeletonJourneyCard()
                }
            } else if (board != null && board.departures.isEmpty()) {
                item {
                    Surface(
                        color = WebColors.Surface1,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp, horizontal = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                tr("Žádné nadcházející odjezdy z této zastávky.", "No upcoming departures from this stop."),
                                fontSize = 14.sp,
                                color = WebColors.TextSecondary
                            )
                        }
                    }
                }
            } else if (board != null) {
                items(
                    items = board.departures,
                    key = { "${it.tripId}_${it.date}_${it.departureTime}_${it.departureStopIndex}" }
                ) { dep ->
                    val journey = remember(dep, board.stopName, board.zoneId) {
                        dep.toJourneyItem(board.stopName, board.zoneId)
                    }
                    val leg = journey.legs.firstOrNull()
                    if (leg != null) {
                        LegRow(
                            leg = leg,
                            baseDateStr = dep.date.ifBlank { queryIso.take(10) },
                            nowMillis = nowMillis,
                            tripStops = if (dep.tripId >= 0) tripStopsCache[dep.tripId] else null,
                            onOpenTripDetail = { onOpenTripDetail(leg) },
                            onOpenConnectionInfo = onOpenConnectionInfo,
                            onPreloadTripStops = { if (dep.tripId >= 0) onPreloadTripStops(dep.tripId) },
                            onOpenMap = {
                                if (dep.tripId >= 0) onPreloadTripStops(dep.tripId)
                                activeMapJourney = journey
                            },
                            cardColor = WebColors.Surface1,
                            cardShape = RoundedCornerShape(10.dp)
                        )
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    val mapJourney = activeMapJourney
    if (mapJourney != null) {
        val firstLeg = mapJourney.legs.firstOrNull()
        JourneyMapDialog(
            originName = firstLeg?.departureStop?.name ?: stopTitle,
            targetName = firstLeg?.arrivalStop?.name ?: stopTitle,
            journey = mapJourney,
            tripStopsCache = tripStopsCache,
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
            onDismiss = { activeMapJourney = null }
        )
    }
}
