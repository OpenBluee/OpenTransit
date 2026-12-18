package eu.openblue.transit.ui.main

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import eu.openblue.transit.data.JourneyItem
import eu.openblue.transit.data.LegItem
import eu.openblue.transit.data.StopItem
import eu.openblue.transit.data.TripInfo
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class PlannedLeg(
    val id: String,
    val country: String,
    val dateStr: String,
    val departureTime: String,
    val arrivalTime: String,
    val durationMinutes: Int,
    val departureStop: StopItem,
    val arrivalStop: StopItem,
    val trip: TripInfo
) {
    fun toLegItem(): LegItem = LegItem(
        isTransfer = false,
        departureTime = departureTime,
        arrivalTime = arrivalTime,
        durationMinutes = durationMinutes,
        departureStop = departureStop,
        arrivalStop = arrivalStop,
        trip = trip
    )
}

data class SavedPlannedTrip(
    val id: String,
    val name: String,
    val legs: List<PlannedLeg> = emptyList()
)

object TripPlannerStore {
    private const val PREFS_NAME = "opentransit_prefs"
    private const val KEY_TRIPS = "planned_trips_v1"

    var trips by mutableStateOf<List<SavedPlannedTrip>>(emptyList())
        private set
    var activeTripId by mutableStateOf("")
        private set
    var pendingDeepLinkCode by mutableStateOf<String?>(null)
        private set
    private var loaded = false

    fun queueDeepLinkCode(code: String) {
        val clean = extractShareCode(code)
        if (clean.isNotEmpty()) pendingDeepLinkCode = clean
    }

    fun clearPendingDeepLink() {
        pendingDeepLinkCode = null
    }

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_TRIPS, null)
        val parsed = parseTrips(raw)
        if (parsed.isNotEmpty()) {
            trips = parsed
            activeTripId = parsed.first().id
        } else {
            val def = SavedPlannedTrip(id = newId(), name = "Moje cesta")
            trips = listOf(def)
            activeTripId = def.id
        }
    }

    fun activeTrip(): SavedPlannedTrip =
        trips.firstOrNull { it.id == activeTripId } ?: trips.firstOrNull() ?: SavedPlannedTrip(newId(), "Moje cesta")

    fun selectTrip(id: String) {
        if (trips.any { it.id == id }) activeTripId = id
    }

    fun createTrip(context: Context, name: String) {
        ensureLoaded(context)
        val nt = SavedPlannedTrip(id = newId(), name = name.ifBlank { "Cesta ${trips.size + 1}" })
        trips = listOf(nt) + trips
        activeTripId = nt.id
        persist(context)
    }

    fun renameActiveTrip(context: Context, newName: String) {
        ensureLoaded(context)
        val clean = newName.trim()
        if (clean.isEmpty()) return
        trips = trips.map { if (it.id == activeTripId) it.copy(name = clean) else it }
        persist(context)
    }

    fun deleteActiveTrip(context: Context) {
        ensureLoaded(context)
        if (trips.size <= 1) {
            trips = trips.map { it.copy(legs = emptyList()) }
        } else {
            trips = trips.filterNot { it.id == activeTripId }
            activeTripId = trips.first().id
        }
        persist(context)
    }

    fun addJourney(context: Context, journey: JourneyItem, baseDateStr: String, country: String) {
        ensureLoaded(context)
        val cc = country.lowercase().ifBlank { "cz" }
        val newLegs = journey.legs.filter { !it.isTransfer && it.trip != null }.map { leg ->
            PlannedLeg(
                id = newId(),
                country = cc,
                dateStr = baseDateStr,
                departureTime = leg.departureTime,
                arrivalTime = leg.arrivalTime,
                durationMinutes = leg.durationMinutes,
                departureStop = leg.departureStop,
                arrivalStop = leg.arrivalStop,
                trip = leg.trip!!
            )
        }
        if (newLegs.isEmpty()) return
        trips = trips.map { if (it.id == activeTripId) it.copy(legs = it.legs + newLegs) else it }
        persist(context)
    }

    fun removeLeg(context: Context, legId: String) {
        ensureLoaded(context)
        trips = trips.map { tr ->
            if (tr.id == activeTripId) tr.copy(legs = tr.legs.filterNot { it.id == legId }) else tr
        }
        persist(context)
    }

    fun moveLeg(context: Context, fromIdx: Int, toIdx: Int) {
        ensureLoaded(context)
        val cur = activeTrip()
        if (fromIdx !in cur.legs.indices || toIdx !in cur.legs.indices || fromIdx == toIdx) return
        val mutable = cur.legs.toMutableList()
        val item = mutable.removeAt(fromIdx)
        mutable.add(toIdx, item)
        trips = trips.map { if (it.id == cur.id) it.copy(legs = mutable) else it }
        persist(context)
    }

    fun exportActiveTripJson(): String {
        val cur = activeTrip()
        val root = JSONObject()
        root.put("name", cur.name)
        val lArr = JSONArray()
        for (l in cur.legs) {
            val lo = JSONObject()
            lo.put("id", l.id)
            lo.put("country", l.country)
            lo.put("dateStr", l.dateStr)
            lo.put("departureTime", l.departureTime)
            lo.put("arrivalTime", l.arrivalTime)
            lo.put("durationMinutes", l.durationMinutes)
            lo.put("departureStop", stopToJson(l.departureStop))
            lo.put("arrivalStop", stopToJson(l.arrivalStop))
            lo.put("trip", tripToJson(l.trip))
            lArr.put(lo)
        }
        root.put("legs", lArr)
        return root.toString()
    }

    fun extractShareCode(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        val match = Regex("""[?&]trip=([A-Za-z0-9_-]+)""").find(s)
        if (match != null) return match.groupValues[1]
        return s.replace(Regex("""[^A-Za-z0-9_-]"""), "")
    }

    fun parseSharedTripPreview(rawJson: String): SavedPlannedTrip? {
        return runCatching {
            val jo = JSONObject(rawJson)
            val lArr = jo.optJSONArray("legs") ?: return null
            if (lArr.length() == 0) return null
            val legs = List(lArr.length()) { j ->
                val lo = lArr.getJSONObject(j)
                val depObj = lo.optJSONObject("departureStop") ?: lo.getJSONObject("depStop")
                val arrObj = lo.optJSONObject("arrivalStop") ?: lo.getJSONObject("arrStop")
                PlannedLeg(
                    id = newId(),
                    country = lo.optString("country", "cz").lowercase().ifBlank { "cz" },
                    dateStr = lo.optString("dateStr", ""),
                    departureTime = lo.optString("departureTime", ""),
                    arrivalTime = lo.optString("arrivalTime", ""),
                    durationMinutes = lo.optInt("durationMinutes", 0),
                    departureStop = stopFromJson(depObj),
                    arrivalStop = stopFromJson(arrObj),
                    trip = tripFromJson(lo.getJSONObject("trip"))
                )
            }
            SavedPlannedTrip(
                id = newId(),
                name = jo.optString("name", "").trim().ifBlank { "Importovaná cesta" },
                legs = legs
            )
        }.getOrNull()
    }

    fun commitImportedTrip(context: Context, trip: SavedPlannedTrip): SavedPlannedTrip {
        ensureLoaded(context)
        val fresh = trip.copy(id = newId(), legs = trip.legs.map { it.copy(id = newId()) })
        trips = listOf(fresh) + trips
        activeTripId = fresh.id
        pendingDeepLinkCode = null
        persist(context)
        return fresh
    }

    fun importSharedTripJson(context: Context, rawJson: String): SavedPlannedTrip? {
        val parsed = parseSharedTripPreview(rawJson) ?: return null
        return commitImportedTrip(context, parsed)
    }

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(12)

    private fun persist(context: Context) {
        runCatching {
            val arr = JSONArray()
            for (tr in trips) {
                val jo = JSONObject()
                jo.put("id", tr.id)
                jo.put("name", tr.name)
                val lArr = JSONArray()
                for (l in tr.legs) {
                    val lo = JSONObject()
                    lo.put("id", l.id)
                    lo.put("country", l.country)
                    lo.put("dateStr", l.dateStr)
                    lo.put("departureTime", l.departureTime)
                    lo.put("arrivalTime", l.arrivalTime)
                    lo.put("durationMinutes", l.durationMinutes)
                    lo.put("depStop", stopToJson(l.departureStop))
                    lo.put("arrStop", stopToJson(l.arrivalStop))
                    lo.put("trip", tripToJson(l.trip))
                    lArr.put(lo)
                }
                jo.put("legs", lArr)
                arr.put(jo)
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TRIPS, arr.toString())
                .apply()
        }
    }

    private fun stopToJson(s: StopItem): JSONObject = JSONObject().apply {
        put("index", s.index)
        put("name", s.name)
        put("latitude", s.latitude)
        put("longitude", s.longitude)
        put("zoneId", s.zoneId)
        put("platformCode", s.platformCode)
    }

    private fun stopFromJson(o: JSONObject): StopItem = StopItem(
        index = o.optLong("index", 0L),
        name = o.optString("name", ""),
        latitude = o.optDouble("latitude", 0.0),
        longitude = o.optDouble("longitude", 0.0),
        zoneId = o.optString("zoneId", ""),
        platformCode = o.optString("platformCode", "")
    )

    private fun tripToJson(t: TripInfo): JSONObject = JSONObject().apply {
        put("tripId", t.tripId)
        put("shortName", t.shortName)
        put("routeShortName", t.routeShortName)
        put("routeType", t.routeType)
        put("agencyName", t.agencyName)
        put("wheelchairAccessible", t.wheelchairAccessible)
        put("headsign", t.headsign)
        put("routeId", t.routeId)
        put("attributes", t.attributes)
    }

    private fun tripFromJson(o: JSONObject): TripInfo = TripInfo(
        tripId = o.optLong("tripId", 0L),
        shortName = o.optString("shortName", ""),
        routeShortName = o.optString("routeShortName", ""),
        routeType = o.optInt("routeType", 3),
        agencyName = o.optString("agencyName", ""),
        wheelchairAccessible = o.optBoolean("wheelchairAccessible", false),
        headsign = o.optString("headsign", ""),
        routeId = o.optString("routeId", ""),
        attributes = o.optInt("attributes", 0)
    )

    private fun parseTrips(raw: String?): List<SavedPlannedTrip> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val jo = arr.getJSONObject(i)
                val lArr = jo.optJSONArray("legs") ?: JSONArray()
                val legs = List(lArr.length()) { j ->
                    val lo = lArr.getJSONObject(j)
                    PlannedLeg(
                        id = lo.optString("id", newId()),
                        country = lo.optString("country", "cz"),
                        dateStr = lo.optString("dateStr", ""),
                        departureTime = lo.optString("departureTime", ""),
                        arrivalTime = lo.optString("arrivalTime", ""),
                        durationMinutes = lo.optInt("durationMinutes", 0),
                        departureStop = stopFromJson(lo.getJSONObject("depStop")),
                        arrivalStop = stopFromJson(lo.getJSONObject("arrStop")),
                        trip = tripFromJson(lo.getJSONObject("trip"))
                    )
                }
                SavedPlannedTrip(
                    id = jo.optString("id", newId()),
                    name = jo.optString("name", "Moje cesta"),
                    legs = legs
                )
            }
        }.getOrDefault(emptyList())
    }
}

