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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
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
    fun live() = paparazzi.snapshot("unit-live-$lang") {
        Frame {
            val ar = lang == "ar"
            val raw = listOf(0x0C to intArrayOf(0x10, 0xD0), 0x0D to intArrayOf(62), 0x05 to intArrayOf(128), 0x42 to intArrayOf(0x37, 0xDC), 0x04 to intArrayOf(48),
                0x43 to intArrayOf(0, 46), 0x0E to intArrayOf(154), 0x11 to intArrayOf(38), 0x0F to intArrayOf(73), 0x1F to intArrayOf(0x03, 0x84),
                0x10 to intArrayOf(0x01, 0xC2), 0x0B to intArrayOf(35), 0x06 to intArrayOf(130), 0x07 to intArrayOf(125), 0x44 to intArrayOf(0x80, 0),
                0x45 to intArrayOf(12), 0x49 to intArrayOf(40), 0x4A to intArrayOf(20), 0x4C to intArrayOf(18), 0x3C to intArrayOf(0x1E, 0x2A),
                0x46 to intArrayOf(63), 0x33 to intArrayOf(96), 0x31 to intArrayOf(0x0D, 0x8B), 0x21 to intArrayOf(0, 0))
            val readings = raw.mapNotNull { (pid, b) -> com.sharkaawy.carlauncher.obd.PidTable.byPid(pid)?.let { com.sharkaawy.carlauncher.obd.PidReading(it, b) } }
            val st = com.sharkaawy.carlauncher.CarCore.LiveState(on = true, readings = readings, oilC = 86f, roundMs = 600,
                gearbox = com.sharkaawy.carlauncher.shared.GearboxLive(74f, 4, true, 1990f, 1985f, 1420f))
            val r = androidx.compose.ui.platform.LocalContext.current.resources
            Box(Modifier.fillMaxSize().padding(start = if (ar) 24.dp else 130.dp, end = if (ar) 130.dp else 24.dp, top = 24.dp)) {
                com.sharkaawy.carlauncher.ui.pages.LiveBoard(st, r.getString(R.string.live_hint, 32, "0.6"), ar,
                    listOf(R.string.scan_tab_engine, R.string.scan_tab_fuel, R.string.scan_tab_emissions, R.string.live_car).map { r.getString(it) },
                    r.getString(R.string.gearbox_title),
                    listOf(R.string.tile_gearbox, R.string.gearbox_gear_now, R.string.live_gb_lock, R.string.live_gb_engine, R.string.live_gb_turbine, R.string.live_gb_output, R.string.live_gb_slip).map { r.getString(it) },
                    r.getString(R.string.gearbox_locked), r.getString(R.string.live_gb_open),
                    listOf(com.sharkaawy.carlauncher.obd.ReadingGroup.ENGINE, com.sharkaawy.carlauncher.obd.ReadingGroup.FUEL_AIR, com.sharkaawy.carlauncher.obd.ReadingGroup.EMISSIONS, com.sharkaawy.carlauncher.obd.ReadingGroup.VEHICLE))
            }
        }
    }

    @Test
    fun gearbox() = paparazzi.snapshot("unit-gearbox-$lang") {
        Frame {
            val ar = lang == "ar"
            val d0 = 1798300000000L
            val logs = listOf(
                com.sharkaawy.carlauncher.CarCore.SavedLog("recording-1.csv", true, d0, 184_000, 842),
                com.sharkaawy.carlauncher.CarCore.SavedLog("gearbox-1.txt", false, d0 - 86_400_000L * 2 - 3_600_000L * 5, 6_300, 0),
                com.sharkaawy.carlauncher.CarCore.SavedLog("recording-0.csv", true, d0 - 86_400_000L * 3, 97_000, 431),
            )
            Column(Modifier.fillMaxSize().padding(start = if (ar) 24.dp else 130.dp, end = if (ar) 130.dp else 24.dp, top = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                com.sharkaawy.carlauncher.ui.pages.GearboxStatus(4, 74f, true, 6) {}
                com.sharkaawy.carlauncher.ui.pages.GearboxTools(false, 0, true, false, 0, "", {}, {})
                com.sharkaawy.carlauncher.ui.pages.SavedLogsTable(logs, {}, {}, {})
            }
        }
    }

    @Test
    fun gauges() = paparazzi.snapshot("unit-gauges-$lang") {
        Frame {
            Glass(Modifier.padding(start = 110.dp, top = 40.dp).width(620.dp).height(440.dp), RoundedCornerShape(24.dp)) {
                androidx.compose.foundation.layout.Row(Modifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(0.9f), contentAlignment = Alignment.Center) {
                        com.sharkaawy.carlauncher.ui.components.ArcGauge(1400f, 8000f, "1.4", androidx.compose.ui.platform.LocalContext.current.getString(R.string.unit_rpm),
                            MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth().aspectRatio(1f), style = com.sharkaawy.carlauncher.ui.components.GaugeStyle.Segments, badge = "D5")
                    }
                    Box(Modifier.weight(1.15f), contentAlignment = Alignment.Center) {
                        com.sharkaawy.carlauncher.ui.components.ArcGauge(56f, 240f, "56", "km/h", MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth().aspectRatio(1f),
                            style = com.sharkaawy.carlauncher.ui.components.GaugeStyle.Segments)
                    }
                }
            }
            androidx.compose.foundation.layout.Row(Modifier.align(Alignment.BottomStart).padding(start = 110.dp, end = 16.dp, bottom = 16.dp).fillMaxWidth().height(136.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val t = Modifier.weight(1f).fillMaxSize()
                com.sharkaawy.carlauncher.ui.components.StatTile("Fuel · range", "310", "km", t, sub = "from fill-ups")
                com.sharkaawy.carlauncher.ui.components.StatTile("Coolant", "86", "°C", t)
                com.sharkaawy.carlauncher.ui.components.StatTile("Fuel use now", "12.0", "L/100", t)
                com.sharkaawy.carlauncher.ui.components.StatTile("Trip average", "13.9", "L/100", t, sub = "≈310 km left")
                com.sharkaawy.carlauncher.ui.components.StatTile("Gearbox oil", "66", "°C", t, sub = "D5 · locked")
                com.sharkaawy.carlauncher.ui.components.StatTile("Intake air", "30", "°C", t)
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
