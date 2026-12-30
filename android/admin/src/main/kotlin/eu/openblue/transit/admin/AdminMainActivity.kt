package eu.openblue.transit.admin

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.launch

private val BgDark = Color(0xFF0B0C10)
private val S1 = Color(0xFF13151C)
private val S2 = Color(0xFF1B1E28)
private val BorderCol = Color(0xFF272C3A)
private val AccentBlue = Color(0xFF0066FF)
private val SkyCol = Color(0xFF38BDF8)
private val GreenCol = Color(0xFF22C55E)
private val OrangeCol = Color(0xFFFB923C)
private val RedCol = Color(0xFFEF4444)
private val TextPrimary = Color(0xFFF3F5FA)
private val TextSecondary = Color(0xFFA5AEC2)

class AdminMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentBlue,
                    background = BgDark,
                    surface = S1,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                AdminAppRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("ot_admin_prefs", Context.MODE_PRIVATE) }
    val api = remember {
        AdminApi().apply { bearerToken = prefs.getString("session_token", null) }
    }

    var checkingAuth by remember { mutableStateOf(true) }
    var signedInEmail by remember { mutableStateOf<String?>(null) }
    var authConfig by remember { mutableStateOf<AuthConfig?>(null) }
    var authError by remember { mutableStateOf<String?>(null) }
    var signingIn by remember { mutableStateOf(false) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var reloadingFeeds by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var overview by remember { mutableStateOf<AdminOverview?>(null) }
    var toilets by remember { mutableStateOf<List<AdminToilet>>(emptyList()) }
    var reports by remember { mutableStateOf<List<AdminReport>>(emptyList()) }
    var delays by remember { mutableStateOf<List<AdminDelay>>(emptyList()) }
    var shapes by remember { mutableStateOf<List<AdminShape>>(emptyList()) }
    var showAddToiletDialog by remember { mutableStateOf(false) }

    suspend fun refreshAll() {
        loading = true
        try {
            overview = api.getOverview()
            toilets = api.getToilets()
            reports = api.getReports()
            delays = api.getDelays()
            shapes = api.getShapes()
        } catch (e: SecurityException) {
            prefs.edit().remove("session_token").apply()
            api.bearerToken = null
            signedInEmail = null
            authError = "Relace vypršela, přihlas se znovu."
        } catch (e: Exception) {
            statusMessage = "Chyba: ${e.message}"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        authConfig = runCatching { api.getAuthConfig() }.getOrNull()
        val existingEmail = if (!api.bearerToken.isNullOrBlank()) runCatching { api.checkMe() }.getOrNull() else null
        if (existingEmail != null) {
            signedInEmail = existingEmail
            refreshAll()
        }
        checkingAuth = false
    }

    fun launchGoogleSignIn() {
        val cid = authConfig?.googleClientId.orEmpty()
        if (cid.isBlank()) {
            authError = "Na serveru není nastaveno OPENTRANSIT_GOOGLE_CLIENT_ID."
            return
        }
        signingIn = true
        authError = null
        scope.launch {
            try {
                val cm = CredentialManager.create(context)
                val option = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(cid)
                    .build()
                val req = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val res = cm.getCredential(context = context, request = req)
                val cred = res.credential
                if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                    val loginRes = api.loginWithGoogleIdToken(googleCred.idToken)
                    loginRes.onSuccess { session ->
                        prefs.edit().putString("session_token", session.token).apply()
                        signedInEmail = session.email
                        refreshAll()
                    }.onFailure { err ->
                        authError = err.message ?: "Přístup odepřen."
                    }
                } else {
                    authError = "Nepodporovaný typ přihlášení."
                }
            } catch (e: Exception) {
                authError = e.message ?: "Přihlášení přes Google selhalo."
            } finally {
                signingIn = false
            }
        }
    }

    if (checkingAuth) {
        Box(Modifier.fillMaxSize().background(BgDark), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AccentBlue)
        }
        return
    }

    if (signedInEmail == null) {
        Box(
            Modifier.fillMaxSize().background(BgDark).padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = S1,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, BorderCol),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.AdminPanelSettings, null, tint = SkyCol, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("OpenTransit Admin", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Přístup jen pro povolené Google účty administrátorů.",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(22.dp))
                    Button(
                        onClick = ::launchGoogleSignIn,
                        enabled = !signingIn,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        if (signingIn) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        } else {
                            Icon(Icons.Rounded.Login, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Přihlásit se přes Google", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (!authError.isNullOrBlank()) {
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            color = RedCol.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, RedCol.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                authError!!,
                                color = Color(0xFFFCA5A5),
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
        return
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = S1),
                title = {
                    Column {
                        Text("OpenTransit Admin", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                        Text(signedInEmail ?: "", fontSize = 11.5.sp, color = SkyCol)
                    }
                },
                actions = {
                    IconButton(onClick = { scope.launch { refreshAll() } }) {
                        Icon(Icons.Rounded.Refresh, "Obnovit", tint = TextPrimary)
                    }
                    IconButton(onClick = {
                        prefs.edit().remove("session_token").apply()
                        api.bearerToken = null
                        signedInEmail = null
                    }) {
                        Icon(Icons.Rounded.Logout, "Odhlásit", tint = RedCol)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = S1) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Dashboard, null) },
                    label = { Text("Přehled") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.Wc, null) },
                    label = { Text("WC (${toilets.size})") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Warning, null) },
                    label = { Text("Hlášení (${reports.size + delays.size})") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Rounded.Route, null) },
                    label = { Text("Trasy (${shapes.size})") }
                )
            }
        },
        floatingActionButton = {
            if (selectedTab == 1) {
                FloatingActionButton(
                    onClick = { showAddToiletDialog = true },
                    containerColor = AccentBlue,
                    contentColor = Color.White
                ) {
                    Icon(Icons.Rounded.Add, "Přidat WC")
                }
            }
        }
    ) { pad ->
        Column(modifier = Modifier.fillMaxSize().padding(pad)) {
            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AccentBlue)
            }
            statusMessage?.let { msg ->
                Surface(
                    color = S2,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(msg, color = SkyCol, fontSize = 12.5.sp)
                        TextButton(onClick = { statusMessage = null }) { Text("OK") }
                    }
                }
            }

            when (selectedTab) {
                0 -> OverviewTab(
                    ov = overview,
                    reloading = reloadingFeeds,
                    onReloadFeeds = {
                        scope.launch {
                            reloadingFeeds = true
                            val ok = runCatching { api.reloadFeeds() }.getOrDefault(false)
                            reloadingFeeds = false
                            statusMessage = if (ok) "RT feedy obnoveny" else "Reload selhal"
                            refreshAll()
                        }
                    }
                )
                1 -> ToiletsTab(
                    toilets = toilets,
                    onDelete = { id ->
                        scope.launch {
                            if (api.deleteToilet(id)) {
                                statusMessage = "WC smazáno"
                                refreshAll()
                            }
                        }
                    }
                )
                2 -> ReportsAndDelaysTab(
                    reports = reports,
                    delays = delays,
                    onDeleteReport = { id ->
                        scope.launch {
                            if (api.deleteReport(id)) {
                                statusMessage = "Hlášení smazáno"
                                refreshAll()
                            }
                        }
                    },
                    onDeleteDelay = { d ->
                        scope.launch {
                            if (api.deleteDelay(d.country, d.date, d.tripId)) {
                                statusMessage = "GPS zpoždění smazáno"
                                refreshAll()
                            }
                        }
                    }
                )
                3 -> ShapesTab(
                    shapes = shapes,
                    onDeleteShape = { key ->
                        scope.launch {
                            if (api.deleteShape(key)) {
                                statusMessage = "Úsek trasy smazán"
                                refreshAll()
                            }
                        }
                    }
                )
            }
        }
    }

    if (showAddToiletDialog) {
        var name by remember { mutableStateOf("") }
        var latStr by remember { mutableStateOf("") }
        var lonStr by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddToiletDialog = false },
            containerColor = S1,
            title = { Text("Přidat veřejné WC", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Název") }, singleLine = true)
                    OutlinedTextField(value = latStr, onValueChange = { latStr = it }, label = { Text("Latitude") }, singleLine = true)
                    OutlinedTextField(value = lonStr, onValueChange = { lonStr = it }, label = { Text("Longitude") }, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Poznámka") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val lat = latStr.toDoubleOrNull()
                    val lon = lonStr.toDoubleOrNull()
                    if (name.isNotBlank() && lat != null && lon != null) {
                        showAddToiletDialog = false
                        scope.launch {
                            if (api.addToilet(name.trim(), lat, lon, null, note.trim().ifBlank { null })) {
                                statusMessage = "WC přidáno"
                                refreshAll()
                            }
                        }
                    }
                }) { Text("Přidat") }
            },
            dismissButton = {
                TextButton(onClick = { showAddToiletDialog = false }) { Text("Zrušit") }
            }
        )
    }
}

@Composable
private fun OverviewTab(ov: AdminOverview?, reloading: Boolean, onReloadFeeds: () -> Unit) {
    if (ov == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Načítám přehled…", color = TextSecondary)
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("DAU / WAU / MAU", "${ov.dau} / ${ov.wau} / ${ov.mau}", "Anonymní ping", Modifier.weight(1f))
                KpiCard("API dotazy (24h)", "${ov.req24h}", "1h: ${ov.req1h} • 7d: ${ov.req7d}", Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiCard("Latence / Chyby", "${ov.avgLatencyMs} ms", "Chybovost: ${ov.errorRatePct} %", Modifier.weight(1f))
                KpiCard("RAM / Živé RT", "${ov.memoryMb} MB", "Vozidel: ${ov.activeRt} • Výluk: ${ov.disruptions}", Modifier.weight(1f))
            }
        }
        item {
            Button(
                onClick = onReloadFeeds,
                enabled = !reloading,
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(44.dp)
            ) {
                Icon(Icons.Rounded.Sync, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (reloading) "Obnovuji RT feedy…" else "Okamžitý reload GTFS-RT feedů", fontWeight = FontWeight.Bold)
            }
        }
        item {
            SectionCard("GTFS / RT feedy (JŘ od ${ov.baseDate})") {
                ov.feeds.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (k, v) ->
                            StatRowChip(k, v.toString(), Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
        item {
            SectionCard("Verze aplikace & Země (7 dní)") {
                val verText = if (ov.versions.isEmpty()) "Zatím bez dat" else ov.versions.joinToString("  •  ") { "${it.first}: ${it.second}" }
                val ccText = if (ov.countries.isEmpty()) "—" else ov.countries.joinToString("  •  ") { "${it.first}: ${it.second}" }
                Text("Verze: $verText", fontSize = 12.5.sp, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text("Země: $ccText", fontSize = 12.5.sp, color = SkyCol)
            }
        }
        item {
            SectionCard("Kategorie API dotazů (dnes)") {
                val catText = if (ov.categories.isEmpty()) "—" else ov.categories.joinToString("  •  ") { "${it.first}: ${it.second}" }
                Text(catText, fontSize = 12.5.sp, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun ToiletsTab(toilets: List<AdminToilet>, onDelete: (String) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (toilets.isEmpty()) {
            item { Text("Žádná komunitní WC.", color = TextSecondary) }
        }
        items(toilets, key = { it.id }) { w ->
            Surface(color = S1, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, BorderCol)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(w.name, fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 14.sp)
                        Text("${"%.5f".format(w.lat)}, ${"%.5f".format(w.lon)}", fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = TextSecondary)
                        if (!w.note.isNullOrBlank()) Text(w.note, fontSize = 12.sp, color = SkyCol)
                        Text("+${w.confirms} / -${w.goneVotes}", fontSize = 11.5.sp, color = GreenCol)
                    }
                    IconButton(onClick = { onDelete(w.id) }) {
                        Icon(Icons.Rounded.Delete, "Smazat", tint = RedCol)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsAndDelaysTab(
    reports: List<AdminReport>,
    delays: List<AdminDelay>,
    onDeleteReport: (String) -> Unit,
    onDeleteDelay: (AdminDelay) -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("HLÁŠENÍ CESTUJÍCÍCH (${reports.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SkyCol) }
        items(reports, key = { "r_${it.id}" }) { r ->
            Surface(color = S1, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, BorderCol)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${r.category} • #${r.tripId} (${r.country})", fontWeight = FontWeight.Bold, color = OrangeCol, fontSize = 13.5.sp)
                        if (r.note.isNotBlank()) Text(r.note, fontSize = 12.5.sp, color = TextPrimary)
                    }
                    IconButton(onClick = { onDeleteReport(r.id) }) {
                        Icon(Icons.Rounded.Delete, "Smazat", tint = RedCol)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(6.dp)); Text("ŽIVÁ GPS ZPOŽDĚNÍ (${delays.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SkyCol) }
        items(delays, key = { "d_${it.country}_${it.date}_${it.tripId}" }) { d ->
            Surface(color = S1, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, BorderCol)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${d.lineLabel.ifBlank { "#${d.tripId}" }} (${d.delaySeconds / 60} min)", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 13.5.sp)
                        Text(d.stopName, fontSize = 12.sp, color = TextSecondary)
                    }
                    IconButton(onClick = { onDeleteDelay(d) }) {
                        Icon(Icons.Rounded.Delete, "Smazat", tint = RedCol)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShapesTab(shapes: List<AdminShape>, onDeleteShape: (String) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (shapes.isEmpty()) {
            item { Text("Zatím žádné zmapované úseky tras.", color = TextSecondary) }
        }
        items(shapes, key = { it.key }) { s ->
            Surface(color = S1, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, BorderCol)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.key, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = TextPrimary)
                        Text(
                            "${s.mode.uppercase()} • ${if (s.mapMatched) "OSRM" else "GPS"} • ${s.pointCount} bodů • ${s.samples}×",
                            fontSize = 12.sp,
                            color = if (s.mapMatched) GreenCol else SkyCol
                        )
                    }
                    IconButton(onClick = { onDeleteShape(s.key) }) {
                        Icon(Icons.Rounded.Delete, "Smazat", tint = RedCol)
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(title: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Surface(color = S1, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, BorderCol), modifier = modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            Spacer(Modifier.height(4.dp))
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(sub, fontSize = 11.sp, color = SkyCol)
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = S1, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, BorderCol), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun StatRowChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(color = S2, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, BorderCol), modifier = modifier) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 12.sp, color = TextSecondary)
            Text(value, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = SkyCol)
        }
    }
}

