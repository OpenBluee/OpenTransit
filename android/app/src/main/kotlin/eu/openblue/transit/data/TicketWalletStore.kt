package eu.openblue.transit.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class TicketCarrier(
    val key: String,
    val labelCs: String,
    val labelEn: String,
    val bgHex: Long,
    val fgHex: Long
) {
    CD("cd", "České dráhy", "České dráhy", 0xFF008CFF, 0xFFFFFFFF),
    REGIOJET("regiojet", "RegioJet", "RegioJet", 0xFFFFD000, 0xFF101012),
    FLIXBUS("flixbus", "FlixBus", "FlixBus", 0xFF00FF66, 0xFF101012),
    IREDO("iredo", "IREDO / PID", "IREDO / PID", 0xFF0044FF, 0xFFFFFFFF),
    OTHER("other", "Jiná", "Other", 0xFF2B2B36, 0xFFF3F3F6);

    fun label(isEn: Boolean): String = if (isEn) labelEn else labelCs

    companion object {
        fun fromKey(k: String): TicketCarrier = entries.find { it.key == k } ?: OTHER

        fun detectFromName(name: String): TicketCarrier {
            val l = name.lowercase()
            return when {
                "flix" in l -> FLIXBUS
                "regiojet" in l || "rj_" in l || "studentagency" in l -> REGIOJET
                "cd_" in l || "ceske" in l || "mujvlak" in l || "jizdenka" in l || "in-karta" in l -> CD
                "iredo" in l || "oredo" in l || "pid" in l || "litacka" in l -> IREDO
                else -> OTHER
            }
        }
    }
}

data class StoredTicket(
    val id: String,
    val carrier: TicketCarrier,
    val title: String,
    val fromStation: String = "",
    val toStation: String = "",
    val travelDate: String = "",
    val departureTime: String = "",
    val arrivalTime: String = "",
    val isValidityWindow: Boolean = false,
    val trainOrLine: String = "",
    val coachSeat: String = "",
    val ticketClass: String = "",
    val direction: String = "",
    val price: String = "",
    val passengers: String = "",
    val viaRoute: String = "",
    val distanceKm: String = "",
    val ticketCode: String = "",
    val passengerName: String = "",
    val barcodeFormat: String = "",
    val barcodeText: String = "",
    val barcodeRawB64: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val addedAtMs: Long = System.currentTimeMillis()
) {
    val isPdf: Boolean
        get() = mimeType.contains("pdf", ignoreCase = true) || fileName.endsWith(".pdf", ignoreCase = true)

    val hasDecodedBarcode: Boolean
        get() = barcodeText.isNotBlank() || barcodeRawB64.isNotBlank()

    val displayRoute: String
        get() = if (fromStation.isNotBlank() && toStation.isNotBlank()) "$fromStation → $toStation" else title
}

object TicketWalletStore {
    val tickets = mutableStateListOf<StoredTicket>()
    private var loaded = false

    private fun dir(context: Context): File = File(context.filesDir, "tickets").apply { mkdirs() }
    private fun metaFile(context: Context): File = File(dir(context), "tickets.json")

    fun fileFor(context: Context, ticket: StoredTicket): File = File(dir(context), ticket.fileName)

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val f = metaFile(context)
        if (!f.exists()) return
        runCatching {
            val arr = JSONArray(f.readText())
            tickets.clear()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val t = StoredTicket(
                    id = o.getString("id"),
                    carrier = TicketCarrier.fromKey(o.optString("carrier", "other")),
                    title = o.optString("title", ""),
                    fromStation = o.optString("fromStation", ""),
                    toStation = o.optString("toStation", ""),
                    travelDate = o.optString("travelDate", ""),
                    departureTime = o.optString("departureTime", ""),
                    arrivalTime = o.optString("arrivalTime", ""),
                    isValidityWindow = o.optBoolean("isValidityWindow", false),
                    trainOrLine = o.optString("trainOrLine", ""),
                    coachSeat = o.optString("coachSeat", o.optString("subtitle", "")),
                    ticketClass = o.optString("ticketClass", ""),
                    direction = o.optString("direction", ""),
                    price = o.optString("price", ""),
                    passengers = o.optString("passengers", ""),
                    viaRoute = o.optString("viaRoute", ""),
                    distanceKm = o.optString("distanceKm", ""),
                    ticketCode = o.optString("ticketCode", ""),
                    passengerName = o.optString("passengerName", ""),
                    barcodeFormat = o.optString("barcodeFormat", ""),
                    barcodeText = o.optString("barcodeText", ""),
                    barcodeRawB64 = o.optString("barcodeRawB64", ""),
                    fileName = o.optString("fileName", ""),
                    mimeType = o.optString("mimeType", "application/pdf"),
                    addedAtMs = o.optLong("addedAtMs", System.currentTimeMillis())
                )
                if (t.hasDecodedBarcode || (t.fileName.isNotBlank() && fileFor(context, t).exists())) {
                    tickets.add(t)
                }
            }
        }
    }

    fun resolveDisplayName(context: Context, uri: Uri): Pair<String, String> {
        val mime = context.contentResolver.getType(uri) ?: ""
        var name = ""
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) name = c.getString(0) ?: ""
            }
        }
        if (name.isBlank()) name = uri.lastPathSegment?.substringAfterLast('/') ?: "Jízdenka"
        return name to mime
    }

    /**
     * Copies the picked file into app storage and parses its QR/Aztec barcode + ticket metadata.
     */
    fun stageAndParse(context: Context, uri: Uri): Triple<File, String, ParsedTicketData>? {
        ensureLoaded(context)
        val (rawName, resolvedMime) = resolveDisplayName(context, uri)
        val isPdf = resolvedMime.contains("pdf", ignoreCase = true) || rawName.endsWith(".pdf", ignoreCase = true)
        val ext = if (isPdf) "pdf" else "img"
        val tempFile = File(dir(context), "staged_${UUID.randomUUID()}.$ext")

        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
        }.isSuccess
        if (!copied || !tempFile.exists() || tempFile.length() == 0L) {
            runCatching { tempFile.delete() }
            return null
        }

        val header = ByteArray(4)
        val isPdfByMagic = runCatching {
            tempFile.inputStream().use { it.read(header) == 4 && header[0] == '%'.code.toByte() && header[1] == 'P'.code.toByte() && header[2] == 'D'.code.toByte() && header[3] == 'F'.code.toByte() }
        }.getOrDefault(false)
        val finalIsPdf = isPdf || isPdfByMagic
        val parsed = TicketParser.parseFile(context, tempFile, rawName, finalIsPdf)
        val mime = if (finalIsPdf) "application/pdf" else resolvedMime.ifBlank { "image/*" }
        return Triple(tempFile, mime, parsed)
    }

    fun saveStagedTicket(
        context: Context,
        stagedFile: File,
        mimeType: String,
        carrier: TicketCarrier,
        fromStation: String,
        toStation: String,
        title: String,
        travelDate: String,
        departureTime: String,
        arrivalTime: String,
        isValidityWindow: Boolean = false,
        trainOrLine: String,
        coachSeat: String,
        ticketClass: String,
        direction: String = "",
        price: String = "",
        passengers: String = "",
        viaRoute: String = "",
        distanceKm: String = "",
        ticketCode: String,
        passengerName: String,
        barcodeFormat: String,
        barcodeText: String,
        barcodeRawB64: String
    ): StoredTicket {
        ensureLoaded(context)
        val id = UUID.randomUUID().toString()
        val ext = stagedFile.extension.ifBlank { "pdf" }
        val finalName = "$id.$ext"
        val dest = File(dir(context), finalName)
        if (!stagedFile.renameTo(dest)) {
            stagedFile.copyTo(dest, overwrite = true)
            runCatching { stagedFile.delete() }
        }

        val cleanTitle = title.trim().ifBlank {
            if (fromStation.isNotBlank() && toStation.isNotBlank()) "${fromStation.trim()} → ${toStation.trim()}"
            else carrier.labelCs
        }

        val ticket = StoredTicket(
            id = id,
            carrier = carrier,
            title = cleanTitle,
            fromStation = fromStation.trim(),
            toStation = toStation.trim(),
            travelDate = travelDate.trim(),
            departureTime = departureTime.trim(),
            arrivalTime = arrivalTime.trim(),
            isValidityWindow = isValidityWindow,
            trainOrLine = trainOrLine.trim(),
            coachSeat = coachSeat.trim(),
            ticketClass = ticketClass.trim(),
            direction = direction.trim(),
            price = price.trim(),
            passengers = passengers.trim(),
            viaRoute = viaRoute.trim(),
            distanceKm = distanceKm.trim(),
            ticketCode = ticketCode.trim(),
            passengerName = passengerName.trim(),
            barcodeFormat = barcodeFormat,
            barcodeText = barcodeText,
            barcodeRawB64 = barcodeRawB64,
            fileName = finalName,
            mimeType = mimeType,
            addedAtMs = System.currentTimeMillis()
        )
        tickets.add(0, ticket)
        persist(context)
        return ticket
    }

    fun deleteTicket(context: Context, id: String) {
        val idx = tickets.indexOfFirst { it.id == id }
        if (idx < 0) return
        val t = tickets.removeAt(idx)
        if (t.fileName.isNotBlank()) runCatching { fileFor(context, t).delete() }
        persist(context)
    }

    private fun persist(context: Context) {
        runCatching {
            val arr = JSONArray()
            tickets.forEach { t ->
                arr.put(
                    JSONObject().apply {
                        put("id", t.id)
                        put("carrier", t.carrier.key)
                        put("title", t.title)
                        put("fromStation", t.fromStation)
                        put("toStation", t.toStation)
                        put("travelDate", t.travelDate)
                        put("departureTime", t.departureTime)
                        put("arrivalTime", t.arrivalTime)
                        put("isValidityWindow", t.isValidityWindow)
                        put("trainOrLine", t.trainOrLine)
                        put("coachSeat", t.coachSeat)
                        put("ticketClass", t.ticketClass)
                        put("direction", t.direction)
                        put("price", t.price)
                        put("passengers", t.passengers)
                        put("viaRoute", t.viaRoute)
                        put("distanceKm", t.distanceKm)
                        put("ticketCode", t.ticketCode)
                        put("passengerName", t.passengerName)
                        put("barcodeFormat", t.barcodeFormat)
                        put("barcodeText", t.barcodeText)
                        put("barcodeRawB64", t.barcodeRawB64)
                        put("fileName", t.fileName)
                        put("mimeType", t.mimeType)
                        put("addedAtMs", t.addedAtMs)
                    }
                )
            }
            val tmp = File(dir(context), "tickets.json.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(metaFile(context))
        }
    }
}
