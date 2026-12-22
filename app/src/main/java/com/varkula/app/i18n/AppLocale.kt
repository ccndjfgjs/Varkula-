package com.varkula.app.i18n

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import com.varkula.app.R
import kotlinx.serialization.Serializable
import java.util.Locale

/** Выбор языка интерфейса. SYSTEM — следовать системному языку (ru/en/de, прочие → русский). */
@Serializable
enum class UiLanguage(val code: String, @StringRes val labelRes: Int) {
    SYSTEM("system", R.string.lang_system),
    RU("ru", R.string.lang_russian),
    EN("en", R.string.lang_english),
    DE("de", R.string.lang_german),
}

/** Код ресурсного каталога (ru/en/de) под этот выбор и системный язык. */
fun resolveTag(choice: UiLanguage, systemLanguage: String): String = when (choice) {
    UiLanguage.RU -> "ru"
    UiLanguage.EN -> "en"
    UiLanguage.DE -> "de"
    UiLanguage.SYSTEM -> if (systemLanguage in setOf("ru", "en", "de")) systemLanguage else "ru"
}

/**
 * Локализация интерфейса. Выбор хранится в SharedPreferences «varkula_ui» (ключ ui_language,
 * значения «system/ru/en/de») — его читают и attachBaseContext (синхронно, без сетевых вызовов),
 * и строки вне Activity (ViewModel, голос) через localizedContext.
 */
object AppLocale {
    private const val PREFS = "varkula_ui"
    private const val KEY = "ui_language"
    private const val DEFAULT = "system"

    fun systemLanguage(): String = Resources.getSystem().configuration.locales[0].language

    fun choice(context: Context): UiLanguage =
        UiLanguage.entries.firstOrNull { it.code == prefs(context).getString(KEY, DEFAULT) } ?: UiLanguage.SYSTEM

    fun setChoice(context: Context, language: UiLanguage) {
        prefs(context).edit().putString(KEY, language.code).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Оборачивает базовый контекст в локализованный по сохранённому выбору. Используется в attachBaseContext. */
    fun wrap(base: Context): Context {
        val tag = resolveTag(choice(base), systemLanguage())
        return if (tag == "ru") base else withTag(base, tag)
    }

    /** Локализованный контекст для строк вне Activity (ViewModel, голос). */
    fun localizedContext(context: Context): Context {
        val tag = resolveTag(choice(context), systemLanguage())
        return if (tag == "ru") context.applicationContext else withTag(context.applicationContext, tag)
    }

    private fun withTag(base: Context, tag: String): Context {
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale(tag))
        return base.createConfigurationContext(config)
    }

    /** Находит Activity среди обёрток контекста — нужен для recreate() после смены языка. */
    fun findActivity(context: Context): Activity? {
        var c: Context? = context
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }
}
