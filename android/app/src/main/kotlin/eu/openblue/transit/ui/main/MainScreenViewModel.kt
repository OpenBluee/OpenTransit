package eu.openblue.transit.ui.main

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eu.openblue.transit.data.AgeProfile
import eu.openblue.transit.data.AppVersionInfo
import eu.openblue.transit.data.DepartureBoardResponse
import eu.openblue.transit.data.IredoZonePolygon
import eu.openblue.transit.data.JourneyItem
import eu.openblue.transit.data.LegItem
import eu.openblue.transit.data.MetroLineItem
import eu.openblue.transit.data.NearbyStopItem
import eu.openblue.transit.data.OfflineLocalInfo
import eu.openblue.transit.data.OfflineTimetableEngine
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.PidZonePolygon
import eu.openblue.transit.data.RecentRoute
import eu.openblue.transit.data.RegioJetQuery
import eu.openblue.transit.data.RoutesResponse
import eu.openblue.transit.data.SimpleZonePolygon
import eu.openblue.transit.data.StopItem
import eu.openblue.transit.data.SystemKey
import eu.openblue.transit.data.TripInfo
import eu.openblue.transit.data.TripStopItem
import eu.openblue.transit.service.AppUpdater
import eu.openblue.transit.ui.theme.AppLang
import eu.openblue.transit.ui.theme.trStatic
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ActiveTripDetail(
    val leg: LegItem,
    val baseDateStr: String
)

data class MapOverlayData(
    val iredoZones: List<IredoZonePolygon> = emptyList(),
    val pidZones: List<PidZonePolygon> = emptyList(),
    val idsJmkZones: List<SimpleZonePolygon> = emptyList(),
    val idolZones: List<SimpleZonePolygon> = emptyList(),
    val metroLines: List<MetroLineItem> = emptyList()
)

data class ViaSlot(
    val id: Long,
    val query: String = "",
    val selectedStop: StopItem? = null,
    val suggestions: List<StopItem> = emptyList()
)

data class MainUiState(
    val serverStatus: String = trStatic("Načítám data…", "Loading data…"),
    val isOffline: Boolean = false,
    val fromQuery: String = "",
    val toQuery: String = "",
    val selectedFrom: StopItem? = null,
    val selectedTo: StopItem? = null,
    val viaSlots: List<ViaSlot> = emptyList(),
    val fromSuggestions: List<StopItem> = emptyList(),
    val toSuggestions: List<StopItem> = emptyList(),
    val mode: String = "depart",
    val departureIso: String = currentLocalIso(),
    val ageProfile: AgeProfile = AgeProfile.ADULT,
    val count: Int = 3,
    val maxWalk: Int = 15,
    val minTransfer: Int = 2,
    val wheelchair: Boolean = false,
    val allowedModes: Set<String> = setOf("train", "bus", "tram", "metro"),
    val maxTransfers: Int = -1,
    val walkSpeed: Double = 1.0,
    val includeBikes: Boolean = true,
    val includeRunning: Boolean = true,
    val showFilters: Boolean = false,
    val recentRoutes: List<RecentRoute> = emptyList(),
    val favoriteRoutes: List<RecentRoute> = emptyList(),
    val homeStop: StopItem? = null,
    val workStop: StopItem? = null,
    val isLoading: Boolean = false,
    val isLoadingEarlier: Boolean = false,
    val isLoadingLater: Boolean = false,
    val errorMessage: String? = null,
    val response: RoutesResponse? = null,
    val expandedLegs: Set<String> = emptySet(),
    val loadingTrips: Set<Long> = emptySet(),
    val tripStopsCache: Map<Long, List<TripStopItem>> = emptyMap(),
    val activeTripDetail: ActiveTripDetail? = null,
    val activePricingIndex: Int? = null,
    val selectedCdClasses: Map<Int, String> = emptyMap(),
    val selectedRjClasses: Map<Int, String> = emptyMap(),
    val activeMapIndex: Int? = null,
    val showIredoZones: Boolean = true,
    val showPidZones: Boolean = true,
    val showIdsJmkZones: Boolean = true,
    val showIdolZones: Boolean = true,
    val showMetroLines: Boolean = true,
    val mapOverlays: MapOverlayData = MapOverlayData(),
    val isFindingNearestStop: Boolean = false,
    val nearbyStops: List<NearbyStopItem> = emptyList(),
    val showDepartureBoard: Boolean = false,
    val isLoadingDepartures: Boolean = false,
    val departureBoard: DepartureBoardResponse? = null,
    val departureBoardError: String? = null,
    val availableUpdate: AppVersionInfo? = null,
    val isDownloadingUpdate: Boolean = false,
    val updateProgress: Int = 0,
    val updateError: String? = null,
    val updateCheckMessage: String? = null,
    val showSettings: Boolean = false,
    val showOnboarding: Boolean = false,
    val showResultsScreen: Boolean = false,
    val activeConnectionInfo: TripInfo? = null,
    val vibrateBeforeAlighting: Boolean = true,
    val shareLiveDelays: Boolean = false,
    val contributeRouteShapes: Boolean = false,
    val mappedSegmentsCount: Int = 0,
    val shareAnonStats: Boolean = false,
    val compensateExitTime: Boolean = true,
    val offlineEnabled: Boolean = false,
    val offlineInfo: OfflineLocalInfo = OfflineLocalInfo(false),
    val isDownloadingOffline: Boolean = false,
    val offlineDownloadProgress: Int = 0,
    val offlineDownloadLabel: String = "",
    val offlineError: String? = null,
    val selectedCountry: String = "cz"
) {
    val hasCustomFilters: Boolean
        get() = count != 3 || maxWalk != 15 || minTransfer != 2 || wheelchair ||
            allowedModes.size < 4 || maxTransfers >= 0 || walkSpeed != 1.0 ||
            !includeBikes || !includeRunning

    val selectedVias: List<StopItem>
        get() = viaSlots.mapNotNull { it.selectedStop }
}

private fun currentLocalIso(): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
    return fmt.format(Date())
}

class MainScreenViewModel(application: Application) : AndroidViewModel(application) {
    init {
        AppLang.init(application)
    }

    private val api = OpenTransitApi()
    private val prefs = application.getSharedPreferences("opentransit_prefs", Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(
        MainUiState(
            recentRoutes = loadRecentRoutes(),
            favoriteRoutes = loadFavoriteRoutes(),
            homeStop = loadQuickStop("home_stop"),
            workStop = loadQuickStop("work_stop"),
            ageProfile = loadDefaultAgeProfile(),
            vibrateBeforeAlighting = prefs.getBoolean("vibrate_before_alighting", true),
            shareLiveDelays = prefs.getBoolean("share_live_delays", false),
            contributeRouteShapes = prefs.getBoolean("contribute_route_shapes", false),
            mappedSegmentsCount = prefs.getInt("mapped_segments_count", 0),
            shareAnonStats = prefs.getBoolean("share_anon_stats", false),
            compensateExitTime = prefs.getBoolean("compensate_exit_time", true),
            offlineEnabled = prefs.getBoolean("offline_enabled", false) && OfflineTimetableEngine.isDownloaded(application),
            offlineInfo = OfflineTimetableEngine.getLocalInfo(application),
            selectedCountry = prefs.getString("selected_country", "cz") ?: "cz",
            showOnboarding = !prefs.getBoolean("onboarding_completed", false)
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var fromSearchJob: Job? = null
    private var toSearchJob: Job? = null
    private var nextViaSlotId: Long = 1L
    private val viaSlotSearchJobs = mutableMapOf<Long, Job>()
    private var cachedMetroLines: List<MetroLineItem>? = null

    init {
        api.countryCode = _uiState.value.selectedCountry
        ActiveCountryState.code = _uiState.value.selectedCountry
        loadHealth()
        maybeSendAnonymousDailyPing()
        checkForAppUpdate()
    }

    fun checkForAppUpdate(manual: Boolean = false) {
        if (manual) {
            _uiState.update { it.copy(updateCheckMessage = trStatic("Kontroluji aktualizace…", "Checking for updates…"), updateError = null) }
        }
        viewModelScope.launch {
            runCatching { api.getAppVersion() }
                .onSuccess { info ->
                    val installedCode = AppUpdater.getInstalledVersionCode(getApplication())
                    if (info.versionCode > installedCode) {
                        _uiState.update {
                            it.copy(
                                availableUpdate = info,
                                updateError = null,
                                updateCheckMessage = trStatic("Dostupná nová verze v${info.versionName}", "New version v${info.versionName} available")
                            )
                        }
                    } else if (manual) {
                        _uiState.update { it.copy(updateCheckMessage = trStatic("Máš nejnovější verzi (v${info.versionName})", "You have the latest version (v${info.versionName})")) }
                    }
                }
                .onFailure {
                    if (manual) {
                        _uiState.update { it.copy(updateCheckMessage = trStatic("Nepodařilo se zkontrolovat aktualizace.", "Failed to check for updates.")) }
                    }
                }
        }
    }

    fun openSettings() = _uiState.update { it.copy(showSettings = true, updateCheckMessage = null) }
    fun closeSettings() = _uiState.update { it.copy(showSettings = false) }
    fun openOnboarding() = _uiState.update { it.copy(showOnboarding = true, showSettings = false) }
    fun completeOnboarding() {
        prefs.edit().putBoolean("onboarding_completed", true).apply()
        _uiState.update { it.copy(showOnboarding = false) }
    }
    suspend fun searchStopsForOnboarding(query: String): List<StopItem> =
        runCatching { api.searchStops(query).take(6) }.getOrDefault(emptyList())
    fun closeResults() = _uiState.update { it.copy(showResultsScreen = false) }
    fun openConnectionInfo(trip: TripInfo) = _uiState.update { it.copy(activeConnectionInfo = trip) }
    fun closeConnectionInfo() = _uiState.update { it.copy(activeConnectionInfo = null) }

    fun prefillForPlanner(fromStop: StopItem?, departureIso: String?, country: String) {
        val normalized = normalizeCountry(country)
        if (normalized != _uiState.value.selectedCountry) {
            setCountry(normalized)
        }
        _uiState.update {
            it.copy(
                selectedFrom = fromStop,
                fromQuery = fromStop?.name ?: "",
                selectedTo = null,
                toQuery = "",
                fromSuggestions = emptyList(),
                toSuggestions = emptyList(),
                departureIso = departureIso ?: it.departureIso,
                mode = "depart",
                showResultsScreen = false,
                errorMessage = null
            )
        }
    }

    private fun normalizeCountry(code: String): String = when (code.lowercase()) {
        "sk", "nl", "ch", "lu", "dk", "ee", "ie" -> code.lowercase()
        else -> "cz"
    }

    fun setCountry(code: String) {
        val normalized = normalizeCountry(code)
        if (normalized == _uiState.value.selectedCountry) return
        prefs.edit().putString("selected_country", normalized).apply()
        api.countryCode = normalized
        ActiveCountryState.code = normalized
        cachedMetroLines = null
        _uiState.update {
            it.copy(
                selectedCountry = normalized,
                mapOverlays = MapOverlayData(),
                fromQuery = "",
                toQuery = "",
                selectedFrom = null,
                selectedTo = null,
                viaSlots = emptyList(),
                fromSuggestions = emptyList(),
                toSuggestions = emptyList(),
                response = null,
                errorMessage = null,
                tripStopsCache = emptyMap(),
                expandedLegs = emptySet(),
                nearbyStops = emptyList()
            )
        }
    }

    fun setVibrateBeforeAlighting(enabled: Boolean) {
        prefs.edit().putBoolean("vibrate_before_alighting", enabled).apply()
        _uiState.update { it.copy(vibrateBeforeAlighting = enabled) }
    }

    fun setShareLiveDelays(enabled: Boolean) {
        prefs.edit().putBoolean("share_live_delays", enabled).apply()
        _uiState.update { it.copy(shareLiveDelays = enabled) }
    }

    fun setContributeRouteShapes(enabled: Boolean) {
        prefs.edit().putBoolean("contribute_route_shapes", enabled).apply()
        _uiState.update { it.copy(contributeRouteShapes = enabled) }
    }

    fun refreshMappedSegmentsCount() {
        val count = prefs.getInt("mapped_segments_count", 0)
        _uiState.update { it.copy(mappedSegmentsCount = count) }
    }

    fun setShareAnonStats(enabled: Boolean) {
        prefs.edit().putBoolean("share_anon_stats", enabled).apply()
        _uiState.update { it.copy(shareAnonStats = enabled) }
        if (enabled) maybeSendAnonymousDailyPing()
    }

    private fun maybeSendAnonymousDailyPing() {
        if (!prefs.getBoolean("share_anon_stats", false)) return
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        val dayKey = java.lang.String.format(
            java.util.Locale.US, "%04d-%02d-%02d",
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH)
        )
        if (prefs.getString("last_anon_ping_day", "") == dayKey) return

        val weekKey = java.lang.String.format(
            java.util.Locale.US, "%04d-W%02d",
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.WEEK_OF_YEAR)
        )
        val monthKey = dayKey.take(7)
        val seed = prefs.getString("anon_ping_seed", null) ?: java.util.UUID.randomUUID().toString().also {
            prefs.edit().putString("anon_ping_seed", it).apply()
        }
        fun sha16(input: String): String {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            return md.digest(input.toByteArray(Charsets.UTF_8)).take(8).joinToString("") { "%02x".format(it) }
        }
        val dayHash = sha16("$seed:d:$dayKey")
        val weekHash = sha16("$seed:w:$weekKey")
        val monthHash = sha16("$seed:m:$monthKey")
        val ver = eu.openblue.transit.BuildConfig.VERSION_NAME
        val cc = _uiState.value.selectedCountry
        viewModelScope.launch {
            val ok = api.postAnonymousDailyPing(dayHash, weekHash, monthHash, ver, cc)
            if (ok) {
                prefs.edit().putString("last_anon_ping_day", dayKey).apply()
            }
        }
    }

    fun setCompensateExitTime(enabled: Boolean) {
        prefs.edit().putBoolean("compensate_exit_time", enabled).apply()
        _uiState.update { it.copy(compensateExitTime = enabled) }
    }

    fun toggleOfflineAccess(enable: Boolean) {
        val ctx = getApplication<Application>()
        if (!enable) {
            prefs.edit().putBoolean("offline_enabled", false).apply()
            _uiState.update { it.copy(offlineEnabled = false, offlineError = null) }
            return
        }
        if (OfflineTimetableEngine.isDownloaded(ctx)) {
            prefs.edit().putBoolean("offline_enabled", true).apply()
            _uiState.update {
                it.copy(
                    offlineEnabled = true,
                    offlineInfo = OfflineTimetableEngine.getLocalInfo(ctx),
                    offlineError = null
                )
            }
        } else {
            downloadOfflineTimetable()
        }
    }

    fun downloadOfflineTimetable() {
        val ctx = getApplication<Application>()
        if (_uiState.value.isDownloadingOffline) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDownloadingOffline = true,
                    offlineDownloadProgress = 0,
                    offlineDownloadLabel = trStatic("Připravuji stahování…", "Preparing download…"),
                    offlineError = null
                )
            }
            runCatching {
                OfflineTimetableEngine.downloadOfflineData(ctx) { pct, label ->
                    _uiState.update { it.copy(offlineDownloadProgress = pct, offlineDownloadLabel = label) }
                }
            }.onSuccess { info ->
                prefs.edit().putBoolean("offline_enabled", true).apply()
                _uiState.update {
                    it.copy(
                        isDownloadingOffline = false,
                        offlineEnabled = true,
                        offlineInfo = info,
                        offlineDownloadProgress = 100,
                        offlineDownloadLabel = "",
                        offlineError = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isDownloadingOffline = false,
                        offlineError = trStatic(
                            "Stažení selhalo: ${err.message ?: "zkontroluj připojení"}",
                            "Download failed: ${err.message ?: "check your connection"}"
                        )
                    )
                }
            }
        }
    }

    fun deleteOfflineTimetable() {
        val ctx = getApplication<Application>()
        OfflineTimetableEngine.deleteOfflineData(ctx)
        prefs.edit().putBoolean("offline_enabled", false).apply()
        _uiState.update {
            it.copy(
                offlineEnabled = false,
                offlineInfo = OfflineLocalInfo(false),
                offlineError = null
            )
        }
    }

    private suspend fun searchStopsWithOfflineFallback(query: String): List<StopItem> {
        val ctx = getApplication<Application>()
        return runCatching { api.searchStops(query) }.getOrElse {
            if (OfflineTimetableEngine.isDownloaded(ctx)) {
                OfflineTimetableEngine.searchStops(ctx, query, limit = 8)
            } else emptyList()
        }
    }

    fun clearRecentRoutes() {
        prefs.edit().remove("recent_routes").apply()
        _uiState.update { it.copy(recentRoutes = emptyList()) }
    }

    private fun loadDefaultAgeProfile(): AgeProfile {
        val savedKey = prefs.getString("default_age_profile", null)
        return AgeProfile.entries.firstOrNull { it.key == savedKey } ?: AgeProfile.ADULT
    }

    fun dismissUpdate() {
        _uiState.update { it.copy(availableUpdate = null, updateError = null) }
    }

    fun downloadAndInstallUpdate(context: Context) {
        val update = _uiState.value.availableUpdate ?: return
        if (_uiState.value.isDownloadingUpdate) return

        if (!AppUpdater.canInstallPackages(context)) {
            _uiState.update {
                it.copy(
                    updateError = trStatic(
                        "Povol instalaci z tohoto zdroje a pak klepni znovu na Aktualizovat.",
                        "Allow installation from this source and then tap Update again."
                    )
                )
            }
            AppUpdater.openInstallPermissionSettings(context)
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isDownloadingUpdate = true, updateProgress = 0, updateError = null) }
            runCatching {
                AppUpdater.downloadApk(context, update.downloadUrl) { pct ->
                    _uiState.update { it.copy(updateProgress = pct) }
                }
            }.onSuccess { apkFile ->
                _uiState.update { it.copy(isDownloadingUpdate = false, updateProgress = 100) }
                AppUpdater.launchInstaller(context, apkFile)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isDownloadingUpdate = false,
                        updateError = trStatic(
                            "Stažení selhalo: ${err.message ?: "zkus to znovu"}",
                            "Download failed: ${err.message ?: "try again"}"
                        )
                    )
                }
            }
        }
    }

    private fun loadHealth() {
        viewModelScope.launch {
            runCatching { api.getHealth() }
                .onSuccess { h ->
                    val numLocale = if (AppLang.isEnglish()) Locale.US else Locale.forLanguageTag("cs-CZ")
                    val numStr = NumberFormat.getIntegerInstance(numLocale).format(h.connections)
                    _uiState.update {
                        it.copy(
                            serverStatus = trStatic("Data od ${h.baseDate} • $numStr úseků", "Data since ${h.baseDate} • $numStr segments"),
                            isOffline = false
                        )
                    }
                }
                .onFailure {
                    val info = OfflineTimetableEngine.getLocalInfo(getApplication())
                    if (info.isDownloaded) {
                        _uiState.update {
                            it.copy(
                                serverStatus = trStatic("Offline jízdní řád (${info.baseDate})", "Offline timetable (${info.baseDate})"),
                                isOffline = false
                            )
                        }
                    } else {
                        _uiState.update { it.copy(serverStatus = "Offline", isOffline = true) }
                    }
                }
        }
    }

    private fun loadRecentRoutes(): List<RecentRoute> {
        val raw = prefs.getString("recent_routes", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                RecentRoute(
                    fromIndex = o.getLong("fromIndex"),
                    fromName = o.getString("fromName"),
                    toIndex = o.getLong("toIndex"),
                    toName = o.getString("toName")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveRecentRoute(from: StopItem, to: StopItem) {
        val existing = _uiState.value.recentRoutes.filterNot { it.fromIndex == from.index && it.toIndex == to.index }
        val updated = (listOf(RecentRoute(from.index, from.name, to.index, to.name)) + existing).take(6)
        _uiState.update { it.copy(recentRoutes = updated) }
        val arr = JSONArray()
        updated.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("fromIndex", r.fromIndex)
                    put("fromName", r.fromName)
                    put("toIndex", r.toIndex)
                    put("toName", r.toName)
                }
            )
        }
        prefs.edit().putString("recent_routes", arr.toString()).apply()
        eu.openblue.transit.widget.NextDepartureWidgetProvider.requestUpdate(getApplication())
    }

    private fun loadFavoriteRoutes(): List<RecentRoute> {
        val raw = prefs.getString("favorite_routes", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                RecentRoute(o.getLong("fromIndex"), o.getString("fromName"), o.getLong("toIndex"), o.getString("toName"))
            }
        }.getOrDefault(emptyList())
    }

    fun toggleFavoriteCurrentRoute() {
        val from = _uiState.value.selectedFrom ?: return
        val to = _uiState.value.selectedTo ?: return
        val cur = _uiState.value.favoriteRoutes
        val exists = cur.any { it.fromIndex == from.index && it.toIndex == to.index }
        val updated = if (exists) {
            cur.filterNot { it.fromIndex == from.index && it.toIndex == to.index }
        } else {
            (listOf(RecentRoute(from.index, from.name, to.index, to.name)) + cur).take(8)
        }
        _uiState.update { it.copy(favoriteRoutes = updated) }
        val arr = JSONArray()
        updated.forEach { r ->
            arr.put(JSONObject().apply {
                put("fromIndex", r.fromIndex); put("fromName", r.fromName)
                put("toIndex", r.toIndex); put("toName", r.toName)
            })
        }
        prefs.edit().putString("favorite_routes", arr.toString()).apply()
    }

    private fun loadQuickStop(key: String): StopItem? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            StopItem(o.getLong("index"), o.getString("name"))
        }.getOrNull()
    }

    private fun saveQuickStop(key: String, stop: StopItem?) {
        if (stop == null) {
            prefs.edit().remove(key).apply()
        } else {
            val o = JSONObject().apply { put("index", stop.index); put("name", stop.name) }
            prefs.edit().putString(key, o.toString()).apply()
        }
        eu.openblue.transit.widget.NextDepartureWidgetProvider.requestUpdate(getApplication())
    }

    fun onHomeShortcutClick() {
        val existing = _uiState.value.homeStop
        if (existing == null) {
            val candidate = _uiState.value.selectedTo ?: _uiState.value.selectedFrom ?: return
            _uiState.update { it.copy(homeStop = candidate) }
            saveQuickStop("home_stop", candidate)
            return
        }
        _uiState.update { it.copy(selectedTo = existing, toQuery = existing.name, toSuggestions = emptyList()) }
        if (_uiState.value.selectedFrom != null) search()
    }

    fun setHomeStopDirect(stop: StopItem?) {
        _uiState.update { it.copy(homeStop = stop) }
        saveQuickStop("home_stop", stop)
    }

    fun clearHomeStop() {
        _uiState.update { it.copy(homeStop = null) }
        saveQuickStop("home_stop", null)
    }

    fun setWorkStopDirect(stop: StopItem?) {
        _uiState.update { it.copy(workStop = stop) }
        saveQuickStop("work_stop", stop)
    }

    fun onWorkShortcutClick() {
        val existing = _uiState.value.workStop
        if (existing == null) {
            val candidate = _uiState.value.selectedTo ?: _uiState.value.selectedFrom ?: return
            _uiState.update { it.copy(workStop = candidate) }
            saveQuickStop("work_stop", candidate)
            return
        }
        _uiState.update { it.copy(selectedTo = existing, toQuery = existing.name, toSuggestions = emptyList()) }
        if (_uiState.value.selectedFrom != null) search()
    }

    fun clearWorkStop() {
        _uiState.update { it.copy(workStop = null) }
        saveQuickStop("work_stop", null)
    }

    fun applyRecentRoute(recent: RecentRoute) {
        val from = StopItem(recent.fromIndex, recent.fromName)
        val to = StopItem(recent.toIndex, recent.toName)
        _uiState.update {
            it.copy(
                selectedFrom = from,
                fromQuery = from.name,
                selectedTo = to,
                toQuery = to.name,
                fromSuggestions = emptyList(),
                toSuggestions = emptyList()
            )
        }
        search()
    }

    fun onFromQueryChange(q: String) {
        _uiState.update { it.copy(fromQuery = q, selectedFrom = if (it.selectedFrom?.name == q) it.selectedFrom else null) }
        fromSearchJob?.cancel()
        if (q.trim().length < 2) {
            _uiState.update { it.copy(fromSuggestions = emptyList()) }
            return
        }
        fromSearchJob = viewModelScope.launch {
            delay(180)
            val list = searchStopsWithOfflineFallback(q)
            _uiState.update { it.copy(fromSuggestions = list) }
        }
    }

    fun onToQueryChange(q: String) {
        _uiState.update { it.copy(toQuery = q, selectedTo = if (it.selectedTo?.name == q) it.selectedTo else null) }
        toSearchJob?.cancel()
        if (q.trim().length < 2) {
            _uiState.update { it.copy(toSuggestions = emptyList()) }
            return
        }
        toSearchJob = viewModelScope.launch {
            delay(180)
            val list = searchStopsWithOfflineFallback(q)
            _uiState.update { it.copy(toSuggestions = list) }
        }
    }

    fun addViaSlot(afterSlotId: Long? = null) {
        _uiState.update { state ->
            if (state.viaSlots.size >= 5) return@update state
            val newSlot = ViaSlot(id = nextViaSlotId++)
            val updated = state.viaSlots.toMutableList()
            val insertIdx = if (afterSlotId != null) {
                val pos = updated.indexOfFirst { it.id == afterSlotId }
                if (pos >= 0) pos + 1 else updated.size
            } else {
                updated.size
            }
            updated.add(insertIdx, newSlot)
            state.copy(viaSlots = updated)
        }
    }

    fun removeViaSlot(slotId: Long) {
        viaSlotSearchJobs.remove(slotId)?.cancel()
        _uiState.update { state ->
            state.copy(viaSlots = state.viaSlots.filterNot { it.id == slotId })
        }
    }

    fun onViaSlotQueryChange(slotId: Long, q: String) {
        _uiState.update { state ->
            state.copy(
                viaSlots = state.viaSlots.map { slot ->
                    if (slot.id == slotId) {
                        slot.copy(
                            query = q,
                            selectedStop = if (slot.selectedStop?.name == q) slot.selectedStop else null
                        )
                    } else slot
                }
            )
        }
        viaSlotSearchJobs[slotId]?.cancel()
        if (q.trim().length < 2) {
            _uiState.update { state ->
                state.copy(
                    viaSlots = state.viaSlots.map { if (it.id == slotId) it.copy(suggestions = emptyList()) else it }
                )
            }
            return
        }
        viaSlotSearchJobs[slotId] = viewModelScope.launch {
            delay(180)
            val list = searchStopsWithOfflineFallback(q)
            _uiState.update { state ->
                state.copy(
                    viaSlots = state.viaSlots.map { if (it.id == slotId) it.copy(suggestions = list) else it }
                )
            }
        }
    }

    fun selectViaSlot(slotId: Long, stop: StopItem) {
        viaSlotSearchJobs.remove(slotId)?.cancel()
        _uiState.update { state ->
            state.copy(
                viaSlots = state.viaSlots.map { slot ->
                    if (slot.id == slotId) {
                        slot.copy(query = stop.name, selectedStop = stop, suggestions = emptyList())
                    } else slot
                }
            )
        }
    }

    fun selectFrom(stop: StopItem) = _uiState.update { it.copy(selectedFrom = stop, fromQuery = stop.name, fromSuggestions = emptyList()) }
    fun selectTo(stop: StopItem) = _uiState.update { it.copy(selectedTo = stop, toQuery = stop.name, toSuggestions = emptyList()) }

    fun swapStops() {
        _uiState.update {
            it.copy(
                selectedFrom = it.selectedTo,
                selectedTo = it.selectedFrom,
                fromQuery = it.toQuery,
                toQuery = it.fromQuery,
                viaSlots = it.viaSlots.reversed().map { s -> s.copy(suggestions = emptyList()) },
                fromSuggestions = emptyList(),
                toSuggestions = emptyList()
            )
        }
    }

    fun setMode(mode: String) = _uiState.update { it.copy(mode = mode) }
    fun setDepartureIso(iso: String) = _uiState.update { it.copy(departureIso = iso) }
    fun setNow() = _uiState.update { it.copy(departureIso = currentLocalIso()) }
    fun setAgeProfile(age: AgeProfile) {
        prefs.edit().putString("default_age_profile", age.key).apply()
        _uiState.update { it.copy(ageProfile = age) }
    }
    fun toggleFilters() = _uiState.update { it.copy(showFilters = !it.showFilters) }
    fun setCount(count: Int) = _uiState.update { it.copy(count = count) }
    fun setMaxWalk(walk: Int) = _uiState.update { it.copy(maxWalk = walk) }
    fun setMinTransfer(transfer: Int) = _uiState.update { it.copy(minTransfer = transfer) }
    fun setWheelchair(wheelchair: Boolean) = _uiState.update { it.copy(wheelchair = wheelchair) }
    fun toggleTransportMode(mode: String) = _uiState.update {
        val next = if (mode in it.allowedModes) {
            if (it.allowedModes.size > 1) it.allowedModes - mode else it.allowedModes
        } else {
            it.allowedModes + mode
        }
        it.copy(allowedModes = next)
    }
    fun setMaxTransfers(maxTransfers: Int) = _uiState.update { it.copy(maxTransfers = maxTransfers) }
    fun setWalkSpeed(walkSpeed: Double) = _uiState.update { it.copy(walkSpeed = walkSpeed) }
    fun setIncludeBikes(include: Boolean) = _uiState.update { it.copy(includeBikes = include) }
    fun setIncludeRunning(include: Boolean) = _uiState.update { it.copy(includeRunning = include) }
    fun resetFilters() = _uiState.update {
        it.copy(
            count = 3,
            maxWalk = 15,
            minTransfer = 2,
            wheelchair = false,
            allowedModes = setOf("train", "bus", "tram", "metro"),
            maxTransfers = -1,
            walkSpeed = 1.0,
            includeBikes = true,
            includeRunning = true
        )
    }

    fun search() {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    fromSuggestions = emptyList(),
                    toSuggestions = emptyList(),
                    viaSlots = it.viaSlots.map { s -> s.copy(suggestions = emptyList()) }
                )
            }
            try {
                val fromStop = state.selectedFrom ?: searchStopsWithOfflineFallback(state.fromQuery).firstOrNull()
                val toStop = state.selectedTo ?: searchStopsWithOfflineFallback(state.toQuery).firstOrNull()
                if (fromStop == null || toStop == null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = trStatic(
                                "Vyber prosím platnou výchozí a cílovou zastávku.",
                                "Please select a valid origin and destination stop."
                            )
                        )
                    }
                    return@launch
                }
                val resolvedSlots = state.viaSlots.map { slot ->
                    if (slot.selectedStop != null) {
                        slot.copy(suggestions = emptyList())
                    } else if (slot.query.trim().length >= 2) {
                        val found = searchStopsWithOfflineFallback(slot.query).firstOrNull()
                        if (found != null) slot.copy(selectedStop = found, query = found.name, suggestions = emptyList())
                        else slot.copy(suggestions = emptyList())
                    } else {
                        slot.copy(suggestions = emptyList())
                    }
                }
                val resolvedVias = resolvedSlots.mapNotNull { it.selectedStop }
                _uiState.update {
                    it.copy(
                        selectedFrom = fromStop,
                        fromQuery = fromStop.name,
                        selectedTo = toStop,
                        toQuery = toStop.name,
                        viaSlots = resolvedSlots,
                        showResultsScreen = true
                    )
                }
                saveRecentRoute(fromStop, toStop)

                val ctx = getApplication<Application>()
                var usedOffline = false
                val res = runCatching {
                    api.searchRoutes(
                        fromIndex = fromStop.index,
                        toIndex = toStop.index,
                        departureIso = state.departureIso,
                        mode = state.mode,
                        count = state.count,
                        maxWalk = state.maxWalk,
                        minTransfer = state.minTransfer,
                        wheelchair = state.wheelchair,
                        vias = resolvedVias,
                        allowedModes = state.allowedModes,
                        maxTransfers = state.maxTransfers,
                        walkSpeed = state.walkSpeed,
                        includeBikes = state.includeBikes,
                        includeRunning = state.includeRunning
                    )
                }.getOrElse { netErr ->
                    if (OfflineTimetableEngine.isDownloaded(ctx)) {
                        usedOffline = true
                        OfflineTimetableEngine.searchRoutes(
                            context = ctx,
                            fromIndex = fromStop.index,
                            toIndex = toStop.index,
                            departureIso = state.departureIso,
                            mode = state.mode,
                            count = state.count,
                            maxWalk = state.maxWalk,
                            minTransfer = state.minTransfer,
                            wheelchair = state.wheelchair,
                            vias = resolvedVias
                        ) ?: throw netErr
                    } else throw netErr
                }
                if (res.journeys.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            response = null,
                            errorMessage = trStatic(
                                "Pro trasu ${res.origin.name} → ${res.target.name} nebylo nalezeno žádné spojení.",
                                "No connections found for ${res.origin.name} → ${res.target.name}."
                            )
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        response = res,
                        serverStatus = if (usedOffline) trStatic("Offline jízdní řád (${it.offlineInfo.baseDate})", "Offline timetable (${it.offlineInfo.baseDate})") else it.serverStatus,
                        expandedLegs = emptySet(),
                        selectedCdClasses = emptyMap(),
                        selectedRjClasses = emptyMap()
                    )
                }
                if (!usedOffline) loadMissingTariffs(res.journeys)
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = trStatic("Chyba při komunikaci se serverem.", "Error communicating with the server.")
                    )
                }
            }
        }
    }

    fun loadEarlier() {
        val resp = _uiState.value.response ?: return
        val first = resp.journeys.firstOrNull() ?: return
        val state = _uiState.value
        val targetIso = parseTimeToLocalIso(resp.baseDateStr, first.arrivalTime, -1) ?: state.departureIso

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingEarlier = true) }
            try {
                val extra = api.searchRoutes(
                    fromIndex = resp.origin.index,
                    toIndex = resp.target.index,
                    departureIso = targetIso,
                    mode = "arrive",
                    count = 2,
                    maxWalk = state.maxWalk,
                    minTransfer = state.minTransfer,
                    wheelchair = state.wheelchair,
                    vias = state.selectedVias,
                    allowedModes = state.allowedModes,
                    maxTransfers = state.maxTransfers,
                    walkSpeed = state.walkSpeed,
                    includeBikes = state.includeBikes,
                    includeRunning = state.includeRunning
                )
                val existing = resp.journeys.map { "${it.departureTime}|${it.arrivalTime}" }.toSet()
                val fresh = extra.journeys.filterNot { "${it.departureTime}|${it.arrivalTime}" in existing }.reversed()
                if (fresh.isNotEmpty()) {
                    val combined = fresh + resp.journeys
                    _uiState.update { it.copy(response = resp.copy(journeys = combined)) }
                    loadMissingTariffs(combined)
                }
            } catch (_: Exception) {
            } finally {
                _uiState.update { it.copy(isLoadingEarlier = false) }
            }
        }
    }

    fun loadLater() {
        val resp = _uiState.value.response ?: return
        val last = resp.journeys.lastOrNull() ?: return
        val state = _uiState.value
        val targetIso = parseTimeToLocalIso(resp.baseDateStr, last.departureTime, 1) ?: state.departureIso

        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingLater = true) }
            try {
                val extra = api.searchRoutes(
                    fromIndex = resp.origin.index,
                    toIndex = resp.target.index,
                    departureIso = targetIso,
                    mode = "depart",
                    count = 2,
                    maxWalk = state.maxWalk,
                    minTransfer = state.minTransfer,
                    wheelchair = state.wheelchair,
                    vias = state.selectedVias,
                    allowedModes = state.allowedModes,
                    maxTransfers = state.maxTransfers,
                    walkSpeed = state.walkSpeed,
                    includeBikes = state.includeBikes,
                    includeRunning = state.includeRunning
                )
                val existing = resp.journeys.map { "${it.departureTime}|${it.arrivalTime}" }.toSet()
                val fresh = extra.journeys.filterNot { "${it.departureTime}|${it.arrivalTime}" in existing }
                if (fresh.isNotEmpty()) {
                    val combined = resp.journeys + fresh
                    _uiState.update { it.copy(response = resp.copy(journeys = combined)) }
                    loadMissingTariffs(combined)
                }
            } catch (_: Exception) {
            } finally {
                _uiState.update { it.copy(isLoadingLater = false) }
            }
        }
    }

    fun toggleLegStops(legKey: String, tripId: Long) {
        val current = _uiState.value.expandedLegs
        if (legKey in current) {
            _uiState.update { it.copy(expandedLegs = it.expandedLegs - legKey) }
            return
        }
        _uiState.update { it.copy(expandedLegs = it.expandedLegs + legKey) }
        if (tripId >= 0 && tripId !in _uiState.value.tripStopsCache) {
            fetchTripStops(tripId)
        }
    }

    fun preloadTripStops(tripId: Long) {
        fetchTripStops(tripId)
    }

    fun openTripDetail(leg: LegItem) {
        val baseDate = _uiState.value.response?.baseDateStr ?: _uiState.value.departureIso.take(10)
        _uiState.update { it.copy(activeTripDetail = ActiveTripDetail(leg = leg, baseDateStr = baseDate)) }
        val tid = leg.trip?.tripId ?: -1L
        if (tid >= 0) fetchTripStops(tid)
    }

    fun closeTripDetail() {
        _uiState.update { it.copy(activeTripDetail = null) }
    }

    private fun fetchTripStops(tripId: Long) {
        if (tripId < 0 || tripId in _uiState.value.loadingTrips || tripId in _uiState.value.tripStopsCache) return
        viewModelScope.launch {
            _uiState.update { it.copy(loadingTrips = it.loadingTrips + tripId) }
            val ctx = getApplication<Application>()
            runCatching { api.getTripStops(tripId) }
                .onSuccess { stops ->
                    eu.openblue.transit.data.OfflineTripCache.saveTripStops(ctx, tripId, stops)
                }
                .recoverCatching {
                    eu.openblue.transit.data.OfflineTripCache.loadTripStops(ctx, tripId)
                        ?: if (OfflineTimetableEngine.isDownloaded(ctx)) {
                            OfflineTimetableEngine.getTripStops(ctx, tripId)
                        } else throw it
                }
                .onSuccess { stops ->
                    _uiState.update {
                        it.copy(
                            tripStopsCache = it.tripStopsCache + (tripId to stops),
                            loadingTrips = it.loadingTrips - tripId
                        )
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(loadingTrips = it.loadingTrips - tripId) }
                }
        }
    }

    private fun loadMissingTariffs(journeys: List<JourneyItem>) {
        val rjTariff = _uiState.value.ageProfile.rjTariff
        journeys.forEachIndexed { idx, j ->
            if (j.iredoTariff == null && !j.iredoFromZone.isNullOrBlank() && !j.iredoToZone.isNullOrBlank()) {
                viewModelScope.launch {
                    runCatching { api.getIredoTariff(j.iredoFromZone, j.iredoToZone, j.iredoVisitedZones, j.iredoDurationMinutes) }
                        .onSuccess { b ->
                            updateJourney(idx) {
                                it.copy(
                                    iredoTariff = b.primary,
                                    iredoTickets = b.tickets,
                                    iredoSplitStop = b.splitStop ?: it.iredoSplitStop
                                )
                            }
                        }
                }
            }
            if (j.idolTariff == null && !j.idolFromZone.isNullOrBlank() && !j.idolToZone.isNullOrBlank()) {
                viewModelScope.launch {
                    runCatching { api.getIdolTariff(j.idolFromZone, j.idolToZone) }
                        .onSuccess { t -> updateJourney(idx) { it.copy(idolTariff = t) } }
                }
            }
            if (j.regioJetQuery != null && (j.regioJetTariff == null || j.regioJetTariffKey != rjTariff)) {
                fetchRegioJet(idx, j.regioJetQuery, rjTariff)
            }
        }
    }

    private fun fetchRegioJet(idx: Int, q: RegioJetQuery, rjTariff: String) {
        viewModelScope.launch {
            runCatching { api.getRegioJetTariff(q, rjTariff) }
                .onSuccess { t -> updateJourney(idx) { it.copy(regioJetTariff = t, regioJetTariffKey = rjTariff) } }
        }
    }

    private fun updateJourney(idx: Int, transform: (JourneyItem) -> JourneyItem) {
        _uiState.update { state ->
            val resp = state.response ?: return@update state
            if (idx !in resp.journeys.indices) return@update state
            val updated = resp.journeys.toMutableList()
            updated[idx] = transform(updated[idx])
            state.copy(response = resp.copy(journeys = updated))
        }
    }

    fun openPricing(idx: Int) {
        _uiState.update { it.copy(activePricingIndex = idx) }
        val state = _uiState.value
        val j = state.response?.journeys?.getOrNull(idx) ?: return
        val rjTariff = state.ageProfile.rjTariff
        if (j.regioJetQuery != null && (j.regioJetTariff == null || j.regioJetTariffKey != rjTariff)) {
            fetchRegioJet(idx, j.regioJetQuery, rjTariff)
        }
    }

    fun closePricing() = _uiState.update { it.copy(activePricingIndex = null) }
    fun selectCdClass(idx: Int, cls: String) = _uiState.update { it.copy(selectedCdClasses = it.selectedCdClasses + (idx to cls)) }
    fun selectRjClass(idx: Int, clsKey: String) = _uiState.update { it.copy(selectedRjClasses = it.selectedRjClasses + (idx to clsKey)) }

    fun openMap(idx: Int) {
        val j = _uiState.value.response?.journeys?.getOrNull(idx) ?: return
        _uiState.update {
            it.copy(
                activeMapIndex = idx,
                mapOverlays = MapOverlayData()
            )
        }

        // Load exact intermediate stop coordinates for every leg
        j.legs.forEach { leg ->
            val tid = leg.trip?.tripId ?: -1L
            if (!leg.isTransfer && tid >= 0) fetchTripStops(tid)
        }

        // Load only overlays used by this journey
        if (j.hasIredo) {
            viewModelScope.launch {
                val irList = j.iredoTickets.ifEmpty { listOfNotNull(j.iredoTariff) }
                runCatching { api.getIredoZones(irList) }
                    .onSuccess { list -> _uiState.update { it.copy(mapOverlays = it.mapOverlays.copy(iredoZones = list)) } }
            }
        }
        if (j.hasPid && j.pidTariff != null) {
            viewModelScope.launch {
                runCatching { api.getPidZones(j.pidTariff.zones) }
                    .onSuccess { list -> _uiState.update { it.copy(mapOverlays = it.mapOverlays.copy(pidZones = list)) } }
            }
        }
        if (j.hasIdsJmk && j.idsJmkTariff != null) {
            viewModelScope.launch {
                runCatching { api.getIdsJmkZones(j.idsJmkTariff.zones) }
                    .onSuccess { list -> _uiState.update { it.copy(mapOverlays = it.mapOverlays.copy(idsJmkZones = list)) } }
            }
        }
        if (j.hasIdol && j.idolZones.isNotEmpty()) {
            viewModelScope.launch {
                runCatching { api.getIdolZones(j.idolZones) }
                    .onSuccess { list -> _uiState.update { it.copy(mapOverlays = it.mapOverlays.copy(idolZones = list)) } }
            }
        }
        if (j.hasMetro) {
            val cached = cachedMetroLines
            if (cached != null) {
                _uiState.update { it.copy(mapOverlays = it.mapOverlays.copy(metroLines = cached)) }
            } else {
                viewModelScope.launch {
                    runCatching { api.getMetroLines() }
                        .onSuccess { lines ->
                            cachedMetroLines = lines
                            _uiState.update { it.copy(mapOverlays = it.mapOverlays.copy(metroLines = lines)) }
                        }
                }
            }
        }
    }

    fun closeMap() = _uiState.update { it.copy(activeMapIndex = null) }
    fun toggleMapIredo() = _uiState.update { it.copy(showIredoZones = !it.showIredoZones) }
    fun toggleMapPid() = _uiState.update { it.copy(showPidZones = !it.showPidZones) }
    fun toggleMapIdsJmk() = _uiState.update { it.copy(showIdsJmkZones = !it.showIdsJmkZones) }
    fun toggleMapIdol() = _uiState.update { it.copy(showIdolZones = !it.showIdolZones) }
    fun toggleMapMetro() = _uiState.update { it.copy(showMetroLines = !it.showMetroLines) }

    fun refreshLiveDelays() {
        val resp = _uiState.value.response ?: return
        val dateStr = resp.baseDateStr
        viewModelScope.launch {
            runCatching { api.getLiveDelays(dateStr) }
                .onSuccess { delayMap ->
                    _uiState.update { state ->
                        val curResp = state.response ?: return@update state
                        var changed = false
                        val updatedJourneys = curResp.journeys.map { j ->
                            val updatedLegs = j.legs.map { leg ->
                                val tr = leg.trip ?: return@map leg
                                val live = delayMap[tr.tripId]
                                if (live != null) {
                                    if (tr.liveDelaySeconds != live.delaySeconds || tr.liveDelayStopName != live.stopName) {
                                        changed = true
                                        leg.copy(
                                            trip = tr.copy(
                                                liveDelaySeconds = live.delaySeconds,
                                                liveDelayStopName = live.stopName.ifBlank { null },
                                                liveLatitude = live.latitude,
                                                liveLongitude = live.longitude
                                            )
                                        )
                                    } else leg
                                } else leg
                            }
                            j.copy(legs = updatedLegs)
                        }
                        if (!changed) state else {
                            // Also keep activeTripDetail in sync if open
                            val curDetail = state.activeTripDetail
                            val syncedDetail = if (curDetail != null) {
                                val tid = curDetail.leg.trip?.tripId
                                val live = if (tid != null) delayMap[tid] else null
                                if (live != null && curDetail.leg.trip != null) {
                                    curDetail.copy(
                                        leg = curDetail.leg.copy(
                                            trip = curDetail.leg.trip.copy(
                                                liveDelaySeconds = live.delaySeconds,
                                                liveDelayStopName = live.stopName.ifBlank { null },
                                                liveLatitude = live.latitude,
                                                liveLongitude = live.longitude
                                            )
                                        )
                                    )
                                } else curDetail
                            } else null
                            state.copy(
                                response = curResp.copy(journeys = updatedJourneys),
                                activeTripDetail = syncedDetail
                            )
                        }
                    }
                }
        }
    }

    fun setFindingNearestStop(loading: Boolean) {
        _uiState.update { it.copy(isFindingNearestStop = loading) }
    }

    fun findNearestStop(lat: Double, lon: Double) {
        viewModelScope.launch {
            _uiState.update { it.copy(isFindingNearestStop = true, errorMessage = null) }
            val ctx = getApplication<Application>()
            runCatching { api.getNearbyStops(lat, lon, limit = 8) }
                .recoverCatching {
                    if (OfflineTimetableEngine.isDownloaded(ctx)) {
                        OfflineTimetableEngine.getNearbyStops(ctx, lat, lon, limit = 8)
                    } else throw it
                }
                .onSuccess { list ->
                    val closest = list.firstOrNull()
                    if (closest != null) {
                        _uiState.update {
                            it.copy(
                                isFindingNearestStop = false,
                                nearbyStops = list,
                                selectedFrom = closest.toStopItem(),
                                fromQuery = closest.name,
                                fromSuggestions = emptyList()
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isFindingNearestStop = false,
                                errorMessage = trStatic("V okolí nebyla nalezena žádná zastávka.", "No stops found nearby.")
                            )
                        }
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            isFindingNearestStop = false,
                            errorMessage = trStatic("Nepodařilo se načíst nejbližší zastávky.", "Failed to load nearby stops.")
                        )
                    }
                }
        }
    }

    fun openDepartureBoard(stopIndex: Long, timeIso: String? = null) {
        val queryIso = timeIso?.ifBlank { null } ?: _uiState.value.departureIso.ifBlank { currentLocalIso() }
        _uiState.update {
            it.copy(
                showDepartureBoard = true,
                isLoadingDepartures = true,
                departureBoardError = null
            )
        }
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            runCatching { api.getStopDepartures(stopIndex = stopIndex, timeIso = queryIso, limit = 20) }
                .recoverCatching {
                    if (OfflineTimetableEngine.isDownloaded(ctx)) {
                        OfflineTimetableEngine.getStopDepartures(ctx, stopIndex, queryIso, limit = 20)
                            ?: throw it
                    } else throw it
                }
                .onSuccess { board ->
                    _uiState.update {
                        it.copy(
                            isLoadingDepartures = false,
                            departureBoard = board,
                            departureBoardError = null
                        )
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            isLoadingDepartures = false,
                            departureBoardError = trStatic("Nepodařilo se načíst odjezdovou tabuli.", "Failed to load departure board.")
                        )
                    }
                }
        }
    }

    fun openDepartureBoardForCoords(lat: Double, lon: Double) {
        _uiState.update {
            it.copy(
                showDepartureBoard = true,
                isLoadingDepartures = true,
                departureBoardError = null
            )
        }
        viewModelScope.launch {
            runCatching {
                val nearby = api.getNearbyStops(lat, lon, limit = 1)
                val first = nearby.firstOrNull() ?: throw IllegalStateException(
                    trStatic("V okolí nebyla nalezena žádná zastávka.", "No stops found nearby.")
                )
                api.getStopDepartures(stopIndex = first.index, timeIso = currentLocalIso(), limit = 20)
            }.onSuccess { board ->
                _uiState.update {
                    it.copy(
                        isLoadingDepartures = false,
                        departureBoard = board,
                        departureBoardError = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingDepartures = false,
                        departureBoardError = err.message ?: trStatic("Nepodařilo se načíst odjezdovou tabuli.", "Failed to load departure board.")
                    )
                }
            }
        }
    }

    fun refreshDepartureBoard() {
        val stopIdx = _uiState.value.departureBoard?.stopIndex ?: _uiState.value.selectedFrom?.index ?: return
        openDepartureBoard(stopIdx)
    }

    fun closeDepartureBoard() {
        _uiState.update { it.copy(showDepartureBoard = false) }
    }

    companion object {
        private val timeRegex = Regex("^(\\d{2}):(\\d{2})(?:\\s*\\(\\+(\\d+)d\\))?$")

        fun parseTimeToLocalIso(baseDateStr: String, timeStr: String, deltaMinutes: Int): String? {
            val m = timeRegex.matchEntire(timeStr.trim()) ?: return null
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            val extraDays = m.groupValues[3].toIntOrNull() ?: 0
            val baseFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val baseDate = runCatching { baseFmt.parse(baseDateStr) }.getOrNull() ?: return null
            val cal = Calendar.getInstance().apply {
                time = baseDate
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                add(Calendar.MINUTE, extraDays * 1440 + h * 60 + min + deltaMinutes)
            }
            return SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).format(cal.time)
        }

        fun getOrderedSystems(j: JourneyItem): List<SystemKey> {
            val fallback = listOf(SystemKey.IREDO, SystemKey.MHD_TRUTNOV, SystemKey.PID, SystemKey.IDS_JMK, SystemKey.IDOL, SystemKey.CD, SystemKey.REGIOJET, SystemKey.FLIXBUS)
            val seen = mutableMapOf<SystemKey, Int>()
            fun rec(k: SystemKey, idx: Int) { if (k !in seen) seen[k] = idx }
            fun tokens(z: String) = z.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            fun hasIredo(z: String) = tokens(z).any { Regex("^I\\d+$").matches(it) }
            fun hasIdol(z: String) = tokens(z).any { Regex("^L\\d+$").matches(it) }
            fun hasJmk(z: String) = tokens(z).any { Regex("^B\\d+$").matches(it) }
            fun hasPid(z: String) = tokens(z).any { Regex("^(P|0|B|\\d{1,2})$").matches(it) }

            j.legs.forEachIndexed { idx, leg ->
                if (leg.isTransfer) return@forEachIndexed
                val agency = leg.trip?.agencyName?.lowercase() ?: ""
                val rsn = leg.trip?.routeShortName?.lowercase() ?: ""
                if ("regiojet" in agency) rec(SystemKey.REGIOJET, idx)
                if ("české dráhy" in agency) rec(SystemKey.CD, idx)
                if ("flix" in agency || "flix" in rsn) rec(SystemKey.FLIXBUS, idx)
                if ("mhd trutnov" in agency) rec(SystemKey.MHD_TRUTNOV, idx)
                val dz = leg.departureStop.zoneId
                val az = leg.arrivalStop.zoneId
                if (hasIredo(dz) && hasIredo(az)) rec(SystemKey.IREDO, idx)
                if (hasIdol(dz) && hasIdol(az)) rec(SystemKey.IDOL, idx)
                if (hasJmk(dz) && hasJmk(az)) rec(SystemKey.IDS_JMK, idx)
                if (hasPid(dz) && hasPid(az)) rec(SystemKey.PID, idx)
            }
            j.legs.forEachIndexed { idx, leg ->
                if (leg.isTransfer) return@forEachIndexed
                val dz = leg.departureStop.zoneId
                val az = leg.arrivalStop.zoneId
                if (hasIredo(dz) || hasIredo(az)) rec(SystemKey.IREDO, idx)
                if (hasIdol(dz) || hasIdol(az)) rec(SystemKey.IDOL, idx)
                if (hasJmk(dz) || hasJmk(az)) rec(SystemKey.IDS_JMK, idx)
                if (hasPid(dz) || hasPid(az)) rec(SystemKey.PID, idx)
            }

            return fallback.sortedBy { seen[it] ?: (999 + fallback.indexOf(it)) }
        }
    }
}
