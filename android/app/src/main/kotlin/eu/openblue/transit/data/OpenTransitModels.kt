package eu.openblue.transit.data

enum class AgeProfile(
    val key: String,
    val label: String,
    val labelEn: String,
    val rjTariff: String,
    val cdFactor: Double,
    val cdLabel: String,
    val cdLabelEn: String,
    val freeAll: Boolean,
    val halfDiscount: Boolean
) {
    ADULT("adult", "Dospělý (26–64 let)", "Adult (26–64)", "REGULAR", 1.0, "Flexi základní", "Standard Flexi", false, false),
    CHILD_6("child6", "Dítě (0–5 let)", "Child (0–5)", "ATTENDED_CHILD", 0.0, "Dítě do 6 let (zdarma)", "Child under 6 (free)", true, false),
    CHILD_12("child12", "Dítě (6–12 let)", "Child (6–12)", "CHILD_UNDER_12", 0.5, "Dítě 6–15 let (50 %)", "Child 6–15 (50% off)", false, true),
    YOUTH("youth", "Mládež (13–17 let)", "Youth (13–17)", "CZECH_STUDENT_PASS_15", 0.5, "Žák / Mládež (50 %)", "Youth (50% off)", false, true),
    STUDENT("student", "Student (18–25 let)", "Student (18–25)", "CZECH_STUDENT_PASS_26", 0.5, "Student ISIC (50 %)", "Student ISIC (50% off)", false, true),
    SENIOR("senior", "Senior (65+ let)", "Senior (65+)", "ISIC", 0.5, "Senior 65+ (50 %)", "Senior 65+ (50% off)", false, true);

    fun localizedLabel(isEnglish: Boolean): String = if (isEnglish) labelEn else label
    fun localizedCdLabel(isEnglish: Boolean): String = if (isEnglish) cdLabelEn else cdLabel
}

enum class SystemKey(val pillLabel: String) {
    IREDO("IREDO"),
    PID("PID"),
    IDS_JMK("IDS JMK"),
    IDOL("IDOL"),
    CD("ČD"),
    REGIOJET("RegioJet"),
    FLIXBUS("FlixBus"),
    MHD_TRUTNOV("MHD Trutnov")
}

data class LatLon(
    val lat: Double,
    val lon: Double
)

data class StopItem(
    val index: Long,
    val name: String,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val zoneId: String = "",
    val platformCode: String = "",
    val stopType: String = "bus",
    val stopCount: Int = 0
)

data class TripStopItem(
    val index: Long,
    val name: String,
    val time: String,
    val latitude: Double,
    val longitude: Double,
    val zoneId: String,
    val platformCode: String,
    val stopFlags: Int = 0
)

data class NadSectionItem(
    val from: String,
    val to: String
)

data class DisruptionItem(
    val id: String,
    val title: String,
    val description: String = "",
    val severity: String = "warning",
    val source: String = "PID",
    val url: String? = null,
    val isNad: Boolean = false,
    val nadSections: List<NadSectionItem> = emptyList()
)

data class TripAmenityItem(
    val icon: String,
    val text: String,
    val isRestriction: Boolean = false
)

data class ExactSeatPoint(
    val num: Int,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val isFree: Boolean = true,
    val facing: String = "up",
    val label: String? = null
)

data class ExactFacilityRect(
    val type: String, // "wc" | "service" | "table" | "rack" | "quiet" | "kids" | "wheelchair" | "luggage_zone" | "door_step" | "class_business" | "class_relax"
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val label: String? = null
)

data class ExactDividerLine(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val dashed: Boolean = false
)

data class ExactCoachPlan(
    val viewW: Float,
    val viewH: Float,
    val seats: List<ExactSeatPoint> = emptyList(),
    val facilities: List<ExactFacilityRect> = emptyList(),
    val dividers: List<ExactDividerLine> = emptyList()
)

data class TrainCarriageInfo(
    val number: String,
    val series: String,
    val classLabel: String,
    val classLevel: Int,
    val accent: String,
    val layoutType: String,
    val zoneHighlight: String?,
    val sector: String,
    val seatCount: Int,
    val amenities: List<String> = emptyList(),
    val seatNumbers: List<Int> = emptyList(),
    val exactPlan: ExactCoachPlan? = null
)

data class TrainCompositionInfo(
    val unitName: String,
    val direction: String,
    val hasLocomotive: Boolean,
    val locomotiveLabel: String?,
    val isEstimated: Boolean,
    val cars: List<TrainCarriageInfo> = emptyList()
)

data class CustomLayoutCell(
    val x: Int,
    val y: Int,
    val type: String,
    val rotation: Int = 0,
    val label: String? = null,
    val zone: String? = null,
    val deck: Int = 0
)

data class CustomLayoutDoor(
    val side: String = "right", // "left" | "right"
    val row: Int = 0,
    val span: Int = 1
)

data class CustomVehicleLayout(
    val id: String,
    val name: String,
    val country: String,
    val cols: Int,
    val rows: Int,
    val decks: Int = 1,
    val cells: List<CustomLayoutCell> = emptyList(),
    val doors: List<CustomLayoutDoor> = emptyList(),
    val joints: List<Int> = emptyList(),
    val scopeMode: String = "trip_only",
    val routeShortName: String? = null,
    val headsign: String? = null,
    val departureTime: String? = null
)

data class TripExtraInfo(
    val connectionCode: String? = null,
    val amenities: List<TripAmenityItem> = emptyList(),
    val disruptions: List<DisruptionItem> = emptyList(),
    val composition: TrainCompositionInfo? = null,
    val customLayout: CustomVehicleLayout? = null
)

data class DelayAlternativeInfo(
    val line: String,
    val headsign: String,
    val departureTime: String,
    val arrivalTime: String,
    val durationMinutes: Int
)

data class DelayTransferWarning(
    val missedLine: String,
    val nextLine: String,
    val delayMinutes: Int,
    val transferStop: String,
    val message: String,
    val alternative: DelayAlternativeInfo? = null
)

data class TripSearchItem(
    val tripId: Long,
    val date: String,
    val line: String,
    val routeShortName: String,
    val shortName: String,
    val routeType: Int,
    val headsign: String,
    val agencyName: String,
    val wheelchairAccessible: Boolean,
    val firstDepartureTime: String,
    val lastArrivalTime: String,
    val durationMinutes: Int,
    val firstStop: StopItem,
    val lastStop: StopItem,
    val liveDelaySeconds: Int? = null,
    val liveDelayMinutes: Int? = null,
    val liveDelayStopName: String? = null,
    val liveLatitude: Double? = null,
    val liveLongitude: Double? = null,
    val disruptions: List<DisruptionItem> = emptyList()
)

data class LiveVehicleItem(
    val tripId: Long,
    val date: String,
    val line: String,
    val routeShortName: String,
    val shortName: String,
    val headsign: String,
    val routeType: Int,
    val agencyName: String,
    val lat: Double,
    val lon: Double,
    val delaySeconds: Int,
    val delayMinutes: Int,
    val source: String
)

data class LiveVehiclesResponse(
    val country: String,
    val totalWithGps: Int,
    val totalInView: Int,
    val vehicles: List<LiveVehicleItem>
)

data class TripInfo(
    val tripId: Long,
    val shortName: String,
    val routeShortName: String,
    val routeType: Int,
    val agencyName: String,
    val wheelchairAccessible: Boolean,
    val headsign: String,
    val routeId: String,
    val liveDelaySeconds: Int? = null,
    val liveDelayStopName: String? = null,
    val liveLatitude: Double? = null,
    val liveLongitude: Double? = null,
    val attributes: Int = 0,
    val disruptions: List<DisruptionItem> = emptyList()
)

data class BikeLegInfo(
    val provider: String,
    val startStation: String,
    val startStationMeters: Int,
    val bikesAvailable: Int,
    val endStation: String,
    val endStationMeters: Int,
    val distanceMeters: Int
)

data class LegItem(
    val isTransfer: Boolean,
    val departureTime: String,
    val arrivalTime: String,
    val durationMinutes: Int,
    val departureStop: StopItem,
    val arrivalStop: StopItem,
    val trip: TripInfo?,
    val isRunning: Boolean = false,
    val isBike: Boolean = false,
    val bikeInfo: BikeLegInfo? = null
)

data class IredoFare(
    val tariffName: String,
    val validity: String,
    val cardPriceCzk: Double,
    val cashPriceCzk: Double
)

data class IredoTariff(
    val fromZoneName: String,
    val toZoneName: String,
    val tariffUnits: Int,
    val overzones: String?,
    val fromOredoZoneId: Int?,
    val toOredoZoneId: Int?,
    val fares: List<IredoFare>
)

data class PidFare(
    val tariffName: String,
    val validity: String,
    val appPriceCzk: Double,
    val paperPriceCzk: Double
)

data class PidTariff(
    val zones: List<String>,
    val zoneCount: Int,
    val isPragueOnly: Boolean,
    val fares: List<PidFare>
)

data class IdsJmkFare(
    val tariffName: String,
    val validity: String,
    val priceCzk: Double
)

data class IdsJmkTariff(
    val zones: List<String>,
    val zoneCount: Int,
    val isBrnoOnly: Boolean,
    val fares: List<IdsJmkFare>
)

data class IdolTariff(
    val fromZoneName: String,
    val toZoneName: String,
    val tariffUnits: Int,
    val tariffName: String,
    val validity: String,
    val cardPriceCzk: Double,
    val cashPriceCzk: Double
)

data class CdTariff(
    val fromStation: String,
    val toStation: String,
    val distanceKm: Int,
    val tariffName: String,
    val validity: String,
    val flexiPriceCzk: Double,
    val in25PriceCzk: Double,
    val halfPriceCzk: Double
)

data class RegioJetQuery(
    val fromStopIndex: Long,
    val toStopIndex: Long,
    val fromName: String,
    val toName: String,
    val date: String,
    val time: String
)

data class RegioJetClassOption(
    val key: String,
    val name: String,
    val priceCzk: Double
)

data class RegioJetTariff(
    val fromStation: String,
    val toStation: String,
    val departureTime: String,
    val arrivalTime: String,
    val priceFromCzk: Double,
    val priceToCzk: Double,
    val classes: List<RegioJetClassOption>,
    val bookingUrl: String = ""
)

data class FlixBusTariff(
    val fromCity: String,
    val toCity: String,
    val departureDate: String,
    val departureTime: String,
    val arrivalTime: String,
    val price: Double,
    val priceWithFee: Double,
    val currency: String,
    val displayPrice: String,
    val status: String,
    val bookingUrl: String
)

data class MhdTrutnovTariff(
    val fromStop: String,
    val toStop: String,
    val stopsCount: Int,
    val zone: Int,
    val zoneLabel: String,
    val ticketCount: Int,
    val validity: String,
    val cardPriceCzk: Double,
    val cashPriceCzk: Double,
    val childCardPriceCzk: Double,
    val childCashPriceCzk: Double
)

data class JourneyItem(
    val departureTime: String,
    val arrivalTime: String,
    val durationMinutes: Int,
    val transfers: Int,
    val iredoFromZone: String?,
    val iredoToZone: String?,
    val iredoVisitedZones: String? = null,
    val iredoDurationMinutes: Int = 0,
    val iredoTariff: IredoTariff?,
    val iredoTickets: List<IredoTariff> = emptyList(),
    val iredoSplitStop: String? = null,
    val pidTariff: PidTariff?,
    val idsJmkTariff: IdsJmkTariff?,
    val idolFromZone: String?,
    val idolToZone: String?,
    val idolZones: List<String>,
    val idolTariff: IdolTariff?,
    val cdTariff: CdTariff?,
    val regioJetQuery: RegioJetQuery?,
    val regioJetTariff: RegioJetTariff?,
    val regioJetTariffKey: String? = null,
    val flixBusTariff: FlixBusTariff? = null,
    val mhdTrutnovTariff: MhdTrutnovTariff? = null,
    val tariffSplitStop: String?,
    val legs: List<LegItem>,
    val requiresRunning: Boolean = false,
    val requiresBike: Boolean = false,
    val delayWarning: DelayTransferWarning? = null
) {
    val hasAnyTariff: Boolean
        get() = iredoTariff != null ||
            (!iredoFromZone.isNullOrBlank() && !iredoToZone.isNullOrBlank()) ||
            pidTariff != null ||
            idsJmkTariff != null ||
            idolTariff != null ||
            (!idolFromZone.isNullOrBlank() && !idolToZone.isNullOrBlank()) ||
            cdTariff != null ||
            regioJetTariff != null ||
            regioJetQuery != null ||
            flixBusTariff != null ||
            mhdTrutnovTariff != null

    val hasIredo: Boolean get() = iredoTariff != null || (!iredoFromZone.isNullOrBlank() && !iredoToZone.isNullOrBlank())
    val hasPid: Boolean get() = pidTariff != null
    val hasIdsJmk: Boolean get() = idsJmkTariff != null
    val hasIdol: Boolean get() = idolTariff != null || (!idolFromZone.isNullOrBlank() && !idolToZone.isNullOrBlank())
    val hasMetro: Boolean get() = hasPid ||
        legs.any { it.trip?.routeType == 1 || it.trip?.routeType == 401 } ||
        legs.any { leg ->
            listOf(leg.departureStop, leg.arrivalStop).any { s ->
                (s.latitude in 52.25..52.45 && s.longitude in 4.75..5.05) ||   // Amsterdam
                (s.latitude in 51.82..52.12 && s.longitude in 4.22..4.65) ||   // Rotterdam
                (s.latitude in 46.48..46.58 && s.longitude in 6.55..6.70) ||   // Lausanne
                (s.latitude in 55.60..55.74 && s.longitude in 12.45..12.67)    // Copenhagen
            }
        }
    val hasWalk: Boolean get() = legs.any { it.isTransfer }
}

data class RoutesResponse(
    val origin: StopItem,
    val target: StopItem,
    val queryMs: Double,
    val baseDateStr: String,
    val journeys: List<JourneyItem>
)

data class HealthInfo(
    val baseDate: String,
    val connections: Long
)

data class RecentRoute(
    val fromIndex: Long,
    val fromName: String,
    val toIndex: Long,
    val toName: String
)

data class IredoZonePolygon(
    val id: Int,
    val name: String,
    val allowed: Boolean,
    val isEndpoint: Boolean,
    val polygon: List<LatLon>
)

data class PidZonePolygon(
    val zone: String,
    val isActive: Boolean,
    val polygon: List<LatLon>,
    val hole: List<LatLon>?
)

data class SimpleZonePolygon(
    val zone: String,
    val isActive: Boolean,
    val polygon: List<LatLon>
)

data class MetroStationItem(
    val name: String,
    val lat: Double,
    val lon: Double
)

data class MetroLineItem(
    val line: String,
    val color: String,
    val stations: List<MetroStationItem>
)

data class NearbyStopItem(
    val index: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val zoneId: String,
    val distanceMeters: Int
) {
    fun toStopItem(): StopItem = StopItem(
        index = index,
        name = name,
        latitude = latitude,
        longitude = longitude,
        zoneId = zoneId
    )
}

data class DepartureBoardItem(
    val tripId: Long,
    val date: String,
    val line: String,
    val routeShortName: String,
    val shortName: String,
    val routeType: Int,
    val headsign: String,
    val agencyName: String,
    val platformCode: String,
    val departureStopIndex: Long,
    val departureTime: String,
    val inMinutes: Int,
    val wheelchairAccessible: Boolean,
    val liveDelaySeconds: Int? = null,
    val liveDelayStopName: String? = null,
    val liveLatitude: Double? = null,
    val liveLongitude: Double? = null,
    val attributes: Int = 0,
    val firstDepartureTime: String = "",
    val lastArrivalTime: String = "",
    val durationMinutes: Int = 0,
    val firstStop: StopItem? = null,
    val lastStop: StopItem? = null,
    val disruptions: List<DisruptionItem> = emptyList()
) {
    fun toJourneyItem(fallbackStopName: String, fallbackZoneId: String): JourneyItem {
        val depStop = firstStop ?: StopItem(
            index = departureStopIndex,
            name = fallbackStopName,
            zoneId = fallbackZoneId,
            platformCode = platformCode
        )
        val arrStop = lastStop ?: StopItem(
            index = departureStopIndex,
            name = headsign.ifBlank { fallbackStopName }
        )
        val depT = firstDepartureTime.ifBlank { departureTime }
        val arrT = lastArrivalTime.ifBlank { departureTime }
        val trip = TripInfo(
            tripId = tripId,
            shortName = shortName,
            routeShortName = routeShortName.ifBlank { line },
            routeType = routeType,
            agencyName = agencyName,
            wheelchairAccessible = wheelchairAccessible,
            headsign = headsign,
            routeId = "",
            liveDelaySeconds = liveDelaySeconds,
            liveDelayStopName = liveDelayStopName,
            liveLatitude = liveLatitude,
            liveLongitude = liveLongitude,
            attributes = attributes,
            disruptions = disruptions
        )
        val leg = LegItem(
            isTransfer = false,
            departureTime = depT,
            arrivalTime = arrT,
            durationMinutes = durationMinutes,
            departureStop = depStop,
            arrivalStop = arrStop,
            trip = trip
        )
        return JourneyItem(
            departureTime = depT,
            arrivalTime = arrT,
            durationMinutes = durationMinutes,
            transfers = 0,
            iredoFromZone = null,
            iredoToZone = null,
            iredoTariff = null,
            pidTariff = null,
            idsJmkTariff = null,
            idolFromZone = null,
            idolToZone = null,
            idolZones = emptyList(),
            idolTariff = null,
            cdTariff = null,
            regioJetQuery = null,
            regioJetTariff = null,
            tariffSplitStop = null,
            legs = listOf(leg)
        )
    }
}

data class DepartureBoardResponse(
    val stopIndex: Long,
    val stopName: String,
    val zoneId: String,
    val queryTime: String,
    val departures: List<DepartureBoardItem>
)

data class LiveDelaySummary(
    val tripId: Long,
    val date: String,
    val stopName: String,
    val delaySeconds: Int,
    val latitude: Double?,
    val longitude: Double?
)

data class TripMatchCandidate(
    val tripId: Long,
    val date: String,
    val line: String,
    val routeType: Int,
    val headsign: String,
    val agencyName: String,
    val boardingStopIndex: Long,
    val boardingStopName: String,
    val boardingTime: String,
    val nextStopName: String,
    val nextStopTime: String,
    val confidence: Int,
    val liveDelaySeconds: Int?,
    val stops: List<TripStopItem>
)

data class AppVersionInfo(
    val versionCode: Int,
    val versionName: String,
    val releaseNotes: String,
    val apkSizeBytes: Long,
    val downloadUrl: String
)


data class TripReportItem(
    val id: String,
    val country: String,
    val tripId: Long,
    val date: String,
    val category: String,
    val subCategory: String? = null,
    val note: String? = null,
    val onSite: Boolean = false,
    val createdAtUtc: String = "",
    val confirms: Int = 1,
    val resolved: Int = 0
)

data class NavPlaceResult(
    val name: String,
    val subtitle: String,
    val lat: Double,
    val lon: Double,
    val type: String, // "stop", "address", "street", "poi"
    val stopIndex: Long? = null
)

data class PublicToiletItem(
    val id: Long,
    val name: String,
    val lat: Double,
    val lon: Double,
    val distanceMeters: Int,
    val fee: String? = null,          // "free", "paid", null
    val charge: String? = null,
    val wheelchair: String? = null,   // "yes", "limited", "no", null
    val openingHours: String? = null,
    val changingTable: Boolean = false,
    val operator: String? = null,
    val source: String = "osm",       // "osm", "osm_place", "community"
    val communityId: String? = null,
    val confirms: Int = 0,
    val goneVotes: Int = 0
)

data class NavManeuverStep(
    val instruction: String,
    val maneuverType: String,
    val streetName: String,
    val distanceMeters: Int,
    val durationSeconds: Int,
    val lat: Double,
    val lon: Double
)

data class NavTransitStopPoint(
    val name: String,
    val lat: Double,
    val lon: Double,
    val time: String? = null
)

data class NavSegment(
    val kind: String, // "walk", "bike", "transit"
    val title: String,
    val subtitle: String? = null,
    val distanceMeters: Int,
    val durationSeconds: Int,
    val coordinates: List<Pair<Double, Double>>,
    val steps: List<NavManeuverStep>,
    val lineName: String? = null,
    val mode: String? = null,
    val headsign: String? = null,
    val fromStop: String? = null,
    val toStop: String? = null,
    val departureTime: String? = null,
    val arrivalTime: String? = null,
    val platform: String? = null,
    val stopCount: Int? = null,
    val intermediateStops: List<NavTransitStopPoint> = emptyList(),
    val mobilityProvider: String? = null,
    val pickupStation: String? = null,
    val dropoffStation: String? = null,
    val bikesAvailable: Int? = null
)

data class NavPlanResponse(
    val mode: String, // "transit", "walk", "bike"
    val totalDistanceMeters: Int,
    val totalDurationSeconds: Int,
    val departureTime: String,
    val arrivalTime: String,
    val summary: String,
    val segments: List<NavSegment>
)

data class PassThroughStopAnchor(
    val afterStopIndex: Long,
    val afterScheduledIdx: Int,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val fractionT: Double,
    val virtualSecondsFromMidnight: Int
)
