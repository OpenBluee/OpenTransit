package eu.openblue.transit.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import eu.openblue.transit.data.AgeProfile
import eu.openblue.transit.data.StopItem
import eu.openblue.transit.service.AutoDetectController
import eu.openblue.transit.ui.theme.AppLang
import eu.openblue.transit.ui.theme.AppLanguage
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    state: MainUiState,
    vm: MainScreenViewModel,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val appLanguage by AppLang.language.collectAsState()

    var step by remember { mutableIntStateOf(0) }
    val totalSteps = 7

    var wantAutoDetect by remember { mutableStateOf(true) }
    var wantOfflineDownload by remember { mutableStateOf(state.selectedCountry == "cz") }

    var homeQuery by remember { mutableStateOf(state.homeStop?.name ?: "") }
    var homeSuggestions by remember { mutableStateOf<List<StopItem>>(emptyList()) }
    var homeFocused by remember { mutableStateOf(false) }

    var workQuery by remember { mutableStateOf(state.workStop?.name ?: "") }
    var workSuggestions by remember { mutableStateOf<List<StopItem>>(emptyList()) }
    var workFocused by remember { mutableStateOf(false) }

    var locGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    var notifGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        locGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        notifGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            results[Manifest.permission.POST_NOTIFICATIONS] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (locGranted && wantAutoDetect) {
            AutoDetectController.start(context)
        }
    }

    fun requestTrackingPermissions() {
        val perms = buildList {
            if (!locGranted) add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifGranted) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (perms.isNotEmpty()) {
            permissionLauncher.launch(perms.toTypedArray())
        } else if (wantAutoDetect) {
            AutoDetectController.start(context)
        }
    }

    LaunchedEffect(homeQuery, homeFocused, state.selectedCountry) {
        if (!homeFocused || homeQuery.trim().length < 2 || homeQuery == state.homeStop?.name) {
            homeSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(220)
        homeSuggestions = vm.searchStopsForOnboarding(homeQuery.trim())
    }

    LaunchedEffect(workQuery, workFocused, state.selectedCountry) {
        if (!workFocused || workQuery.trim().length < 2 || workQuery == state.workStop?.name) {
            workSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(220)
        workSuggestions = vm.searchStopsForOnboarding(workQuery.trim())
    }

    BackHandler(enabled = step > 0) {
        step = (step - 1).coerceAtLeast(0)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WebColors.MainBg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // OpenBlue dual-accent top bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(
                    Brush.horizontalGradient(
                        0.0f to WebColors.Accent,
                        0.78f to WebColors.Accent,
                        0.781f to WebColors.ObOrange,
                        1.0f to WebColors.ObOrange
                    )
                )
        )

        // Progress dots + Skip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(totalSteps) { idx ->
                    val isCurrent = idx == step
                    val isDone = idx < step
                    Box(
                        modifier = Modifier
                            .height(7.dp)
                            .width(if (isCurrent) 24.dp else 7.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isCurrent -> WebColors.Accent
                                    isDone -> WebColors.ObOrange
                                    else -> Color.White.copy(alpha = 0.18f)
                                }
                            )
                            .clickable { step = idx }
                    )
                }
            }

            if (step < totalSteps - 1) {
                Text(
                    tr("Přeskočit", "Skip"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = WebColors.TextSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onFinish() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Scrollable step content
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            when (step) {
                0 -> StepWelcome(
                    appLanguage = appLanguage,
                    onSelectLanguage = { AppLang.set(context, it) }
                )
                1 -> StepCountryAndTariff(
                    selectedCountry = state.selectedCountry,
                    selectedAge = state.ageProfile,
                    onSelectCountry = {
                        vm.setCountry(it)
                        wantOfflineDownload = it == "cz"
                    },
                    onSelectAge = vm::setAgeProfile
                )
                2 -> StepQuickStops(
                    homeStop = state.homeStop,
                    workStop = state.workStop,
                    homeQuery = homeQuery,
                    workQuery = workQuery,
                    homeSuggestions = homeSuggestions,
                    workSuggestions = workSuggestions,
                    onHomeQueryChange = { homeQuery = it; homeFocused = true },
                    onWorkQueryChange = { workQuery = it; workFocused = true },
                    onPickHome = { s ->
                        vm.setHomeStopDirect(s)
                        homeQuery = s.name
                        homeFocused = false
                        homeSuggestions = emptyList()
                    },
                    onClearHome = {
                        vm.clearHomeStop()
                        homeQuery = ""
                        homeSuggestions = emptyList()
                    },
                    onPickWork = { s ->
                        vm.setWorkStopDirect(s)
                        workQuery = s.name
                        workFocused = false
                        workSuggestions = emptyList()
                    },
                    onClearWork = {
                        vm.clearWorkStop()
                        workQuery = ""
                        workSuggestions = emptyList()
                    }
                )
                3 -> StepLiveTracking(
                    wantAutoDetect = wantAutoDetect,
                    locGranted = locGranted,
                    notifGranted = notifGranted,
                    vibrateBeforeAlighting = state.vibrateBeforeAlighting,
                    compensateExitTime = state.compensateExitTime,
                    onSelectAutoDetect = { enable ->
                        wantAutoDetect = enable
                        if (enable) requestTrackingPermissions()
                    },
                    onRequestPermissions = ::requestTrackingPermissions,
                    onToggleVibrate = vm::setVibrateBeforeAlighting,
                    onToggleCompensate = vm::setCompensateExitTime
                )
                4 -> StepGpsSharing(
                    shareLiveDelays = state.shareLiveDelays,
                    shareAnonStats = state.shareAnonStats,
                    onSelectShare = vm::setShareLiveDelays,
                    onToggleAnonStats = vm::setShareAnonStats
                )
                5 -> StepOfflineData(
                    selectedCountry = state.selectedCountry,
                    wantOfflineDownload = wantOfflineDownload,
                    alreadyDownloaded = state.offlineInfo != null,
                    onSelectOffline = { wantOfflineDownload = it }
                )
                else -> StepSummary(
                    selectedCountry = state.selectedCountry,
                    ageProfile = state.ageProfile,
                    homeStop = state.homeStop,
                    workStop = state.workStop,
                    autoDetect = wantAutoDetect,
                    vibrate = state.vibrateBeforeAlighting,
                    shareGps = state.shareLiveDelays,
                    offline = wantOfflineDownload
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        // Bottom navigation bar
        HorizontalDivider(color = WebColors.Border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (step > 0) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, WebColors.Border),
                    modifier = Modifier
                        .height(48.dp)
                        .clickable { step = (step - 1).coerceAtLeast(0) }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painterResource(CoolIcons.ArrowLeft),
                            contentDescription = tr("Zpět", "Back"),
                            tint = WebColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            val isLast = step == totalSteps - 1
            Button(
                onClick = {
                    if (isLast) {
                        if (wantAutoDetect && locGranted) {
                            AutoDetectController.start(context)
                        }
                        if (wantOfflineDownload && state.selectedCountry == "cz") {
                            vm.toggleOfflineAccess(true)
                            if (state.offlineInfo == null) {
                                vm.downloadOfflineTimetable()
                            }
                        }
                        onFinish()
                    } else {
                        if (step == 3 && wantAutoDetect && (!locGranted || !notifGranted)) {
                            requestTrackingPermissions()
                        }
                        step++
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isLast) WebColors.ObOrange else WebColors.Accent,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = when {
                        step == 0 -> tr("Začít nastavení", "Start setup")
                        isLast -> tr("Spustit OpenTransit", "Launch OpenTransit")
                        else -> tr("Pokračovat", "Continue")
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    painterResource(if (isLast) CoolIcons.Check else CoolIcons.ChevronRight),
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun StepWelcome(
    appLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit
) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(WebColors.Accent),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(CoolIcons.Route),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(28.dp)
        )
    }

    Spacer(Modifier.height(16.dp))
    Text(
        tr("Vítej v OpenTransit", "Welcome to OpenTransit"),
        fontSize = 24.sp,
        fontWeight = FontWeight.ExtraBold,
        color = WebColors.TextPrimary
    )
    Spacer(Modifier.height(6.dp))
    Text(
        tr(
            "Rychlé open-source vyhledávání spojení v 7 evropských zemích. Nastavíme si tarif, sledování jízdy i soukromí přesně podle tebe.",
            "Fast open-source transit across 7 European countries. Let's set up fares, live tracking, and privacy to match how you travel."
        ),
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        color = WebColors.TextSecondary
    )

    Spacer(Modifier.height(18.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FeatureHighlightRow(
            icon = CoolIcons.Route,
            iconBg = WebColors.Accent,
            iconTint = Color.White,
            title = tr("Spojení, tarify a plánky", "Routing, fares & layouts"),
            subtitle = tr("Nejrychlejší trasy, živá zpoždění, sdílená kola a plánky vlaků i metra", "Fastest routes, live delays, shared bikes, and train & metro floorplans")
        )
        FeatureHighlightRow(
            icon = CoolIcons.Locate,
            iconBg = WebColors.ObOrange,
            iconTint = Color.White,
            title = tr("Živá jízda & hlášení", "Live trip & reports"),
            subtitle = tr("Automatické sledování spoje i přes tunely a Waze hlášení cestujících", "Automatic stop tracking through tunnel dropouts and Waze-style reports")
        )
        FeatureHighlightRow(
            icon = CoolIcons.Download,
            iconBg = WebColors.ObGreen,
            iconTint = Color(0xFF041C0C),
            title = tr("Plně offline a bez účtu", "Full offline & no account"),
            subtitle = tr("Žádné trackery ani reklamy — vše běží přímo v telefonu", "No trackers or ads — everything stays on your device")
        )
    }

    Spacer(Modifier.height(20.dp))
    Text(
        tr("JAZYK / LANGUAGE", "LANGUAGE / JAZYK"),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = WebColors.TextSecondary
    )
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val langs = listOf(
            AppLanguage.AUTO to tr("Automaticky", "Auto"),
            AppLanguage.CS to "Čeština",
            AppLanguage.EN to "English"
        )
        langs.forEach { (lang, label) ->
            val selected = appLanguage == lang
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) WebColors.Accent.copy(alpha = 0.18f) else WebColors.Surface1,
                border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) WebColors.Accent else WebColors.Border),
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelectLanguage(lang) }
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) Color.White else WebColors.TextPrimary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepCountryAndTariff(
    selectedCountry: String,
    selectedAge: AgeProfile,
    onSelectCountry: (String) -> Unit,
    onSelectAge: (AgeProfile) -> Unit
) {
    Text(
        tr("Kde nejčastěji jezdíš?", "Where do you travel most?"),
        fontSize = 22.sp,
        fontWeight = FontWeight.ExtraBold,
        color = WebColors.TextPrimary
    )
    Spacer(Modifier.height(4.dp))
    Text(
        tr(
            "Aplikace je hlavně pro Česko. Ostatní země (SK, NL, CH, LU, DK, EE, IE) jsou experimentální – fungovat můžou, ale nemusí.",
            "Built primarily for Czechia. Other countries (SK, NL, CH, LU, DK, EE, IE) are experimental and may not always work reliably."
        ),
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = WebColors.TextSecondary
    )

    Spacer(Modifier.height(14.dp))
    val countries = listOf(
        "cz" to tr("Česko", "Czechia"),
        "sk" to tr("Slovensko", "Slovakia"),
        "nl" to tr("Nizozemsko", "Netherlands"),
        "ch" to tr("Švýcarsko", "Switzerland"),
        "lu" to tr("Lucembursko", "Luxembourg"),
        "dk" to tr("Dánsko", "Denmark"),
        "ee" to tr("Estonsko", "Estonia"),
        "ie" to tr("Irsko", "Ireland")
    )
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            countries.forEachIndexed { idx, (code, label) ->
                if (idx > 0) HorizontalDivider(color = WebColors.Border)
                val sel = selectedCountry == code
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (sel) WebColors.Accent.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { onSelectCountry(code) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CountryFlag(countryCode = code)
                    Text(
                        label,
                        fontSize = 14.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = WebColors.TextPrimary
                    )
                    Spacer(Modifier.weight(1f))
                    SelectionRadio(selected = sel)
                }
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            painterResource(CoolIcons.Banknote),
            contentDescription = null,
            tint = WebColors.Accent,
            modifier = Modifier.size(15.dp)
        )
        Text(
            tr("VĚKOVÁ KATEGORIE PRO TARIFY", "FARE / AGE PROFILE"),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = WebColors.TextSecondary
        )
    }
    Spacer(Modifier.height(8.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        AgeProfile.entries.forEach { age ->
            val sel = selectedAge == age
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (sel) WebColors.Accent else WebColors.Surface1,
                border = BorderStroke(1.dp, if (sel) WebColors.Accent else WebColors.Border),
                modifier = Modifier.clickable { onSelectAge(age) }
            ) {
                Text(
                    tr(age.label, age.labelEn),
                    fontSize = 12.sp,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                    color = if (sel) Color.White else WebColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun StepQuickStops(
    homeStop: StopItem?,
    workStop: StopItem?,
    homeQuery: String,
    workQuery: String,
    homeSuggestions: List<StopItem>,
    workSuggestions: List<StopItem>,
    onHomeQueryChange: (String) -> Unit,
    onWorkQueryChange: (String) -> Unit,
    onPickHome: (StopItem) -> Unit,
    onClearHome: () -> Unit,
    onPickWork: (StopItem) -> Unit,
    onClearWork: () -> Unit
) {
    Text(
        tr("Domov a Práce / škola", "Home & Work / school"),
        fontSize = 22.sp,
        fontWeight = FontWeight.ExtraBold,
        color = WebColors.TextPrimary
    )
    Spacer(Modifier.height(4.dp))
    Text(
        tr(
            "Nastav si časté zastávky pro vyhledání na jedno klepnutí. Ukládají se jen lokálně v telefonu — klidně přeskoč.",
            "Set your frequent stops for one-tap routing. Stored only on your device — feel free to skip."
        ),
        fontSize = 13.sp,
        color = WebColors.TextSecondary
    )

    // Real component preview of the Search Screen's Quick Stop shortcut bar
    Spacer(Modifier.height(14.dp))
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                tr("NÁHLED NA HLAVNÍ OBRAZOVCE", "PREVIEW ON SEARCH SCREEN"),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                color = WebColors.ObSky
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (homeStop != null) WebColors.Accent.copy(alpha = 0.16f) else WebColors.Surface2,
                    border = BorderStroke(1.dp, if (homeStop != null) WebColors.Accent else WebColors.Border),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            painterResource(CoolIcons.House),
                            contentDescription = null,
                            tint = if (homeStop != null) WebColors.Accent else WebColors.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            homeStop?.name ?: tr("Nastavit Domov", "Set Home"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (workStop != null) WebColors.Accent.copy(alpha = 0.16f) else WebColors.Surface2,
                    border = BorderStroke(1.dp, if (workStop != null) WebColors.Accent else WebColors.Border),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            painterResource(CoolIcons.Briefcase),
                            contentDescription = null,
                            tint = if (workStop != null) WebColors.Accent else WebColors.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            workStop?.name ?: tr("Práce / škola", "Work / school"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(14.dp))
    OnboardingStopField(
        icon = CoolIcons.House,
        label = tr("DOMOV", "HOME"),
        placeholder = tr("Vyhledat zastávku domova…", "Search home stop…"),
        query = homeQuery,
        hasSelection = homeStop != null,
        suggestions = homeSuggestions,
        onQueryChange = onHomeQueryChange,
        onSelect = onPickHome,
        onClear = onClearHome
    )

    Spacer(Modifier.height(12.dp))
    OnboardingStopField(
        icon = CoolIcons.Briefcase,
        label = tr("PRÁCE / ŠKOLA", "WORK / SCHOOL"),
        placeholder = tr("Vyhledat zastávku práce nebo školy…", "Search work or school stop…"),
        query = workQuery,
        hasSelection = workStop != null,
        suggestions = workSuggestions,
        onQueryChange = onWorkQueryChange,
        onSelect = onPickWork,
        onClear = onClearWork
    )
}

@Composable
private fun OnboardingStopField(
    @DrawableRes icon: Int,
    label: String,
    placeholder: String,
    query: String,
    hasSelection: Boolean,
    suggestions: List<StopItem>,
    onQueryChange: (String) -> Unit,
    onSelect: (StopItem) -> Unit,
    onClear: () -> Unit
) {
    Column {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, if (hasSelection) WebColors.Accent else WebColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    tint = if (hasSelection) WebColors.Accent else WebColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = WebColors.TextSecondary
                    )
                    Spacer(Modifier.height(2.dp))
                    Box {
                        if (query.isEmpty()) {
                            Text(placeholder, fontSize = 14.sp, color = WebColors.TextSecondary.copy(alpha = 0.65f))
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = WebColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            cursorBrush = SolidColor(WebColors.Accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                if (query.isNotEmpty()) {
                    Icon(
                        painterResource(CoolIcons.Close),
                        contentDescription = tr("Smazat", "Clear"),
                        tint = WebColors.TextSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = onClear)
                    )
                }
            }
        }
        if (suggestions.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = WebColors.Surface2,
                border = BorderStroke(1.dp, WebColors.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                Column {
                    suggestions.forEachIndexed { idx, s ->
                        if (idx > 0) HorizontalDivider(color = WebColors.Border)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(s) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painterResource(CoolIcons.MapPin),
                                contentDescription = null,
                                tint = WebColors.Accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                s.name,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = WebColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepLiveTracking(
    wantAutoDetect: Boolean,
    locGranted: Boolean,
    notifGranted: Boolean,
    vibrateBeforeAlighting: Boolean,
    compensateExitTime: Boolean,
    onSelectAutoDetect: (Boolean) -> Unit,
    onRequestPermissions: () -> Unit,
    onToggleVibrate: (Boolean) -> Unit,
    onToggleCompensate: (Boolean) -> Unit
) {
    Text(
        tr("Živé sledování jízdy", "Live trip tracking"),
        fontSize = 22.sp,
        fontWeight = FontWeight.ExtraBold,
        color = WebColors.TextPrimary
    )
    Spacer(Modifier.height(4.dp))
    Text(
        tr(
            "OpenTransit rozpozná, v jakém spoji jedeš, zobrazí živou kartu Aktuální s notifikací a po výpadku GPS v tunelu dopočítá projeté zastávky.",
            "OpenTransit detects which train or bus you boarded, opens the live Active Trip tab & notification, and recovers automatically after GPS tunnel dropouts."
        ),
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = WebColors.TextSecondary
    )

    // Real ActiveTripScreen component preview
    Spacer(Modifier.height(14.dp))
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(shape = RoundedCornerShape(7.dp), color = WebColors.Accent) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(painterResource(CoolIcons.Train), null, tint = Color.White, modifier = Modifier.size(13.dp))
                        Text("R 977", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                    }
                }
                Text(
                    "Praha hl.n. → Brno hl.n.",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = WebColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(shape = RoundedCornerShape(6.dp), color = WebColors.ObOrange) {
                    Text(
                        "+3 min",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            // Real stop-line timeline preview (circular dots + primary connector)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PreviewStopDotRow(tr("Kolín (aktuálně)", "Kolín (current)"), "08:42", isCurrent = true, isTarget = false)
                PreviewStopDotRow(tr("Pardubice hl.n.", "Pardubice hl.n."), "09:11", isCurrent = false, isTarget = false)
                PreviewStopDotRow(tr("Česká Třebová (výstup)", "Česká Třebová (exit)"), "09:49", isCurrent = false, isTarget = true)
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(painterResource(CoolIcons.BellRing), null, tint = WebColors.ObGreen, modifier = Modifier.size(14.dp))
                    Text(
                        tr("Výstup za 2 zastávky", "Exit in 2 stops"),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = WebColors.ObGreen
                    )
                }
                Surface(shape = RoundedCornerShape(999.dp), color = WebColors.ObOrange) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(painterResource(CoolIcons.Plus), null, tint = Color.White, modifier = Modifier.size(12.dp))
                        Text(tr("Nahlásit", "Report"), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(14.dp))
    ChoiceCard(
        icon = CoolIcons.Locate,
        title = tr("Zapnout automatické sledování", "Enable automatic live tracking"),
        subtitle = tr("Vyžádá polohu (GPS) a notifikace. Funguje i na pozadí.", "Requests location (GPS) & notifications. Works in background."),
        badgeText = tr("Doporučeno", "Recommended"),
        selected = wantAutoDetect,
        accentColor = WebColors.Accent,
        onClick = { onSelectAutoDetect(true) }
    )
    Spacer(Modifier.height(8.dp))
    ChoiceCard(
        icon = CoolIcons.Search,
        title = tr("Pouze ruční sledování", "Manual tracking only"),
        subtitle = tr("Sledování zapneš jen když sám klikneš na spoj.", "Only tracks when you manually tap a connection."),
        badgeText = null,
        selected = !wantAutoDetect,
        accentColor = WebColors.Accent,
        onClick = { onSelectAutoDetect(false) }
    )

    if (wantAutoDetect && (!locGranted || !notifGranted)) {
        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = WebColors.Accent.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, WebColors.Accent),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onRequestPermissions)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(painterResource(CoolIcons.MapPin), null, tint = WebColors.Accent, modifier = Modifier.size(16.dp))
                Text(
                    tr("Povolit GPS a notifikace teď", "Allow GPS & notifications now"),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                Icon(painterResource(CoolIcons.ChevronRight), null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    SettingToggleCard(
        icon = CoolIcons.BellRing,
        title = tr("Zavibrovat před výstupní zastávkou", "Vibrate before exit stop"),
        subtitle = tr("Upozorní tě předem, když máš sluchátka nebo koukáš do mobilu", "Alerts you ahead of time if you're wearing headphones"),
        checked = vibrateBeforeAlighting,
        onCheckedChange = onToggleVibrate
    )
    Spacer(Modifier.height(8.dp))
    SettingToggleCard(
        icon = CoolIcons.Clock,
        title = tr("Kompenzovat čas odchodu ze zastávky", "Compensate stop departure time"),
        subtitle = tr("Přesnější detekce průjezdu zastávkou u rychlých spojů", "More accurate stop-pass detection on express lines"),
        checked = compensateExitTime,
        onCheckedChange = onToggleCompensate
    )
}

@Composable
private fun PreviewStopDotRow(name: String, time: String, isCurrent: Boolean, isTarget: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (isCurrent || isTarget) 10.dp else 8.dp)
                .clip(CircleShape)
                .background(
                    when {
                        isCurrent -> WebColors.Accent
                        isTarget -> WebColors.ObOrange
                        else -> WebColors.Accent.copy(alpha = 0.45f)
                    }
                )
        )
        Text(
            name,
            fontSize = 12.5.sp,
            fontWeight = if (isCurrent || isTarget) FontWeight.Bold else FontWeight.Normal,
            color = if (isCurrent || isTarget) WebColors.TextPrimary else WebColors.TextSecondary,
            modifier = Modifier.weight(1f)
        )
        Text(
            time,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (isTarget) WebColors.ObOrange else WebColors.TextSecondary
        )
    }
}

@Composable
private fun StepGpsSharing(
    shareLiveDelays: Boolean,
    shareAnonStats: Boolean,
    onSelectShare: (Boolean) -> Unit,
    onToggleAnonStats: (Boolean) -> Unit
) {
    Text(
        tr("Sdílet anonymně zpoždění?", "Share live delays anonymously?"),
        fontSize = 22.sp,
        fontWeight = FontWeight.ExtraBold,
        color = WebColors.TextPrimary
    )
    Spacer(Modifier.height(4.dp))
    Text(
        tr(
            "Když jedeš sledovaným spojem, tvůj telefon může anonymně poslat aktuální zpoždění ostatním cestujícím na stejné lince.",
            "While riding a tracked trip, your phone can anonymously report its live delay to help other riders on the same line."
        ),
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = WebColors.TextSecondary
    )

    Spacer(Modifier.height(14.dp))
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                tr("JAK TO FUNGUJE", "HOW IT WORKS"),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                color = WebColors.ObSky
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FlowStepBox(
                    icon = CoolIcons.Train,
                    iconTint = WebColors.Accent,
                    title = tr("Tvůj spoj", "Your trip"),
                    sub = tr("projel zastávku", "passed stop"),
                    modifier = Modifier.weight(1f)
                )
                Icon(painterResource(CoolIcons.ChevronRight), null, tint = WebColors.ObOrange, modifier = Modifier.size(16.dp))
                FlowStepBox(
                    icon = CoolIcons.Clock,
                    iconTint = WebColors.ObOrange,
                    title = "+4 min",
                    sub = tr("spoj + poloha", "trip + coords"),
                    highlight = true,
                    modifier = Modifier.weight(1f)
                )
                Icon(painterResource(CoolIcons.ChevronRight), null, tint = WebColors.ObOrange, modifier = Modifier.size(16.dp))
                FlowStepBox(
                    icon = CoolIcons.Handshake,
                    iconTint = WebColors.ObGreen,
                    title = tr("Ostatní", "Riders"),
                    sub = tr("vidí realitu", "see real time"),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = WebColors.Surface2,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(painterResource(CoolIcons.Check), null, tint = WebColors.ObGreen, modifier = Modifier.size(13.dp))
                            Text(tr("CO SE POSÍLÁ", "SENT"), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = WebColors.ObGreen)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr("ID spoje, zastávka, zpoždění v sekundách a přibližná poloha spoje.", "Trip ID, stop index, delay in seconds, and approximate vehicle coordinates."),
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            color = WebColors.TextSecondary
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = WebColors.Surface2,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(painterResource(CoolIcons.Close), null, tint = WebColors.ObRed, modifier = Modifier.size(13.dp))
                            Text(tr("NEPOSÍLÁ SE", "NEVER SENT"), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = WebColors.ObRed)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tr("Žádný účet, ID telefonu ani historie tvých tras.", "No account, device ID, or personal trip history."),
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            color = WebColors.TextSecondary
                        )
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(14.dp))
    ChoiceCard(
        icon = CoolIcons.Handshake,
        title = tr("Ano, anonymně pomáhat ostatním", "Yes, share delays anonymously"),
        subtitle = tr("Zlepšuje přesnost hlavně u regionálních spojů bez GPS.", "Improves accuracy especially on regional lines without official GPS."),
        badgeText = tr("Doporučeno", "Recommended"),
        selected = shareLiveDelays,
        accentColor = WebColors.ObOrange,
        onClick = { onSelectShare(true) }
    )
    Spacer(Modifier.height(8.dp))
    ChoiceCard(
        icon = CoolIcons.BellOff,
        title = tr("Ne, nechat GPS jen v telefonu", "No, keep GPS strictly on device"),
        subtitle = tr("Žádná data z tvých jízd se na server neodesílají.", "No ride telemetry is ever sent to the server."),
        badgeText = null,
        selected = !shareLiveDelays,
        accentColor = WebColors.Accent,
        onClick = { onSelectShare(false) }
    )
    Spacer(Modifier.height(10.dp))
    SettingToggleCard(
        icon = CoolIcons.CircleInfo,
        title = tr("Anonymní denní statistika (ping)", "Anonymous daily stats (ping)"),
        subtitle = tr(
            "1× denně pošle jen verzi aplikace, zemi a rotující hash (bez ID zařízení či polohy).",
            "Sends app version, country, and a rotating daily hash once a day (no device ID or location)."
        ),
        checked = shareAnonStats,
        onCheckedChange = onToggleAnonStats
    )
}

@Composable
private fun FlowStepBox(
    @DrawableRes icon: Int,
    iconTint: Color,
    title: String,
    sub: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = WebColors.Surface2,
        border = BorderStroke(1.dp, if (highlight) WebColors.ObOrange else WebColors.Border),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(painterResource(icon), null, tint = iconTint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.height(5.dp))
            Text(title, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary, maxLines = 1)
            Text(sub, fontSize = 10.sp, color = WebColors.TextSecondary, maxLines = 1)
        }
    }
}

@Composable
private fun StepOfflineData(
    selectedCountry: String,
    wantOfflineDownload: Boolean,
    alreadyDownloaded: Boolean,
    onSelectOffline: (Boolean) -> Unit
) {
    Text(
        tr("Offline jízdní řády", "Offline timetables"),
        fontSize = 22.sp,
        fontWeight = FontWeight.ExtraBold,
        color = WebColors.TextPrimary
    )
    Spacer(Modifier.height(4.dp))
    Text(
        tr(
            "Chceš vyhledávat spojení i bez internetu, v tunelu nebo na slabém signálu ve vlaku?",
            "Want full route search even with no signal, in tunnels, or on weak train connections?"
        ),
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = WebColors.TextSecondary
    )

    // Real Offline status card preview matching SettingsScreen
    Spacer(Modifier.height(14.dp))
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(WebColors.ObGreen.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(CoolIcons.Download), null, tint = WebColors.ObGreen, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    tr("Lokální vyhledávání pod 20 ms", "Local search under 20 ms"),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = WebColors.TextPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    tr(
                        "Komprimovaný balíček (~80 MB). Jakmile vypadne signál, OpenTransit plynule přepne do offline režimu.",
                        "Compressed pack (~80 MB). Whenever signal drops, OpenTransit switches to local offline routing automatically."
                    ),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = WebColors.TextSecondary
                )
            }
        }
    }

    Spacer(Modifier.height(14.dp))
    if (selectedCountry == "cz") {
        ChoiceCard(
            icon = CoolIcons.Download,
            title = if (alreadyDownloaded) tr("Ponechat offline režim zapnutý", "Keep offline mode enabled") else tr("Stáhnout offline data na pozadí", "Download offline data in background"),
            subtitle = tr("Spustí se po dokončení průvodce, aplikaci můžeš hned používat.", "Starts right after setup finishes; you can use the app immediately."),
            badgeText = tr("Doporučeno", "Recommended"),
            selected = wantOfflineDownload,
            accentColor = WebColors.ObGreen,
            onClick = { onSelectOffline(true) }
        )
        Spacer(Modifier.height(8.dp))
    }
    ChoiceCard(
        icon = CoolIcons.Wifi,
        title = tr("Zatím používat jen online", "Online only for now"),
        subtitle = tr("Offline balíček si můžeš kdykoli zapnout v Nastavení.", "You can download offline data anytime in Settings."),
        badgeText = null,
        selected = !wantOfflineDownload || selectedCountry != "cz",
        accentColor = WebColors.Accent,
        onClick = { onSelectOffline(false) }
    )
}

@Composable
private fun StepSummary(
    selectedCountry: String,
    ageProfile: AgeProfile,
    homeStop: StopItem?,
    workStop: StopItem?,
    autoDetect: Boolean,
    vibrate: Boolean,
    shareGps: Boolean,
    offline: Boolean
) {
    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(WebColors.ObGreen),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(CoolIcons.CircleCheck),
            contentDescription = null,
            tint = Color(0xFF041C0C),
            modifier = Modifier.size(28.dp)
        )
    }

    Spacer(Modifier.height(14.dp))
    Text(
        tr("Vše je připraveno", "You're all set"),
        fontSize = 24.sp,
        fontWeight = FontWeight.ExtraBold,
        color = WebColors.TextPrimary
    )
    Spacer(Modifier.height(4.dp))
    Text(
        tr(
            "Tvoje volby jsou uložené a kdykoli je změníš v Nastavení.",
            "Your preferences are saved and can be changed anytime in Settings."
        ),
        fontSize = 13.sp,
        color = WebColors.TextSecondary
    )

    Spacer(Modifier.height(16.dp))
    val countryName = when (selectedCountry) {
        "sk" -> tr("Slovensko", "Slovakia")
        "nl" -> tr("Nizozemsko", "Netherlands")
        "ch" -> tr("Švýcarsko", "Switzerland")
        "lu" -> tr("Lucembursko", "Luxembourg")
        "dk" -> tr("Dánsko", "Denmark")
        "ee" -> tr("Estonsko", "Estonia")
        "ie" -> tr("Irsko", "Ireland")
        else -> tr("Česko", "Czechia")
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            SummaryItem(CoolIcons.Map, tr("Země", "Country"), countryName)
            HorizontalDivider(color = WebColors.Border)
            SummaryItem(CoolIcons.Banknote, tr("Tarif / věk", "Fare profile"), tr(ageProfile.label, ageProfile.labelEn))
            HorizontalDivider(color = WebColors.Border)
            SummaryItem(CoolIcons.House, tr("Domov", "Home"), homeStop?.name ?: tr("Nenastaveno", "Not set"))
            HorizontalDivider(color = WebColors.Border)
            SummaryItem(CoolIcons.Briefcase, tr("Práce / škola", "Work / school"), workStop?.name ?: tr("Nenastaveno", "Not set"))
            HorizontalDivider(color = WebColors.Border)
            SummaryItem(
                CoolIcons.Locate,
                tr("Živé sledování", "Live tracking"),
                if (autoDetect) tr("Automatické", "Automatic") else tr("Ruční", "Manual")
            )
            HorizontalDivider(color = WebColors.Border)
            SummaryItem(
                CoolIcons.BellRing,
                tr("Vibrace před výstupem", "Exit vibration"),
                if (vibrate) tr("Zapnuto", "On") else tr("Vypnuto", "Off")
            )
            HorizontalDivider(color = WebColors.Border)
            SummaryItem(
                CoolIcons.Handshake,
                tr("Anonymní sdílení GPS", "Anonymous GPS sharing"),
                if (shareGps) tr("Zapnuto", "On") else tr("Vypnuto", "Off")
            )
            HorizontalDivider(color = WebColors.Border)
            SummaryItem(
                CoolIcons.Download,
                tr("Offline jízdní řády", "Offline timetables"),
                if (offline && selectedCountry == "cz") tr("Stáhnout na pozadí", "Download in background") else tr("Online", "Online only")
            )
        }
    }
}

@Composable
private fun SummaryItem(@DrawableRes icon: Int, label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(painterResource(icon), null, tint = WebColors.Accent, modifier = Modifier.size(16.dp))
        Text(label, fontSize = 13.sp, color = WebColors.TextSecondary, modifier = Modifier.weight(1f))
        Text(
            value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = WebColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FeatureHighlightRow(
    @DrawableRes icon: Int,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(icon), null, tint = iconTint, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                Text(subtitle, fontSize = 11.5.sp, lineHeight = 15.5.sp, color = WebColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun ChoiceCard(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String,
    badgeText: String?,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accentColor.copy(alpha = 0.14f) else WebColors.Surface1,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accentColor else WebColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) accentColor else WebColors.Surface2),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    tint = if (selected && accentColor == WebColors.ObGreen) Color(0xFF041C0C) else if (selected) Color.White else WebColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        title,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = WebColors.TextPrimary,
                        maxLines = 2,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (badgeText != null) {
                        Surface(shape = RoundedCornerShape(5.dp), color = WebColors.ObOrange) {
                            Text(
                                badgeText,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontSize = 11.5.sp, lineHeight = 15.5.sp, color = WebColors.TextSecondary)
            }
            SelectionRadio(selected = selected, activeColor = accentColor)
        }
    }
}

@Composable
private fun SettingToggleCard(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = if (checked) WebColors.Accent else WebColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                Text(subtitle, fontSize = 11.sp, lineHeight = 15.sp, color = WebColors.TextSecondary)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = WebColors.Accent,
                    uncheckedThumbColor = WebColors.TextSecondary,
                    uncheckedTrackColor = WebColors.Surface2
                )
            )
        }
    }
}

@Composable
private fun SelectionRadio(selected: Boolean, activeColor: Color = WebColors.Accent) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(if (selected) activeColor else Color.Transparent)
            .border(
                width = 2.dp,
                color = if (selected) activeColor else Color.White.copy(alpha = 0.24f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                painterResource(CoolIcons.Check),
                contentDescription = null,
                tint = if (activeColor == WebColors.ObGreen) Color(0xFF041C0C) else Color.White,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}
