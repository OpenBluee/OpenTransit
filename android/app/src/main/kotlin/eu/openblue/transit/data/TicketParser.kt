package eu.openblue.transit.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.MultiFormatWriter
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.EnumMap
import java.util.zip.Inflater

data class ParsedTicketData(
    val carrier: TicketCarrier,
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
    val barcodeFormat: String = "",      // "AZTEC" | "QR_CODE" | "DATA_MATRIX" | "PDF_417" | ""
    val barcodeText: String = "",        // decoded text (ISO-8859-1 safe for re-encoding)
    val barcodeRawB64: String = "",      // raw bytes base64 if binary (UIC 918.3 Aztec / ČD #A4)
    val rawExtractedSummary: String = ""
)

object TicketParser {

    fun parseFile(context: Context, file: File, originalFileName: String, isPdf: Boolean): ParsedTicketData {
        // 1) Render / load bitmap for barcode scanning
        val scanBitmap = runCatching {
            if (isPdf) renderPdfPage(file, 0, 2.6f)
            else BitmapFactory.decodeFile(file.absolutePath)
        }.getOrNull()

        // 2) Decode Aztec / QR barcode from full image + high-probability regions
        val barcodeResult = scanBitmap?.let { decodeBarcodeFromBitmap(it) }
        val barcodeFormat = barcodeResult?.barcodeFormat?.name ?: ""
        val barcodeText = barcodeResult?.text ?: ""
        val rawBytes = extractExactPayloadBytes(barcodeResult)
        val barcodeRawB64 = if (rawBytes != null && rawBytes.isNotEmpty()) {
            Base64.encodeToString(rawBytes, Base64.NO_WRAP)
        } else ""

        // 3) Extract raw text from PDF streams (if PDF) for extra route/date/seat/code info
        val pdfText = if (isPdf) extractPdfText(file) else ""

        // 4) Parse ČD domestic #A4 QR or UIC 918.3 / 918.9 Aztec (#UT01/#UT02)
        val payloadBytes = rawBytes ?: barcodeText.toByteArray(StandardCharsets.ISO_8859_1)
        val uicParsed = parseCdA4(context, payloadBytes) ?: parseUic918(payloadBytes)

        // 5) Combine UIC + QR text + PDF text + filename heuristics
        val combinedText = buildString {
            if (uicParsed != null) append(uicParsed.rawText).append('\n')
            if (barcodeText.isNotBlank() && !barcodeText.startsWith("#UT") && !barcodeText.startsWith("#A4")) {
                append(barcodeText).append('\n')
            }
            if (pdfText.isNotBlank()) append(pdfText)
        }

        val carrier = detectCarrier(originalFileName, combinedText, barcodeText, uicParsed?.ricsCode)
        var fromStation = uicParsed?.fromStation.orEmpty()
        var toStation = uicParsed?.toStation.orEmpty()
        var travelDate = uicParsed?.travelDate.orEmpty()
        var depTime = uicParsed?.departureTime.orEmpty()
        var arrTime = uicParsed?.arrivalTime.orEmpty()
        val isValidityWindow = uicParsed?.isValidityWindow ?: false
        var trainOrLine = uicParsed?.trainOrLine.orEmpty()
        var coachSeat = uicParsed?.coachSeat.orEmpty()
        var ticketClass = uicParsed?.ticketClass.orEmpty()
        var direction = uicParsed?.direction.orEmpty()
        var price = uicParsed?.price.orEmpty()
        var passengers = uicParsed?.passengers.orEmpty()
        val viaRoute = uicParsed?.viaRoute.orEmpty()
        val distanceKm = uicParsed?.distanceKm.orEmpty()
        var ticketCode = uicParsed?.ticketCode.orEmpty()
        var passengerName = uicParsed?.passengerName.orEmpty()

        // Carrier-specific / generic QR & PDF text extraction
        if (carrier == TicketCarrier.FLIXBUS || "flixbus" in barcodeText.lowercase() || "flixtrain" in barcodeText.lowercase()) {
            val flix = parseFlixText(barcodeText, pdfText)
            if (fromStation.isBlank()) fromStation = flix.fromStation
            if (toStation.isBlank()) toStation = flix.toStation
            if (travelDate.isBlank()) travelDate = flix.travelDate
            if (depTime.isBlank()) depTime = flix.departureTime
            if (arrTime.isBlank()) arrTime = flix.arrivalTime
            if (trainOrLine.isBlank()) trainOrLine = flix.trainOrLine
            if (coachSeat.isBlank()) coachSeat = flix.coachSeat
            if (direction.isBlank()) direction = flix.direction
            if (ticketCode.isBlank()) ticketCode = flix.ticketCode
            if (passengerName.isBlank()) passengerName = flix.passengerName
        }

        if (carrier == TicketCarrier.REGIOJET || "regiojet" in combinedText.lowercase()) {
            val rj = parseRegioJetText(barcodeText, pdfText)
            if (fromStation.isBlank()) fromStation = rj.fromStation
            if (toStation.isBlank()) toStation = rj.toStation
            if (travelDate.isBlank()) travelDate = rj.travelDate
            if (depTime.isBlank()) depTime = rj.departureTime
            if (arrTime.isBlank()) arrTime = rj.arrivalTime
            if (trainOrLine.isBlank()) trainOrLine = rj.trainOrLine
            if (coachSeat.isBlank()) coachSeat = rj.coachSeat
            if (ticketClass.isBlank()) ticketClass = rj.ticketClass
            if (direction.isBlank()) direction = rj.direction
            if (price.isBlank()) price = rj.price
            if (passengers.isBlank()) passengers = rj.passengers
            if (ticketCode.isBlank()) ticketCode = rj.ticketCode
            if (passengerName.isBlank()) passengerName = rj.passengerName
        }

        // Generic fallbacks from combinedText
        if (travelDate.isBlank()) {
            Regex("""\b(\d{1,2}\.\s?\d{1,2}\.\s?20\d{2})\b""").find(combinedText)?.let {
                travelDate = it.groupValues[1].replace(" ", "")
            } ?: Regex("""\b(20\d{2}-\d{2}-\d{2})\b""").find(combinedText)?.let {
                travelDate = it.groupValues[1]
            }
        }
        if (depTime.isBlank()) {
            val times = Regex("""\b([01]?\d|2[0-3]):[0-5]\d\b""").findAll(combinedText).map { it.value }.distinct().toList()
            if (times.isNotEmpty()) depTime = times[0]
            if (arrTime.isBlank() && times.size >= 2) arrTime = times[1]
        }
        if (trainOrLine.isBlank()) {
            Regex("""\b(SC|EC|IC|Ex|RJ|Rx|R|Sp|Os|REX|EN|NJ|LE|FlixBus|FlixTrain)\s?\d{1,5}\b""").find(combinedText)?.let {
                trainOrLine = it.value.trim()
            }
        }
        if (coachSeat.isBlank()) {
            val coach = Regex("""(?i)(?:vůz|vuz|vozu|coach|car|wagen)\s*(?:č\.?\s*)?(\d{1,3})""").find(combinedText)?.groupValues?.getOrNull(1)
            val seat = Regex("""(?i)(?:místo|misto|sedadlo|seat|platz)\s*(?:č\.?\s*)?(\d{1,3}[A-F]?)""").find(combinedText)?.groupValues?.getOrNull(1)
            coachSeat = listOfNotNull(
                coach?.let { "Vůz $it" },
                seat?.let { "Místo $it" }
            ).joinToString(", ")
        }
        if (ticketCode.isBlank()) {
            if (barcodeText.length in 5..24 && barcodeText.all { it.isLetterOrDigit() || it == '-' || it == ' ' }) {
                ticketCode = barcodeText.trim()
            } else {
                Regex("""(?i)(?:kód|kod|číslo jízdenky|ticket|booking|rezervace|doklad)[^A-Z0-9]{1,8}([A-Z0-9-]{6,16})""")
                    .find(combinedText)?.groupValues?.getOrNull(1)?.let { ticketCode = it }
            }
        }

        return ParsedTicketData(
            carrier = carrier,
            fromStation = fromStation.trim(),
            toStation = toStation.trim(),
            travelDate = travelDate.trim(),
            departureTime = depTime.trim(),
            arrivalTime = arrTime.trim(),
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
            rawExtractedSummary = combinedText.take(400)
        )
    }

    /**
     * Generates a razor-sharp scannable QR or Aztec barcode bitmap from the decoded payload.
     */
    fun generateBarcodeBitmap(formatName: String, text: String, rawB64: String, sizePx: Int = 720): Bitmap? {
        if (text.isBlank() && rawB64.isBlank()) return null
        val format = runCatching { BarcodeFormat.valueOf(formatName) }.getOrDefault(BarcodeFormat.QR_CODE)
        val isBinaryRail = rawB64.isNotBlank() && (
            format == BarcodeFormat.AZTEC ||
            text.startsWith("#UT") ||
            text.startsWith("#A4")
        )
        val payload = if (isBinaryRail) {
            // Re-encode exact ISO-8859-1 byte stream so ČD DSA / UIC 918.3 signature remains valid!
            val bytes = runCatching { Base64.decode(rawB64, Base64.DEFAULT) }.getOrNull()
            if (bytes != null) String(bytes, StandardCharsets.ISO_8859_1) else text
        } else {
            text
        }
        if (payload.isBlank()) return null

        return runCatching {
            val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
                put(EncodeHintType.CHARACTER_SET, if (isBinaryRail) "ISO-8859-1" else "UTF-8")
                put(EncodeHintType.MARGIN, 2)
            }
            val matrix = MultiFormatWriter().encode(payload, format, sizePx, sizePx, hints)
            val w = matrix.width
            val h = matrix.height
            val pixels = IntArray(w * h)
            for (y in 0 until h) {
                val rowOffset = y * w
                for (x in 0 until w) {
                    pixels[rowOffset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
                }
            }
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, w, 0, 0, w, h)
            }
        }.getOrNull()
    }

    fun renderPdfPage(file: File, pageIndex: Int, scale: Float = 2.2f): Bitmap? {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    val safeIdx = pageIndex.coerceIn(0, renderer.pageCount - 1)
                    renderer.openPage(safeIdx).use { page ->
                        val w = (page.width * scale).toInt().coerceAtMost(2400)
                        val h = (page.height * scale).toInt().coerceAtMost(3400)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(AndroidColor.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    private fun decodeBarcodeFromBitmap(bmp: Bitmap): Result? {
        val reader = MultiFormatReader().apply {
            setHints(
                EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
                    put(DecodeHintType.TRY_HARDER, true)
                    put(DecodeHintType.CHARACTER_SET, "ISO-8859-1")
                    put(
                        DecodeHintType.POSSIBLE_FORMATS,
                        listOf(
                            BarcodeFormat.AZTEC,
                            BarcodeFormat.QR_CODE,
                            BarcodeFormat.DATA_MATRIX,
                            BarcodeFormat.PDF_417
                        )
                    )
                }
            )
        }

        // Try full image first, then common ticket barcode quadrants (top-right, top-left, center, bottom)
        val w = bmp.width
        val h = bmp.height
        val crops = listOf(
            intArrayOf(0, 0, w, h),
            intArrayOf(w / 2, 0, w - w / 2, h / 2),              // top-right (ČD, FlixBus)
            intArrayOf(0, 0, w / 2, h / 2),                      // top-left (RegioJet)
            intArrayOf(w / 3, 0, w - w / 3, (h * 0.45f).toInt()),
            intArrayOf(0, h / 3, w, h - h / 3),                  // middle/bottom
            intArrayOf(w / 2, h / 2, w - w / 2, h - h / 2)       // bottom-right
        )

        for (c in crops) {
            val cw = c[2].coerceAtLeast(1)
            val ch = c[3].coerceAtLeast(1)
            if (c[0] + cw > w || c[1] + ch > h) continue
            val sub = if (c[0] == 0 && c[1] == 0 && cw == w && ch == h) bmp
            else Bitmap.createBitmap(bmp, c[0], c[1], cw, ch)

            // Downscale huge crops slightly if needed for speed, keep sharp
            val target = if (sub.width > 1600 || sub.height > 1600) {
                val s = 1600f / maxOf(sub.width, sub.height)
                Bitmap.createScaledBitmap(sub, (sub.width * s).toInt().coerceAtLeast(1), (sub.height * s).toInt().coerceAtLeast(1), true)
            } else sub

            val res = tryDecodeSingle(reader, target)
            if (res != null) return res
        }

        // Fallback for small / low-res or colored-border Aztec/QR screenshots:
        // strip colored border pixels to white, pad with quiet zone, upscale to 600px, and retry
        if (minOf(w, h) < 550) {
            val cleaned = cleanAndUpscaleForBarcode(bmp, 600)
            tryDecodeSingle(reader, cleaned)?.let { return it }
        }
        return null
    }

    private fun tryDecodeSingle(reader: MultiFormatReader, bmp: Bitmap): Result? {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val source = RGBLuminanceSource(w, h, pixels)

        runCatching {
            reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
        }.getOrNull()?.let { return it }

        return runCatching {
            reader.decodeWithState(BinaryBitmap(GlobalHistogramBinarizer(source)))
        }.getOrNull()
    }

    private fun cleanAndUpscaleForBarcode(src: Bitmap, targetSize: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = 0
        var maxY = 0
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val p = pixels[row + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                // Turn colored border pixels (like ČD cyan frame) into pure white
                if (kotlin.math.abs(r - g) > 30 || kotlin.math.abs(r - b) > 30) {
                    pixels[row + x] = AndroidColor.WHITE
                } else {
                    val lum = (r + 2 * g + b) / 4
                    if (lum < 180) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
        }
        val clean = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
        val cropped = if (maxX > minX + 20 && maxY > minY + 20) {
            Bitmap.createBitmap(clean, minX, minY, (maxX - minX + 1).coerceAtMost(w - minX), (maxY - minY + 1).coerceAtMost(h - minY))
        } else clean
        val scaled = Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true)
        val pad = 40
        val out = Bitmap.createBitmap(targetSize + pad * 2, targetSize + pad * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(AndroidColor.WHITE)
        canvas.drawBitmap(scaled, pad.toFloat(), pad.toFloat(), null)
        return out
    }

    private fun extractExactPayloadBytes(res: Result?): ByteArray? {
        if (res == null) return null
        val text = res.text ?: return res.rawBytes
        // For ČD #A4 QR and UIC 918.3 #UT Aztec codes, ISO-8859-1 bytes of res.text preserve the exact binary payload
        if (text.startsWith("#UT") || text.startsWith("#A4")) {
            return text.toByteArray(StandardCharsets.ISO_8859_1)
        }
        return res.rawBytes
    }

    private data class UicInfo(
        val ricsCode: String = "",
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
        val rawText: String = ""
    )

    @Volatile
    private var uicStationCache: Map<String, String>? = null

    private fun lookupUicStation(context: Context, uicCode: String): String {
        val clean = uicCode.trim()
        if (clean.isBlank()) return ""
        val map = uicStationCache ?: synchronized(this) {
            uicStationCache ?: runCatching {
                val loaded = HashMap<String, String>(3200)
                context.assets.open("cz_uic_stations.tsv").bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        val tab = line.indexOf('\t')
                        if (tab > 0 && tab + 1 < line.length) {
                            loaded[line.substring(0, tab)] = line.substring(tab + 1)
                        }
                    }
                }
                loaded
            }.getOrDefault(emptyMap()).also { uicStationCache = it }
        }
        return map[clean] ?: clean
    }

    private fun readBitsInt(bytes: ByteArray, bitStart: Int, bitLen: Int): Long {
        var value = 0L
        for (i in 0 until bitLen) {
            val bitPos = bitStart + i
            val byteIdx = bitPos / 8
            if (byteIdx >= bytes.size) break
            val bitInByte = 7 - (bitPos % 8)
            val bit = (bytes[byteIdx].toInt() ushr bitInByte) and 1
            value = (value shl 1) or bit.toLong()
        }
        return value
    }

    private fun readBits6String(bytes: ByteArray, bitStart: Int, charCount: Int): String {
        val sb = StringBuilder(charCount)
        val totalBits = bytes.size * 8
        var pos = bitStart
        for (i in 0 until charCount) {
            if (pos + 6 > totalBits) break
            val v = readBitsInt(bytes, pos, 6).toInt()
            sb.append((v + 32).toChar())
            pos += 6
        }
        return sb.toString()
    }

    /**
     * Parses České dráhy domestic #A4 QR eTiket format:
     *   bytes[0..2]   = "#A4"
     *   bytes[3..58]  = 56-byte DSA signature (28B r + 28B s)
     *   bytes[59..63] = 5-byte Key ID (e.g. "0106A")
     *   bytes[64..]   = bit-packed SSB-style header + 6-bit openText (V=,C=,D=,I=,T=,K=,A=,B=,X=,Z=,F=,M=,N=,O=)
     */
    private fun parseCdA4(context: Context, bytes: ByteArray): UicInfo? {
        if (bytes.size < 95) return null
        if (bytes[0] != '#'.code.toByte() || bytes[1] != 'A'.code.toByte() || bytes[2] != '4'.code.toByte()) return null

        val data = bytes.copyOfRange(64, bytes.size)
        val totalBits = data.size * 8
        if (totalBits < 240) return UicInfo(ricsCode = "1154")

        val issuer = readBitsInt(data, 5, 14).toInt()
        val rics = if (issuer in 1000..9999) issuer.toString() else "1154"

        // Document number: 14 x 6-bit chars at bit 40..124 (e.g. "*53-6962-117  ")
        val rawDocNo = readBits6String(data, 40, 14).trim().trimStart('*')

        // Dates: year digit (4b at 124), issuing day-of-year (9b at 128), 1b flag (137), validity start offset (9b at 138)
        val yearDigit = readBitsInt(data, 124, 4).toInt()
        val issueDay = readBitsInt(data, 128, 9).toInt()
        val firstDayOffset = readBitsInt(data, 138, 9).toInt()
        val travelDate = runCatching {
            if (yearDigit in 0..9 && issueDay in 1..366) {
                val nowYear = LocalDate.now().year
                val decadeBase = (nowYear / 10) * 10
                var year = decadeBase + yearDigit
                if (year - nowYear > 5) year -= 10
                val issued = LocalDate.ofYearDay(year, issueDay.coerceAtMost(if (LocalDate.of(year, 1, 1).isLeapYear) 366 else 365))
                val validFrom = if (firstDayOffset in 0..365) issued.plusDays(firstDayOffset.toLong()) else issued
                validFrom.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
            } else ""
        }.getOrDefault("")

        // 28-bit UIC station codes
        val depUic = readBitsInt(data, 159, 28).toString()
        val arrUic = readBitsInt(data, 189, 28).toString()
        val fromStation = if (depUic.length == 7) lookupUicStation(context, depUic) else ""
        val toStation = if (arrUic.length == 7) lookupUicStation(context, arrUic) else ""

        // 6-bit openText starting at bit 231
        val openTextLen = (totalBits - 231) / 6
        val openText = readBits6String(data, 231, openTextLen).trim()
        val kv = LinkedHashMap<String, String>()
        openText.split(',').forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) {
                kv[part.substring(0, eq).trim()] = part.substring(eq + 1).trim()
            }
        }

        // Start time (M = minutes from midnight) and validity duration (N = minutes)
        val startMin = kv["M"]?.toIntOrNull()
        val durMin = kv["N"]?.toIntOrNull()
        val depTime = startMin?.let { "%02d:%02d".format((it / 60) % 24, it % 60) } ?: ""
        val arrTime = if (startMin != null && durMin != null && durMin > 0) {
            val endMin = (startMin + durMin) % 1440
            "%02d:%02d".format(endMin / 60, endMin % 60)
        } else ""

        // Passenger name (O=)
        val passengerName = kv["O"]?.takeIf { it.isNotBlank() }?.let { raw ->
            raw.lowercase().split(' ').filter { it.isNotBlank() }
                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
        } ?: ""

        // Price (C = haléře)
        val priceKc = kv["C"]?.toIntOrNull()?.let { it / 100 }

        // Passenger / item breakdown (A = cat^count*price+...)
        var totalPersons = 0
        val personBreakdown = mutableListOf<String>()
        val extraItems = mutableListOf<String>()
        kv["A"]?.split('+')?.forEach { seg ->
            val m = Regex("""^(\d+)\^(\d+)\*(\d+)$""").find(seg.trim())
            if (m != null) {
                val cat = m.groupValues[1].toIntOrNull() ?: 0
                val cnt = m.groupValues[2].toIntOrNull() ?: 0
                when (cat) {
                    17 -> extraItems.add("${cnt}× Pes")
                    19 -> extraItems.add("${cnt}× Zavazadlo / kolo")
                    else -> {
                        totalPersons += cnt
                        val catLabel = when (cat) {
                            1 -> "Dospělý 18–64"
                            2 -> "Mládež 15–18"
                            3 -> "Student 18–26"
                            50 -> "Senior 65+"
                            62 -> "Dítě 0–5"
                            else -> "Kat. $cat"
                        }
                        personBreakdown.add("${cnt}× $catLabel")
                    }
                }
            }
        }

        // Dedicated fields: class (X), direction (B), price (C), via (I), distance (D), passengers (A)
        val ticketClass = kv["X"]?.takeIf { it == "1" || it == "2" }?.let { "$it. třída" } ?: ""
        val direction = when (kv["B"]) {
            "1" -> "Jednosměrná"
            "2" -> "Zpáteční"
            else -> ""
        }
        val price = priceKc?.let { "$it Kč" } ?: ""
        val rawVia = kv["I"]?.takeIf { it.length == 7 && it != depUic && it != arrUic }?.let { lookupUicStation(context, it) } ?: ""
        val viaName = if (rawVia.equals(fromStation, ignoreCase = true) || rawVia.equals(toStation, ignoreCase = true)) "" else rawVia
        val distanceKm = kv["D"]?.toIntOrNull()?.let { "$it km" } ?: ""

        val personsPart = if (totalPersons > 0) {
            val word = when {
                totalPersons == 1 -> "osoba"
                totalPersons in 2..4 -> "osoby"
                else -> "osob"
            }
            if (personBreakdown.isNotEmpty()) "$totalPersons $word (${personBreakdown.joinToString(", ")})"
            else "$totalPersons $word"
        } else ""
        val personsSummary = listOf(personsPart, extraItems.joinToString(", "))
            .filter { it.isNotBlank() }
            .joinToString(" + ")

        return UicInfo(
            ricsCode = rics,
            fromStation = fromStation,
            toStation = toStation,
            travelDate = travelDate,
            departureTime = depTime,
            arrivalTime = arrTime,
            isValidityWindow = true,
            trainOrLine = "",
            coachSeat = "",
            ticketClass = ticketClass,
            direction = direction,
            price = price,
            passengers = personsSummary,
            viaRoute = viaName,
            distanceKm = distanceKm,
            ticketCode = rawDocNo,
            passengerName = passengerName,
            rawText = openText
        )
    }

    /**
     * Parses UIC 918.3 / 918.9 rail Aztec tickets (#UT01 / #UT02) used by České dráhy (RICS 1154),
     * ZSSK (1156), DB (1080), ÖBB (1181), SBB (1185), etc.
     */
    private fun parseUic918(bytes: ByteArray): UicInfo? {
        if (bytes.size < 20) return null
        val ascii = String(bytes, StandardCharsets.ISO_8859_1)
        if (!ascii.startsWith("#UT")) return null

        val rics = ascii.substring(5, 9).trim()
        // Find zlib header (0x78 0x9C or 0x78 0xDA or 0x78 0x01)
        var zlibStart = -1
        for (i in 10 until bytes.size - 2) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = bytes[i + 1].toInt() and 0xFF
            if (b0 == 0x78 && (b1 == 0x9C || b1 == 0xDA || b1 == 0x01 || b1 == 0x5E)) {
                zlibStart = i
                break
            }
        }
        if (zlibStart < 0) return UicInfo(ricsCode = rics)

        val inflated = runCatching {
            val inflater = Inflater()
            inflater.setInput(bytes, zlibStart, bytes.size - zlibStart)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(2048)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            inflater.end()
            out.toByteArray()
        }.getOrNull() ?: return UicInfo(ricsCode = rics)

        val textUtf8 = String(inflated, StandardCharsets.UTF_8)
        var ticketCode = ""
        var fromStation = ""
        var toStation = ""
        var travelDate = ""
        var depTime = ""
        var arrTime = ""
        var trainOrLine = ""
        var coachSeat = ""
        var ticketClass = ""
        var direction = ""
        var passengerName = ""
        var passengers = ""
        var priceLabel = ""
        var viaRoute = ""
        var distanceKm = ""
        var isValidityWindow = false

        // Parse U_HEAD block (version 01): starts with "U_HEAD01" + 4-digit len + 4-digit RICS + 20-char ticket key
        val headIdx = textUtf8.indexOf("U_HEAD")
        if (headIdx >= 0 && headIdx + 36 <= textUtf8.length) {
            ticketCode = textUtf8.substring(headIdx + 16, minOf(headIdx + 36, textUtf8.length))
                .replace("\u0000", "")
                .trim()
                .trimStart('*')
        }

        // Parse ČD-specific 1154UT block (TLV: 2-char tag + 3-digit len + value)
        // Tags: KJ=passenger, KK=transaction code, KM=km, OD=valid from, DO=valid to, RT=train|coach|seat
        val cdBlockIdx = textUtf8.indexOf("1154UT")
        if (cdBlockIdx >= 0 && cdBlockIdx + 12 <= textUtf8.length) {
            val blockLen = textUtf8.substring(cdBlockIdx + 8, cdBlockIdx + 12).toIntOrNull() ?: 0
            val blockEnd = (cdBlockIdx + blockLen).coerceAtMost(textUtf8.length)
            var p = cdBlockIdx + 12
            while (p + 5 <= blockEnd) {
                val tag = textUtf8.substring(p, p + 2)
                val flen = textUtf8.substring(p + 2, p + 5).toIntOrNull() ?: break
                val vStart = p + 5
                if (flen < 0 || vStart + flen > blockEnd) break
                val v = textUtf8.substring(vStart, vStart + flen).trim()
                when (tag) {
                    "KJ" -> if (v.isNotBlank()) passengerName = v
                    "KK" -> if (v.isNotBlank()) ticketCode = v // 6-char transaction code (e.g. VFVIG0)
                    "KM" -> if (v.isNotBlank()) distanceKm = "$v km"
                    "OD" -> {
                        isValidityWindow = true
                        Regex("""(\d{2}\.\d{2}\.\d{4})""").find(v)?.let { travelDate = it.groupValues[1] }
                        Regex("""(\d{2}:\d{2})""").find(v)?.let { depTime = it.groupValues[1] }
                    }
                    "DO" -> {
                        isValidityWindow = true
                        Regex("""(\d{2}:\d{2})""").find(v)?.let { arrTime = it.groupValues[1] }
                    }
                    "RT" -> {
                        val parts = v.split('|')
                        if (parts.isNotEmpty() && parts[0].isNotBlank()) trainOrLine = "Vlak ${parts[0].trim()}"
                        val cs = listOfNotNull(
                            parts.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { "Vůz ${it.trim()}" },
                            parts.getOrNull(2)?.takeIf { it.isNotBlank() }?.let { "Místo ${it.trim()}" }
                        ).joinToString(", ")
                        if (cs.isNotBlank()) coachSeat = cs
                    }
                }
                p = vStart + flen
            }
        }

        // Parse U_TLAY text fields (standardized RCT2 layout used by ČD / DB / ÖBB / ZSSK)
        val tlayIdx = textUtf8.indexOf("U_TLAY")
        val tlayStrings = mutableListOf<String>()
        if (tlayIdx >= 0) {
            val sub = textUtf8.substring(tlayIdx)
            val fieldRegex = Regex("""(\d{2})(\d{2})\d{2}\d{2}\d(\d{4})""")
            var pos = 0
            while (pos < sub.length) {
                val m = fieldRegex.find(sub, pos) ?: break
                val line = m.groupValues[1].toIntOrNull() ?: -1
                val col = m.groupValues[2].toIntOrNull() ?: -1
                val len = m.groupValues[3].toIntOrNull() ?: 0
                val dataStart = m.range.last + 1
                if (len in 1..200 && dataStart + len <= sub.length) {
                    val value = sub.substring(dataStart, dataStart + len).trim()
                    if (value.isNotBlank()) {
                        tlayStrings.add(value)
                        when {
                            line in 5..7 && col in 10..30 && fromStation.isBlank() && value.length >= 2 && !value.all { it.isDigit() || it == '.' || it == ':' || it == '/' } ->
                                fromStation = value
                            line in 5..7 && col in 31..55 && toStation.isBlank() && value.length >= 2 && !value.all { it.isDigit() || it == '.' || it == ':' || it == '/' } ->
                                toStation = value
                            line == 0 && col >= 40 && passengerName.isBlank() && value.length >= 3 && !value.startsWith("Osob", ignoreCase = true) ->
                                passengerName = value
                            value.startsWith("Osob:", ignoreCase = true) ->
                                passengers = value.removePrefix("Osob:").trim().let { n ->
                                    when (n.toIntOrNull()) {
                                        1 -> "1 osoba"
                                        2, 3, 4 -> "$n osoby"
                                        null -> value
                                        else -> "$n osob"
                                    }
                                }
                            value.startsWith("Pres:", ignoreCase = true) || value.startsWith("Přes:", ignoreCase = true) -> {
                                val afterColon = value.substringAfter(":").substringBefore("\n").trim()
                                Regex("""(?i)\bkm\s*:\s*(\d+)\b|\b(\d+)\s*km\b""").find(afterColon)?.let { m ->
                                    val kmVal = m.groupValues[1].ifBlank { m.groupValues[2] }
                                    if (distanceKm.isBlank() && kmVal.isNotBlank()) distanceKm = "$kmVal km"
                                }
                                val cleanedVia = afterColon
                                    .replace(Regex("""(?i)\bkm\s*:\s*\d+\b"""), "")
                                    .replace(Regex("""(?i)\b\d+\s*km\b"""), "")
                                    .trim(' ', ',', ';', '-', '·', '/')
                                if (cleanedVia.any { it.isLetter() }) {
                                    viaRoute = cleanedVia
                                }
                            }
                            value.contains("jednosmerna", ignoreCase = true) -> direction = "Jednosměrná"
                            value.contains("zpatecni", ignoreCase = true) -> direction = "Zpáteční"
                            (value == "1" || value == "2") && line in 5..8 && col >= 60 && ticketClass.isBlank() ->
                                ticketClass = "$value. třída"
                            value.startsWith("Cena ", ignoreCase = true) ->
                                priceLabel = value.removePrefix("Cena ").replace("Kc", "Kč").trim()
                        }
                    }
                    pos = dataStart + len
                } else {
                    pos = m.range.last + 1
                }
            }
        }

        val joined = (tlayStrings.joinToString("\n") + "\n" + textUtf8.filter { it == '\n' || it.code in 32..126 || it.code >= 160 })

        if (travelDate.isBlank()) {
            Regex("""\b(\d{1,2}\.\d{1,2}\.20\d{2})\b""").find(joined)?.let { travelDate = it.groupValues[1] }
        }
        val times = Regex("""\b([01]?\d|2[0-3]):[0-5]\d\b""").findAll(joined).map { it.value }.distinct().toList()
        if (depTime.isBlank() && times.isNotEmpty()) depTime = times[0]
        if (arrTime.isBlank() && times.size >= 2) arrTime = times[1]
        if (trainOrLine.isBlank()) {
            Regex("""\b(SC|EC|IC|Ex|RJ|Rx|R|Sp|Os|REX|EN|NJ)\s?\d{1,5}\b""").find(joined)?.let { trainOrLine = it.value.trim() }
        }

        return UicInfo(
            ricsCode = rics,
            fromStation = fromStation,
            toStation = toStation,
            travelDate = travelDate,
            departureTime = depTime,
            arrivalTime = arrTime,
            isValidityWindow = isValidityWindow,
            trainOrLine = trainOrLine,
            coachSeat = coachSeat,
            ticketClass = ticketClass,
            direction = direction,
            price = priceLabel,
            passengers = passengers,
            viaRoute = viaRoute,
            distanceKm = distanceKm,
            ticketCode = ticketCode,
            passengerName = passengerName,
            rawText = tlayStrings.joinToString("\n")
        )
    }

    private fun parseFlixText(qrText: String, pdfText: String): ParsedTicketData {
        val all = "$qrText\n$pdfText"
        var code = ""
        Regex("""\b(3\d{9})\b""").find(all)?.let { code = it.groupValues[1] }
            ?: Regex("""(?i)(?:booking|rezervace|číslo)[^0-9]{0,10}(\d{8,12})""").find(all)?.let { code = it.groupValues[1] }
        var line = ""
        Regex("""(?i)(?:linka|line|bus)\s*(N?\d{2,4}|FlixBus\s*\d+)""").find(all)?.let { line = "FlixBus ${it.groupValues[1].replace("FlixBus", "", true).trim()}" }
        var seat = ""
        Regex("""(?i)(?:sedadlo|seat)\s*[:#]?\s*(\d{1,2}[A-D])""").find(all)?.let { seat = "Sedadlo ${it.groupValues[1]}" }
        val (from, to) = extractRoutePair(pdfText)
        return ParsedTicketData(
            carrier = TicketCarrier.FLIXBUS,
            fromStation = from,
            toStation = to,
            trainOrLine = line,
            coachSeat = seat,
            direction = if ("zpáteční" in all.lowercase() || "round trip" in all.lowercase()) "Zpáteční" else "Jednosměrná",
            ticketCode = code
        )
    }

    private fun parseAmPmOr24Time(raw: String): String? {
        val m12 = Regex("""^(\d{1,2}):(\d{2})\s*([AP]M)$""", RegexOption.IGNORE_CASE).find(raw.trim())
        if (m12 != null) {
            var h = m12.groupValues[1].toIntOrNull() ?: return null
            val min = m12.groupValues[2].toIntOrNull() ?: return null
            val ampm = m12.groupValues[3].uppercase()
            if (ampm == "PM" && h < 12) h += 12
            if (ampm == "AM" && h == 12) h = 0
            return "%02d:%02d".format(h, min)
        }
        val m24 = Regex("""^([01]?\d|2[0-3]):([0-5]\d)$""").find(raw.trim())
        if (m24 != null) {
            return "%02d:%02d".format(m24.groupValues[1].toInt(), m24.groupValues[2].toInt())
        }
        return null
    }

    private fun parseRegioJetText(qrText: String, pdfText: String): ParsedTicketData {
        val cleanPdf = pdfText.replace('\u00A0', ' ')
        val lines = cleanPdf.lines().map { it.trim() }.filter { it.isNotBlank() }
        val all = "$qrText\n$cleanPdf"

        var code = ""
        if (qrText.trim().matches(Regex("""^\d{8,12}$"""))) {
            code = qrText.trim()
        } else {
            Regex("""\b(\d{10})\b""").find(all)?.let { code = it.groupValues[1] }
        }

        var cls = ""
        Regex("""(?i)\b(Low cost|Standard|Relax|Business|Astra)\b""").find(all)?.let { m ->
            cls = m.groupValues[1].lowercase().replaceFirstChar { it.uppercase() }
        }

        var line = ""
        Regex("""\b(RJ\s?\d{3,4})\b""").find(all)?.let { line = it.value.replace(Regex("""\s+"""), " ").trim() }

        var price = ""
        Regex("""\b(\d+(?:[.,]\d{1,2})?)\s*(CZK|Kč|EUR|€)\b""", RegexOption.IGNORE_CASE).find(cleanPdf)?.let { m ->
            val unit = if (m.groupValues[2].equals("CZK", ignoreCase = true)) "Kč" else m.groupValues[2]
            price = "${m.groupValues[1]} $unit"
        }

        // Coach/Seat in RegioJet PDF is printed as e.g. "5/94" on its own line
        var coachSeat = ""
        lines.firstOrNull { it.matches(Regex("""^\d{1,2}/\d{1,3}[A-F]?$""")) }?.let { cs ->
            val parts = cs.split('/')
            coachSeat = "Vůz ${parts[0]}, Místo ${parts[1]}"
        }

        // Passengers line (e.g. "1 (Youth 13-17 years)" or "1 (Mládež 13-17 let)")
        var passengers = ""
        lines.firstOrNull { it.matches(Regex("""^\d+\s*\(.+\)$""")) }?.let { passengers = it }

        // Date + From/To + Departure/Arrival from the Route table lines
        var travelDate = ""
        var fromStation = ""
        var toStation = ""
        var depTime = ""
        var arrTime = ""

        val dateIdx = lines.indexOfFirst { l ->
            Regex("""\b(\d{1,2})/(\d{1,2})/(\d{2,4})\b""").containsMatchIn(l) ||
            Regex("""\b(\d{1,2})\.\s?(\d{1,2})\.\s?(\d{2,4})\b""").containsMatchIn(l)
        }
        if (dateIdx >= 0) {
            val dl = lines[dateIdx]
            Regex("""\b(\d{1,2})/(\d{1,2})/(\d{2,4})\b""").find(dl)?.let { m ->
                val mm = m.groupValues[1].padStart(2, '0')
                val dd = m.groupValues[2].padStart(2, '0')
                val yy = m.groupValues[3].let { if (it.length == 2) "20$it" else it }
                travelDate = "$dd.$mm.$yy"
            } ?: Regex("""\b(\d{1,2})\.\s?(\d{1,2})\.\s?(\d{2,4})\b""").find(dl)?.let { m ->
                val dd = m.groupValues[1].padStart(2, '0')
                val mm = m.groupValues[2].padStart(2, '0')
                val yy = m.groupValues[3].let { if (it.length == 2) "20$it" else it }
                travelDate = "$dd.$mm.$yy"
            }

            // Scan the next few lines after the date for From, DepTime, (Connection), To, ArrTime
            val stopRegex = Regex("""^(?!Price:|Cena:|Fare:|Tarif:|Cancellation|Storno|Rebook|Operators|Dopravci)(?!.*\b(?:CZK|Kč|EUR)\b).+$""", RegexOption.IGNORE_CASE)
            for (k in (dateIdx + 1) until minOf(dateIdx + 9, lines.size)) {
                val cur = lines[k]
                if (cur.startsWith("Price:", ignoreCase = true) || cur.startsWith("Cena:", ignoreCase = true)) break
                val parsedT = parseAmPmOr24Time(cur)
                if (parsedT != null) {
                    if (depTime.isBlank()) depTime = parsedT
                    else if (arrTime.isBlank()) arrTime = parsedT
                    continue
                }
                if ("→" in cur || "->" in cur || "(RJ" in cur) continue
                if (cur.matches(Regex("""^\d{1,2}[A-Z]?$"""))) continue // platform number
                if (stopRegex.matches(cur) && cur.length in 2..45 && cur.any { it.isLetter() }) {
                    if (fromStation.isBlank()) fromStation = cur
                    else if (toStation.isBlank()) toStation = cur
                }
            }
        }

        if (fromStation.isBlank() && toStation.isBlank()) {
            val (f, t) = extractRoutePair(cleanPdf)
            fromStation = f
            toStation = t
        }

        val rjDirection = if ("zpáteční" in cleanPdf.lowercase() || "return ticket" in cleanPdf.lowercase()) {
            "Zpáteční"
        } else {
            "Jednosměrná"
        }

        return ParsedTicketData(
            carrier = TicketCarrier.REGIOJET,
            fromStation = fromStation,
            toStation = toStation,
            travelDate = travelDate,
            departureTime = depTime,
            arrivalTime = arrTime,
            trainOrLine = line,
            coachSeat = coachSeat,
            ticketClass = cls,
            direction = rjDirection,
            price = price,
            passengers = passengers,
            ticketCode = code
        )
    }

    private fun extractRoutePair(text: String): Pair<String, String> {
        if (text.isBlank()) return "" to ""
        // Look for "Station A -> Station B" or "Odkud: ... Kam: ..."
        Regex("""([A-ZÁČĎÉĚÍŇÓŘŠŤÚŮÝŽ][^\n→\-]{2,32})\s*(?:→|->|–)\s*([A-ZÁČĎÉĚÍŇÓŘŠŤÚŮÝŽ][^\n]{2,32})""").find(text)?.let {
            return it.groupValues[1].trim() to it.groupValues[2].trim()
        }
        val from = Regex("""(?i)(?:odkud|z\s+stanice|from)\s*[:\-]?\s*([^\n]{3,35})""").find(text)?.groupValues?.getOrNull(1)?.trim() ?: ""
        val to = Regex("""(?i)(?:kam|do\s+stanice|to)\s*[:\-]?\s*([^\n]{3,35})""").find(text)?.groupValues?.getOrNull(1)?.trim() ?: ""
        return from to to
    }

    /**
     * Lightweight pure-Kotlin PDF text extractor:
     * inflates FlateDecode streams, builds ToUnicode CMap tables (beginbfrange / beginbfchar),
     * and decodes both plain ASCII (...) and 2-byte CID-mapped (...) / <HEX> text operators.
     */
    private fun extractPdfText(file: File): String {
        return runCatching {
            val raw = file.readBytes()
            val latin = String(raw, StandardCharsets.ISO_8859_1)

            // Pass 1: inflate all FlateDecode streams and collect ToUnicode CMaps + BT content streams
            val gidToChar = HashMap<Int, Char>(256)
            val btStreams = mutableListOf<String>()
            var idx = 0
            while (idx < latin.length) {
                val streamStart = latin.indexOf("stream", idx)
                if (streamStart < 0) break
                val endStream = latin.indexOf("endstream", streamStart + 6)
                if (endStream < 0) break

                var dataStart = streamStart + 6
                if (dataStart < raw.size && raw[dataStart] == '\r'.code.toByte()) dataStart++
                if (dataStart < raw.size && raw[dataStart] == '\n'.code.toByte()) dataStart++
                val dataLen = (endStream - dataStart).coerceAtLeast(0)

                if (dataLen in 8..500_000) {
                    val inflated = runCatching {
                        val inf = Inflater()
                        inf.setInput(raw, dataStart, dataLen)
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(4096)
                        var total = 0
                        while (!inf.finished() && total < 250_000) {
                            val n = inf.inflate(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            total += n
                        }
                        inf.end()
                        out.toByteArray()
                    }.getOrNull()

                    if (inflated != null && inflated.isNotEmpty()) {
                        val s = String(inflated, StandardCharsets.ISO_8859_1)
                        if ("beginbfrange" in s || "beginbfchar" in s) {
                            Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""").findAll(s).forEach { m ->
                                val st = m.groupValues[1].toIntOrNull(16) ?: return@forEach
                                val en = m.groupValues[2].toIntOrNull(16) ?: return@forEach
                                val dst = m.groupValues[3].toIntOrNull(16) ?: return@forEach
                                if (en - st in 0..512) {
                                    for (g in st..en) gidToChar[g] = (dst + (g - st)).toChar()
                                }
                            }
                            Regex("""beginbfchar(.*?)endbfchar""", RegexOption.DOT_MATCHES_ALL).findAll(s).forEach { blk ->
                                Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""").findAll(blk.groupValues[1]).forEach { m ->
                                    val g = m.groupValues[1].toIntOrNull(16) ?: return@forEach
                                    val u = m.groupValues[2].toIntOrNull(16) ?: return@forEach
                                    gidToChar[g] = u.toChar()
                                }
                            }
                        }
                        if ("BT" in s && ("Tj" in s || "TJ" in s)) {
                            btStreams.add(s)
                        }
                    }
                }
                idx = endStream + 9
            }

            fun unescapePdfLiteral(lit: String): ByteArray {
                val out = ByteArrayOutputStream(lit.length)
                var i = 0
                while (i < lit.length) {
                    val ch = lit[i]
                    if (ch == '\\' && i + 1 < lit.length) {
                        when (val nx = lit[i + 1]) {
                            'n' -> { out.write(10); i += 2 }
                            'r' -> { out.write(13); i += 2 }
                            't' -> { out.write(9); i += 2 }
                            'b' -> { out.write(8); i += 2 }
                            'f' -> { out.write(12); i += 2 }
                            '(', ')', '\\' -> { out.write(nx.code); i += 2 }
                            in '0'..'7' -> {
                                var oct = nx.toString()
                                var j = i + 2
                                while (j < lit.length && oct.length < 3 && lit[j] in '0'..'7') {
                                    oct += lit[j]; j++
                                }
                                out.write(oct.toInt(8) and 0xFF)
                                i = j
                            }
                            else -> { out.write(nx.code); i += 2 }
                        }
                    } else {
                        out.write(ch.code and 0xFF)
                        i++
                    }
                }
                return out.toByteArray()
            }

            val sb = StringBuilder()
            for (content in btStreams) {
                var i = 0
                val n = content.length
                while (i < n && sb.length < 24000) {
                    if (content[i] == '(') {
                        var depth = 1
                        var j = i + 1
                        while (j < n && depth > 0) {
                            if (content[j] == '\\') { j += 2; continue }
                            if (content[j] == '(') depth++
                            else if (content[j] == ')') depth--
                            j++
                        }
                        val lit = content.substring(i + 1, (j - 1).coerceAtLeast(i + 1))
                        val bs = unescapePdfLiteral(lit)
                        var appended = false
                        if (gidToChar.isNotEmpty() && bs.size >= 2 && bs.size % 2 == 0) {
                            val mapped = StringBuilder(bs.size / 2)
                            for (k in 0 until bs.size step 2) {
                                val gid = ((bs[k].toInt() and 0xFF) shl 8) or (bs[k + 1].toInt() and 0xFF)
                                gidToChar[gid]?.let { mapped.append(it) }
                            }
                            if (mapped.length >= bs.size / 4) {
                                val clean = mapped.toString().replace('\u00A0', ' ').trim()
                                if (clean.isNotBlank()) sb.append(clean).append('\n')
                                appended = true
                            }
                        }
                        if (!appended) {
                            val txt = String(bs, StandardCharsets.UTF_8).replace('\u00A0', ' ').trim()
                            if (txt.length >= 2 && txt.any { it.isLetterOrDigit() }) {
                                sb.append(txt).append('\n')
                            }
                        }
                        i = j
                    } else if (content[i] == '<' && i + 1 < n && content[i + 1] != '<') {
                        val j = content.indexOf('>', i + 1)
                        if (j > i) {
                            val hx = content.substring(i + 1, j).filter { !it.isWhitespace() }
                            if (gidToChar.isNotEmpty() && hx.length >= 4 && hx.length % 4 == 0 && hx.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                                val mapped = StringBuilder(hx.length / 4)
                                for (k in 0 until hx.length step 4) {
                                    val gid = hx.substring(k, k + 4).toInt(16)
                                    gidToChar[gid]?.let { mapped.append(it) }
                                }
                                val clean = mapped.toString().replace('\u00A0', ' ').trim()
                                if (clean.isNotBlank()) sb.append(clean).append('\n')
                            }
                            i = j + 1
                        } else i++
                    } else {
                        i++
                    }
                }
            }
            sb.toString()
        }.getOrDefault("")
    }

    private fun detectCarrier(fileName: String, combinedText: String, barcodeText: String, rics: String?): TicketCarrier {
        if (rics == "1154") return TicketCarrier.CD
        val low = "$fileName\n$combinedText\n$barcodeText".lowercase()
        return when {
            "flixbus" in low || "flixtrain" in low || "flix.com" in low -> TicketCarrier.FLIXBUS
            "regiojet" in low || "student agency" in low || "studentagency" in low -> TicketCarrier.REGIOJET
            "české dráhy" in low || "ceske drahy" in low || "můj vlak" in low || "mujvlak" in low || "cd.cz" in low -> TicketCarrier.CD
            "iredo" in low || "oredo" in low || "pid" in low || "lítačka" in low || "litacka" in low -> TicketCarrier.IREDO
            else -> TicketCarrier.detectFromName(fileName)
        }
    }
}

