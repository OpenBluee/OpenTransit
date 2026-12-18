package eu.openblue.transit.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.openblue.transit.data.CustomLayoutCell
import eu.openblue.transit.data.CustomVehicleLayout
import eu.openblue.transit.ui.theme.CoolIcons
import eu.openblue.transit.ui.theme.WebColors
import eu.openblue.transit.ui.theme.tr

private const val BUS_STEP = 30f
private const val BUS_CELL = 25f
private const val BUS_PAD_Y = 12f
private const val BUS_PAD_X = 10f
private const val BUS_BELLOWS_H = 14f
private const val BUS_MARGIN_X = 16f
private const val BUS_MARGIN_Y = 14f

private data class BusSectionLayout(
    val startRow: Int,
    val endRow: Int,
    val yTop: Float,
    val height: Float,
    val isFront: Boolean,
    val isRear: Boolean
)

private data class BusDoorArrow(
    val side: String, // "left" | "right"
    val midY: Float
)

private data class MergedBusRect(
    val type: String,
    val col1: Int,
    val col2: Int,
    val row1: Int,
    val row2: Int,
    val rotation: Int
)

private val MERGEABLE_BUS_TYPES = setOf("wc", "bike", "wheelchair", "stroller", "luggage", "bistro", "stairs", "table", "wall", "driver")

private fun extractMergedBusRects(
    sec: BusSectionLayout,
    cols: Int,
    cellMap: Map<Pair<Int, Int>, CustomLayoutCell>
): List<MergedBusRect> {
    val visited = mutableSetOf<Pair<Int, Int>>()
    val out = mutableListOf<MergedBusRect>()
    for (r in sec.startRow..sec.endRow) {
        for (col in 0 until cols) {
            val k = col to r
            if (k in visited) continue
            val cell = cellMap[k] ?: continue
            if (cell.type !in MERGEABLE_BUS_TYPES) continue
            val type = cell.type
            var maxCol = col
            while (maxCol + 1 < cols && (maxCol + 1 to r) !in visited && cellMap[maxCol + 1 to r]?.type == type) {
                maxCol++
            }
            var maxRow = r
            outer@ while (maxRow + 1 <= sec.endRow) {
                for (c2 in col..maxCol) {
                    if ((c2 to maxRow + 1) in visited || cellMap[c2 to maxRow + 1]?.type != type) {
                        break@outer
                    }
                }
                maxRow++
            }
            for (r2 in r..maxRow) {
                for (c2 in col..maxCol) {
                    visited.add(c2 to r2)
                }
            }
            out.add(MergedBusRect(type, col, maxCol, r, maxRow, cell.rotation))
        }
    }
    return out
}

@Composable
fun CustomLayoutCard(
    layout: CustomVehicleLayout,
    direction: String = "",
    modifier: Modifier = Modifier
) {
    if (layout.cells.isEmpty()) return
    val isDoubleDecker = remember(layout) { layout.decks >= 2 || layout.cells.any { it.deck == 1 } }
    var activeDeck by remember(layout.id) { mutableStateOf(0) }
    var selectedCell by remember(layout.id, activeDeck) { mutableStateOf<CustomLayoutCell?>(null) }

    val cols = layout.cols.coerceIn(3, 12)
    val rows = layout.rows.coerceIn(4, 30)

    val seatTypes = remember { setOf("seat", "priority_seat", "fold_seat") }

    val deckSeatCounts = remember(layout) {
        var d0 = 0
        var d1 = 0
        for (c in layout.cells) {
            if (c.type in seatTypes) {
                if (c.deck == 1) d1++ else d0++
            }
        }
        d0 to d1
    }

    // Build cell map & edge door set for the active deck
    val (cellMap, edgeDoorRows, seatCount) = remember(layout, activeDeck) {
        val map = mutableMapOf<Pair<Int, Int>, CustomLayoutCell>()
        val doors = mutableSetOf<String>()
        var seats = 0
        if (activeDeck == 0) {
            for (d in layout.doors) {
                val side = if (d.side == "left") "left" else "right"
                val span = d.span.coerceAtLeast(1)
                for (i in 0 until span) {
                    val r = d.row + i
                    if (r in 0 until rows) doors.add("$side:$r")
                }
            }
        }
        for (c in layout.cells) {
            if (c.x in 0 until cols && c.y in 0 until rows) {
                if (c.type == "door") {
                    if (activeDeck == 0 && c.deck == 0) {
                        val side = if (c.x == 0) "left" else "right"
                        doors.add("$side:${c.y}")
                    }
                    continue
                }
                if (c.type in seatTypes) seats++
                if (c.deck == activeDeck) {
                    map[c.x to c.y] = c
                }
            }
        }
        Triple(map, doors, seats)
    }

    // Split rows into articulated sections based on layout.joints
    val sections = remember(layout, rows) {
        val jointsSet = layout.joints.filter { it in 0 until (rows - 1) }.toSet()
        val raw = mutableListOf<Pair<Int, Int>>()
        var start = 0
        for (r in 0 until rows) {
            if (r < rows - 1 && r in jointsSet) {
                raw.add(start to r)
                start = r + 1
            }
        }
        raw.add(start to (rows - 1))

        val out = mutableListOf<BusSectionLayout>()
        var curY = BUS_MARGIN_Y
        raw.forEachIndexed { idx, (s, e) ->
            val count = e - s + 1
            val h = BUS_PAD_Y * 2 + count * BUS_STEP - (BUS_STEP - BUS_CELL)
            out.add(
                BusSectionLayout(
                    startRow = s,
                    endRow = e,
                    yTop = curY,
                    height = h,
                    isFront = idx == 0,
                    isRear = idx == raw.lastIndex
                )
            )
            curY += h + if (idx < raw.lastIndex) BUS_BELLOWS_H else 0f
        }
        out
    }

    val hullW = BUS_PAD_X * 2 + cols * BUS_STEP - (BUS_STEP - BUS_CELL)
    val xLeft = BUS_MARGIN_X
    val xRight = xLeft + hullW
    val totalW = xRight + BUS_MARGIN_X
    val totalH = (sections.lastOrNull()?.let { it.yTop + it.height } ?: BUS_MARGIN_Y) + BUS_MARGIN_Y

    // Collect door arrow overlay coordinates
    val doorArrows = remember(sections, edgeDoorRows) {
        val list = mutableListOf<BusDoorArrow>()
        for (sec in sections) {
            for (side in listOf("left", "right")) {
                var r = sec.startRow
                while (r <= sec.endRow) {
                    if ("$side:$r" in edgeDoorRows) {
                        val startR = r
                        while (r + 1 <= sec.endRow && "$side:${r + 1}" in edgeDoorRows) r++
                        val endR = r
                        val dy1 = sec.yTop + BUS_PAD_Y + (startR - sec.startRow) * BUS_STEP - 2f
                        val dy2 = sec.yTop + BUS_PAD_Y + (endR - sec.startRow) * BUS_STEP + BUS_CELL + 2f
                        list.add(BusDoorArrow(side, (dy1 + dy2) / 2f))
                    }
                    r++
                }
            }
        }
        list
    }

    Surface(
        color = WebColors.Surface1,
        border = BorderStroke(1.dp, WebColors.Border),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("USPOŘÁDÁNÍ VOZIDLA", "VEHICLE LAYOUT"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WebColors.TextSecondary,
                        letterSpacing = 0.5.sp
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (layout.name.isNotBlank()) {
                            Text(
                                layout.name,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = WebColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (seatCount > 0) {
                            Text(
                                tr("• $seatCount míst", "• $seatCount seats"),
                                fontSize = 11.5.sp,
                                color = WebColors.TextTertiary
                            )
                        }
                    }
                }
                val dirTxt = direction.ifBlank { layout.headsign ?: "" }
                if (dirTxt.isNotBlank()) {
                    Surface(
                        color = Color(0x1F0099FF),
                        border = BorderStroke(1.dp, WebColors.AccentBorder),
                        shape = RoundedCornerShape(7.dp)
                    ) {
                        Text(
                            "↑ $dirTxt",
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

            if (isDoubleDecker) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        0 to tr("1. patro (${deckSeatCounts.first})", "Lower deck (${deckSeatCounts.first})"),
                        1 to tr("2. patro (${deckSeatCounts.second})", "Upper deck (${deckSeatCounts.second})")
                    ).forEach { (deckIdx, label) ->
                        val isSelDeck = activeDeck == deckIdx
                        Surface(
                            color = if (isSelDeck) WebColors.ObBlue else WebColors.Surface2,
                            border = BorderStroke(1.dp, if (isSelDeck) WebColors.ObBlue else WebColors.BorderStrong),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { activeDeck = deckIdx }
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelDeck) Color.White else WebColors.TextSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 7.dp, horizontal = 8.dp)
                            )
                        }
                    }
                }
            }

            // Exact 90° CCW rotated Web train-style bus hull
            Surface(
                color = Color(0xFF12151B),
                border = BorderStroke(1.dp, WebColors.Border),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                BoxWithConstraints(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                ) {
                    val canvasW = minOf(maxWidth, 248.dp)
                    val scale = canvasW.value / totalW
                    val canvasH = (totalH * scale).dp

                    Box(modifier = Modifier.size(width = canvasW, height = canvasH)) {
                        // Layer 1: Hull, articulated bellows, accent stripes, walls with door gaps, dashed door tracks, tables & walls
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val s = size.width / totalW
                            val wallColor = Color(0xFF475063)
                            val doorTrackColor = Color(0xD90099FF)
                            val doorDash = PathEffect.dashPathEffect(floatArrayOf(4f * s, 3f * s), 0f)
                            val accent = Color(0x8C38BDF8)

                            // 1. Articulated gangway bellows between sections
                            for (i in 0 until sections.lastIndex) {
                                val topSec = sections[i]
                                val by = topSec.yTop + topSec.height
                                val bx = xLeft + hullW * 0.22f
                                val bw = hullW * 0.56f
                                drawRoundRect(
                                    color = Color(0xFF252932),
                                    topLeft = Offset(bx * s, (by - 1f) * s),
                                    size = Size(bw * s, (BUS_BELLOWS_H + 2f) * s),
                                    cornerRadius = CornerRadius(2f * s, 2f * s)
                                )
                                drawRoundRect(
                                    color = Color(0xFF3F4554),
                                    topLeft = Offset(bx * s, (by - 1f) * s),
                                    size = Size(bw * s, (BUS_BELLOWS_H + 2f) * s),
                                    cornerRadius = CornerRadius(2f * s, 2f * s),
                                    style = Stroke(width = 1f * s)
                                )
                                // Bellows horizontal ribs
                                drawLine(
                                    Color(0xFF171A21),
                                    Offset((bx + 2f) * s, (by + 4f) * s),
                                    Offset((bx + bw - 2f) * s, (by + 4f) * s),
                                    strokeWidth = 1.5f * s
                                )
                                drawLine(
                                    Color(0xFF171A21),
                                    Offset((bx + 2f) * s, (by + BUS_BELLOWS_H - 4f) * s),
                                    Offset((bx + bw - 2f) * s, (by + BUS_BELLOWS_H - 4f) * s),
                                    strokeWidth = 1.5f * s
                                )
                            }

                            // 2. Each bus section hull
                            for (sec in sections) {
                                val rT = if (sec.isFront) 18f else 8f
                                val rB = if (sec.isRear) 12f else 8f
                                val y0 = sec.yTop
                                val y1 = sec.yTop + sec.height

                                // Floor fill
                                val floorPath = Path().apply {
                                    moveTo((xLeft + rT) * s, y0 * s)
                                    lineTo((xRight - rT) * s, y0 * s)
                                    quadraticTo(xRight * s, y0 * s, xRight * s, (y0 + rT) * s)
                                    lineTo(xRight * s, (y1 - rB) * s)
                                    quadraticTo(xRight * s, y1 * s, (xRight - rB) * s, y1 * s)
                                    lineTo((xLeft + rB) * s, y1 * s)
                                    quadraticTo(xLeft * s, y1 * s, xLeft * s, (y1 - rB) * s)
                                    lineTo(xLeft * s, (y0 + rT) * s)
                                    quadraticTo(xLeft * s, y0 * s, (xLeft + rT) * s, y0 * s)
                                    close()
                                }
                                drawPath(floorPath, Color(0xFF171A21))

                                // Subtle cabin accent stripes
                                drawLine(
                                    accent,
                                    Offset((xLeft + 2f) * s, (y0 + rT + 2f) * s),
                                    Offset((xLeft + 2f) * s, (y1 - rB - 2f) * s),
                                    strokeWidth = 2f * s
                                )
                                drawLine(
                                    accent,
                                    Offset((xRight - 2f) * s, (y0 + rT + 2f) * s),
                                    Offset((xRight - 2f) * s, (y1 - rB - 2f) * s),
                                    strokeWidth = 2f * s
                                )

                                // Top & Bottom horizontal end caps
                                val topCap = Path().apply {
                                    moveTo(xLeft * s, (y0 + rT) * s)
                                    quadraticTo(xLeft * s, y0 * s, (xLeft + rT) * s, y0 * s)
                                    lineTo((xRight - rT) * s, y0 * s)
                                    quadraticTo(xRight * s, y0 * s, xRight * s, (y0 + rT) * s)
                                }
                                drawPath(topCap, wallColor, style = Stroke(width = 2f * s))

                                val botCap = Path().apply {
                                    moveTo(xLeft * s, (y1 - rB) * s)
                                    quadraticTo(xLeft * s, y1 * s, (xLeft + rB) * s, y1 * s)
                                    lineTo((xRight - rB) * s, y1 * s)
                                    quadraticTo(xRight * s, y1 * s, xRight * s, (y1 - rB) * s)
                                }
                                drawPath(botCap, wallColor, style = Stroke(width = 2f * s))

                                // Left & Right outer side walls with explicit door cutouts
                                for (side in listOf("left", "right")) {
                                    val xWall = if (side == "left") xLeft else xRight
                                    val wallStart = y0 + rT
                                    val wallEnd = y1 - rB

                                    val doorIntervals = mutableListOf<Pair<Float, Float>>()
                                    var r = sec.startRow
                                    while (r <= sec.endRow) {
                                        if ("$side:$r" in edgeDoorRows) {
                                            val startR = r
                                            while (r + 1 <= sec.endRow && "$side:${r + 1}" in edgeDoorRows) r++
                                            val endR = r
                                            val dy1 = (sec.yTop + BUS_PAD_Y + (startR - sec.startRow) * BUS_STEP - 2f).coerceAtLeast(wallStart)
                                            val dy2 = (sec.yTop + BUS_PAD_Y + (endR - sec.startRow) * BUS_STEP + BUS_CELL + 2f).coerceAtMost(wallEnd)
                                            doorIntervals.add(dy1 to dy2)
                                        }
                                        r++
                                    }

                                    var segY = wallStart
                                    for ((dy1, dy2) in doorIntervals) {
                                        if (dy1 > segY) {
                                            drawLine(wallColor, Offset(xWall * s, segY * s), Offset(xWall * s, dy1 * s), strokeWidth = 2f * s)
                                        }
                                        // Subtle doorway tint inside hull
                                        val tintX = if (side == "left") (xLeft + 2f) else (xRight - 22f)
                                        drawRoundRect(
                                            color = Color(0x100099FF),
                                            topLeft = Offset(tintX * s, dy1 * s),
                                            size = Size(20f * s, (dy2 - dy1) * s),
                                            cornerRadius = CornerRadius(3f * s, 3f * s)
                                        )
                                        // Blue dashed sliding door track
                                        drawLine(
                                            doorTrackColor,
                                            Offset(xWall * s, dy1 * s),
                                            Offset(xWall * s, dy2 * s),
                                            strokeWidth = 2.2f * s,
                                            pathEffect = doorDash
                                        )
                                        segY = dy2
                                    }
                                    if (segY < wallEnd) {
                                        drawLine(wallColor, Offset(xWall * s, segY * s), Offset(xWall * s, wallEnd * s), strokeWidth = 2f * s)
                                    }
                                }

                                // Smart merged non-interactive walls, tables & stair treads
                                val mergedInSec = extractMergedBusRects(sec, cols, cellMap)
                                for (m in mergedInSec) {
                                    val rx = xLeft + BUS_PAD_X + m.col1 * BUS_STEP
                                    val rw = (m.col2 - m.col1) * BUS_STEP + BUS_CELL
                                    val ry = sec.yTop + BUS_PAD_Y + (m.row1 - sec.startRow) * BUS_STEP
                                    val rh = (m.row2 - m.row1) * BUS_STEP + BUS_CELL
                                    when (m.type) {
                                        "wall" -> {
                                            if (m.row1 == m.row2 && m.col2 > m.col1) {
                                                val by = ry + (BUS_CELL - 6f) / 2f
                                                drawRoundRect(Color(0xFF3A4152), Offset(rx * s, by * s), Size(rw * s, 6f * s), CornerRadius(2f * s, 2f * s))
                                            } else if (m.col1 == m.col2 && m.row2 > m.row1) {
                                                val bx = rx + (BUS_CELL - 6f) / 2f
                                                drawRoundRect(Color(0xFF3A4152), Offset(bx * s, ry * s), Size(6f * s, rh * s), CornerRadius(2f * s, 2f * s))
                                            } else {
                                                drawRoundRect(Color(0xFF2C3342), Offset((rx + 2f) * s, (ry + 2f) * s), Size((rw - 4f) * s, (rh - 4f) * s), CornerRadius(3f * s, 3f * s))
                                            }
                                        }
                                        "table" -> {
                                            val wideX = m.col2 > m.col1
                                            val tw = if (wideX) rw - 4f else (rw - 6f).coerceAtMost(12f)
                                            val th = if (wideX) (rh - 6f).coerceAtMost(12f) else rh - 4f
                                            val tx = rx + (rw - tw) / 2f
                                            val ty = ry + (rh - th) / 2f
                                            drawRoundRect(Color(0xFF262C38), Offset(tx * s, ty * s), Size(tw * s, th * s), CornerRadius(3f * s, 3f * s))
                                            drawRoundRect(Color(0xFF4B5568), Offset(tx * s, ty * s), Size(tw * s, th * s), CornerRadius(3f * s, 3f * s), style = Stroke(width = 1f * s))
                                        }
                                        "stairs" -> {
                                            val stColor = WebColors.ObOrange
                                            drawRoundRect(Color(0x28FF5514), Offset(rx * s, ry * s), Size(rw * s, rh * s), CornerRadius(5f * s, 5f * s))
                                            drawRoundRect(stColor, Offset(rx * s, ry * s), Size(rw * s, rh * s), CornerRadius(5f * s, 5f * s), style = Stroke(width = 1.4f * s))
                                            if (rw >= rh) {
                                                val count = ((rw - 8f) / 5f).toInt().coerceAtLeast(4)
                                                for (step in 1 until count) {
                                                    val sx = rx + 4f + (step * (rw - 8f)) / count
                                                    drawLine(stColor.copy(alpha = 0.65f), Offset(sx * s, (ry + 3f) * s), Offset(sx * s, (ry + rh - 3f) * s), strokeWidth = 1.2f * s)
                                                }
                                            } else {
                                                val count = ((rh - 8f) / 5f).toInt().coerceAtLeast(4)
                                                for (step in 1 until count) {
                                                    val sy = ry + 4f + (step * (rh - 8f)) / count
                                                    drawLine(stColor.copy(alpha = 0.65f), Offset((rx + 3f) * s, sy * s), Offset((rx + rw - 3f) * s, sy * s), strokeWidth = 1.2f * s)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Layer 2: Front direction arrow ↑ on top of front section
                        sections.firstOrNull()?.let { frontSec ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .offset(x = ((xLeft + hullW / 2f - 8f) * scale).dp, y = ((frontSec.yTop + 1f) * scale).dp)
                                    .size(width = (16f * scale).dp, height = (12f * scale).dp)
                            ) {
                                Text(
                                    text = "↑",
                                    fontSize = (10f * scale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0x7338BDF8),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        // Layer 3: Blue entry chevrons outside each edge door
                        for (da in doorArrows) {
                            val ax = if (da.side == "left") (xLeft - 14f) else (xRight + 2f)
                            val glyph = if (da.side == "left") "▸" else "◂"
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .offset(x = (ax * scale).dp, y = ((da.midY - 8f) * scale).dp)
                                    .size(width = (12f * scale).dp, height = (16f * scale).dp)
                            ) {
                                Text(
                                    text = glyph,
                                    fontSize = (10.5f * scale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF0099FF),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        // Layer 4: Smart merged facilities & stairs + interactive seats
                        for (sec in sections) {
                            val mergedZones = extractMergedBusRects(sec, cols, cellMap)
                            for (m in mergedZones) {
                                if (m.type == "wall" || m.type == "table") continue
                                val rx = xLeft + BUS_PAD_X + m.col1 * BUS_STEP
                                val rw = (m.col2 - m.col1) * BUS_STEP + BUS_CELL
                                val ry = sec.yTop + BUS_PAD_Y + (m.row1 - sec.startRow) * BUS_STEP
                                val rh = (m.row2 - m.row1) * BUS_STEP + BUS_CELL
                                if (m.type == "stairs") {
                                    val arrowLbl = if (activeDeck == 0) "↑ 2F" else "↓ 1F"
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .offset(x = (rx * scale).dp, y = (ry * scale).dp)
                                            .size(width = (rw * scale).dp, height = (rh * scale).dp)
                                            .clickable(enabled = isDoubleDecker) {
                                                activeDeck = if (activeDeck == 0) 1 else 0
                                            }
                                    ) {
                                        Surface(
                                            color = Color(0xE0101012),
                                            border = BorderStroke(1.dp, WebColors.ObOrange),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = arrowLbl,
                                                fontSize = (8.5f * scale).sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = WebColors.OrangeLight,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                } else {
                                    val (iconRes, tint, lbl) = when (m.type) {
                                        "driver" -> Triple(CoolIcons.Gauge, WebColors.AccentLight, tr("Řidič", "Driver"))
                                        "wheelchair" -> Triple(CoolIcons.Wheelchair, WebColors.ObSky, tr("Vozík", "Wheelchair"))
                                        "stroller" -> Triple(CoolIcons.Baby, WebColors.ObPink, tr("Kočárek", "Stroller"))
                                        "bike" -> Triple(CoolIcons.Bike, WebColors.ObGreen, tr("Kola", "Bikes"))
                                        "wc" -> Triple(CoolIcons.Toilet, WebColors.ObPurple, "WC")
                                        "bistro" -> Triple(CoolIcons.Utensils, WebColors.ObYellow, "Bistro")
                                        "luggage" -> Triple(CoolIcons.Briefcase, WebColors.ObOrange, tr("Zavazadla", "Luggage"))
                                        else -> Triple(CoolIcons.CircleInfo, WebColors.TextSecondary, "")
                                    }
                                    val shape = RoundedCornerShape((5f * scale).dp)
                                    val showLbl = (rw >= 46f || rh >= 46f) && lbl.isNotEmpty()
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .offset(x = (rx * scale).dp, y = (ry * scale).dp)
                                            .size(width = (rw * scale).dp, height = (rh * scale).dp)
                                            .clip(shape)
                                            .background(tint.copy(alpha = 0.12f))
                                            .border(1.dp, tint.copy(alpha = 0.78f), shape)
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                painter = painterResource(iconRes),
                                                contentDescription = lbl,
                                                tint = tint,
                                                modifier = Modifier.size((if (rw >= 46f && rh >= 46f) 17f else 13.5f).times(scale).dp)
                                            )
                                            if (showLbl) {
                                                Text(
                                                    text = lbl,
                                                    fontSize = (8f * scale).sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = tint,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            for (r in sec.startRow..sec.endRow) {
                                val cy = sec.yTop + BUS_PAD_Y + (r - sec.startRow) * BUS_STEP
                                for (col in 0 until cols) {
                                    val cell = cellMap[col to r] ?: continue
                                    if (cell.type in MERGEABLE_BUS_TYPES) continue
                                    val cx = xLeft + BUS_PAD_X + col * BUS_STEP
                                    val rot = ((cell.rotation % 360) + 360) % 360
                                    val isSel = selectedCell == cell
                                    val boxShape = RoundedCornerShape((4f * scale).dp)

                                    if (cell.type in seatTypes) {
                                        val cushionBg = when {
                                            isSel -> Color(0xFF0099FF)
                                            cell.type == "priority_seat" -> Color(0xFF352915)
                                            cell.type == "fold_seat" -> Color(0xFF163024)
                                            else -> Color(0xFF252B37)
                                        }
                                        val cushionBorder = when {
                                            isSel -> Color(0xFF7DD3FC)
                                            cell.type == "priority_seat" -> Color(0xFFD97706)
                                            cell.type == "fold_seat" -> Color(0xFF16A34A)
                                            else -> Color(0xFF434D61)
                                        }
                                        val backCol = when {
                                            isSel -> Color(0xFFE0F2FE)
                                            cell.type == "priority_seat" -> Color(0xFFF59E0B)
                                            cell.type == "fold_seat" -> Color(0xFF22C55E)
                                            else -> Color(0xFF5C6882)
                                        }
                                        val numCol = when {
                                            isSel -> Color.White
                                            cell.type == "priority_seat" -> Color(0xFFFDE68A)
                                            cell.type == "fold_seat" -> Color(0xFFBBF7D0)
                                            else -> Color(0xFFCBD5E1)
                                        }

                                        Box(
                                            modifier = Modifier
                                                .offset(x = (cx * scale).dp, y = (cy * scale).dp)
                                                .size((BUS_CELL * scale).dp)
                                                .clip(boxShape)
                                                .background(cushionBg)
                                                .border((if (isSel) 1.5f else 1f).dp, cushionBorder, boxShape)
                                                .clickable { selectedCell = cell }
                                        ) {
                                            val barThick = (4f * scale).dp
                                            val barPad = (2f * scale).dp
                                            when (rot) {
                                                0 -> Box(
                                                    Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .padding(horizontal = barPad)
                                                        .fillMaxWidth()
                                                        .height(barThick)
                                                        .clip(RoundedCornerShape(barPad))
                                                        .background(backCol)
                                                )
                                                180 -> Box(
                                                    Modifier
                                                        .align(Alignment.TopCenter)
                                                        .padding(horizontal = barPad)
                                                        .fillMaxWidth()
                                                        .height(barThick)
                                                        .clip(RoundedCornerShape(barPad))
                                                        .background(backCol)
                                                )
                                                90 -> Box(
                                                    Modifier
                                                        .align(Alignment.CenterStart)
                                                        .padding(vertical = barPad)
                                                        .fillMaxHeight()
                                                        .width(barThick)
                                                        .clip(RoundedCornerShape(barPad))
                                                        .background(backCol)
                                                )
                                                else -> Box(
                                                    Modifier
                                                        .align(Alignment.CenterEnd)
                                                        .padding(vertical = barPad)
                                                        .fillMaxHeight()
                                                        .width(barThick)
                                                        .clip(RoundedCornerShape(barPad))
                                                        .background(backCol)
                                                )
                                            }
                                            if (!cell.label.isNullOrBlank()) {
                                                Text(
                                                    text = cell.label,
                                                    fontSize = (9.2f * scale).sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = numCol,
                                                    textAlign = TextAlign.Center,
                                                    lineHeight = (10f * scale).sp,
                                                    modifier = Modifier.align(Alignment.Center)
                                                )
                                            }
                                        }
                                    } else {
                                        val (iconRes, tint) = when (cell.type) {
                                            "driver" -> CoolIcons.User to Color(0xFFE2E8F0)
                                            "wheelchair" -> CoolIcons.Wheelchair to Color(0xFF38BDF8)
                                            "stroller" -> CoolIcons.Baby to Color(0xFFF472B6)
                                            "bike" -> CoolIcons.Bike to Color(0xFF34D399)
                                            "wc" -> CoolIcons.Toilet to Color(0xFFC084FC)
                                            "luggage" -> CoolIcons.Briefcase to Color(0xFFFB923C)
                                            else -> CoolIcons.CircleInfo to Color(0xFF94A3B8)
                                        }
                                        val bg = if (isSel) Color(0xFF0099FF) else Color(0x09FFFFFF)
                                        val bdr = if (isSel) Color(0xFF7DD3FC) else tint.copy(alpha = 0.55f)
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .offset(x = (cx * scale).dp, y = (cy * scale).dp)
                                                .size((BUS_CELL * scale).dp)
                                                .clip(RoundedCornerShape((5f * scale).dp))
                                                .background(bg)
                                                .border(1.dp, bdr, RoundedCornerShape((5f * scale).dp))
                                                .clickable { selectedCell = cell }
                                        ) {
                                            Icon(
                                                painter = painterResource(iconRes),
                                                contentDescription = null,
                                                tint = if (isSel) Color.White else tint,
                                                modifier = Modifier.size((14f * scale).dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Selected cell inspector (matching Web .comp-seat-inspector)
            Surface(
                color = WebColors.Surface2,
                border = BorderStroke(1.dp, if (selectedCell != null) WebColors.AccentBorder else WebColors.Border),
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val sel = selectedCell
                if (sel != null) {
                    val typeLabel = when (sel.type) {
                        "seat" -> tr("Sedadlo", "Seat")
                        "priority_seat" -> tr("Vyhrazené sedadlo", "Priority seat")
                        "fold_seat" -> tr("Sklopné sedadlo", "Folding seat")
                        "wheelchair" -> tr("Místo pro vozík", "Wheelchair space")
                        "stroller" -> tr("Místo pro kočárek", "Stroller space")
                        "bike" -> tr("Místo pro kolo", "Bike space")
                        "wc" -> "WC"
                        "luggage" -> tr("Zavazadla", "Luggage")
                        "driver" -> tr("Řidič", "Driver")
                        else -> sel.type
                    }
                    val rot = ((sel.rotation % 360) + 360) % 360
                    val dirLabel = when (rot) {
                        0 -> tr("Po směru ↑", "Forward ↑")
                        180 -> tr("Proti směru ↓", "Backward ↓")
                        90 -> tr("Bokem →", "Sideways →")
                        270 -> tr("Bokem ←", "Sideways ←")
                        else -> ""
                    }
                    val showDir = sel.type in seatTypes
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (!sel.label.isNullOrBlank()) {
                            Surface(color = WebColors.Accent, shape = RoundedCornerShape(5.dp)) {
                                Text(
                                    text = tr("Místo ${sel.label}", "Seat ${sel.label}"),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = typeLabel + if (showDir && dirLabel.isNotBlank()) " • $dirLabel" else "",
                            fontSize = 11.5.sp,
                            color = WebColors.TextPrimary,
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
                            text = tr("Klepni na sedadlo pro detail", "Tap any seat for details"),
                            fontSize = 11.5.sp,
                            color = WebColors.TextTertiary
                        )
                    }
                }
            }
        }
    }
}
