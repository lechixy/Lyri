package com.lechixy.lyri.util

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

/**
 * The app's language as the system keeps it, so the language chosen here and the one chosen in the system's app settings
 * are always the same one. The app's own settings only follow it, for the backup.
 */
object LanguageUtils {
    const val SYSTEM = "system"

    /** The system restarts the open screens in the new language. */
    fun updateAppLocale(context: Context, languageTag: String) {
        val tags = if (languageTag == SYSTEM) "" else languageTag
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tags)
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags))
        }
    }

    /** The chosen language, such as "tr", or [SYSTEM] when the app follows the device. */
    fun getCurrentAppLanguage(context: Context): String {
        val chosen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales.takeUnless { it.isEmpty }?.get(0)
        } else {
            AppCompatDelegate.getApplicationLocales()[0]
        }
        return chosen?.language ?: SYSTEM
    }
}
