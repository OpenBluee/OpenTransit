package eu.openblue.transit.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.TripExtraInfo
import eu.openblue.transit.data.TripInfo
import androidx.compose.ui.res.painterResource
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.LocalIsEnglish
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr

private data class TripAttributeRow(
    val icon: Int,
    val text: String,
    val muted: Boolean = false
)

private fun amenityIconFor(name: String): Int = when (name) {
    "wifi" -> CoolIcons.Wifi
    "power" -> CoolIcons.Plug
    "restaurant" -> CoolIcons.Utensils
    "volume_off" -> CoolIcons.VolumeOff
    "confirmation_number" -> CoolIcons.Ticket
    "pedal_bike" -> CoolIcons.Bike
    "child_care" -> CoolIcons.Baby
    "accessible" -> CoolIcons.Wheelchair
    "ac_unit" -> CoolIcons.Snowflake
    "airline_seat_recline_extra" -> CoolIcons.Armchair
    "tally_1" -> CoolIcons.Tally1
    "tally_2" -> CoolIcons.Tally2
    "router" -> CoolIcons.Router
    "wc" -> CoolIcons.Toilet
    else -> CoolIcons.Train
}

@Composable
fun ConnectionInfoScreen(
    trip: TripInfo,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val tripIcon = tripIconFor(trip)
    val lineLabel = formatTripLabel(trip)
    val attrs = if (trip.attributes != 0) trip.attributes else if (trip.wheelchairAccessible) 1 else 0
    val isRail = trip.routeType == 2 || trip.routeType in 100..199

    var extraInfo by remember(trip.tripId) { mutableStateOf<TripExtraInfo?>(null) }
    var loadingExtra by remember(trip.tripId) { mutableStateOf(isRail && trip.tripId >= 0) }

    LaunchedEffect(trip.tripId) {
        if (trip.tripId >= 0) {
            extraInfo = runCatching {
                OpenTransitApi().apply { countryCode = ActiveCountryState.code }.getTripInfo(trip.tripId)
            }.getOrNull()
        }
        loadingExtra = false
    }

    val disruptions = extraInfo?.disruptions?.ifEmpty { trip.disruptions } ?: trip.disruptions
    val amenities = extraInfo?.amenities.orEmpty()

    val isEnglish = LocalIsEnglish.current
    val rows = buildList {
        if ((attrs and (1 shl 0)) != 0) add(TripAttributeRow(CoolIcons.Wheelchair, if (isEnglish) "Wheelchair-accessible service (wheelchairs & strollers)" else "Bezbariérový spoj (vhodné pro vozíčkáře a kočárky)"))
        if ((attrs and (1 shl 1)) != 0) add(TripAttributeRow(CoolIcons.Moon, if (isEnglish) "Night service" else "Noční spoj"))
        if ((attrs and (1 shl 2)) != 0) add(TripAttributeRow(CoolIcons.Bus, if (isEnglish) "Regional line" else "Regionální linka"))
        if ((attrs and (1 shl 3)) != 0) add(TripAttributeRow(CoolIcons.Route, if (isEnglish) "Replacement service (disruption)" else "Náhradní doprava (výlukový spoj)"))
        if ((attrs and (1 shl 4)) != 0) add(TripAttributeRow(CoolIcons.Calendar, if (isEnglish) "Limited or special schedule service" else "Spoj s omezeným nebo mimořádným provozem"))
        if ((attrs and (1 shl 5)) != 0) add(TripAttributeRow(CoolIcons.Close, if (isEnglish) "Includes request stops along the route" else "Na trase jsou zastávky na znamení"))
        if ((attrs and (1 shl 6)) != 0) add(TripAttributeRow(CoolIcons.PhoneCall, if (isEnglish) "Some stops require advance booking" else "Některé zastávky vyžadují objednání předem"))
        if ((attrs and (1 shl 7)) != 0) add(TripAttributeRow(CoolIcons.LogIn, if (isEnglish) "Some stops are boarding only" else "Některé zastávky jsou pouze pro nástup"))
        if ((attrs and (1 shl 8)) != 0) add(TripAttributeRow(CoolIcons.LogOut, if (isEnglish) "Some stops are alighting only" else "Některé zastávky jsou pouze pro výstup"))
        if ((attrs and (1 shl 9)) != 0) add(TripAttributeRow(CoolIcons.ArrowLeftRight, if (isEnglish) "Guaranteed / waiting connection on route" else "Na trase je zajištěný / čekající přípoj"))
        if ((attrs and (1 shl 10)) != 0) add(TripAttributeRow(CoolIcons.Armchair, if (isEnglish) "Through coach — continues without transfer" else "Přímý vůz — pokračuje bez nutnosti přestupu"))
        if (trip.agencyName.isNotBlank()) add(TripAttributeRow(CoolIcons.BuildingOffice, if (isEnglish) "Operator: ${trip.agencyName}" else "Dopravce: ${trip.agencyName}"))
    }

    Scaffold(
        containerColor = WebColors.MainBg,
        topBar = {
            Surface(color = WebColors.Surface1, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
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
                                contentDescription = tr("Zpět", "Back"),
                                tint = WebColors.TextPrimary,
                                modifier = Modifier.padding(8.dp).size(20.dp)
                            )
                        }

                        Icon(
                            painter = painterResource(tripIcon),
                            contentDescription = null,
                            tint = pragueMetroColor(trip) ?: WebColors.Accent,
                            modifier = Modifier.size(22.dp)
                        )

                        Surface(
                            color = WebColors.Surface3,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = lineLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                maxLines = 1
                            )
                        }

                        if (trip.headsign.isNotBlank()) {
                            Text(
                                text = tr("směr ${trip.headsign}", "towards ${trip.headsign}"),
                                fontSize = 14.sp,
                                color = WebColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    HorizontalDivider(color = WebColors.Border)
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (disruptions.isNotEmpty()) {
                Text(
                    tr("MIMOŘÁDNOSTI A VÝLUKY", "DISRUPTIONS & ALERTS"),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = WebColors.TextSecondary,
                    letterSpacing = 0.6.sp
                )
                disruptions.forEach { d ->
                    val isSevere = d.severity == "severe"
                    Surface(
                        color = if (isSevere) Color(0x24EF4444) else Color(0x20F59E0B),
                        border = BorderStroke(1.dp, if (isSevere) Color(0x7AEF4444) else Color(0x7AF59E0B)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.TriangleWarning),
                                contentDescription = null,
                                tint = if (isSevere) Color(0xFFF87171) else Color(0xFFFBBF24),
                                modifier = Modifier.size(22.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(d.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextPrimary)
                                if (d.description.isNotBlank()) {
                                    Text(d.description, fontSize = 12.sp, color = WebColors.TextSecondary, lineHeight = 18.sp)
                                }
                            }
                        }
                    }
                }
            }

            rows.forEach { row ->
                InfoLineCard(icon = row.icon, text = row.text, muted = row.muted)
            }

            if (amenities.isNotEmpty()) {
                Text(
                    tr("SLUŽBY VE VLAKU (ČD)", "ONBOARD SERVICES (ČD)"),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = WebColors.TextSecondary,
                    letterSpacing = 0.6.sp
                )
                amenities.forEach { a ->
                    InfoLineCard(icon = amenityIconFor(a.icon), text = a.text, muted = false)
                }
            } else if (loadingExtra) {
                InfoLineCard(icon = CoolIcons.Hourglass, text = tr("Načítám služby ve vlaku…", "Loading onboard services…"), muted = true)
            }

            if (rows.isEmpty() && disruptions.isEmpty() && amenities.isEmpty() && !loadingExtra) {
                InfoLineCard(icon = CoolIcons.CircleInfo, text = tr("Žádné zvláštní poznámky k tomuto spoji", "No special notes for this service"), muted = true)
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun InlineConnectionInfoCard(
    trip: TripInfo,
    extraInfo: TripExtraInfo?,
    loadingExtra: Boolean,
    modifier: Modifier = Modifier
) {
    val attrs = if (trip.attributes != 0) trip.attributes else if (trip.wheelchairAccessible) 1 else 0
    val disruptions = extraInfo?.disruptions?.ifEmpty { trip.disruptions } ?: trip.disruptions
    val amenities = extraInfo?.amenities.orEmpty()
    val isEnglish = LocalIsEnglish.current

    val rows = buildList {
        if ((attrs and (1 shl 0)) != 0) add(TripAttributeRow(CoolIcons.Wheelchair, if (isEnglish) "Wheelchair-accessible service (wheelchairs & strollers)" else "Bezbariérový spoj (vhodné pro vozíčkáře a kočárky)"))
        if ((attrs and (1 shl 1)) != 0) add(TripAttributeRow(CoolIcons.Moon, if (isEnglish) "Night service" else "Noční spoj"))
        if ((attrs and (1 shl 2)) != 0) add(TripAttributeRow(CoolIcons.Bus, if (isEnglish) "Regional line" else "Regionální linka"))
        if ((attrs and (1 shl 3)) != 0) add(TripAttributeRow(CoolIcons.Route, if (isEnglish) "Replacement service (disruption)" else "Náhradní doprava (výlukový spoj)"))
        if ((attrs and (1 shl 4)) != 0) add(TripAttributeRow(CoolIcons.Calendar, if (isEnglish) "Limited or special schedule service" else "Spoj s omezeným nebo mimořádným provozem"))
        if ((attrs and (1 shl 5)) != 0) add(TripAttributeRow(CoolIcons.Close, if (isEnglish) "Includes request stops along the route" else "Na trase jsou zastávky na znamení"))
        if ((attrs and (1 shl 6)) != 0) add(TripAttributeRow(CoolIcons.PhoneCall, if (isEnglish) "Some stops require advance booking" else "Některé zastávky vyžadují objednání předem"))
        if ((attrs and (1 shl 7)) != 0) add(TripAttributeRow(CoolIcons.LogIn, if (isEnglish) "Some stops are boarding only" else "Některé zastávky jsou pouze pro nástup"))
        if ((attrs and (1 shl 8)) != 0) add(TripAttributeRow(CoolIcons.LogOut, if (isEnglish) "Some stops are alighting only" else "Některé zastávky jsou pouze pro výstup"))
        if ((attrs and (1 shl 9)) != 0) add(TripAttributeRow(CoolIcons.ArrowLeftRight, if (isEnglish) "Guaranteed / waiting connection on route" else "Na trase je zajištěný / čekající přípoj"))
        if ((attrs and (1 shl 10)) != 0) add(TripAttributeRow(CoolIcons.Armchair, if (isEnglish) "Through coach — continues without transfer" else "Přímý vůz — pokračuje bez nutnosti přestupu"))
        if (trip.agencyName.isNotBlank()) add(TripAttributeRow(CoolIcons.BuildingOffice, if (isEnglish) "Operator: ${trip.agencyName}" else "Dopravce: ${trip.agencyName}"))
    }

    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                tr("INFORMACE O SPOJI", "SERVICE INFO"),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = WebColors.TextSecondary,
                letterSpacing = 0.5.sp
            )
            HorizontalDivider(color = WebColors.Border)

            if (disruptions.isNotEmpty()) {
                Text(
                    tr("MIMOŘÁDNOSTI A VÝLUKY", "DISRUPTIONS & ALERTS"),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = WebColors.TextSecondary,
                    letterSpacing = 0.6.sp
                )
                disruptions.forEach { d ->
                    val isSevere = d.severity == "severe"
                    Surface(
                        color = if (isSevere) Color(0x24EF4444) else Color(0x20F59E0B),
                        border = BorderStroke(1.dp, if (isSevere) Color(0x7AEF4444) else Color(0x7AF59E0B)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.TriangleWarning),
                                contentDescription = null,
                                tint = if (isSevere) Color(0xFFF87171) else Color(0xFFFBBF24),
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(d.title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextPrimary)
                                if (d.description.isNotBlank()) {
                                    Text(d.description, fontSize = 12.sp, color = WebColors.TextSecondary, lineHeight = 17.sp)
                                }
                            }
                        }
                    }
                }
            }

            rows.forEach { row ->
                InfoLineCard(icon = row.icon, text = row.text, muted = row.muted)
            }

            if (amenities.isNotEmpty()) {
                Text(
                    tr("SLUŽBY VE VLAKU", "ONBOARD SERVICES"),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = WebColors.TextSecondary,
                    letterSpacing = 0.6.sp
                )
                amenities.forEach { a ->
                    InfoLineCard(icon = amenityIconFor(a.icon), text = a.text, muted = false)
                }
            } else if (loadingExtra) {
                InfoLineCard(icon = CoolIcons.Hourglass, text = tr("Načítám služby ve vlaku…", "Loading onboard services…"), muted = true)
            }

            if (rows.isEmpty() && disruptions.isEmpty() && amenities.isEmpty() && !loadingExtra) {
                InfoLineCard(icon = CoolIcons.CircleInfo, text = tr("Žádné zvláštní poznámky k tomuto spoji", "No special notes for this service"), muted = true)
            }
        }
    }
}

@Composable
private fun InfoLineCard(icon: Int, text: String, muted: Boolean) {
    Surface(
        color = WebColors.Surface2,
        border = BorderStroke(1.dp, WebColors.Border),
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
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = if (muted) WebColors.TextSecondary else WebColors.Accent,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = text,
                fontSize = 14.sp,
                color = if (muted) WebColors.TextSecondary else WebColors.TextPrimary,
                lineHeight = 20.sp
            )
        }
    }
}
