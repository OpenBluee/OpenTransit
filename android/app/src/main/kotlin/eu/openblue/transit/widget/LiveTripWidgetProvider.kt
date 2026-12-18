package eu.openblue.transit.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import eu.openblue.transit.MainActivity
import eu.openblue.transit.R
import eu.openblue.transit.service.LiveTrackingStatus
import eu.openblue.transit.service.TrackedStop
import eu.openblue.transit.service.TrackedTripPayload
import eu.openblue.transit.service.TripTrackingController
import eu.openblue.transit.service.TripTrackingService
import eu.openblue.transit.ui.theme.AppLang
import eu.openblue.transit.ui.theme.trStatic
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class LiveTripWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        AppLang.init(context)
        val active = TripTrackingController.activeTrip.value
        val status = TripTrackingController.status.value
        if (active != null) {
            updateIds(context, appWidgetManager, appWidgetIds, active, status, System.currentTimeMillis())
        } else {
            clearIds(context, appWidgetManager, appWidgetIds)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        AppLang.init(context)
        val active = TripTrackingController.activeTrip.value
        val status = TripTrackingController.status.value
        if (active != null) {
            updateIds(context, appWidgetManager, intArrayOf(appWidgetId), active, status, System.currentTimeMillis())
        } else {
            clearIds(context, appWidgetManager, intArrayOf(appWidgetId))
        }
    }

    companion object {
        @Volatile
        private var lastPushMs = 0L

        fun updateAll(
            context: Context,
            payload: TrackedTripPayload,
            status: LiveTrackingStatus,
            nowMs: Long,
            force: Boolean = false
        ) {
            if (!force && nowMs - lastPushMs < 850L) return
            AppLang.init(context)
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, LiveTripWidgetProvider::class.java))
            if (ids.isEmpty()) return
            lastPushMs = nowMs
            updateIds(context, mgr, ids, payload, status, nowMs)
        }

        fun clearAll(context: Context) {
            AppLang.init(context)
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, LiveTripWidgetProvider::class.java))
            if (ids.isEmpty()) return
            lastPushMs = 0L
            clearIds(context, mgr, ids)
        }

        private fun clearIds(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val openPi = buildOpenAppPi(context)
            for (id in ids) {
                val views = RemoteViews(context.packageName, R.layout.widget_live_trip)
                views.setViewVisibility(R.id.live_active_container, View.GONE)
                views.setViewVisibility(R.id.live_idle_container, View.VISIBLE)
                views.setTextViewText(R.id.live_open_btn, trStatic("Otevřít OpenTransit", "Open OpenTransit"))
                views.setOnClickPendingIntent(R.id.live_widget_root, openPi)
                views.setOnClickPendingIntent(R.id.live_open_btn, openPi)
                mgr.updateAppWidget(id, views)
            }
        }

        private fun computeMaxStopsForWidget(mgr: AppWidgetManager, widgetId: Int, showBoardedBtn: Boolean): Int {
            val opts = mgr.getAppWidgetOptions(widgetId)
            val minH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 160)
            val maxH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minH)
            // Portrait uses maxH on many launchers, landscape uses minH; use the larger portrait height when reasonable
            val effectiveH = if (maxH > minH && maxH <= 900) maxH else minH
            val reservedDp = if (showBoardedBtn) 154 else 124
            val availDp = (effectiveH - reservedDp).coerceAtLeast(24)
            return (availDp / 27).coerceIn(1, 12)
        }

        private fun updateIds(
            context: Context,
            mgr: AppWidgetManager,
            ids: IntArray,
            payload: TrackedTripPayload,
            status: LiveTrackingStatus,
            nowMs: Long
        ) {
            val delaySec = status.delaySeconds
            val delayMs = (delaySec ?: 0) * 1000L
            val stops = if (payload.rideStops.size >= 2) payload.rideStops else listOf(payload.boardingStop, payload.alightingStop)
            val boardingMs = payload.boardingStop.epochMs + delayMs
            val alightingMs = payload.alightingStop.epochMs + delayMs

            val reachedFinal = (status.lastReachedStopIdx >= stops.lastIndex) ||
                (status.activeGeofenceStopIdx == stops.lastIndex) ||
                (!status.gpsActive && nowMs >= alightingMs)

            val effectivelyBoarded = status.isBoarded || (!status.gpsActive && nowMs >= boardingMs)
            val showBoardedBtn = !effectivelyBoarded && !reachedFinal

            val delayMin = delaySec?.let { (it / 60.0).roundToInt() } ?: 0
            val (phaseText, pillBg, pillColor) = when {
                reachedFinal -> Triple(trStatic("V CÍLI", "ARRIVED"), R.drawable.widget_pill_green, Color.parseColor("#FF4ADE80"))
                !effectivelyBoarded && nowMs > boardingMs -> Triple(trStatic("ČEKÁM", "WAITING"), R.drawable.widget_pill_amber, Color.parseColor("#FFFBBF24"))
                !effectivelyBoarded -> Triple(
                    if (delayMin >= 1) trStatic("PŘÍJEZD +${delayMin}m", "ARRIVAL +${delayMin}m") else trStatic("PŘÍJEZD", "ARRIVAL"),
                    if (delayMin >= 1) R.drawable.widget_pill_amber else R.drawable.widget_pill_blue,
                    if (delayMin >= 1) Color.parseColor("#FFFBBF24") else Color.parseColor("#FF7DD3FC")
                )
                delayMin >= 1 -> Triple("+${delayMin} min", R.drawable.widget_pill_amber, Color.parseColor("#FFFBBF24"))
                delayMin <= -1 -> Triple("${delayMin} min", R.drawable.widget_pill_blue, Color.parseColor("#FF7DD3FC"))
                else -> Triple(trStatic("VČAS", "ON TIME"), R.drawable.widget_pill_green, Color.parseColor("#FF4ADE80"))
            }

            val subinfo = buildString {
                if (payload.agencyName.isNotBlank()) append(payload.agencyName)
                if (status.gpsActive) {
                    if (isNotEmpty()) append(" • ")
                    append(if (status.isBoarded) trStatic("GPS: nastoupeno", "GPS: on board") else trStatic("GPS: čekám na nástup", "GPS: waiting to board"))
                }
                if (delaySec != null && delaySec != 0) {
                    if (isNotEmpty()) append(" • ")
                    val sign = if (delaySec > 0) "+" else "-"
                    val absSec = abs(delaySec)
                    append(trStatic("zpoždění $sign${absSec / 60}m ${absSec % 60}s", "delay $sign${absSec / 60}m ${absSec % 60}s"))
                }
            }

            val nextIdx: Int
            val countdownText: String
            val captionText: String
            val countdownColor: Int

            when {
                !effectivelyBoarded -> {
                    nextIdx = 0
                    if (nowMs <= boardingMs) {
                        val sec = ((boardingMs - nowMs) / 1000L).coerceAtLeast(0L)
                        countdownText = fmtCountdown(sec)
                        captionText = trStatic("do příjezdu na nástup", "until boarding arrival")
                        countdownColor = if (sec <= 60L) Color.parseColor("#FFFBBF24") else Color.parseColor("#FF0099FF")
                    } else {
                        val late = ((nowMs - boardingMs) / 1000L).coerceAtLeast(0L)
                        countdownText = "+${fmtCountdown(late)}"
                        captionText = trStatic("po plánovaném odjezdu", "past scheduled departure")
                        countdownColor = Color.parseColor("#FFFBBF24")
                    }
                }
                reachedFinal -> {
                    nextIdx = stops.lastIndex
                    countdownText = "00:00"
                    captionText = trStatic("Jste v cílové zastávce", "You have arrived at your destination")
                    countdownColor = Color.parseColor("#FF4ADE80")
                }
                status.activeGeofenceStopIdx in 0 until stops.lastIndex -> {
                    val curIdx = status.activeGeofenceStopIdx
                    nextIdx = (curIdx + 1).coerceAtMost(stops.lastIndex)
                    val targetMs = stops[curIdx].epochMs + delayMs
                    val diff = abs(targetMs - nowMs) / 1000L
                    countdownText = if (nowMs <= targetMs) fmtCountdown(diff) else "+${fmtCountdown(diff)}"
                    captionText = trStatic("na zastávce ${stops[curIdx].name}", "at stop ${stops[curIdx].name}")
                    countdownColor = Color.parseColor("#FF4ADE80")
                }
                else -> {
                    nextIdx = if (status.gpsActive) {
                        (status.lastReachedStopIdx + 1).coerceIn(1, stops.lastIndex)
                    } else {
                        val idx = stops.indexOfFirst { (it.epochMs + delayMs) > nowMs }
                        if (idx < 0) stops.lastIndex else idx.coerceAtLeast(1)
                    }
                    val targetMs = stops[nextIdx].epochMs + delayMs
                    if (nowMs <= targetMs) {
                        val sec = ((targetMs - nowMs) / 1000L).coerceAtLeast(0L)
                        countdownText = fmtCountdown(sec)
                        captionText = if (nextIdx == stops.lastIndex) trStatic("do výstupu", "until alighting") else trStatic("do další zastávky", "until next stop")
                        countdownColor = if (sec <= 45L) Color.parseColor("#FF4ADE80") else Color.parseColor("#FF0099FF")
                    } else {
                        val late = ((nowMs - targetMs) / 1000L).coerceAtLeast(0L)
                        countdownText = "+${fmtCountdown(late)}"
                        captionText = trStatic("čekám na zastávku", "waiting for stop")
                        countdownColor = Color.parseColor("#FFFBBF24")
                    }
                }
            }

            val totalDur = (alightingMs - boardingMs).coerceAtLeast(60_000L)
            val elapsed = (nowMs - boardingMs).coerceIn(0L, totalDur)
            val progressPct = if (!effectivelyBoarded) 0 else if (reachedFinal) 100 else ((elapsed * 100L) / totalDur).toInt().coerceIn(2, 99)
            val remTotalMin = ((alightingMs - nowMs + 59_999L) / 60_000L).toInt().coerceAtLeast(0)
            val stopsLeft = (stops.lastIndex - nextIdx + 1).coerceAtLeast(0)
            val totalText = if (reachedFinal) trStatic("Dokončeno", "Completed") else trStatic("do cíle $remTotalMin min • $stopsLeft zast.", "$remTotalMin min to end • $stopsLeft stops")

            val openPi = buildOpenAppPi(context)
            val stopPi = PendingIntent.getService(
                context,
                91,
                Intent(context, TripTrackingService::class.java).apply { action = TripTrackingService.ACTION_STOP },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val boardedPi = PendingIntent.getService(
                context,
                92,
                Intent(context, TripTrackingService::class.java).apply { action = TripTrackingService.ACTION_BOARDED },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            for (id in ids) {
                val maxStops = computeMaxStopsForWidget(mgr, id, showBoardedBtn)
                val shownIndices = buildShownStopIndices(nextIdx, stops.lastIndex, maxStops)

                val views = RemoteViews(context.packageName, R.layout.widget_live_trip)
                views.setViewVisibility(R.id.live_active_container, View.VISIBLE)
                views.setViewVisibility(R.id.live_idle_container, View.GONE)

                views.setTextViewText(R.id.live_line_badge, payload.lineLabel)
                views.setTextViewText(
                    R.id.live_headsign,
                    if (payload.headsign.isNotBlank()) trStatic("směr ${payload.headsign}", "towards ${payload.headsign}") else payload.agencyName
                )
                views.setTextViewText(R.id.live_phase_pill, phaseText)
                views.setInt(R.id.live_phase_pill, "setBackgroundResource", pillBg)
                views.setTextColor(R.id.live_phase_pill, pillColor)

                views.setTextViewText(R.id.live_subinfo, subinfo)
                views.setViewVisibility(R.id.live_subinfo, if (subinfo.isNotBlank()) View.VISIBLE else View.GONE)

                views.setTextViewText(R.id.live_countdown, countdownText)
                views.setTextColor(R.id.live_countdown, countdownColor)
                views.setTextViewText(R.id.live_countdown_caption, captionText)
                views.setTextViewText(R.id.live_remaining_total, totalText)
                views.setProgressBar(R.id.live_progress, 100, progressPct, false)

                views.setViewVisibility(R.id.live_boarded_btn, if (showBoardedBtn) View.VISIBLE else View.GONE)
                views.setTextViewText(R.id.live_boarded_btn, trStatic("Už jedu (nastoupil jsem)", "Already on board"))
                views.setOnClickPendingIntent(R.id.live_boarded_btn, boardedPi)

                views.removeAllViews(R.id.live_stops_container)
                shownIndices.forEachIndexed { rowPos, stopIdx ->
                    val s = stops[stopIdx]
                    val isFirst = rowPos == 0
                    val isLast = stopIdx == stops.lastIndex
                    val row = RemoteViews(context.packageName, R.layout.widget_live_stop_row)

                    row.setViewVisibility(R.id.stop_row_rail, if (isFirst) View.GONE else View.VISIBLE)
                    row.setInt(
                        R.id.stop_row_rail,
                        "setBackgroundColor",
                        if (rowPos == 1) Color.parseColor("#800099FF") else Color.parseColor("#FF334155")
                    )

                    row.setTextViewText(R.id.stop_row_time, fmtStopTime(s, delayMs))
                    row.setTextColor(
                        R.id.stop_row_time,
                        when {
                            isFirst -> Color.parseColor("#FFF8FAFC")
                            isLast -> Color.parseColor("#FFCBD5E1")
                            else -> Color.parseColor("#FF94A3B8")
                        }
                    )

                    row.setImageViewResource(
                        R.id.stop_row_dot,
                        when {
                            isFirst -> R.drawable.widget_dot_active
                            isLast -> R.drawable.widget_dot_end
                            else -> R.drawable.widget_dot_mid
                        }
                    )

                    row.setTextViewText(R.id.stop_row_name, s.name)
                    row.setTextColor(
                        R.id.stop_row_name,
                        when {
                            isFirst -> Color.parseColor("#FFF8FAFC")
                            isLast -> Color.parseColor("#FFE2E8F0")
                            else -> Color.parseColor("#FFCBD5E1")
                        }
                    )

                    if (s.platformCode.isNotBlank()) {
                        row.setViewVisibility(R.id.stop_row_platform, View.VISIBLE)
                        row.setTextViewText(R.id.stop_row_platform, s.platformCode)
                    } else {
                        row.setViewVisibility(R.id.stop_row_platform, View.GONE)
                    }

                    val tag = when {
                        isFirst && !effectivelyBoarded -> trStatic("Nástup", "Board")
                        isLast -> trStatic("Cíl", "End")
                        isFirst -> trStatic("Další", "Next")
                        else -> null
                    }
                    if (tag != null) {
                        row.setViewVisibility(R.id.stop_row_tag, View.VISIBLE)
                        row.setTextViewText(R.id.stop_row_tag, tag)
                        row.setInt(
                            R.id.stop_row_tag,
                            "setBackgroundResource",
                            if (isFirst) R.drawable.widget_pill_blue else R.drawable.widget_line_badge
                        )
                        row.setTextColor(
                            R.id.stop_row_tag,
                            if (isFirst) Color.parseColor("#FF7DD3FC") else Color.parseColor("#FFE2E8F0")
                        )
                    } else {
                        row.setViewVisibility(R.id.stop_row_tag, View.GONE)
                    }

                    views.addView(R.id.live_stops_container, row)
                }

                views.setOnClickPendingIntent(R.id.live_widget_root, openPi)
                views.setOnClickPendingIntent(R.id.live_stop_btn, stopPi)
                mgr.updateAppWidget(id, views)
            }
        }

        private fun buildShownStopIndices(nextIdx: Int, lastIdx: Int, maxStops: Int): List<Int> {
            val remaining = (lastIdx - nextIdx + 1).coerceAtLeast(1)
            if (remaining <= maxStops) {
                return (nextIdx..lastIdx).toList()
            }
            if (maxStops <= 1) return listOf(nextIdx)
            // Show next (maxStops - 1) consecutive stops + always anchor the final destination at the bottom
            val list = ArrayList<Int>(maxStops)
            for (i in 0 until (maxStops - 1)) {
                list.add(nextIdx + i)
            }
            list.add(lastIdx)
            return list
        }

        private fun fmtStopTime(stop: TrackedStop, delayMs: Long): String {
            if (delayMs == 0L || stop.epochMs <= 0L) return stop.timeText.take(5)
            val fmt = SimpleDateFormat("HH:mm", Locale.US)
            return fmt.format(Date(stop.epochMs + delayMs))
        }

        private fun fmtCountdown(sec: Long): String {
            val h = sec / 3600L
            val m = (sec % 3600L) / 60L
            val s = sec % 60L
            return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
            else String.format(Locale.US, "%02d:%02d", m, s)
        }

        private fun buildOpenAppPi(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(
                context, 90, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
