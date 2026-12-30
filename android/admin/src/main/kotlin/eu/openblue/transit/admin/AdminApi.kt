package eu.openblue.transit.admin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class AuthConfig(val googleConfigured: Boolean, val googleClientId: String)
data class AuthSession(val token: String, val email: String, val name: String)

data class AdminOverview(
    val email: String,
    val dau: Int,
    val wau: Int,
    val mau: Int,
    val req1h: Long,
    val req24h: Long,
    val req7d: Long,
    val errorRatePct: Double,
    val avgLatencyMs: Double,
    val memoryMb: Double,
    val uptimeSec: Long,
    val baseDate: String,
    val stops: Int,
    val trips: Int,
    val activeRt: Int,
    val disruptions: Int,
    val feeds: List<Pair<String, Int>>,
    val versions: List<Pair<String, Int>>,
    val countries: List<Pair<String, Int>>,
    val categories: List<Pair<String, Long>>,
    val shapesTotal: Int,
    val shapesRoadMatched: Int,
    val shapesRail: Int
)

data class AdminToilet(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val fee: String?,
    val charge: String?,
    val openingHours: String?,
    val note: String?,
    val confirms: Int,
    val goneVotes: Int
)

data class AdminReport(
    val id: String,
    val country: String,
    val tripId: Int,
    val date: String,
    val category: String,
    val note: String,
    val createdAtUtc: String
)

data class AdminDelay(
    val country: String,
    val date: String,
    val tripId: Long,
    val lineLabel: String,
    val stopName: String,
    val delaySeconds: Int,
    val updatedAtUtc: String
)

data class AdminShape(
    val key: String,
    val mode: String,
    val mapMatched: Boolean,
    val samples: Int,
    val pointCount: Int
)

class AdminApi(private val baseUrl: String = "https://transit.open-blue.eu") {
    @Volatile var bearerToken: String? = null

    private fun encode(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun request(method: String, path: String, body: JSONObject? = null): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            val conn = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10_000
                readTimeout = 15_000
                bearerToken?.let { setRequestProperty("Authorization", "Bearer $it") }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            try {
                if (body != null) {
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                code to text
            } finally {
                conn.disconnect()
            }
        }

    suspend fun getAuthConfig(): AuthConfig {
        val (code, text) = request("GET", "/api/admin/auth-config")
        if (code !in 200..299) return AuthConfig(false, "")
        val o = JSONObject(text)
        return AuthConfig(
            googleConfigured = o.optBoolean("googleConfigured", false),
            googleClientId = o.optString("googleClientId", "")
        )
    }

    suspend fun loginWithGoogleIdToken(idToken: String): Result<AuthSession> {
        val (code, text) = request("POST", "/api/admin/auth/google", JSONObject().put("idToken", idToken))
        val o = runCatching { JSONObject(text) }.getOrNull()
        if (code in 200..299 && o != null && o.optBoolean("ok", false)) {
            val session = AuthSession(
                token = o.getString("token"),
                email = o.getString("email"),
                name = o.optString("name", o.getString("email"))
            )
            bearerToken = session.token
            return Result.success(session)
        }
        val err = o?.optString("error")?.ifBlank { null } ?: "Přihlášení zamítnuto ($code)"
        return Result.failure(IllegalStateException(err))
    }

    suspend fun checkMe(): String? {
        val (code, text) = request("GET", "/api/admin/me")
        if (code !in 200..299) return null
        return runCatching { JSONObject(text).optString("email", "").ifBlank { null } }.getOrNull()
    }

    suspend fun getOverview(): AdminOverview {
        val (code, text) = request("GET", "/api/admin/overview")
        if (code == 401) throw SecurityException("Session expired")
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        val o = JSONObject(text)
        val admin = o.getJSONObject("admin")
        val metrics = o.getJSONObject("metrics")
        val users = metrics.getJSONObject("users")
        val traffic = metrics.getJSONObject("traffic")
        val server = o.getJSONObject("server")
        val feedsObj = server.getJSONObject("feeds")
        val comm = o.getJSONObject("community")

        val feeds = listOf(
            "ČD/CZPTT" to feedsObj.optInt("czptt"),
            "PID" to feedsObj.optInt("pid"),
            "JDF" to feedsObj.optInt("jdf"),
            "IDZK" to feedsObj.optInt("idzk"),
            "IDS JMK" to feedsObj.optInt("idsJmk"),
            "DÚK" to feedsObj.optInt("duk"),
            "NL" to feedsObj.optInt("nl"),
            "SK" to feedsObj.optInt("sk"),
            "CH" to feedsObj.optInt("ch"),
            "IE" to feedsObj.optInt("ie")
        )
        val versions = users.optJSONArray("versions")?.let { arr ->
            List(arr.length()) { i -> arr.getJSONObject(i).let { it.optString("version") to it.optInt("count") } }
        } ?: emptyList()
        val countries = users.optJSONArray("countries")?.let { arr ->
            List(arr.length()) { i -> arr.getJSONObject(i).let { it.optString("country").uppercase() to it.optInt("count") } }
        } ?: emptyList()
        val categories = traffic.optJSONArray("categoriesToday")?.let { arr ->
            List(arr.length()) { i -> arr.getJSONObject(i).let { it.optString("category") to it.optLong("count") } }
        } ?: emptyList()

        return AdminOverview(
            email = admin.optString("email"),
            dau = users.optInt("dau"),
            wau = users.optInt("wau"),
            mau = users.optInt("mau"),
            req1h = traffic.optLong("requests1h"),
            req24h = traffic.optLong("requests24h"),
            req7d = traffic.optLong("requests7d"),
            errorRatePct = traffic.optDouble("errorRatePct"),
            avgLatencyMs = traffic.optDouble("avgLatencyMs"),
            memoryMb = server.optDouble("memoryMb"),
            uptimeSec = server.optLong("uptimeSeconds"),
            baseDate = server.optString("baseDate"),
            stops = server.optInt("stops"),
            trips = server.optInt("trips"),
            activeRt = feedsObj.optInt("activeTotal"),
            disruptions = feedsObj.optInt("disruptions"),
            feeds = feeds,
            versions = versions,
            countries = countries,
            categories = categories,
            shapesTotal = comm.optInt("shapesTotal"),
            shapesRoadMatched = comm.optInt("shapesRoadMatched"),
            shapesRail = comm.optInt("shapesRail")
        )
    }

    suspend fun reloadFeeds(): Boolean = request("POST", "/api/admin/feeds/reload").first in 200..299

    suspend fun getToilets(): List<AdminToilet> {
        val (code, text) = request("GET", "/api/admin/community/toilets")
        if (code !in 200..299) return emptyList()
        val arr = JSONArray(text)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            AdminToilet(
                id = o.optString("id"),
                name = o.optString("name"),
                lat = o.optDouble("lat"),
                lon = o.optDouble("lon"),
                fee = o.optString("fee").ifBlank { null },
                charge = o.optString("charge").ifBlank { null },
                openingHours = o.optString("openingHours").ifBlank { null },
                note = o.optString("note").ifBlank { null },
                confirms = o.optInt("confirms"),
                goneVotes = o.optInt("goneVotes")
            )
        }
    }

    suspend fun addToilet(name: String, lat: Double, lon: Double, fee: String?, note: String?): Boolean {
        val body = JSONObject().apply {
            put("name", name)
            put("lat", lat)
            put("lon", lon)
            if (!fee.isNullOrBlank()) put("fee", fee)
            if (!note.isNullOrBlank()) put("note", note)
        }
        return request("POST", "/api/admin/community/toilets", body).first in 200..299
    }

    suspend fun deleteToilet(id: String): Boolean =
        request("DELETE", "/api/admin/community/toilets/${encode(id)}").first in 200..299

    suspend fun getReports(): List<AdminReport> {
        val (code, text) = request("GET", "/api/admin/community/reports")
        if (code !in 200..299) return emptyList()
        val arr = JSONArray(text)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            AdminReport(
                id = o.optString("id"),
                country = o.optString("country"),
                tripId = o.optInt("tripId"),
                date = o.optString("date"),
                category = o.optString("category"),
                note = o.optString("note"),
                createdAtUtc = o.optString("createdAtUtc")
            )
        }
    }

    suspend fun deleteReport(id: String): Boolean =
        request("DELETE", "/api/admin/community/reports/${encode(id)}").first in 200..299

    suspend fun getDelays(): List<AdminDelay> {
        val (code, text) = request("GET", "/api/admin/live-delays")
        if (code !in 200..299) return emptyList()
        val arr = JSONArray(text)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            AdminDelay(
                country = o.optString("country", "cz"),
                date = o.optString("date"),
                tripId = o.optLong("tripId"),
                lineLabel = o.optString("lineLabel"),
                stopName = o.optString("stopName"),
                delaySeconds = o.optInt("delaySeconds"),
                updatedAtUtc = o.optString("updatedAtUtc")
            )
        }
    }

    suspend fun deleteDelay(country: String, date: String, tripId: Long): Boolean =
        request("DELETE", "/api/admin/live-delays?country=${encode(country)}&date=${encode(date)}&tripId=$tripId").first in 200..299

    suspend fun getShapes(): List<AdminShape> {
        val (code, text) = request("GET", "/api/admin/community/shapes")
        if (code !in 200..299) return emptyList()
        val arr = JSONArray(text)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            AdminShape(
                key = o.optString("key"),
                mode = o.optString("mode"),
                mapMatched = o.optBoolean("mapMatched"),
                samples = o.optInt("samples"),
                pointCount = o.optInt("pointCount")
            )
        }
    }

    suspend fun deleteShape(key: String): Boolean =
        request("DELETE", "/api/admin/community/shapes?key=${encode(key)}").first in 200..299
}

