package eu.openblue.transit.ui.main

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import eu.openblue.transit.data.CustomVehicleLayout
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.ParsedTicketData
import eu.openblue.transit.data.StoredTicket
import eu.openblue.transit.data.TicketCarrier
import eu.openblue.transit.data.TicketParser
import eu.openblue.transit.data.TicketWalletStore
import eu.openblue.transit.data.TrainCompositionInfo
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class StagedImport(
    val file: File,
    val mimeType: String,
    val rawName: String,
    val parsed: ParsedTicketData
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TicketsScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEn = tr("0", "1") == "1"
    LaunchedEffect(Unit) { TicketWalletStore.ensureLoaded(context) }

    var isParsing by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var stagedImport by remember { mutableStateOf<StagedImport?>(null) }
    var activeCarrierFilter by remember { mutableStateOf<TicketCarrier?>(null) }
    var viewingTicket by remember { mutableStateOf<StoredTicket?>(null) }

    // Auto-import PDF / QR image shared to OpenTransit via Android Share Sheet or "Open with"
    val pendingSharedUri by eu.openblue.transit.data.SharedTicketBus.pendingUri.collectAsState()
    LaunchedEffect(pendingSharedUri) {
        val uri = eu.openblue.transit.data.SharedTicketBus.consume() ?: return@LaunchedEffect
        isParsing = true
        importError = null
        val (rawName, _) = TicketWalletStore.resolveDisplayName(context, uri)
        val result = withContext(Dispatchers.IO) {
            runCatching { TicketWalletStore.stageAndParse(context, uri) }.getOrNull()
        }
        isParsing = false
        if (result != null) {
            stagedImport = StagedImport(result.first, result.second, rawName, result.third)
        } else {
            importError = if (isEn) "Could not read shared file ($rawName)." else "Nepodařilo se načíst sdílený soubor ($rawName)."
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            isParsing = true
            importError = null
            scope.launch {
                val (rawName, _) = TicketWalletStore.resolveDisplayName(context, uri)
                val result = withContext(Dispatchers.IO) {
                    runCatching { TicketWalletStore.stageAndParse(context, uri) }.getOrNull()
                }
                isParsing = false
                if (result != null) {
                    stagedImport = StagedImport(result.first, result.second, rawName, result.third)
                } else {
                    importError = if (isEn) "Could not read selected file ($rawName)." else "Nepodařilo se načíst vybraný soubor ($rawName)."
                }
            }
        }
    }

    val allTickets = TicketWalletStore.tickets
    val filteredTickets = remember(allTickets.size, activeCarrierFilter) {
        if (activeCarrierFilter == null) allTickets.toList()
        else allTickets.filter { it.carrier == activeCarrierFilter }
    }

    Box(modifier = modifier.fillMaxSize().background(WebColors.MainBg)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tr("Moje jízdenky", "My tickets"),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = WebColors.TextPrimary
                        )
                        Text(
                            tr("Peněženka QR / Aztec jízdenek offline", "Offline QR / Aztec ticket wallet"),
                            fontSize = 12.5.sp,
                            color = WebColors.TextSecondary
                        )
                    }
                    Surface(
                        color = WebColors.Accent,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable(enabled = !isParsing) {
                            picker.launch(arrayOf("application/pdf", "image/*"))
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                painter = painterResource(CoolIcons.Plus),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                tr("Importovat", "Import"),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            importError?.let { err ->
                item {
                    Surface(
                        color = Color(0x22FF002B),
                        border = BorderStroke(1.dp, Color(0xFFFF002B)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(err, fontSize = 12.5.sp, color = WebColors.TextPrimary, modifier = Modifier.weight(1f))
                            IconButton(onClick = { importError = null }, modifier = Modifier.size(26.dp)) {
                                Icon(painter = painterResource(CoolIcons.Close), contentDescription = null, tint = WebColors.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            if (allTickets.isNotEmpty()) {
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CarrierFilterChip(
                            label = tr("Vše (${allTickets.size})", "All (${allTickets.size})"),
                            selected = activeCarrierFilter == null,
                            accentColor = WebColors.Accent,
                            onClick = { activeCarrierFilter = null }
                        )
                        TicketCarrier.entries.forEach { c ->
                            val count = allTickets.count { it.carrier == c }
                            if (count > 0) {
                                CarrierFilterChip(
                                    label = "${c.label(isEn)} ($count)",
                                    selected = activeCarrierFilter == c,
                                    accentColor = Color(c.bgHex),
                                    onClick = { activeCarrierFilter = if (activeCarrierFilter == c) null else c }
                                )
                            }
                        }
                    }
                }
            }

            if (filteredTickets.isEmpty()) {
                item {
                    Surface(
                        color = WebColors.Surface1,
                        border = BorderStroke(1.dp, WebColors.BorderStrong),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                color = WebColors.AccentBg,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    painter = painterResource(CoolIcons.Ticket),
                                    contentDescription = null,
                                    tint = WebColors.Accent,
                                    modifier = Modifier.padding(14.dp).size(30.dp)
                                )
                            }
                            Text(
                                tr("Zatím tu nemáš žádné jízdenky", "No tickets saved yet"),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = WebColors.TextPrimary
                            )
                            Text(
                                tr(
                                    "Importuj PDF nebo QR jízdenku z ČD, RegioJetu nebo FlixBusu. Aplikace sama vytáhne QR / Aztec kód, trasu, datum i místo a vytvoří čistou digitální jízdenku v mobilu (100 % offline).",
                                    "Import a PDF or QR ticket from ČD, RegioJet, or FlixBus. OpenTransit extracts the QR / Aztec barcode, route, date, and seat into a clean native boarding pass (100% offline)."
                                ),
                                fontSize = 13.sp,
                                color = WebColors.TextSecondary
                            )
                            Button(
                                onClick = { picker.launch(arrayOf("application/pdf", "image/*")) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = WebColors.Accent,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(46.dp)
                            ) {
                                Icon(
                                    painter = painterResource(CoolIcons.Plus),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    tr("Importovat PDF / QR jízdenku", "Import PDF / QR ticket"),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            } else {
                items(filteredTickets, key = { it.id }) { ticket ->
                    TicketPassCard(
                        ticket = ticket,
                        isEn = isEn,
                        onClick = { viewingTicket = ticket },
                        onDelete = { TicketWalletStore.deleteTicket(context, ticket.id) }
                    )
                }
            }
        }

        if (isParsing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB3000000)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = WebColors.Surface1,
                    border = BorderStroke(1.dp, WebColors.BorderStrong),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = WebColors.Accent)
                        Text(
                            tr("Čtu QR / Aztec kód a údaje z jízdenky…", "Extracting QR / Aztec code and ticket info…"),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary
                        )
                    }
                }
            }
        }
    }

    stagedImport?.let { staged ->
        ImportTicketDialog(
            staged = staged,
            isEn = isEn,
            onDismiss = {
                runCatching { staged.file.delete() }
                stagedImport = null
            },
            onSave = { carrier, from, to, date, dep, arr, line, seat, cls, dir, price, paxCount, via, dist, code, paxName ->
                val saved = TicketWalletStore.saveStagedTicket(
                    context = context,
                    stagedFile = staged.file,
                    mimeType = staged.mimeType,
                    carrier = carrier,
                    fromStation = from,
                    toStation = to,
                    title = if (from.isNotBlank() && to.isNotBlank()) "$from → $to" else staged.rawName.substringBeforeLast('.'),
                    travelDate = date,
                    departureTime = dep,
                    arrivalTime = arr,
                    isValidityWindow = staged.parsed.isValidityWindow,
                    trainOrLine = line,
                    coachSeat = seat,
                    ticketClass = cls,
                    direction = dir,
                    price = price,
                    passengers = paxCount,
                    viaRoute = via,
                    distanceKm = dist,
                    ticketCode = code,
                    passengerName = paxName,
                    barcodeFormat = staged.parsed.barcodeFormat,
                    barcodeText = staged.parsed.barcodeText,
                    barcodeRawB64 = staged.parsed.barcodeRawB64
                )
                stagedImport = null
                viewingTicket = saved
            }
        )
    }

    viewingTicket?.let { t ->
        TicketPassViewerDialog(
            ticket = t,
            file = TicketWalletStore.fileFor(context, t),
            isEn = isEn,
            onDismiss = { viewingTicket = null },
            onDelete = {
                TicketWalletStore.deleteTicket(context, t.id)
                viewingTicket = null
            }
        )
    }
}

@Composable
private fun CarrierFilterChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) accentColor else WebColors.Surface2,
        border = BorderStroke(1.dp, if (selected) accentColor else WebColors.BorderStrong),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        val textColor = if (selected) {
            if (accentColor == Color(0xFFFFD000) || accentColor == Color(0xFF00FF66)) Color.Black else Color.White
        } else WebColors.TextSecondary
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TicketPassCard(
    ticket: StoredTicket,
    isEn: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = Color(ticket.carrier.bgHex)
    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.BorderStrong),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Carrier color accent bar on top of boarding pass
            Box(modifier = Modifier.fillMaxWidth().height(4.dp).background(accent))
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = accent,
                            shape = RoundedCornerShape(7.dp),
                            modifier = Modifier.height(26.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 9.dp)
                            ) {
                                Text(
                                    ticket.carrier.label(isEn),
                                    color = Color(ticket.carrier.fgHex),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (ticket.hasDecodedBarcode) {
                            Surface(
                                color = Color(0xFF00FF66),
                                shape = RoundedCornerShape(7.dp),
                                modifier = Modifier.size(26.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(
                                        painter = painterResource(CoolIcons.QrCode),
                                        contentDescription = ticket.barcodeFormat.ifBlank { "QR" },
                                        tint = Color.Black,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                        if (ticket.trainOrLine.isNotBlank()) {
                            Surface(
                                color = WebColors.Surface3,
                                shape = RoundedCornerShape(7.dp),
                                modifier = Modifier.height(26.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    Text(
                                        ticket.trainOrLine,
                                        color = WebColors.TextPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                        Icon(
                            painter = painterResource(CoolIcons.Trash),
                            contentDescription = tr("Smazat", "Delete"),
                            tint = WebColors.TextTertiary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (ticket.fromStation.isNotBlank() && ticket.toStation.isNotBlank()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            ticket.fromStation,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = WebColors.TextPrimary
                        )
                        Icon(
                            painter = painterResource(CoolIcons.ArrowRight),
                            contentDescription = null,
                            tint = WebColors.Accent,
                            modifier = Modifier.size(16.dp).align(Alignment.CenterVertically)
                        )
                        Text(
                            ticket.toStation,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = WebColors.TextPrimary
                        )
                    }
                } else {
                    Text(
                        ticket.title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = WebColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (ticket.travelDate.isNotBlank()) {
                        Text(ticket.travelDate, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextSecondary)
                    }
                    if (ticket.departureTime.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(ticket.departureTime, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                            if (ticket.arrivalTime.isNotBlank()) {
                                Icon(
                                    painter = painterResource(CoolIcons.ArrowRight),
                                    contentDescription = null,
                                    tint = WebColors.TextSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(ticket.arrivalTime, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                            }
                        }
                    }
                    if (ticket.coachSeat.isNotBlank()) {
                        Text(ticket.coachSeat, fontSize = 13.sp, color = WebColors.TextSecondary)
                    }
                    if (ticket.price.isNotBlank()) {
                        Text(ticket.price, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00FF66))
                    }
                    if (ticket.ticketCode.isNotBlank()) {
                        Text("#${ticket.ticketCode}", fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, color = WebColors.TextTertiary)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportTicketDialog(
    staged: StagedImport,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        carrier: TicketCarrier,
        from: String,
        to: String,
        date: String,
        dep: String,
        arr: String,
        line: String,
        seat: String,
        cls: String,
        dir: String,
        price: String,
        paxCount: String,
        via: String,
        dist: String,
        code: String,
        paxName: String
    ) -> Unit
) {
    val p = staged.parsed
    var carrier by remember(staged) { mutableStateOf(p.carrier) }
    var fromStation by remember(staged) { mutableStateOf(p.fromStation) }
    var toStation by remember(staged) { mutableStateOf(p.toStation) }
    var travelDate by remember(staged) {
        mutableStateOf(p.travelDate.ifBlank { SimpleDateFormat("d. M. yyyy", Locale.getDefault()).format(Date()) })
    }
    var depTime by remember(staged) { mutableStateOf(p.departureTime) }
    var arrTime by remember(staged) { mutableStateOf(p.arrivalTime) }
    var trainOrLine by remember(staged) { mutableStateOf(p.trainOrLine) }
    var coachSeat by remember(staged) { mutableStateOf(p.coachSeat) }
    var ticketClass by remember(staged) { mutableStateOf(p.ticketClass) }
    var direction by remember(staged) { mutableStateOf(p.direction) }
    var price by remember(staged) { mutableStateOf(p.price) }
    var passengers by remember(staged) { mutableStateOf(p.passengers) }
    var viaRoute by remember(staged) { mutableStateOf(p.viaRoute) }
    var distanceKm by remember(staged) { mutableStateOf(p.distanceKm) }
    var ticketCode by remember(staged) { mutableStateOf(p.ticketCode) }
    var passengerName by remember(staged) { mutableStateOf(p.passengerName) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.BorderStrong),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tr("Načtená jízdenka", "Parsed ticket"),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = WebColors.TextPrimary
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(
                            painter = painterResource(CoolIcons.Close),
                            contentDescription = null,
                            tint = WebColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Barcode extraction status banner
                val hasBarcode = p.barcodeText.isNotBlank() || p.barcodeRawB64.isNotBlank()
                Surface(
                    color = if (hasBarcode) Color(0xFF00FF66) else WebColors.Surface2,
                    border = BorderStroke(1.dp, if (hasBarcode) Color(0xFF00FF66) else WebColors.BorderStrong),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painter = painterResource(if (hasBarcode) CoolIcons.Check else CoolIcons.TriangleWarning),
                            contentDescription = null,
                            tint = if (hasBarcode) Color.Black else Color(0xFFFFD000),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            if (hasBarcode) tr(
                                "Kód (${p.barcodeFormat}) úspěšně dekódován! Zkontroluj údaje:",
                                "Barcode (${p.barcodeFormat}) decoded! Review details:"
                            ) else tr(
                                "QR/Aztec kód nebyl automaticky nalezen — uloží se i originál.",
                                "No QR/Aztec barcode auto-detected — original file will still be kept."
                            ),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (hasBarcode) Color.Black else WebColors.TextSecondary
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    TicketCarrier.entries.forEach { c ->
                        CarrierFilterChip(
                            label = c.label(isEn),
                            selected = carrier == c,
                            accentColor = Color(c.bgHex),
                            onClick = { carrier = c }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fromStation,
                        onValueChange = { fromStation = it },
                        label = { Text(tr("Odkud", "From")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = toStation,
                        onValueChange = { toStation = it },
                        label = { Text(tr("Kam", "To")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = travelDate,
                        onValueChange = { travelDate = it },
                        label = { Text(tr("Datum", "Date")) },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                    OutlinedTextField(
                        value = depTime,
                        onValueChange = { depTime = it },
                        label = {
                            Text(
                                if (p.isValidityWindow) tr("Platnost od", "Valid from")
                                else tr("Odjezd", "Dep")
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.weight(0.95f)
                    )
                    OutlinedTextField(
                        value = arrTime,
                        onValueChange = { arrTime = it },
                        label = {
                            Text(
                                if (p.isValidityWindow) tr("Platnost do", "Valid until")
                                else tr("Příjezd", "Arr")
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.weight(0.95f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ticketClass,
                        onValueChange = { ticketClass = it },
                        label = { Text(tr("Třída", "Class")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = direction,
                        onValueChange = { direction = it },
                        label = { Text(tr("Typ", "Type")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = price,
                        onValueChange = { price = it },
                        label = { Text(tr("Cena", "Price")) },
                        singleLine = true,
                        modifier = Modifier.weight(0.85f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = trainOrLine,
                        onValueChange = { trainOrLine = it },
                        label = { Text(tr("Vlak / spoj", "Train / line")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = coachSeat,
                        onValueChange = { coachSeat = it },
                        label = { Text(tr("Vůz / místo", "Car / seat")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (viaRoute.isNotBlank() || distanceKm.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (viaRoute.isNotBlank()) {
                            OutlinedTextField(
                                value = viaRoute,
                                onValueChange = { viaRoute = it },
                                label = { Text(tr("Přes", "Via")) },
                                singleLine = true,
                                modifier = Modifier.weight(1.3f)
                            )
                        }
                        if (distanceKm.isNotBlank()) {
                            OutlinedTextField(
                                value = distanceKm,
                                onValueChange = { distanceKm = it },
                                label = { Text(tr("Vzdálenost", "Distance")) },
                                singleLine = true,
                                modifier = Modifier.weight(0.7f)
                            )
                        }
                    }
                }

                if (passengers.isNotBlank()) {
                    OutlinedTextField(
                        value = passengers,
                        onValueChange = { passengers = it },
                        label = { Text(tr("Osoby / tarif", "Passengers / fare")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ticketCode,
                        onValueChange = { ticketCode = it },
                        label = { Text(tr("Číslo jízdenky", "Ticket code")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = passengerName,
                        onValueChange = { passengerName = it },
                        label = { Text(tr("Jméno", "Passenger")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = {
                        onSave(
                            carrier, fromStation, toStation, travelDate,
                            depTime, arrTime, trainOrLine, coachSeat,
                            ticketClass, direction, price, passengers,
                            viaRoute, distanceKm, ticketCode, passengerName
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WebColors.Accent,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text(
                        tr("Uložit jízdenku", "Save boarding pass"),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun TicketPassViewerDialog(
    ticket: StoredTicket,
    file: File,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current

    // Boost screen brightness to 100% for conductor scanner
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val prevBrightness = window?.attributes?.screenBrightness ?: -1f
        if (window != null) {
            val lp = window.attributes
            lp.screenBrightness = 1.0f
            window.attributes = lp
        }
        onDispose {
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = prevBrightness
                window.attributes = lp
            }
        }
    }

    var showOriginal by remember(ticket.id) { mutableStateOf(!ticket.hasDecodedBarcode) }
    var barcodeBmp by remember(ticket.id) { mutableStateOf<Bitmap?>(null) }
    var originalBmp by remember(ticket.id) { mutableStateOf<Bitmap?>(null) }
    var scale by remember(ticket.id, showOriginal) { mutableFloatStateOf(1f) }
    var offset by remember(ticket.id, showOriginal) { mutableStateOf(Offset.Zero) }

    // Parse coach & seat numbers from ticket.coachSeat (e.g. "Vůz 5, Místo 94", "5/94", "Car 368, Seat 25")
    val (reservedCoach, reservedSeat) = remember(ticket.coachSeat) {
        extractCoachAndSeat(ticket.coachSeat)
    }
    var loadingComposition by remember(ticket.id) { mutableStateOf(false) }
    var ticketComposition by remember(ticket.id) { mutableStateOf<TrainCompositionInfo?>(null) }
    var ticketCustomLayout by remember(ticket.id) { mutableStateOf<CustomVehicleLayout?>(null) }

    LaunchedEffect(ticket.id) {
        if (ticket.hasDecodedBarcode) {
            barcodeBmp = withContext(Dispatchers.Default) {
                TicketParser.generateBarcodeBitmap(ticket.barcodeFormat, ticket.barcodeText, ticket.barcodeRawB64, 760)
            }
        }
    }

    LaunchedEffect(ticket.id, ticket.trainOrLine, ticket.coachSeat) {
        if (ticket.trainOrLine.isNotBlank() && (reservedCoach != null || reservedSeat != null)) {
            loadingComposition = true
            val fetched = withContext(Dispatchers.IO) {
                runCatching {
                    val api = OpenTransitApi()
                    val cleanQuery = ticket.trainOrLine
                        .replace(Regex("""(?i)^vlak\s+"""), "")
                        .trim()
                    val numOnly = Regex("""\b(\d{2,5})\b""").find(cleanQuery)?.groupValues?.getOrNull(1)
                    val queries = buildList {
                        if (ticket.carrier == TicketCarrier.REGIOJET && numOnly != null) add("RegioJet $numOnly")
                        if (cleanQuery.isNotBlank()) add(cleanQuery)
                        if (numOnly != null && numOnly != cleanQuery) add(numOnly)
                    }.distinct()
                    val isoDate = Regex("""^(\d{1,2})\.(\d{1,2})\.(20\d{2})$""").find(ticket.travelDate)?.let { m ->
                        "${m.groupValues[3]}-${m.groupValues[2].padStart(2, '0')}-${m.groupValues[1].padStart(2, '0')}"
                    }
                    var best: eu.openblue.transit.data.TripSearchItem? = null
                    for (q in queries) {
                        var trips = api.searchTrips(q, date = isoDate, country = "cz", limit = 10)
                        if (trips.isEmpty() && isoDate != null) {
                            trips = api.searchTrips(q, date = null, country = "cz", limit = 10)
                        }
                        val match = trips.firstOrNull { it.routeType == 2 } ?: trips.firstOrNull()
                        if (match != null && match.tripId >= 0L) {
                            best = match
                            break
                        }
                    }
                    if (best != null) {
                        api.getTripInfo(best.tripId)
                    } else null
                }.getOrNull()
            }
            ticketComposition = fetched?.composition
            ticketCustomLayout = fetched?.customLayout
            loadingComposition = false
        }
    }

    LaunchedEffect(ticket.id, showOriginal) {
        if (showOriginal && originalBmp == null && file.exists()) {
            originalBmp = withContext(Dispatchers.IO) {
                if (ticket.isPdf) TicketParser.renderPdfPage(file, 0, 2.2f)
                else BitmapFactory.decodeFile(file.absolutePath)
            }
        }
    }

    val accent = Color(ticket.carrier.bgHex)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(WebColors.MainBg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WebColors.Surface1)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        painter = painterResource(CoolIcons.ArrowLeft),
                        contentDescription = tr("Zpět", "Back"),
                        tint = WebColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    ticket.carrier.label(isEn),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = WebColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (ticket.hasDecodedBarcode && file.exists()) {
                    Surface(
                        color = WebColors.Surface2,
                        border = BorderStroke(1.dp, WebColors.BorderStrong),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable { showOriginal = !showOriginal }
                    ) {
                        Text(
                            if (showOriginal) tr("Digitální karta", "Pass card") else tr("Originál", "Original"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = WebColors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(
                        painter = painterResource(CoolIcons.Trash),
                        contentDescription = tr("Smazat", "Delete"),
                        tint = WebColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (!showOriginal && ticket.hasDecodedBarcode) {
                // Native Apple/Google Wallet-style Boarding Pass
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = WebColors.Surface1,
                        border = BorderStroke(1.dp, WebColors.BorderStrong),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Carrier color header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(accent)
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    ticket.carrier.label(isEn),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(ticket.carrier.fgHex)
                                )
                                if (ticket.trainOrLine.isNotBlank()) {
                                    Text(
                                        ticket.trainOrLine,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(ticket.carrier.fgHex)
                                    )
                                }
                            }

                            // Route & times
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                if (ticket.fromStation.isNotBlank() && ticket.toStation.isNotBlank()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            ticket.fromStation,
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = WebColors.TextPrimary,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Icon(
                                            painter = painterResource(CoolIcons.ArrowRight),
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            ticket.toStation,
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = WebColors.TextPrimary,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                    }
                                } else {
                                    Text(
                                        ticket.title,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = WebColors.TextPrimary
                                    )
                                }

                                // Structured info grid — each piece of info in its own dedicated field
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (ticket.travelDate.isNotBlank()) {
                                        PassField(tr("DATUM", "DATE"), ticket.travelDate, Modifier.weight(1f))
                                    }
                                    if (ticket.departureTime.isNotBlank()) {
                                        PassField(
                                            if (ticket.isValidityWindow) tr("PLATNOST OD", "VALID FROM") else tr("ODJEZD", "DEPARTURE"),
                                            ticket.departureTime,
                                            Modifier.weight(1f)
                                        )
                                    }
                                    if (ticket.arrivalTime.isNotBlank()) {
                                        PassField(
                                            if (ticket.isValidityWindow) tr("PLATNOST DO", "VALID UNTIL") else tr("PŘÍJEZD", "ARRIVAL"),
                                            ticket.arrivalTime,
                                            Modifier.weight(1f)
                                        )
                                    }
                                }

                                if (ticket.ticketClass.isNotBlank() || ticket.direction.isNotBlank() || ticket.price.isNotBlank()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (ticket.ticketClass.isNotBlank()) {
                                            PassField(tr("TŘÍDA", "CLASS"), ticket.ticketClass, Modifier.weight(1f))
                                        }
                                        if (ticket.direction.isNotBlank()) {
                                            PassField(tr("TYP", "TYPE"), ticket.direction, Modifier.weight(1f))
                                        }
                                        if (ticket.price.isNotBlank()) {
                                            PassField(tr("CENA", "PRICE"), ticket.price, Modifier.weight(1f))
                                        }
                                    }
                                }

                                if (ticket.viaRoute.isNotBlank() || ticket.distanceKm.isNotBlank()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (ticket.viaRoute.isNotBlank()) {
                                            PassField(tr("PŘES", "VIA"), ticket.viaRoute, Modifier.weight(1.4f))
                                        }
                                        if (ticket.distanceKm.isNotBlank()) {
                                            PassField(tr("VZDÁLENOST", "DISTANCE"), ticket.distanceKm, Modifier.weight(0.6f))
                                        }
                                    }
                                }

                                if (ticket.coachSeat.isNotBlank()) {
                                    PassField(tr("VŮZ / MÍSTO", "COACH / SEAT"), ticket.coachSeat, Modifier.fillMaxWidth())
                                }

                                if (ticket.passengers.isNotBlank()) {
                                    PassField(tr("OSOBY / TARIF", "PASSENGERS / FARE"), ticket.passengers, Modifier.fillMaxWidth())
                                }

                                if (ticket.passengerName.isNotBlank()) {
                                    PassField(tr("CESTUJÍCÍ", "PASSENGER"), ticket.passengerName, Modifier.fillMaxWidth())
                                }

                                HorizontalDivider(color = WebColors.Border)

                                // Pure white razor-sharp re-generated QR / Aztec barcode box
                                Surface(
                                    color = Color.White,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        val bmp = barcodeBmp
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = ticket.barcodeFormat,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 280.dp)
                                            )
                                        } else {
                                            CircularProgressIndicator(color = WebColors.Accent)
                                        }
                                        if (ticket.ticketCode.isNotBlank()) {
                                            Text(
                                                ticket.ticketCode,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace,
                                                color = Color.Black
                                            )
                                        }
                                        Text(
                                            "${ticket.barcodeFormat.ifBlank { "QR" }} | ${tr("Jas na maximu", "Max brightness")}",
                                            fontSize = 11.sp,
                                            color = Color(0xFF555566)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Carriage plan with reserved coach & seat highlighted right under the ticket
                    if (loadingComposition) {
                        Surface(
                            color = WebColors.Surface1,
                            border = BorderStroke(1.dp, WebColors.Border),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = WebColors.Accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    tr("Načítám plánek vozu pro tvoji rezervaci…", "Loading carriage plan for your reservation…"),
                                    fontSize = 12.5.sp,
                                    color = WebColors.TextSecondary
                                )
                            }
                        }
                    } else {
                        ticketCustomLayout?.let { cl ->
                            CustomLayoutCard(layout = cl)
                        }
                        ticketComposition?.let { comp ->
                            TrainCompositionCard(
                                composition = comp,
                                initialCoachNumber = reservedCoach,
                                highlightedSeatNumber = reservedSeat
                            )
                        }
                    }
                }
            } else {
                // Original PDF / image fallback viewer with pinch-to-zoom
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color(0xFF0A0A0D))
                        .pointerInput(ticket.id) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = newScale
                                offset = if (newScale > 1f) offset + pan else Offset.Zero
                            }
                        }
                        .pointerInput(ticket.id) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.2f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else scale = 2.5f
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = originalBmp
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = ticket.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y
                                )
                        )
                    } else {
                        CircularProgressIndicator(color = WebColors.Accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun PassField(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = WebColors.TextTertiary)
        Text(value, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
    }
}

private fun extractCoachAndSeat(raw: String): Pair<String?, String?> {
    if (raw.isBlank()) return null to null
    val slash = Regex("""\b(\d{1,3})/(\d{1,3}[A-F]?)\b""").find(raw)
    if (slash != null) return slash.groupValues[1] to slash.groupValues[2]
    val coach = Regex("""(?i)(?:vůz|vuz|vozu|car|coach|wagen)\s*(?:č\.?\s*)?(\d{1,3})""").find(raw)?.groupValues?.getOrNull(1)
    val seat = Regex("""(?i)(?:místo|misto|sedadlo|seat|platz)\s*(?:č\.?\s*)?(\d{1,3}[A-F]?)""").find(raw)?.groupValues?.getOrNull(1)
    return coach to seat
}
