package com.sharkaawy.carlauncher.phone

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sharkaawy.carlauncher.shared.OwnerStats
import org.junit.Rule
import org.junit.Test

/** The new phone parts, drawn from plain values. */
abstract class PhoneShots(private val lang: String, private val height: Int = 2340) {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(
            screenHeight = height,
            locale = lang,
            layoutDirection = if (lang == "ar") com.android.resources.LayoutDirection.RTL else com.android.resources.LayoutDirection.LTR,
        ),
        theme = "android:Theme.Material.NoActionBar",
        showSystemUi = false,
    )

    @Composable
    protected fun Frame(content: @Composable () -> Unit) {
        // as the app does: the words in the language, the numbers always 0-9
        val base = androidx.compose.ui.platform.LocalContext.current
        val cfg = android.content.res.Configuration(base.resources.configuration).apply {
            setLocale(com.sharkaawy.carlauncher.shared.LatinDigits.of(java.util.Locale(lang), 34))
        }
        java.util.Locale.setDefault(cfg.locale)
        @Suppress("DEPRECATION") base.resources.updateConfiguration(cfg, base.resources.displayMetrics)
        CompositionLocalProvider(
            LocalLayoutDirection provides if (lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr,
            androidx.compose.ui.platform.LocalConfiguration provides cfg,
        ) {
            PhoneTheme {
                Column(
                    Modifier.fillMaxSize().background(Brush.linearGradient(*PhoneBands)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) { content() }
            }
        }
    }

    @Test
    fun tripPlanHi() {
        if (height == 2340) return
        paparazzi.snapshot("phone-trip-plan-hi-$lang") {
            Frame {
                SectionTitle(stringResource(R.string.tp_title))
                TripPlanContent("450", {}, true, {}, 100, {}, 9.1, 380, 64, 0.229, "OMR", 1_800_000_000_000L)
            }
        }
    }

    @Test
    fun tripPlan() = if (height != 2340) Unit else paparazzi.snapshot("phone-trip-plan-$lang") {
        Frame {
            SectionTitle(stringResource(R.string.tp_title))
            TripPlanContent("450", {}, true, {}, 100, {}, 9.1, 380, 64, 0.229, "OMR", 1_800_000_000_000L)
            SectionTitle(stringResource(R.string.tp_title))
            TripPlanContent("", {}, false, {}, 120, {}, 9.1, 380, 64, 0.229, "OMR", 1_800_000_000_000L)
        }
    }

    @Test
    fun ownerStats() = if (height != 2340) Unit else paparazzi.snapshot("phone-owner-stats-$lang") {
        Frame {
            OwnerStatsCard(OwnerStats(12, 3, 1, 9, 2, mapOf("OMR" to 54.0), mapOf("OMR" to 39.0), 2)) {}
        }
    }

    @Test
    fun carNotes() = if (height != 2340) Unit else paparazzi.snapshot("phone-car-notes-$lang") {
        Frame {
            SettingsSection(stringResource(R.string.carnotes_title)) { CarNotesContent(true, true, {}, {}) }
        }
    }
}

/** A short screen, so the picture keeps its full sharpness (pictures are written at most 1000 pixels on the long side). */
abstract class PhoneHiShots(lang: String) : PhoneShots(lang, 1150)

class PhoneHiShotsAr : PhoneHiShots("ar")
class PhoneHiShotsEn : PhoneHiShots("en")

class PhoneShotsAr : PhoneShots("ar")
class PhoneShotsEn : PhoneShots("en")
