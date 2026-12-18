package eu.openblue.transit.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class AppLanguage(val prefCode: String) {
    AUTO("auto"),
    CS("cs"),
    EN("en");

    companion object {
        fun fromPref(code: String?): AppLanguage =
            entries.firstOrNull { it.prefCode == code } ?: AUTO
    }
}

object AppLang {
    private val _language = MutableStateFlow(AppLanguage.AUTO)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    fun init(context: Context) {
        val pref = context.getSharedPreferences("opentransit_prefs", Context.MODE_PRIVATE)
            .getString("app_language", "auto")
        _language.value = AppLanguage.fromPref(pref)
    }

    fun set(context: Context, lang: AppLanguage) {
        context.getSharedPreferences("opentransit_prefs", Context.MODE_PRIVATE)
            .edit().putString("app_language", lang.prefCode).apply()
        _language.value = lang
    }

    fun isEnglish(lang: AppLanguage = _language.value): Boolean = when (lang) {
        AppLanguage.EN -> true
        AppLanguage.CS -> false
        AppLanguage.AUTO -> {
            val sys = Locale.getDefault().language.lowercase(Locale.ROOT)
            sys != "cs" && sys != "sk"
        }
    }
}

val LocalIsEnglish = compositionLocalOf { false }

@Composable
fun tr(cs: String, en: String): String = if (LocalIsEnglish.current) en else cs

fun trStatic(cs: String, en: String): String = if (AppLang.isEnglish()) en else cs

fun formatDurationLocalized(minutes: Int, isEnglish: Boolean = AppLang.isEnglish()): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (isEnglish) {
        when {
            h > 0 && m > 0 -> "${h}h ${m} min"
            h > 0 -> "${h}h"
            else -> "$m min"
        }
    } else {
        when {
            h > 0 && m > 0 -> "$h hod $m min"
            h > 0 -> "$h hod"
            else -> "$m min"
        }
    }
}

fun formatTransfersLocalized(transfers: Int, isEnglish: Boolean = AppLang.isEnglish()): String {
    return if (isEnglish) {
        when (transfers) {
            0 -> "Direct"
            1 -> "1 transfer"
            else -> "$transfers transfers"
        }
    } else {
        when (transfers) {
            0 -> "Přímý spoj"
            1 -> "1 přestup"
            2, 3, 4 -> "$transfers přestupy"
            else -> "$transfers přestupů"
        }
    }
}

