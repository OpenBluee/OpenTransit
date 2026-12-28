package eu.openblue.transit.ui.main

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import eu.openblue.transit.data.StoredTicket
import eu.openblue.transit.data.TicketCarrier
import eu.openblue.transit.data.TicketWalletStore
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TicketsScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isEn = tr("0", "1") == "1"
    LaunchedEffect(Unit) { TicketWalletStore.ensureLoaded(context) }

    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var pendingFileName by remember { mutableStateOf("") }
    var activeCarrierFilter by remember { mutableStateOf<TicketCarrier?>(null) }
    var viewingTicket by remember { mutableStateOf<StoredTicket?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val (name, _) = TicketWalletStore.resolveDisplayName(context, uri)
            pendingFileName = name
            pendingUri = uri
        }
    }

    val allTickets = TicketWalletStore.tickets
    val filteredTickets = remember(allTickets.size, activeCarrierFilter) {
        if (activeCarrierFilter == null) allTickets.toList()
        else allTickets.filter { it.carrier == activeCarrierFilter }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(WebColors.MainBg)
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
                        tr("Uložené offline v mobilu (PDF a QR)", "Stored offline on device (PDF & QR)"),
                        fontSize = 12.5.sp,
                        color = WebColors.TextSecondary
                    )
                }
                Surface(
                    color = WebColors.Accent,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.clickable {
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
                                "Importuj PDF jízdenku nebo screenshot QR kódu z Českých drah, RegioJetu, FlixBusu nebo IREDO. Zůstanou uložené offline a při otevření se automaticky zvýší jas obrazovky pro čtečku průvodčího.",
                                "Import a PDF ticket or QR code screenshot from České dráhy, RegioJet, FlixBus, or IREDO. Saved 100% offline with automatic max brightness for ticket inspection."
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
                TicketWalletCard(
                    ticket = ticket,
                    isEn = isEn,
                    onClick = { viewingTicket = ticket },
                    onDelete = { TicketWalletStore.deleteTicket(context, ticket.id) }
                )
            }
        }
    }

    pendingUri?.let { uri ->
        ImportTicketDialog(
            rawFileName = pendingFileName,
            isEn = isEn,
            onDismiss = { pendingUri = null },
            onSave = { carrier, title, subtitle, travelDate ->
                val saved = TicketWalletStore.importTicket(context, uri, carrier, title, subtitle, travelDate)
                pendingUri = null
                if (saved != null) viewingTicket = saved
            }
        )
    }

    viewingTicket?.let { t ->
        TicketViewerDialog(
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

@Composable
private fun TicketWalletCard(
    ticket: StoredTicket,
    isEn: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.BorderStrong),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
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
                        color = Color(ticket.carrier.bgHex),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            ticket.carrier.label(isEn),
                            color = Color(ticket.carrier.fgHex),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = WebColors.Surface3,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            if (ticket.isPdf) "PDF" else "QR / IMG",
                            color = WebColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        painter = painterResource(CoolIcons.Trash),
                        contentDescription = tr("Smazat", "Delete"),
                        tint = WebColors.TextTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Text(
                ticket.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = WebColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val metaText = listOf(ticket.travelDate, ticket.subtitle)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                Text(
                    metaText.ifBlank { tr("Klepnutím otevřeš jízdenku", "Tap to open ticket") },
                    fontSize = 12.5.sp,
                    color = WebColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    painter = painterResource(CoolIcons.ChevronRight),
                    contentDescription = null,
                    tint = WebColors.TextTertiary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportTicketDialog(
    rawFileName: String,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onSave: (TicketCarrier, String, String, String) -> Unit
) {
    var carrier by remember(rawFileName) { mutableStateOf(TicketCarrier.detectFromName(rawFileName)) }
    var title by remember(rawFileName) {
        mutableStateOf(
            rawFileName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
        )
    }
    var travelDate by remember {
        mutableStateOf(SimpleDateFormat("d. M. yyyy", Locale.getDefault()).format(Date()))
    }
    var subtitle by remember { mutableStateOf("") }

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
                .padding(horizontal = 18.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tr("Uložit jízdenku", "Save ticket"),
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

                Text(
                    tr("Dopravce", "Carrier"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = WebColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(tr("Trasa / název (např. Praha → Brno)", "Route / title (e.g. Prague → Brno)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = travelDate,
                        onValueChange = { travelDate = it },
                        label = { Text(tr("Datum", "Date")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = subtitle,
                        onValueChange = { subtitle = it },
                        label = { Text(tr("Vůz / místo", "Car / seat")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = { onSave(carrier, title, subtitle, travelDate) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WebColors.Accent,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text(
                        tr("Uložit do jízdenek", "Save ticket"),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun TicketViewerDialog(
    ticket: StoredTicket,
    file: File,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current

    // Boost screen brightness to 100% while inspecting ticket so QR/Aztec scanners read instantly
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

    var pageIndex by remember(ticket.id) { mutableIntStateOf(0) }
    var pageCount by remember(ticket.id) { mutableIntStateOf(1) }
    var bitmap by remember(ticket.id) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(ticket.id) { mutableStateOf(false) }

    var scale by remember(ticket.id, pageIndex) { mutableFloatStateOf(1f) }
    var offset by remember(ticket.id, pageIndex) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(ticket.id, pageIndex) {
        loadError = false
        val rendered = withContext(Dispatchers.IO) {
            runCatching {
                if (ticket.isPdf) {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            pageCount = renderer.pageCount.coerceAtLeast(1)
                            val safeIdx = pageIndex.coerceIn(0, pageCount - 1)
                            renderer.openPage(safeIdx).use { page ->
                                val renderScale = 2.2f
                                val w = (page.width * renderScale).toInt().coerceAtMost(2400)
                                val h = (page.height * renderScale).toInt().coerceAtMost(3400)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(bmp).drawColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bmp
                            }
                        }
                    }
                } else {
                    pageCount = 1
                    BitmapFactory.decodeFile(file.absolutePath)
                }
            }.getOrNull()
        }
        bitmap = rendered
        if (rendered == null) loadError = true
    }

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
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color(ticket.carrier.bgHex),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                ticket.carrier.label(isEn),
                                color = Color(ticket.carrier.fgHex),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        if (ticket.travelDate.isNotBlank()) {
                            Text(ticket.travelDate, fontSize = 12.sp, color = WebColors.TextSecondary)
                        }
                    }
                    Text(
                        ticket.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = WebColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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

            if (ticket.subtitle.isNotBlank()) {
                Surface(
                    color = WebColors.Surface2,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        ticket.subtitle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WebColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // Zoomable ticket surface (white background for crisp QR/PDF contrast)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFF0A0A0D))
                    .pointerInput(ticket.id, pageIndex) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = newScale
                            offset = if (newScale > 1f) offset + pan else Offset.Zero
                        }
                    }
                    .pointerInput(ticket.id, pageIndex) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                val bmp = bitmap
                when {
                    bmp != null -> {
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
                    }
                    loadError -> {
                        Text(
                            tr("Soubor jízdenky se nepodařilo načíst.", "Could not render ticket file."),
                            color = WebColors.ObRed,
                            fontSize = 14.sp
                        )
                    }
                    else -> {
                        CircularProgressIndicator(color = WebColors.Accent)
                    }
                }
            }

            // Multi-page PDF pager + hint
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WebColors.Surface1)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (pageCount > 1) {
                    TextButton(
                        onClick = { if (pageIndex > 0) pageIndex-- },
                        enabled = pageIndex > 0
                    ) {
                        Text(tr("← Předchozí", "← Prev"))
                    }
                    Text(
                        tr("Strana ${pageIndex + 1} / $pageCount", "Page ${pageIndex + 1} / $pageCount"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WebColors.TextPrimary
                    )
                    TextButton(
                        onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                        enabled = pageIndex < pageCount - 1
                    ) {
                        Text(tr("Další →", "Next →"))
                    }
                } else {
                    Text(
                        tr("Přibliž dvěma prsty • Jas nastaven na maximum", "Pinch to zoom • Max brightness active"),
                        fontSize = 12.sp,
                        color = WebColors.TextSecondary
                    )
                }
            }
        }
    }
}

