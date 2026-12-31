package eu.openblue.transit.ui.main

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import eu.openblue.transit.R
import eu.openblue.transit.data.AgeProfile
import eu.openblue.transit.service.AutoDetectController
import eu.openblue.transit.ui.theme.AppLang
import eu.openblue.transit.ui.theme.AppLanguage
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.LocalIsEnglish
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr

@Composable
fun SettingsScreen(
    state: MainUiState,
    vm: MainScreenViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val detectState by AutoDetectController.state.collectAsState()
    val appLanguage by AppLang.language.collectAsState()
    val isEnglish = LocalIsEnglish.current
    var bgLaunchTimeMs by remember { mutableLongStateOf(0L) }
    var ageDropdownOpen by remember { mutableStateOf(false) }
    var fareProfile by remember { mutableStateOf(eu.openblue.transit.data.FareProfileStore.load(context)) }
    var showFareProfileDialog by remember { mutableStateOf(false) }
    var showWrappedDialog by remember { mutableStateOf(false) }
    val wrappedStats = remember(showWrappedDialog) { eu.openblue.transit.data.TravelStatsStore.computeStats(context) }

    val installedVersionName = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0" }
            .getOrDefault("1.0")
    }

    val bgLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted && System.currentTimeMillis() - bgLaunchTimeMs < 400L) {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
            context.startActivity(intent)
        }
    }

    fun startAutoDetectAndRequestBg() {
        AutoDetectController.start(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val hasBg = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (hasFine && !hasBg) {
                bgLaunchTimeMs = System.currentTimeMillis()
                bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        }
    }

    val fgPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val locOk = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locOk) startAutoDetectAndRequestBg()
    }

    fun onToggleAutoDetect(enable: Boolean) {
        if (!enable) {
            AutoDetectController.stop(context)
            return
        }
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed += Manifest.permission.ACCESS_FINE_LOCATION
            needed += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isNotEmpty()) {
            fgPermLauncher.launch(needed.toTypedArray())
        } else {
            startAutoDetectAndRequestBg()
        }
    }

    Scaffold(
        containerColor = WebColors.MainBg,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WebColors.Surface1)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .size(40.dp)
                            .clickable(onClick = onBack)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(CoolIcons.ArrowLeft),
                                contentDescription = tr("Zpět", "Back"),
                                tint = WebColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Text(
                        tr("Nastavení", "Settings"),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = WebColors.TextPrimary
                    )
                }
                HorizontalDivider(color = WebColors.Border)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Section 0: Country selection (single-select)
            SettingsSection(title = tr("ZEMĚ A JÍZDNÍ ŘÁDY", "COUNTRY & TIMETABLES")) {
                CountryOptionRow(
                    countryCode = "cz",
                    title = tr("Česko", "Czechia"),
                    isBeta = false,
                    selected = state.selectedCountry == "cz",
                    onClick = { vm.setCountry("cz") }
                )
                HorizontalDivider(color = WebColors.Border)
                CountryOptionRow(
                    countryCode = "sk",
                    title = tr("Slovensko", "Slovakia"),
                    isBeta = false,
                    selected = state.selectedCountry == "sk",
                    onClick = { vm.setCountry("sk") }
                )
                HorizontalDivider(color = WebColors.Border)
                CountryOptionRow(
                    countryCode = "nl",
                    title = tr("Nizozemsko", "Netherlands"),
                    isBeta = false,
                    selected = state.selectedCountry == "nl",
                    onClick = { vm.setCountry("nl") }
                )
                HorizontalDivider(color = WebColors.Border)
                CountryOptionRow(
                    countryCode = "ch",
                    title = tr("Švýcarsko", "Switzerland"),
                    isBeta = false,
                    selected = state.selectedCountry == "ch",
                    onClick = { vm.setCountry("ch") }
                )
                HorizontalDivider(color = WebColors.Border)
                CountryOptionRow(
                    countryCode = "lu",
                    title = tr("Lucembursko", "Luxembourg"),
                    isBeta = false,
                    selected = state.selectedCountry == "lu",
                    onClick = { vm.setCountry("lu") }
                )
                HorizontalDivider(color = WebColors.Border)
                CountryOptionRow(
                    countryCode = "dk",
                    title = tr("Dánsko", "Denmark"),
                    isBeta = false,
                    selected = state.selectedCountry == "dk",
                    onClick = { vm.setCountry("dk") }
                )
                HorizontalDivider(color = WebColors.Border)
                CountryOptionRow(
                    countryCode = "ee",
                    title = tr("Estonsko", "Estonia"),
                    isBeta = false,
                    selected = state.selectedCountry == "ee",
                    onClick = { vm.setCountry("ee") }
                )
                HorizontalDivider(color = WebColors.Border)
                CountryOptionRow(
                    countryCode = "ie",
                    title = tr("Irsko", "Ireland"),
                    isBeta = false,
                    selected = state.selectedCountry == "ie",
                    onClick = { vm.setCountry("ie") }
                )
                HorizontalDivider(color = WebColors.Border)
                Text(
                    tr(
                        "Aplikace je hlavně pro Česko. Ostatní země (SK, NL, CH, LU, DK, EE, IE) jsou experimentální – fungovat můžou, ale nemusí.",
                        "Built primarily for Czechia. Other countries (SK, NL, CH, LU, DK, EE, IE) are experimental and may not always work reliably."
                    ),
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = WebColors.TextTertiary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }

            // Section 0b: Language selection
            SettingsSection(title = tr("JAZYK", "LANGUAGE")) {
                val langOptions = listOf(
                    Triple(AppLanguage.AUTO, tr("Automaticky (podle systému)", "Automatic (system)"), tr("Čeština / English", "Czech / English")),
                    Triple(AppLanguage.CS, "Čeština", "Czech"),
                    Triple(AppLanguage.EN, "English", "Angličtina")
                )
                langOptions.forEachIndexed { idx, (lang, title, sub) ->
                    val selected = appLanguage == lang
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { AppLang.set(context, lang) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                title,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (selected) WebColors.Accent else WebColors.TextPrimary
                            )
                            Text(
                                sub,
                                fontSize = 11.5.sp,
                                color = WebColors.TextTertiary
                            )
                        }
                        if (selected) {
                            Icon(
                                painter = painterResource(CoolIcons.Check),
                                contentDescription = null,
                                tint = WebColors.Accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (idx < langOptions.lastIndex) {
                        HorizontalDivider(color = WebColors.Border)
                    }
                }
            }

            // Section 1: Live Tracking & Auto-Detect
            SettingsSection(title = tr("ŽIVÉ SLEDOVÁNÍ A GPS", "LIVE TRACKING & GPS")) {
                SettingsToggleRow(
                    icon = CoolIcons.RadioTower,
                    title = tr("Auto-detekce jízdy", "Auto-detect rides"),
                    subtitle = if (detectState.isRunning) detectState.statusText else tr("Rozpozná nástup do spoje na pozadí a zeptá se", "Detects when you board transit in the background"),
                    checked = detectState.isRunning,
                    onCheckedChange = ::onToggleAutoDetect
                )
                HorizontalDivider(color = WebColors.Border)
                SettingsToggleRow(
                    icon = CoolIcons.MobileVibrate,
                    title = tr("Vibrace před výstupem", "Vibrate before alighting"),
                    subtitle = tr("Jemná dvojitá vibrace před cílovou zastávkou", "Gentle double vibration before your exit stop"),
                    checked = state.vibrateBeforeAlighting,
                    onCheckedChange = vm::setVibrateBeforeAlighting
                )
                HorizontalDivider(color = WebColors.Border)
                SettingsToggleRow(
                    icon = CoolIcons.Locate,
                    title = tr("Sdílet živá zpoždění (GPS)", "Share live delays (GPS)"),
                    subtitle = tr("Pomáhá ostatním zobrazovat přesné zpoždění spoje", "Helps others see accurate live delays"),
                    checked = state.shareLiveDelays,
                    onCheckedChange = vm::setShareLiveDelays
                )
                HorizontalDivider(color = WebColors.Border)
                androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshMappedSegmentsCount() }
                SettingsToggleRow(
                    icon = CoolIcons.Route,
                    title = tr("Mapovat trasy spojů (GPS)", "Map transit routes (GPS)"),
                    subtitle = if (state.mappedSegmentsCount > 0) {
                        tr(
                            "Při sledované jízdě anonymně mapuje silnici/trať mezi zastávkami • Zmapováno úseků: ${state.mappedSegmentsCount}",
                            "Anonymously maps road/rail geometry between stops during tracked rides • Mapped segments: ${state.mappedSegmentsCount}"
                        )
                    } else {
                        tr(
                            "Při sledované jízdě anonymně mapuje silnici/trať mezi zastávkami pro ostatní uživatele",
                            "Anonymously maps road/rail geometry between stops during tracked rides for other riders"
                        )
                    },
                    checked = state.contributeRouteShapes,
                    onCheckedChange = vm::setContributeRouteShapes
                )
                HorizontalDivider(color = WebColors.Border)
                SettingsToggleRow(
                    icon = CoolIcons.CircleInfo,
                    title = tr("Anonymní denní statistika", "Anonymous daily stats"),
                    subtitle = tr("1× denně odešle jen verzi aplikace, zemi a rotující hash (bez ID zařízení či polohy)", "Sends app version, country, and a rotating daily hash once per day (no device ID or location)"),
                    checked = state.shareAnonStats,
                    onCheckedChange = vm::setShareAnonStats
                )
                HorizontalDivider(color = WebColors.Border)
                SettingsToggleRow(
                    icon = CoolIcons.Gauge,
                    title = tr("Kompenzace výjezdu z geofencu", "Geofence exit compensation"),
                    subtitle = tr("Odečte čas výjezdu z 85m zóny zastávky pro přesnější odpočet", "Subtracts 85m stop-zone exit time for an accurate countdown"),
                    checked = state.compensateExitTime,
                    onCheckedChange = vm::setCompensateExitTime
                )
            }

            // Section 2: Offline Mode
            SettingsSection(title = tr("OFFLINE PŘÍSTUP", "OFFLINE ACCESS")) {
                val offInfo = state.offlineInfo
                val sizeMb = if (offInfo.sizeBytes > 0) String.format(java.util.Locale.US, "%.0f MB", offInfo.sizeBytes / (1024.0 * 1024.0)) else ""
                SettingsToggleRow(
                    icon = CoolIcons.CircleCheck,
                    title = tr("Offline jízdní řády v mobilu", "Offline timetables on device"),
                    subtitle = when {
                        state.isDownloadingOffline -> state.offlineDownloadLabel
                        offInfo.isDownloaded && state.offlineEnabled -> tr(
                            "Stažené od ${offInfo.baseDate} ($sizeMb) • funguje i bez internetu",
                            "Downloaded ${offInfo.baseDate} ($sizeMb) • works without internet"
                        )
                        offInfo.isDownloaded -> tr(
                            "Stažené v mobilu ($sizeMb), přepnutím aktivuješ",
                            "Downloaded on device ($sizeMb), toggle to enable"
                        )
                        else -> tr(
                            "Stáhne kompletní jízdní řády ČR (~40 MB) pro hledání offline",
                            "Downloads complete Czechia timetables (~40 MB) for offline search"
                        )
                    },
                    checked = state.offlineEnabled || state.isDownloadingOffline,
                    onCheckedChange = vm::toggleOfflineAccess
                )

                if (state.isDownloadingOffline) {
                    HorizontalDivider(color = WebColors.Border)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            color = WebColors.Accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "${state.offlineDownloadLabel} (${state.offlineDownloadProgress} %)",
                            fontSize = 12.5.sp,
                            color = WebColors.Accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else if (offInfo.isDownloaded) {
                    HorizontalDivider(color = WebColors.Border)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = WebColors.Surface2,
                            border = BorderStroke(1.dp, WebColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClick = vm::downloadOfflineTimetable)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(painter = painterResource(CoolIcons.RotateRight), contentDescription = null, tint = WebColors.Accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr("Aktualizovat data", "Update data"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextPrimary)
                            }
                        }
                        Surface(
                            color = WebColors.Surface2,
                            border = BorderStroke(1.dp, WebColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable(onClick = vm::deleteOfflineTimetable)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(painter = painterResource(CoolIcons.Trash), contentDescription = null, tint = WebColors.DangerText, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(tr("Smazat", "Delete"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = WebColors.DangerText)
                            }
                        }
                    }
                }

                if (state.offlineError != null) {
                    HorizontalDivider(color = WebColors.Border)
                    Text(
                        state.offlineError,
                        fontSize = 12.sp,
                        color = WebColors.DangerText,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            // Section 3: Search & Tariff defaults
            SettingsSection(title = tr("VYHLEDÁVÁNÍ A TARIF", "SEARCH & FARES")) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { ageDropdownOpen = true }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.User),
                            contentDescription = null,
                            tint = WebColors.Accent,
                            modifier = Modifier.size(21.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                tr("Výchozí věková kategorie", "Default passenger age"),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextPrimary
                            )
                            Text(
                                state.ageProfile.localizedLabel(isEnglish),
                                fontSize = 12.sp,
                                color = WebColors.TextSecondary
                            )
                        }
                        Icon(
                            painter = painterResource(CoolIcons.ChevronDown),
                            contentDescription = null,
                            tint = WebColors.TextTertiary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = ageDropdownOpen,
                        onDismissRequest = { ageDropdownOpen = false },
                        containerColor = WebColors.Surface2
                    ) {
                        AgeProfile.entries.forEach { profile ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        profile.localizedLabel(isEnglish),
                                        color = if (profile == state.ageProfile) WebColors.Accent else WebColors.TextPrimary,
                                        fontWeight = if (profile == state.ageProfile) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    vm.setAgeProfile(profile)
                                    ageDropdownOpen = false
                                }
                            )
                        }
                    }
                }

                HorizontalDivider(color = WebColors.Border)

                val hasDiscount = fareProfile.category != "adult" || fareProfile.hasIn25 || fareProfile.hasIn50 || fareProfile.hasLitacka
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showFareProfileDialog = true }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        painter = painterResource(CoolIcons.Ticket),
                        contentDescription = null,
                        tint = if (hasDiscount) Color(0xFF34D399) else WebColors.Accent,
                        modifier = Modifier.size(21.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tr("Slevy a slevové karty", "Discounts & railcards"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary
                        )
                        Text(
                            if (hasDiscount) fareProfile.shortBadge(isEnglish)
                            else tr("ISIC, In Karta (IN 25 / IN 50), Lítačka, senior…", "ISIC, In Karta (IN 25 / IN 50), Lítačka, senior…"),
                            fontSize = 12.sp,
                            color = if (hasDiscount) Color(0xFF34D399) else WebColors.TextSecondary
                        )
                    }
                    Icon(
                        painter = painterResource(CoolIcons.ChevronRight),
                        contentDescription = null,
                        tint = WebColors.TextTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                HorizontalDivider(color = WebColors.Border)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = state.recentRoutes.isNotEmpty()) { vm.clearRecentRoutes() }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        painter = painterResource(CoolIcons.Trash),
                        contentDescription = null,
                        tint = if (state.recentRoutes.isNotEmpty()) WebColors.DangerText else WebColors.TextTertiary,
                        modifier = Modifier.size(21.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tr("Vymazat nedávné trasy", "Clear recent routes"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.recentRoutes.isNotEmpty()) WebColors.TextPrimary else WebColors.TextTertiary
                        )
                        Text(
                            if (state.recentRoutes.isEmpty()) tr("Žádné uložené nedávné trasy", "No saved recent routes")
                            else tr("Uloženo ${state.recentRoutes.size} tras", "${state.recentRoutes.size} saved routes"),
                            fontSize = 12.sp,
                            color = WebColors.TextSecondary
                        )
                    }
                }
            }

            // Section 3: App & Updates
            SettingsSection(title = tr("APLIKACE A AKTUALIZACE", "APP & UPDATES")) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_app_logo),
                        contentDescription = null,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "OpenTransit v$installedVersionName",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = WebColors.TextPrimary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("by", fontSize = 11.sp, color = WebColors.TextTertiary)
                            Image(
                                painter = painterResource(id = R.drawable.openblue_logo),
                                contentDescription = "OpenBlue",
                                modifier = Modifier.size(12.dp)
                            )
                            Text("OpenBlue", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextSecondary)
                        }
                    }
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable { vm.checkForAppUpdate(manual = true) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.RotateRight),
                                contentDescription = null,
                                tint = WebColors.Accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(tr("Zkontrolovat", "Check"), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextPrimary)
                        }
                    }
                }

                if (state.updateCheckMessage != null || state.availableUpdate != null) {
                    HorizontalDivider(color = WebColors.Border)
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.updateCheckMessage != null) {
                            Text(
                                state.updateCheckMessage,
                                fontSize = 12.5.sp,
                                color = if (state.availableUpdate != null) WebColors.Accent else WebColors.TextSecondary
                            )
                        }
                        val upd = state.availableUpdate
                        if (upd != null) {
                            Button(
                                onClick = { vm.downloadAndInstallUpdate(context) },
                                enabled = !state.isDownloadingUpdate,
                                colors = ButtonDefaults.buttonColors(containerColor = WebColors.Accent, contentColor = Color.White),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.fillMaxWidth().height(38.dp)
                            ) {
                                if (state.isDownloadingUpdate) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(tr("Stahuji… ${state.updateProgress} %", "Downloading… ${state.updateProgress}%"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                } else {
                                    Icon(painter = painterResource(CoolIcons.Download), contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text(tr("Stáhnout a nainstalovat v${upd.versionName}", "Download & install v${upd.versionName}"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            SettingsSection(title = tr("PRŮVODCE NASTAVENÍM", "SETUP WIZARD")) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.openOnboarding() }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        painter = painterResource(CoolIcons.Route),
                        contentDescription = null,
                        tint = WebColors.Accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tr("Spustit úvodního průvodce znovu", "Re-run first-start setup"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary
                        )
                        Text(
                            tr("Země, tarif, rychlé zastávky, sledování, GPS a offline data", "Country, fares, quick stops, tracking, GPS & offline data"),
                            fontSize = 12.sp,
                            color = WebColors.TextSecondary
                        )
                    }
                    Icon(
                        painter = painterResource(CoolIcons.ChevronRight),
                        contentDescription = null,
                        tint = WebColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            SettingsSection(title = tr("STATISTIKY CEST", "TRAVEL STATS")) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showWrappedDialog = true }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        painter = painterResource(CoolIcons.Gauge),
                        contentDescription = null,
                        tint = WebColors.AccentLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "OpenTransit Wrapped",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary
                        )
                        Text(
                            if (wrappedStats.totalTrips > 0) {
                                val kmStr = String.format(java.util.Locale.US, "%.0f", wrappedStats.totalKm)
                                tr("${wrappedStats.totalTrips} cest • $kmStr km • ušetřeno CO₂", "${wrappedStats.totalTrips} trips • $kmStr km • CO₂ saved")
                            } else {
                                tr("Přehled tvých cest, kilometrů, zpoždění a CO₂", "Summary of your trips, distance, delays & CO₂")
                            },
                            fontSize = 12.sp,
                            color = WebColors.TextSecondary
                        )
                    }
                    Icon(
                        painter = painterResource(CoolIcons.ChevronRight),
                        contentDescription = null,
                        tint = WebColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showFareProfileDialog) {
        FareProfileDialog(
            initial = fareProfile,
            onSave = { updated ->
                eu.openblue.transit.data.FareProfileStore.save(context, updated)
                fareProfile = updated
                showFareProfileDialog = false
            },
            onDismiss = { showFareProfileDialog = false }
        )
    }

    if (showWrappedDialog) {
        TravelStatsDialog(
            stats = wrappedStats,
            onDismiss = { showWrappedDialog = false }
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(
            title,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = WebColors.TextSecondary,
            letterSpacing = 0.6.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.Border),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: Int,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = if (checked) WebColors.Accent else WebColors.TextTertiary,
            modifier = Modifier.size(21.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = WebColors.TextPrimary
            )
            Text(
                subtitle,
                fontSize = 12.sp,
                color = WebColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = WebColors.Accent,
                uncheckedThumbColor = WebColors.TextSecondary,
                uncheckedTrackColor = WebColors.Surface2,
                uncheckedBorderColor = WebColors.Border
            )
        )
    }
}


@Composable
private fun CountryOptionRow(
    countryCode: String,
    title: String,
    isBeta: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) WebColors.Accent.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CountryFlag(countryCode = countryCode)
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                title,
                fontSize = 14.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = WebColors.TextPrimary
            )
            if (isBeta) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = WebColors.Accent.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, WebColors.Accent.copy(alpha = 0.45f))
                ) {
                    Text(
                        "Beta",
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF7DD3FC)
                    )
                }
            }
        }
        if (selected) {
            Icon(painter = painterResource(CoolIcons.CircleCheck),
                contentDescription = "Vybráno",
                tint = WebColors.Accent,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .border(1.5.dp, WebColors.TextSecondary.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            )
        }
    }
}

@Composable
internal fun CountryFlag(countryCode: String) {
    val shape = RoundedCornerShape(10.dp)
    if (countryCode == "ch") {
        Box(
            modifier = Modifier.size(width = 30.dp, height = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(20.dp)
                    .clip(shape)
                    .border(0.75.dp, Color.White.copy(alpha = 0.16f), shape)
            ) {
                val s = size.minDimension
                drawRect(color = Color(0xFFFF002B), topLeft = Offset(0f, 0f), size = Size(s, s))
                drawRect(color = Color.White, topLeft = Offset(s * 0.406f, s * 0.188f), size = Size(s * 0.188f, s * 0.625f))
                drawRect(color = Color.White, topLeft = Offset(s * 0.188f, s * 0.406f), size = Size(s * 0.625f, s * 0.188f))
            }
        }
        return
    }
    Canvas(
        modifier = Modifier
            .size(width = 30.dp, height = 20.dp)
            .clip(shape)
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), shape)
    ) {
        val w = size.width
        val h = size.height
        if (countryCode == "nl") {
            val stripe = h / 3f
            drawRect(color = Color(0xFFFF002B), topLeft = Offset(0f, 0f), size = Size(w, stripe))
            drawRect(color = Color.White, topLeft = Offset(0f, stripe), size = Size(w, stripe))
            drawRect(color = Color(0xFF0044FF), topLeft = Offset(0f, stripe * 2f), size = Size(w, stripe))
        } else if (countryCode == "sk") {
            val stripe = h / 3f
            val skBlue = Color(0xFF0B4EA2)
            val skRed = Color(0xFFEE1C25)
            drawRect(color = Color.White, topLeft = Offset(0f, 0f), size = Size(w, stripe))
            drawRect(color = skBlue, topLeft = Offset(0f, stripe), size = Size(w, stripe))
            drawRect(color = skRed, topLeft = Offset(0f, stripe * 2f), size = Size(w, stripe))

            // Proper Slovak coat-of-arms shield (white border + red shield + blue triple peak + white double cross)
            val cx = w * 0.31f
            val top = h * 0.21f
            val shW = w * 0.27f
            val shH = h * 0.58f
            fun shieldPath(pad: Float): Path {
                val l = cx - shW / 2f - pad
                val r = cx + shW / 2f + pad
                val t = top - pad
                val midY = top + shH * 0.56f
                val b = top + shH + pad
                return Path().apply {
                    moveTo(l, t)
                    lineTo(r, t)
                    lineTo(r, midY)
                    quadraticTo(r, b - shH * 0.08f, cx, b)
                    quadraticTo(l, b - shH * 0.08f, l, midY)
                    close()
                }
            }
            // White outline
            drawPath(path = shieldPath(w * 0.022f), color = Color.White)
            // Red shield interior
            drawPath(path = shieldPath(0f), color = skRed)
            // Blue triple mountain at base of shield
            val hillsTop = top + shH * 0.68f
            val hillsBot = top + shH
            val hills = Path().apply {
                moveTo(cx - shW * 0.44f, top + shH * 0.78f)
                quadraticTo(cx - shW * 0.28f, hillsTop + shH * 0.04f, cx - shW * 0.14f, top + shH * 0.78f)
                quadraticTo(cx, hillsTop - shH * 0.08f, cx + shW * 0.14f, top + shH * 0.78f)
                quadraticTo(cx + shW * 0.28f, hillsTop + shH * 0.04f, cx + shW * 0.44f, top + shH * 0.78f)
                quadraticTo(cx + shW * 0.34f, hillsBot - shH * 0.05f, cx, hillsBot)
                quadraticTo(cx - shW * 0.34f, hillsBot - shH * 0.05f, cx - shW * 0.44f, top + shH * 0.78f)
                close()
            }
            drawPath(path = hills, color = skBlue)
            // White double cross
            val stemW = (shW * 0.13f).coerceAtLeast(1.2f)
            val barH = (shH * 0.10f).coerceAtLeast(1.1f)
            drawRect(
                color = Color.White,
                topLeft = Offset(cx - stemW / 2f, top + shH * 0.10f),
                size = Size(stemW, shH * 0.56f)
            )
            // Upper shorter crossbar
            val upperW = shW * 0.42f
            drawRect(
                color = Color.White,
                topLeft = Offset(cx - upperW / 2f, top + shH * 0.21f),
                size = Size(upperW, barH)
            )
            // Lower wider crossbar
            val lowerW = shW * 0.62f
            drawRect(
                color = Color.White,
                topLeft = Offset(cx - lowerW / 2f, top + shH * 0.40f),
                size = Size(lowerW, barH)
            )
        } else if (countryCode == "lu") {
            val stripe = h / 3f
            drawRect(color = Color(0xFFFF002B), topLeft = Offset(0f, 0f), size = Size(w, stripe))
            drawRect(color = Color.White, topLeft = Offset(0f, stripe), size = Size(w, stripe))
            drawRect(color = Color(0xFF008CFF), topLeft = Offset(0f, stripe * 2f), size = Size(w, stripe))
        } else if (countryCode == "dk") {
            drawRect(color = Color(0xFFFF002B), topLeft = Offset(0f, 0f), size = Size(w, h))
            drawRect(color = Color.White, topLeft = Offset(w * 0.29f, 0f), size = Size(w * 0.13f, h))
            drawRect(color = Color.White, topLeft = Offset(0f, h * 0.41f), size = Size(w, h * 0.18f))
        } else if (countryCode == "ee") {
            val stripe = h / 3f
            drawRect(color = Color(0xFF0044FF), topLeft = Offset(0f, 0f), size = Size(w, stripe))
            drawRect(color = Color(0xFF101012), topLeft = Offset(0f, stripe), size = Size(w, stripe))
            drawRect(color = Color.White, topLeft = Offset(0f, stripe * 2f), size = Size(w, stripe))
        } else if (countryCode == "ie") {
            val stripe = w / 3f
            drawRect(color = Color(0xFF00FF66), topLeft = Offset(0f, 0f), size = Size(stripe, h))
            drawRect(color = Color.White, topLeft = Offset(stripe, 0f), size = Size(stripe, h))
            drawRect(color = Color(0xFFFF5514), topLeft = Offset(stripe * 2f, 0f), size = Size(stripe, h))
        } else {
            drawRect(color = Color.White, topLeft = Offset(0f, 0f), size = Size(w, h / 2f))
            drawRect(color = Color(0xFFD7141A), topLeft = Offset(0f, h / 2f), size = Size(w, h / 2f))
            val triangle = Path().apply {
                moveTo(0f, 0f)
                lineTo(w * 0.5f, h * 0.5f)
                lineTo(0f, h)
                close()
            }
            drawPath(path = triangle, color = Color(0xFF11457E))
        }
    }
}
