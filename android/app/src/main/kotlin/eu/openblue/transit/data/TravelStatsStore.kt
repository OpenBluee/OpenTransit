package eu.openblue.transit.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class TravelLogEntry(
    val timestampMs: Long,
    val fromName: String,
    val toName: String,
    val distanceKm: Double,
    val durationMinutes: Int,
    val delayMinutes: Int,
    val primaryMode: String, // "train", "metro", "tram", "bus", "other"
    val lineLabel: String
)

data class TravelWrappedStats(
    val totalTrips: Int,
    val totalKm: Double,
    val totalMinutes: Int,
    val totalDelayMinutes: Int,
    val co2SavedKg: Double,
    val kmByMode: Map<String, Double>,
    val topRoutes: List<Pair<String, Int>>,
    val topLines: List<Pair<String, Int>>
)

/**
 * Persistent personal transit travel log & "OpenTransit Wrapped" statistics.
 */
object TravelStatsStore {
    private fun file(context: Context): File = File(context.filesDir, "travel_log.json")

    fun recordJourney(context: Context, journey: JourneyItem) {
        val transitLegs = journey.legs.filter { !it.isTransfer }
        if (transitLegs.isEmpty()) return
        val fromName = transitLegs.first().departureStop.name
        val toName = transitLegs.last().arrivalStop.name
        var km = 0.0
        var delayMin = 0
        val modeDist = mutableMapOf<String, Double>()
        for (leg in transitLegs) {
            val d = haversineKm(
                leg.departureStop.latitude, leg.departureStop.longitude,
                leg.arrivalStop.latitude, leg.arrivalStop.longitude
            ) * 1.22 // realistic rail/road factor
            km += d
            val rt = leg.trip?.routeType ?: -1
            val m = when {
                rt == 2 || rt in 100..199 -> "train"
                rt == 1 || rt in 400..405 -> "metro"
                rt == 0 || rt in 900..999 -> "tram"
                rt == 3 || rt in 700..800 -> "bus"
                else -> "other"
            }
            modeDist[m] = (modeDist[m] ?: 0.0) + d
            val ld = leg.trip?.liveDelaySeconds ?: 0
            if (ld > 60) delayMin += ld / 60
        }
        val primaryMode = modeDist.maxByOrNull { it.value }?.key ?: "train"
        val firstTrip = transitLegs.first().trip
        val lineLbl = firstTrip?.routeShortName?.ifBlank { firstTrip.shortName } ?: "MHD"
        val entry = TravelLogEntry(
            timestampMs = System.currentTimeMillis(),
            fromName = fromName,
            toName = toName,
            distanceKm = km.coerceAtLeast(0.5),
            durationMinutes = journey.durationMinutes.coerceAtLeast(1),
            delayMinutes = delayMin,
            primaryMode = primaryMode,
            lineLabel = lineLbl
        )
        append(context, entry)
    }

    private fun append(context: Context, entry: TravelLogEntry) {
        runCatching {
            val list = loadAll(context).toMutableList()
            // Avoid accidental duplicate logging within 2 minutes for same route
            val last = list.lastOrNull()
            if (last != null && last.fromName == entry.fromName && last.toName == entry.toName &&
                entry.timestampMs - last.timestampMs < 120_000L
            ) return
            list.add(entry)
            val arr = JSONArray()
            for (e in list.takeLast(500)) {
                arr.put(JSONObject().apply {
                    put("ts", e.timestampMs)
                    put("from", e.fromName)
                    put("to", e.toName)
                    put("km", e.distanceKm)
                    put("min", e.durationMinutes)
                    put("delay", e.delayMinutes)
                    put("mode", e.primaryMode)
                    put("line", e.lineLabel)
                })
            }
            file(context).writeText(arr.toString())
        }
    }

    fun loadAll(context: Context): List<TravelLogEntry> {
        val f = file(context)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                TravelLogEntry(
                    timestampMs = o.optLong("ts", 0L),
                    fromName = o.optString("from", ""),
                    toName = o.optString("to", ""),
                    distanceKm = o.optDouble("km", 0.0),
                    durationMinutes = o.optInt("min", 0),
                    delayMinutes = o.optInt("delay", 0),
                    primaryMode = o.optString("mode", "other"),
                    lineLabel = o.optString("line", "")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun computeStats(context: Context): TravelWrappedStats {
        val all = loadAll(context)
        val totalKm = all.sumOf { it.distanceKm }
        val totalMin = all.sumOf { it.durationMinutes }
        val totalDelay = all.sumOf { it.delayMinutes }
        // Average car ~171 g CO2/km vs public transit ~32 g CO2/km -> ~139 g saved per km
        val co2SavedKg = totalKm * 0.139
        val byMode = mutableMapOf<String, Double>()
        val routeCounts = mutableMapOf<String, Int>()
        val lineCounts = mutableMapOf<String, Int>()
        for (e in all) {
            byMode[e.primaryMode] = (byMode[e.primaryMode] ?: 0.0) + e.distanceKm
            val rk = "${e.fromName} -> ${e.toName}"
            routeCounts[rk] = (routeCounts[rk] ?: 0) + 1
            if (e.lineLabel.isNotBlank()) lineCounts[e.lineLabel] = (lineCounts[e.lineLabel] ?: 0) + 1
        }
        return TravelWrappedStats(
            totalTrips = all.size,
            totalKm = totalKm,
            totalMinutes = totalMin,
            totalDelayMinutes = totalDelay,
            co2SavedKg = co2SavedKg,
            kmByMode = byMode,
            topRoutes = routeCounts.entries.sortedByDescending { it.value }.take(4).map { it.key to it.value },
            topLines = lineCounts.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
        )
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        if ((lat1 == 0.0 && lon1 == 0.0) || (lat2 == 0.0 && lon2 == 0.0)) return 0.0
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return 2.0 * r * atan2(sqrt(a), sqrt(1.0 - a))
    }
}

