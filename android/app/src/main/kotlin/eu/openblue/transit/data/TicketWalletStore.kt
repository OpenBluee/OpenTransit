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
    val subtitle: String,
    val travelDate: String,
    val fileName: String,
    val mimeType: String,
    val addedAtMs: Long
) {
    val isPdf: Boolean
        get() = mimeType.contains("pdf", ignoreCase = true) || fileName.endsWith(".pdf", ignoreCase = true)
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
                    subtitle = o.optString("subtitle", ""),
                    travelDate = o.optString("travelDate", ""),
                    fileName = o.getString("fileName"),
                    mimeType = o.optString("mimeType", "application/pdf"),
                    addedAtMs = o.optLong("addedAtMs", System.currentTimeMillis())
                )
                if (fileFor(context, t).exists()) {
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
                if (c.moveToFirst()) {
                    name = c.getString(0) ?: ""
                }
            }
        }
        if (name.isBlank()) {
            name = uri.lastPathSegment?.substringAfterLast('/') ?: "Jízdenka"
        }
        return name to mime
    }

    fun importTicket(
        context: Context,
        uri: Uri,
        carrier: TicketCarrier,
        title: String,
        subtitle: String,
        travelDate: String
    ): StoredTicket? {
        ensureLoaded(context)
        val (rawName, resolvedMime) = resolveDisplayName(context, uri)
        val isPdf = resolvedMime.contains("pdf", ignoreCase = true) || rawName.endsWith(".pdf", ignoreCase = true)
        val ext = if (isPdf) "pdf" else "img"
        val id = UUID.randomUUID().toString()
        val storedFileName = "$id.$ext"
        val dest = File(dir(context), storedFileName)

        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
        }.isSuccess
        if (!copied || !dest.exists() || dest.length() == 0L) {
            runCatching { dest.delete() }
            return null
        }

        val cleanTitle = title.trim().ifBlank {
            rawName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim().ifBlank { carrier.labelCs }
        }
        val ticket = StoredTicket(
            id = id,
            carrier = carrier,
            title = cleanTitle,
            subtitle = subtitle.trim(),
            travelDate = travelDate.trim(),
            fileName = storedFileName,
            mimeType = if (isPdf) "application/pdf" else resolvedMime.ifBlank { "image/*" },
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
        runCatching { fileFor(context, t).delete() }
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
                        put("subtitle", t.subtitle)
                        put("travelDate", t.travelDate)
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

