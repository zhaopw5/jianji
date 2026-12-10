package com.zpw.jianji.core.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

enum class AppLanguage {
    SYSTEM,
    CHINESE,
    ENGLISH
}

object AppLanguageManager {
    private const val PREFS = "record-ui"
    private const val KEY = "app_language"

    fun current(context: Context): AppLanguage {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        return AppLanguage.entries.firstOrNull { it.name == saved } ?: AppLanguage.CHINESE
    }

    fun select(context: Context, language: AppLanguage) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, language.name).commit()
    }

    fun wrap(base: Context): Context {
        val language = current(base)
        if (language == AppLanguage.SYSTEM) return base
        val locale = when (language) {
            AppLanguage.CHINESE -> Locale.SIMPLIFIED_CHINESE
            AppLanguage.ENGLISH -> Locale.ENGLISH
            AppLanguage.SYSTEM -> Locale.getDefault()
        }
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocales(android.os.LocaleList(locale))
        configuration.setLayoutDirection(locale)
        return LocalizedContext(base, configuration)
    }

    private class LocalizedContext(base: Context, configuration: Configuration) : ContextWrapper(base) {
        private val localizedResources = Resources(base.assets, base.resources.displayMetrics, configuration)
        override fun getResources(): Resources = localizedResources
    }

    fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}

fun Context.localizedString(id: Int, vararg args: Any): String {
    val localized = AppLanguageManager.wrap(this)
    return if (args.isEmpty()) localized.getString(id) else localized.getString(id, *args)
}
