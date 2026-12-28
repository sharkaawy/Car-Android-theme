package com.sharkaawy.carlauncher

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import com.sharkaawy.carlauncher.ui.Accents
import com.sharkaawy.carlauncher.ui.CarTheme
import com.sharkaawy.carlauncher.ui.RenewBanner
import com.sharkaawy.carlauncher.ui.appFontFamily
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.StepBackground
import com.sharkaawy.carlauncher.ui.pages.NightSettingsContent
import org.junit.Rule
import org.junit.Test

/** The new screen parts on the 1280x720 unit, drawn from plain values. */
abstract class UnitShots(private val lang: String) {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_7.copy(
            screenWidth = 1280, screenHeight = 720, xdpi = 160, ydpi = 160, density = Density.MEDIUM,
            orientation = ScreenOrientation.LANDSCAPE, locale = lang,
            layoutDirection = if (lang == "ar") com.android.resources.LayoutDirection.RTL else com.android.resources.LayoutDirection.LTR,
        ),
        theme = "android:Theme.Material.NoActionBar.Fullscreen",
        showSystemUi = false,
    )

    @Composable
    private fun Frame(content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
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
            CarTheme(Accents[0], appFontFamily()) {
                Box(Modifier.fillMaxSize()) {
                    StepBackground()
                    content()
                }
            }
        }
    }

    @Test
    fun night() = paparazzi.snapshot("unit-night-$lang") {
        Frame {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
                Glass(Modifier.width(760.dp), RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        NightSettingsContent(com.sharkaawy.carlauncher.CarCore.NightState(1, 19 * 60, 6 * 60, 35, true, 6 * 60 + 11, 17 * 60 + 43)) { _, _, _, _ -> }
                    }
                }
            }
        }
    }

    @Test
    fun nightFixed() = paparazzi.snapshot("unit-night-fixed-$lang") {
        Frame {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
                Glass(Modifier.width(760.dp), RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        NightSettingsContent(com.sharkaawy.carlauncher.CarCore.NightState(2, 19 * 60, 6 * 60, 40, false, null, null)) { _, _, _, _ -> }
                    }
                }
            }
        }
    }

    @Test
    fun renew30() = paparazzi.snapshot("unit-renew-30-$lang") {
        Frame { RenewBanner(28, {}, {}, Modifier.align(Alignment.TopCenter).padding(top = 12.dp)) }
    }

    @Test
    fun renew7() = paparazzi.snapshot("unit-renew-7-$lang") {
        Frame { RenewBanner(6, {}, {}, Modifier.align(Alignment.TopCenter).padding(top = 12.dp)) }
    }
}

class UnitShotsAr : UnitShots("ar")
class UnitShotsEn : UnitShots("en")
