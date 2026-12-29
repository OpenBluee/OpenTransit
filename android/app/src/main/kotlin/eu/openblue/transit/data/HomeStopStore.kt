package eu.openblue.transit.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SavedHomeStop(
    val stopIndex: Long,
    val stopName: String,
    val country: String
)

data class LastTripHomeResult(
    val boardingStop: String,
    val destinationStop: String,
    val departureTime: String,
    val arrivalTime: String,
    val leaveByTime: String,
    val walkMeters: Int,
    val walkMinutes: Int,
    val durationMinutes: Int,
    val transfers: Int,
    val lines: List<String>
)

object HomeStopStore {
    private const val PREFS = "opentransit_home_stop"

    fun load(context: Context): SavedHomeStop? {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val idx = sp.getLong("index", -1L)
        val name = sp.getString("name", null)
        val cc = sp.getString("country", "cz") ?: "cz"
        if (idx < 0 || name.isNullOrBlank()) return null
        return SavedHomeStop(idx, name, cc)
    }

    fun save(context: Context, stop: SavedHomeStop) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("index", stop.stopIndex)
            .putString("name", stop.stopName)
            .putString("country", stop.country)
            .apply()
    }
}

/**
 * Queues PDF / QR image Uris shared to OpenTransit via Android Share Sheet or "Open with".
 */
object SharedTicketBus {
    private val _pendingUri = MutableStateFlow<Uri?>(null)
    val pendingUri: StateFlow<Uri?> = _pendingUri.asStateFlow()

    fun offer(uri: Uri) {
        _pendingUri.value = uri
    }

    fun consume(): Uri? {
        val u = _pendingUri.value
        _pendingUri.value = null
        return u
    }
}

