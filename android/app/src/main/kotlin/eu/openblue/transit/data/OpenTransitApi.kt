package eu.openblue.transit.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class OpenTransitApi(
    private val baseUrl: String = "https://transit.open-blue.eu"
) {
    @Volatile
    var countryCode: String = "cz"

    val shareBaseUrl: String
        get() = baseUrl.trimEnd('/')

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun parseDisruptions(arr: JSONArray?): List<DisruptionItem> {
        if (arr == null || arr.length() == 0) return emptyList()
        val list = ArrayList<DisruptionItem>(arr.length())
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            val nsArr = d.optJSONArray("nadSections")
            val nadSections = if (nsArr != null && nsArr.length() > 0) {
                List(nsArr.length()) { j ->
                    val ns = nsArr.optJSONObject(j)
                    NadSectionItem(
                        from = ns?.optString("from", "") ?: "",
                        to = ns?.optString("to", "") ?: ""
                    )
                }.filter { it.from.isNotBlank() && it.to.isNotBlank() }
            } else emptyList()
            list.add(
                DisruptionItem(
                    id = d.optString("id", ""),
                    title = d.optString("title", ""),
                    description = d.optString("description", ""),
                    severity = d.optString("severity", "warning"),
                    source = d.optString("source", "PID"),
                    url = d.optString("url", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                    isNad = d.optBoolean("isNad", false),
                    nadSections = nadSections
                )
            )
        }
        return list
    }

    suspend fun createSharedTrip(jsonBody: String): String? = withContext(Dispatchers.IO) {
        val url = URL("$baseUrl/api/shared-trips")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(jsonBody) }
            val code = conn.responseCode
            if (code !in 200..299) return@withContext null
            val body = conn.inputStream?.bufferedReader()?.use { it.readText() } ?: return@withContext null
            JSONObject(body).optString("id", "").ifBlank { null }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    suspend fun fetchSharedTrip(id: String): String? = withContext(Dispatchers.IO) {
        try {
            getString("/api/shared-trips/${encode(id.trim())}")
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun getString(pathAndQuery: String): String = withContext(Dispatchers.IO) {
        val url = URL("$baseUrl$pathAndQuery")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 15000
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            body
        } finally {
            conn.disconnect()
        }
    }

    suspend fun searchTrips(
        query: String,
        date: String? = null,
        country: String = countryCode,
        limit: Int = 25
    ): List<TripSearchItem> {
        val sb = StringBuilder("/api/trips/search?country=${encode(country)}&q=${encode(query.trim())}&limit=$limit")
        if (!date.isNullOrBlank()) sb.append("&date=${encode(date.take(10))}")
        val body = getString(sb.toString())
        val obj = JSONObject(body)
        val arr = obj.optJSONArray("trips") ?: JSONArray()
        val list = ArrayList<TripSearchItem>(arr.length())
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val fs = t.optJSONObject("firstStop")
            val ls = t.optJSONObject("lastStop")
            val disrList = parseDisruptions(t.optJSONArray("disruptions"))
            list.add(
                TripSearchItem(
                    tripId = t.optLong("tripId", -1L),
                    date = t.optString("date", ""),
                    line = t.optString("line", ""),
                    routeShortName = t.optString("routeShortName", ""),
                    shortName = t.optString("shortName", ""),
                    routeType = t.optInt("routeType", 3),
                    headsign = t.optString("headsign", ""),
                    agencyName = t.optString("agencyName", ""),
                    wheelchairAccessible = t.optBoolean("wheelchairAccessible", false),
                    firstDepartureTime = t.optString("firstDepartureTime", ""),
                    lastArrivalTime = t.optString("lastArrivalTime", ""),
                    durationMinutes = t.optInt("durationMinutes", 0),
                    firstStop = StopItem(
                        index = fs?.optLong("index", -1L) ?: -1L,
                        name = fs?.optString("name", "") ?: "",
                        latitude = fs?.optDouble("latitude", 0.0) ?: 0.0,
                        longitude = fs?.optDouble("longitude", 0.0) ?: 0.0,
                        zoneId = fs?.optString("zoneId", "") ?: "",
                        platformCode = fs?.optString("platformCode", "") ?: ""
                    ),
                    lastStop = StopItem(
                        index = ls?.optLong("index", -1L) ?: -1L,
                        name = ls?.optString("name", "") ?: "",
                        latitude = ls?.optDouble("latitude", 0.0) ?: 0.0,
                        longitude = ls?.optDouble("longitude", 0.0) ?: 0.0,
                        zoneId = ls?.optString("zoneId", "") ?: "",
                        platformCode = ls?.optString("platformCode", "") ?: ""
                    ),
                    liveDelaySeconds = if (t.isNull("liveDelaySeconds")) null else t.optInt("liveDelaySeconds"),
                    liveDelayMinutes = if (t.isNull("liveDelayMinutes")) null else t.optInt("liveDelayMinutes"),
                    liveDelayStopName = t.optString("liveDelayStopName", "").ifBlank { null },
                    liveLatitude = if (t.isNull("liveLatitude")) null else t.optDouble("liveLatitude"),
                    liveLongitude = if (t.isNull("liveLongitude")) null else t.optDouble("liveLongitude"),
                    disruptions = disrList
                )
            )
        }
        return list
    }

    suspend fun fetchLiveVehicles(
        country: String = countryCode,
        minLat: Double? = null,
        maxLat: Double? = null,
        minLon: Double? = null,
        maxLon: Double? = null,
        mode: String = "all",
        limit: Int = 350
    ): LiveVehiclesResponse {
        val sb = StringBuilder("/api/live-vehicles?country=${encode(country)}&mode=${encode(mode)}&limit=$limit")
        if (minLat != null && maxLat != null && minLon != null && maxLon != null) {
            sb.append("&minLat=$minLat&maxLat=$maxLat&minLon=$minLon&maxLon=$maxLon")
        }
        val body = getString(sb.toString())
        val obj = JSONObject(body)
        val arr = obj.optJSONArray("vehicles") ?: JSONArray()
        val list = ArrayList<LiveVehicleItem>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optJSONObject(i) ?: continue
            list.add(
                LiveVehicleItem(
                    tripId = v.optLong("tripId", -1L),
                    date = v.optString("date", ""),
                    line = v.optString("line", ""),
                    routeShortName = v.optString("routeShortName", ""),
                    shortName = v.optString("shortName", ""),
                    headsign = v.optString("headsign", ""),
                    routeType = v.optInt("routeType", 3),
                    agencyName = v.optString("agencyName", ""),
                    lat = v.optDouble("lat", 0.0),
                    lon = v.optDouble("lon", 0.0),
                    delaySeconds = v.optInt("delaySeconds", 0),
                    delayMinutes = v.optInt("delayMinutes", 0),
                    source = v.optString("source", "")
                )
            )
        }
        return LiveVehiclesResponse(
            country = obj.optString("country", country),
            totalWithGps = obj.optInt("totalWithGps", list.size),
            totalInView = obj.optInt("totalInView", list.size),
            vehicles = list
        )
    }

    suspend fun postLiveDelay(
        tripId: Long,
        date: String,
        lineLabel: String,
        stopIndex: Long,
        stopName: String,
        delaySeconds: Int,
        latitude: Double?,
        longitude: Double?,
        eventType: String = "exit"
    ): Boolean = withContext(Dispatchers.IO) {
        val url = URL("$baseUrl/api/live-delay")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            val body = JSONObject().apply {
                put("tripId", tripId)
                put("date", date)
                put("lineLabel", lineLabel)
                put("stopIndex", stopIndex)
                put("stopName", stopName)
                put("delaySeconds", delaySeconds)
                put("eventType", eventType)
                if (latitude != null) put("latitude", latitude)
                if (longitude != null) put("longitude", longitude)
            }.toString()
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
            conn.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }

    suspend fun postRouteShapeSegment(
        routeType: Int,
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        points: List<Pair<Double, Double>>
    ): Boolean = withContext(Dispatchers.IO) {
        if (points.size < 3) return@withContext false
        val url = URL("$baseUrl/api/route-shapes/segment")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 12000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            val ptsArr = JSONArray()
            for ((lat, lon) in points) {
                ptsArr.put(JSONArray().apply {
                    put(lat)
                    put(lon)
                })
            }
            val body = JSONObject().apply {
                put("country", countryCode)
                put("routeType", routeType)
                put("fromLat", fromLat)
                put("fromLon", fromLon)
                put("toLat", toLat)
                put("toLon", toLon)
                put("points", ptsArr)
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return@withContext false
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(text).optBoolean("accepted", false)
        } catch (_: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }

    suspend fun getTripSegmentShapes(tripId: Long): Map<Pair<Long, Long>, List<Pair<Double, Double>>> {
        val obj = JSONObject(getString("/api/trips/$tripId/stops?country=${encode(countryCode)}"))
        val arr = obj.optJSONArray("segmentShapes") ?: return emptyMap()
        val result = mutableMapOf<Pair<Long, Long>, List<Pair<Double, Double>>>()
        for (i in 0 until arr.length()) {
            val seg = arr.getJSONObject(i)
            val fromIdx = seg.optLong("fromIndex", -1L)
            val toIdx = seg.optLong("toIndex", -1L)
            val ptsArr = seg.optJSONArray("points") ?: continue
            if (fromIdx < 0 || toIdx < 0 || ptsArr.length() < 2) continue
            val pts = ArrayList<Pair<Double, Double>>(ptsArr.length())
            for (j in 0 until ptsArr.length()) {
                val p = ptsArr.optJSONArray(j) ?: continue
                if (p.length() >= 2) {
                    pts.add(p.getDouble(0) to p.getDouble(1))
                }
            }
            if (pts.size >= 2) {
                result[fromIdx to toIdx] = pts
            }
        }
        return result
    }

    suspend fun postAnonymousDailyPing(
        dayHash: String,
        weekHash: String,
        monthHash: String,
        appVersion: String,
        country: String
    ): Boolean = withContext(Dispatchers.IO) {
        val url = URL("$baseUrl/api/telemetry/ping")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 6000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            val body = JSONObject().apply {
                put("dayHash", dayHash)
                put("weekHash", weekHash)
                put("monthHash", monthHash)
                put("platform", "android")
                put("appVersion", appVersion)
                put("country", country)
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            conn.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }

    suspend fun getHealth(): HealthInfo {
        val obj = JSONObject(getString("/api/health"))
        return HealthInfo(
            baseDate = obj.optString("baseDate", ""),
            connections = obj.optLong("connections", 0L)
        )
    }

    suspend fun getAppVersion(): AppVersionInfo {
        val obj = JSONObject(getString("/api/app/version"))
        return AppVersionInfo(
            versionCode = obj.optInt("versionCode", 1),
            versionName = obj.optString("versionName", "1.0"),
            releaseNotes = obj.optString("releaseNotes", ""),
            apkSizeBytes = obj.optLong("apkSizeBytes", 0L),
            downloadUrl = obj.optString("downloadUrl", "/download/OpenTransit.apk")
        )
    }

    suspend fun searchStops(query: String): List<StopItem> {
        if (query.trim().length < 2) return emptyList()
        val arr = JSONArray(getString("/api/stops?q=${encode(query.trim())}&limit=8&country=${encode(countryCode)}"))
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            StopItem(
                index = o.getLong("index"),
                name = o.getString("name"),
                latitude = o.optDouble("latitude", 0.0),
                longitude = o.optDouble("longitude", 0.0),
                zoneId = o.optString("zoneId", ""),
                platformCode = o.optString("platformCode", ""),
                stopType = o.optString("stopType", "bus"),
                stopCount = o.optInt("stopCount", 0)
            )
        }
    }

    suspend fun getNearbyStops(lat: Double, lon: Double, limit: Int = 8): List<NearbyStopItem> {
        val arr = JSONArray(getString("/api/stops/nearby?lat=$lat&lon=$lon&limit=$limit&country=${encode(countryCode)}"))
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            NearbyStopItem(
                index = o.getLong("index"),
                name = o.getString("name"),
                latitude = o.optDouble("latitude", 0.0),
                longitude = o.optDouble("longitude", 0.0),
                zoneId = o.optString("zoneId", ""),
                distanceMeters = o.optInt("distanceMeters", 0)
            )
        }
    }

    suspend fun getStopDepartures(stopIndex: Long, timeIso: String? = null, limit: Int = 18): DepartureBoardResponse {
        val q = buildString {
            append("/api/stops/$stopIndex/departures?limit=$limit&country=${encode(countryCode)}")
            if (!timeIso.isNullOrBlank()) append("&time=${encode(timeIso)}")
        }
        val root = JSONObject(getString(q))
        val arr = root.optJSONArray("departures") ?: JSONArray()
        val items = List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            DepartureBoardItem(
                tripId = o.optLong("tripId", -1L),
                date = o.optString("date", ""),
                line = o.optString("line", ""),
                routeShortName = o.optString("routeShortName", ""),
                shortName = o.optString("shortName", ""),
                routeType = o.optInt("routeType", 3),
                headsign = o.optString("headsign", ""),
                agencyName = o.optString("agencyName", ""),
                platformCode = o.optString("platformCode", ""),
                departureStopIndex = o.optLong("departureStopIndex", stopIndex),
                departureTime = o.optString("departureTime", ""),
                inMinutes = o.optInt("inMinutes", 0),
                wheelchairAccessible = o.optBoolean("wheelchairAccessible", false),
                liveDelaySeconds = if (o.isNull("liveDelaySeconds")) null else o.optInt("liveDelaySeconds"),
                liveDelayStopName = o.optString("liveDelayStopName", "").ifBlank { null },
                liveLatitude = if (o.has("liveLatitude") && !o.isNull("liveLatitude")) o.getDouble("liveLatitude") else null,
                liveLongitude = if (o.has("liveLongitude") && !o.isNull("liveLongitude")) o.getDouble("liveLongitude") else null,
                attributes = o.optInt("attributes", if (o.optBoolean("wheelchairAccessible", false)) 1 else 0),
                firstDepartureTime = o.optString("firstDepartureTime", ""),
                lastArrivalTime = o.optString("lastArrivalTime", ""),
                durationMinutes = o.optInt("durationMinutes", 0),
                firstStop = o.optJSONObject("firstStop")?.let { s ->
                    StopItem(
                        index = s.getLong("index"),
                        name = s.getString("name"),
                        latitude = s.optDouble("latitude", 0.0),
                        longitude = s.optDouble("longitude", 0.0),
                        zoneId = s.optString("zoneId", ""),
                        platformCode = s.optString("platformCode", "")
                    )
                },
                lastStop = o.optJSONObject("lastStop")?.let { s ->
                    StopItem(
                        index = s.getLong("index"),
                        name = s.getString("name"),
                        latitude = s.optDouble("latitude", 0.0),
                        longitude = s.optDouble("longitude", 0.0),
                        zoneId = s.optString("zoneId", ""),
                        platformCode = s.optString("platformCode", "")
                    )
                },
                disruptions = parseDisruptions(o.optJSONArray("disruptions"))
            )
        }
        return DepartureBoardResponse(
            stopIndex = root.optLong("stopIndex", stopIndex),
            stopName = root.optString("stopName", ""),
            zoneId = root.optString("zoneId", ""),
            queryTime = root.optString("queryTime", ""),
            departures = items
        )
    }

    suspend fun getLiveDelays(date: String): Map<Long, LiveDelaySummary> {
        val root = JSONObject(getString("/api/live-delays?date=${encode(date)}"))
        val arr = root.optJSONArray("delays") ?: JSONArray()
        val map = mutableMapOf<Long, LiveDelaySummary>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val tripId = o.optLong("tripId", -1L)
            if (tripId < 0) continue
            map[tripId] = LiveDelaySummary(
                tripId = tripId,
                date = o.optString("date", date),
                stopName = o.optString("stopName", ""),
                delaySeconds = o.optInt("delaySeconds", 0),
                latitude = if (o.isNull("latitude")) null else o.optDouble("latitude"),
                longitude = if (o.isNull("longitude")) null else o.optDouble("longitude")
            )
        }
        return map
    }

    suspend fun matchTrip(
        currentLat: Double,
        currentLon: Double,
        boardingLat: Double?,
        boardingLon: Double?,
        speedMps: Double?,
        bearingDeg: Double?
    ): List<TripMatchCandidate> = withContext(Dispatchers.IO) {
        val url = URL("$baseUrl/api/trips/match")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            val body = JSONObject().apply {
                put("currentLat", currentLat)
                put("currentLon", currentLon)
                if (boardingLat != null) put("boardingLat", boardingLat)
                if (boardingLon != null) put("boardingLon", boardingLon)
                if (speedMps != null) put("speedMps", speedMps)
                if (bearingDeg != null) put("bearingDeg", bearingDeg)
            }.toString()
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
            val code = conn.responseCode
            if (code !in 200..299) return@withContext emptyList()
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            val arr = root.optJSONArray("candidates") ?: return@withContext emptyList()
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val stopsArr = o.optJSONArray("stops") ?: JSONArray()
                val stops = List(stopsArr.length()) { j ->
                    val s = stopsArr.getJSONObject(j)
                    TripStopItem(
                        index = s.optLong("index", 0L),
                        name = s.optString("name", ""),
                        time = s.optString("time", ""),
                        latitude = s.optDouble("latitude", 0.0),
                        longitude = s.optDouble("longitude", 0.0),
                        zoneId = s.optString("zoneId", ""),
                        platformCode = s.optString("platformCode", "")
                    )
                }
                TripMatchCandidate(
                    tripId = o.optLong("tripId", -1L),
                    date = o.optString("date", ""),
                    line = o.optString("line", ""),
                    routeType = o.optInt("routeType", 3),
                    headsign = o.optString("headsign", ""),
                    agencyName = o.optString("agencyName", ""),
                    boardingStopIndex = o.optLong("boardingStopIndex", 0L),
                    boardingStopName = o.optString("boardingStopName", ""),
                    boardingTime = o.optString("boardingTime", ""),
                    nextStopName = o.optString("nextStopName", ""),
                    nextStopTime = o.optString("nextStopTime", ""),
                    confidence = o.optInt("confidence", 0),
                    liveDelaySeconds = if (o.isNull("liveDelaySeconds")) null else o.optInt("liveDelaySeconds"),
                    stops = stops
                )
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    suspend fun searchRoutes(
        fromIndex: Long,
        toIndex: Long,
        departureIso: String,
        mode: String,
        count: Int,
        maxWalk: Int,
        minTransfer: Int,
        wheelchair: Boolean,
        vias: List<StopItem>,
        allowedModes: Set<String> = emptySet(),
        maxTransfers: Int = -1,
        walkSpeed: Double = 1.0,
        includeBikes: Boolean = true,
        includeRunning: Boolean = true
    ): RoutesResponse {
        val sb = StringBuilder("/api/routes?from=$fromIndex&to=$toIndex&country=${encode(countryCode)}")
        sb.append("&departure=${encode(departureIso)}")
        sb.append("&mode=${encode(mode)}")
        sb.append("&count=$count")
        sb.append("&maxWalk=$maxWalk")
        sb.append("&minTransfer=$minTransfer")
        sb.append("&wheelchair=$wheelchair")
        if (allowedModes.isNotEmpty() && allowedModes.size < 4) {
            sb.append("&modes=${encode(allowedModes.joinToString(","))}")
        }
        if (maxTransfers >= 0) {
            sb.append("&maxTransfers=$maxTransfers")
        }
        if (walkSpeed != 1.0) {
            sb.append("&walkSpeed=$walkSpeed")
        }
        if (!includeBikes) {
            sb.append("&includeBikes=false")
        }
        if (!includeRunning) {
            sb.append("&includeRunning=false")
        }
        if (vias.isNotEmpty()) {
            sb.append("&via=${encode(vias.joinToString(",") { it.index.toString() })}")
        }

        val root = JSONObject(getString(sb.toString()))
        val originObj = root.getJSONObject("origin")
        val targetObj = root.getJSONObject("target")
        val journeysArr = root.getJSONArray("journeys")

        val journeys = List(journeysArr.length()) { i -> parseJourney(journeysArr.getJSONObject(i)) }
        return RoutesResponse(
            origin = StopItem(originObj.getLong("index"), originObj.getString("name")),
            target = StopItem(targetObj.getLong("index"), targetObj.getString("name")),
            queryMs = root.optDouble("queryMs", 0.0),
            baseDateStr = departureIso.take(10),
            journeys = journeys
        )
    }

    suspend fun getTripStops(tripId: Long): List<TripStopItem> {
        val obj = JSONObject(getString("/api/trips/$tripId/stops?country=${encode(countryCode)}"))
        val arr = obj.getJSONArray("stops")
        return List(arr.length()) { i ->
            val s = arr.getJSONObject(i)
            TripStopItem(
                index = s.getLong("index"),
                name = s.getString("name"),
                time = s.getString("time"),
                latitude = s.optDouble("latitude", 0.0),
                longitude = s.optDouble("longitude", 0.0),
                zoneId = s.optString("zoneId", ""),
                platformCode = s.optString("platformCode", ""),
                stopFlags = s.optInt("stopFlags", 0)
            )
        }
    }

    suspend fun getTripInfo(tripId: Long): TripExtraInfo {
        val obj = JSONObject(getString("/api/trip-info?tripId=$tripId&country=${encode(countryCode)}"))
        val amArr = obj.optJSONArray("amenities")
        val amenities = if (amArr != null) {
            List(amArr.length()) { i ->
                val a = amArr.getJSONObject(i)
                TripAmenityItem(
                    icon = a.optString("icon", "train"),
                    text = a.optString("text", ""),
                    isRestriction = a.optBoolean("isRestriction", false)
                )
            }.filter { it.text.isNotBlank() }
        } else emptyList()
        val disruptions = parseDisruptions(obj.optJSONArray("disruptions")).filter { it.title.isNotBlank() }
        val compObj = obj.optJSONObject("composition")
        val composition = if (compObj != null) {
            val carsArr = compObj.optJSONArray("cars")
            val cars = if (carsArr != null) {
                List(carsArr.length()) { i ->
                    val c = carsArr.getJSONObject(i)
                    val cAmArr = c.optJSONArray("amenities")
                    val cAm = if (cAmArr != null) {
                        List(cAmArr.length()) { j -> cAmArr.optString(j, "") }.filter { it.isNotBlank() }
                    } else emptyList()
                    val snArr = c.optJSONArray("seatNumbers")
                    val seatNums = if (snArr != null) {
                        List(snArr.length()) { j -> snArr.optInt(j, -1) }.filter { it > 0 }
                    } else emptyList()
                    val epObj = c.optJSONObject("exactPlan")
                    val exactPlan = if (epObj != null) {
                        val sArr = epObj.optJSONArray("seats")
                        val seats = if (sArr != null) {
                            List(sArr.length()) { j ->
                                val so = sArr.getJSONObject(j)
                                ExactSeatPoint(
                                    num = so.optInt("num", 0),
                                    x = so.optDouble("x", 0.0).toFloat(),
                                    y = so.optDouble("y", 0.0).toFloat(),
                                    w = so.optDouble("w", 20.0).toFloat(),
                                    h = so.optDouble("h", 20.0).toFloat(),
                                    isFree = so.optBoolean("isFree", true),
                                    facing = if (so.isNull("facing")) "up" else so.optString("facing", "up").ifBlank { "up" },
                                    label = if (so.isNull("label")) null else so.optString("label", "").ifBlank { null }
                                )
                            }.filter { it.num > 0 }
                        } else emptyList()
                        val fArr = epObj.optJSONArray("facilities")
                        val facs = if (fArr != null) {
                            List(fArr.length()) { j ->
                                val fo = fArr.getJSONObject(j)
                                ExactFacilityRect(
                                    type = fo.optString("type", ""),
                                    x = fo.optDouble("x", 0.0).toFloat(),
                                    y = fo.optDouble("y", 0.0).toFloat(),
                                    w = fo.optDouble("w", 20.0).toFloat(),
                                    h = fo.optDouble("h", 20.0).toFloat(),
                                    label = if (fo.isNull("label")) null else fo.optString("label", "").ifBlank { null }
                                )
                            }.filter { it.type.isNotBlank() }
                        } else emptyList()
                        val dArr = epObj.optJSONArray("dividers")
                        val divs = if (dArr != null) {
                            List(dArr.length()) { j ->
                                val dv = dArr.getJSONObject(j)
                                ExactDividerLine(
                                    x1 = dv.optDouble("x1", 0.0).toFloat(),
                                    y1 = dv.optDouble("y1", 0.0).toFloat(),
                                    x2 = dv.optDouble("x2", 0.0).toFloat(),
                                    y2 = dv.optDouble("y2", 0.0).toFloat(),
                                    dashed = dv.optBoolean("dashed", false)
                                )
                            }
                        } else emptyList()
                        if (seats.isNotEmpty()) {
                            ExactCoachPlan(
                                viewW = epObj.optDouble("viewW", 186.0).toFloat(),
                                viewH = epObj.optDouble("viewH", 1325.0).toFloat(),
                                seats = seats,
                                facilities = facs,
                                dividers = divs
                            )
                        } else null
                    } else null
                    TrainCarriageInfo(
                        number = c.optString("number", "${i + 1}"),
                        series = c.optString("series", ""),
                        classLabel = c.optString("classLabel", ""),
                        classLevel = c.optInt("classLevel", 2),
                        accent = c.optString("accent", "#38BDF8"),
                        layoutType = c.optString("layoutType", "open_2plus2"),
                        zoneHighlight = c.optString("zoneHighlight", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                        sector = c.optString("sector", ""),
                        seatCount = c.optInt("seatCount", 0),
                        amenities = cAm,
                        seatNumbers = seatNums,
                        exactPlan = exactPlan
                    )
                }
            } else emptyList()
            if (cars.isNotEmpty()) {
                TrainCompositionInfo(
                    unitName = compObj.optString("unitName", ""),
                    direction = compObj.optString("direction", ""),
                    hasLocomotive = compObj.optBoolean("hasLocomotive", false),
                    locomotiveLabel = compObj.optString("locomotiveLabel", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                    isEstimated = compObj.optBoolean("isEstimated", true),
                    cars = cars
                )
            } else null
        } else null
        val customObj = obj.optJSONObject("customLayout")
        val customLayout = if (customObj != null) {
            val cellsArr = customObj.optJSONArray("cells")
            val cells = if (cellsArr != null) {
                List(cellsArr.length()) { i ->
                    val ce = cellsArr.getJSONObject(i)
                    CustomLayoutCell(
                        x = ce.optInt("x", 0),
                        y = ce.optInt("y", 0),
                        type = ce.optString("type", ""),
                        rotation = ce.optInt("rotation", 0),
                        label = ce.optString("label", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                        zone = ce.optString("zone", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                        deck = ce.optInt("deck", 0).coerceIn(0, 1)
                    )
                }.filter { it.type.isNotBlank() }
            } else emptyList()
            val doorsArr = customObj.optJSONArray("doors")
            val doors = if (doorsArr != null) {
                List(doorsArr.length()) { i ->
                    val d = doorsArr.getJSONObject(i)
                    CustomLayoutDoor(
                        side = d.optString("side", "right"),
                        row = d.optInt("row", 0),
                        span = d.optInt("span", 1).coerceAtLeast(1)
                    )
                }
            } else emptyList()
            val jointsArr = customObj.optJSONArray("joints")
            val joints = if (jointsArr != null) {
                List(jointsArr.length()) { i -> jointsArr.optInt(i, -1) }.filter { it >= 0 }
            } else emptyList()
            if (cells.isNotEmpty()) {
                CustomVehicleLayout(
                    id = customObj.optString("id", ""),
                    name = customObj.optString("name", ""),
                    country = customObj.optString("country", countryCode),
                    cols = customObj.optInt("cols", 5).coerceIn(3, 12),
                    rows = customObj.optInt("rows", 12).coerceIn(4, 30),
                    decks = customObj.optInt("decks", 1).coerceIn(1, 2),
                    cells = cells,
                    doors = doors,
                    joints = joints,
                    scopeMode = customObj.optString("scopeMode", "trip_only"),
                    routeShortName = customObj.optString("routeShortName", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                    headsign = customObj.optString("headsign", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                    departureTime = customObj.optString("departureTime", "").takeIf { s -> s.isNotEmpty() && s != "null" }
                )
            } else null
        } else null
        val connCode = obj.optString("connectionCode", "").takeIf { it.isNotEmpty() && it != "null" }
            ?: "OT-${countryCode.uppercase()}-$tripId"
        return TripExtraInfo(
            connectionCode = connCode,
            amenities = amenities,
            disruptions = disruptions,
            composition = composition,
            customLayout = customLayout
        )
    }

    data class IredoTariffBundle(
        val primary: IredoTariff,
        val tickets: List<IredoTariff>,
        val splitStop: String?
    )

    suspend fun getIredoTariff(
        fromZone: String,
        toZone: String,
        visitedZones: String? = null,
        durationMin: Int = 0
    ): IredoTariffBundle {
        val sb = StringBuilder("/api/iredo-tariff?fromZone=${encode(fromZone)}&toZone=${encode(toZone)}")
        if (!visitedZones.isNullOrBlank()) sb.append("&visitedZones=${encode(visitedZones)}")
        if (durationMin > 0) sb.append("&durationMin=$durationMin")
        val obj = JSONObject(getString(sb.toString()))
        val primary = parseIredoTariff(obj)
        val ticketsArr = obj.optJSONArray("tickets")
        val tickets = if (ticketsArr != null && ticketsArr.length() > 0) {
            List(ticketsArr.length()) { i -> parseIredoTariff(ticketsArr.getJSONObject(i)) }
        } else listOf(primary)
        val split = obj.optString("splitStop", "").takeIf { it.isNotEmpty() && it != "null" }
        return IredoTariffBundle(primary, tickets, split)
    }

    suspend fun getIdolTariff(fromZone: String, toZone: String): IdolTariff {
        val obj = JSONObject(getString("/api/idol-tariff?fromZone=${encode(fromZone)}&toZone=${encode(toZone)}"))
        return parseIdolTariff(obj)
    }

    suspend fun getRegioJetTariff(q: RegioJetQuery, tariff: String): RegioJetTariff {
        val obj = JSONObject(
            getString(
                "/api/regiojet-tariff?from=${q.fromStopIndex}&to=${q.toStopIndex}" +
                    "&date=${encode(q.date)}&time=${encode(q.time)}&tariff=${encode(tariff)}"
            )
        )
        return parseRegioJetTariff(obj)
    }

    suspend fun getIredoZones(tariffs: List<IredoTariff>): List<IredoZonePolygon> {
        val overSet = linkedSetOf<String>()
        val endpointSet = linkedSetOf<String>()
        tariffs.forEach { t ->
            t.overzones?.split('|')?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { overSet += it }
            t.fromOredoZoneId?.let { overSet += it.toString(); endpointSet += it.toString() }
            t.toOredoZoneId?.let { overSet += it.toString(); endpointSet += it.toString() }
        }
        val params = mutableListOf<String>()
        if (overSet.isNotEmpty()) params += "overzones=${encode(overSet.joinToString("|"))}"
        if (endpointSet.isNotEmpty()) params += "endpointIds=${encode(endpointSet.joinToString("|"))}"
        val query = if (params.isNotEmpty()) "?${params.joinToString("&")}" else ""
        val root = JSONObject(getString("/api/iredo-zones$query"))
        val arr = root.getJSONArray("zones")
        return List(arr.length()) { i ->
            val z = arr.getJSONObject(i)
            IredoZonePolygon(
                id = z.optInt("id", 0),
                name = z.optString("name", ""),
                allowed = z.optBoolean("allowed", false),
                isEndpoint = z.optBoolean("isEndpoint", false),
                polygon = parseLatLonArray(z.optJSONArray("polygon"))
            )
        }
    }

    suspend fun getPidZones(zones: List<String>): List<PidZonePolygon> {
        val q = if (zones.isNotEmpty()) "?zones=${encode(zones.joinToString(","))}" else ""
        val root = JSONObject(getString("/api/pid-zones$q"))
        val arr = root.getJSONArray("zones")
        return List(arr.length()) { i ->
            val z = arr.getJSONObject(i)
            PidZonePolygon(
                zone = z.optString("zone", ""),
                isActive = z.optBoolean("isActive", false),
                polygon = parseLatLonArray(z.optJSONArray("polygon")),
                hole = z.optJSONArray("hole")?.let(::parseLatLonArray)?.takeIf { it.size >= 3 }
            )
        }
    }

    suspend fun getIdsJmkZones(zones: List<String>): List<SimpleZonePolygon> {
        if (zones.isEmpty()) return emptyList()
        val root = JSONObject(getString("/api/idsjmk-zones?zones=${encode(zones.joinToString(","))}"))
        val arr = root.getJSONArray("zones")
        return List(arr.length()) { i ->
            val z = arr.getJSONObject(i)
            SimpleZonePolygon(
                zone = z.optString("zone", ""),
                isActive = z.optBoolean("isActive", false),
                polygon = parseLatLonArray(z.optJSONArray("polygon"))
            )
        }
    }

    suspend fun getIdolZones(zones: List<String>): List<SimpleZonePolygon> {
        if (zones.isEmpty()) return emptyList()
        val root = JSONObject(getString("/api/idol-zones?zones=${encode(zones.joinToString(","))}"))
        val arr = root.getJSONArray("zones")
        return List(arr.length()) { i ->
            val z = arr.getJSONObject(i)
            SimpleZonePolygon(
                zone = z.optString("zone", ""),
                isActive = z.optBoolean("isActive", false),
                polygon = parseLatLonArray(z.optJSONArray("polygon"))
            )
        }
    }

    suspend fun getMetroLines(): List<MetroLineItem> {
        val root = JSONObject(getString("/api/metro-lines?country=${encode(countryCode)}"))
        val arr = root.getJSONArray("lines")
        return List(arr.length()) { i ->
            val l = arr.getJSONObject(i)
            val stArr = l.getJSONArray("stations")
            MetroLineItem(
                line = l.optString("line", ""),
                color = l.optString("color", "#0099ff"),
                stations = List(stArr.length()) { j ->
                    val s = stArr.getJSONObject(j)
                    MetroStationItem(
                        name = s.optString("name", ""),
                        lat = s.optDouble("lat", 0.0),
                        lon = s.optDouble("lon", 0.0)
                    )
                }
            )
        }
    }

    private fun parseLatLonArray(arr: JSONArray?): List<LatLon> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val pair = arr.getJSONArray(i)
            LatLon(pair.getDouble(0), pair.getDouble(1))
        }
    }

    private fun parseJourney(o: JSONObject): JourneyItem {
        val legsArr = o.getJSONArray("legs")
        val legs = List(legsArr.length()) { i ->
            val l = legsArr.getJSONObject(i)
            val ds = l.getJSONObject("departureStop")
            val as_ = l.getJSONObject("arrivalStop")
            val tObj = l.optJSONObject("trip")
            val bObj = l.optJSONObject("bikeInfo")
            LegItem(
                isTransfer = l.getBoolean("isTransfer"),
                isRunning = l.optBoolean("isRunning", false),
                isBike = l.optBoolean("isBike", false),
                bikeInfo = bObj?.let {
                    BikeLegInfo(
                        provider = it.optString("provider", "Nextbike"),
                        startStation = it.optString("startStation", ""),
                        startStationMeters = it.optInt("startStationMeters", 0),
                        bikesAvailable = it.optInt("bikesAvailable", 0),
                        endStation = it.optString("endStation", ""),
                        endStationMeters = it.optInt("endStationMeters", 0),
                        distanceMeters = it.optInt("distanceMeters", 0)
                    )
                },
                departureTime = l.getString("departureTime"),
                arrivalTime = l.getString("arrivalTime"),
                durationMinutes = l.getInt("durationMinutes"),
                departureStop = StopItem(
                    index = ds.getLong("index"),
                    name = ds.getString("name"),
                    latitude = ds.optDouble("latitude", 0.0),
                    longitude = ds.optDouble("longitude", 0.0),
                    zoneId = ds.optString("zoneId", ""),
                    platformCode = ds.optString("platformCode", "")
                ),
                arrivalStop = StopItem(
                    index = as_.getLong("index"),
                    name = as_.getString("name"),
                    latitude = as_.optDouble("latitude", 0.0),
                    longitude = as_.optDouble("longitude", 0.0),
                    zoneId = as_.optString("zoneId", ""),
                    platformCode = as_.optString("platformCode", "")
                ),
                trip = tObj?.let {
                    TripInfo(
                        tripId = it.optLong("tripId", -1L),
                        shortName = it.optString("shortName", ""),
                        routeShortName = it.optString("routeShortName", ""),
                        routeType = it.optInt("routeType", 3),
                        agencyName = it.optString("agencyName", ""),
                        wheelchairAccessible = it.optBoolean("wheelchairAccessible", false),
                        headsign = it.optString("headsign", ""),
                        routeId = it.optString("routeId", ""),
                        liveDelaySeconds = if (it.has("liveDelaySeconds") && !it.isNull("liveDelaySeconds")) it.getInt("liveDelaySeconds") else null,
                        liveDelayStopName = it.optString("liveDelayStopName", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                        liveLatitude = if (it.has("liveLatitude") && !it.isNull("liveLatitude")) it.getDouble("liveLatitude") else null,
                        liveLongitude = if (it.has("liveLongitude") && !it.isNull("liveLongitude")) it.getDouble("liveLongitude") else null,
                        attributes = it.optInt("attributes", if (it.optBoolean("wheelchairAccessible", false)) 1 else 0),
                        disruptions = parseDisruptions(it.optJSONArray("disruptions"))
                    )
                }
            )
        }

        val idolZonesArr = o.optJSONArray("idolZones")
        val idolZones = if (idolZonesArr != null) {
            List(idolZonesArr.length()) { i -> idolZonesArr.getString(i) }
        } else emptyList()

        val iredoTariffObj = o.optJSONObject("iredoTariff")?.let(::parseIredoTariff)
        val iredoTicketsArr = o.optJSONArray("iredoTickets")
        val iredoTickets = if (iredoTicketsArr != null && iredoTicketsArr.length() > 0) {
            List(iredoTicketsArr.length()) { i -> parseIredoTariff(iredoTicketsArr.getJSONObject(i)) }
        } else listOfNotNull(iredoTariffObj)

        return JourneyItem(
            departureTime = o.getString("departureTime"),
            arrivalTime = o.getString("arrivalTime"),
            durationMinutes = o.getInt("durationMinutes"),
            transfers = o.getInt("transfers"),
            requiresRunning = o.optBoolean("requiresRunning", false),
            requiresBike = o.optBoolean("requiresBike", false),
            delayWarning = o.optJSONObject("delayWarning")?.let { dw ->
                DelayTransferWarning(
                    missedLine = dw.optString("missedLine", ""),
                    nextLine = dw.optString("nextLine", ""),
                    delayMinutes = dw.optInt("delayMinutes", 0),
                    transferStop = dw.optString("transferStop", ""),
                    message = dw.optString("message", ""),
                    alternative = dw.optJSONObject("alternative")?.let { alt ->
                        DelayAlternativeInfo(
                            line = alt.optString("line", ""),
                            headsign = alt.optString("headsign", ""),
                            departureTime = alt.optString("departureTime", ""),
                            arrivalTime = alt.optString("arrivalTime", ""),
                            durationMinutes = alt.optInt("durationMinutes", 0)
                        )
                    }
                )
            },
            iredoFromZone = o.optString("iredoFromZone", "").takeIf { it.isNotEmpty() && it != "null" },
            iredoToZone = o.optString("iredoToZone", "").takeIf { it.isNotEmpty() && it != "null" },
            iredoVisitedZones = o.optString("iredoVisitedZones", "").takeIf { it.isNotEmpty() && it != "null" },
            iredoDurationMinutes = o.optInt("iredoDurationMinutes", 0),
            iredoTariff = iredoTariffObj,
            iredoTickets = iredoTickets,
            iredoSplitStop = o.optString("iredoSplitStop", "").takeIf { it.isNotEmpty() && it != "null" },
            pidTariff = o.optJSONObject("pidTariff")?.let(::parsePidTariff),
            idsJmkTariff = o.optJSONObject("idsJmkTariff")?.let(::parseIdsJmkTariff),
            idolFromZone = o.optString("idolFromZone", "").takeIf { it.isNotEmpty() && it != "null" },
            idolToZone = o.optString("idolToZone", "").takeIf { it.isNotEmpty() && it != "null" },
            idolZones = idolZones,
            idolTariff = o.optJSONObject("idolTariff")?.let(::parseIdolTariff),
            cdTariff = o.optJSONObject("cdTariff")?.let(::parseCdTariff),
            regioJetQuery = o.optJSONObject("regioJetQuery")?.let {
                RegioJetQuery(
                    fromStopIndex = it.getLong("fromStopIndex"),
                    toStopIndex = it.getLong("toStopIndex"),
                    fromName = it.getString("fromName"),
                    toName = it.getString("toName"),
                    date = it.getString("date"),
                    time = it.getString("time")
                )
            },
            regioJetTariff = o.optJSONObject("regioJetTariff")?.let(::parseRegioJetTariff),
            flixBusTariff = o.optJSONObject("flixBusTariff")?.let(::parseFlixBusTariff),
            mhdTrutnovTariff = o.optJSONObject("mhdTrutnovTariff")?.let(::parseMhdTrutnovTariff),
            tariffSplitStop = o.optString("tariffSplitStop", "").takeIf { it.isNotEmpty() && it != "null" },
            legs = legs
        )
    }

    private fun parseFlixBusTariff(o: JSONObject): FlixBusTariff = FlixBusTariff(
        fromCity = o.optString("fromCity", ""),
        toCity = o.optString("toCity", ""),
        departureDate = o.optString("departureDate", ""),
        departureTime = o.optString("departureTime", ""),
        arrivalTime = o.optString("arrivalTime", ""),
        price = o.optDouble("price", 0.0),
        priceWithFee = o.optDouble("priceWithFee", 0.0),
        currency = o.optString("currency", "CZK"),
        displayPrice = o.optString("displayPrice", ""),
        status = o.optString("status", "available"),
        bookingUrl = o.optString("bookingUrl", "")
    )

    private fun parseMhdTrutnovTariff(o: JSONObject): MhdTrutnovTariff = MhdTrutnovTariff(
        fromStop = o.optString("fromStop", ""),
        toStop = o.optString("toStop", ""),
        stopsCount = o.optInt("stopsCount", 1),
        zone = o.optInt("zone", 1),
        zoneLabel = o.optString("zoneLabel", ""),
        ticketCount = o.optInt("ticketCount", 1),
        validity = o.optString("validity", "1 jízda (nepřestupní)"),
        cardPriceCzk = o.optDouble("cardPriceCzk", 8.0),
        cashPriceCzk = o.optDouble("cashPriceCzk", 12.0),
        childCardPriceCzk = o.optDouble("childCardPriceCzk", 4.0),
        childCashPriceCzk = o.optDouble("childCashPriceCzk", 6.0)
    )

    private fun parseIredoTariff(o: JSONObject): IredoTariff {
        val faresArr = o.getJSONArray("fares")
        return IredoTariff(
            fromZoneName = o.getString("fromZoneName"),
            toZoneName = o.getString("toZoneName"),
            tariffUnits = o.getInt("tariffUnits"),
            overzones = o.optString("overzones", "").takeIf { it.isNotEmpty() && it != "null" },
            fromOredoZoneId = if (o.has("fromOredoZoneId") && !o.isNull("fromOredoZoneId")) o.getInt("fromOredoZoneId") else null,
            toOredoZoneId = if (o.has("toOredoZoneId") && !o.isNull("toOredoZoneId")) o.getInt("toOredoZoneId") else null,
            fares = List(faresArr.length()) { i ->
                val f = faresArr.getJSONObject(i)
                IredoFare(
                    tariffName = f.getString("tariffName"),
                    validity = f.getString("validity"),
                    cardPriceCzk = f.getDouble("cardPriceCzk"),
                    cashPriceCzk = f.getDouble("cashPriceCzk")
                )
            }
        )
    }

    private fun parsePidTariff(o: JSONObject): PidTariff {
        val zArr = o.getJSONArray("zones")
        val fArr = o.getJSONArray("fares")
        return PidTariff(
            zones = List(zArr.length()) { i -> zArr.getString(i) },
            zoneCount = o.getInt("zoneCount"),
            isPragueOnly = o.getBoolean("isPragueOnly"),
            fares = List(fArr.length()) { i ->
                val f = fArr.getJSONObject(i)
                PidFare(
                    tariffName = f.getString("tariffName"),
                    validity = f.getString("validity"),
                    appPriceCzk = f.getDouble("appPriceCzk"),
                    paperPriceCzk = f.getDouble("paperPriceCzk")
                )
            }
        )
    }

    private fun parseIdsJmkTariff(o: JSONObject): IdsJmkTariff {
        val zArr = o.getJSONArray("zones")
        val fArr = o.getJSONArray("fares")
        return IdsJmkTariff(
            zones = List(zArr.length()) { i -> zArr.getString(i) },
            zoneCount = o.getInt("zoneCount"),
            isBrnoOnly = o.getBoolean("isBrnoOnly"),
            fares = List(fArr.length()) { i ->
                val f = fArr.getJSONObject(i)
                IdsJmkFare(
                    tariffName = f.getString("tariffName"),
                    validity = f.getString("validity"),
                    priceCzk = f.getDouble("priceCzk")
                )
            }
        )
    }

    private fun parseIdolTariff(o: JSONObject): IdolTariff = IdolTariff(
        fromZoneName = o.getString("fromZoneName"),
        toZoneName = o.getString("toZoneName"),
        tariffUnits = o.getInt("tariffUnits"),
        tariffName = o.getString("tariffName"),
        validity = o.getString("validity"),
        cardPriceCzk = o.getDouble("cardPriceCzk"),
        cashPriceCzk = o.getDouble("cashPriceCzk")
    )

    private fun parseCdTariff(o: JSONObject): CdTariff = CdTariff(
        fromStation = o.getString("fromStation"),
        toStation = o.getString("toStation"),
        distanceKm = o.getInt("distanceKm"),
        tariffName = o.getString("tariffName"),
        validity = o.getString("validity"),
        flexiPriceCzk = o.getDouble("flexiPriceCzk"),
        in25PriceCzk = o.getDouble("in25PriceCzk"),
        halfPriceCzk = o.getDouble("halfPriceCzk")
    )

    private fun parseRegioJetTariff(o: JSONObject): RegioJetTariff {
        val clsArr = o.optJSONArray("classes")
        val classes = if (clsArr != null) {
            List(clsArr.length()) { i ->
                val c = clsArr.getJSONObject(i)
                RegioJetClassOption(
                    key = c.getString("key"),
                    name = c.getString("name"),
                    priceCzk = c.getDouble("priceCzk")
                )
            }
        } else emptyList()

        return RegioJetTariff(
            fromStation = o.getString("fromStation"),
            toStation = o.getString("toStation"),
            departureTime = o.getString("departureTime"),
            arrivalTime = o.getString("arrivalTime"),
            priceFromCzk = o.getDouble("priceFromCzk"),
            priceToCzk = o.getDouble("priceToCzk"),
            classes = classes,
            bookingUrl = o.optString("bookingUrl", "")
        )
    }

    suspend fun getWalkRoute(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, profile: String = "foot"): Pair<Int, List<Pair<Double, Double>>> {
        val obj = JSONObject(getString("/api/walk-route?fromLat=$fromLat&fromLon=$fromLon&toLat=$toLat&toLon=$toLon&profile=${encode(profile)}"))
        val distM = obj.optInt("distanceMeters", 0)
        val arr = obj.optJSONArray("coordinates") ?: JSONArray()
        val pts = mutableListOf<Pair<Double, Double>>()
        for (i in 0 until arr.length()) {
            val pair = arr.optJSONArray(i) ?: continue
            if (pair.length() >= 2) {
                pts.add(pair.getDouble(0) to pair.getDouble(1))
            }
        }
        return distM to pts
    }

    suspend fun getTripReports(
        tripId: Long,
        country: String = countryCode,
        date: String = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    ): List<TripReportItem> {
        val obj = JSONObject(getString("/api/reports?tripIds=$tripId&country=${encode(country)}&date=${encode(date)}"))
        val map = obj.optJSONObject("reports") ?: return emptyList()
        val arr = map.optJSONArray(tripId.toString()) ?: return emptyList()
        return List(arr.length()) { i -> parseTripReport(arr.getJSONObject(i)) }
    }

    suspend fun submitTripReport(
        tripId: Long,
        category: String,
        subCategory: String?,
        note: String?,
        onSite: Boolean,
        clientId: String,
        country: String = countryCode,
        date: String = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    ): TripReportItem = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val body = JSONObject().apply {
            put("country", country)
            put("tripId", tripId)
            put("date", date)
            put("category", category)
            if (!subCategory.isNullOrBlank()) put("subCategory", subCategory)
            if (!note.isNullOrBlank()) put("note", note)
            put("onSite", onSite)
        }
        val conn = (java.net.URL("$baseUrl/api/reports").openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("X-Client-Id", clientId)
        }
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
        val json = JSONObject(text)
        if (code !in 200..299) {
            throw RuntimeException(json.optString("error", "HTTP $code"))
        }
        parseTripReport(json)
    }

    suspend fun voteTripReport(
        reportId: String,
        action: String,
        clientId: String
    ): Pair<TripReportItem?, Boolean> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val body = JSONObject().apply { put("action", action) }
        val conn = (java.net.URL("$baseUrl/api/reports/${encode(reportId)}/vote").openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("X-Client-Id", clientId)
        }
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
        val json = JSONObject(text)
        if (code !in 200..299) {
            throw RuntimeException(json.optString("error", "HTTP $code"))
        }
        val hidden = json.optBoolean("hidden", false)
        val repObj = json.optJSONObject("report")
        (if (repObj != null) parseTripReport(repObj) else null) to hidden
    }

    private fun parseTripReport(o: JSONObject): TripReportItem = TripReportItem(
        id = o.optString("id", ""),
        country = o.optString("country", "cz"),
        tripId = o.optLong("tripId", 0L),
        date = o.optString("date", ""),
        category = o.optString("category", "disruption"),
        subCategory = o.optString("subCategory", "").ifBlank { null },
        note = o.optString("note", "").ifBlank { null },
        onSite = o.optBoolean("onSite", false),
        createdAtUtc = o.optString("createdAtUtc", ""),
        confirms = o.optInt("confirms", 1),
        resolved = o.optInt("resolved", 0)
    )

    private fun httpGet(path: String): String {
        val conn = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 12000
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) throw RuntimeException("HTTP $code")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun searchPlaces(
        query: String,
        lat: Double? = null,
        lon: Double? = null,
        country: String = "cz"
    ): List<NavPlaceResult> = withContext(Dispatchers.IO) {
        val sb = StringBuilder("/api/geocode?q=${encode(query)}&country=${encode(country)}")
        if (lat != null && lon != null) {
            sb.append("&lat=$lat&lon=$lon")
        }
        val text = httpGet(sb.toString())
        val arr = JSONArray(text)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            NavPlaceResult(
                name = o.optString("name", ""),
                subtitle = o.optString("subtitle", ""),
                lat = o.optDouble("lat", 0.0),
                lon = o.optDouble("lon", 0.0),
                type = o.optString("type", "poi"),
                stopIndex = if (o.has("stopIndex") && !o.isNull("stopIndex")) o.optLong("stopIndex") else null
            )
        }
    }

    suspend fun fetchPublicToilets(
        lat: Double,
        lon: Double,
        radiusMeters: Int = 1500
    ): List<PublicToiletItem> = withContext(Dispatchers.IO) {
        parseToiletList(httpGet("/api/public-toilets?lat=$lat&lon=$lon&radius=$radiusMeters"))
    }

    suspend fun fetchOpenWcToilets(
        lat: Double,
        lon: Double,
        radiusMeters: Int = 1500,
        nouzovka: Boolean = false
    ): List<PublicToiletItem> = withContext(Dispatchers.IO) {
        parseToiletList(httpGet("/api/openwc/guess?lat=$lat&lon=$lon&radius=$radiusMeters&nouzovka=$nouzovka"))
    }

    private fun parseToiletList(text: String): List<PublicToiletItem> {
        val arr = JSONArray(text)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            PublicToiletItem(
                id = o.optLong("id", 0L),
                name = o.optString("name", "Veřejné WC"),
                lat = o.optDouble("lat", 0.0),
                lon = o.optDouble("lon", 0.0),
                distanceMeters = o.optInt("distanceMeters", 0),
                fee = o.optString("fee", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                charge = o.optString("charge", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                wheelchair = o.optString("wheelchair", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                openingHours = o.optString("openingHours", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                changingTable = o.optBoolean("changingTable", false),
                operator = o.optString("operator", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                source = o.optString("source", "osm"),
                communityId = o.optString("communityId", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                confirms = o.optInt("confirms", 0),
                goneVotes = o.optInt("goneVotes", 0)
            )
        }
    }

    suspend fun addCommunityToilet(
        name: String,
        lat: Double,
        lon: Double,
        fee: String?,
        charge: String?,
        wheelchair: String?,
        openingHours: String?,
        changingTable: Boolean,
        note: String?,
        clientId: String
    ): PublicToiletItem? = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("name", name)
            put("lat", lat)
            put("lon", lon)
            if (fee != null) put("fee", fee)
            if (!charge.isNullOrBlank()) put("charge", charge)
            if (wheelchair != null) put("wheelchair", wheelchair)
            if (!openingHours.isNullOrBlank()) put("openingHours", openingHours)
            put("changingTable", changingTable)
            if (!note.isNullOrBlank()) put("note", note)
        }
        val conn = (URL("$baseUrl/api/public-toilets").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("X-Client-Id", clientId)
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return@withContext null
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            PublicToiletItem(
                id = o.optLong("id", 0L),
                name = o.optString("name", name),
                lat = o.optDouble("lat", lat),
                lon = o.optDouble("lon", lon),
                distanceMeters = o.optInt("distanceMeters", 0),
                fee = o.optString("fee", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                charge = o.optString("charge", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                wheelchair = o.optString("wheelchair", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                openingHours = o.optString("openingHours", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                changingTable = o.optBoolean("changingTable", false),
                operator = o.optString("operator", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                source = o.optString("source", "community"),
                communityId = o.optString("communityId", "").takeIf { s -> s.isNotEmpty() && s != "null" },
                confirms = o.optInt("confirms", 1),
                goneVotes = o.optInt("goneVotes", 0)
            )
        } finally {
            conn.disconnect()
        }
    }

    suspend fun voteCommunityToilet(
        communityId: String,
        action: String,
        clientId: String
    ): Boolean = withContext(Dispatchers.IO) {
        val body = JSONObject().apply { put("action", action) }
        val conn = (URL("$baseUrl/api/public-toilets/${encode(communityId)}/vote").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("X-Client-Id", clientId)
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    suspend fun planNavigation(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        mode: String = "transit",
        country: String = "cz",
        includeBikes: Boolean = true,
        lang: String = "cs"
    ): NavPlanResponse? = withContext(Dispatchers.IO) {
        try {
            val url = "/api/navigate/plan?fromLat=$fromLat&fromLon=$fromLon&toLat=$toLat&toLon=$toLon&mode=${encode(mode)}&country=${encode(country)}&includeBikes=$includeBikes&lang=${encode(lang)}"
            val text = httpGet(url)
            val o = JSONObject(text)
            val segsArr = o.optJSONArray("segments") ?: JSONArray()
            val segs = List(segsArr.length()) { i ->
                val s = segsArr.getJSONObject(i)
                val cArr = s.optJSONArray("coordinates") ?: JSONArray()
                val coords = List(cArr.length()) { ci ->
                    val pt = cArr.getJSONArray(ci)
                    pt.getDouble(0) to pt.getDouble(1)
                }
                val stArr = s.optJSONArray("steps") ?: JSONArray()
                val steps = List(stArr.length()) { si ->
                    val st = stArr.getJSONObject(si)
                    NavManeuverStep(
                        instruction = st.optString("instruction", ""),
                        maneuverType = st.optString("maneuverType", "straight"),
                        streetName = st.optString("streetName", ""),
                        distanceMeters = st.optInt("distanceMeters", 0),
                        durationSeconds = st.optInt("durationSeconds", 0),
                        lat = st.optDouble("lat", 0.0),
                        lon = st.optDouble("lon", 0.0)
                    )
                }
                val isArr = s.optJSONArray("intermediateStops")
                val interStops = if (isArr != null) {
                    List(isArr.length()) { ii ->
                        val isp = isArr.getJSONObject(ii)
                        NavTransitStopPoint(
                            name = isp.optString("name", ""),
                            lat = isp.optDouble("lat", 0.0),
                            lon = isp.optDouble("lon", 0.0),
                            time = isp.optString("time", "").takeIf { it.isNotEmpty() && it != "null" }
                        )
                    }
                } else emptyList()

                NavSegment(
                    kind = s.optString("kind", "walk"),
                    title = s.optString("title", ""),
                    subtitle = s.optString("subtitle", "").takeIf { it.isNotEmpty() && it != "null" },
                    distanceMeters = s.optInt("distanceMeters", 0),
                    durationSeconds = s.optInt("durationSeconds", 0),
                    coordinates = coords,
                    steps = steps,
                    lineName = s.optString("lineName", "").takeIf { it.isNotEmpty() && it != "null" },
                    mode = s.optString("mode", "").takeIf { it.isNotEmpty() && it != "null" },
                    headsign = s.optString("headsign", "").takeIf { it.isNotEmpty() && it != "null" },
                    fromStop = s.optString("fromStop", "").takeIf { it.isNotEmpty() && it != "null" },
                    toStop = s.optString("toStop", "").takeIf { it.isNotEmpty() && it != "null" },
                    departureTime = s.optString("departureTime", "").takeIf { it.isNotEmpty() && it != "null" },
                    arrivalTime = s.optString("arrivalTime", "").takeIf { it.isNotEmpty() && it != "null" },
                    platform = s.optString("platform", "").takeIf { it.isNotEmpty() && it != "null" },
                    stopCount = if (s.has("stopCount") && !s.isNull("stopCount")) s.optInt("stopCount") else null,
                    intermediateStops = interStops,
                    mobilityProvider = s.optString("mobilityProvider", "").takeIf { it.isNotEmpty() && it != "null" },
                    pickupStation = s.optString("pickupStation", "").takeIf { it.isNotEmpty() && it != "null" },
                    dropoffStation = s.optString("dropoffStation", "").takeIf { it.isNotEmpty() && it != "null" },
                    bikesAvailable = if (s.has("bikesAvailable") && !s.isNull("bikesAvailable")) s.optInt("bikesAvailable") else null
                )
            }
            NavPlanResponse(
                mode = o.optString("mode", mode),
                totalDistanceMeters = o.optInt("totalDistanceMeters", 0),
                totalDurationSeconds = o.optInt("totalDurationSeconds", 0),
                departureTime = o.optString("departureTime", ""),
                arrivalTime = o.optString("arrivalTime", ""),
                summary = o.optString("summary", ""),
                segments = segs
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun createLiveShare(
        country: String,
        tripId: Long,
        date: String,
        line: String,
        headsign: String,
        fromStop: String,
        toStop: String,
        departureTime: String,
        arrivalTime: String
    ): String? = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("country", country)
            put("tripId", tripId)
            put("date", date)
            put("line", line)
            put("headsign", headsign)
            put("fromStop", fromStop)
            put("toStop", toStop)
            put("departureTime", departureTime)
            put("arrivalTime", arrivalTime)
        }
        val conn = (URL("$baseUrl/api/live-share").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return@withContext null
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            o.optString("url", "").takeIf { it.isNotBlank() }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun fetchLastTripHome(
        fromLat: Double?,
        fromLon: Double?,
        toStopIndex: Long,
        country: String = "cz"
    ): LastTripHomeResult? = withContext(Dispatchers.IO) {
        try {
            val sb = StringBuilder("/api/last-trip-home?toStop=$toStopIndex&country=${encode(country)}")
            if (fromLat != null && fromLon != null) {
                sb.append("&fromLat=$fromLat&fromLon=$fromLon")
            }
            val o = JSONObject(httpGet(sb.toString()))
            val lArr = o.optJSONArray("lines") ?: JSONArray()
            LastTripHomeResult(
                boardingStop = o.optString("boardingStop", ""),
                destinationStop = o.optString("destinationStop", ""),
                departureTime = o.optString("departureTime", ""),
                arrivalTime = o.optString("arrivalTime", ""),
                leaveByTime = o.optString("leaveByTime", ""),
                walkMeters = o.optInt("walkMeters", 0),
                walkMinutes = o.optInt("walkMinutes", 0),
                durationMinutes = o.optInt("durationMinutes", 0),
                transfers = o.optInt("transfers", 0),
                lines = List(lArr.length()) { i -> lArr.optString(i, "") }.filter { it.isNotBlank() }
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getTripPassThroughStops(
        tripId: Long,
        country: String = countryCode
    ): List<PassThroughStopAnchor> = withContext(Dispatchers.IO) {
        try {
            val arr = JSONArray(httpGet("/api/trips/$tripId/passthrough-stops?country=${encode(country)}"))
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                PassThroughStopAnchor(
                    afterStopIndex = o.optLong("afterStopIndex", -1L),
                    afterScheduledIdx = o.optInt("afterScheduledIdx", -1),
                    name = o.optString("name", ""),
                    latitude = o.optDouble("latitude", 0.0),
                    longitude = o.optDouble("longitude", 0.0),
                    fractionT = o.optDouble("fractionT", 0.5),
                    virtualSecondsFromMidnight = o.optInt("virtualSecondsFromMidnight", 0)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
