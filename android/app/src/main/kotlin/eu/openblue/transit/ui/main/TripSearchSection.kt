package eu.openblue.transit.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.openblue.transit.data.LegItem
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.TripInfo
import eu.openblue.transit.data.TripSearchItem
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr
import eu.openblue.transit.ui.theme.trStatic
import kotlinx.coroutines.launch

@Composable
internal fun TripSearchTabContent(
    dateIso: String,
    onOpenDateTimeDialog: () -> Unit,
    onOpenTrip: (LegItem) -> Unit
) {
    val scope = rememberCoroutineScope()
    val api = remember { OpenTransitApi() }
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<TripSearchItem>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun runSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        scope.launch {
            isSearching = true
            errorMsg = null
            hasSearched = true
            runCatching {
                api.searchTrips(
                    query = q,
                    date = dateIso.take(10),
                    country = ActiveCountryState.code,
                    limit = 25
                )
            }.onSuccess {
                results = it
            }.onFailure {
                errorMsg = it.message ?: trStatic("Chyba vyhledávání", "Search failed")
                results = emptyList()
            }
            isSearching = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            color = WebColors.Surface2,
            border = BorderStroke(1.dp, WebColors.Border),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        painter = painterResource(CoolIcons.Train),
                        contentDescription = null,
                        tint = WebColors.AccentLight,
                        modifier = Modifier.size(18.dp)
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = tr("např. RegioJet 1041, Ex 611, V2 1835…", "e.g. RegioJet 1041, Ex 611, 22…"),
                                fontSize = 14.sp,
                                color = WebColors.TextTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = WebColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(WebColors.Accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            painter = painterResource(CoolIcons.Close),
                            contentDescription = tr("Vymazat", "Clear"),
                            tint = WebColors.TextTertiary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable {
                                    query = ""
                                    results = emptyList()
                                    hasSearched = false
                                    errorMsg = null
                                }
                        )
                    }
                }

                HorizontalDivider(color = WebColors.Border)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clickable { onOpenDateTimeDialog() }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        painter = painterResource(CoolIcons.Calendar),
                        contentDescription = null,
                        tint = WebColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = dateIso.take(10),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = WebColors.TextPrimary
                    )
                }
            }
        }

        Button(
            onClick = { runSearch() },
            enabled = query.isNotBlank() && !isSearching,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = WebColors.Accent,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
        ) {
            if (isSearching) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Icon(
                    painter = painterResource(CoolIcons.Search),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = tr("Vyhledat spoj", "Find trip"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (errorMsg != null) {
            Text(
                text = errorMsg!!,
                fontSize = 12.5.sp,
                color = Color(0xFFFF002B),
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        } else if (hasSearched && !isSearching && results.isEmpty()) {
            Text(
                text = tr("Žádný spoj nenalezen.", "No matching trips found."),
                fontSize = 13.sp,
                color = WebColors.TextSecondary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }

        if (results.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                results.forEach { item ->
                    TripSearchResultRow(
                        item = item,
                        onClick = {
                            val tripInfo = TripInfo(
                                tripId = item.tripId,
                                shortName = item.shortName,
                                routeShortName = item.routeShortName,
                                routeType = item.routeType,
                                agencyName = item.agencyName,
                                wheelchairAccessible = item.wheelchairAccessible,
                                headsign = item.headsign,
                                routeId = "",
                                liveDelaySeconds = item.liveDelaySeconds,
                                liveDelayStopName = item.liveDelayStopName,
                                liveLatitude = item.liveLatitude,
                                liveLongitude = item.liveLongitude,
                                disruptions = item.disruptions
                            )
                            val leg = LegItem(
                                isTransfer = false,
                                departureTime = item.firstDepartureTime,
                                arrivalTime = item.lastArrivalTime,
                                durationMinutes = item.durationMinutes,
                                departureStop = item.firstStop,
                                arrivalStop = item.lastStop,
                                trip = tripInfo
                            )
                            onOpenTrip(leg)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TripSearchResultRow(
    item: TripSearchItem,
    onClick: () -> Unit
) {
    val tripInfo = remember(item) {
        TripInfo(
            tripId = item.tripId,
            shortName = item.shortName,
            routeShortName = item.routeShortName,
            routeType = item.routeType,
            agencyName = item.agencyName,
            wheelchairAccessible = item.wheelchairAccessible,
            headsign = item.headsign,
            routeId = ""
        )
    }
    val label = formatTripLabel(tripInfo)
    val badgeBg = when {
        item.routeType == 2 || item.routeType in 100..199 -> WebColors.Accent
        item.routeType == 0 || item.routeType in 900..999 -> Color(0xFFFF5514)
        item.routeType == 1 || item.routeType in 400..405 -> Color(0xFF00AA44)
        else -> Color(0xFF008CFF)
    }

    Surface(
        color = WebColors.Surface2,
        border = BorderStroke(1.dp, WebColors.Border),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(color = badgeBg, shape = RoundedCornerShape(7.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                painter = painterResource(tripIconFor(tripInfo)),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = label,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }

                    if (item.liveDelaySeconds != null) {
                        LiveDelayPill(delaySeconds = item.liveDelaySeconds)
                    }

                    if (item.disruptions.isNotEmpty()) {
                        Surface(color = Color(0xFFFF002B), shape = RoundedCornerShape(7.dp)) {
                            Icon(
                                painter = painterResource(CoolIcons.TriangleWarning),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(horizontal = 5.dp, vertical = 3.dp)
                                    .size(13.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "${item.firstDepartureTime} → ${item.lastArrivalTime}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = WebColors.TextPrimary
                )
            }

            Text(
                text = "${item.firstStop.name} → ${item.lastStop.name}",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = WebColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = item.agencyName,
                    fontSize = 11.5.sp,
                    color = WebColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatDuration(item.durationMinutes),
                    fontSize = 11.5.sp,
                    color = WebColors.TextTertiary
                )
            }
        }
    }
}
