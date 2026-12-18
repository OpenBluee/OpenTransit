package eu.openblue.transit.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class OfflineLocalInfo(
    val isDownloaded: Boolean,
    val baseDate: String = "",
    val sizeBytes: Long = 0L,
    val stopCount: Int = 0,
    val connectionCount: Int = 0
)

/**
 * Memory-mapped offline Czechia transit engine (reads timetable.bin + timetable.meta.bin directly on-device).
 * Uses FileChannel.map(READ_ONLY) so the 120 MB timetable consumes almost zero Java heap.
 */
object OfflineTimetableEngine {
    private const val BASE_URL = "https://opentransit.tadeasnosek.cz"
    private const val CITY_INDEX_OFFSET = 10_000_000L
    private const val HEADER_SIZE = 32
    private const val STOP_SIZE = 18
    private const val TRANSFER_SIZE = 6
    private const val MASK_SIZE = 8
    private const val CONN_SIZE = 16

    private val loadMutex = Mutex()
    @Volatile
    private var loaded: LoadedTimetable? = null

    private fun offlineDir(context: Context): File = File(context.filesDir, "offline").apply { mkdirs() }
    private fun binFile(context: Context): File = File(offlineDir(context), "timetable.bin")
    private fun metaFile(context: Context): File = File(offlineDir(context), "timetable.meta.bin")

    fun isDownloaded(context: Context): Boolean {
        val b = binFile(context)
        val m = metaFile(context)
        return b.exists() && b.length() > HEADER_SIZE && m.exists() && m.length() > 16
    }

    fun getLocalInfo(context: Context): OfflineLocalInfo {
        if (!isDownloaded(context)) return OfflineLocalInfo(false)
        val b = binFile(context)
        val m = metaFile(context)
        val totalBytes = b.length() + m.length()
        return runCatching {
            RandomAccessFile(b, "r").use { raf ->
                val hdr = ByteArray(HEADER_SIZE)
                raf.readFully(hdr)
                val bb = java.nio.ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
                val magic = bb.int
                if (magic != 0x4E415254) return OfflineLocalInfo(false)
                bb.int // version
                val baseDateTicks = bb.long
                val stopCount = bb.int
                bb.int // transferCount
                bb.int // tripCount
                val connCount = bb.int
                OfflineLocalInfo(
                    isDownloaded = true,
                    baseDate = formatTicksDate(baseDateTicks),
                    sizeBytes = totalBytes,
                    stopCount = stopCount,
                    connectionCount = connCount
                )
            }
        }.getOrDefault(OfflineLocalInfo(false))
    }

    suspend fun downloadOfflineData(
        context: Context,
        onProgress: (percent: Int, label: String) -> Unit
    ): OfflineLocalInfo = withContext(Dispatchers.IO) {
        unload()
        val dir = offlineDir(context)
        val binTmp = File(dir, "timetable.bin.part")
        val metaTmp = File(dir, "timetable.meta.bin.part")

        onProgress(0, "Stahuji jízdní řády (1/2)…")
        downloadAndGunzip("$BASE_URL/api/offline/timetable.bin.gz", binTmp) { p ->
            onProgress((p * 0.78f).toInt(), "Stahuji jízdní řády… $p %")
        }

        onProgress(78, "Stahuji seznam zastávek a spojů (2/2)…")
        downloadAndGunzip("$BASE_URL/api/offline/timetable.meta.bin.gz", metaTmp) { p ->
            onProgress(78 + (p * 0.20f).toInt(), "Stahuji zastávky… $p %")
        }

        val bDest = binFile(context)
        val mDest = metaFile(context)
        if (bDest.exists()) bDest.delete()
        if (mDest.exists()) mDest.delete()
        if (!binTmp.renameTo(bDest)) { binTmp.copyTo(bDest, overwrite = true); binTmp.delete() }
        if (!metaTmp.renameTo(mDest)) { metaTmp.copyTo(mDest, overwrite = true); metaTmp.delete() }

        onProgress(99, "Indexuji offline data…")
        ensureLoaded(context)
        onProgress(100, "Offline data připravena")
        getLocalInfo(context)
    }

    fun deleteOfflineData(context: Context) {
        unload()
        binFile(context).delete()
        metaFile(context).delete()
    }

    fun unload() {
        loaded?.close()
        loaded = null
    }

    private fun downloadAndGunzip(urlStr: String, outFile: File, onProgress: (Int) -> Unit) {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 45_000
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val totalCompressed = conn.contentLengthLong
            var readCompressed = 0L
            var lastPct = -1

            val countingStream = object : java.io.FilterInputStream(conn.inputStream) {
                override fun read(): Int {
                    val r = super.read()
                    if (r >= 0) readCompressed++
                    return r
                }
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val r = super.read(b, off, len)
                    if (r > 0) {
                        readCompressed += r
                        if (totalCompressed > 0) {
                            val pct = ((readCompressed * 100L) / totalCompressed).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                    return r
                }
            }

            GZIPInputStream(countingStream, 32 * 1024).use { gz ->
                FileOutputStream(outFile).use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = gz.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                    out.flush()
                }
            }
            onProgress(100)
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun ensureLoaded(context: Context): LoadedTimetable? {
        loaded?.let { return it }
        if (!isDownloaded(context)) return null
        return loadMutex.withLock {
            loaded?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                val lt = LoadedTimetable.open(binFile(context), metaFile(context))
                loaded = lt
                lt
            }
        }
    }

    suspend fun searchStops(context: Context, query: String, limit: Int = 8): List<StopItem> {
        val lt = ensureLoaded(context) ?: return emptyList()
        return withContext(Dispatchers.Default) { lt.searchStops(query, limit) }
    }

    suspend fun getNearbyStops(context: Context, lat: Double, lon: Double, limit: Int = 8): List<NearbyStopItem> {
        val lt = ensureLoaded(context) ?: return emptyList()
        return withContext(Dispatchers.Default) { lt.getNearbyStops(lat, lon, limit) }
    }

    suspend fun searchRoutes(
        context: Context,
        fromIndex: Long,
        toIndex: Long,
        departureIso: String,
        mode: String,
        count: Int,
        maxWalk: Int,
        minTransfer: Int,
        wheelchair: Boolean,
        vias: List<StopItem>
    ): RoutesResponse? {
        val lt = ensureLoaded(context) ?: return null
        return withContext(Dispatchers.Default) {
            lt.searchRoutes(fromIndex, toIndex, departureIso, mode, count, maxWalk, minTransfer, wheelchair, vias)
        }
    }

    suspend fun getTripStops(context: Context, tripId: Long): List<TripStopItem> {
        val lt = ensureLoaded(context) ?: return emptyList()
        return withContext(Dispatchers.Default) { lt.getTripStops(tripId.toInt()) }
    }

    suspend fun getStopDepartures(context: Context, stopIndex: Long, timeIso: String?, limit: Int = 18): DepartureBoardResponse? {
        val lt = ensureLoaded(context) ?: return null
        return withContext(Dispatchers.Default) { lt.getStopDepartures(stopIndex, timeIso, limit) }
    }

    suspend fun matchTrip(
        context: Context,
        currentLat: Double,
        currentLon: Double,
        boardingLat: Double?,
        boardingLon: Double?,
        bearingDeg: Double?
    ): List<TripMatchCandidate> {
        val lt = ensureLoaded(context) ?: return emptyList()
        return withContext(Dispatchers.Default) {
            lt.matchTrip(currentLat, currentLon, boardingLat, boardingLon, bearingDeg)
        }
    }

    private fun formatTicksDate(dotnetTicks: Long): String {
        val unixMs = (dotnetTicks - 621355968000000000L) / 10_000L
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        return fmt.format(Date(unixMs))
    }

    // -------------------------------------------------------------------------
    // Memory-mapped timetable & CSA engine
    // -------------------------------------------------------------------------
    private class LoadedTimetable private constructor(
        private val binRaf: RandomAccessFile,
        private val metaRaf: RandomAccessFile,
        private val binBuf: java.nio.ByteBuffer,
        private val metaBuf: java.nio.ByteBuffer,
        val baseDateMs: Long,
        val stopCount: Int,
        val transferCount: Int,
        val tripCount: Int,
        val connectionCount: Int,
        private val stopsOff: Int,
        private val transfersOff: Int,
        private val masksOff: Int,
        private val connsOff: Int,
        private val stopNames: Array<String>,
        private val stopFolded: Array<String>,
        private val stopLats: FloatArray,
        private val stopLons: FloatArray,
        private val stopZones: Array<String>,
        private val stopPlatforms: Array<String>,
        private val stopIsStation: BooleanArray,
        private val stopParentGtfs: Array<String>,
        private val stopGtfsIds: Array<String>,
        private val tripMetaOffsets: IntArray,
        private val metaVersion: Int,
        private val cities: List<OfflineCity>,
        private val cityByVirtualIdx: Map<Long, OfflineCity>
    ) {
        data class OfflineCity(
            val virtualIndex: Long,
            val name: String,
            val folded: String,
            val acronym: String,
            val stopIndices: IntArray,
            val lat: Double,
            val lon: Double,
            val zoneId: String
        )

        data class RawLeg(
            val depStop: Int,
            val arrStop: Int,
            val depTime: Int,
            val arrTime: Int,
            val tripId: Int,
            val isTransfer: Boolean
        )

        fun close() {
            runCatching { binRaf.close() }
            runCatching { metaRaf.close() }
        }

        // Fast little-endian accessors on binBuf
        private fun stopTransferOff(s: Int): Int = binBuf.getInt(stopsOff + s * STOP_SIZE + 12)
        private fun stopTransferCnt(s: Int): Int = binBuf.getShort(stopsOff + s * STOP_SIZE + 16).toInt() and 0xFFFF
        private fun transferTarget(t: Int): Int = binBuf.getInt(transfersOff + t * TRANSFER_SIZE)
        private fun transferDur(t: Int): Int = binBuf.getShort(transfersOff + t * TRANSFER_SIZE + 4).toInt() and 0xFFFF
        private fun tripMask(tid: Int): Long = binBuf.getLong(masksOff + tid * MASK_SIZE)

        private fun connDepStop(i: Int): Int = binBuf.getInt(connsOff + i * CONN_SIZE)
        private fun connArrStop(i: Int): Int = binBuf.getInt(connsOff + i * CONN_SIZE + 4)
        private fun connDepTime(i: Int): Int = binBuf.getShort(connsOff + i * CONN_SIZE + 8).toInt() and 0xFFFF
        private fun connArrTime(i: Int): Int = binBuf.getShort(connsOff + i * CONN_SIZE + 10).toInt() and 0xFFFF
        private fun connTripId(i: Int): Int = binBuf.getInt(connsOff + i * CONN_SIZE + 12)

        private fun readTripMeta(tripId: Int): TripInfo {
            if (tripId < 0 || tripId >= tripMetaOffsets.size) {
                return TripInfo(tripId.toLong(), "", "", 3, "", false, "", "")
            }
            val dup = metaBuf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            dup.position(tripMetaOffsets[tripId])
            dup.int // index
            readDotNetString(dup) // gtfsTripId
            val routeId = readDotNetString(dup)
            val headsign = readDotNetString(dup)
            val shortName = readDotNetString(dup)
            val routeShortName = readDotNetString(dup)
            val routeType = dup.int
            val agencyName = readDotNetString(dup)
            val wheelchair = dup.get().toInt() != 0
            val attributes = if (metaVersion >= 6) {
                dup.short.toInt() and 0xFFFF
            } else if (wheelchair) {
                1
            } else {
                0
            }
            return TripInfo(
                tripId = tripId.toLong(),
                shortName = shortName,
                routeShortName = routeShortName,
                routeType = routeType,
                agencyName = agencyName,
                wheelchairAccessible = wheelchair,
                headsign = headsign,
                routeId = routeId,
                attributes = attributes
            )
        }

        private fun isTripWheelchair(tripId: Int): Boolean {
            if (tripId < 0 || tripId >= tripMetaOffsets.size) return false
            return readTripMeta(tripId).wheelchairAccessible
        }

        private fun stopItemOf(idx: Int): StopItem {
            if (idx < 0 || idx >= stopCount) return StopItem(idx.toLong(), "")
            return StopItem(
                index = idx.toLong(),
                name = stopNames[idx],
                latitude = stopLats[idx].toDouble(),
                longitude = stopLons[idx].toDouble(),
                zoneId = stopZones[idx],
                platformCode = stopPlatforms[idx]
            )
        }

        private fun resolveStopIds(id: Long): IntArray {
            val city = cityByVirtualIdx[id]
            if (city != null) return city.stopIndices
            val idx = id.toInt()
            return if (idx in 0 until stopCount) intArrayOf(idx) else IntArray(0)
        }

        private fun displayName(id: Long): String {
            cityByVirtualIdx[id]?.let { return it.name }
            val idx = id.toInt()
            return if (idx in 0 until stopCount) stopNames[idx] else ""
        }

        fun searchStops(query: String, limit: Int): List<StopItem> {
            val fq = fold(query.trim())
            if (fq.isEmpty()) return emptyList()
            val qTokens = fq.split(' ', ',', '.', '-').filter { it.isNotEmpty() }

            val scored = ArrayList<Pair<Double, StopItem>>(limit * 3)
            for (c in cities) {
                val sc = when {
                    c.folded == fq -> 1000.0
                    qTokens.size == 1 && c.acronym.length >= 2 && c.acronym == fq -> 960.0
                    c.folded.startsWith(fq) -> 880.0
                    c.folded.contains(fq) -> 640.0
                    else -> 0.0
                }
                if (sc > 0) {
                    scored += (sc + min(12.0, kotlin.math.log10(c.stopIndices.size + 1.0) * 5.0)) to StopItem(
                        index = c.virtualIndex,
                        name = c.name,
                        latitude = c.lat,
                        longitude = c.lon,
                        zoneId = c.zoneId,
                        stopType = "city",
                        stopCount = c.stopIndices.size
                    )
                }
            }

            for (i in 0 until stopCount) {
                if (!stopIsStation[i]) continue
                val f = stopFolded[i]
                val sc = when {
                    f == fq -> 950.0
                    f.startsWith(fq) -> 820.0
                    qTokens.size >= 2 && qTokens.all { f.contains(it) } -> 760.0
                    f.contains(fq) -> 580.0
                    else -> 0.0
                }
                if (sc > 0) {
                    val sType = if (stopNames[i].contains("nádraží", true) || stopNames[i].contains("hl.n.", true)) "train" else "bus"
                    scored += sc to stopItemOf(i).copy(stopType = sType)
                }
            }

            return scored.sortedByDescending { it.first }.take(limit).map { it.second }
        }

        fun getNearbyStops(lat: Double, lon: Double, limit: Int): List<NearbyStopItem> {
            val bestByName = HashMap<String, Pair<Int, Double>>()
            for (i in 0 until stopCount) {
                if (!stopIsStation[i]) continue
                val la = stopLats[i].toDouble()
                val lo = stopLons[i].toDouble()
                if (la == 0.0 && lo == 0.0) continue
                if (kotlin.math.abs(la - lat) > 0.3 || kotlin.math.abs(lo - lon) > 0.45) continue
                val d = haversineM(lat, lon, la, lo)
                val name = stopNames[i]
                val prev = bestByName[name]
                if (prev == null || d < prev.second) {
                    bestByName[name] = i to d
                }
            }
            return bestByName.values
                .sortedBy { it.second }
                .take(limit)
                .map { (idx, d) ->
                    NearbyStopItem(
                        index = idx.toLong(),
                        name = stopNames[idx],
                        latitude = stopLats[idx].toDouble(),
                        longitude = stopLons[idx].toDouble(),
                        zoneId = stopZones[idx],
                        distanceMeters = d.toInt()
                    )
                }
        }

        fun getTripStops(tripId: Int): List<TripStopItem> {
            if (tripId < 0 || tripId >= tripCount) return emptyList()
            val conns = ArrayList<Int>()
            for (i in 0 until connectionCount) {
                if (connTripId(i) == tripId) conns += i
            }
            if (conns.isEmpty()) return emptyList()
            conns.sortBy { connDepTime(it) }
            val out = ArrayList<TripStopItem>(conns.size + 1)
            val firstStop = connDepStop(conns[0])
            out += TripStopItem(
                index = firstStop.toLong(),
                name = stopNames[firstStop],
                time = formatMin(connDepTime(conns[0])),
                latitude = stopLats[firstStop].toDouble(),
                longitude = stopLons[firstStop].toDouble(),
                zoneId = stopZones[firstStop],
                platformCode = stopPlatforms[firstStop]
            )
            for (ci in conns) {
                val arrStop = connArrStop(ci)
                out += TripStopItem(
                    index = arrStop.toLong(),
                    name = stopNames[arrStop],
                    time = formatMin(connArrTime(ci)),
                    latitude = stopLats[arrStop].toDouble(),
                    longitude = stopLons[arrStop].toDouble(),
                    zoneId = stopZones[arrStop],
                    platformCode = stopPlatforms[arrStop]
                )
            }
            return out
        }

        fun getStopDepartures(stopIndex: Long, timeIso: String?, limit: Int): DepartureBoardResponse {
            val targetName = displayName(stopIndex)
            val matching = HashSet<Int>()
            val resolved = resolveStopIds(stopIndex)
            for (s in resolved) matching += s
            if (stopIndex < CITY_INDEX_OFFSET && stopIndex.toInt() in 0 until stopCount) {
                val tIdx = stopIndex.toInt()
                val tName = stopNames[tIdx]
                val tGtfs = stopGtfsIds[tIdx]
                for (i in 0 until stopCount) {
                    if (stopNames[i].equals(tName, ignoreCase = true) ||
                        (tGtfs.isNotEmpty() && stopParentGtfs[i].equals(tGtfs, ignoreCase = true))
                    ) {
                        matching += i
                    }
                }
            }

            val queryCal = parseIsoToCal(timeIso)
            val dayOffset = daysBetweenUtc(baseDateMs, queryCal)
            val queryMin = queryCal.get(Calendar.HOUR_OF_DAY) * 60 + queryCal.get(Calendar.MINUTE)
            val depList = ArrayList<DepartureBoardItem>(limit)
            val seen = HashSet<Long>()

            if (dayOffset in 0 until 64) {
                for (pass in 0..1) {
                    val curDay = dayOffset + pass
                    if (curDay >= 64 || depList.size >= limit) break
                    val dayBit = 1L shl curDay
                    val minOff = pass * 1440
                    val startIdx = if (pass == 0) findFirstConn(queryMin) else 0
                    if (startIdx < 0) continue

                    val dayCal = (queryCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, pass) }
                    val dayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(dayCal.time)

                    val rawDeps = ArrayList<Triple<Int, String, Int>>(limit)
                    val targetTids = HashSet<Int>()

                    for (i in startIdx until connectionCount) {
                        if (depList.size + rawDeps.size >= limit) break
                        val depS = connDepStop(i)
                        if (depS !in matching) continue
                        val tid = connTripId(i)
                        if (tid < 0 || tid >= tripCount || (tripMask(tid) and dayBit) == 0L) continue
                        val key = (tid.toLong() shl 2) or pass.toLong()
                        if (!seen.add(key)) continue
                        val depM = connDepTime(i)
                        val inMin = ((depM + minOff) - queryMin).coerceAtLeast(0)
                        rawDeps.add(Triple(i, dayStr, inMin))
                        targetTids.add(tid)
                    }

                    // Single pass to resolve exact first & last stop of each departure trip
                    val bounds = HashMap<Int, IntArray>(targetTids.size)
                    if (targetTids.isNotEmpty()) {
                        for (c in 0 until connectionCount) {
                            val tid = connTripId(c)
                            if (tid !in targetTids) continue
                            val ds = connDepStop(c); val dm = connDepTime(c)
                            val as_ = connArrStop(c); val am = connArrTime(c)
                            val b = bounds[tid]
                            if (b == null) {
                                bounds[tid] = intArrayOf(ds, dm, as_, am)
                            } else {
                                if (dm < b[1]) { b[0] = ds; b[1] = dm }
                                if (am >= b[3]) { b[2] = as_; b[3] = am }
                            }
                        }
                    }

                    for ((cIdx, dStr, inMin) in rawDeps) {
                        val depS = connDepStop(cIdx)
                        val depM = connDepTime(cIdx)
                        val tid = connTripId(cIdx)
                        val tr = readTripMeta(tid)
                        val line = tr.routeShortName.ifBlank { tr.shortName }
                        val b = bounds[tid]
                        val fs = depS
                        val fd = depM
                        val ls = b?.get(2) ?: connArrStop(cIdx)
                        val la = b?.get(3) ?: connArrTime(cIdx)
                        depList += DepartureBoardItem(
                            tripId = tid.toLong(),
                            date = dStr,
                            line = line,
                            routeShortName = tr.routeShortName,
                            shortName = tr.shortName,
                            routeType = tr.routeType,
                            headsign = tr.headsign,
                            agencyName = tr.agencyName,
                            platformCode = stopPlatforms[depS],
                            departureStopIndex = depS.toLong(),
                            departureTime = formatMin(depM),
                            inMinutes = inMin,
                            wheelchairAccessible = tr.wheelchairAccessible,
                            attributes = tr.attributes,
                            firstDepartureTime = formatMin(fd),
                            lastArrivalTime = formatMin(la),
                            durationMinutes = (la - fd).coerceAtLeast(0),
                            firstStop = stopItemOf(fs),
                            lastStop = stopItemOf(ls)
                        )
                    }
                }
            }

            return DepartureBoardResponse(
                stopIndex = stopIndex,
                stopName = targetName,
                zoneId = if (stopIndex < stopCount) stopZones[stopIndex.toInt()] else "",
                queryTime = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).format(queryCal.time),
                departures = depList
            )
        }

        fun matchTrip(
            currentLat: Double,
            currentLon: Double,
            boardingLat: Double?,
            boardingLon: Double?,
            bearingDeg: Double?
        ): List<TripMatchCandidate> {
            val cal = Calendar.getInstance()
            val dayOffset = daysBetweenUtc(baseDateMs, cal)
            if (dayOffset !in 0 until 64) return emptyList()
            val dayBit = 1L shl dayOffset
            val queryMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val dayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)

            val bLat = boardingLat ?: currentLat
            val bLon = boardingLon ?: currentLon
            val moveDist = haversineM(bLat, bLon, currentLat, currentLon)

            val nearBoardStops = HashMap<Int, Double>()
            for (i in 0 until stopCount) {
                val la = stopLats[i].toDouble()
                val lo = stopLons[i].toDouble()
                if (la == 0.0 && lo == 0.0) continue
                if (kotlin.math.abs(la - bLat) > 0.003 || kotlin.math.abs(lo - bLon) > 0.005) continue
                val d = haversineM(bLat, bLon, la, lo)
                if (d <= 220.0) nearBoardStops[i] = d
            }
            if (nearBoardStops.isEmpty()) return emptyList()

            val minDep = (queryMin - 20).coerceAtLeast(0)
            val maxDep = queryMin + 6
            val startIdx = findFirstConn(minDep)
            if (startIdx < 0) return emptyList()

            val moveBearing = if (moveDist >= 30.0) bearingDegOf(bLat, bLon, currentLat, currentLon) else (bearingDeg ?: -1.0)

            data class MatchHit(val score: Int, val connIdx: Int, val tripId: Int)
            val bestByTrip = HashMap<Int, MatchHit>()

            for (i in startIdx until connectionCount) {
                val depM = connDepTime(i)
                if (depM > maxDep) break
                val depS = connDepStop(i)
                val boardDist = nearBoardStops[depS] ?: continue
                val tid = connTripId(i)
                if (tid < 0 || tid >= tripCount || (tripMask(tid) and dayBit) == 0L) continue

                val arrS = connArrStop(i)
                val nsLat = stopLats[arrS].toDouble()
                val nsLon = stopLons[arrS].toDouble()
                if (nsLat == 0.0 && nsLon == 0.0) continue

                val bsLat = stopLats[depS].toDouble()
                val bsLon = stopLons[depS].toDouble()
                val distBoardToNext = haversineM(bsLat, bsLon, nsLat, nsLon)
                val distCurToNext = haversineM(currentLat, currentLon, nsLat, nsLon)
                val distCurToBoard = haversineM(currentLat, currentLon, bsLat, bsLon)
                val progress = distBoardToNext - distCurToNext

                val segBearing = bearingDegOf(bsLat, bsLon, nsLat, nsLon)
                val cosAlign = if (moveBearing >= 0.0) cos(Math.toRadians(moveBearing - segBearing)) else 0.0

                val headingRight = (progress >= 45.0 && cosAlign >= 0.25) ||
                    (distCurToNext <= 160.0 && distCurToBoard >= 60.0) ||
                    (cosAlign >= 0.65 && progress >= 20.0)
                if (!headingRight) continue

                val deltaMin = queryMin - depM
                var score = 55.0
                score += cosAlign.coerceIn(0.0, 1.0) * 25.0
                score += (progress / maxOf(150.0, distBoardToNext)).coerceIn(0.0, 1.0) * 15.0
                score -= kotlin.math.abs(deltaMin - 1.5) * 2.2
                score -= (boardDist / 220.0) * 10.0

                val clamped = kotlin.math.round(score).toInt().coerceIn(0, 100)
                if (clamped < 35) continue

                val prev = bestByTrip[tid]
                if (prev == null || clamped > prev.score) {
                    bestByTrip[tid] = MatchHit(clamped, i, tid)
                }
            }

            if (bestByTrip.isEmpty()) return emptyList()
            val top = bestByTrip.values.sortedByDescending { it.score }.take(3)

            return top.mapNotNull { hit ->
                val allStops = getTripStops(hit.tripId)
                val boardStopIdx = connDepStop(hit.connIdx).toLong()
                val boardTimeStr = formatMin(connDepTime(hit.connIdx))
                val startPos = allStops.indexOfFirst { it.index == boardStopIdx && it.time == boardTimeStr }
                    .let { if (it >= 0) it else allStops.indexOfFirst { s -> s.index == boardStopIdx } }
                    .coerceAtLeast(0)
                val remStops = if (startPos < allStops.size) allStops.subList(startPos, allStops.size) else allStops
                if (remStops.size < 2) return@mapNotNull null

                val tr = readTripMeta(hit.tripId)
                val line = tr.routeShortName.ifBlank { tr.shortName }
                val nextStop = remStops[1]
                TripMatchCandidate(
                    tripId = hit.tripId.toLong(),
                    date = dayStr,
                    line = line,
                    routeType = tr.routeType,
                    headsign = tr.headsign,
                    agencyName = tr.agencyName,
                    boardingStopIndex = remStops[0].index,
                    boardingStopName = remStops[0].name,
                    boardingTime = remStops[0].time,
                    nextStopName = nextStop.name,
                    nextStopTime = nextStop.time,
                    confidence = hit.score,
                    liveDelaySeconds = null,
                    stops = remStops
                )
            }
        }

        private fun bearingDegOf(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val phi1 = Math.toRadians(lat1)
            val phi2 = Math.toRadians(lat2)
            val dLon = Math.toRadians(lon2 - lon1)
            val y = sin(dLon) * cos(phi2)
            val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
            return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
        }

        fun searchRoutes(
            fromIndex: Long,
            toIndex: Long,
            departureIso: String,
            mode: String,
            count: Int,
            maxWalk: Int,
            minTransfer: Int,
            wheelchair: Boolean,
            vias: List<StopItem>
        ): RoutesResponse {
            val t0 = System.nanoTime()
            val arriveBy = mode.equals("arrive", ignoreCase = true)
            val cal = parseIsoToCal(departureIso)
            val baseDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
            val maxResults = count.coerceIn(1, 5)
            val originIds = resolveStopIds(fromIndex)
            val targetIds = resolveStopIds(toIndex)

            val journeys = ArrayList<JourneyItem>(maxResults)
            var curDayOffset = daysBetweenUtc(baseDateMs, cal)
            var curMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

            for (k in 0 until maxResults) {
                val rawLegs = if (vias.isEmpty()) {
                    if (arriveBy) {
                        findLatestDeparture(originIds, targetIds, curDayOffset, curMinutes, maxWalk, minTransfer, wheelchair)
                    } else {
                        findEarliestArrival(originIds, targetIds, curDayOffset, curMinutes, maxWalk, minTransfer, wheelchair)
                    }
                } else {
                    routeWithVias(fromIndex, toIndex, vias, curDayOffset, curMinutes, arriveBy, maxWalk, minTransfer, wheelchair)
                }

                if (rawLegs == null || rawLegs.isEmpty()) break
                val trimmed = trimBoundaryWalks(rawLegs)
                val tripLegs = trimmed.filter { !it.isTransfer }
                if (tripLegs.isEmpty()) break

                val depMin = tripLegs.first().depTime
                val arrMin = tripLegs.last().arrTime

                val legItems = trimmed.map { l ->
                    LegItem(
                        isTransfer = l.isTransfer,
                        departureTime = formatMin(l.depTime),
                        arrivalTime = formatMin(l.arrTime),
                        durationMinutes = (l.arrTime - l.depTime).coerceAtLeast(0),
                        departureStop = stopItemOf(l.depStop),
                        arrivalStop = stopItemOf(l.arrStop),
                        trip = if (l.isTransfer) null else readTripMeta(l.tripId)
                    )
                }

                journeys += JourneyItem(
                    departureTime = formatMin(depMin),
                    arrivalTime = formatMin(arrMin),
                    durationMinutes = (arrMin - depMin).coerceAtLeast(0),
                    transfers = (tripLegs.size - 1).coerceAtLeast(0),
                    iredoFromZone = null,
                    iredoToZone = null,
                    iredoTariff = null,
                    iredoTickets = emptyList(),
                    iredoSplitStop = null,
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
                    legs = legItems
                )

                if (arriveBy) {
                    if (arrMin <= 0) break
                    curMinutes = arrMin - 1
                } else {
                    val nextMin = depMin + 1
                    curDayOffset += nextMin / 1440
                    curMinutes = nextMin % 1440
                }
            }

            val queryMs = (System.nanoTime() - t0) / 1_000_000.0
            return RoutesResponse(
                origin = StopItem(fromIndex, displayName(fromIndex)),
                target = StopItem(toIndex, displayName(toIndex)),
                queryMs = kotlin.math.round(queryMs * 100.0) / 100.0,
                baseDateStr = baseDateStr,
                journeys = journeys
            )
        }

        private fun routeWithVias(
            from: Long,
            to: Long,
            vias: List<StopItem>,
            dayOffset: Int,
            startMin: Int,
            arriveBy: Boolean,
            maxWalk: Int,
            minTransfer: Int,
            wheelchair: Boolean
        ): List<RawLeg>? {
            val wps = ArrayList<Long>(vias.size + 2).apply {
                add(from)
                vias.forEach { add(it.index) }
                add(to)
            }
            if (!arriveBy) {
                val combined = ArrayList<RawLeg>()
                var curDay = dayOffset
                var curMin = startMin
                for (i in 0 until wps.size - 1) {
                    val seg = findEarliestArrival(resolveStopIds(wps[i]), resolveStopIds(wps[i + 1]), curDay, curMin, maxWalk, minTransfer, wheelchair)
                        ?: return null
                    val trimmed = trimBoundaryWalks(seg)
                    if (trimmed.isEmpty()) continue
                    combined.addAll(trimmed)
                    val endM = trimmed.last().arrTime + minTransfer
                    curDay += endM / 1440
                    curMin = endM % 1440
                }
                return combined
            } else {
                val segs = ArrayList<List<RawLeg>>()
                var curMin = startMin
                for (i in wps.size - 2 downTo 0) {
                    val seg = findLatestDeparture(resolveStopIds(wps[i]), resolveStopIds(wps[i + 1]), dayOffset, curMin, maxWalk, minTransfer, wheelchair)
                        ?: return null
                    val trimmed = trimBoundaryWalks(seg)
                    if (trimmed.isEmpty()) continue
                    segs.add(trimmed)
                    curMin = (trimmed.first().depTime - minTransfer).coerceAtLeast(0)
                }
                segs.reverse()
                return segs.flatten()
            }
        }

        private fun findEarliestArrival(
            originIds: IntArray,
            targetIds: IntArray,
            dayOffset: Int,
            depMinutes: Int,
            maxWalk: Int,
            minTransfer: Int,
            wheelchair: Boolean
        ): List<RawLeg>? {
            if (originIds.isEmpty() || targetIds.isEmpty() || dayOffset !in 0 until 64) return null
            val originMask = BooleanArray(stopCount)
            val targetMask = BooleanArray(stopCount)
            for (o in originIds) if (o in 0 until stopCount) originMask[o] = true
            for (t in targetIds) if (t in 0 until stopCount) {
                if (originMask[t]) return emptyList()
                targetMask[t] = true
            }

            val INF = 65535
            val earliest = IntArray(stopCount) { INF }
            val btConn = IntArray(stopCount) { -1 }
            val btBoardConn = IntArray(stopCount) { -1 }
            val btBoardOff = IntArray(stopCount)
            val btDayOff = IntArray(stopCount)
            val btWalkFrom = IntArray(stopCount) { -1 }
            val btWalkDur = IntArray(stopCount)
            val btIsTransfer = BooleanArray(stopCount)

            val tripFirstConn = IntArray(tripCount) { -1 }
            val tripFirstOff = IntArray(tripCount)
            val tripBoardArr = IntArray(tripCount) { INF }

            var bestTargetArr = INF
            var bestTargetStop = -1

            fun relax(fromS: Int, arrT: Int, dayOff: Int) {
                val tOff = stopTransferOff(fromS)
                val tCnt = stopTransferCnt(fromS)
                for (k in 0 until tCnt) {
                    val ti = tOff + k
                    if (ti < 0 || ti >= transferCount) break
                    val tgt = transferTarget(ti)
                    val dur0 = transferDur(ti)
                    if (tgt < 0 || tgt >= stopCount || dur0 > maxWalk) continue
                    val dur = if (targetMask[tgt] && dur0 == 2) 0 else dur0
                    val wa = arrT + dur
                    if (wa < earliest[tgt]) {
                        earliest[tgt] = wa
                        btConn[tgt] = -1
                        btWalkFrom[tgt] = fromS
                        btWalkDur[tgt] = dur
                        btIsTransfer[tgt] = true
                        btDayOff[tgt] = dayOff
                        if (targetMask[tgt] && wa < bestTargetArr) {
                            bestTargetArr = wa
                            bestTargetStop = tgt
                        }
                    }
                }
            }

            for (o in originIds) if (o in 0 until stopCount) earliest[o] = depMinutes
            for (o in originIds) if (o in 0 until stopCount) relax(o, depMinutes, 0)

            for (pass in 0..1) {
                val curDay = dayOffset + pass
                if (curDay >= 64) break
                val dayBit = 1L shl curDay
                val minOff = pass * 1440
                val startIdx = if (pass == 0) findFirstConn(depMinutes) else 0
                if (startIdx < 0) continue

                if (pass > 0) {
                    tripFirstConn.fill(-1)
                    for (o in originIds) if (o in 0 until stopCount) relax(o, depMinutes, 0)
                }

                for (i in startIdx until connectionCount) {
                    val depT = connDepTime(i) + minOff
                    if (depT >= bestTargetArr) break
                    val tid = connTripId(i)
                    if (tid < 0 || tid >= tripCount || (tripMask(tid) and dayBit) == 0L) continue
                    if (wheelchair && !isTripWheelchair(tid)) continue

                    val depS = connDepStop(i)
                    val arrS = connArrStop(i)
                    val arrT = connArrTime(i) + minOff

                    val alreadyIn = tripFirstConn[tid] != -1
                    val isFromOrig = originMask[depS] ||
                        (btIsTransfer[depS] && btWalkFrom[depS] >= 0 && originMask[btWalkFrom[depS]] && btConn[btWalkFrom[depS]] == -1)
                    val reqTransfer = if (!alreadyIn && !isFromOrig) minTransfer else 0
                    val canReach = earliest[depS] + reqTransfer <= depT
                    if (alreadyIn || canReach) {
                        if (!alreadyIn) {
                            tripFirstConn[tid] = i
                            tripFirstOff[tid] = minOff
                            tripBoardArr[tid] = earliest[depS]
                        } else if (canReach && minOff == tripFirstOff[tid] && earliest[depS] < tripBoardArr[tid]) {
                            val viaSame = !btIsTransfer[depS] && btConn[depS] != -1 && connTripId(btConn[depS]) == tid
                            if (!viaSame) {
                                tripFirstConn[tid] = i
                                tripBoardArr[tid] = earliest[depS]
                            }
                        }

                        if (arrT < earliest[arrS]) {
                            earliest[arrS] = arrT
                            btConn[arrS] = i
                            btBoardConn[arrS] = tripFirstConn[tid]
                            btBoardOff[arrS] = tripFirstOff[tid]
                            btDayOff[arrS] = minOff
                            btWalkFrom[arrS] = depS
                            btWalkDur[arrS] = 0
                            btIsTransfer[arrS] = false
                            if (targetMask[arrS] && arrT < bestTargetArr) {
                                bestTargetArr = arrT
                                bestTargetStop = arrS
                            }
                            relax(arrS, arrT, minOff)
                        }
                    }
                }

                if (bestTargetArr < INF) break
            }

            if (bestTargetArr >= INF || bestTargetStop < 0) return null

            val legs = ArrayList<RawLeg>()
            var cur = bestTargetStop
            var guard = 2000
            val visited = HashSet<Int>()
            while (!originMask[cur] && guard-- > 0 && visited.add(cur)) {
                if (btIsTransfer[cur]) {
                    val at = earliest[cur]
                    val dt = (at - btWalkDur[cur]).coerceAtLeast(0)
                    legs += RawLeg(btWalkFrom[cur], cur, dt, at, -1, true)
                    cur = btWalkFrom[cur]
                } else {
                    val alightIdx = btConn[cur]
                    if (alightIdx < 0) break
                    var bIdx = if (btBoardConn[cur] >= 0) btBoardConn[cur] else alightIdx
                    var bOff = if (btBoardConn[cur] >= 0) btBoardOff[cur] else btDayOff[cur]
                    val aOff = btDayOff[cur]
                    if (connDepTime(bIdx) + bOff > connArrTime(alightIdx) + aOff) {
                        bIdx = alightIdx
                        bOff = aOff
                    }
                    legs += RawLeg(
                        depStop = connDepStop(bIdx),
                        arrStop = connArrStop(alightIdx),
                        depTime = connDepTime(bIdx) + bOff,
                        arrTime = connArrTime(alightIdx) + aOff,
                        tripId = connTripId(alightIdx),
                        isTransfer = false
                    )
                    cur = connDepStop(bIdx)
                }
            }
            legs.reverse()
            return mergeConsecutiveSameTrip(legs)
        }

        private fun findLatestDeparture(
            originIds: IntArray,
            targetIds: IntArray,
            dayOffset: Int,
            arrMinutes: Int,
            maxWalk: Int,
            minTransfer: Int,
            wheelchair: Boolean
        ): List<RawLeg>? {
            if (originIds.isEmpty() || targetIds.isEmpty() || dayOffset !in 0 until 64) return null
            val originMask = BooleanArray(stopCount)
            val targetMask = BooleanArray(stopCount)
            for (o in originIds) if (o in 0 until stopCount) originMask[o] = true
            for (t in targetIds) if (t in 0 until stopCount) {
                if (originMask[t]) return emptyList()
                targetMask[t] = true
            }

            val dayBit = 1L shl dayOffset
            val latestDep = IntArray(stopCount) { -1 }
            val nextConn = IntArray(stopCount) { -1 }
            val nextWalkTo = IntArray(stopCount) { -1 }
            val nextWalkDur = IntArray(stopCount)
            val nextIsTransfer = BooleanArray(stopCount)
            val tripLastConn = IntArray(tripCount) { -1 }

            var bestOrigDep = -1
            var bestOrigStop = -1

            for (t in targetIds) if (t in 0 until stopCount) latestDep[t] = arrMinutes
            for (t in targetIds) {
                if (t !in 0 until stopCount) continue
                val tOff = stopTransferOff(t)
                val tCnt = stopTransferCnt(t)
                for (k in 0 until tCnt) {
                    val ti = tOff + k
                    if (ti < 0 || ti >= transferCount) break
                    val nbr = transferTarget(ti)
                    val dur = transferDur(ti)
                    if (nbr < 0 || nbr >= stopCount || dur > maxWalk) continue
                    val wd = arrMinutes - dur
                    if (wd > latestDep[nbr]) {
                        latestDep[nbr] = wd
                        nextConn[nbr] = -1
                        nextWalkTo[nbr] = t
                        nextWalkDur[nbr] = dur
                        nextIsTransfer[nbr] = true
                        if (originMask[nbr] && wd > bestOrigDep) {
                            bestOrigDep = wd
                            bestOrigStop = nbr
                        }
                    }
                }
            }

            for (i in connectionCount - 1 downTo 0) {
                val depT = connDepTime(i)
                if (depT <= bestOrigDep) break
                val tid = connTripId(i)
                if (tid < 0 || tid >= tripCount || (tripMask(tid) and dayBit) == 0L) continue
                if (wheelchair && !isTripWheelchair(tid)) continue

                val depS = connDepStop(i)
                val arrS = connArrStop(i)
                val arrT = connArrTime(i)

                val alreadyIn = tripLastConn[tid] != -1
                val reqT = if (!alreadyIn && nextConn[arrS] != -1) minTransfer else 0
                if (alreadyIn || latestDep[arrS] >= arrT + reqT) {
                    if (!alreadyIn) tripLastConn[tid] = i
                    if (depT > latestDep[depS]) {
                        latestDep[depS] = depT
                        nextConn[depS] = i
                        nextWalkTo[depS] = arrS
                        nextWalkDur[depS] = 0
                        nextIsTransfer[depS] = false
                        if (originMask[depS] && depT > bestOrigDep) {
                            bestOrigDep = depT
                            bestOrigStop = depS
                        }
                        val tOff = stopTransferOff(depS)
                        val tCnt = stopTransferCnt(depS)
                        for (k in 0 until tCnt) {
                            val ti = tOff + k
                            if (ti < 0 || ti >= transferCount) break
                            val nbr = transferTarget(ti)
                            val dur = transferDur(ti)
                            if (nbr < 0 || nbr >= stopCount || dur > maxWalk) continue
                            val wd = depT - dur
                            if (wd > latestDep[nbr]) {
                                latestDep[nbr] = wd
                                nextConn[nbr] = -1
                                nextWalkTo[nbr] = depS
                                nextWalkDur[nbr] = dur
                                nextIsTransfer[nbr] = true
                                if (originMask[nbr] && wd > bestOrigDep) {
                                    bestOrigDep = wd
                                    bestOrigStop = nbr
                                }
                            }
                        }
                    }
                }
            }

            if (bestOrigDep < 0 || bestOrigStop < 0) return null

            val legs = ArrayList<RawLeg>()
            var cur = bestOrigStop
            var guard = 2000
            val visited = HashSet<Int>()
            while (!targetMask[cur] && guard-- > 0 && visited.add(cur)) {
                if (nextIsTransfer[cur]) {
                    val dt = latestDep[cur].coerceAtLeast(0)
                    val at = dt + nextWalkDur[cur]
                    legs += RawLeg(cur, nextWalkTo[cur], dt, at, -1, true)
                    cur = nextWalkTo[cur]
                } else {
                    val bIdx = nextConn[cur]
                    if (bIdx < 0) break
                    val tid = connTripId(bIdx)
                    val aIdx = if (tripLastConn[tid] >= 0) tripLastConn[tid] else bIdx
                    legs += RawLeg(
                        depStop = connDepStop(bIdx),
                        arrStop = connArrStop(aIdx),
                        depTime = connDepTime(bIdx),
                        arrTime = connArrTime(aIdx),
                        tripId = tid,
                        isTransfer = false
                    )
                    cur = connArrStop(aIdx)
                }
            }
            return mergeConsecutiveSameTrip(legs)
        }

        private fun mergeConsecutiveSameTrip(legs: List<RawLeg>): List<RawLeg> {
            if (legs.size <= 1) return legs
            val out = ArrayList<RawLeg>(legs.size)
            for (l in legs) {
                if (out.isNotEmpty() && !l.isTransfer) {
                    val prev = out.last()
                    if (!prev.isTransfer && prev.tripId == l.tripId && prev.arrStop == l.depStop) {
                        out[out.lastIndex] = prev.copy(arrStop = l.arrStop, arrTime = l.arrTime)
                        continue
                    }
                }
                out += l
            }
            return out
        }

        private fun trimBoundaryWalks(legs: List<RawLeg>): List<RawLeg> {
            var s = 0
            var e = legs.lastIndex
            if (s <= e && legs[s].isTransfer && stopNames[legs[s].depStop] == stopNames[legs[s].arrStop]) s++
            if (e >= s && legs[e].isTransfer && stopNames[legs[e].depStop] == stopNames[legs[e].arrStop]) e--
            return if (s > e) emptyList() else legs.subList(s, e + 1)
        }

        private fun findFirstConn(minDep: Int): Int {
            var lo = 0
            var hi = connectionCount - 1
            var ans = -1
            while (lo <= hi) {
                val mid = lo + ((hi - lo) ushr 1)
                if (connDepTime(mid) >= minDep) {
                    ans = mid
                    hi = mid - 1
                } else {
                    lo = mid + 1
                }
            }
            return ans
        }

        companion object {
            fun open(binFile: File, metaFile: File): LoadedTimetable {
                val binRaf = RandomAccessFile(binFile, "r")
                val metaRaf = RandomAccessFile(metaFile, "r")
                val binBuf = binRaf.channel.map(FileChannel.MapMode.READ_ONLY, 0, binFile.length()).order(ByteOrder.LITTLE_ENDIAN)
                val metaBuf = metaRaf.channel.map(FileChannel.MapMode.READ_ONLY, 0, metaFile.length()).order(ByteOrder.LITTLE_ENDIAN)

                val magic = binBuf.getInt(0)
                if (magic != 0x4E415254) throw IllegalStateException("Invalid timetable.bin magic")
                val baseDateTicks = binBuf.getLong(8)
                val baseDateMs = (baseDateTicks - 621355968000000000L) / 10_000L
                val stopCount = binBuf.getInt(16)
                val transferCount = binBuf.getInt(20)
                val tripCount = binBuf.getInt(24)
                val connCount = binBuf.getInt(28)

                val stopsOff = HEADER_SIZE
                val transfersOff = stopsOff + stopCount * STOP_SIZE
                val masksOff = transfersOff + transferCount * TRANSFER_SIZE
                val connsOff = masksOff + tripCount * MASK_SIZE

                // Parse metadata header + stops + build trip offset table (zero heap blowup!)
                val m = metaBuf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                val mMagic = m.int
                if (mMagic != 0x4154454D) throw IllegalStateException("Invalid timetable.meta.bin magic")
                val mVer = m.int
                val mStopCount = m.int
                val mTripCount = m.int

                val stopNames = Array(mStopCount) { "" }
                val stopFolded = Array(mStopCount) { "" }
                val stopLats = FloatArray(mStopCount)
                val stopLons = FloatArray(mStopCount)
                val stopZones = Array(mStopCount) { "" }
                val stopPlatforms = Array(mStopCount) { "" }
                val stopIsStation = BooleanArray(mStopCount)
                val stopParentGtfs = Array(mStopCount) { "" }
                val stopGtfsIds = Array(mStopCount) { "" }

                val cityGroups = HashMap<String, MutableList<Int>>()

                for (i in 0 until mStopCount) {
                    m.int // index
                    val lat = m.float
                    val lon = m.float
                    val isParent = m.get().toInt() != 0
                    val gtfsId = readDotNetString(m)
                    val name = readDotNetString(m)
                    val parentGtfs = readDotNetString(m)
                    val zoneId = if (mVer >= 2) readDotNetString(m) else ""
                    val platform = if (mVer >= 4) readDotNetString(m) else ""

                    stopLats[i] = lat
                    stopLons[i] = lon
                    stopNames[i] = name
                    stopFolded[i] = fold(name)
                    stopZones[i] = zoneId
                    stopPlatforms[i] = platform
                    stopParentGtfs[i] = parentGtfs
                    stopGtfsIds[i] = gtfsId
                    val isStation = isParent || parentGtfs.isEmpty()
                    stopIsStation[i] = isStation

                    if (isStation && name.isNotBlank()) {
                        val comma = name.indexOf(',')
                        val city = if (comma > 1) name.substring(0, comma).trim() else null
                        if (!city.isNullOrEmpty()) {
                            cityGroups.getOrPut(city) { ArrayList() }.add(i)
                        }
                    }
                }

                val tripOffsets = IntArray(mTripCount)
                for (i in 0 until mTripCount) {
                    tripOffsets[i] = m.position()
                    m.int // index
                    skipDotNetString(m) // gtfsTripId
                    skipDotNetString(m) // routeId
                    skipDotNetString(m) // headsign
                    skipDotNetString(m) // shortName
                    skipDotNetString(m) // routeShortName
                    m.int // routeType
                    skipDotNetString(m) // agencyName
                    if (mVer >= 5) m.get() // wheelchair
                    if (mVer >= 6) m.short // attributes
                }

                val cities = ArrayList<OfflineCity>()
                val cityByIdx = HashMap<Long, OfflineCity>()
                var cid = 0L
                for ((cname, members) in cityGroups) {
                    if (members.size < 2) continue
                    val vIdx = CITY_INDEX_OFFSET + cid++
                    val f = fold(cname)
                    val tokens = f.split(' ', '-', '.').filter { it.isNotEmpty() }
                    val acr = if (tokens.size >= 2) tokens.mapNotNull { it.firstOrNull()?.takeIf(Char::isLetter) }.joinToString("") else ""
                    val first = members.first()
                    val city = OfflineCity(
                        virtualIndex = vIdx,
                        name = cname,
                        folded = f,
                        acronym = acr,
                        stopIndices = members.toIntArray(),
                        lat = stopLats[first].toDouble(),
                        lon = stopLons[first].toDouble(),
                        zoneId = members.firstNotNullOfOrNull { stopZones[it].ifBlank { null } } ?: ""
                    )
                    cities += city
                    cityByIdx[vIdx] = city
                }

                return LoadedTimetable(
                    binRaf, metaRaf, binBuf, metaBuf,
                    baseDateMs, stopCount, transferCount, tripCount, connCount,
                    stopsOff, transfersOff, masksOff, connsOff,
                    stopNames, stopFolded, stopLats, stopLons, stopZones, stopPlatforms,
                    stopIsStation, stopParentGtfs, stopGtfsIds,
                    tripOffsets, mVer, cities, cityByIdx
                )
            }

            private fun read7BitInt(buf: java.nio.ByteBuffer): Int {
                var result = 0
                var shift = 0
                while (shift < 35) {
                    val b = buf.get().toInt() and 0xFF
                    result = result or ((b and 0x7F) shl shift)
                    if ((b and 0x80) == 0) return result
                    shift += 7
                }
                return result
            }

            private fun readDotNetString(buf: java.nio.ByteBuffer): String {
                val len = read7BitInt(buf)
                if (len <= 0) return ""
                val bytes = ByteArray(len)
                buf.get(bytes)
                return String(bytes, Charsets.UTF_8)
            }

            private fun skipDotNetString(buf: java.nio.ByteBuffer) {
                val len = read7BitInt(buf)
                if (len > 0) buf.position(buf.position() + len)
            }

            private fun fold(text: String): String {
                val n = Normalizer.normalize(text, Normalizer.Form.NFD)
                val sb = StringBuilder(n.length)
                for (ch in n) {
                    if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                        sb.append(ch.lowercaseChar())
                    }
                }
                return sb.toString()
            }

            private fun formatMin(totalMin: Int): String {
                val m = totalMin % 1440
                val d = totalMin / 1440
                return if (d > 0) String.format(Locale.US, "%02d:%02d (+%dd)", m / 60, m % 60, d)
                else String.format(Locale.US, "%02d:%02d", m / 60, m % 60)
            }

            private fun parseIsoToCal(iso: String?): Calendar {
                val cal = Calendar.getInstance()
                if (!iso.isNullOrBlank()) {
                    val parsed = runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).parse(iso) }.getOrNull()
                    if (parsed != null) cal.time = parsed
                }
                return cal
            }

            private fun daysBetweenUtc(baseUtcMs: Long, localCal: Calendar): Int {
                val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                    clear()
                    set(localCal.get(Calendar.YEAR), localCal.get(Calendar.MONTH), localCal.get(Calendar.DAY_OF_MONTH))
                }
                return floor((utcCal.timeInMillis - baseUtcMs) / 86_400_000.0).toInt()
            }

            private fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
                val r = 6371000.0
                val dLat = Math.toRadians(lat2 - lat1)
                val dLon = Math.toRadians(lon2 - lon1)
                val a = sin(dLat / 2) * sin(dLat / 2) +
                    cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                    sin(dLon / 2) * sin(dLon / 2)
                return 2.0 * r * atan2(sqrt(a), sqrt(1.0 - a))
            }
        }
    }
}

