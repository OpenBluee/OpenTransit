package eu.openblue.transit.ui.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.openblue.transit.data.ExactCoachPlan
import eu.openblue.transit.data.ExactSeatPoint
import eu.openblue.transit.data.TrainCarriageInfo
import eu.openblue.transit.data.TrainCompositionInfo
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.LocalIsEnglish
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.applePressable
import eu.openblue.transit.ui.theme.tr

// Exact Web SVG horizontal coordinate space: viewBox="0 0 680 186" (front facing RIGHT →)
// Rotated 90° CCW for vertical mobile view: 186 × 680 (front facing UP ↑)
private const val WEB_W = 680f
private const val WEB_H = 186f

private data class FloorRect(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val rx: Float = 4f,
    val fill: Color = Color.Transparent,
    val stroke: Color = Color.Transparent,
    val strokeWidth: Float = 1f,
    val dashed: Boolean = false
)

private data class FloorLine(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val color: Color,
    val strokeWidth: Float = 1.5f,
    val roundCap: Boolean = false
)

private data class FloorCircle(
    val cx: Float,
    val cy: Float,
    val r: Float,
    val fill: Color,
    val stroke: Color,
    val strokeWidth: Float = 1f
)

private data class FacilityIconItem(
    val name: String,
    val color: Color
)

private data class FloorFacility(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val icons: List<FacilityIconItem>,
    val badgeText: String = "",
    val accent: Color = Color(0xFF475569),
    val dashed: Boolean = false
)

private data class FloatingIcon(
    val name: String,
    val x: Float,
    val y: Float,
    val size: Float = 14f,
    val color: Color
)

private data class FloorSeat(
    val num: Int,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val facingForward: Boolean,
    val pos: String, // "window" | "aisle" | "middle" | "solo"
    val features: List<String>,
    val facingSide: String? = null // "down" (Web top wall -> vertical left) | "up" (Web bottom wall -> vertical right)
)

private data class CarriageFloorplanData(
    val rects: List<FloorRect>,
    val lines: List<FloorLine>,
    val circles: List<FloorCircle>,
    val tables: List<FloorRect>,
    val facilities: List<FloorFacility>,
    val floatingIcons: List<FloatingIcon>,
    val seats: List<FloorSeat>
)

// Exact 90° CCW transform from Web (680 × 186, front →) to Vertical (186 × 680, front ↑)
private fun rotX(y: Float): Float = y
private fun rotY(x: Float): Float = WEB_W - x

private data class VBox(val vx: Float, val vy: Float, val vw: Float, val vh: Float)

private fun rotRect(x: Float, y: Float, w: Float, h: Float): VBox =
    VBox(vx = y, vy = WEB_W - (x + w), vw = h, vh = w)

private fun parseHexColor(hex: String, fallback: Color = WebColors.Accent): Color {
    return runCatching {
        val clean = hex.trim().removePrefix("#")
        Color(android.graphics.Color.parseColor("#$clean"))
    }.getOrDefault(fallback)
}

private fun carAmenityIcon(key: String): Int = when (key) {
    "tally_1" -> CoolIcons.Tally1
    "tally_2" -> CoolIcons.Tally2
    "armchair", "airline_seat_recline_extra" -> CoolIcons.Armchair
    "restaurant" -> CoolIcons.Utensils
    "pedal_bike" -> CoolIcons.Bike
    "child_care" -> CoolIcons.Baby
    "volume_off" -> CoolIcons.VolumeOff
    "wc" -> CoolIcons.Toilet
    "accessible" -> CoolIcons.Wheelchair
    "wifi" -> CoolIcons.Wifi
    "power" -> CoolIcons.Plug
    "work" -> CoolIcons.Briefcase
    else -> CoolIcons.Train
}

private fun carAmenityTint(key: String): Color = when (key) {
    "pedal_bike" -> Color(0xFF4ADE80)
    "child_care" -> Color(0xFFFB923C)
    "volume_off" -> Color(0xFFC084FC)
    "restaurant" -> Color(0xFFFBBF24)
    "tally_1" -> Color(0xFFFACC15)
    "accessible" -> Color(0xFF38BDF8)
    else -> WebColors.TextSecondary
}

private fun seatPosLabel(pos: String, isEn: Boolean): String = when (pos) {
    "window" -> if (isEn) "Window" else "Okno"
    "aisle" -> if (isEn) "Aisle" else "Ulička"
    "middle" -> if (isEn) "Middle" else "Střed"
    "solo" -> if (isEn) "Solo" else "Samostatné"
    else -> if (isEn) "Seat" else "Místo"
}

private fun seatFeatureLabel(feat: String, isEn: Boolean): String? = when (feat) {
    "table" -> if (isEn) "Table" else "Stolek"
    "compartment" -> if (isEn) "Compartment" else "Kupé"
    "power" -> "230 V"
    "wifi" -> "Wi-Fi"
    "screen" -> if (isEn) "Screen" else "Obrazovka"
    "quiet" -> if (isEn) "Quiet zone" else "Tichý oddíl"
    "kids" -> if (isEn) "Kids" else "Pro děti"
    "bistro" -> "Bistro"
    else -> null
}

private fun buildCarriageFloorplan(car: TrainCarriageInfo): CarriageFloorplanData {
    val layout = car.layoutType.ifBlank { "open_2plus2" }
    val am = car.amenities.toSet()
    val baseFeats = buildList {
        if ("power" in am) add("power")
        if ("wifi" in am) add("wifi")
        if (car.zoneHighlight == "screen") add("screen")
        if (car.zoneHighlight == "quiet") add("quiet")
        if (car.zoneHighlight == "kids") add("kids")
    }

    val rects = mutableListOf<FloorRect>()
    val lines = mutableListOf<FloorLine>()
    val circles = mutableListOf<FloorCircle>()
    val tables = mutableListOf<FloorRect>()
    val facilities = mutableListOf<FloorFacility>()
    val floatingIcons = mutableListOf<FloatingIcon>()
    val seats = mutableListOf<FloorSeat>()

    val realNums = car.seatNumbers
    var seatIdx = 0

    fun addTable(x: Float, y: Float, w: Float, h: Float) {
        tables.add(FloorRect(x, y, w, h, rx = 3f, fill = Color(0xFF262C38), stroke = Color(0xFF3F485B), strokeWidth = 1f))
    }

    fun addSeat(x: Float, y: Float, w: Float, h: Float, forward: Boolean, pos: String, feats: List<String>, facingSide: String? = null) {
        val num = if (realNums.isNotEmpty()) {
            if (seatIdx >= realNums.size) return
            realNums[seatIdx++]
        } else {
            ++seatIdx
        }
        seats.add(FloorSeat(num, x, y, w, h, forward, pos, feats, facingSide))
    }

    fun push2plus2Column(x: Float, forward: Boolean, extraFeats: List<String> = emptyList()) {
        val feats = baseFeats + extraFeats
        addSeat(x, 24f, 24f, 24f, forward, "window", feats)
        addSeat(x, 51f, 24f, 24f, forward, "aisle", feats)
        addSeat(x, 111f, 24f, 24f, forward, "aisle", feats)
        addSeat(x, 138f, 24f, 24f, forward, "window", feats)
    }

    fun push2plus2TableBay(x: Float, extraFeats: List<String> = emptyList()) {
        val feats = extraFeats + "table"
        push2plus2Column(x, true, feats)
        addTable(x + 26f, 28f, 12f, 43f)
        addTable(x + 26f, 115f, 12f, 43f)
        push2plus2Column(x + 40f, false, feats)
    }

    if (layout.startsWith("metro_")) {
        val isCabFront = layout.endsWith("_cab_front")
        val isCabRear = layout.endsWith("_cab_rear")
        val isM1 = layout.startsWith("metro_m1_")
        val doors = listOf(78f to 110f, 242f to 274f, 406f to 438f, 570f to 602f)

        // 81-71M has iconic red vertical Y-poles down the center of the aisle in door vestibules
        if (!isM1) {
            for ((d0, d1) in doors) {
                circles.add(FloorCircle((d0 + d1) / 2f, 93f, 3.5f, Color(0xFF2D1A1F), Color(0xFFFF002B), 1.2f))
            }
        }

        fun pushMetroDoublePair(x: Float, forward: Boolean) {
            addSeat(x, 22f, 17f, 22f, forward, "window", baseFeats)
            addSeat(x, 46f, 17f, 22f, forward, "aisle", baseFeats)
            addSeat(x, 118f, 17f, 22f, forward, "aisle", baseFeats)
            addSeat(x, 142f, 17f, 22f, forward, "window", baseFeats)
        }

        fun pushMetroSinglePair(x: Float, forward: Boolean, turnedSideways: Boolean = false) {
            addSeat(x, 22f, 17f, 22f, forward, "solo", baseFeats, facingSide = if (turnedSideways) "down" else null)
            addSeat(x, 142f, 17f, 22f, forward, "solo", baseFeats, facingSide = if (turnedSideways) "up" else null)
        }

        fun pushMetroTransverseBay(bayX: Float, turnHalfSingles: Boolean = false) {
            pushMetroSinglePair(bayX + 4f, true, turnHalfSingles)
            pushMetroDoublePair(bayX + 47f, false)
            pushMetroDoublePair(bayX + 68f, true)
            pushMetroSinglePair(bayX + 111f, false, false)
        }

        fun pushMetroLongitudinalCenterBay(bayX: Float) {
            for (i in 0 until 6) {
                val sx = bayX + 4f + i * 21f
                addSeat(sx, 22f, 19f, 22f, true, "window", baseFeats, facingSide = "down")
            }
            for (i in 0 until 6) {
                val sx = bayX + 4f + i * 21f
                addSeat(sx, 142f, 19f, 22f, false, "window", baseFeats, facingSide = "up")
            }
        }

        fun pushMetroCab(x: Float, isFront: Boolean) {
            rects.add(FloorRect(x, 20f, 54f, 146f, rx = 8f, fill = Color(0xFF1D222C), stroke = Color(0xFF475063), strokeWidth = 1.5f))
            val consoleX = if (isFront) x + 42f else x + 4f
            rects.add(FloorRect(consoleX, 38f, 8f, 110f, rx = 3f, fill = Color(0xFF2A3140), stroke = Color(0xFF64748B), strokeWidth = 1f))
            floatingIcons.add(FloatingIcon("train", x + if (isFront) 14f else 24f, 85f, 16f, Color(0xFF94A3B8)))
        }

        fun pushMetroPriorityBox(x: Float, y: Float, icons: List<FacilityIconItem>, borderColor: Color) {
            rects.add(FloorRect(x, y, 34f, 46f, rx = 5f, fill = Color(0x0F008CFF), stroke = borderColor, strokeWidth = 1f, dashed = true))
            if (icons.size == 1) {
                floatingIcons.add(FloatingIcon(icons[0].name, x + 9f, y + 15f, 16f, icons[0].color))
            } else {
                floatingIcons.add(FloatingIcon(icons[0].name, x + 10f, y + 6f, 14f, icons[0].color))
                floatingIcons.add(FloatingIcon(icons[1].name, x + 10f, y + 26f, 14f, icons[1].color))
            }
        }

        // 1. Left end (x = 20..78)
        when {
            isCabRear -> pushMetroCab(20f, false)
            isCabFront -> {
                pushMetroPriorityBox(22f, 22f, listOf(FacilityIconItem("accessible", Color(0xFF008CFF)), FacilityIconItem("child_care", Color(0xFFFF5514))), Color(0xFF008CFF))
                if (isM1) {
                    addSeat(22f, 118f, 17f, 22f, true, "aisle", baseFeats)
                    addSeat(22f, 142f, 17f, 22f, true, "window", baseFeats)
                } else {
                    pushMetroPriorityBox(22f, 118f, listOf(FacilityIconItem("pedal_bike", Color(0xFF00FF66))), Color(0xFF00FF66))
                }
                pushMetroSinglePair(59f, false, !isM1)
            }
            else -> {
                pushMetroDoublePair(22f, true)
                pushMetroSinglePair(59f, false, !isM1)
            }
        }

        // 2. Three middle bays (12 + 12 + 12 = 36 seats)
        pushMetroTransverseBay(110f, !isM1)
        if (isM1) pushMetroTransverseBay(274f, false) else pushMetroLongitudinalCenterBay(274f)
        pushMetroTransverseBay(438f, !isM1)

        // 3. Right end (x = 602..660)
        when {
            isCabFront -> pushMetroCab(606f, true)
            isCabRear -> {
                pushMetroSinglePair(604f, true, !isM1)
                pushMetroPriorityBox(624f, 22f, listOf(FacilityIconItem("accessible", Color(0xFF008CFF)), FacilityIconItem("child_care", Color(0xFFFF5514))), Color(0xFF008CFF))
                if (isM1) {
                    addSeat(641f, 118f, 17f, 22f, false, "aisle", baseFeats)
                    addSeat(641f, 142f, 17f, 22f, false, "window", baseFeats)
                } else {
                    pushMetroPriorityBox(624f, 118f, listOf(FacilityIconItem("pedal_bike", Color(0xFF00FF66))), Color(0xFF00FF66))
                }
            }
            else -> {
                pushMetroSinglePair(604f, true, !isM1)
                pushMetroDoublePair(641f, false)
            }
        }
        return CarriageFloorplanData(rects, lines, circles, tables, facilities, floatingIcons, seats)
    }

    when (layout) {
        "business_4" -> {
            facilities.add(FloorFacility(78f, 22f, 38f, 52f, listOf(FacilityIconItem("wc", Color(0xFF94A3B8)))))
            lines.add(FloorLine(122f, 126f, 598f, 126f, Color(0xFF3A4254), 1.5f))
            for (i in 0 until 6) {
                val cx = 124f + i * 79f
                rects.add(FloorRect(cx, 22f, 75f, 104f, rx = 5f, fill = Color(0x09FACC15), stroke = Color(0xFF3A4254), strokeWidth = 1f))
                // Sliding door gap to bottom corridor
                lines.add(FloorLine(cx + 25f, 126f, cx + 50f, 126f, Color(0xFF171A21), 3f))
                val feats = baseFeats + listOf("compartment", "table")
                addSeat(cx + 4f, 28f, 24f, 28f, true, "window", feats)
                addSeat(cx + 4f, 88f, 24f, 28f, true, "aisle", feats)
                addTable(cx + 31f, 48f, 13f, 48f)
                addSeat(cx + 47f, 28f, 24f, 28f, false, "window", feats)
                addSeat(cx + 47f, 88f, 24f, 28f, false, "aisle", feats)
            }
        }
        "relax_2plus1" -> {
            facilities.add(FloorFacility(78f, 22f, 38f, 52f, listOf(FacilityIconItem("wc", Color(0xFF94A3B8)))))
            facilities.add(FloorFacility(78f, 122f, 38f, 42f, listOf(FacilityIconItem("work", Color(0xFF94A3B8)))))
            if (car.zoneHighlight == "quiet") {
                floatingIcons.add(FloatingIcon("volume_off", 584f, 86f, 14f, Color(0xFFC084FC)))
            } else if (car.zoneHighlight == "first_2plus1" || car.classLevel == 1) {
                floatingIcons.add(FloatingIcon("tally_1", 584f, 86f, 14f, Color(0xFFFACC15)))
            }
            fun push2plus1Col(x: Float, forward: Boolean, extraFeats: List<String> = emptyList()) {
                val feats = baseFeats + extraFeats
                addSeat(x, 24f, 25f, 24f, forward, "window", feats)
                addSeat(x, 52f, 25f, 24f, forward, "aisle", feats)
                addSeat(x, 128f, 26f, 30f, forward, "solo", feats)
            }
            fun push2plus1Bay(x: Float) {
                push2plus1Col(x, true, listOf("table"))
                addTable(x + 27f, 28f, 13f, 44f)
                addTable(x + 27f, 130f, 13f, 26f)
                push2plus1Col(x + 42f, false, listOf("table"))
            }
            if (realNums.size > 36) {
                val cols = ((realNums.size + 2) / 3).coerceIn(12, 20)
                val step = 468f / cols
                val sw = (step - 3f).coerceIn(18f, 25f)
                for (i in 0 until cols) {
                    val cx = 122f + i * step
                    val fwd = i < cols / 2
                    addSeat(cx, 24f, sw, 24f, fwd, "window", baseFeats)
                    addSeat(cx, 52f, sw, 24f, fwd, "aisle", baseFeats)
                    addSeat(cx, 128f, sw, 30f, fwd, "solo", baseFeats)
                }
            } else {
                push2plus1Bay(126f)
                push2plus1Col(206f, true)
                push2plus1Col(242f, true)
                push2plus1Col(278f, true)
                push2plus1Bay(316f)
                push2plus1Col(398f, false)
                push2plus1Col(434f, false)
                push2plus1Bay(472f)
                push2plus1Col(554f, false)
            }
        }
        "kupe_6" -> {
            facilities.add(FloorFacility(78f, 22f, 38f, 52f, listOf(FacilityIconItem("wc", Color(0xFF94A3B8)))))
            lines.add(FloorLine(120f, 128f, 598f, 128f, Color(0xFF3A4254), 1.5f))
            val nComps = if (realNums.size > 48) 9 else if (realNums.size > 42) 8 else 7
            val compStep = 476f / nComps
            val compW = compStep - 3f
            val seatW = when (nComps) {
                9 -> 17f
                8 -> 19f
                else -> 22f
            }
            for (i in 0 until nComps) {
                val cx = 122f + i * compStep
                val isKidsComp = car.zoneHighlight == "kids" && i < 2
                val isQuietComp = car.zoneHighlight == "quiet"
                val fillTint = when {
                    isKidsComp -> Color(0x14FB923C)
                    isQuietComp -> Color(0x12C084FC)
                    else -> Color(0x05FFFFFF)
                }
                rects.add(FloorRect(cx, 22f, compW, 106f, rx = 4f, fill = fillTint, stroke = Color(0xFF3A4254), strokeWidth = 1f))
                lines.add(FloorLine(cx + compW * 0.34f, 128f, cx + compW * 0.66f, 128f, Color(0xFF171A21), 3f))
                val feats = (baseFeats + "compartment" + if (isKidsComp && "kids" !in baseFeats) listOf("kids") else emptyList())
                addSeat(cx + 3f, 26f, seatW, 26f, true, "window", feats)
                addSeat(cx + 3f, 58f, seatW, 26f, true, "middle", feats)
                addSeat(cx + 3f, 90f, seatW, 26f, true, "aisle", feats)
                addTable(cx + seatW + 5f, 28f, (compW - seatW * 2f - 10f).coerceAtLeast(6f), 22f)
                addSeat(cx + compW - seatW - 3f, 26f, seatW, 26f, false, "window", feats)
                addSeat(cx + compW - seatW - 3f, 58f, seatW, 26f, false, "middle", feats)
                addSeat(cx + compW - seatW - 3f, 90f, seatW, 26f, false, "aisle", feats)
                if (isKidsComp && i == 0) {
                    floatingIcons.add(FloatingIcon("child_care", cx + 25f, 138f, 15f, Color(0xFFFB923C)))
                }
            }
            if (car.zoneHighlight == "quiet") {
                floatingIcons.add(FloatingIcon("volume_off", 350f, 138f, 15f, Color(0xFFC084FC)))
            }
        }
        "bike_accessible" -> {
            facilities.add(
                FloorFacility(
                    78f, 22f, 50f, 54f,
                    listOf(FacilityIconItem("wc", Color(0xFF94A3B8)), FacilityIconItem("accessible", Color(0xFF38BDF8))),
                    accent = Color(0xFF38BDF8)
                )
            )
            facilities.add(
                FloorFacility(
                    134f, 22f, 104f, 54f,
                    listOf(FacilityIconItem("pedal_bike", Color(0xFF34D399))),
                    badgeText = "×6",
                    accent = Color(0xFF34D399)
                )
            )
            facilities.add(
                FloorFacility(
                    78f, 114f, 160f, 50f,
                    listOf(FacilityIconItem("accessible", Color(0xFF38BDF8))),
                    badgeText = "×2",
                    accent = Color(0xFF38BDF8),
                    dashed = true
                )
            )
            push2plus2TableBay(250f)
            push2plus2Column(324f, true)
            push2plus2Column(356f, true)
            push2plus2Column(388f, true)
            push2plus2Column(420f, false)
            push2plus2Column(452f, false)
            push2plus2TableBay(486f)
            push2plus2Column(562f, false)
        }
        "bistro" -> {
            facilities.add(
                FloorFacility(
                    78f, 22f, 134f, 54f,
                    listOf(FacilityIconItem("restaurant", Color(0xFFF59E0B))),
                    accent = Color(0xFFF59E0B)
                )
            )
            lines.add(FloorLine(84f, 78f, 206f, 78f, Color(0xFFF59E0B), 2.5f, roundCap = true))
            rects.add(FloorRect(78f, 120f, 134f, 44f, rx = 6f, fill = Color(0x0AF59E0B), stroke = Color(0xFF475569), strokeWidth = 1f, dashed = true))
            circles.add(FloorCircle(116f, 142f, 10f, Color(0xFF252C38), Color(0xFF64748B), 1f))
            circles.add(FloorCircle(174f, 142f, 10f, Color(0xFF252C38), Color(0xFF64748B), 1f))
            val bistroFeats = baseFeats + listOf("bistro", "table")
            for (i in 0 until 4) {
                val bx = 224f + i * 82f
                addSeat(bx, 24f, 24f, 24f, true, "window", bistroFeats)
                addSeat(bx, 51f, 24f, 24f, true, "aisle", bistroFeats)
                addTable(bx + 26f, 26f, 18f, 47f)
                addSeat(bx + 46f, 24f, 24f, 24f, false, "window", bistroFeats)
                addSeat(bx + 46f, 51f, 24f, 24f, false, "aisle", bistroFeats)

                addSeat(bx, 130f, 24f, 28f, true, "solo", bistroFeats)
                addTable(bx + 26f, 132f, 18f, 24f)
                addSeat(bx + 46f, 130f, 24f, 28f, false, "solo", bistroFeats)
            }
            facilities.add(FloorFacility(558f, 22f, 40f, 54f, listOf(FacilityIconItem("wc", Color(0xFF94A3B8)))))
            facilities.add(FloorFacility(558f, 118f, 40f, 46f, listOf(FacilityIconItem("work", Color(0xFF94A3B8)))))
        }
        "dmu_845" -> {
            facilities.add(FloorFacility(78f, 22f, 38f, 52f, listOf(FacilityIconItem("wc", Color(0xFF94A3B8)))))
            facilities.add(FloorFacility(78f, 118f, 38f, 46f, listOf(FacilityIconItem("work", Color(0xFF94A3B8)))))
            push2plus2TableBay(126f)
            push2plus2TableBay(200f)
            push2plus2Column(274f, true)
            push2plus2Column(306f, true)
            push2plus2Column(338f, true)
            push2plus2Column(370f, false)
            push2plus2Column(402f, false)
            push2plus2TableBay(436f)
            push2plus2TableBay(510f)
        }
        "dmu_945" -> {
            facilities.add(
                FloorFacility(
                    78f, 22f, 48f, 54f,
                    listOf(FacilityIconItem("wc", Color(0xFF94A3B8)), FacilityIconItem("accessible", Color(0xFF38BDF8))),
                    accent = Color(0xFF38BDF8)
                )
            )
            facilities.add(
                FloorFacility(
                    132f, 22f, 96f, 54f,
                    listOf(FacilityIconItem("pedal_bike", Color(0xFF34D399))),
                    badgeText = "×4",
                    accent = Color(0xFF34D399)
                )
            )
            val multiIcons = buildList {
                add(FacilityIconItem("accessible", Color(0xFF38BDF8)))
                if ("child_care" in am) add(FacilityIconItem("child_care", Color(0xFFFB923C)))
            }
            facilities.add(FloorFacility(78f, 114f, 150f, 50f, multiIcons, accent = Color(0xFF38BDF8), dashed = true))
            push2plus2TableBay(242f)
            push2plus2Column(316f, true)
            push2plus2Column(348f, true)
            push2plus2Column(380f, false)
            push2plus2Column(412f, false)
            push2plus2TableBay(446f)
            val hasQuietEnd = "volume_off" in am || car.zoneHighlight == "quiet"
            if (hasQuietEnd) {
                rects.add(FloorRect(515f, 20f, 75f, 146f, rx = 6f, fill = Color(0x12C084FC), stroke = Color(0x59C084FC), strokeWidth = 1f))
                floatingIcons.add(FloatingIcon("volume_off", 545f, 86f, 14f, Color(0xFFC084FC)))
            }
            push2plus2TableBay(520f, if (hasQuietEnd && "quiet" !in baseFeats) listOf("quiet") else emptyList())
        }
        else -> {
            // open_2plus2
            facilities.add(FloorFacility(78f, 22f, 38f, 52f, listOf(FacilityIconItem("wc", Color(0xFF94A3B8)))))
            facilities.add(FloorFacility(78f, 118f, 38f, 46f, listOf(FacilityIconItem("work", Color(0xFF94A3B8)))))
            if (car.zoneHighlight == "quiet") {
                floatingIcons.add(FloatingIcon("volume_off", 580f, 86f, 14f, Color(0xFFC084FC)))
            } else if (car.zoneHighlight == "kids") {
                floatingIcons.add(FloatingIcon("child_care", 580f, 86f, 14f, Color(0xFFFB923C)))
            }
            if (realNums.size > 52) {
                val cols = ((realNums.size + 3) / 4).coerceIn(13, 22)
                val step = 468f / cols
                val sw = (step - 2.5f).coerceIn(17f, 24f)
                for (i in 0 until cols) {
                    val cx = 122f + i * step
                    val fwd = i < cols / 2
                    addSeat(cx, 24f, sw, 24f, fwd, "window", baseFeats)
                    addSeat(cx, 51f, sw, 24f, fwd, "aisle", baseFeats)
                    addSeat(cx, 111f, sw, 24f, fwd, "aisle", baseFeats)
                    addSeat(cx, 138f, sw, 24f, fwd, "window", baseFeats)
                }
            } else {
                push2plus2TableBay(126f)
                push2plus2Column(200f, true)
                push2plus2Column(232f, true)
                push2plus2Column(264f, true)
                push2plus2Column(296f, true)
                push2plus2TableBay(330f)
                push2plus2Column(404f, false)
                push2plus2Column(436f, false)
                push2plus2Column(468f, false)
                push2plus2TableBay(502f)
            }
        }
    }

    return CarriageFloorplanData(rects, lines, circles, tables, facilities, floatingIcons, seats)
}

@Composable
fun TrainCompositionCard(
    composition: TrainCompositionInfo,
    initialCoachNumber: String? = null,
    highlightedSeatNumber: String? = null,
    modifier: Modifier = Modifier
) {
    if (composition.cars.isEmpty()) return
    val isEn = LocalIsEnglish.current
    val reservedCoachClean = initialCoachNumber?.trim()?.trimStart('0')?.ifBlank { "0" }
    val reservedSeatInt = highlightedSeatNumber?.trim()?.filter { it.isDigit() }?.toIntOrNull()
    val reservedCarIdx = remember(composition, reservedCoachClean) {
        if (reservedCoachClean.isNullOrBlank()) -1
        else {
            val exact = composition.cars.indexOfFirst {
                it.number.trim().trimStart('0').ifBlank { "0" }.equals(reservedCoachClean, ignoreCase = true)
            }
            if (exact >= 0) exact
            else {
                val asPos = reservedCoachClean.toIntOrNull()
                if (asPos != null && asPos in 1..composition.cars.size) asPos - 1 else -1
            }
        }
    }
    var selectedIdx by remember(composition, reservedCarIdx) {
        mutableIntStateOf(if (reservedCarIdx >= 0) reservedCarIdx else 0)
    }
    val activeCar = composition.cars.getOrElse(selectedIdx) { composition.cars.first() }
    val isReservedCarActive = reservedCarIdx >= 0 && selectedIdx == reservedCarIdx
    val initialSeat = remember(activeCar, isReservedCarActive, reservedSeatInt) {
        if (isReservedCarActive && reservedSeatInt != null) {
            val ep = activeCar.exactPlan
            if (ep != null) {
                ep.seats.firstOrNull { it.num == reservedSeatInt }?.let { es ->
                    FloorSeat(
                        num = es.num,
                        x = es.x, y = es.y, w = es.w, h = es.h,
                        facingForward = true,
                        pos = if (es.isFree) "free" else "occupied",
                        features = emptyList()
                    )
                }
            } else {
                buildCarriageFloorplan(activeCar).seats.firstOrNull { it.num == reservedSeatInt }
            }
        } else null
    }
    var selectedSeat by remember(composition, selectedIdx, initialSeat) { mutableStateOf<FloorSeat?>(initialSeat) }
    val activeAccent = parseHexColor(activeCar.accent)

    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header matching Web .comp-header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("ŘAZENÍ VLAKU", "TRAIN COMPOSITION"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WebColors.TextSecondary,
                        letterSpacing = 0.5.sp
                    )
                    if (composition.unitName.isNotBlank()) {
                        Text(
                            composition.unitName,
                            fontSize = 12.sp,
                            color = WebColors.TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (composition.direction.isNotBlank()) {
                    Surface(
                        color = Color(0x1F0099FF),
                        border = BorderStroke(1.dp, WebColors.AccentBorder),
                        shape = RoundedCornerShape(7.dp)
                    ) {
                        Text(
                            text = "↑ ${composition.direction}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.AccentLight,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = WebColors.Border)

            // Active carriage meta chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = activeAccent, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        tr("Vůz ${activeCar.number}", "Car ${activeCar.number}"),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0B0E14),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                if (activeCar.series.isNotBlank()) {
                    Surface(
                        color = Color(0x0DFFFFFF),
                        border = BorderStroke(1.dp, WebColors.Border),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            activeCar.series,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WebColors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Surface(
                    color = Color(0x0DFFFFFF),
                    border = BorderStroke(1.dp, WebColors.Border),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        activeCar.classLabel,
                        fontSize = 11.5.sp,
                        color = WebColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                if (activeCar.seatCount > 0) {
                    Text(
                        tr("${activeCar.seatCount} míst", "${activeCar.seatCount} seats"),
                        fontSize = 11.5.sp,
                        color = WebColors.TextTertiary
                    )
                }
            }

            // Side-by-side: vertical consist chooser on the LEFT + exact 90° CCW floorplan on the RIGHT
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Left column: vertical train consist (front / locomotive ↑ at TOP, matching floorplan orientation)
                Column(
                    modifier = Modifier.width(74.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (composition.hasLocomotive) {
                        Surface(
                            color = Color(0xFF202530),
                            border = BorderStroke(1.dp, Color(0xFF3C4456)),
                            shape = RoundedCornerShape(
                                topStart = 24.dp,
                                topEnd = 24.dp,
                                bottomStart = 6.dp,
                                bottomEnd = 6.dp
                            ),
                            modifier = Modifier.fillMaxWidth().height(54.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text("↑", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = WebColors.Accent)
                                Text(
                                    composition.locomotiveLabel ?: "Loko",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = WebColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Render cars from front (lastIndex) at TOP down to rear (0) at BOTTOM
                    val reversedIndices = composition.cars.indices.reversed().toList()
                    reversedIndices.forEachIndexed { pos, idx ->
                        val car = composition.cars[idx]
                        val isSel = idx == selectedIdx
                        val cAccent = parseHexColor(car.accent)
                        val isTopCar = pos == 0 && !composition.hasLocomotive
                        val isBottomCar = pos == reversedIndices.lastIndex
                        val shape = RoundedCornerShape(
                            topStart = if (isTopCar) 18.dp else 6.dp,
                            topEnd = if (isTopCar) 18.dp else 6.dp,
                            bottomStart = if (isBottomCar) 14.dp else 6.dp,
                            bottomEnd = if (isBottomCar) 14.dp else 6.dp
                        )

                        val carBg by animateColorAsState(
                            targetValue = if (isSel) cAccent.copy(alpha = 0.14f) else WebColors.Surface2,
                            animationSpec = tween(200),
                            label = "coachBg"
                        )
                        val carBorder by animateColorAsState(
                            targetValue = if (isSel) cAccent else WebColors.Border,
                            animationSpec = tween(200),
                            label = "coachBorder"
                        )
                        Surface(
                            color = carBg,
                            border = BorderStroke(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = carBorder
                            ),
                            shape = shape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp)
                                .applePressable(pressedScale = 0.93f) {
                                    selectedIdx = idx
                                    selectedSeat = null
                                }
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                // Left 3dp colored accent stripe (90° rotation of Web's top accent bar)
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .width(3.dp)
                                        .height(86.dp)
                                        .background(cAccent)
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            car.number,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (idx == reservedCarIdx) Color(0xFF00FF66) else WebColors.TextPrimary,
                                            maxLines = 1
                                        )
                                        if (car.sector.isNotBlank()) {
                                            Surface(
                                                color = Color(0x14FFFFFF),
                                                shape = RoundedCornerShape(4.dp)
                                            ) {
                                                Text(
                                                    car.sector,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = WebColors.TextSecondary,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        car.classLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = WebColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        car.amenities.take(4).forEach { ic ->
                                            Icon(
                                                painter = painterResource(carAmenityIcon(ic)),
                                                contentDescription = null,
                                                tint = if (isSel) WebColors.TextPrimary else carAmenityTint(ic),
                                                modifier = Modifier.size(11.5.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Right column: Real SVG floorplan when available, or clean coach overview (never estimated seats)
                val exact = activeCar.exactPlan
                val hasRealSeatMap = (exact != null && exact.seats.isNotEmpty()) || activeCar.layoutType.startsWith("metro_")
                Surface(
                    color = Color(0xFF12151B),
                    border = BorderStroke(1.dp, WebColors.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    AnimatedContent(
                        targetState = selectedIdx,
                        transitionSpec = {
                            (fadeIn(animationSpec = tween(200)) + scaleIn(initialScale = 0.97f, animationSpec = tween(200)))
                                .togetherWith(fadeOut(animationSpec = tween(140)))
                        },
                        label = "coachFloorplanSwitch"
                    ) { animCarIdx ->
                    val animCar = composition.cars.getOrElse(animCarIdx) { activeCar }
                    val animAccent = parseHexColor(animCar.accent)
                    val animExact = animCar.exactPlan
                    val isAnimReserved = animCarIdx == reservedCarIdx
                    if (animExact != null && animExact.seats.isNotEmpty()) {
                        BoxWithConstraints(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                        ) {
                            val canvasW = minOf(maxWidth, 236.dp)
                            val scale = canvasW.value / animExact.viewW.coerceAtLeast(100f)
                            val canvasH = (animExact.viewH * scale).dp
                            ExactSvgCarriageFloorplan(
                                plan = animExact,
                                accentColor = animAccent,
                                selectedSeatNum = selectedSeat?.num,
                                reservedSeatNum = if (isAnimReserved) reservedSeatInt else null,
                                onSelectSeat = { es ->
                                    selectedSeat = FloorSeat(
                                        num = es.num,
                                        x = es.x, y = es.y, w = es.w, h = es.h,
                                        facingForward = true,
                                        pos = if (es.isFree) "free" else "occupied",
                                        features = emptyList()
                                    )
                                },
                                scale = scale,
                                modifier = Modifier.size(width = canvasW, height = canvasH)
                            )
                        }
                    } else if (animCar.layoutType.startsWith("metro_")) {
                        BoxWithConstraints(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                        ) {
                            val canvasW = minOf(maxWidth, 236.dp)
                            val scale = canvasW.value / WEB_H
                            val canvasH = (WEB_W * scale).dp

                            RotatedWebCarriageFloorplan(
                                car = animCar,
                                accentColor = animAccent,
                                selectedSeat = selectedSeat,
                                reservedSeatNum = if (isAnimReserved) reservedSeatInt else null,
                                onSelectSeat = { selectedSeat = it },
                                scale = scale,
                                modifier = Modifier.size(width = canvasW, height = canvasH)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    color = animAccent.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, animAccent.copy(alpha = 0.55f)),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = tr("Vůz ${animCar.number}", "Coach ${animCar.number}"),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = animAccent,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                                if (animCar.series.isNotBlank()) {
                                    Text(
                                        text = animCar.series,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = WebColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Text(
                                text = animCar.classLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextSecondary
                            )

                            if (animCar.amenities.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    animCar.amenities.distinct().forEach { key ->
                                        val label = when (key) {
                                            "tally_1" -> tr("1. třída", "1st class")
                                            "tally_2" -> tr("2. třída", "2nd class")
                                            "wifi" -> "Wi-Fi"
                                            "power" -> tr("Zásuvky 230 V", "230 V power sockets")
                                            "volume_off" -> tr("Tichý oddíl", "Quiet zone")
                                            "child_care" -> tr("Dětský oddíl / kino", "Kids zone / cinema")
                                            "pedal_bike" -> tr("Přeprava kol", "Bicycle storage")
                                            "accessible" -> tr("Bezbariérový přístup", "Wheelchair accessible")
                                            "restaurant", "utensils" -> tr("Bistro / občerstvení", "Bistro / dining")
                                            "wc" -> "WC"
                                            else -> key
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                painter = painterResource(carAmenityIcon(key)),
                                                contentDescription = null,
                                                tint = carAmenityTint(key),
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = label,
                                                fontSize = 12.5.sp,
                                                color = WebColors.TextPrimary
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = WebColors.Border)

                            Text(
                                text = tr(
                                    "Plánek sedadel pro tento vůz dopravce neposkytuje.",
                                    "Seat map is not provided by the carrier for this coach."
                                ),
                                fontSize = 11.5.sp,
                                color = WebColors.TextTertiary
                            )
                        }
                    }
                    }
                }
            }

            // Compact seat inspector bar matching Web .comp-seat-inspector (only shown when a real floorplan exists)
            if ((activeCar.exactPlan != null && activeCar.exactPlan.seats.isNotEmpty()) || activeCar.layoutType.startsWith("metro_")) {
            Surface(
                color = WebColors.Surface2,
                border = BorderStroke(1.dp, if (selectedSeat != null) WebColors.AccentBorder else WebColors.Border),
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val seat = selectedSeat
                if (seat != null) {
                    val details = if (seat.pos == "free" || seat.pos == "occupied") {
                        val availTxt = if (seat.pos == "free") tr("Volné sedadlo", "Available seat") else tr("Obsazené sedadlo", "Occupied seat")
                        "$availTxt | ${activeCar.classLabel}"
                    } else {
                        val dirTxt = when {
                            seat.facingSide != null -> tr("Bokem do uličky", "Facing aisle")
                            seat.facingForward -> tr("Po směru ↑", "Forward ↑")
                            else -> tr("Proti směru ↓", "Backward ↓")
                        }
                        val posTxt = seatPosLabel(seat.pos, isEn)
                        val featTxt = seat.features.mapNotNull { seatFeatureLabel(it, isEn) }.distinct()
                        buildString {
                            append("$posTxt | $dirTxt")
                            if (featTxt.isNotEmpty()) {
                                append(" | ")
                                append(featTxt.joinToString(" | "))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        val isYourSeat = isReservedCarActive && reservedSeatInt != null && seat.num == reservedSeatInt
                        Surface(
                            color = if (isYourSeat) Color(0xFF00FF66) else WebColors.Accent,
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = if (isYourSeat) tr("Tvoje místo ${seat.num}", "Your seat ${seat.num}")
                                else tr("Místo ${seat.num}", "Seat ${seat.num}"),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isYourSeat) Color.Black else Color.White,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = details,
                            fontSize = 11.5.sp,
                            color = WebColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else if (isReservedCarActive && !highlightedSeatNumber.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Surface(color = Color(0xFF00FF66), shape = RoundedCornerShape(5.dp)) {
                            Text(
                                text = tr("Vůz ${activeCar.number} | Místo $highlightedSeatNumber", "Car ${activeCar.number} | Seat $highlightedSeatNumber"),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            tr("Tvůj rezervovaný vůz (orientační číslování)", "Your reserved coach (estimated numbering)"),
                            fontSize = 11.5.sp,
                            color = WebColors.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            painter = painterResource(CoolIcons.Armchair),
                            contentDescription = null,
                            tint = WebColors.Accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            tr("Klepni na libovolné sedadlo pro detail", "Tap any seat for details"),
                            fontSize = 11.5.sp,
                            color = WebColors.TextTertiary
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun RotatedWebCarriageFloorplan(
    car: TrainCarriageInfo,
    accentColor: Color,
    selectedSeat: FloorSeat?,
    reservedSeatNum: Int? = null,
    onSelectSeat: (FloorSeat) -> Unit,
    scale: Float,
    modifier: Modifier = Modifier
) {
    val plan = remember(car) { buildCarriageFloorplan(car) }
    val isMetroCar = car.layoutType.startsWith("metro_")
    val isCabFront = car.layoutType.endsWith("_cab_front")
    val isCabRear = car.layoutType.endsWith("_cab_rear")
    val metroDoors = listOf(78f to 110f, 242f to 274f, 406f to 438f, 570f to 602f)

    Box(modifier = modifier) {
        // Layer 1: Exact rotated Web SVG geometry on Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = size.width / WEB_H // px per SVG unit

            fun pt(x: Float, y: Float) = Offset(rotX(y) * s, rotY(x) * s)
            fun drawWebRect(r: FloorRect) {
                val b = rotRect(r.x, r.y, r.w, r.h)
                val tl = Offset(b.vx * s, b.vy * s)
                val sz = Size(b.vw * s, b.vh * s)
                val cr = CornerRadius(r.rx * s, r.rx * s)
                if (r.fill != Color.Transparent) {
                    drawRoundRect(color = r.fill, topLeft = tl, size = sz, cornerRadius = cr)
                }
                if (r.stroke != Color.Transparent) {
                    drawRoundRect(
                        color = r.stroke,
                        topLeft = tl,
                        size = sz,
                        cornerRadius = cr,
                        style = Stroke(
                            width = r.strokeWidth * s,
                            pathEffect = if (r.dashed) PathEffect.dashPathEffect(floatArrayOf(4f * s, 3f * s), 0f) else null
                        )
                    )
                }
            }

            val wallColor = Color(0xFF475063)
            val wallStroke = Stroke(width = 2f * s)
            val doorDash = PathEffect.dashPathEffect(floatArrayOf(4f * s, 3f * s), 0f)

            if (isMetroCar) {
                // Non-walkthrough couplers
                if (!isCabRear) drawWebRect(FloorRect(8f, 82f, 8f, 22f, 2f, Color(0xFF252932), Color(0xFF3F4554), 1f))
                if (!isCabFront) drawWebRect(FloorRect(664f, 82f, 8f, 22f, 2f, Color(0xFF252932), Color(0xFF3F4554), 1f))

                // Main carriage floor fill
                drawWebRect(FloorRect(16f, 16f, 648f, 154f, 12f, Color(0xFF171A21)))

                // 4 door vestibule subtle floor pads
                for ((d0, d1) in metroDoors) {
                    drawWebRect(FloorRect(d0 - 3f, 17f, d1 - d0 + 6f, 152f, 0f, Color(0x0B008CFF)))
                }

                // Rounded rear & front end caps
                val rearCap = Path().apply {
                    val p0 = pt(28f, 16f); moveTo(p0.x, p0.y)
                    val c1 = pt(16f, 16f); val p1 = pt(16f, 28f); quadraticTo(c1.x, c1.y, p1.x, p1.y)
                    val p2 = pt(16f, 158f); lineTo(p2.x, p2.y)
                    val c2 = pt(16f, 170f); val p3 = pt(28f, 170f); quadraticTo(c2.x, c2.y, p3.x, p3.y)
                }
                drawPath(rearCap, wallColor, style = wallStroke)

                val frontCap = Path().apply {
                    val p0 = pt(652f, 16f); moveTo(p0.x, p0.y)
                    val c1 = pt(664f, 16f); val p1 = pt(664f, 28f); quadraticTo(c1.x, c1.y, p1.x, p1.y)
                    val p2 = pt(664f, 158f); lineTo(p2.x, p2.y)
                    val c2 = pt(664f, 170f); val p3 = pt(652f, 170f); quadraticTo(c2.x, c2.y, p3.x, p3.y)
                }
                drawPath(frontCap, wallColor, style = wallStroke)

                // Solid wall segments + line-colored accent stripes between the 4 doors
                var cur = 28f
                val wallSegs = mutableListOf<Pair<Float, Float>>()
                for ((d0, d1) in metroDoors) {
                    if (d0 > cur) wallSegs.add(cur to d0)
                    cur = d1
                }
                if (652f > cur) wallSegs.add(cur to 652f)

                for ((w0, w1) in wallSegs) {
                    drawLine(wallColor, pt(w0, 16f), pt(w1, 16f), 2f * s)
                    drawLine(wallColor, pt(w0, 170f), pt(w1, 170f), 2f * s)
                    drawLine(accentColor.copy(alpha = 0.8f), pt(w0, 18.5f), pt(w1, 18.5f), 2.5f * s)
                    drawLine(accentColor.copy(alpha = 0.8f), pt(w0, 167.5f), pt(w1, 167.5f), 2.5f * s)
                }

                // 4 double sliding door tracks on BOTH walls
                val doorTrackColor = Color(0xD9008CFF)
                for ((d0, d1) in metroDoors) {
                    drawLine(doorTrackColor, pt(d0, 16f), pt(d1, 16f), 2f * s, pathEffect = doorDash)
                    drawLine(doorTrackColor, pt(d0, 170f), pt(d1, 170f), 2f * s, pathEffect = doorDash)
                }
            } else {
                // 1. Gangway bellows (rear = bottom, front = top)
                drawWebRect(FloorRect(6f, 70f, 10f, 46f, 2f, Color(0xFF252932), Color(0xFF3F4554), 1f))
                drawWebRect(FloorRect(664f, 70f, 10f, 46f, 2f, Color(0xFF252932), Color(0xFF3F4554), 1f))

                // 2. Main carriage floor fill
                drawWebRect(FloorRect(16f, 16f, 648f, 154f, 12f, Color(0xFF171A21)))

                // 3. Vestibule subtle floor shading
                drawWebRect(FloorRect(17f, 17f, 57f, 152f, 10f, Color(0x0B0099FF)))
                drawWebRect(FloorRect(606f, 17f, 57f, 152f, 10f, Color(0x0B0099FF)))

                // 4. Accent stripes along cabin walls
                drawLine(accentColor.copy(alpha = 0.75f), pt(74f, 18f), pt(606f, 18f), 2.5f * s)
                drawLine(accentColor.copy(alpha = 0.75f), pt(74f, 168f), pt(606f, 168f), 2.5f * s)

                // 5. Outer walls with explicit sliding door gaps
                val rearPath = Path().apply {
                    val p0 = pt(30f, 16f); moveTo(p0.x, p0.y)
                    val p1 = pt(28f, 16f); lineTo(p1.x, p1.y)
                    val c1 = pt(16f, 16f); val p2 = pt(16f, 28f); quadraticTo(c1.x, c1.y, p2.x, p2.y)
                    val p3 = pt(16f, 158f); lineTo(p3.x, p3.y)
                    val c2 = pt(16f, 170f); val p4 = pt(28f, 170f); quadraticTo(c2.x, c2.y, p4.x, p4.y)
                    val p5 = pt(30f, 170f); lineTo(p5.x, p5.y)
                }
                drawPath(rearPath, wallColor, style = wallStroke)

                drawLine(wallColor, pt(60f, 16f), pt(620f, 16f), 2f * s)
                drawLine(wallColor, pt(60f, 170f), pt(620f, 170f), 2f * s)

                val frontPath = Path().apply {
                    val p0 = pt(650f, 16f); moveTo(p0.x, p0.y)
                    val p1 = pt(652f, 16f); lineTo(p1.x, p1.y)
                    val c1 = pt(664f, 16f); val p2 = pt(664f, 28f); quadraticTo(c1.x, c1.y, p2.x, p2.y)
                    val p3 = pt(664f, 158f); lineTo(p3.x, p3.y)
                    val c2 = pt(664f, 170f); val p4 = pt(652f, 170f); quadraticTo(c2.x, c2.y, p4.x, p4.y)
                    val p5 = pt(650f, 170f); lineTo(p5.x, p5.y)
                }
                drawPath(frontPath, wallColor, style = wallStroke)

                // 6. Sliding door dashed blue tracks
                val doorTrackColor = Color(0xBF0099FF)
                drawLine(doorTrackColor, pt(30f, 16f), pt(60f, 16f), 2f * s, pathEffect = doorDash)
                drawLine(doorTrackColor, pt(30f, 170f), pt(60f, 170f), 2f * s, pathEffect = doorDash)
                drawLine(doorTrackColor, pt(620f, 16f), pt(650f, 16f), 2f * s, pathEffect = doorDash)
                drawLine(doorTrackColor, pt(620f, 170f), pt(650f, 170f), 2f * s, pathEffect = doorDash)

                // 7. Interior vestibule partition walls with open aisle doorways
                val partColor = Color(0xFF363D4D)
                drawLine(partColor, pt(74f, 16f), pt(74f, 70f), 1.5f * s)
                drawLine(partColor, pt(74f, 116f), pt(74f, 170f), 1.5f * s)
                drawLine(partColor, pt(606f, 16f), pt(606f, 70f), 1.5f * s)
                drawLine(partColor, pt(606f, 116f), pt(606f, 170f), 1.5f * s)
            }

            // 8. Layout rects (compartments, quiet highlight, bistro standing box)
            for (r in plan.rects) drawWebRect(r)

            // 9. Layout lines (corridor wall, sliding door cutouts, bistro counter)
            for (l in plan.lines) {
                drawLine(
                    color = l.color,
                    start = pt(l.x1, l.y1),
                    end = pt(l.x2, l.y2),
                    strokeWidth = l.strokeWidth * s,
                    cap = if (l.roundCap) StrokeCap.Round else StrokeCap.Butt
                )
            }

            // 10. Standing bistro circles
            for (c in plan.circles) {
                val center = pt(c.cx, c.cy)
                drawCircle(c.fill, radius = c.r * s, center = center)
                drawCircle(c.stroke, radius = c.r * s, center = center, style = Stroke(width = c.strokeWidth * s))
            }

            // 11. Tables
            for (t in plan.tables) drawWebRect(t)

            // 12. Facility box backgrounds & outlines
            for (f in plan.facilities) {
                drawWebRect(
                    FloorRect(
                        x = f.x, y = f.y, w = f.w, h = f.h, rx = 6f,
                        fill = Color(0x09FFFFFF),
                        stroke = f.accent,
                        strokeWidth = 1f,
                        dashed = f.dashed
                    )
                )
            }
        }

        // Layer 2: Blue door entry arrows (▸ on left wall, ◂ on right wall)
        val doorArrowPositions = if (isMetroCar) {
            metroDoors.flatMap { (d0, d1) ->
                val mid = (d0 + d1) / 2f
                listOf(Triple(mid, 8f, "▸"), Triple(mid, 178f, "◂"))
            }
        } else {
            listOf(
                Triple(45f, 8f, "▸"),
                Triple(45f, 178f, "◂"),
                Triple(635f, 8f, "▸"),
                Triple(635f, 178f, "◂")
            )
        }
        for ((wx, wy, glyph) in doorArrowPositions) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset(x = ((rotX(wy) - 7f) * scale).dp, y = ((rotY(wx) - 8f) * scale).dp)
                    .size(width = (14f * scale).dp, height = (16f * scale).dp)
            ) {
                Text(
                    text = glyph,
                    fontSize = (10f * scale).sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF008CFF),
                    textAlign = TextAlign.Center
                )
            }
        }

        // Layer 3: Travel direction indicator in front (top) vestibule
        val dirArrowX = if (isMetroCar && isCabFront) 586f else 635f
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset(x = ((rotX(93f) - 10f) * scale).dp, y = ((rotY(dirArrowX) - 10f) * scale).dp)
                .size((20f * scale).dp)
        ) {
            Text(
                text = "↑",
                fontSize = (13f * scale).sp,
                fontWeight = FontWeight.Bold,
                color = Color(0x47FFFFFF),
                textAlign = TextAlign.Center
            )
        }

        // Layer 4: Facility icons & badges centered inside each rotated facility box
        for (f in plan.facilities) {
            val vb = rotRect(f.x, f.y, f.w, f.h)
            val isTall = vb.vh >= vb.vw
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset(x = (vb.vx * scale).dp, y = (vb.vy * scale).dp)
                    .size(width = (vb.vw * scale).dp, height = (vb.vh * scale).dp)
            ) {
                if (isTall) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy((2f * scale).dp)
                    ) {
                        for (ic in f.icons) {
                            Icon(
                                painter = painterResource(carAmenityIcon(ic.name)),
                                contentDescription = null,
                                tint = ic.color,
                                modifier = Modifier.size((14.5f * scale).dp)
                            )
                        }
                        if (f.badgeText.isNotEmpty()) {
                            Text(
                                text = f.badgeText,
                                fontSize = (10f * scale).sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE2E8F0)
                            )
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy((3f * scale).dp)
                    ) {
                        for (ic in f.icons) {
                            Icon(
                                painter = painterResource(carAmenityIcon(ic.name)),
                                contentDescription = null,
                                tint = ic.color,
                                modifier = Modifier.size((14.5f * scale).dp)
                            )
                        }
                        if (f.badgeText.isNotEmpty()) {
                            Text(
                                text = f.badgeText,
                                fontSize = (10f * scale).sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE2E8F0)
                            )
                        }
                    }
                }
            }
        }

        // Layer 5: Floating zone icons (quiet / kids / 1st class)
        for (fi in plan.floatingIcons) {
            val vb = rotRect(fi.x, fi.y, fi.size, fi.size)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset(x = (vb.vx * scale).dp, y = (vb.vy * scale).dp)
                    .size(width = (vb.vw * scale).dp, height = (vb.vh * scale).dp)
            ) {
                Icon(
                    painter = painterResource(carAmenityIcon(fi.name)),
                    contentDescription = null,
                    tint = fi.color,
                    modifier = Modifier.size((fi.size * scale).dp)
                )
            }
        }

        // Layer 6: Clickable seats at exact 90° CCW rotated positions (identical to Web CSS)
        for (seat in plan.seats) {
            val vb = rotRect(seat.x, seat.y, seat.w, seat.h)
            val isReserved = reservedSeatNum != null && seat.num == reservedSeatNum
            val isSel = selectedSeat?.num == seat.num
            val cushionBg = when {
                isReserved -> Color(0xFF00FF66)
                isSel -> Color(0xFF0099FF)
                else -> Color(0xFF252B37)
            }
            val cushionBorder = when {
                isReserved -> Color.White
                isSel -> Color(0xFF7DD3FC)
                else -> Color(0xFF434D61)
            }
            val backrestCol = when {
                isReserved -> Color(0xFF065F46)
                isSel -> Color(0xFFE0F2FE)
                else -> Color(0xFF5C6882)
            }
            val numCol = when {
                isReserved -> Color.Black
                isSel -> Color.White
                else -> Color(0xFFCBD5E1)
            }
            val seatShape = RoundedCornerShape((4f * scale).dp)

            Box(
                modifier = Modifier
                    .offset(x = (vb.vx * scale).dp, y = (vb.vy * scale).dp)
                    .size(width = (vb.vw * scale).dp, height = (vb.vh * scale).dp)
                    .clip(seatShape)
                    .background(cushionBg)
                    .border(
                        width = (if (isReserved || isSel) 1.6f else 1f).dp,
                        color = cushionBorder,
                        shape = seatShape
                    )
                    .clickable { onSelectSeat(seat) }
            ) {
                // Backrest bar: longitudinal metro bench (left/right wall) or forward/backward (bottom/top)
                if (seat.facingSide != null) {
                    val isLeftWall = seat.facingSide == "down"
                    Box(
                        modifier = Modifier
                            .align(if (isLeftWall) Alignment.CenterStart else Alignment.CenterEnd)
                            .padding(vertical = (2f * scale).dp)
                            .fillMaxHeight()
                            .width((4f * scale).dp)
                            .clip(RoundedCornerShape((2f * scale).dp))
                            .background(backrestCol)
                    )
                    Text(
                        text = seat.num.toString(),
                        fontSize = (8.8f * scale).sp,
                        fontWeight = FontWeight.Bold,
                        color = numCol,
                        textAlign = TextAlign.Center,
                        lineHeight = (9.5f * scale).sp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(
                                start = if (isLeftWall) (2.5f * scale).dp else 0.dp,
                                end = if (isLeftWall) 0.dp else (2.5f * scale).dp
                            )
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .align(if (seat.facingForward) Alignment.BottomCenter else Alignment.TopCenter)
                            .padding(horizontal = (2f * scale).dp)
                            .fillMaxWidth()
                            .height((4f * scale).dp)
                            .clip(RoundedCornerShape((2f * scale).dp))
                            .background(backrestCol)
                    )
                    Text(
                        text = seat.num.toString(),
                        fontSize = (9.2f * scale).sp,
                        fontWeight = FontWeight.Bold,
                        color = numCol,
                        textAlign = TextAlign.Center,
                        lineHeight = (10f * scale).sp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(
                                top = if (seat.facingForward) 0.dp else (2.5f * scale).dp,
                                bottom = if (seat.facingForward) (2.5f * scale).dp else 0.dp
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun ExactSvgCarriageFloorplan(
    plan: ExactCoachPlan,
    accentColor: Color,
    selectedSeatNum: Int?,
    reservedSeatNum: Int?,
    onSelectSeat: (ExactSeatPoint) -> Unit,
    scale: Float,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        // Dark OpenTransit carriage hull + exact tables/WC/racks converted from carrier SVG
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = size.width / plan.viewW.coerceAtLeast(100f)
            val marginX = 8f * s
            val marginY = 18f * s
            val hullW = (size.width - marginX * 2f).coerceAtLeast(20f)
            val hullH = (size.height - marginY * 2f).coerceAtLeast(40f)

            // Main hull
            drawRoundRect(
                color = Color(0xFF171A21),
                topLeft = Offset(marginX, marginY),
                size = Size(hullW, hullH),
                cornerRadius = CornerRadius(12f * s, 12f * s)
            )
            drawRoundRect(
                color = Color(0xFF475063),
                topLeft = Offset(marginX, marginY),
                size = Size(hullW, hullH),
                cornerRadius = CornerRadius(12f * s, 12f * s),
                style = Stroke(width = 1.8f * s)
            )
            // Left/right class accent stripes (replaced by per-section rails when coach has split classes)
            val hasClassSections = plan.facilities.any { it.type == "class_business" || it.type == "class_relax" }
            if (!hasClassSections) {
                drawLine(accentColor.copy(alpha = 0.7f), Offset(marginX + 2f * s, marginY + 40f * s), Offset(marginX + 2f * s, marginY + hullH - 40f * s), 2f * s)
                drawLine(accentColor.copy(alpha = 0.7f), Offset(marginX + hullW - 2f * s, marginY + 40f * s), Offset(marginX + hullW - 2f * s, marginY + hullH - 40f * s), 2f * s)
            }

            // Exact facilities (zones, tables, WCs, service rooms, racks, boarding doors) from SVG
            // Clamp all interior shapes inside carriage walls so tables/rooms NEVER overflow outside the train hull
            val innerLeft = marginX + 4f * s
            val innerRight = marginX + hullW - 4f * s
            val innerTop = marginY + 4f * s
            val innerBottom = marginY + hullH - 4f * s
            fun clampedRect(fx: Float, fy: Float, fw: Float, fh: Float): Pair<Offset, Size>? {
                val x1 = (fx * s).coerceIn(innerLeft, innerRight)
                val y1 = (fy * s).coerceIn(innerTop, innerBottom)
                val x2 = ((fx + fw) * s).coerceIn(innerLeft, innerRight)
                val y2 = ((fy + fh) * s).coerceIn(innerTop, innerBottom)
                if (x2 - x1 < 2f || y2 - y1 < 2f) return null
                return Offset(x1, y1) to Size(x2 - x1, y2 - y1)
            }

            val doorDash = PathEffect.dashPathEffect(floatArrayOf(4f * s, 3f * s), 0f)
            // First draw background zones (quiet, kids, luggage_zone, service, wc, rack)
            for (f in plan.facilities) {
                if (f.type == "door_step") {
                    val isLeft = (f.x + f.w / 2f) < plan.viewW / 2f
                    val wallX = if (isLeft) marginX else (marginX + hullW)
                    drawLine(Color(0xFF008CFF), Offset(wallX, (f.y * s).coerceIn(innerTop, innerBottom)), Offset(wallX, ((f.y + f.h) * s).coerceIn(innerTop, innerBottom)), 2.8f * s, pathEffect = doorDash)
                    continue
                }
                val rect = clampedRect(f.x, f.y, f.w, f.h) ?: continue
                val tl = rect.first
                val sz = rect.second
                when (f.type) {
                    "class_business" -> {
                        drawRoundRect(Color(0x12FBBF24), tl, sz, CornerRadius(6f * s, 6f * s))
                        drawRoundRect(Color(0x66FBBF24), tl, sz, CornerRadius(6f * s, 6f * s), style = Stroke(1.1f * s))
                        drawLine(Color(0xFFFBBF24), Offset(marginX + 2f * s, tl.y + 4f * s), Offset(marginX + 2f * s, tl.y + sz.height - 4f * s), 2.5f * s)
                        drawLine(Color(0xFFFBBF24), Offset(marginX + hullW - 2f * s, tl.y + 4f * s), Offset(marginX + hullW - 2f * s, tl.y + sz.height - 4f * s), 2.5f * s)
                    }
                    "class_relax" -> {
                        drawRoundRect(Color(0x12FB923C), tl, sz, CornerRadius(6f * s, 6f * s))
                        drawRoundRect(Color(0x66FB923C), tl, sz, CornerRadius(6f * s, 6f * s), style = Stroke(1.1f * s))
                        drawLine(Color(0xFFFB923C), Offset(marginX + 2f * s, tl.y + 4f * s), Offset(marginX + 2f * s, tl.y + sz.height - 4f * s), 2.5f * s)
                        drawLine(Color(0xFFFB923C), Offset(marginX + hullW - 2f * s, tl.y + 4f * s), Offset(marginX + hullW - 2f * s, tl.y + sz.height - 4f * s), 2.5f * s)
                    }
                    "quiet" -> {
                        drawRoundRect(Color(0x1FFACC15), tl, sz, CornerRadius(4f * s, 4f * s))
                        drawRoundRect(Color(0x66FACC15), tl, sz, CornerRadius(4f * s, 4f * s), style = Stroke(1f * s))
                    }
                    "kids" -> {
                        drawRoundRect(Color(0x24FB923C), tl, sz, CornerRadius(4f * s, 4f * s))
                        drawRoundRect(Color(0x80FB923C), tl, sz, CornerRadius(4f * s, 4f * s), style = Stroke(1.2f * s))
                    }
                    "luggage_zone" -> {
                        drawRoundRect(Color(0xFF1F242E), tl, sz, CornerRadius(4f * s, 4f * s))
                        drawRoundRect(Color(0xFF3E4656), tl, sz, CornerRadius(4f * s, 4f * s), style = Stroke(1f * s, pathEffect = doorDash))
                    }
                    "service" -> {
                        drawRoundRect(Color(0xFF131D30), tl, sz, CornerRadius(4f * s, 4f * s))
                        drawRoundRect(Color(0xFF2B3C59), tl, sz, CornerRadius(4f * s, 4f * s), style = Stroke(1f * s))
                    }
                    "wc" -> {
                        drawRoundRect(Color(0xFF1E293B), tl, sz, CornerRadius(5f * s, 5f * s))
                        drawRoundRect(Color(0xFF475569), tl, sz, CornerRadius(5f * s, 5f * s), style = Stroke(1.2f * s))
                    }
                    "rack" -> {
                        drawRoundRect(Color(0xFF162724), tl, sz, CornerRadius(5f * s, 5f * s))
                        drawRoundRect(Color(0xFF34D399).copy(alpha = 0.6f), tl, sz, CornerRadius(5f * s, 5f * s), style = Stroke(1.1f * s))
                    }
                    "wheelchair" -> {
                        drawRoundRect(Color(0x1E38BDF8), tl, sz, CornerRadius(4f * s, 4f * s))
                        drawRoundRect(Color(0x8038BDF8), tl, sz, CornerRadius(4f * s, 4f * s), style = Stroke(1.1f * s))
                    }
                }
            }
            // Draw tables on top of zone fills (clamped strictly inside carriage walls)
            for (f in plan.facilities) {
                if (f.type == "table") {
                    val rect = clampedRect(f.x, f.y, f.w, f.h) ?: continue
                    drawRoundRect(Color(0xFF4B3726), rect.first, rect.second, CornerRadius(3f * s, 3f * s))
                    drawRoundRect(Color(0xFF8B6745), rect.first, rect.second, CornerRadius(3f * s, 3f * s), style = Stroke(1f * s))
                }
            }
            // Draw compartment & section dividers (solid walls + dashed interior doors), clamped inside hull
            for (dv in plan.dividers) {
                drawLine(
                    color = if (dv.dashed) Color(0xFF64748B) else Color(0xFF4B5568),
                    start = Offset((dv.x1 * s).coerceIn(innerLeft, innerRight), (dv.y1 * s).coerceIn(innerTop, innerBottom)),
                    end = Offset((dv.x2 * s).coerceIn(innerLeft, innerRight), (dv.y2 * s).coerceIn(innerTop, innerBottom)),
                    strokeWidth = (if (dv.dashed) 1.3f else 1.5f) * s,
                    pathEffect = if (dv.dashed) doorDash else null
                )
            }
        }

        // Facility & zone icons (WC, rack, quiet, kids, wheelchair, luggage, service) + split class labels
        for (f in plan.facilities) {
            if ((f.type == "class_business" || f.type == "class_relax") && !f.label.isNullOrBlank()) {
                val badgeCol = if (f.type == "class_business") Color(0xFFFBBF24) else Color(0xFFFB923C)
                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier
                        .offset(x = (f.x * scale).dp, y = ((f.y + 2f) * scale).dp)
                        .width((f.w * scale).dp)
                ) {
                    Surface(
                        color = Color(0xE611151D),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, badgeCol.copy(alpha = 0.75f))
                    ) {
                        Text(
                            text = f.label,
                            fontSize = (7.2f * scale).coerceIn(7f, 10f).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = badgeCol,
                            letterSpacing = 0.4.sp,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
                continue
            }
            val iconSpec = when (f.type) {
                "wc" -> CoolIcons.Toilet to Color(0xFF94A3B8)
                "rack" -> CoolIcons.Briefcase to Color(0xFF34D399)
                "luggage_zone" -> CoolIcons.Briefcase to Color(0xFF94A3B8).copy(alpha = 0.65f)
                "service" -> CoolIcons.Utensils to Color(0xFF64748B).copy(alpha = 0.8f)
                "quiet" -> CoolIcons.VolumeOff to Color(0xFFFACC15)
                "kids" -> CoolIcons.Baby to Color(0xFFFB923C)
                "wheelchair" -> CoolIcons.Wheelchair to Color(0xFF38BDF8)
                else -> null
            }
            if (iconSpec != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = (f.x * scale).dp, y = (f.y * scale).dp)
                        .size(width = (f.w * scale).dp, height = (f.h * scale).dp)
                ) {
                    Icon(
                        painter = painterResource(iconSpec.first),
                        contentDescription = null,
                        tint = iconSpec.second,
                        modifier = Modifier.size((minOf(f.w, f.h) * 0.36f * scale).coerceIn(11f, 22f).dp)
                    )
                }
            }
        }

        // Exact clickable seats converted from carrier SVG + live availability + directional headrest bar
        for (seat in plan.seats) {
            val isReserved = reservedSeatNum != null && seat.num == reservedSeatNum
            val isSel = selectedSeatNum == seat.num
            val bg = when {
                isReserved -> Color(0xFF00FF66)
                isSel -> Color(0xFF0099FF)
                seat.isFree -> Color(0xFF1E3228)
                else -> Color(0xFF232732)
            }
            val borderCol = when {
                isReserved -> Color.White
                isSel -> Color(0xFF7DD3FC)
                seat.isFree -> Color(0xFF22C55E)
                else -> Color(0xFF3B4354)
            }
            val headCol = when {
                isReserved -> Color(0xFF052E16)
                isSel -> Color.White.copy(alpha = 0.85f)
                seat.isFree -> Color(0xFF4ADE80)
                else -> Color(0xFF64748B)
            }
            val txtCol = when {
                isReserved -> Color.Black
                isSel -> Color.White
                seat.isFree -> Color(0xFFE2FBE8)
                else -> Color(0xFF8B95A8)
            }
            val facingUp = seat.facing != "down"
            val shape = RoundedCornerShape((5f * scale).coerceIn(3.5f, 6.5f).dp)
            val seatW = (seat.w * scale).dp
            val seatH = (seat.h * scale).dp
            val hrH = (seat.h * 0.17f * scale).coerceIn(2.5f, 4.5f).dp
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset(x = (seat.x * scale).dp, y = (seat.y * scale).dp)
                    .size(width = seatW, height = seatH)
                    .clip(shape)
                    .background(bg)
                    .border(width = (if (isReserved || isSel) 1.5f else 1f).dp, color = borderCol, shape = shape)
                    .clickable { onSelectSeat(seat) }
            ) {
                // Directional headrest/backrest bar (bottom edge when facing UP ↑, top edge when facing DOWN ↓)
                Box(
                    modifier = Modifier
                        .align(if (facingUp) Alignment.BottomCenter else Alignment.TopCenter)
                        .padding(horizontal = 3.dp, vertical = 1.5.dp)
                        .fillMaxWidth()
                        .height(hrH)
                        .clip(RoundedCornerShape(2.dp))
                        .background(headCol.copy(alpha = 0.85f))
                )
                val seatText = seat.label?.takeIf { it.isNotBlank() } ?: seat.num.toString()
                Text(
                    text = seatText,
                    fontSize = (minOf(seat.w, seat.h) * (if (seatText.length >= 3) 0.34f else 0.40f) * scale).coerceIn(7.0f, 11.5f).sp,
                    fontWeight = FontWeight.Bold,
                    color = txtCol,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(
                        top = if (!facingUp) hrH * 0.5f else 0.dp,
                        bottom = if (facingUp) hrH * 0.5f else 0.dp
                    )
                )
            }
        }
    }
}
