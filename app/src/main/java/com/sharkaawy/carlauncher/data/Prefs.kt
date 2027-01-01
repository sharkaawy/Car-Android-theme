package com.sharkaawy.carlauncher.data

import android.content.Context
import org.json.JSONObject

/** BLUETOOTH is classic serial (SPP); BLE is Bluetooth Low Energy (GATT). */
enum class ObdMode { BLUETOOTH, BLE, WIFI }

/** The values of the language setting: "" follows the unit. */
object Language {
    const val SYSTEM = ""
    const val ARABIC = "ar"
    const val ENGLISH = "en"
}


data class ObdConfig(
    val mode: ObdMode,
    val btAddress: String?,
    val host: String,
    val port: Int,
)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("car_launcher", Context.MODE_PRIVATE)

    var obdMode: ObdMode
        get() = runCatching { ObdMode.valueOf(sp.getString("obd_mode", "")!!) }.getOrDefault(ObdMode.BLUETOOTH)
        set(v) = sp.edit().putString("obd_mode", v.name).apply()

    var btAddress: String?
        get() = sp.getString("bt_address", null)
        set(v) = sp.edit().putString("bt_address", v).apply()

    // Default address/port used by most Wi-Fi ELM327 adapters.
    var wifiHost: String
        get() = sp.getString("wifi_host", "192.168.0.10")!!
        set(v) = sp.edit().putString("wifi_host", v).apply()

    var wifiPort: Int
        get() = sp.getInt("wifi_port", 35000)
        set(v) = sp.edit().putInt("wifi_port", v).apply()

    var autoConnect: Boolean
        get() = sp.getBoolean("auto_connect", true)
        set(v) = sp.edit().putBoolean("auto_connect", v).apply()

    var accentIndex: Int
        get() = sp.getInt("accent", 0)
        set(v) = sp.edit().putInt("accent", v).apply()

    fun obdConfig() = ObdConfig(obdMode, btAddress, wifiHost, wifiPort)

    fun presets(key: String, size: Int): List<Float> {
        val saved = sp.getString(key, null)?.split(",")?.mapNotNull { it.toFloatOrNull() } ?: emptyList()
        return List(size) { saved.getOrElse(it) { 0f } }
    }

    fun savePresets(key: String, values: List<Float>) =
        sp.edit().putString(key, values.joinToString(",")).apply()

    var lastFmFrequency: Float
        get() = sp.getFloat("fm_freq", 98.0f)
        set(v) = sp.edit().putFloat("fm_freq", v).apply()

    var lastAmFrequency: Float
        get() = sp.getFloat("am_freq", 900f)
        set(v) = sp.edit().putFloat("am_freq", v).apply()

    var coolantWarn: Int
        get() = sp.getInt("coolant_warn", 98)
        set(v) = sp.edit().putInt("coolant_warn", v).apply()

    var coolantDanger: Int
        get() = sp.getInt("coolant_danger", 105)
        set(v) = sp.edit().putInt("coolant_danger", v).apply()

    var oilWarn: Int
        get() = sp.getInt("oil_warn", 130)
        set(v) = sp.edit().putInt("oil_warn", v).apply()

    var oilDanger: Int
        get() = sp.getInt("oil_danger", 145)
        set(v) = sp.edit().putInt("oil_danger", v).apply()

    /** Show alerts over other apps (still needs the "display over other apps" permission). */
    var lastMusicFolder: String?
        get() = sp.getString("music_folder", null)
        set(v) = sp.edit().putString("music_folder", v).apply()

    /** Where the Files tab opens whenever the app starts; empty means "the storage list". */
    var defaultMusicFolder: String?
        get() = sp.getString("music_default_folder", null)
        set(v) = sp.edit().putString("music_default_folder", v).apply()

    var youtubeKey: String?
        get() = sp.getString("youtube_key", null)
        set(v) = sp.edit().putString("youtube_key", v?.trim()?.ifEmpty { null }).apply()

    /** Recent YouTube searches, newest first, one per line. */
    var youtubeHistory: List<String>
        get() = sp.getString("youtube_history", "")!!.split("\n").filter { it.isNotBlank() }
        set(v) = sp.edit().putString("youtube_history", v.joinToString("\n")).apply()

    /** Hide video while the car is moving. Off by default. */
    var blockVideoWhileMoving: Boolean
        get() = sp.getBoolean("block_video_moving", false)
        set(v) = sp.edit().putBoolean("block_video_moving", v).apply()

    /** Engine size in tenths of a litre (24 = 2.4 L); used to estimate fuel use on cars without an air-flow sensor. */
    var engineTenths: Int
        get() = sp.getInt("engine_tenths", 24)
        set(v) = sp.edit().putInt("engine_tenths", v.coerceIn(8, 80)).apply()

    /** Minutes between speeding beeps while over the limit; 0 = no sound (the banner still shows). */
    var speedSoundMinutes: Int
        get() = sp.getInt("speed_sound_min", 5)
        set(v) = sp.edit().putInt("speed_sound_min", v.coerceIn(0, 60)).apply()

    /** Overheating alarm at full volume whatever the unit's volume is set to. */
    var loudTempAlarm: Boolean
        get() = sp.getBoolean("loud_temp_alarm", true)
        set(v) = sp.edit().putBoolean("loud_temp_alarm", v).apply()

    var welcomeMode: WelcomeMode
        get() = runCatching { WelcomeMode.valueOf(sp.getString("welcome_mode", "")!!) }.getOrDefault(WelcomeMode.CHIME)
        set(v) = sp.edit().putString("welcome_mode", v.name).apply()

    var welcomeVolume: Int
        get() = sp.getInt("welcome_volume", 80)
        set(v) = sp.edit().putInt("welcome_volume", v.coerceIn(10, 100)).apply()

    var lastWelcomeMs: Long
        get() = sp.getLong("welcome_last", 0L)
        set(v) = sp.edit().putLong("welcome_last", v).apply()

    /** Start the launcher by itself when the unit boots. */
    var autoStart: Boolean
        get() = sp.getBoolean("auto_start", true)
        set(v) = sp.edit().putBoolean("auto_start", v).apply()

    /** Extra space kept free at the top / bottom of the screen, in dp, for keys or bars the unit draws over the app. */
    var marginTopDp: Int
        get() = sp.getInt("margin_top_dp", 0)
        set(v) = sp.edit().putInt("margin_top_dp", v).apply()

    var marginBottomDp: Int
        get() = sp.getInt("margin_bottom_dp", 0)
        set(v) = sp.edit().putInt("margin_bottom_dp", v).apply()

    /** Draw under the unit's status-bar space instead of leaving it empty. */
    var useFullScreen: Boolean
        get() = sp.getBoolean("use_full_screen", true)
        set(v) = sp.edit().putBoolean("use_full_screen", v).apply()

    /** Fewer effects and slower updates, for units that struggle to keep up. */
    var liteMode: Boolean
        get() = sp.getBoolean("lite_mode", false)
        set(v) = sp.edit().putBoolean("lite_mode", v).apply()

    /** Packages the user wants kept closed (newline-separated, see [AppRules.decode]). */
    var keepClosed: String
        get() = sp.getString("keep_closed", "") ?: ""
        set(v) = sp.edit().putString("keep_closed", v).apply()

    /** "" = the unit's language, "ar" or "en". Written at once: the app restarts right after a change. */
    var language: String
        get() = sp.getString("language", Language.SYSTEM) ?: Language.SYSTEM
        set(v) { sp.edit().putString("language", v).commit() }

    /** The Cairo font (true) or the unit's own font. */
    var useCairo: Boolean
        get() = sp.getBoolean("use_cairo", true)
        set(v) = sp.edit().putBoolean("use_cairo", v).apply()

    /** All text size, in percent of normal. */
    /** Whole-interface size: 0 = fit the screen automatically, otherwise a percentage (see [UiScale]). */
    var uiScalePct: Int
        get() = sp.getInt("ui_scale_pct", 0)
        set(v) = sp.edit().putInt("ui_scale_pct", v).apply()

    /** Keep the phone-link server running while the launcher runs, not only while its settings panel is open (on unless switched off). */
    var receiverAlways: Boolean
        get() = sp.getBoolean("receiver_always", true)
        set(v) = sp.edit().putBoolean("receiver_always", v).apply()

    /** When the trial of the theme started (0 = not yet), and a random id for units that report no usable Android id. */
    var trialStartMs: Long
        get() = sp.getLong("theme_trial_start", 0L)
        set(v) = sp.edit().putLong("theme_trial_start", v).apply()

    /** What the unit's id was made from (see [HardwareId]); kept so the id never changes once chosen. */
    var deviceSeed: String
        get() = sp.getString("device_seed", "") ?: ""
        set(v) = sp.edit().putString("device_seed", v).apply()

    /** What the last online licence check left behind (see [com.sharkaawy.carlauncher.shared.OnlineState]), as JSON. */
    var onlineState: String
        get() = sp.getString("online_state", "") ?: ""
        set(v) = sp.edit().putString("online_state", v).apply()

    var fallbackDeviceId: String
        get() = sp.getString("fallback_device_id", "") ?: ""
        set(v) = sp.edit().putString("fallback_device_id", v).apply()

    var fontScalePct: Int
        get() = sp.getInt("font_scale_pct", 100)
        set(v) = sp.edit().putInt("font_scale_pct", v).apply()

    /** Size of the side-bar icons, in dp. */
    var railIconDp: Int
        get() = sp.getInt("rail_icon_dp", 44)
        set(v) = sp.edit().putInt("rail_icon_dp", v).apply()

    /** What the car is called on the dashboard, under its picture (make and model, year…). */
    var carName: String
        get() = sp.getString("car_name", "") ?: ""
        set(v) = sp.edit().putString("car_name", v).apply()

    /** How big the car picture is inside the speedometer, in % of the normal size (60–150). */
    var carImagePct: Int
        get() = sp.getInt("car_image_pct", 100)
        set(v) = sp.edit().putInt("car_image_pct", v).apply()

    /** Forward gears of the gearbox (6 by default). */
    /** The make chosen in Settings ("hyundai", "kia", "toyota", "other"); empty: from the car's VIN. */
    var carMake: String
        get() = sp.getString("car_make", "").orEmpty()
        set(v) = sp.edit().putString("car_make", v).apply()
    /** The model year chosen in Settings; 0: from the car's VIN. */
    var carYear: Int
        get() = sp.getInt("car_year", 0)
        set(v) = sp.edit().putInt("car_year", v).apply()
    /** The make and year found from the VIN (the VIN itself is not kept). */
    var autoMake: String
        get() = sp.getString("auto_make", "").orEmpty()
        set(v) = sp.edit().putString("auto_make", v).apply()
    var autoYear: Int
        get() = sp.getInt("auto_year", 0)
        set(v) = sp.edit().putInt("auto_year", v).apply()
    /** Car profiles newer than the built-in ones, from the server's signed reply. */
    var carProfiles: String
        get() = sp.getString("car_profiles", "").orEmpty()
        set(v) = sp.edit().putString("car_profiles", v).apply()

    var gearCount: Int
        get() = sp.getInt("gear_count", 6)
        set(v) = sp.edit().putInt("gear_count", v).apply()

    /** What the gear finder learnt from the driving (see shared GearEstimator). */
    var gearBins: String
        get() = sp.getString("gear_bins", "").orEmpty()
        set(v) = sp.edit().putString("gear_bins", v).apply()

    var carPlate: String
        get() = sp.getString("car_plate", "") ?: ""
        set(v) = sp.edit().putString("car_plate", v).apply()

    /** Which edge the side bar sits on: 0 left, 1 right, 2 the reading side of the language (right in Arabic). */
    var railSide: Int
        get() = sp.getInt("rail_side", 0)
        set(v) = sp.edit().putInt("rail_side", v).apply()

    /** Start the last played music again by itself when the app opens (off: it is only made ready, paused). */
    var resumeMusic: Boolean
        get() = sp.getBoolean("resume_music", false)
        set(v) = sp.edit().putBoolean("resume_music", v).apply()

    /** Packages that "Clean memory" (also the automatic one) must never close, e.g. a dash-cam recorder. */
    var neverClose: String
        get() = sp.getString("never_close", "") ?: ""
        set(v) = sp.edit().putString("never_close", v).apply()

    /** Close background apps by itself when free memory falls under [autoCleanMb]. */
    var autoCleanMemory: Boolean
        get() = sp.getBoolean("auto_clean_memory", false)
        set(v) = sp.edit().putBoolean("auto_clean_memory", v).apply()

    var autoCleanMb: Int
        get() = sp.getInt("auto_clean_mb", 200)
        set(v) = sp.edit().putInt("auto_clean_mb", v).apply()

    var overlayAlerts: Boolean
        get() = sp.getBoolean("overlay_alerts", true)
        set(v) = sp.edit().putBoolean("overlay_alerts", v).apply()

    var alertSound: Boolean
        get() = sp.getBoolean("alert_sound", true)
        set(v) = sp.edit().putBoolean("alert_sound", v).apply()

    /** Fuel tank size, used to turn fuel-level drops into an estimated L/100km. */
    var tankLiters: Int
        get() = sp.getInt("tank_liters", 64)
        set(v) = sp.edit().putInt("tank_liters", v).apply()
    /** Litres kept as a reserve for the range ("until the reserve"). */
    var fuelReserveL: Int
        get() = sp.getInt("fuel_reserve_l", 5)
        set(v) = sp.edit().putInt("fuel_reserve_l", v).apply()
    /** The last calmed fuel level (-1 = none), to see a refuel made while the screen was off. */
    var lastFuelPct: Float
        get() = sp.getFloat("last_fuel_pct", -1f)
        set(v) = sp.edit().putFloat("last_fuel_pct", v).apply()
    /** Watching whether the car's fuel reading ever moves (see FuelSensorWatch), and the odometer when it was last kept. */
    var fuelWatch: String?
        get() = sp.getString("fuel_watch", null)
        set(v) = sp.edit().putString("fuel_watch", v).apply()
    var fuelWatchOdo: Double
        get() = sp.getFloat("fuel_watch_odo", 0f).toDouble()
        set(v) = sp.edit().putFloat("fuel_watch_odo", v.toFloat()).apply()
    /** The fuel set by hand ("ms|litres"), see FuelAnchor. */
    var fuelAnchor: String?
        get() = sp.getString("fuel_anchor", null)
        set(v) = sp.edit().putString("fuel_anchor", v).apply()
    /** Where the fuel level comes from: 0 automatic, 1 the car, 2 the fill-ups. */
    var fuelSource: Int
        get() = sp.getInt("fuel_source", 0)
        set(v) = sp.edit().putInt("fuel_source", v).apply()
    /** Refuels seen on the fuel gauge (JSON), used to learn the real tank size. */
    var refuels: String?
        get() = sp.getString("refuels", null)
        set(v) = sp.edit().putString("refuels", v).apply()

    /** Price of a litre of fuel, typed once in the settings and used for every fill-up (0 = not set). */
    var fuelPrice: Float
        get() = sp.getFloat("fuel_price", 0f)
        set(v) = sp.edit().putFloat("fuel_price", v).apply()

    /** The design of the speed and RPM gauges: 0 arc, 1 segments, 2 needle dial, 3 bar. */
    var gaugeStyle: Int
        get() = sp.getInt("gauge_style", 1)
        set(v) = sp.edit().putInt("gauge_style", v).apply()

    /** The renewal notice told on this screen ("end:stage", see RenewNotice). */
    var renewTold: String?
        get() = sp.getString("renew_told", null)
        set(v) = sp.edit().putString("renew_told", v).apply()

    /** Night dimming: 0 off, 1 with sunset and sunrise, 2 fixed times (see NightMode); the window in minutes after midnight; the dim level in percent. */
    var nightMode: Int
        get() = sp.getInt("night_mode", 0)
        set(v) = sp.edit().putInt("night_mode", v).apply()
    var nightFrom: Int
        get() = sp.getInt("night_from", 19 * 60)
        set(v) = sp.edit().putInt("night_from", v).apply()
    var nightTo: Int
        get() = sp.getInt("night_to", 6 * 60)
        set(v) = sp.edit().putInt("night_to", v).apply()
    var nightDim: Int
        get() = sp.getInt("night_dim", 35)
        set(v) = sp.edit().putInt("night_dim", v).apply()

    /** The whole-screen look (background colours): 0 = plum to blue, 1 = neon night, 2 = graphite, 3 = midnight blue. */
    var look: Int
        get() = sp.getInt("look", 0)
        set(v) = sp.edit().putInt("look", v).apply()

    /** The six dashboard tiles, as comma-separated ids (see DashTiles). */
    var dashTiles: String
        get() = sp.getString("dash_tiles", "") ?: ""
        set(v) = sp.edit().putString("dash_tiles", v).apply()

    var batteryWarn: Int
        get() = sp.getInt("battery_warn", 118)
        set(v) = sp.edit().putInt("battery_warn", v).apply()

    var batteryDanger: Int
        get() = sp.getInt("battery_danger", 110)
        set(v) = sp.edit().putInt("battery_danger", v).apply()

    var fuelWarn: Int
        get() = sp.getInt("fuel_warn", 15)
        set(v) = sp.edit().putInt("fuel_warn", v).apply()

    var fuelDanger: Int
        get() = sp.getInt("fuel_danger", 8)
        set(v) = sp.edit().putInt("fuel_danger", v).apply()

    /** Stored as a string: SharedPreferences has no Double and Float loses precision past ~100,000 km. */
    var odometerKm: Double
        get() = sp.getString("odometer_km", null)?.toDoubleOrNull() ?: 0.0
        set(v) = sp.edit().putString("odometer_km", v.toString()).apply()

    /** The odometer reading the car had when the app started counting (fixed). Null until set: then the saved reading is taken as the start. */
    var odometerStartKm: Double?
        get() = sp.getString("odometer_start_km", null)?.toDoubleOrNull()
        set(v) = sp.edit().putString("odometer_start_km", v?.toString()).apply()

    /** The distance the app has counted since [odometerStartKm]. */
    var odometerDrivenKm: Double
        get() = sp.getString("odometer_driven_km", null)?.toDoubleOrNull() ?: 0.0
        set(v) = sp.edit().putString("odometer_driven_km", v.toString()).apply()

    var speedLimit: Int
        get() = sp.getInt("speed_limit", 0)
        set(v) = sp.edit().putInt("speed_limit", v).apply()

    /** The second, stronger speed warning in km/h; 0 = 30 above the limit. */
    var speedDanger: Int
        get() = sp.getInt("speed_danger", 0)
        set(v) = sp.edit().putInt("speed_danger", v).apply()

    /** Which sound alerts make (index into the tones in CarAlerts.kt). */
    var alertTone: Int
        get() = sp.getInt("alert_tone", 0)
        set(v) = sp.edit().putInt("alert_tone", v.coerceIn(0, 3)).apply()

    /** The sound of one kind of alert; -1 = the general one. */
    fun alertToneOf(g: AlertGroup): Int = sp.getInt("alert_tone_" + g.name, -1)
    fun setAlertToneOf(g: AlertGroup, v: Int) = sp.edit().putInt("alert_tone_" + g.name, v.coerceIn(-1, ALERT_TONE_COUNT - 1)).apply()

    /** The app the Radio button opens (package/activity); empty = the unit's own radio app, found automatically. */
    var radioAppKey: String
        get() = sp.getString("radio_app", "") ?: ""
        set(v) = sp.edit().putString("radio_app", v).apply()

    /** Draw the street map (OpenStreetMap tiles, kept for offline) under the live map. */
    var mapTiles: Boolean
        get() = sp.getBoolean("map_tiles", true)
        set(v) = sp.edit().putBoolean("map_tiles", v).apply()

    /** The trip being recorded, so an app restart carries it on (0 = none). */
    var tripLiveId: Long
        get() = sp.getLong("trip_live_id", 0L)
        set(v) = sp.edit().putLong("trip_live_id", v).apply()

    /** Trips that older versions split at short stops have been joined (done once). */
    var tripsRouteFixed: Boolean
        get() = sp.getBoolean("trips_route_fixed_v1", false)
        set(v) = sp.edit().putBoolean("trips_route_fixed_v1", v).apply()

    var tripsJoined: Boolean
        get() = sp.getBoolean("trips_joined_v1", false)
        set(v) = sp.edit().putBoolean("trips_joined_v1", v).apply()

    /** The navigation app: 0 automatic (OsmAnd when installed), 1 OsmAnd, 2 Google Maps. See [NavChoice]. */
    var navApp: Int
        get() = sp.getInt("nav_app", NavChoice.AUTO)
        set(v) = sp.edit().putInt("nav_app", v.coerceIn(0, 2)).apply()

    /** The user said the Oman map is downloaded in OsmAnd (the launcher cannot see inside that app). */
    var navMapDone: Boolean
        get() = sp.getBoolean("nav_map_done_osmand", false)
        set(v) = sp.edit().putBoolean("nav_map_done_osmand", v).apply()
    /** The full OsmAnd~ is being installed next to the Google Play one: once it is there, its maps still have to be downloaded. */
    var navUpgrade: Boolean
        get() = sp.getBoolean("nav_upgrade_full", false)
        set(v) = sp.edit().putBoolean("nav_upgrade_full", v).apply()

    /** The last searches typed on the Maps page, newest first, one per line. */
    var navRecent: String
        get() = sp.getString("nav_recent", "") ?: ""
        set(v) = sp.edit().putString("nav_recent", v).apply()

    /** The small home button floating over the navigation app. */
    var navBubble: Boolean
        get() = sp.getBoolean("nav_bubble", true)
        set(v) = sp.edit().putBoolean("nav_bubble", v).apply()

    /** Where the floating button was dragged to (pixels from the top-left); -1 = the default corner. */
    var navBubbleX: Int
        get() = sp.getInt("nav_bubble_x", -1)
        set(v) = sp.edit().putInt("nav_bubble_x", v).apply()
    var navBubbleY: Int
        get() = sp.getInt("nav_bubble_y", -1)
        set(v) = sp.edit().putInt("nav_bubble_y", v).apply()

    /** Minutes of driving before a break is suggested; 0 = off. */
    var restMinutes: Int
        get() = sp.getInt("travel_rest_min", 120)
        set(v) = sp.edit().putInt("travel_rest_min", v).apply()
    var heatTrend: Boolean
        get() = sp.getBoolean("travel_heat_trend", true)
        set(v) = sp.edit().putBoolean("travel_heat_trend", v).apply()
    var prayerOn: Boolean
        get() = sp.getBoolean("travel_prayer_on", true)
        set(v) = sp.edit().putBoolean("travel_prayer_on", v).apply()
    /** Minutes before the prayer that the card shows. */
    var prayerLead: Int
        get() = sp.getInt("travel_prayer_lead", 15)
        set(v) = sp.edit().putInt("travel_prayer_lead", v).apply()
    /** A [PrayerMethod] ordinal, or -1 for the car's country. */
    var prayerMethod: Int
        get() = sp.getInt("travel_prayer_method", -1)
        set(v) = sp.edit().putInt("travel_prayer_method", v).apply()
    /** The last place known, for the prayer times while there is no GPS fix yet ("lat,lon"). */
    var lastPlace: String?
        get() = sp.getString("travel_last_place", null)
        set(v) = sp.edit().putString("travel_last_place", v).apply()
    /** The Gulf country the car was last settled in ("OM"…), for the border card and the local time; null before the first fix. */
    var borderCountry: String?
        get() = sp.getString("travel_border_cc", null)
        set(v) = sp.edit().putString("travel_border_cc", v).apply()
    /** Show a card when the car crosses into another Gulf country. */
    var borderCard: Boolean
        get() = sp.getBoolean("travel_border_card", true)
        set(v) = sp.edit().putBoolean("travel_border_card", v).apply()

    /** Say on a long drive where to fill up (the last station before a long empty stretch). */
    var fuelPlan: Boolean
        get() = sp.getBoolean("travel_fuel_plan", true)
        set(v) = sp.edit().putBoolean("travel_fuel_plan", v).apply()

    /** Seconds the alert card stays before it hides itself; 0 = until OK is pressed. */
    var alertCardSec: Int
        get() = sp.getInt("alert_card_sec", 0)
        set(v) = sp.edit().putInt("alert_card_sec", v.coerceIn(0, 120)).apply()

    /** Seconds between repeats of a danger alert while it lasts. */
    var dangerRepeatSec: Int
        get() = sp.getInt("danger_repeat_sec", 4)
        set(v) = sp.edit().putInt("danger_repeat_sec", v.coerceIn(2, 60)).apply()

    /** How many times a warning beeps (it sounds once more every two seconds). */
    var warnRepeats: Int
        get() = sp.getInt("warn_repeats", 1)
        set(v) = sp.edit().putInt("warn_repeats", v.coerceIn(1, 5)).apply()

    var autoParking: Boolean
        get() = sp.getBoolean("auto_parking", true)
        set(v) = sp.edit().putBoolean("auto_parking", v).apply()

    /** Alerts from the engine computer's findings (check-engine lamp, fuel trim). */
    var smartAlerts: Boolean
        get() = sp.getBoolean("smart_alerts", true)
        set(v) = sp.edit().putBoolean("smart_alerts", v).apply()

    /** Every setting, typed, for a backup. The moment of the last welcome is left out: it means nothing on another day. */
    fun snapshot(): JSONObject {
        val out = JSONObject()
        for ((key, v) in sp.all) {
            if (key == "last_welcome_ms") continue
            val entry = when (v) {
                is Boolean -> JSONObject().put("t", "b").put("v", v)
                is Int -> JSONObject().put("t", "i").put("v", v)
                is Long -> JSONObject().put("t", "l").put("v", v)
                is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                is String -> JSONObject().put("t", "s").put("v", v)
                else -> continue
            }
            out.put(key, entry)
        }
        return out
    }

    /** Replaces every setting with those of a [snapshot]. Written at once (not queued) because the app restarts right after. */
    fun restore(values: JSONObject): Boolean {
        val edit = sp.edit().clear()
        for (key in values.keys()) {
            val e = values.optJSONObject(key) ?: continue
            when (e.optString("t")) {
                "b" -> edit.putBoolean(key, e.getBoolean("v"))
                "i" -> edit.putInt(key, e.getInt("v"))
                "l" -> edit.putLong(key, e.getLong("v"))
                "f" -> edit.putFloat(key, e.getDouble("v").toFloat())
                "s" -> edit.putString(key, e.getString("v"))
            }
        }
        return edit.commit()
    }

    /** Warn about the battery also with the engine off (off by default). */
    var batteryEngineOffAlert: Boolean
        get() = sp.getBoolean("battery_engine_off", false)
        set(v) = sp.edit().putBoolean("battery_engine_off", v).apply()

    fun thresholds() = Thresholds(
        coolantWarn, coolantDanger, oilWarn, oilDanger, batteryWarn, batteryDanger, fuelWarn, fuelDanger, speedLimit, speedDanger, smartAlerts,
        batteryEngineOff = batteryEngineOffAlert,
    )
}
