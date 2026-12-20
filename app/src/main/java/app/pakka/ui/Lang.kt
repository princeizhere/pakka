package app.pakka.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The language Pakka shows and speaks. One at a time: a screen is never half Hindi, half English. */
enum class Lang { HI, EN }

object AppLang {
    /** Hindi until the person picks English; their choice is kept on the phone. */
    var current by mutableStateOf(Lang.HI)
        private set

    val english: Boolean get() = current == Lang.EN

    fun load(context: Context) {
        current = if (prefs(context).getString(KEY, null) == "en") Lang.EN else Lang.HI
    }

    fun set(context: Context, lang: Lang) {
        current = lang
        prefs(context).edit().putString(KEY, if (lang == Lang.EN) "en" else "hi").apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("pakka_settings", Context.MODE_PRIVATE)
    private const val KEY = "language"
}

/** The [hi] or [en] text, whichever language is chosen. Read inside a composable, the screen follows a switch. */
fun t(hi: String, en: String): String = if (AppLang.english) en else hi

/** "चेक" or "Cheque". */
val app.pakka.core.cheque.DocKind.label: String get() = t(hi, en)

/** "तारीख" or "Date". */
val app.pakka.core.cheque.Field.label: String get() = t(hi, en)
