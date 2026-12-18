package eu.openblue.transit.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import eu.openblue.transit.MainActivity
import eu.openblue.transit.R
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.ui.theme.AppLang
import eu.openblue.transit.ui.theme.trStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

class NextDepartureWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        AppLang.init(context)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val (stopIdx, stopName) = resolvePinnedStop(context)
                val lines = if (stopIdx != null) {
                    runCatching {
                        val api = OpenTransitApi()
                        val board = api.getStopDepartures(stopIdx, null, 3)
                        board.departures.take(3).map { d ->
                            val line = d.routeShortName.ifBlank { d.shortName }.ifBlank { d.line }
                            val delayStr = d.liveDelaySeconds?.let { sec ->
                                val m = (sec / 60.0).roundToInt()
                                if (m >= 1) " (+${m}m)" else ""
                            } ?: ""
                            val inStr = if (d.inMinutes <= 0) trStatic("teď", "now") else trStatic("za ${d.inMinutes} min", "in ${d.inMinutes} min")
                            "${d.departureTime}$delayStr  $line → ${d.headsign.ifBlank { "?" }}  ($inStr)"
                        }
                    }.getOrElse { listOf(trStatic("Nepodařilo se načíst odjezdy", "Failed to load departures")) }
                } else {
                    listOf(trStatic("Nastav zastávku Domů v OpenTransit", "Set Home stop in OpenTransit"))
                }

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_next_departure)
                    views.setTextViewText(R.id.widget_stop_name, stopName ?: trStatic("OpenTransit • Odjezdy", "OpenTransit • Departures"))
                    views.setTextViewText(R.id.widget_line_1, lines.getOrElse(0) { trStatic("Žádné blízké odjezdy", "No upcoming departures") })
                    views.setTextViewText(R.id.widget_line_2, lines.getOrElse(1) { "" })
                    views.setTextViewText(R.id.widget_line_3, lines.getOrElse(2) { "" })

                    val openIntent = Intent(context, MainActivity::class.java)
                    val openPi = PendingIntent.getActivity(
                        context, 0, openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(R.id.widget_root, openPi)

                    val refreshIntent = Intent(context, NextDepartureWidgetProvider::class.java).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, appWidgetIds)
                    }
                    val refreshPi = PendingIntent.getBroadcast(
                        context, 1, refreshIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPi)

                    appWidgetManager.updateAppWidget(id, views)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun resolvePinnedStop(context: Context): Pair<Long?, String?> {
        val prefs = context.getSharedPreferences("opentransit_prefs", Context.MODE_PRIVATE)
        prefs.getString("home_stop", null)?.let { raw ->
            runCatching {
                val o = JSONObject(raw)
                return o.getLong("index") to o.getString("name")
            }
        }
        prefs.getString("recent_routes", null)?.let { raw ->
            runCatching {
                val arr = JSONArray(raw)
                if (arr.length() > 0) {
                    val o = arr.getJSONObject(0)
                    return o.getLong("fromIndex") to o.getString("fromName")
                }
            }
        }
        return null to null
    }

    companion object {
        fun requestUpdate(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, NextDepartureWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val intent = Intent(context, NextDepartureWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }
    }
}

