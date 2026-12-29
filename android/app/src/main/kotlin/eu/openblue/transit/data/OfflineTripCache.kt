package eu.openblue.transit.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Lightweight local JSON cache so trip stops remain viewable offline (e.g. in train tunnels).
 */
object OfflineTripCache {
    private fun dir(context: Context): File = File(context.filesDir, "offline_trips").apply { mkdirs() }

    fun saveTripStops(context: Context, tripId: Long, stops: List<TripStopItem>) {
        if (tripId <= 0 || stops.isEmpty()) return
        runCatching {
            val arr = JSONArray()
            for (s in stops) {
                arr.put(JSONObject().apply {
                    put("index", s.index)
                    put("name", s.name)
                    put("time", s.time)
                    put("latitude", s.latitude)
                    put("longitude", s.longitude)
                    put("zoneId", s.zoneId)
                    put("platformCode", s.platformCode)
                    put("stopFlags", s.stopFlags)
                })
            }
            File(dir(context), "stops_$tripId.json").writeText(arr.toString())
        }
    }

    fun loadTripStops(context: Context, tripId: Long): List<TripStopItem>? {
        val f = File(dir(context), "stops_$tripId.json")
        if (!f.exists()) return null
        return runCatching {
            val arr = JSONArray(f.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                TripStopItem(
                    index = o.optLong("index", 0L),
                    name = o.optString("name", ""),
                    time = o.optString("time", ""),
                    latitude = o.optDouble("latitude", 0.0),
                    longitude = o.optDouble("longitude", 0.0),
                    zoneId = o.optString("zoneId", ""),
                    platformCode = o.optString("platformCode", ""),
                    stopFlags = o.optInt("stopFlags", 0)
                )
            }
        }.getOrNull()
    }
}
