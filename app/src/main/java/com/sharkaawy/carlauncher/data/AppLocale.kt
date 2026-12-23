package com.sharkaawy.carlauncher.data

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** The language the user picked in Settings: "" follows the unit's own language. */
object AppLocale {
    fun localeFor(code: String): Locale? = when (code) {
        Language.ARABIC -> Locale(Language.ARABIC)
        Language.ENGLISH -> Locale.ENGLISH
        else -> null
    }

    /** [base] with the chosen language (and its text direction) applied, and the same set as the default for dates and numbers (always written 0-9). */
    fun wrap(base: Context, code: String): Context {
        var ctx = base
        // numbers are always 0-9, also when the words are Arabic
        @Suppress("DEPRECATION") val shown = base.resources.configuration.locale
        val chosen = localeFor(code)
        val locale = com.sharkaawy.carlauncher.shared.LatinDigits.of(chosen ?: shown, android.os.Build.VERSION.SDK_INT)
        if (chosen != null || locale != shown) {
            Locale.setDefault(locale)
            val config = Configuration(base.resources.configuration)
            config.setLocale(locale)
            ctx = base.createConfigurationContext(config)
        }
        return withOwnWords(ctx, base)
    }

    /** [ctx] answering with the user's own words (Settings ← edit words) for the language it is showing. */
    @Suppress("DEPRECATION")
    private fun withOwnWords(ctx: Context, base: Context): Context {
        val language = ctx.resources.configuration.locale.language
        val named = OverridesDbStorage(base).load()[language].orEmpty()
        if (named.isEmpty()) return ctx
        val byId = named.mapNotNull { (name, text) ->
            ctx.resources.getIdentifier(name, "string", base.packageName).takeIf { it != 0 }?.let { it to text }
        }.toMap()
        return if (byId.isEmpty()) ctx else OverridingContext(ctx, OverridingResources(ctx.resources, byId))
    }
}
