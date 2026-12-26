package eu.openblue.transit.ui.main

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp

object ActiveCountryState {
    var code by mutableStateOf("cz")
}

private val COUNTRY_POLYGONS: Map<String, Array<FloatArray>> = mapOf(
    "cz" to arrayOf(
        floatArrayOf(50.17f, 12.09f), floatArrayOf(50.32f, 12.24f), floatArrayOf(50.45f, 12.95f),
        floatArrayOf(50.72f, 13.68f), floatArrayOf(50.87f, 14.23f), floatArrayOf(51.05f, 14.32f),
        floatArrayOf(50.83f, 14.82f), floatArrayOf(50.89f, 15.05f), floatArrayOf(50.76f, 15.54f),
        floatArrayOf(50.65f, 16.17f), floatArrayOf(50.35f, 16.40f), floatArrayOf(50.25f, 16.95f),
        floatArrayOf(50.38f, 17.25f), floatArrayOf(50.26f, 17.75f), floatArrayOf(49.94f, 18.32f),
        floatArrayOf(49.75f, 18.62f), floatArrayOf(49.55f, 18.85f), floatArrayOf(49.28f, 18.22f),
        floatArrayOf(48.95f, 17.90f), floatArrayOf(48.72f, 17.12f), floatArrayOf(48.62f, 16.94f),
        floatArrayOf(48.78f, 16.52f), floatArrayOf(48.80f, 15.65f), floatArrayOf(48.55f, 14.33f),
        floatArrayOf(48.83f, 13.84f), floatArrayOf(49.13f, 13.15f), floatArrayOf(49.45f, 12.65f),
        floatArrayOf(49.82f, 12.40f)
    ),
    "nl" to arrayOf(
        floatArrayOf(51.40f, 3.36f), floatArrayOf(51.98f, 4.08f), floatArrayOf(52.96f, 4.74f),
        floatArrayOf(53.47f, 6.15f), floatArrayOf(53.24f, 7.21f), floatArrayOf(52.64f, 7.06f),
        floatArrayOf(52.23f, 7.07f), floatArrayOf(51.84f, 6.16f), floatArrayOf(51.45f, 6.22f),
        floatArrayOf(51.14f, 6.16f), floatArrayOf(50.76f, 6.02f), floatArrayOf(50.75f, 5.67f),
        floatArrayOf(51.16f, 5.80f), floatArrayOf(51.28f, 5.48f), floatArrayOf(51.48f, 4.96f),
        floatArrayOf(51.45f, 4.28f), floatArrayOf(51.23f, 3.88f)
    ),
    "sk" to arrayOf(
        floatArrayOf(48.62f, 16.94f), floatArrayOf(48.72f, 17.12f), floatArrayOf(48.95f, 17.90f),
        floatArrayOf(49.28f, 18.22f), floatArrayOf(49.55f, 18.85f), floatArrayOf(49.61f, 19.47f),
        floatArrayOf(49.40f, 20.42f), floatArrayOf(49.38f, 21.52f), floatArrayOf(49.09f, 22.56f),
        floatArrayOf(48.41f, 22.16f), floatArrayOf(48.36f, 22.12f), floatArrayOf(48.34f, 21.82f),
        floatArrayOf(48.39f, 21.66f), floatArrayOf(48.44f, 21.56f), floatArrayOf(48.40f, 21.40f),
        floatArrayOf(48.525f, 21.27f), floatArrayOf(48.52f, 21.08f), floatArrayOf(48.54f, 20.78f),
        floatArrayOf(48.46f, 20.47f), floatArrayOf(48.29f, 20.35f), floatArrayOf(48.20f, 20.10f),
        floatArrayOf(48.15f, 19.95f), floatArrayOf(48.15f, 19.85f), floatArrayOf(48.14f, 19.68f),
        floatArrayOf(48.06f, 19.32f), floatArrayOf(48.05f, 18.95f), floatArrayOf(47.82f, 18.85f),
        floatArrayOf(47.78f, 18.73f), floatArrayOf(47.72f, 18.35f), floatArrayOf(47.73f, 18.13f),
        floatArrayOf(47.74f, 17.85f), floatArrayOf(47.76f, 17.75f), floatArrayOf(47.82f, 17.52f),
        floatArrayOf(48.01f, 17.16f), floatArrayOf(48.20f, 16.95f)
    ),
    "at" to arrayOf(
        floatArrayOf(47.55f, 9.53f), floatArrayOf(47.42f, 10.22f), floatArrayOf(47.57f, 11.65f),
        floatArrayOf(47.70f, 12.90f), floatArrayOf(48.55f, 13.84f), floatArrayOf(48.55f, 14.33f),
        floatArrayOf(48.80f, 15.65f), floatArrayOf(48.78f, 16.52f), floatArrayOf(48.62f, 16.94f),
        floatArrayOf(48.20f, 16.95f), floatArrayOf(48.01f, 17.16f), floatArrayOf(47.70f, 17.10f),
        floatArrayOf(47.00f, 16.48f), floatArrayOf(46.87f, 16.11f), floatArrayOf(46.65f, 15.30f),
        floatArrayOf(46.42f, 14.65f), floatArrayOf(46.52f, 13.71f), floatArrayOf(46.70f, 12.38f),
        floatArrayOf(47.00f, 11.50f), floatArrayOf(46.85f, 10.47f)
    ),
    "be" to arrayOf(
        floatArrayOf(51.10f, 2.54f), floatArrayOf(51.36f, 3.36f), floatArrayOf(51.23f, 3.88f),
        floatArrayOf(51.45f, 4.28f), floatArrayOf(51.48f, 4.96f), floatArrayOf(51.28f, 5.48f),
        floatArrayOf(51.16f, 5.80f), floatArrayOf(50.75f, 5.67f), floatArrayOf(50.76f, 6.02f),
        floatArrayOf(50.33f, 6.40f), floatArrayOf(50.13f, 6.14f), floatArrayOf(49.55f, 5.82f),
        floatArrayOf(49.50f, 5.47f), floatArrayOf(49.98f, 4.82f), floatArrayOf(50.33f, 4.15f),
        floatArrayOf(50.75f, 3.20f)
    ),
    "lu" to arrayOf(
        floatArrayOf(50.13f, 6.14f), floatArrayOf(50.18f, 6.02f), floatArrayOf(49.82f, 5.74f),
        floatArrayOf(49.55f, 5.82f), floatArrayOf(49.45f, 6.02f), floatArrayOf(49.47f, 6.37f),
        floatArrayOf(49.82f, 6.53f)
    ),
    "hu" to arrayOf(
        floatArrayOf(48.01f, 17.16f), floatArrayOf(47.82f, 17.52f), floatArrayOf(47.76f, 17.75f),
        floatArrayOf(47.74f, 17.85f), floatArrayOf(47.73f, 18.13f), floatArrayOf(47.72f, 18.35f),
        floatArrayOf(47.78f, 18.73f), floatArrayOf(47.82f, 18.85f), floatArrayOf(48.05f, 18.95f),
        floatArrayOf(48.06f, 19.32f), floatArrayOf(48.14f, 19.68f), floatArrayOf(48.15f, 19.85f),
        floatArrayOf(48.15f, 19.95f), floatArrayOf(48.20f, 20.10f), floatArrayOf(48.29f, 20.35f),
        floatArrayOf(48.46f, 20.47f), floatArrayOf(48.54f, 20.78f), floatArrayOf(48.52f, 21.08f),
        floatArrayOf(48.525f, 21.27f), floatArrayOf(48.40f, 21.40f), floatArrayOf(48.44f, 21.56f),
        floatArrayOf(48.39f, 21.66f), floatArrayOf(48.34f, 21.82f), floatArrayOf(48.36f, 22.12f),
        floatArrayOf(48.41f, 22.16f), floatArrayOf(48.00f, 22.90f), floatArrayOf(47.00f, 21.65f),
        floatArrayOf(46.17f, 20.26f), floatArrayOf(45.74f, 18.45f), floatArrayOf(46.25f, 17.05f),
        floatArrayOf(46.87f, 16.11f), floatArrayOf(47.70f, 17.10f)
    ),
    "ch" to arrayOf(
        floatArrayOf(47.55f, 9.53f), floatArrayOf(46.85f, 10.47f), floatArrayOf(46.24f, 10.12f),
        floatArrayOf(45.82f, 9.02f), floatArrayOf(46.00f, 7.80f), floatArrayOf(45.88f, 7.00f),
        floatArrayOf(46.15f, 5.96f), floatArrayOf(47.05f, 6.75f), floatArrayOf(47.58f, 7.59f),
        floatArrayOf(47.78f, 8.58f)
    ),
    "de" to arrayOf(
        floatArrayOf(54.92f, 8.42f), floatArrayOf(54.82f, 9.95f), floatArrayOf(54.00f, 14.28f),
        floatArrayOf(52.60f, 14.62f), floatArrayOf(51.27f, 15.04f), floatArrayOf(51.05f, 14.32f),
        floatArrayOf(50.87f, 14.23f), floatArrayOf(50.72f, 13.68f), floatArrayOf(50.45f, 12.95f),
        floatArrayOf(50.32f, 12.24f), floatArrayOf(50.17f, 12.09f), floatArrayOf(49.82f, 12.40f),
        floatArrayOf(49.45f, 12.65f), floatArrayOf(49.13f, 13.15f), floatArrayOf(48.83f, 13.84f),
        floatArrayOf(48.55f, 13.84f), floatArrayOf(47.70f, 12.90f), floatArrayOf(47.57f, 11.65f),
        floatArrayOf(47.42f, 10.22f), floatArrayOf(47.55f, 9.53f), floatArrayOf(47.78f, 8.58f),
        floatArrayOf(47.58f, 7.59f), floatArrayOf(48.97f, 8.23f), floatArrayOf(49.20f, 6.68f),
        floatArrayOf(49.47f, 6.37f), floatArrayOf(49.82f, 6.53f), floatArrayOf(50.13f, 6.14f),
        floatArrayOf(50.33f, 6.40f), floatArrayOf(50.76f, 6.02f), floatArrayOf(51.14f, 6.16f),
        floatArrayOf(51.45f, 6.22f), floatArrayOf(51.84f, 6.16f), floatArrayOf(52.23f, 7.07f),
        floatArrayOf(52.64f, 7.06f), floatArrayOf(53.24f, 7.21f), floatArrayOf(53.75f, 7.20f),
        floatArrayOf(53.95f, 8.70f)
    ),
    "pl" to arrayOf(
        floatArrayOf(54.84f, 18.30f), floatArrayOf(54.45f, 19.65f), floatArrayOf(54.36f, 22.79f),
        floatArrayOf(53.15f, 23.95f), floatArrayOf(52.10f, 23.62f), floatArrayOf(50.40f, 24.15f),
        floatArrayOf(49.00f, 22.85f), floatArrayOf(49.09f, 22.56f), floatArrayOf(49.38f, 21.52f),
        floatArrayOf(49.40f, 20.42f), floatArrayOf(49.61f, 19.47f), floatArrayOf(49.55f, 18.85f),
        floatArrayOf(49.75f, 18.62f), floatArrayOf(49.94f, 18.32f), floatArrayOf(50.26f, 17.75f),
        floatArrayOf(50.38f, 17.25f), floatArrayOf(50.25f, 16.95f), floatArrayOf(50.35f, 16.40f),
        floatArrayOf(50.65f, 16.17f), floatArrayOf(50.76f, 15.54f), floatArrayOf(50.89f, 15.05f),
        floatArrayOf(51.27f, 15.04f), floatArrayOf(52.60f, 14.62f), floatArrayOf(54.00f, 14.28f),
        floatArrayOf(54.45f, 16.20f)
    ),
    "fr" to arrayOf(
        floatArrayOf(51.09f, 2.54f), floatArrayOf(50.75f, 3.20f), floatArrayOf(50.33f, 4.15f),
        floatArrayOf(49.98f, 4.82f), floatArrayOf(49.50f, 5.47f), floatArrayOf(49.45f, 6.02f),
        floatArrayOf(49.47f, 6.37f), floatArrayOf(49.20f, 6.68f), floatArrayOf(48.97f, 8.23f),
        floatArrayOf(47.58f, 7.59f), floatArrayOf(47.05f, 6.75f), floatArrayOf(46.15f, 5.96f),
        floatArrayOf(45.88f, 7.00f), floatArrayOf(44.10f, 7.55f), floatArrayOf(43.30f, 5.40f),
        floatArrayOf(42.40f, 3.15f), floatArrayOf(43.35f, -1.80f), floatArrayOf(48.50f, -4.80f),
        floatArrayOf(50.90f, 1.55f)
    ),
    "dk" to arrayOf(
        floatArrayOf(57.75f, 10.60f), floatArrayOf(55.60f, 12.65f), floatArrayOf(54.56f, 11.95f),
        floatArrayOf(54.82f, 9.95f), floatArrayOf(54.92f, 8.42f), floatArrayOf(57.05f, 8.25f)
    ),
    "gb" to arrayOf(
        floatArrayOf(58.65f, -5.00f), floatArrayOf(58.65f, -2.00f), floatArrayOf(55.80f, -1.80f),
        floatArrayOf(52.90f, 1.75f), floatArrayOf(51.10f, 1.45f), floatArrayOf(50.05f, -5.70f),
        floatArrayOf(54.80f, -5.50f)
    ),
    "it" to arrayOf(
        floatArrayOf(46.70f, 12.38f), floatArrayOf(46.52f, 13.71f), floatArrayOf(45.65f, 13.90f),
        floatArrayOf(44.00f, 12.60f), floatArrayOf(40.00f, 18.50f), floatArrayOf(37.90f, 15.65f),
        floatArrayOf(40.50f, 14.00f), floatArrayOf(44.40f, 8.90f), floatArrayOf(44.10f, 7.55f),
        floatArrayOf(45.88f, 7.00f), floatArrayOf(46.00f, 7.80f), floatArrayOf(45.82f, 9.02f),
        floatArrayOf(46.24f, 10.12f), floatArrayOf(46.85f, 10.47f), floatArrayOf(47.00f, 11.50f)
    ),
    "si" to arrayOf(
        floatArrayOf(46.87f, 16.11f), floatArrayOf(46.48f, 16.60f), floatArrayOf(45.55f, 15.30f),
        floatArrayOf(45.45f, 13.60f), floatArrayOf(46.52f, 13.71f), floatArrayOf(46.42f, 14.65f),
        floatArrayOf(46.65f, 15.30f)
    ),
    "hr" to arrayOf(
        floatArrayOf(46.48f, 16.60f), floatArrayOf(45.74f, 18.45f), floatArrayOf(45.20f, 19.40f),
        floatArrayOf(44.80f, 15.80f), floatArrayOf(42.40f, 18.50f), floatArrayOf(44.80f, 13.80f),
        floatArrayOf(45.45f, 13.60f), floatArrayOf(45.55f, 15.30f)
    ),
    "ee" to arrayOf(
        floatArrayOf(59.68f, 24.75f), floatArrayOf(59.45f, 28.20f), floatArrayOf(57.52f, 27.35f),
        floatArrayOf(57.88f, 24.36f), floatArrayOf(58.40f, 21.80f), floatArrayOf(59.10f, 22.00f)
    ),
    "ie" to arrayOf(
        floatArrayOf(55.38f, -7.35f), floatArrayOf(54.05f, -6.15f), floatArrayOf(52.20f, -6.30f),
        floatArrayOf(51.45f, -9.80f), floatArrayOf(53.50f, -10.25f), floatArrayOf(55.15f, -8.50f)
    )
)

private fun pointInPoly(lat: Double, lon: Double, poly: Array<FloatArray>): Boolean {
    var inside = false
    var j = poly.lastIndex
    for (i in poly.indices) {
        val yi = poly[i][0].toDouble()
        val xi = poly[i][1].toDouble()
        val yj = poly[j][0].toDouble()
        val xj = poly[j][1].toDouble()
        val intersect = ((yi > lat) != (yj > lat)) && (lon < (xj - xi) * (lat - yi) / (yj - yi) + xi)
        if (intersect) inside = !inside
        j = i
    }
    return inside
}

fun detectForeignCountry(lat: Double, lon: Double, selectedCountry: String): String? {
    if (lat == 0.0 || lon == 0.0) return null
    val active = selectedCountry.lowercase()
    val primary = COUNTRY_POLYGONS[active]
    if (primary != null && pointInPoly(lat, lon, primary)) return null
    for ((code, poly) in COUNTRY_POLYGONS) {
        if (code == active) continue
        if (pointInPoly(lat, lon, poly)) return code
    }
    return null
}

@Composable
fun ForeignStopFlag(
    lat: Double,
    lon: Double,
    selectedCountry: String,
    modifier: Modifier = Modifier
) {
    val code = detectForeignCountry(lat, lon, selectedCountry) ?: return
    val shape = RoundedCornerShape(2.dp)
    val flagWidth = if (code == "ch") 12.dp else 18.dp
    Canvas(
        modifier = modifier
            .size(width = flagWidth, height = 12.dp)
            .clip(shape)
            .border(0.5.dp, Color(0x2BFFFFFF), shape)
    ) {
        val w = size.width
        val h = size.height
        val h3 = h / 3f
        val w3 = w / 3f
        val obRed = Color(0xFFFF002B)
        val obBlue = Color(0xFF0044FF)
        val obSky = Color(0xFF008CFF)
        val obYellow = Color(0xFFFFD000)
        val obGreen = Color(0xFF00FF66)
        val obBlack = Color(0xFF101012)
        when (code) {
            "cz" -> {
                drawRect(Color.White, size = Size(w, h / 2f))
                drawRect(obRed, topLeft = Offset(0f, h / 2f), size = Size(w, h / 2f))
                val tri = Path().apply { moveTo(0f, 0f); lineTo(w / 2f, h / 2f); lineTo(0f, h); close() }
                drawPath(tri, obBlue)
            }
            "nl" -> {
                drawRect(obRed, size = Size(w, h3))
                drawRect(Color.White, topLeft = Offset(0f, h3), size = Size(w, h3))
                drawRect(obBlue, topLeft = Offset(0f, h3 * 2f), size = Size(w, h3))
            }
            "de" -> {
                drawRect(obBlack, size = Size(w, h3))
                drawRect(obRed, topLeft = Offset(0f, h3), size = Size(w, h3))
                drawRect(obYellow, topLeft = Offset(0f, h3 * 2f), size = Size(w, h3))
            }
            "at" -> {
                drawRect(obRed, size = Size(w, h3))
                drawRect(Color.White, topLeft = Offset(0f, h3), size = Size(w, h3))
                drawRect(obRed, topLeft = Offset(0f, h3 * 2f), size = Size(w, h3))
            }
            "pl" -> {
                drawRect(Color.White, size = Size(w, h / 2f))
                drawRect(obRed, topLeft = Offset(0f, h / 2f), size = Size(w, h / 2f))
            }
            "sk" -> {
                drawRect(Color.White, size = Size(w, h3))
                drawRect(obBlue, topLeft = Offset(0f, h3), size = Size(w, h3))
                drawRect(obRed, topLeft = Offset(0f, h3 * 2f), size = Size(w, h3))
                drawRect(obRed, topLeft = Offset(w * 0.21f, h * 0.26f), size = Size(w * 0.22f, h * 0.44f))
            }
            "hu" -> {
                drawRect(obRed, size = Size(w, h3))
                drawRect(Color.White, topLeft = Offset(0f, h3), size = Size(w, h3))
                drawRect(obGreen, topLeft = Offset(0f, h3 * 2f), size = Size(w, h3))
            }
            "be" -> {
                drawRect(obBlack, size = Size(w3, h))
                drawRect(obYellow, topLeft = Offset(w3, 0f), size = Size(w3, h))
                drawRect(obRed, topLeft = Offset(w3 * 2f, 0f), size = Size(w3, h))
            }
            "lu" -> {
                drawRect(obRed, size = Size(w, h3))
                drawRect(Color.White, topLeft = Offset(0f, h3), size = Size(w, h3))
                drawRect(obSky, topLeft = Offset(0f, h3 * 2f), size = Size(w, h3))
            }
            "fr" -> {
                drawRect(obBlue, size = Size(w3, h))
                drawRect(Color.White, topLeft = Offset(w3, 0f), size = Size(w3, h))
                drawRect(obRed, topLeft = Offset(w3 * 2f, 0f), size = Size(w3, h))
            }
            "ch" -> {
                drawRect(obRed, size = Size(w, h))
                drawRect(Color.White, topLeft = Offset(w * 0.406f, h * 0.188f), size = Size(w * 0.188f, h * 0.625f))
                drawRect(Color.White, topLeft = Offset(w * 0.188f, h * 0.406f), size = Size(w * 0.625f, h * 0.188f))
            }
            "gb" -> {
                drawRect(obBlue, size = Size(w, h))
                drawLine(Color.White, Offset(0f, 0f), Offset(w, h), strokeWidth = h * 0.22f)
                drawLine(Color.White, Offset(w, 0f), Offset(0f, h), strokeWidth = h * 0.22f)
                drawLine(obRed, Offset(0f, 0f), Offset(w, h), strokeWidth = h * 0.10f)
                drawLine(obRed, Offset(w, 0f), Offset(0f, h), strokeWidth = h * 0.10f)
                drawRect(Color.White, topLeft = Offset(w * 0.40f, 0f), size = Size(w * 0.20f, h))
                drawRect(Color.White, topLeft = Offset(0f, h * 0.35f), size = Size(w, h * 0.30f))
                drawRect(obRed, topLeft = Offset(w * 0.44f, 0f), size = Size(w * 0.12f, h))
                drawRect(obRed, topLeft = Offset(0f, h * 0.42f), size = Size(w, h * 0.16f))
            }
            "dk" -> {
                drawRect(obRed, size = Size(w, h))
                drawRect(Color.White, topLeft = Offset(w * 0.29f, 0f), size = Size(w * 0.13f, h))
                drawRect(Color.White, topLeft = Offset(0f, h * 0.41f), size = Size(w, h * 0.18f))
            }
            "it" -> {
                drawRect(obGreen, size = Size(w3, h))
                drawRect(Color.White, topLeft = Offset(w3, 0f), size = Size(w3, h))
                drawRect(obRed, topLeft = Offset(w3 * 2f, 0f), size = Size(w3, h))
            }
            "si" -> {
                drawRect(Color.White, size = Size(w, h3))
                drawRect(obBlue, topLeft = Offset(0f, h3), size = Size(w, h3))
                drawRect(obRed, topLeft = Offset(0f, h3 * 2f), size = Size(w, h3))
            }
            "hr" -> {
                drawRect(obRed, size = Size(w, h3))
                drawRect(Color.White, topLeft = Offset(0f, h3), size = Size(w, h3))
                drawRect(obBlue, topLeft = Offset(0f, h3 * 2f), size = Size(w, h3))
            }
            "ee" -> {
                drawRect(obBlue, size = Size(w, h3))
                drawRect(obBlack, topLeft = Offset(0f, h3), size = Size(w, h3))
                drawRect(Color.White, topLeft = Offset(0f, h3 * 2f), size = Size(w, h3))
            }
            "ie" -> {
                drawRect(obGreen, size = Size(w3, h))
                drawRect(Color.White, topLeft = Offset(w3, 0f), size = Size(w3, h))
                drawRect(Color(0xFFFF5514), topLeft = Offset(w3 * 2f, 0f), size = Size(w3, h))
            }
        }
    }
}
