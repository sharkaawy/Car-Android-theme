package com.sharkaawy.carlauncher.phone

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** The language picked in the app (or the phone's own), with numbers always written 0-9, also in Arabic. */
internal object PhoneLocale {
    /** The app shows Arabic (picked here, or the phone's own language). */
    fun isArabic(c: Context): Boolean = c.getSharedPreferences("ui", 0).getString("lang", "").orEmpty().ifEmpty {
        @Suppress("DEPRECATION") c.resources.configuration.locale.language
    } == "ar"

    fun wrap(base: Context): Context {
        val lang = base.getSharedPreferences("ui", 0).getString("lang", "").orEmpty()
        @Suppress("DEPRECATION") val shown = base.resources.configuration.locale
        val locale = com.sharkaawy.carlauncher.shared.LatinDigits.of(if (lang.isEmpty()) shown else Locale(lang), android.os.Build.VERSION.SDK_INT)
        if (lang.isEmpty() && locale == shown) return base
        Locale.setDefault(locale)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(locale)
        cfg.setLayoutDirection(locale)
        return base.createConfigurationContext(cfg)
    }
}
