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
import com.google.zxing.common.HybridBinarizer
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.EnumMap
import java.util.zip.Inflater

data class ParsedTicketData(
    val carrier: TicketCarrier,
    val fromStation: String = "",
    val toStation: String = "",
    val travelDate: String = "",
    val departureTime: String = "",
    val arrivalTime: String = "",
    val trainOrLine: String = "",
    val coachSeat: String = "",
    val ticketClass: String = "",
    val ticketCode: String = "",
    val passengerName: String = "",
    val barcodeFormat: String = "",      // "AZTEC" | "QR_CODE" | "DATA_MATRIX" | "PDF_417" | ""
    val barcodeText: String = "",        // decoded text (ISO-8859-1 safe for re-encoding)
    val barcodeRawB64: String = "",      // raw bytes base64 if binary (UIC 918.3 Aztec)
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

        // 4) Parse UIC 918.3 / 918.9 rail ticket (ČD, ZSSK, DB, ÖBB, SBB...)
        val uicParsed = parseUic918(rawBytes ?: barcodeText.toByteArray(StandardCharsets.ISO_8859_1))

        // 5) Combine UIC + QR text + PDF text + filename heuristics
        val combinedText = buildString {
            if (uicParsed != null) append(uicParsed.rawText).append('\n')
            if (barcodeText.isNotBlank() && !barcodeText.startsWith("#UT")) append(barcodeText).append('\n')
            if (pdfText.isNotBlank()) append(pdfText)
        }

        val carrier = detectCarrier(originalFileName, combinedText, barcodeText, uicParsed?.ricsCode)
        var fromStation = uicParsed?.fromStation.orEmpty()
        var toStation = uicParsed?.toStation.orEmpty()
        var travelDate = uicParsed?.travelDate.orEmpty()
        var depTime = uicParsed?.departureTime.orEmpty()
        var arrTime = uicParsed?.arrivalTime.orEmpty()
        var trainOrLine = uicParsed?.trainOrLine.orEmpty()
        var coachSeat = uicParsed?.coachSeat.orEmpty()
        var ticketClass = uicParsed?.ticketClass.orEmpty()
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
            trainOrLine = trainOrLine.trim(),
            coachSeat = coachSeat.trim(),
            ticketClass = ticketClass.trim(),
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
        val payload = if (format == BarcodeFormat.AZTEC && rawB64.isNotBlank()) {
            // Re-encode exact ISO-8859-1 byte stream so UIC 918.3 signature remains valid!
            val bytes = runCatching { Base64.decode(rawB64, Base64.DEFAULT) }.getOrNull()
            if (bytes != null) String(bytes, StandardCharsets.ISO_8859_1) else text
        } else {
            text
        }
        if (payload.isBlank()) return null

        return runCatching {
            val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
                put(EncodeHintType.CHARACTER_SET, if (format == BarcodeFormat.AZTEC) "ISO-8859-1" else "UTF-8")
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
        return null
    }

    private fun tryDecodeSingle(reader: MultiFormatReader, bmp: Bitmap): Result? {
        return runCatching {
            val w = bmp.width
            val h = bmp.height
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binary = BinaryBitmap(HybridBinarizer(source))
            reader.decodeWithState(binary)
        }.getOrNull()
    }

    private fun extractExactPayloadBytes(res: Result?): ByteArray? {
        if (res == null) return null
        val text = res.text ?: return res.rawBytes
        // For UIC 918.3 Aztec codes, ISO-8859-1 bytes of res.text contain the exact decoded byte stream (#UT01...)
        if (text.startsWith("#UT")) {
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
        val trainOrLine: String = "",
        val coachSeat: String = "",
        val ticketClass: String = "",
        val ticketCode: String = "",
        val passengerName: String = "",
        val rawText: String = ""
    )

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
        var passengerName = ""

        // Parse U_HEAD block (version 01): starts with "U_HEAD01" + 4-digit len + 4-digit RICS + 20-char ticket key
        val headIdx = textUtf8.indexOf("U_HEAD")
        if (headIdx >= 0 && headIdx + 36 <= textUtf8.length) {
            ticketCode = textUtf8.substring(headIdx + 16, minOf(headIdx + 36, textUtf8.length)).trim()
        }

        // Parse U_TLAY text fields (standardized RCT2 layout used by ČD / DB / ÖBB / ZSSK)
        val tlayIdx = textUtf8.indexOf("U_TLAY")
        val tlayStrings = mutableListOf<String>()
        if (tlayIdx >= 0) {
            val sub = textUtf8.substring(tlayIdx)
            // Extract readable field chunks from U_TLAY (format: 2-digit line, 2-digit col, 2-digit h, 2-digit w, 1-digit fmt, 4-digit len, text)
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
                        // Standard RCT2 coordinates:
                        // Line 6, col 1..20 = Departure date / time; col 18..40 = From station; col 52..72 = To station
                        when {
                            line in 5..7 && col in 15..42 && fromStation.isBlank() && value.length >= 2 && !value.all { it.isDigit() || it == '.' || it == ':' } ->
                                fromStation = value
                            line in 5..7 && col >= 45 && toStation.isBlank() && value.length >= 2 && !value.all { it.isDigit() || it == '.' || it == ':' } ->
                                toStation = value
                            line == 0 && col >= 40 && passengerName.isBlank() && value.length >= 3 ->
                                passengerName = value
                            value == "1" || value == "2" -> if (line in 5..8 && col >= 60 && ticketClass.isBlank()) ticketClass = "$value. třída"
                        }
                    }
                    pos = dataStart + len
                } else {
                    pos = m.range.last + 1
                }
            }
        }

        val joined = (tlayStrings.joinToString("\n") + "\n" + textUtf8.filter { it == '\n' || it.code in 32..126 || it.code >= 160 })

        Regex("""\b(\d{1,2}\.\d{1,2}\.20\d{2})\b""").find(joined)?.let { travelDate = it.groupValues[1] }
        val times = Regex("""\b([01]?\d|2[0-3]):[0-5]\d\b""").findAll(joined).map { it.value }.distinct().toList()
        if (times.isNotEmpty()) depTime = times[0]
        if (times.size >= 2) arrTime = times[1]
        Regex("""\b(SC|EC|IC|Ex|RJ|Rx|R|Sp|Os|REX|EN|NJ)\s?\d{1,5}\b""").find(joined)?.let { trainOrLine = it.value.trim() }

        return UicInfo(
            ricsCode = rics,
            fromStation = fromStation,
            toStation = toStation,
            travelDate = travelDate,
            departureTime = depTime,
            arrivalTime = arrTime,
            trainOrLine = trainOrLine,
            coachSeat = coachSeat,
            ticketClass = ticketClass,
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
            ticketCode = code
        )
    }

    private fun parseRegioJetText(qrText: String, pdfText: String): ParsedTicketData {
        val all = "$qrText\n$pdfText"
        var code = ""
        if (qrText.trim().matches(Regex("""^\d{8,12}$"""))) {
            code = qrText.trim()
        } else {
            Regex("""\b(\d{10})\b""").find(all)?.let { code = it.groupValues[1] }
        }
        var cls = ""
        Regex("""(?i)\b(Low cost|Standard|Relax|Business|Astra)\b""").find(all)?.let { cls = it.groupValues[1] }
        var line = ""
        Regex("""\b(RJ\s?\d{3,4})\b""").find(all)?.let { line = it.groupValues[1] }
        val (from, to) = extractRoutePair(pdfText)
        return ParsedTicketData(
            carrier = TicketCarrier.REGIOJET,
            fromStation = from,
            toStation = to,
            trainOrLine = line,
            ticketClass = cls,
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
     * Lightweight pure-Kotlin PDF text extractor (inflates FlateDecode streams and reads Tj/TJ string literals).
     */
    private fun extractPdfText(file: File): String {
        return runCatching {
            val raw = file.readBytes()
            val latin = String(raw, StandardCharsets.ISO_8859_1)
            val sb = StringBuilder()

            fun collectTextOps(content: String) {
                Regex("""\(([^()\\]{2,120})\)""").findAll(content).forEach { m ->
                    val s = m.groupValues[1].trim()
                    if (s.length >= 2 && s.any { it.isLetterOrDigit() }) {
                        sb.append(s).append('\n')
                    }
                }
            }

            // Decompress FlateDecode streams
            var idx = 0
            while (idx < latin.length && sb.length < 16000) {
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
                        while (!inf.finished() && total < 200_000) {
                            val n = inf.inflate(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            total += n
                        }
                        inf.end()
                        out.toByteArray()
                    }.getOrNull()

                    if (inflated != null && inflated.isNotEmpty()) {
                        val s = String(inflated, StandardCharsets.UTF_8)
                        if ("BT" in s && ("Tj" in s || "TJ" in s)) {
                            collectTextOps(s)
                        }
                    }
                }
                idx = endStream + 9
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

