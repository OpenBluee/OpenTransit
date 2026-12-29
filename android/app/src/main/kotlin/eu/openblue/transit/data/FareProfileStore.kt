package eu.openblue.transit.data

import android.content.Context
import kotlin.math.roundToInt

/**
 * Persistent passenger fare & discount profile (ISIC/Student, Child, Senior, ČD In 25 / In 50, PID Lítačka).
 */
data class FareProfile(
    val category: String = "adult", // "adult", "student", "child", "senior"
    val hasIn25: Boolean = false,
    val hasIn50: Boolean = false,
    val hasLitacka: Boolean = false
) {
    val isHalfFare: Boolean get() = category == "student" || category == "child" || category == "senior"

    fun shortBadge(isEn: Boolean): String {
        val parts = mutableListOf<String>()
        when (category) {
            "student" -> parts.add(if (isEn) "Student / ISIC" else "Student / ISIC")
            "child" -> parts.add(if (isEn) "Child 6-15" else "Dítě 6–15")
            "senior" -> parts.add(if (isEn) "Senior 65+" else "Senior 65+")
            else -> parts.add(if (isEn) "Adult" else "Dospělý")
        }
        if (hasIn50) parts.add("In 50")
        else if (hasIn25) parts.add("In 25")
        if (hasLitacka) parts.add("Lítačka")
        return parts.joinToString(" | ")
    }

    /**
     * Computes personalized fare headline for a journey if any Czech tariff is present.
     */
    fun personalizedPriceLabel(journey: JourneyItem, isEn: Boolean): Pair<String, String>? {
        // 1. ČD tariff
        journey.cdTariff?.let { cd ->
            val (price, note) = when {
                isHalfFare -> cd.halfPriceCzk to (if (isEn) "50% state discount" else "50% státní sleva")
                hasIn50 -> (cd.flexiPriceCzk * 0.5).roundToInt().toDouble() to "ČD In 50"
                hasIn25 -> cd.in25PriceCzk to "ČD In 25"
                else -> cd.flexiPriceCzk to (if (isEn) "ČD standard" else "ČD obyčejné")
            }
            if (price > 0) return "${price.roundToInt()} Kč" to note
        }

        // 2. PID tariff (deducts Prague P+0+B zones when user owns Lítačka!)
        journey.pidTariff?.let { pid ->
            if (hasLitacka && pid.isPragueOnly) {
                return (if (isEn) "0 Kč" else "0 Kč") to (if (isEn) "Covered by Lítačka" else "Kryto Lítačkou (Praha)")
            }
            val outerZones = pid.zones.count { z -> z != "P" && z != "0" && z != "B" }
            if (hasLitacka && outerZones > 0 && pid.zones.any { it == "P" || it == "0" || it == "B" }) {
                // PID outer-zone supplement (exact PID tariff table: 1=20, 2=30, 3=40, 4=50, 5=60, 6=70, 7=80 Kč, half for student/child/senior)
                val base = (10 + outerZones * 10).coerceAtLeast(20)
                val finalP = if (isHalfFare) (base / 2) else base
                return "$finalP Kč" to (if (isEn) "Lítačka + $outerZones outer zones" else "Lítačka + $outerZones vnější pásma")
            }
            val baseFare = pid.fares.firstOrNull()
            if (baseFare != null && baseFare.appPriceCzk > 0) {
                val p = if (isHalfFare) (baseFare.appPriceCzk * 0.5).roundToInt() else baseFare.appPriceCzk.roundToInt()
                return "$p Kč" to (if (isHalfFare) (if (isEn) "PID 50% discount" else "PID 50% sleva") else "PID Lítačka app")
            }
        }

        // 3. MHD Trutnov
        journey.mhdTrutnovTariff?.let { tr ->
            val p = if (isHalfFare) tr.childCardPriceCzk else tr.cardPriceCzk
            return "${p.roundToInt()} Kč" to (if (isHalfFare) "MHD Trutnov (zlevněné)" else "MHD Trutnov (kartou)")
        }

        // 4. IREDO
        journey.iredoTariff?.let { ir ->
            val f = ir.fares.firstOrNull()
            if (f != null && f.cardPriceCzk > 0) {
                val p = if (isHalfFare) (f.cardPriceCzk * 0.5).roundToInt() else f.cardPriceCzk.roundToInt()
                return "$p Kč" to (if (isHalfFare) "IREDO 50% sleva" else "IREDO kartou")
            }
        }

        // 5. IDOL
        journey.idolTariff?.let { id ->
            if (id.cardPriceCzk > 0) {
                val p = if (isHalfFare) (id.cardPriceCzk * 0.5).roundToInt() else id.cardPriceCzk.roundToInt()
                return "$p Kč" to (if (isHalfFare) "IDOL 50% sleva" else "IDOL Opuscard")
            }
        }

        // 6. IDS JMK
        journey.idsJmkTariff?.let { jmk ->
            val f = jmk.fares.firstOrNull()
            if (f != null && f.priceCzk > 0) {
                val p = if (isHalfFare) (f.priceCzk * 0.5).roundToInt() else f.priceCzk.roundToInt()
                return "$p Kč" to (if (isHalfFare) "IDS JMK 50% sleva" else "IDS JMK")
            }
        }

        return null
    }
}

object FareProfileStore {
    private const val PREFS = "opentransit_fare_profile"

    fun load(context: Context): FareProfile {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return FareProfile(
            category = sp.getString("category", "adult") ?: "adult",
            hasIn25 = sp.getBoolean("hasIn25", false),
            hasIn50 = sp.getBoolean("hasIn50", false),
            hasLitacka = sp.getBoolean("hasLitacka", false)
        )
    }

    fun save(context: Context, profile: FareProfile) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("category", profile.category)
            .putBoolean("hasIn25", profile.hasIn25)
            .putBoolean("hasIn50", profile.hasIn50)
            .putBoolean("hasLitacka", profile.hasLitacka)
            .apply()
    }
}
