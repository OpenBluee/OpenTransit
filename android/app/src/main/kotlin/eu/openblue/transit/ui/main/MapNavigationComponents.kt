package eu.openblue.transit.ui.main

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import eu.openblue.transit.data.StopItem
import eu.openblue.transit.ui.theme.trStatic
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.openblue.transit.data.NavManeuverStep
import eu.openblue.transit.data.NavPlaceResult
import eu.openblue.transit.data.NavPlanResponse
import eu.openblue.transit.data.NavSegment
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.PublicToiletItem
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
        sin(dLon / 2) * sin(dLon / 2)
    return 2.0 * r * atan2(sqrt(a), sqrt(1.0 - a))
}

internal fun distanceToPolylineMeters(lat: Double, lon: Double, coords: List<Pair<Double, Double>>): Double {
    if (coords.isEmpty()) return Double.MAX_VALUE
    var minD = Double.MAX_VALUE
    for (pt in coords) {
        val d = haversineMeters(lat, lon, pt.first, pt.second)
        if (d < minD) minD = d
    }
    return minD
}

internal fun formatNavDistance(meters: Int): String =
    if (meters >= 1000) String.format(Locale.US, "%.1f km", meters / 1000.0) else "$meters m"

internal fun formatNavDuration(seconds: Int): String {
    val mins = (seconds / 60.0).roundToInt().coerceAtLeast(1)
    return if (mins >= 60) "${mins / 60} h ${mins % 60} min" else "$mins min"
}

internal fun createToiletPinDrawable(context: Context, fee: String?, isSelected: Boolean, source: String = "osm"): BitmapDrawable {
    val d = context.resources.displayMetrics.density
    val fill = when {
        source == "nouzovka" -> AndroidColor.parseColor("#EF4444")
        source == "guess" -> AndroidColor.parseColor("#A855F7")
        fee == "free" -> AndroidColor.parseColor("#10B981")
        fee == "paid" -> AndroidColor.parseColor("#F59E0B")
        else -> AndroidColor.parseColor("#38BDF8")
    }
    val label = when (source) {
        "nouzovka" -> "SOS"
        "guess" -> "WC?"
        else -> "WC"
    }
    val w = ((if (isSelected) 38f else 32f) * d).toInt()
    val h = ((if (isSelected) 24f else 20f) * d).toInt()
    val bmp = Bitmap.createBitmap(w + 6, h + 6, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val rect = RectF(3f, 3f, w + 3f, h + 3f)
    val r = h / 2f

    c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fill
        style = Paint.Style.FILL
    })
    c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (isSelected) AndroidColor.WHITE else AndroidColor.parseColor("#0F172A")
        style = Paint.Style.STROKE
        strokeWidth = (if (isSelected) 2.5f else 1.5f) * d
    })
    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (source == "nouzovka" || source == "guess") AndroidColor.WHITE else AndroidColor.parseColor("#090D16")
        textSize = (if (isSelected) 10.5f else 9f) * d
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    val ty = rect.centerY() - (tp.descent() + tp.ascent()) / 2f
    c.drawText(label, rect.centerX(), ty, tp)
    return BitmapDrawable(context.resources, bmp)
}

internal fun createUserLocationPuckDrawable(context: Context): BitmapDrawable {
    val d = context.resources.displayMetrics.density
    val sz = (22f * d).toInt()
    val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val cx = sz / 2f
    val cy = sz / 2f
    // Outer soft halo
    c.drawCircle(cx, cy, sz * 0.48f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(75, 0, 136, 255)
        style = Paint.Style.FILL
    })
    // White ring
    c.drawCircle(cx, cy, sz * 0.30f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    })
    // Inner OpenBlue dot
    c.drawCircle(cx, cy, sz * 0.22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#0066FF")
        style = Paint.Style.FILL
    })
    return BitmapDrawable(context.resources, bmp)
}

internal fun createDestPinDrawable(context: Context): BitmapDrawable {
    val d = context.resources.displayMetrics.density
    val sz = (24f * d).toInt()
    val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val cx = sz / 2f
    val cy = sz / 2f
    c.drawCircle(cx, cy, sz * 0.42f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#EF4444")
        style = Paint.Style.FILL
    })
    c.drawCircle(cx, cy, sz * 0.42f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * d
    })
    c.drawCircle(cx, cy, sz * 0.14f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    })
    return BitmapDrawable(context.resources, bmp)
}

@Composable
internal fun MapPlaceSearchOverlay(
    api: OpenTransitApi,
    countryCode: String,
    userLocation: Pair<Double, Double>?,
    onSelectDestination: (NavPlaceResult) -> Unit,
    onFindNearestToilet: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<NavPlaceResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            results = emptyList()
            searching = false
            return@LaunchedEffect
        }
        delay(260)
        searching = true
        results = runCatching {
            api.searchPlaces(
                query = q,
                lat = userLocation?.first,
                lon = userLocation?.second,
                country = countryCode
            )
        }.getOrDefault(emptyList())
        searching = false
    }

    Surface(
        color = WebColors.MainBg,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Search input header
            Surface(
                color = WebColors.Surface1,
                border = BorderStroke(1.dp, WebColors.Accent),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)
                ) {
                    Icon(
                        painter = painterResource(CoolIcons.ArrowLeft),
                        contentDescription = tr("Zpět", "Back"),
                        tint = WebColors.TextPrimary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { onClose() }
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = tr("Zadej adresu, ulici, zastávku nebo místo…", "Enter address, street, stop or place…"),
                                fontSize = 14.sp,
                                color = WebColors.TextTertiary
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = WebColors.TextPrimary, fontSize = 14.5.sp),
                            cursorBrush = SolidColor(WebColors.Accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searching) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = WebColors.Accent,
                            modifier = Modifier.size(16.dp)
                        )
                    } else if (query.isNotEmpty()) {
                        Icon(
                            painter = painterResource(CoolIcons.Close),
                            contentDescription = tr("Smazat", "Clear"),
                            tint = WebColors.TextSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { query = "" }
                        )
                    }
                }
            }

            // Origin indicator
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Icon(
                    painter = painterResource(CoolIcons.Locate),
                    contentDescription = null,
                    tint = WebColors.AccentLight,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (userLocation != null) {
                        tr("Start: Moje přesná poloha (GPS)", "Start: My exact location (GPS)")
                    } else {
                        tr("Start: Střed mapy (zapni GPS pro přesnou polohu)", "Start: Map center (enable GPS for exact location)")
                    },
                    fontSize = 12.sp,
                    color = WebColors.TextSecondary
                )
            }

            // Quick action: Nearest Public WC
            Surface(
                color = Color(0xFF0E2A22),
                border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.6f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onFindNearestToilet() }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF10B981).copy(alpha = 0.2f))
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.Toilet),
                            contentDescription = null,
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Nejbližší veřejné WC", "Nearest public toilet"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = tr("Najde nejbližší toalety a spustí pěší navigaci", "Find the closest public WC and navigate on foot"),
                            fontSize = 12.sp,
                            color = Color(0xFFA7F3D0)
                        )
                    }
                    Icon(
                        painter = painterResource(CoolIcons.ChevronRight),
                        contentDescription = null,
                        tint = Color(0xFF34D399),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Results list
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(results) { place ->
                    val iconRes = when (place.type) {
                        "stop" -> CoolIcons.Bus
                        "address" -> CoolIcons.House
                        else -> CoolIcons.MapPin
                    }
                    Surface(
                        color = WebColors.Surface1,
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectDestination(place) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)
                        ) {
                            Icon(
                                painter = painterResource(iconRes),
                                contentDescription = null,
                                tint = if (place.type == "stop") WebColors.AccentLight else WebColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = place.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WebColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (place.subtitle.isNotBlank()) {
                                    Text(
                                        text = place.subtitle,
                                        fontSize = 12.sp,
                                        color = WebColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (userLocation != null) {
                                val dist = haversineMeters(userLocation.first, userLocation.second, place.lat, place.lon).roundToInt()
                                Text(
                                    text = formatNavDistance(dist),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = WebColors.TextTertiary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PublicToiletBottomCard(
    toilet: PublicToiletItem,
    onNavigateWalk: () -> Unit,
    onNavigateTransit: () -> Unit,
    onVote: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val walkMin = ((toilet.distanceMeters / 75.0).roundToInt()).coerceAtLeast(1)
    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.BorderStrong),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when (toilet.fee) {
                                    "free" -> Color(0xFF10B981).copy(alpha = 0.2f)
                                    "paid" -> Color(0xFFF59E0B).copy(alpha = 0.2f)
                                    else -> Color(0xFF38BDF8).copy(alpha = 0.2f)
                                }
                            )
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.Toilet),
                            contentDescription = null,
                            tint = when (toilet.fee) {
                                "free" -> Color(0xFF34D399)
                                "paid" -> Color(0xFFFBBF24)
                                else -> Color(0xFF38BDF8)
                            },
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = toilet.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = WebColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${formatNavDistance(toilet.distanceMeters)} | ~$walkMin min ${tr("pěšky", "walk")}",
                            fontSize = 12.sp,
                            color = WebColors.TextSecondary
                        )
                    }
                }
                Icon(
                    painter = painterResource(CoolIcons.Close),
                    contentDescription = tr("Zavřít", "Close"),
                    tint = WebColors.TextSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { onDismiss() }
                )
            }

            // Real OSM metadata chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (toilet.fee == "free") {
                    ToiletMetaChip(tr("Zdarma", "Free"), Color(0xFF10B981), CoolIcons.Check)
                } else if (toilet.fee == "paid") {
                    val priceLabel = toilet.charge?.let { "${tr("Placené", "Paid")} ($it)" } ?: tr("Placené", "Paid")
                    ToiletMetaChip(priceLabel, Color(0xFFF59E0B), CoolIcons.Banknote)
                }
                if (toilet.wheelchair == "yes" || toilet.wheelchair == "limited") {
                    ToiletMetaChip(
                        if (toilet.wheelchair == "yes") tr("Bezbariérové", "Wheelchair OK") else tr("Částečně bezb.", "Limited access"),
                        Color(0xFF38BDF8),
                        CoolIcons.Wheelchair
                    )
                }
                if (toilet.changingTable) {
                    ToiletMetaChip(tr("Přebalovací pult", "Changing table"), Color(0xFFFB923C), CoolIcons.Baby)
                }
                if (!toilet.openingHours.isNullOrBlank()) {
                    ToiletMetaChip(toilet.openingHours, WebColors.TextSecondary, CoolIcons.Clock)
                }
                if (toilet.source == "community") {
                    ToiletMetaChip(
                        tr("Komunita (${toilet.confirms}x)", "Community (${toilet.confirms}x)"),
                        Color(0xFFA78BFA),
                        CoolIcons.User
                    )
                } else if (toilet.source == "osm_place") {
                    ToiletMetaChip(tr("Veřejný objekt", "Public building"), WebColors.AccentLight, CoolIcons.BuildingOffice)
                } else if (toilet.source == "guess") {
                    ToiletMetaChip(tr("Odhad / tip", "Smart guess"), Color(0xFFC084FC), CoolIcons.CircleInfo)
                } else if (toilet.source == "nouzovka") {
                    ToiletMetaChip(tr("NOUZOVKA", "EMERGENCY"), Color(0xFFF87171), CoolIcons.TriangleWarning)
                }
            }

            if ((toilet.source == "guess" || toilet.source == "nouzovka") && !toilet.operator.isNullOrBlank()) {
                Text(
                    text = toilet.operator,
                    fontSize = 12.sp,
                    color = if (toilet.source == "nouzovka") Color(0xFFFCA5A5) else Color(0xFFE9D5FF)
                )
            }

            if (toilet.source == "community" && toilet.communityId != null && onVote != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        color = Color(0xFF10B981).copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onVote("confirm") }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(vertical = 7.dp)
                        ) {
                            Icon(painterResource(CoolIcons.Check), null, tint = Color(0xFF34D399), modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(tr("Potvrdit (${toilet.confirms})", "Confirm (${toilet.confirms})"), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF34D399))
                        }
                    }
                    Surface(
                        color = Color(0xFFEF4444).copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onVote("gone") }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(vertical = 7.dp)
                        ) {
                            Icon(painterResource(CoolIcons.Close), null, tint = Color(0xFFF87171), modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(tr("Už neexistuje", "No longer here"), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFF87171))
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = Color(0xFF10B981),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onNavigateWalk() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(vertical = 11.dp)
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.Footprints),
                            contentDescription = null,
                            tint = Color(0xFF052E16),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = tr("Navigovat pěšky", "Walk here"),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF052E16)
                        )
                    }
                }
                Surface(
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, WebColors.BorderStrong),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.clickable { onNavigateTransit() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.Train),
                            contentDescription = null,
                            tint = WebColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = tr("MHD", "Transit"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToiletMetaChip(text: String, accent: Color, iconRes: Int) {
    Surface(
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = text,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun NavRoutePreviewSheet(
    destinationName: String,
    selectedMode: String,
    includeBikes: Boolean,
    plan: NavPlanResponse?,
    isLoading: Boolean,
    errorText: String?,
    onSelectMode: (String) -> Unit,
    onToggleBikes: () -> Unit,
    onStartNavigation: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.BorderStrong),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = destinationName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = WebColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (plan != null) {
                        Text(
                            text = "${formatNavDuration(plan.totalDurationSeconds)} | ${formatNavDistance(plan.totalDistanceMeters)} | ${tr("Příjezd", "ETA")} ${plan.arrivalTime}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.AccentLight
                        )
                    }
                }
                Icon(
                    painter = painterResource(CoolIcons.Close),
                    contentDescription = tr("Zavřít", "Close"),
                    tint = WebColors.TextSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { onClose() }
                )
            }

            // Mode selector row: MHD | Pěšky | Kolo/Nextbike
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val navModes = listOf(
                    Triple("transit", tr("MHD", "Transit"), CoolIcons.Train),
                    Triple("walk", tr("Pěšky", "Walk"), CoolIcons.Footprints),
                    Triple("bike", "Nextbike", CoolIcons.Bike)
                )
                navModes.forEach { (id, label, iconRes) ->
                    val active = selectedMode == id
                    Surface(
                        color = if (active) WebColors.Accent else WebColors.Surface2,
                        border = BorderStroke(1.dp, if (active) WebColors.Accent else WebColors.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectMode(id) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            Icon(
                                painter = painterResource(iconRes),
                                contentDescription = null,
                                tint = if (active) Color.White else WebColors.TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) Color.White else WebColors.TextPrimary
                            )
                        }
                    }
                }
            }

            if (selectedMode == "transit") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onToggleBikes() }
                        .padding(vertical = 2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.Bike),
                            contentDescription = null,
                            tint = if (includeBikes) Color(0xFF10B981) else WebColors.TextTertiary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = tr("Zahrnout Nextbike na dojezd", "Include Nextbike first/last mile"),
                            fontSize = 12.sp,
                            color = WebColors.TextSecondary
                        )
                    }
                    Surface(
                        color = if (includeBikes) Color(0xFF10B981).copy(alpha = 0.2f) else WebColors.Surface2,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (includeBikes) tr("ZAP", "ON") else tr("VYP", "OFF"),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (includeBikes) Color(0xFF34D399) else WebColors.TextTertiary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = WebColors.Accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = tr("Počítám trasu…", "Calculating route…"),
                        fontSize = 13.sp,
                        color = WebColors.TextSecondary
                    )
                }
            } else if (errorText != null) {
                Text(
                    text = errorText,
                    fontSize = 12.5.sp,
                    color = Color(0xFFF87171)
                )
            } else if (plan != null) {
                // Segment pills overview
                Column(
                    modifier = Modifier.heightIn(max = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    plan.segments.take(4).forEach { seg ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val segIcon = when {
                                seg.kind == "walk" -> CoolIcons.Footprints
                                seg.kind == "bike" -> CoolIcons.Bike
                                seg.mode == "tram" -> CoolIcons.Tram
                                seg.mode == "metro" -> CoolIcons.Subway
                                seg.mode == "bus" -> CoolIcons.Bus
                                else -> CoolIcons.Train
                            }
                            val segColor = when (seg.kind) {
                                "walk" -> Color(0xFF38BDF8)
                                "bike" -> Color(0xFF10B981)
                                else -> WebColors.Accent
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(segColor.copy(alpha = 0.2f))
                            ) {
                                Icon(
                                    painter = painterResource(segIcon),
                                    contentDescription = null,
                                    tint = segColor,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = seg.title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WebColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val detail = listOfNotNull(
                                    seg.departureTime?.let { dep -> seg.arrivalTime?.let { arr -> "$dep - $arr" } ?: dep },
                                    seg.platform?.let { "${tr("Nást.", "Plat.")} $it" },
                                    seg.subtitle
                                ).firstOrNull()
                                if (!detail.isNullOrBlank()) {
                                    Text(
                                        text = detail,
                                        fontSize = 11.sp,
                                        color = WebColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                text = formatNavDuration(seg.durationSeconds),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextTertiary
                            )
                        }
                    }
                }

                // Primary Start Navigation button
                Surface(
                    color = WebColors.Accent,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onStartNavigation() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(vertical = 12.dp)
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.Route),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = tr("Spustit navigaci", "Start navigation"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LiveNavigationTopBanner(
    segment: NavSegment,
    step: NavManeuverStep?,
    nextStep: NavManeuverStep?,
    distanceToNextManeuverMeters: Int,
    remainingTransitStops: Int?,
    nextTransitStopName: String?,
    isRerouting: Boolean,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isTransit = segment.kind == "transit"
    val bannerColor = when {
        isTransit && remainingTransitStops == 1 -> Color(0xFF059669)
        isTransit -> WebColors.Accent
        segment.kind == "bike" -> Color(0xFF047857)
        else -> Color(0xFF0F766E)
    }

    Surface(
        color = bannerColor,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 6.dp,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                // Big turn arrow or transit icon
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    if (isTransit) {
                        val iconRes = when (segment.mode) {
                            "tram" -> CoolIcons.Tram
                            "metro" -> CoolIcons.Subway
                            "bus" -> CoolIcons.Bus
                            else -> CoolIcons.Train
                        }
                        Icon(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    } else {
                        ManeuverArrowGlyph(
                            maneuverType = step?.maneuverType ?: "straight",
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    if (isRerouting) {
                        Text(
                            text = tr("Přepočítávám trasu…", "Rerouting…"),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    } else if (isTransit) {
                        val headerText = if (remainingTransitStops == 1) {
                            tr("Příští zastávka vystupuješ!", "Alight at the next stop!")
                        } else {
                            "${segment.lineName ?: "MHD"} | ${segment.headsign ?: segment.toStop ?: ""}"
                        }
                        Text(
                            text = headerText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = buildString {
                            if (remainingTransitStops != null && remainingTransitStops > 0) {
                                append(tr("Zbývá $remainingTransitStops zast.", "$remainingTransitStops stops left"))
                                if (!nextTransitStopName.isNullOrBlank()) append(" | ${tr("Příští", "Next")}: $nextTransitStopName")
                            } else {
                                append("${segment.fromStop ?: ""} -> ${segment.toStop ?: ""}")
                            }
                            if (!segment.platform.isNullOrBlank()) append(" | ${tr("Nást.", "Plat.")} ${segment.platform}")
                        }
                        Text(
                            text = sub,
                            fontSize = 12.5.sp,
                            color = Color.White.copy(alpha = 0.9f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = if (distanceToNextManeuverMeters > 0) {
                                "${tr("Za", "In")} ${formatNavDistance(distanceToNextManeuverMeters)}"
                            } else {
                                tr("Teď", "Now")
                            },
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = step?.instruction ?: segment.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.95f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Manual step prev/next buttons (useful indoors or to preview)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable { onNextStep() }
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.ArrowRight),
                            contentDescription = tr("Další krok", "Next step"),
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable { onPrevStep() }
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.ArrowLeft),
                            contentDescription = tr("Předchozí krok", "Previous step"),
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            if (!isTransit && nextStep != null) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.15f))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = tr("Poté:", "Then:"),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Text(
                        text = nextStep.instruction,
                        fontSize = 11.5.sp,
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun LiveNavigationBottomBar(
    remainingSeconds: Int,
    remainingMeters: Int,
    voiceEnabled: Boolean,
    onToggleVoice: () -> Unit,
    onRecenter: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val etaStr = remember(remainingSeconds) {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        fmt.format(Date(System.currentTimeMillis() + remainingSeconds * 1000L))
    }

    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.BorderStrong),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Column {
                Text(
                    text = formatNavDuration(remainingSeconds),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF34D399)
                )
                Text(
                    text = "${formatNavDistance(remainingMeters)} | ${tr("Příjezd", "ETA")} $etaStr",
                    fontSize = 12.sp,
                    color = WebColors.TextSecondary
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, WebColors.BorderStrong),
                    shape = CircleShape,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { onToggleVoice() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(if (voiceEnabled) CoolIcons.BellRing else CoolIcons.VolumeOff),
                            contentDescription = tr("Hlasová navigace", "Voice guidance"),
                            tint = if (voiceEnabled) WebColors.AccentLight else WebColors.TextTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Surface(
                    color = WebColors.Surface2,
                    border = BorderStroke(1.dp, WebColors.BorderStrong),
                    shape = CircleShape,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { onRecenter() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(CoolIcons.Locate),
                            contentDescription = tr("Vycentrovat", "Recenter"),
                            tint = WebColors.AccentLight,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Surface(
                    color = Color(0xFFDC2626),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.clickable { onStop() }
                ) {
                    Text(
                        text = tr("Ukončit", "End"),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ManeuverArrowGlyph(maneuverType: String, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val col = Color.White
        val p = Path()

        when (maneuverType) {
            "left", "sharp-left" -> {
                p.moveTo(w * 0.65f, h * 0.85f)
                p.lineTo(w * 0.65f, h * 0.35f)
                p.lineTo(w * 0.22f, h * 0.35f)
                drawPath(p, col, style = stroke)
                val head = Path().apply {
                    moveTo(w * 0.38f, h * 0.18f)
                    lineTo(w * 0.20f, h * 0.35f)
                    lineTo(w * 0.38f, h * 0.52f)
                }
                drawPath(head, col, style = stroke)
            }
            "right", "sharp-right" -> {
                p.moveTo(w * 0.35f, h * 0.85f)
                p.lineTo(w * 0.35f, h * 0.35f)
                p.lineTo(w * 0.78f, h * 0.35f)
                drawPath(p, col, style = stroke)
                val head = Path().apply {
                    moveTo(w * 0.62f, h * 0.18f)
                    lineTo(w * 0.80f, h * 0.35f)
                    lineTo(w * 0.62f, h * 0.52f)
                }
                drawPath(head, col, style = stroke)
            }
            "slight-left" -> {
                p.moveTo(w * 0.62f, h * 0.85f)
                p.lineTo(w * 0.62f, h * 0.52f)
                p.lineTo(w * 0.28f, h * 0.20f)
                drawPath(p, col, style = stroke)
                val head = Path().apply {
                    moveTo(w * 0.26f, h * 0.42f)
                    lineTo(w * 0.28f, h * 0.20f)
                    lineTo(w * 0.50f, h * 0.22f)
                }
                drawPath(head, col, style = stroke)
            }
            "slight-right" -> {
                p.moveTo(w * 0.38f, h * 0.85f)
                p.lineTo(w * 0.38f, h * 0.52f)
                p.lineTo(w * 0.72f, h * 0.20f)
                drawPath(p, col, style = stroke)
                val head = Path().apply {
                    moveTo(w * 0.50f, h * 0.22f)
                    lineTo(w * 0.72f, h * 0.20f)
                    lineTo(w * 0.74f, h * 0.42f)
                }
                drawPath(head, col, style = stroke)
            }
            "uturn" -> {
                p.moveTo(w * 0.68f, h * 0.82f)
                p.lineTo(w * 0.68f, h * 0.36f)
                p.cubicTo(w * 0.68f, h * 0.14f, w * 0.32f, h * 0.14f, w * 0.32f, h * 0.36f)
                p.lineTo(w * 0.32f, h * 0.72f)
                drawPath(p, col, style = stroke)
                val head = Path().apply {
                    moveTo(w * 0.18f, h * 0.56f)
                    lineTo(w * 0.32f, h * 0.74f)
                    lineTo(w * 0.46f, h * 0.56f)
                }
                drawPath(head, col, style = stroke)
            }
            "arrive" -> {
                drawCircle(col, radius = w * 0.28f, center = Offset(w * 0.5f, h * 0.42f), style = stroke)
                drawCircle(col, radius = w * 0.10f, center = Offset(w * 0.5f, h * 0.42f))
                drawLine(col, Offset(w * 0.5f, h * 0.70f), Offset(w * 0.5f, h * 0.88f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
            }
            else -> { // straight / depart / roundabout
                p.moveTo(w * 0.5f, h * 0.85f)
                p.lineTo(w * 0.5f, h * 0.18f)
                drawPath(p, col, style = stroke)
                val head = Path().apply {
                    moveTo(w * 0.30f, h * 0.38f)
                    lineTo(w * 0.50f, h * 0.16f)
                    lineTo(w * 0.70f, h * 0.38f)
                }
                drawPath(head, col, style = stroke)
            }
        }
    }
}

@Composable
internal fun AddCommunityToiletDialog(
    defaultLat: Double,
    defaultLon: Double,
    isUsingGps: Boolean,
    isSubmitting: Boolean,
    onSubmit: (name: String, fee: String?, charge: String?, wheelchair: String?, hours: String?, changing: Boolean, note: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var fee by remember { mutableStateOf<String?>("free") } // "free", "paid", null
    var charge by remember { mutableStateOf("") }
    var wheelchair by remember { mutableStateOf<String?>(null) } // "yes", "no", null
    var hours by remember { mutableStateOf("") }
    var changing by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.BorderStrong),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(painterResource(CoolIcons.Toilet), null, tint = Color(0xFF34D399), modifier = Modifier.size(20.dp))
                        Text(tr("Přidat veřejné WC", "Add public toilet"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                    }
                    Icon(
                        painterResource(CoolIcons.Close),
                        tr("Zavřít", "Close"),
                        tint = WebColors.TextSecondary,
                        modifier = Modifier.size(20.dp).clickable { onDismiss() }
                    )
                }

                Text(
                    text = if (isUsingGps) {
                        tr("Poloha: Moje GPS (${String.format(Locale.US, "%.5f, %.5f", defaultLat, defaultLon)})", "Location: My GPS (${String.format(Locale.US, "%.5f, %.5f", defaultLat, defaultLon)})")
                    } else {
                        tr("Poloha: Střed mapy (${String.format(Locale.US, "%.5f, %.5f", defaultLat, defaultLon)})", "Location: Map center (${String.format(Locale.US, "%.5f, %.5f", defaultLat, defaultLon)})")
                    },
                    fontSize = 11.5.sp,
                    color = WebColors.AccentLight
                )

                // Name input
                Surface(color = WebColors.Surface2, border = BorderStroke(1.dp, WebColors.Border), shape = RoundedCornerShape(10.dp)) {
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                        if (name.isEmpty()) Text(tr("Název (např. WC u náměstí, Nádraží…)", "Name (e.g. Square WC, Station…)"), fontSize = 13.sp, color = WebColors.TextTertiary)
                        BasicTextField(
                            value = name,
                            onValueChange = { name = it },
                            singleLine = true,
                            textStyle = TextStyle(color = WebColors.TextPrimary, fontSize = 13.5.sp),
                            cursorBrush = SolidColor(WebColors.Accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Fee selector
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("free" to tr("Zdarma", "Free"), "paid" to tr("Placené", "Paid"), null to tr("Nevím", "Unknown")).forEach { (v, lbl) ->
                        val active = fee == v
                        Surface(
                            color = if (active) Color(0xFF10B981).copy(alpha = 0.22f) else WebColors.Surface2,
                            border = BorderStroke(1.dp, if (active) Color(0xFF10B981) else WebColors.Border),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.weight(1f).clickable { fee = v }
                        ) {
                            Text(
                                lbl,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) Color(0xFF34D399) else WebColors.TextSecondary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                if (fee == "paid") {
                    Surface(color = WebColors.Surface2, border = BorderStroke(1.dp, WebColors.Border), shape = RoundedCornerShape(10.dp)) {
                        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)) {
                            if (charge.isEmpty()) Text(tr("Cena (např. 10 Kč)", "Price (e.g. 10 CZK)"), fontSize = 12.5.sp, color = WebColors.TextTertiary)
                            BasicTextField(value = charge, onValueChange = { charge = it }, singleLine = true, textStyle = TextStyle(color = WebColors.TextPrimary, fontSize = 13.sp), cursorBrush = SolidColor(WebColors.Accent), modifier = Modifier.fillMaxWidth())
                        }
                    }
                }

                // Wheelchair & Changing table chips
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    val wcOk = wheelchair == "yes"
                    Surface(
                        color = if (wcOk) Color(0xFF38BDF8).copy(alpha = 0.2f) else WebColors.Surface2,
                        border = BorderStroke(1.dp, if (wcOk) Color(0xFF38BDF8) else WebColors.Border),
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.weight(1f).clickable { wheelchair = if (wcOk) null else "yes" }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                            Icon(painterResource(CoolIcons.Wheelchair), null, tint = if (wcOk) Color(0xFF38BDF8) else WebColors.TextSecondary, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Bezbariérové", "Wheelchair"), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = if (wcOk) Color(0xFF38BDF8) else WebColors.TextSecondary)
                        }
                    }
                    Surface(
                        color = if (changing) Color(0xFFFB923C).copy(alpha = 0.2f) else WebColors.Surface2,
                        border = BorderStroke(1.dp, if (changing) Color(0xFFFB923C) else WebColors.Border),
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.weight(1f).clickable { changing = !changing }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                            Icon(painterResource(CoolIcons.Baby), null, tint = if (changing) Color(0xFFFB923C) else WebColors.TextSecondary, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Přebalovák", "Changing"), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = if (changing) Color(0xFFFB923C) else WebColors.TextSecondary)
                        }
                    }
                }

                // Opening hours + optional note
                Surface(color = WebColors.Surface2, border = BorderStroke(1.dp, WebColors.Border), shape = RoundedCornerShape(10.dp)) {
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)) {
                        if (hours.isEmpty()) Text(tr("Otevírací doba (volitelné, např. 24/7 nebo 8-20)", "Opening hours (optional, e.g. 24/7)"), fontSize = 12.5.sp, color = WebColors.TextTertiary)
                        BasicTextField(value = hours, onValueChange = { hours = it }, singleLine = true, textStyle = TextStyle(color = WebColors.TextPrimary, fontSize = 13.sp), cursorBrush = SolidColor(WebColors.Accent), modifier = Modifier.fillMaxWidth())
                    }
                }

                Surface(
                    color = Color(0xFF10B981),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !isSubmitting) {
                        onSubmit(
                            name.ifBlank { "Veřejné WC" },
                            fee,
                            charge.ifBlank { null },
                            wheelchair,
                            hours.ifBlank { null },
                            changing,
                            note.ifBlank { null }
                        )
                    }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.padding(vertical = 11.dp)) {
                        if (isSubmitting) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = Color(0xFF052E16), modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(tr("Uložit WC na mapu", "Save WC to map"), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF052E16))
                    }
                }
            }
        }
    }
}

@Composable
internal fun FareProfileDialog(
    initial: eu.openblue.transit.data.FareProfile,
    onSave: (eu.openblue.transit.data.FareProfile) -> Unit,
    onDismiss: () -> Unit
) {
    var category by remember { mutableStateOf(initial.category) }
    var hasIn25 by remember { mutableStateOf(initial.hasIn25) }
    var hasIn50 by remember { mutableStateOf(initial.hasIn50) }
    var hasLitacka by remember { mutableStateOf(initial.hasLitacka) }

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.BorderStrong),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(painterResource(CoolIcons.Ticket), null, tint = Color(0xFF34D399), modifier = Modifier.size(20.dp))
                        Text(tr("Slevový profil cestujícího", "Passenger discount profile"), fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                    }
                    Icon(
                        painterResource(CoolIcons.Close),
                        tr("Zavřít", "Close"),
                        tint = WebColors.TextSecondary,
                        modifier = Modifier.size(20.dp).clickable { onDismiss() }
                    )
                }

                Text(
                    tr("Vyber svou věkovou kategorii a slevové karty — v každém spoji ti pak rovnou spočítáme tvoji cenu.", "Choose your fare category and discount cards — we'll compute your exact price on every journey."),
                    fontSize = 12.sp,
                    color = WebColors.TextSecondary
                )

                val cats = listOf(
                    "adult" to tr("Dospělý (18–64)", "Adult (18–64)"),
                    "student" to tr("Student / Mládež (ISIC, 15–26)", "Student / Youth (ISIC, 15–26)"),
                    "child" to tr("Dítě (6–15)", "Child (6–15)"),
                    "senior" to tr("Senior (65+)", "Senior (65+)")
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    cats.forEach { (id, label) ->
                        val active = category == id
                        Surface(
                            color = if (active) Color(0xFF0E2A22) else WebColors.Surface2,
                            border = BorderStroke(1.dp, if (active) Color(0xFF10B981) else WebColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().clickable { category = id }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (active) Color(0xFF34D399) else WebColors.TextPrimary)
                                if (active) Icon(painterResource(CoolIcons.Check), null, tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Text(tr("Slevové karty & kupony", "Discount cards & passes"), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        Triple("ČD In 25 (-25 % z obyčejného)", hasIn25) { hasIn25 = !hasIn25; if (hasIn25) hasIn50 = false },
                        Triple("ČD In 50 (-50 % z obyčejného)", hasIn50) { hasIn50 = !hasIn50; if (hasIn50) hasIn25 = false },
                        Triple(tr("PID Lítačka (Praha P+0+B zdarma)", "PID Lítačka (Prague P+0+B covered)"), hasLitacka) { hasLitacka = !hasLitacka }
                    ).forEach { (label, checked, toggle) ->
                        Surface(
                            color = if (checked) WebColors.AccentBg else WebColors.Surface2,
                            border = BorderStroke(1.dp, if (checked) WebColors.Accent else WebColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().clickable { toggle() }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = WebColors.TextPrimary)
                                Surface(
                                    color = if (checked) WebColors.Accent else WebColors.Surface3,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        if (checked) tr("ZAP", "ON") else tr("VYP", "OFF"),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (checked) Color.White else WebColors.TextTertiary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Surface(
                    color = WebColors.Accent,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().clickable {
                        onSave(
                            eu.openblue.transit.data.FareProfile(
                                category = category,
                                hasIn25 = hasIn25,
                                hasIn50 = hasIn50,
                                hasLitacka = hasLitacka
                            )
                        )
                    }
                ) {
                    Text(
                        tr("Uložit profil", "Save profile"),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun TravelStatsDialog(
    stats: eu.openblue.transit.data.TravelWrappedStats,
    onDismiss: () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.BorderStrong),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(painterResource(CoolIcons.Gauge), null, tint = WebColors.AccentLight, modifier = Modifier.size(20.dp))
                        Text(tr("OpenTransit Wrapped", "OpenTransit Wrapped"), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = WebColors.TextPrimary)
                    }
                    Icon(
                        painterResource(CoolIcons.Close),
                        tr("Zavřít", "Close"),
                        tint = WebColors.TextSecondary,
                        modifier = Modifier.size(20.dp).clickable { onDismiss() }
                    )
                }

                if (stats.totalTrips == 0) {
                    Text(
                        tr("Zatím nemáš zaznamenané žádné cesty. Jakmile si přidáš spoj „Do cesty“ nebo si nastavíš připomínku, začneme ti počítat kilometry, ušetřené CO₂ i oblíbené linky.", "No recorded trips yet. Add a connection to your plan to start tracking kilometers, saved CO2, and your top lines."),
                        fontSize = 13.sp,
                        color = WebColors.TextSecondary
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        WrappedStatBox(tr("Cesty", "Trips"), "${stats.totalTrips}", WebColors.AccentLight, Modifier.weight(1f))
                        WrappedStatBox(tr("Kilometry", "Distance"), "${String.format(Locale.US, "%.0f", stats.totalKm)} km", Color(0xFF38BDF8), Modifier.weight(1f))
                        WrappedStatBox(tr("Ušetřeno CO₂", "CO2 saved"), "${String.format(Locale.US, "%.1f", stats.co2SavedKg)} kg", Color(0xFF34D399), Modifier.weight(1f))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        val hrs = stats.totalMinutes / 60
                        val mins = stats.totalMinutes % 60
                        WrappedStatBox(tr("Čas na cestě", "Time on board"), if (hrs > 0) "${hrs}h ${mins}m" else "${mins} min", WebColors.TextPrimary, Modifier.weight(1f))
                        WrappedStatBox(tr("Zpoždění celkem", "Delays waited"), "${stats.totalDelayMinutes} min", Color(0xFFFB923C), Modifier.weight(1f))
                    }

                    if (stats.topRoutes.isNotEmpty()) {
                        Text(tr("Nejčastější trasy", "Top routes"), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            stats.topRoutes.forEach { (route, cnt) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(route, fontSize = 12.sp, color = WebColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Spacer(Modifier.width(8.dp))
                                    Text("${cnt}x", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = WebColors.AccentLight)
                                }
                            }
                        }
                    }

                    if (stats.topLines.isNotEmpty()) {
                        Text(tr("Oblíbené linky", "Top lines"), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            stats.topLines.forEach { (line, cnt) ->
                                Surface(color = WebColors.Surface2, border = BorderStroke(1.dp, WebColors.Border), shape = RoundedCornerShape(8.dp)) {
                                    Text("$line (${cnt}x)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WrappedStatBox(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Surface(
        color = WebColors.Surface2,
        border = BorderStroke(1.dp, WebColors.Border),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text(label, fontSize = 10.5.sp, color = WebColors.TextTertiary, maxLines = 1)
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = valueColor, maxLines = 1)
        }
    }
}

@Composable
internal fun LastTripHomeDialog(
    countryCode: String,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val api = remember(countryCode) { OpenTransitApi().apply { this.countryCode = countryCode } }

    // 0 = Poslední spoj domů, 1 = Připomínka odjezdu podle vzdálenosti
    var modeTab by remember { mutableIntStateOf(0) }

    var homeStop by remember { mutableStateOf(eu.openblue.transit.data.HomeStopStore.load(context)) }
    var editingHome by remember { mutableStateOf(homeStop == null) }
    var homeQuery by remember { mutableStateOf("") }
    var stopMatches by remember { mutableStateOf<List<StopItem>>(emptyList()) }
    var searchingStops by remember { mutableStateOf(false) }

    var lastTrip by remember { mutableStateOf<eu.openblue.transit.data.LastTripHomeResult?>(null) }
    var loadingTrip by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var reminderSetAt by remember { mutableStateOf<String?>(null) }

    // Custom distance-aware departure reminder state
    var customStopQuery by remember { mutableStateOf("") }
    var customStopMatches by remember { mutableStateOf<List<StopItem>>(emptyList()) }
    var searchingCustomStops by remember { mutableStateOf(false) }
    var selectedCustomStop by remember { mutableStateOf<StopItem?>(null) }
    val defaultTimeStr = remember {
        val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.MINUTE, 30) }
        String.format(java.util.Locale.US, "%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
    }
    var customTimeText by remember { mutableStateOf(defaultTimeStr) }
    var customReminderSetAt by remember { mutableStateOf<String?>(null) }
    val userGps = remember { getLastKnownLocation(context) }

    // Working transit stop autocomplete for Home stop
    LaunchedEffect(homeQuery, editingHome, modeTab) {
        if (modeTab != 0 || !editingHome || homeQuery.trim().length < 2) {
            stopMatches = emptyList()
            return@LaunchedEffect
        }
        delay(220)
        searchingStops = true
        stopMatches = runCatching {
            api.searchStops(homeQuery.trim()).filter { it.index >= 0L }
        }.getOrDefault(emptyList())
        searchingStops = false
    }

    // Working transit stop autocomplete for Custom departure reminder
    LaunchedEffect(customStopQuery, modeTab) {
        if (modeTab != 1 || customStopQuery.trim().length < 2 || selectedCustomStop?.name == customStopQuery.trim()) {
            customStopMatches = emptyList()
            return@LaunchedEffect
        }
        delay(220)
        searchingCustomStops = true
        customStopMatches = runCatching {
            api.searchStops(customStopQuery.trim()).filter { it.index >= 0L }
        }.getOrDefault(emptyList())
        searchingCustomStops = false
    }

    LaunchedEffect(homeStop, editingHome, modeTab) {
        val hs = homeStop
        if (modeTab != 0 || hs == null || editingHome) return@LaunchedEffect
        loadingTrip = true
        errorMsg = null
        lastTrip = null
        val gps = getLastKnownLocation(context)
        if (gps == null) {
            loadingTrip = false
            errorMsg = trStatic("Zapni prosím GPS, abych věděl, odkud jedeš domů.", "Please enable GPS so I know where you are leaving from.")
            return@LaunchedEffect
        }
        val res = runCatching {
            api.fetchLastTripHome(gps.first, gps.second, hs.stopIndex, hs.country)
        }.getOrNull()
        loadingTrip = false
        if (res == null) {
            errorMsg = trStatic("Do 02:30 už bohužel nejede žádný spoj domů na ${hs.stopName}.", "No more trips home to ${hs.stopName} before 02:30.")
        } else {
            lastTrip = res
        }
    }

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = WebColors.Surface1,
            border = BorderStroke(1.dp, WebColors.BorderStrong),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(painterResource(CoolIcons.Moon), null, tint = Color(0xFFFBBF24), modifier = Modifier.size(20.dp))
                        Text(
                            if (modeTab == 0) tr("Poslední spoj domů", "Last trip home") else tr("Připomínka odjezdu", "Departure reminder"),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = WebColors.TextPrimary
                        )
                    }
                    Icon(
                        painterResource(CoolIcons.Close),
                        tr("Zavřít", "Close"),
                        tint = WebColors.TextSecondary,
                        modifier = Modifier.size(20.dp).clickable { onDismiss() }
                    )
                }

                // 2-mode pill toggle: Poslední spoj domů | Vlastní připomínka
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        0 to tr("Poslední domů", "Last home"),
                        1 to tr("Vlastní odjezd", "Custom trip")
                    ).forEach { (idx, lbl) ->
                        val active = modeTab == idx
                        Surface(
                            color = if (active) WebColors.Accent else WebColors.Surface2,
                            border = BorderStroke(1.dp, if (active) WebColors.Accent else WebColors.Border),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.weight(1f).clickable { modeTab = idx }
                        ) {
                            Text(
                                lbl,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color.White else WebColors.TextSecondary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                            )
                        }
                    }
                }

                if (modeTab == 1) {
                    // Custom stop + departure time + GPS distance-aware reminder
                    Text(
                        tr(
                            "Vyber zastávku a čas odjezdu. Aplikace spočítá, jak daleko jsi, a upozorní tě dřív, čím dál od zastávky jsi.",
                            "Pick a stop and departure time. The app checks your GPS distance and pings you earlier the further away you are."
                        ),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = WebColors.TextSecondary
                    )

                    Surface(color = WebColors.Surface2, border = BorderStroke(1.dp, WebColors.Accent), shape = RoundedCornerShape(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (customStopQuery.isEmpty()) Text(tr("Zastávka odjezdu…", "Departure stop…"), fontSize = 13.sp, color = WebColors.TextTertiary)
                                BasicTextField(
                                    value = customStopQuery,
                                    onValueChange = {
                                        customStopQuery = it
                                        selectedCustomStop = null
                                        customReminderSetAt = null
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(color = WebColors.TextPrimary, fontSize = 13.5.sp),
                                    cursorBrush = SolidColor(WebColors.Accent),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (searchingCustomStops) CircularProgressIndicator(strokeWidth = 2.dp, color = WebColors.Accent, modifier = Modifier.size(15.dp))
                        }
                    }

                    if (customStopMatches.isNotEmpty() && selectedCustomStop == null) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            customStopMatches.take(5).forEach { st ->
                                Surface(
                                    color = WebColors.Surface2,
                                    border = BorderStroke(1.dp, WebColors.Border),
                                    shape = RoundedCornerShape(9.dp),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        selectedCustomStop = st
                                        customStopQuery = st.name
                                        customStopMatches = emptyList()
                                    }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                                    ) {
                                        Icon(painterResource(CoolIcons.MapPin), null, tint = WebColors.AccentLight, modifier = Modifier.size(15.dp))
                                        Text(st.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    // Departure time input + quick offset buttons
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            color = WebColors.Surface2,
                            border = BorderStroke(1.dp, WebColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.width(96.dp)
                        ) {
                            BasicTextField(
                                value = customTimeText,
                                onValueChange = { if (it.length <= 5) { customTimeText = it; customReminderSetAt = null } },
                                singleLine = true,
                                textStyle = TextStyle(color = WebColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                                cursorBrush = SolidColor(WebColors.Accent),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp, horizontal = 8.dp)
                            )
                        }
                        listOf(15 to "+15m", 30 to "+30m", 60 to "+1h").forEach { (mins, tag) ->
                            Surface(
                                color = WebColors.Surface2,
                                border = BorderStroke(1.dp, WebColors.Border),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f).clickable {
                                    val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.MINUTE, mins) }
                                    customTimeText = String.format(java.util.Locale.US, "%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
                                    customReminderSetAt = null
                                }
                            ) {
                                Text(tag, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(vertical = 9.dp))
                            }
                        }
                    }

                    val st = selectedCustomStop
                    val validHHMM = Regex("^([01]?\\d|2[0-3]):[0-5]\\d$").matches(customTimeText.trim())
                    if (st != null) {
                        val distM = if (userGps != null && (st.latitude != 0.0 || st.longitude != 0.0)) {
                            haversineMeters(userGps.first, userGps.second, st.latitude, st.longitude).toInt()
                        } else null
                        val walkMin = if (distM != null) kotlin.math.ceil(distM / 75.0).toInt().coerceIn(2, 90) else 10
                        val leadMin = (walkMin + 5).coerceIn(8, 95)

                        Surface(
                            color = Color(0xFF132238),
                            border = BorderStroke(1.dp, WebColors.Accent.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    if (distM != null) {
                                        tr(
                                            "Vzdálenost ke zastávce: ${formatNavDistance(distM)} (~$walkMin min pěšky)",
                                            "Distance to stop: ${formatNavDistance(distM)} (~$walkMin min walk)"
                                        )
                                    } else {
                                        tr("GPS není dostupná – použiji výchozí předstih $leadMin min", "GPS unavailable – using default $leadMin min lead")
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WebColors.ObSky
                                )
                                Text(
                                    tr(
                                        "Připomínka tě upozorní $leadMin min před odjezdem (${customTimeText.trim()}).",
                                        "Reminder will ping you $leadMin min before departure (${customTimeText.trim()})."
                                    ),
                                    fontSize = 11.5.sp,
                                    color = WebColors.TextSecondary
                                )
                            }
                        }

                        Surface(
                            color = if (customReminderSetAt != null) Color(0xFF0E2A22) else if (validHHMM) WebColors.Accent else WebColors.Surface3,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().clickable(enabled = validHHMM) {
                                val rem = eu.openblue.transit.service.DepartureReminderReceiver.scheduleReminder(
                                    context = context,
                                    fromStop = st.name,
                                    toStop = trStatic("Odjezd ${customTimeText.trim()}", "Departure ${customTimeText.trim()}"),
                                    lineName = trStatic("Spoj ze zastávky ${st.name}", "Trip from ${st.name}"),
                                    departureHHMM = customTimeText.trim(),
                                    leadMinutes = leadMin
                                )
                                customReminderSetAt = rem
                            }
                        ) {
                            Text(
                                text = customReminderSetAt?.let { tr("Připomínka nastavena na $it", "Reminder set for $it") }
                                    ?: tr("Nastavit připomínku podle vzdálenosti", "Set distance-aware reminder"),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp)
                            )
                        }
                    }
                } else if (editingHome || homeStop == null) {
                    Text(
                        tr("Vyber svou domovskou zastávku (stačí jednou):", "Choose your Home stop (saved for next time):"),
                        fontSize = 12.5.sp,
                        color = WebColors.TextSecondary
                    )
                    Surface(color = WebColors.Surface2, border = BorderStroke(1.dp, WebColors.Accent), shape = RoundedCornerShape(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (homeQuery.isEmpty()) Text(tr("Např. Praha hl.n., Liberec, Fügnerova…", "e.g. Home stop name…"), fontSize = 13.sp, color = WebColors.TextTertiary)
                                BasicTextField(
                                    value = homeQuery,
                                    onValueChange = { homeQuery = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = WebColors.TextPrimary, fontSize = 13.5.sp),
                                    cursorBrush = SolidColor(WebColors.Accent),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (searchingStops) CircularProgressIndicator(strokeWidth = 2.dp, color = WebColors.Accent, modifier = Modifier.size(15.dp))
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        stopMatches.take(6).forEach { st ->
                            Surface(
                                color = WebColors.Surface2,
                                border = BorderStroke(1.dp, WebColors.Border),
                                shape = RoundedCornerShape(9.dp),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    val saved = eu.openblue.transit.data.SavedHomeStop(st.index, st.name, countryCode)
                                    eu.openblue.transit.data.HomeStopStore.save(context, saved)
                                    homeStop = saved
                                    editingHome = false
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                                ) {
                                    Icon(painterResource(CoolIcons.House), null, tint = Color(0xFFFBBF24), modifier = Modifier.size(15.dp))
                                    Text(st.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = WebColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                } else {
                    val hs = homeStop!!
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                            Icon(painterResource(CoolIcons.House), null, tint = Color(0xFFFBBF24), modifier = Modifier.size(15.dp))
                            Text("${tr("Domov", "Home")}: ${hs.stopName}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = WebColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            tr("Změnit", "Change"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.AccentLight,
                            modifier = Modifier.clickable { editingHome = true }
                        )
                    }

                    if (loadingTrip) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                            Text(tr("Hledám úplně poslední spoj domů…", "Finding the last trip home…"), fontSize = 13.sp, color = WebColors.TextSecondary)
                        }
                    } else if (errorMsg != null) {
                        Text(errorMsg!!, fontSize = 13.sp, color = Color(0xFFF87171))
                    } else if (lastTrip != null) {
                        val lt = lastTrip!!
                        Surface(
                            color = Color(0xFF2A1D08),
                            border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(tr("Nejpozději vyraz z místa v", "Leave latest at"), fontSize = 11.5.sp, color = Color(0xFFFDE68A))
                                Text(lt.leaveByTime, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFBBF24))
                                Text(
                                    "${tr("Odjezd", "Dep")} ${lt.departureTime} (${lt.boardingStop}) -> ${tr("Příjezd", "Arr")} ${lt.arrivalTime}",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                                Text(
                                    "${formatNavDistance(lt.walkMeters)} ${tr("pěšky", "walk")} (${lt.walkMinutes} min) | ${lt.lines.joinToString(" -> ")} | ${lt.durationMinutes} min",
                                    fontSize = 11.5.sp,
                                    color = WebColors.TextSecondary
                                )
                            }
                        }

                        Surface(
                            color = if (reminderSetAt != null) Color(0xFF0E2A22) else WebColors.Accent,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().clickable {
                                val rem = eu.openblue.transit.service.DepartureReminderReceiver.scheduleReminder(
                                    context = context,
                                    fromStop = lt.boardingStop,
                                    toStop = lt.destinationStop,
                                    lineName = lt.lines.firstOrNull() ?: "Poslední spoj",
                                    departureHHMM = lt.departureTime,
                                    leadMinutes = (lt.walkMinutes + 5).coerceAtLeast(10)
                                )
                                reminderSetAt = rem
                            }
                        ) {
                            Text(
                                text = reminderSetAt?.let { tr("Připomínka nastavena na $it", "Reminder set for $it") }
                                    ?: tr("Připomenout odchod domů", "Remind me to leave"),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

