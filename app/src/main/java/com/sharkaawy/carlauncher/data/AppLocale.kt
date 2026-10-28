package com.sharkaawy.carlauncher.data

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** The language the user picked in Settings: "" follows the unit's own language. */
object AppLocale {
    const val SYSTEM = ""
    const val ARABIC = "ar"
    const val ENGLISH = "en"

    fun localeFor(code: String): Locale? = when (code) {
        ARABIC -> Locale(ARABIC)
        ENGLISH -> Locale.ENGLISH
        else -> null
    }

    /** [base] with the chosen language (and its text direction) applied, and the same set as the default for dates and numbers. */
    fun wrap(base: Context, code: String): Context {
        val locale = localeFor(code) ?: return base
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
