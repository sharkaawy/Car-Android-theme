package com.sharkaawy.carlauncher

import android.app.Application
import com.sharkaawy.carlauncher.data.AlertGroup
import com.sharkaawy.carlauncher.data.AlertLevel
import com.sharkaawy.carlauncher.data.AppEntry
import com.sharkaawy.carlauncher.data.AppsRepository
import com.sharkaawy.carlauncher.data.Navigation
import com.sharkaawy.carlauncher.data.NavChoice
import com.sharkaawy.carlauncher.data.PlacesRepository
import com.sharkaawy.carlauncher.data.formatCoordinates
import com.sharkaawy.carlauncher.data.collectDeviceInfo
import com.sharkaawy.carlauncher.data.radioApps
import com.sharkaawy.carlauncher.data.AlertSound
import com.sharkaawy.carlauncher.data.AlertSource
import com.sharkaawy.carlauncher.data.DueState
import com.sharkaawy.carlauncher.data.FuelRepository
import com.sharkaawy.carlauncher.data.FuelStats
import com.sharkaawy.carlauncher.data.FuelSummary
import com.sharkaawy.carlauncher.data.GpsSpeed
import com.sharkaawy.carlauncher.data.AppControl
import com.sharkaawy.carlauncher.data.AppRules
import com.sharkaawy.carlauncher.data.Backup
import com.sharkaawy.carlauncher.data.ManagedApp
import com.sharkaawy.carlauncher.data.MemoryState
import com.sharkaawy.carlauncher.shared.PngCheck
import com.sharkaawy.carlauncher.data.ReleaseInfo
import com.sharkaawy.carlauncher.data.SavedScan
import com.sharkaawy.carlauncher.data.TrackPoint
import com.sharkaawy.carlauncher.data.TrackStore
import com.sharkaawy.carlauncher.data.Updater
import com.sharkaawy.carlauncher.data.StringOverrides
import com.sharkaawy.carlauncher.data.TextRules
import com.sharkaawy.carlauncher.data.ScanStore
import com.sharkaawy.carlauncher.data.csvToTrips
import com.sharkaawy.carlauncher.data.tripsToCsv
import com.sharkaawy.carlauncher.data.monthlyReport
import com.sharkaawy.carlauncher.data.reportToText
import com.sharkaawy.carlauncher.data.Maintenance
import com.sharkaawy.carlauncher.data.MaintenanceItem
import com.sharkaawy.carlauncher.data.MaintenanceRepository
import com.sharkaawy.carlauncher.data.MaintenanceStatus
import com.sharkaawy.carlauncher.data.Odometer
import com.sharkaawy.carlauncher.data.GeoPoint
import com.sharkaawy.carlauncher.data.geoPoint
import com.sharkaawy.carlauncher.data.welcomeDue
import com.sharkaawy.carlauncher.data.speedBeepWaitMs
import com.sharkaawy.carlauncher.data.WelcomeSound
import com.sharkaawy.carlauncher.data.WelcomeMode
import com.sharkaawy.carlauncher.data.LoudAlarm
import com.sharkaawy.carlauncher.data.fuelFlowLph
import com.sharkaawy.carlauncher.data.LiveTrack
import com.sharkaawy.carlauncher.data.ObdMode
import com.sharkaawy.carlauncher.media.Storage
import com.sharkaawy.carlauncher.data.preferredRadioApp
import com.sharkaawy.carlauncher.data.TrackState
import com.sharkaawy.carlauncher.obd.BleScanner
import com.sharkaawy.carlauncher.obd.BtKind
import com.sharkaawy.carlauncher.obd.FoundDevice
import com.sharkaawy.carlauncher.obd.btKind
import com.sharkaawy.carlauncher.data.Prefs
import com.sharkaawy.carlauncher.data.UiScale
import com.sharkaawy.carlauncher.data.CarAlert
import com.sharkaawy.carlauncher.data.group
import com.sharkaawy.carlauncher.data.resolveTone
import com.sharkaawy.carlauncher.data.CarAlertMonitor
import com.sharkaawy.carlauncher.data.Thresholds
import com.sharkaawy.carlauncher.data.FileFuelStorage
import com.sharkaawy.carlauncher.data.FileMaintenanceStorage
import com.sharkaawy.carlauncher.data.FilePlacesStorage
import com.sharkaawy.carlauncher.data.FuelDbStorage
import com.sharkaawy.carlauncher.data.MaintenanceDbStorage
import com.sharkaawy.carlauncher.data.OverridesDbStorage
import com.sharkaawy.carlauncher.data.OverridesStorage
import com.sharkaawy.carlauncher.data.PlacesDbStorage
import com.sharkaawy.carlauncher.data.ScanDbStorage
import com.sharkaawy.carlauncher.data.ScanStorage
import com.sharkaawy.carlauncher.data.TripDbArchive
import com.sharkaawy.carlauncher.data.TripDbStore
import com.sharkaawy.carlauncher.data.TripRecorder
import com.sharkaawy.carlauncher.data.TripStore
import com.sharkaawy.carlauncher.media.LocalPlayer
import com.sharkaawy.carlauncher.media.MediaHub
import com.sharkaawy.carlauncher.media.MediaState
import com.sharkaawy.carlauncher.obd.looksLikeObdAdapter
import com.sharkaawy.carlauncher.obd.Elm327
import com.sharkaawy.carlauncher.obd.SCAN_STEP_CODES
import com.sharkaawy.carlauncher.obd.ScanState
import com.sharkaawy.carlauncher.obd.scanToText
import com.sharkaawy.carlauncher.obd.fullScan
import com.sharkaawy.carlauncher.obd.ObdRepository
import com.sharkaawy.carlauncher.obd.ObdStatus
import com.sharkaawy.carlauncher.radio.RadioController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Identifies this app to the tile server, as the OpenStreetMap tile policy requires. */
private const val LITE_PUBLISH_MS = 800L
/** How long after handing a place to the navigation app the floating home button may show (a long drive at most). */
private const val NAV_SESSION_MS = 4 * 60 * 60_000L
private const val CAR_IMAGE_MAX_BYTES = 8 * 1024 * 1024
private const val CAR_IMAGE_MAX_PX = 1000
const val CAR_PCT_MIN = 60
const val CAR_PCT_MAX = 150
const val FONT_SCALE_MIN = 80
const val FONT_SCALE_MAX = 130
const val RAIL_ICON_MIN = 32
const val RAIL_ICON_MAX = 64
private const val APP_USER_AGENT = "CarLauncher (personal Android head-unit launcher; https://github.com/sharkaawy/Car-Android-theme)"

/**
 * Everything the car side of the app does — OBD, alerts, trips, odometer, maintenance, radio, maps.
 * It lives as long as the process (created by [CarApplication]), not as long as the screen: the foreground
 * service keeps the process alive, so alerts and trip recording keep working while another app (e.g. Google
 * Maps) is on screen, and the UI is just a window onto this state.
 */
class CarCore(private val app: Application) {
    /** Main.immediate: same threading as the old scope, so none of the shared state needs locking. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val prefs = Prefs(app)
    private val obdRepo = ObdRepository(app, scope)
    private val gps = GpsSpeed(app)

    val obd = obdRepo.data
    val obdStatus = obdRepo.status
    /** Check-engine lamp and stored-code count, read in the background while connected (null = unknown). */
    val mil = obdRepo.mil
    /** The next turn from a navigation app's notification (null = no route running). */
    val navInfo = com.sharkaawy.carlauncher.media.NavHub.info
    private val localPlayer = LocalPlayer(app, scope)

    /** The track being played by us (files), or else by another app. Local wins unless an app is playing and we are not. */
    val media: StateFlow<MediaState> = combine(localPlayer.state, MediaHub.state) { local, other ->
        if (local.active && (local.playing || !other.playing)) local else other
    }.stateIn(scope, SharingStarted.Eagerly, MediaState())

    private fun localIsCurrent() = localPlayer.state.value.let { it.active && (it.playing || !MediaHub.state.value.playing) }
    fun mediaToggle() = if (localIsCurrent()) localPlayer.toggle() else MediaHub.togglePlay()
    fun mediaNext() { if (localIsCurrent()) localPlayer.next() else MediaHub.next() }
    fun mediaPrevious() { if (localIsCurrent()) localPlayer.previous() else MediaHub.previous() }
    private val _resumeMusic = MutableStateFlow(prefs.resumeMusic)
    /** Whether the last track starts playing by itself when the app opens. */
    val resumeMusic: StateFlow<Boolean> = _resumeMusic.asStateFlow()
    fun setResumeMusic(on: Boolean) { prefs.resumeMusic = on; _resumeMusic.value = on }
    init { localPlayer.restore(autoPlay = prefs.resumeMusic) }

    fun mediaToggleRepeat() = localPlayer.toggleRepeat()
    fun mediaLoopStep() = localPlayer.loopStep()
    fun mediaSeekTo(ms: Long) { if (localIsCurrent()) localPlayer.seekTo(ms) else MediaHub.seekTo(ms) }

    // ---- sound only from YouTube (no web page) ----
    sealed interface AudioSearch {
        data object Idle : AudioSearch
        data object Loading : AudioSearch
        data class Found(val items: List<com.sharkaawy.carlauncher.data.AudioItem>) : AudioSearch
        data class Failed(val problem: com.sharkaawy.carlauncher.data.YtProblem, val detail: String? = null) : AudioSearch
    }
    private val _audioSearch = MutableStateFlow<AudioSearch>(AudioSearch.Idle)
    val audioSearch: StateFlow<AudioSearch> = _audioSearch.asStateFlow()
    val youtubeAudioProblem = localPlayer.problem

    fun clearAudioSearch() { _audioSearch.value = AudioSearch.Idle }

    /** A typed search, or a pasted YouTube link (which plays at once). */
    fun searchYoutubeAudio(text: String) {
        val q = text.trim()
        if (q.isEmpty()) return
        com.sharkaawy.carlauncher.data.YouTubeAudio.videoIdOf(q)?.let { localPlayer.playYoutubeId(it); return }
        rememberSearch(q)
        _audioSearch.value = AudioSearch.Loading
        scope.launch {
            _audioSearch.value = when (val r = withContext(Dispatchers.IO) { com.sharkaawy.carlauncher.data.YouTubeAudio.search(q) }) {
                is com.sharkaawy.carlauncher.data.YtResult.Ok -> AudioSearch.Found(r.value)
                is com.sharkaawy.carlauncher.data.YtResult.Failed -> AudioSearch.Failed(r.problem, r.detail)
            }
        }
    }

    /** Plays [items] from [index] on: when one ends the next result starts. Songs already saved play from their file. */
    fun playYoutubeAudio(items: List<com.sharkaawy.carlauncher.data.AudioItem>, index: Int) =
        localPlayer.playYoutube(items, index, _ytSaved.value.mapNotNull { f -> com.sharkaawy.carlauncher.data.YtFiles.idOf(f)?.let { it to f.absolutePath } }.toMap())

    // ---- saving YouTube songs on the unit, to play without internet ----
    sealed interface SaveState {
        data class Progress(val percent: Int) : SaveState
        data class Failed(val problem: com.sharkaawy.carlauncher.data.YtProblem, val detail: String?) : SaveState
    }
    private val _ytSaving = MutableStateFlow<Map<String, SaveState>>(emptyMap())
    val ytSaving: StateFlow<Map<String, SaveState>> = _ytSaving.asStateFlow()
    private val _ytSaved = MutableStateFlow<List<java.io.File>>(emptyList())
    /** The songs saved from YouTube (newest first); they are plain files in Music/CarLauncher/YouTube, so the Files tab lists them too. */
    val ytSaved: StateFlow<List<java.io.File>> = _ytSaved.asStateFlow()
    private fun ytFolder() = java.io.File(phoneReceiver.folderFor(com.sharkaawy.carlauncher.data.ReceiveKind.AUDIO), "YouTube")
    fun refreshYoutubeSaved() {
        scope.launch { _ytSaved.value = withContext(Dispatchers.IO) { runCatching { com.sharkaawy.carlauncher.data.YtFiles.list(ytFolder()) }.getOrDefault(emptyList()) } }
    }

    fun saveYoutubeAudio(item: com.sharkaawy.carlauncher.data.AudioItem) {
        if (_ytSaving.value[item.id] is SaveState.Progress) return
        if (_ytSaved.value.any { com.sharkaawy.carlauncher.data.YtFiles.idOf(it) == item.id }) return
        _ytSaving.update { it + (item.id to SaveState.Progress(0)) }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                when (val r = com.sharkaawy.carlauncher.data.YouTubeAudio.resolve(item.id)) {
                    is com.sharkaawy.carlauncher.data.YtResult.Failed -> r
                    is com.sharkaawy.carlauncher.data.YtResult.Ok -> {
                        val name = com.sharkaawy.carlauncher.data.YtFiles.fileName(r.value.title ?: item.title, item.id, r.value.ext)
                        var last = -1
                        com.sharkaawy.carlauncher.data.YouTubeAudio.download(r.value, java.io.File(ytFolder(), name)) { done, total ->
                            val pct = if (total > 0) (done * 100 / total).toInt() else 0
                            if (pct != last) { last = pct; _ytSaving.update { m -> m + (item.id to SaveState.Progress(pct)) } }
                        }
                    }
                }
            }
            when (result) {
                is com.sharkaawy.carlauncher.data.YtResult.Ok -> { _ytSaving.update { it - item.id }; refreshYoutubeSaved() }
                is com.sharkaawy.carlauncher.data.YtResult.Failed -> _ytSaving.update { it + (item.id to SaveState.Failed(result.problem, result.detail)) }
            }
        }
    }

    fun deleteYoutubeSaved(file: java.io.File) {
        scope.launch { withContext(Dispatchers.IO) { runCatching { file.delete() } }; refreshYoutubeSaved() }
    }

    /** Plays the given files (a folder) starting at [startIndex]. */
    fun playFiles(paths: List<String>, startIndex: Int) = localPlayer.play(paths, startIndex)

    /** The phone app's remote: it sees what plays on the unit and drives it. The player lives on the main thread, so commands are handed over. */
    private val phonePlayer = object : com.sharkaawy.carlauncher.data.HttpReceiver.Player {
        override fun nowPlaying(): com.sharkaawy.carlauncher.shared.NowPlaying {
            val m = media.value
            val position = if (m.playing) m.positionMs + (android.os.SystemClock.elapsedRealtime() - m.updatedAt) else m.positionMs
            return com.sharkaawy.carlauncher.shared.NowPlaying(m.active, m.title.orEmpty(), m.artist.orEmpty(), m.playing, position.coerceAtLeast(0), m.durationMs)
        }
        override fun playPath(path: String, enqueue: Boolean) {
            scope.launch { if (enqueue) localPlayer.enqueue(path) else localPlayer.play(listOf(path), 0) }
        }
        override fun playUrl(url: String, title: String): String? {
            // A YouTube link: play just its sound (no web page).
            com.sharkaawy.carlauncher.data.YouTubeAudio.videoIdOf(url)?.let { id -> scope.launch { localPlayer.playYoutubeId(id) }; return null }
            if (!com.sharkaawy.carlauncher.shared.StreamLinks.isStreamUrl(url)) return "link"
            scope.launch { localPlayer.playUrl(url, title) }
            return null
        }
        override fun navigate(text: String): Boolean = navigateToShared(text)
        override fun control(cmd: String, positionMs: Long) {
            scope.launch {
                when (cmd) {
                    "toggle" -> mediaToggle()
                    "play" -> if (!media.value.playing) mediaToggle()
                    "pause" -> if (media.value.playing) mediaToggle()
                    "next" -> mediaNext()
                    "prev" -> mediaPrevious()
                    "seek" -> mediaSeekTo(positionMs)
                }
            }
        }
    }

    fun stopLocalPlayer() = localPlayer.stop()

    /** Where the file browser was last, so it opens in the same folder next time. */
    var lastMusicFolder: String?
        get() = prefs.lastMusicFolder
        set(v) { prefs.lastMusicFolder = v }

    /** The folder the Files tab opens in each time the app starts (set in Settings or from the Files tab). */
    private val _defaultMusicFolder = MutableStateFlow(prefs.defaultMusicFolder)
    val defaultMusicFolder: StateFlow<String?> = _defaultMusicFolder.asStateFlow()
    fun setDefaultMusicFolder(path: String?) {
        prefs.defaultMusicFolder = path
        _defaultMusicFolder.value = path
    }
    init {
        // A new start of the app begins in the default folder; browsing elsewhere only lasts until the next start.
        prefs.defaultMusicFolder?.let { prefs.lastMusicFolder = it }
    }
    val radio = RadioController(app, prefs)

    /** OBD speed when available, GPS speed otherwise. Eager so the trip recorder can read `.value`. */
    val speedKmh: StateFlow<Float?> = combine(obd, gps.speedKmh) { o, g -> o.speed ?: g }
        .stateIn(scope, SharingStarted.Eagerly, null)

    // ---- Maps ----
    private val placesRepo = PlacesRepository(PlacesDbStorage(app))
    val places = placesRepo.places
    val lastFix = gps.lastFix

    /** The last stretch of the route, for the dashboard's live map. */
    private val liveTrack = LiveTrack()
    val track: StateFlow<TrackState> = liveTrack.state
    init {
        scope.launch { gps.lastFix.collect { f -> if (f != null) liveTrack.add(GeoPoint(f.first, f.second)) } }
    }
    // ---- Navigation app (OsmAnd or Google Maps) ----
    private val _navApp = MutableStateFlow(prefs.navApp)
    val navApp: StateFlow<Int> = _navApp.asStateFlow()
    fun setNavApp(mode: Int) { prefs.navApp = mode; _navApp.value = prefs.navApp }
    private val _navMapDone = MutableStateFlow(prefs.navMapDone)
    val navMapDone: StateFlow<Boolean> = _navMapDone.asStateFlow()
    fun setNavMapDone(done: Boolean) { prefs.navMapDone = done; _navMapDone.value = done }
    private val _navRecent = MutableStateFlow(NavChoice.decodeRecent(prefs.navRecent))
    val navRecent: StateFlow<List<String>> = _navRecent.asStateFlow()
    private fun rememberPlaceSearch(q: String) { val l = NavChoice.addRecent(_navRecent.value, q); prefs.navRecent = NavChoice.encodeRecent(l); _navRecent.value = l }
    fun clearRecentSearches() { prefs.navRecent = ""; _navRecent.value = emptyList() }
    private val _navBubble = MutableStateFlow(prefs.navBubble)
    val navBubble: StateFlow<Boolean> = _navBubble.asStateFlow()
    fun setNavBubble(on: Boolean) { prefs.navBubble = on; _navBubble.value = on }
    fun navBubbleSpot(): Pair<Int, Int> = prefs.navBubbleX to prefs.navBubbleY
    fun saveNavBubbleSpot(x: Int, y: Int) { prefs.navBubbleX = x; prefs.navBubbleY = y }

    // ---- Travel: a break after hours of driving, the engine slowly heating, the next prayer (cards only, no sound) ----
    private val _restMinutes = MutableStateFlow(prefs.restMinutes)
    val restMinutes: StateFlow<Int> = _restMinutes.asStateFlow()
    fun setRestMinutes(v: Int) { prefs.restMinutes = v; _restMinutes.value = v }
    private val _heatTrendOn = MutableStateFlow(prefs.heatTrend)
    val heatTrendOn: StateFlow<Boolean> = _heatTrendOn.asStateFlow()
    fun setHeatTrendOn(on: Boolean) { prefs.heatTrend = on; _heatTrendOn.value = on }
    private val _prayerOn = MutableStateFlow(prefs.prayerOn)
    val prayerOn: StateFlow<Boolean> = _prayerOn.asStateFlow()
    fun setPrayerOn(on: Boolean) { prefs.prayerOn = on; _prayerOn.value = on }
    private val _prayerLead = MutableStateFlow(prefs.prayerLead)
    val prayerLead: StateFlow<Int> = _prayerLead.asStateFlow()
    fun setPrayerLead(v: Int) { prefs.prayerLead = v; _prayerLead.value = v }
    private val _prayerMethod = MutableStateFlow(prefs.prayerMethod)
    /** The chosen [com.sharkaawy.carlauncher.data.PrayerMethod] ordinal, or -1 for the car's country. */
    val prayerMethod: StateFlow<Int> = _prayerMethod.asStateFlow()
    fun setPrayerMethod(v: Int) { prefs.prayerMethod = v; _prayerMethod.value = v; travelTick() }

    sealed interface TravelCard {
        data class Rest(val minutes: Int) : TravelCard
        data class Heat(val celsius: Int, val rise: Int) : TravelCard
        data class Prayer(val which: Int, val atMin: Int, val inMin: Int) : TravelCard
        /**
         * The car has entered another Gulf country: its local time ([localMin], minutes after midnight) and how far it is from the
         * last country's ([shiftMin]), the prayer convention when it follows the country (null when one is chosen) with the next prayer.
         */
        data class Border(
            val to: com.sharkaawy.carlauncher.shared.GccCountry, val from: com.sharkaawy.carlauncher.shared.GccCountry,
            val localMin: Int, val shiftMin: Int, val method: com.sharkaawy.carlauncher.data.PrayerMethod?, val nextPrayer: Pair<Int, Int>?,
        ) : TravelCard
        /** Where to fill up on a long drive (see [com.sharkaawy.carlauncher.data.FuelPlan]). */
        data class Fuel(val advice: com.sharkaawy.carlauncher.data.FuelAdvice, val emptyKm: Int) : TravelCard
    }
    private val _travelCard = MutableStateFlow<TravelCard?>(null)
    val travelCard: StateFlow<TravelCard?> = _travelCard.asStateFlow()
    private val restTimer = com.sharkaawy.carlauncher.data.RestTimer()
    private val heatTrend = com.sharkaawy.carlauncher.data.HeatTrend()
    private var prayerSeen: String? = null
    private val borderWatch = com.sharkaawy.carlauncher.shared.BorderWatch(com.sharkaawy.carlauncher.shared.GccCountry.of(prefs.borderCountry))
    private var borderCard: TravelCard.Border? = null
    private var borderUntil = 0L
    private val _borderCardOn = MutableStateFlow(prefs.borderCard)
    val borderCardOn: StateFlow<Boolean> = _borderCardOn.asStateFlow()
    fun setBorderCardOn(on: Boolean) { prefs.borderCard = on; _borderCardOn.value = on; if (!on) { borderCard = null; travelTick() } }

    // ---- Fuel plan: the stations known ahead against the fuel left ----
    private val _fuelPlanOn = MutableStateFlow(prefs.fuelPlan)
    val fuelPlanOn: StateFlow<Boolean> = _fuelPlanOn.asStateFlow()
    fun setFuelPlanOn(on: Boolean) { prefs.fuelPlan = on; _fuelPlanOn.value = on; if (!on) { fuelCard = null; travelTick() } }
    private val fuelStations: com.sharkaawy.carlauncher.data.FuelStations by lazy {
        runCatching { app.assets.open("fuel_gcc.bin").use { com.sharkaawy.carlauncher.data.FuelStations.parse(it.readBytes()) } }
            .getOrDefault(com.sharkaawy.carlauncher.data.FuelStations.EMPTY)
    }
    private var fuelCard: TravelCard.Fuel? = null
    private var fuelCandidate: Int? = null
    private var fuelCheckedAt = 0L
    private var fuelSnoozeUntil = 0L
    /** The station the driver already answered for: no card again about it. */
    private var fuelAnswered: com.sharkaawy.carlauncher.data.GeoPoint? = null
    private var fuelLastLitres: Float? = null

    /** Every 30 s while driving at road speed: the advice, shown once it says the same twice in a row (a bend can turn the cone). */
    private fun fuelTick(now: Long) {
        if (now - fuelCheckedAt < 30_000) return
        fuelCheckedAt = now
        val speed = speedKmh.value ?: 0f
        val usable = _range.value?.toReserveKm
        // a fill-up (the fuel left rose; litres, not km, which also move with the driving): the station answered for and a "later"
        // are forgotten, so the next trip past it is advised again
        _range.value?.let { r ->
            val litres = r.km * r.l100 / 100f
            fuelLastLitres?.let { if (litres > it + 8f) { fuelAnswered = null; fuelSnoozeUntil = 0L } }
            fuelLastLitres = litres
        }
        val emptyKm = _range.value?.km ?: 0
        val t = liveTrack.state.value.points
        val here = t.lastOrNull()
        val heading = com.sharkaawy.carlauncher.data.FuelPlan.heading(t)
        if (!_fuelPlanOn.value || speed < 50f || usable == null || here == null || heading == null || now < fuelSnoozeUntil || fuelStations.size == 0) {
            if (speed >= 5f || !_fuelPlanOn.value) { fuelCard = null; fuelCandidate = null }
            return
        }
        val ahead = com.sharkaawy.carlauncher.data.FuelPlan.ahead(fuelStations, here, heading)
        val advice = com.sharkaawy.carlauncher.data.FuelPlan.advise(ahead, usable, com.sharkaawy.carlauncher.data.FuelPlan.nearest(fuelStations, here))
            ?.takeIf { a -> fuelAnswered?.let { com.sharkaawy.carlauncher.data.distanceMeters(it, a.next.place) < 500 } != true }
        if (advice == null) { fuelCard = null; fuelCandidate = null; return }
        if (fuelCandidate == advice.kind) fuelCard = TravelCard.Fuel(advice, emptyKm) else fuelCandidate = advice.kind
    }

    /** The Gulf country the car is settled in, null before the first fix there. */
    fun currentCountry(): com.sharkaawy.carlauncher.shared.GccCountry? = borderWatch.settled

    /**
     * The calendar at the car's local time. The unit often has no SIM, so its clock does not move when the car crosses into a
     * country an hour behind: inside the Gulf the country's own offset is used.
     */
    private fun localCalendar(): java.util.Calendar {
        val c = borderWatch.settled ?: return java.util.Calendar.getInstance()
        return java.util.Calendar.getInstance(java.util.SimpleTimeZone(c.utcMinutes * 60_000, c.code))
    }

    /** Where the car is, or the last place it was known to be. */
    private fun place(): Pair<Double, Double>? = lastFix.value?.also { (a, b) -> prefs.lastPlace = "$a,$b" }
        ?: prefs.lastPlace?.split(',')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }

    /** The prayer convention in use (the chosen one, or the car's country's) and today's times. Null without any place known. */
    fun prayerToday(): Pair<com.sharkaawy.carlauncher.data.PrayerMethod, List<Int?>>? {
        val (lat, lon) = place() ?: return null
        val method = com.sharkaawy.carlauncher.data.PrayerMethod.entries.getOrNull(_prayerMethod.value)
            ?: borderWatch.settled?.let { com.sharkaawy.carlauncher.data.PrayerMethod.forGcc(it) }
            ?: com.sharkaawy.carlauncher.data.PrayerMethod.forPlace(lat, lon, java.util.Locale.getDefault().country)
        val now = System.currentTimeMillis()
        val c = localCalendar()
        val tz = c.timeZone.getOffset(now) / 3_600_000.0
        return method to com.sharkaawy.carlauncher.data.PrayerTimes.day(lat, lon, tz, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH), method)
    }

    private fun travelTick() {
        val now = System.currentTimeMillis()
        lastFix.value?.let { (lat, lon) ->
            val before = borderWatch.settled
            val crossed = borderWatch.feed(com.sharkaawy.carlauncher.shared.Gcc.countryAt(lat, lon), now)
            if (borderWatch.settled != before) prefs.borderCountry = borderWatch.settled?.code
            if (crossed != null && _borderCardOn.value) {
                val local = localCalendar()
                val localMin = local.get(java.util.Calendar.HOUR_OF_DAY) * 60 + local.get(java.util.Calendar.MINUTE)
                val auto = _prayerMethod.value < 0
                val next = prayerToday()?.let { com.sharkaawy.carlauncher.data.PrayerTimes.next(it.second, localMin) }
                borderCard = TravelCard.Border(
                    crossed.second, crossed.first, localMin, crossed.second.utcMinutes - crossed.first.utcMinutes,
                    if (auto) com.sharkaawy.carlauncher.data.PrayerMethod.forGcc(crossed.second) else null,
                    next?.let { it.first to (it.second - localMin) },
                )
                borderUntil = now + 15 * 60_000L
            }
        }
        if (borderCard != null && now > borderUntil) borderCard = null
        runCatching { fuelTick(now) }
        restTimer.feed(now, speedKmh.value)
        heatTrend.feed(now, obd.value.coolant)
        val heat = if (_heatTrendOn.value) heatTrend.rising(now, thresholds.value.coolantWarn) else null
        _travelCard.value = when {
            heat != null -> TravelCard.Heat(heat.first.toInt(), heat.second.toInt())
            fuelCard != null -> fuelCard
            borderCard != null -> borderCard
            restTimer.due(now, _restMinutes.value) -> TravelCard.Rest(restTimer.minutes(now))
            _prayerOn.value -> {
                val c = localCalendar()
                val nowMin = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE)
                val next = prayerToday()?.let { com.sharkaawy.carlauncher.data.PrayerTimes.next(it.second, nowMin) }
                val key = next?.let { "${c.get(java.util.Calendar.DAY_OF_YEAR)}-${it.first}" }
                if (next != null && next.second - nowMin <= _prayerLead.value && key != prayerSeen) TravelCard.Prayer(next.first, next.second, next.second - nowMin) else null
            }
            else -> null
        }
    }

    /** The card's main button: "taking a break", or "OK" (the heat warning rests half an hour, the prayer is not shown again). */
    fun travelOk() {
        val now = System.currentTimeMillis()
        when (val c = _travelCard.value) {
            is TravelCard.Rest -> restTimer.resting(now)
            is TravelCard.Heat -> heatTrend.snooze(now)
            is TravelCard.Prayer -> prayerSeen = "${localCalendar().get(java.util.Calendar.DAY_OF_YEAR)}-${c.which}"
            is TravelCard.Border -> borderCard = null
            // "Open the station in navigation": the navigation app takes it from here, and this station is not raised again.
            is TravelCard.Fuel -> {
                val p = c.advice.next.place
                fuelAnswered = p; fuelCard = null; fuelCandidate = null
                navigate(String.format(java.util.Locale.US, "%.6f,%.6f", p.lat, p.lon))
            }
            null -> Unit
        }
        _travelCard.value = null
    }

    /** "Remind me later" on the break card, and on the fuel card (20 minutes). */
    fun travelLater() {
        val now = System.currentTimeMillis()
        if (_travelCard.value is TravelCard.Fuel) { fuelSnoozeUntil = now + 20 * 60_000L; fuelCard = null; fuelCandidate = null }
        else restTimer.snooze(now)
        _travelCard.value = null
    }

    init { scope.launch { while (true) { runCatching { travelTick() }; kotlinx.coroutines.delay(10_000) } } }

    /** Until when the floating home button may show over other apps: set each time navigation is handed to the navigation app. */
    private val _navSessionUntil = MutableStateFlow(0L)
    val navSessionUntil: StateFlow<Long> = _navSessionUntil.asStateFlow()
    private fun handedOver(ok: Boolean): Boolean { if (ok) _navSessionUntil.value = System.currentTimeMillis() + NAV_SESSION_MS; return ok }

    /** The installed OsmAnd package (F-Droid/OsmAnd+ or the free Google Play one), null when there is none. */
    fun osmandPackage(): String? = NavChoice.osmandOf { Navigation.isInstalled(app, it) }
    fun osmandInstalled() = osmandPackage() != null
    fun mapsInstalled() = Navigation.isMapsInstalled(app)
    /** The navigation app to use now (null = none of the known ones is installed). */
    fun navPackage(): String? = NavChoice.pick(_navApp.value, osmandPackage(), mapsInstalled())
    fun openMaps() = handedOver(Navigation.open(app, navPackage()))
    fun navigate(query: String) = handedOver(Navigation.navigate(app, navPackage(), query, currentSpot()))
    /** A search typed on the Maps page: remembered, then searched in the navigation app. */
    fun searchPlace(query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return false
        rememberPlaceSearch(q)
        return handedOver(Navigation.search(app, navPackage(), q, currentSpot()))
    }

    /** Whether a route was handed to the navigation app and not ended here yet. */
    fun navActive(now: Long = System.currentTimeMillis()) = now < _navSessionUntil.value

    /**
     * "End route": OsmAnd is told to stop and the launcher comes back after a moment; Google Maps cannot be told, so it is brought to
     * the front for its × (the answer is then [NavEnd.MAPS_HINT]). Either way the floating button goes away.
     */
    enum class NavEnd { STOPPED, MAPS_HINT, NONE }
    fun endNavigation(): NavEnd {
        val pkg = navPackage()
        _navSessionUntil.value = 0L
        if (pkg == null) return NavEnd.NONE
        val osmand = pkg in com.sharkaawy.carlauncher.data.NavChoice.OSMAND_PKGS
        if (!Navigation.stop(app, pkg)) return NavEnd.NONE
        if (!osmand) return NavEnd.MAPS_HINT
        scope.launch {
            delay(1_500)
            runCatching {
                app.startActivity(android.content.Intent(app, com.sharkaawy.carlauncher.MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            }
        }
        return NavEnd.STOPPED
    }

    /** Where the car is now, from the live GPS track (null until there is a fix). */
    fun currentSpot(): com.sharkaawy.carlauncher.data.GeoPoint? = track.value.points.lastOrNull()
    fun showCurrentLocation(label: String): Boolean = currentSpot()?.let { handedOver(Navigation.showLocation(app, navPackage(), it, label)) } ?: false

    // ---- Installing OsmAnd from inside the launcher ----
    sealed interface NavInstall {
        data object Idle : NavInstall
        data object Finding : NavInstall
        data class Downloading(val pct: Int) : NavInstall
        data class Ready(val file: java.io.File) : NavInstall
        data object Failed : NavInstall
    }
    private val _navInstall = MutableStateFlow<NavInstall>(NavInstall.Idle)
    val navInstall: StateFlow<NavInstall> = _navInstall.asStateFlow()

    /** Google Play on the unit: then OsmAnd is installed from there (the right build for the processor, and it updates itself). */
    fun hasPlayStore() = app.packageManager.getLaunchIntentForPackage(NavChoice.PLAY_STORE_PKG) != null

    /**
     * Installs OsmAnd~ from F-Droid (free, with no limit on maps; the build that suits the unit's processor), checks it really is
     * OsmAnd, then opens the system installer. Also used next to an OsmAnd from Google Play, whose free maps run out after a few.
     */
    fun installOsmAnd() {
        val st = _navInstall.value
        if (st is NavInstall.Finding || st is NavInstall.Downloading) return
        if (st is NavInstall.Ready && st.file.isFile) { openInstaller(st.file); return }
        // Always the full OsmAnd~ from F-Droid: the Google Play OsmAnd lets only a few maps be downloaded, so a second country could not be.
        if (osmandLimited()) prefs.navUpgrade = true
        _navInstall.value = NavInstall.Finding
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val urls = runCatching { NavChoice.fdroidApks(httpGet(NavChoice.FDROID_PACKAGE)) }.getOrDefault(emptyList())
                val dir = java.io.File(app.cacheDir, "nav").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val target = java.io.File(dir, "osmand.apk")
                val unitAbis = android.os.Build.SUPPORTED_ABIS.toList()
                urls.filter { url -> runCatching { probeAbis(url) }.getOrNull()?.let { NavChoice.abiFits(it, unitAbis) } ?: true }
                    .firstNotNullOfOrNull { url -> runCatching { downloadApk(url, target, unitAbis) }.getOrNull() }
            }
            if (file == null) { _navInstall.value = NavInstall.Failed; return@launch }
            _navInstall.value = NavInstall.Ready(file)
            openInstaller(file)
        }
    }

    /** The processor types an APK on the server is built for, from its last 2 MB only; null when that cannot be told. */
    private fun probeAbis(url: String): Set<String>? {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", APP_USER_AGENT)
            c.setRequestProperty("Range", "bytes=-2097152")
            if (c.responseCode != 206) return null
            return NavChoice.abisInZipTail(c.inputStream.use { it.readBytes() })?.takeIf { it.isNotEmpty() }
        } finally { c.disconnect() }
    }

    private fun downloadApk(url: String, target: java.io.File, unitAbis: List<String>): java.io.File? {
        _navInstall.value = NavInstall.Downloading(0)
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 30_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", APP_USER_AGENT)
            if (c.responseCode != 200) return null
            val total = c.contentLengthLong
            var done = 0L
            var last = -1
            c.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 99) else 0
                        if (pct != last) { last = pct; _navInstall.value = NavInstall.Downloading(pct) }
                    }
                }
            }
        } finally { c.disconnect() }
        // Only ever hand the installer the real OsmAnd, built for this unit's processor.
        @Suppress("DEPRECATION")
        val info = app.packageManager.getPackageArchiveInfo(target.path, 0)
        val abis = runCatching {
            java.util.zip.ZipFile(target).use { z -> z.entries().asSequence().map { it.name }.filter { it.startsWith("lib/") }.mapNotNull { it.split('/').getOrNull(1) }.toSet() }
        }.getOrNull()
        if (target.length() < 1_000_000 || info?.packageName !in NavChoice.OSMAND_PKGS || abis == null || !NavChoice.abiFits(abis, unitAbis)) {
            target.delete(); return null
        }
        return target
    }

    private fun openInstaller(file: java.io.File) {
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", file)
            app.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { _navInstall.value = NavInstall.Failed }
    }

    /** After the install: forget the downloaded APK (100 MB or more of cache). */
    fun navInstallSettled() {
        if (osmandFull() || (osmandInstalled() && !prefs.navUpgrade)) {
            java.io.File(app.cacheDir, "nav").listFiles()?.forEach { it.delete() }
            _navInstall.value = NavInstall.Idle
        }
        // The full one has just arrived next to the Google Play one: it starts with no maps, so the setup card asks for them again.
        if (prefs.navUpgrade && osmandFull()) { prefs.navUpgrade = false; setNavMapDone(false) }
    }

    /** OsmAnd~ / OsmAnd+ (no limit on maps) is installed. */
    fun osmandFull() = Navigation.isInstalled(app, NavChoice.OSMAND_PLUS_PKG)
    /** Only the Google Play OsmAnd is installed, whose free map downloads are limited. */
    fun osmandLimited() = !osmandFull() && Navigation.isInstalled(app, NavChoice.OSMAND_FREE_PKG)

    /** The official page, for when the download did not work (no internet, blocked site). */
    fun openOsmAndPage(): Boolean = runCatching {
        app.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(NavChoice.HOME_PAGE)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    /** Draws a trip's route in Google Maps (null link = there is no real route to draw). */
    fun showRouteOnMaps(points: List<TrackPoint>): Boolean {
        val link = com.sharkaawy.carlauncher.data.MapLinks.routeLink(points.map { com.sharkaawy.carlauncher.data.GeoPoint(it.lat, it.lon) }) ?: return false
        return Navigation.openUrl(app, link)
    }
    fun savePlace(name: String, query: String) = placesRepo.add(name.ifBlank { query.take(40) }, query)
    fun deletePlace(id: Long) = placesRepo.remove(id)

    /** Remembers the car's position now as "where I parked" (replaces the last one). False if there is no fix yet. */
    fun saveParkingHere(): Boolean {
        val fix = lastFix.value ?: return false
        placesRepo.setParked(app.getString(R.string.maps_parked), formatCoordinates(fix.first, fix.second))
        return true
    }

    /** Saves the last GPS position as a place — handy for "where did I park". False if there is no fix yet. */
    fun saveCurrentLocation(name: String): Boolean {
        val fix = lastFix.value ?: return false
        val label = name.ifBlank {
            app.getString(R.string.maps_here_default) + " " +
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
        }
        placesRepo.add(label, formatCoordinates(fix.first, fix.second))
        return true
    }

    // ---- YouTube ----
    private val _youtubeKey = MutableStateFlow(prefs.youtubeKey)
    val youtubeKey: StateFlow<String?> = _youtubeKey.asStateFlow()
    fun setYoutubeKey(key: String?) { prefs.youtubeKey = key; _youtubeKey.value = prefs.youtubeKey }

    /** Reads the API key from youtube_key.txt in the root of the unit's storage or a USB stick (typing 39 characters on a head unit is painful). */
    fun importYoutubeKey(): Boolean {
        val roots = Storage.roots(java.io.File("/storage"), android.os.Environment.getExternalStorageDirectory())
        val key = roots.firstNotNullOfOrNull { r ->
            runCatching { java.io.File(r, "youtube_key.txt").takeIf { it.isFile }?.readText()?.trim()?.lines()?.firstOrNull()?.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        } ?: return false
        setYoutubeKey(key)
        return true
    }

    /**
     * A place shared from the phone: start driving navigation to it. Coordinates or a name in the text start it at once; a short Maps link
     * is followed first (needs internet), and if that still gives no place the link is opened in Google Maps as it is.
     * Runs on the receiver's thread.
     */
    fun navigateToShared(text: String): Boolean {
        var place = com.sharkaawy.carlauncher.shared.PlaceShare.parse(text)
        val url = com.sharkaawy.carlauncher.shared.StreamLinks.firstUrl(text)
        if (place == null && url != null && com.sharkaawy.carlauncher.shared.PlaceShare.needsFollowing(text)) {
            place = com.sharkaawy.carlauncher.data.ShortLinks.follow(url)?.let { com.sharkaawy.carlauncher.shared.PlaceShare.parse(it) }
        }
        return when {
            place != null && place.target.isNotEmpty() -> handedOver(Navigation.navigate(app, navPackage(), place.target, currentSpot()))
            url != null && com.sharkaawy.carlauncher.shared.PlaceShare.isPlace(text) -> Navigation.openUrl(app, url)
            else -> false
        }
    }

    /** Where the car is for the phone's "where is my car": the live position while driving, else the parked spot, else the last fix. */
    private fun carSpotNow(): com.sharkaawy.carlauncher.data.CarSpot? {
        val fix = lastFix.value
        val live = fix?.let { com.sharkaawy.carlauncher.data.GeoPoint(it.first, it.second) }
        val parked = places.value.firstOrNull { it.auto }
        val parkedPoint = parked?.geoPoint()
        return when {
            live != null && (speedKmh.value ?: 0f) > 5f -> com.sharkaawy.carlauncher.data.CarSpot(com.sharkaawy.carlauncher.data.MapLinks.shareLink(live), System.currentTimeMillis(), false)
            parked != null && parkedPoint != null -> com.sharkaawy.carlauncher.data.CarSpot(com.sharkaawy.carlauncher.data.MapLinks.shareLink(parkedPoint), 0L, true)
            live != null -> com.sharkaawy.carlauncher.data.CarSpot(com.sharkaawy.carlauncher.data.MapLinks.shareLink(live), System.currentTimeMillis(), false)
            else -> null
        }
    }

    /** The Google Maps link for the trip that started at [start] ("2026-11-22 07:38", the way trips.csv writes it); null when it has no route. Runs on the receiver's thread. */
    private fun routeLinkForStart(start: String): String? {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val trip = recorder.allTrips().firstOrNull { fmt.format(Date(it.startMs)) == start } ?: return null
        return com.sharkaawy.carlauncher.data.MapLinks.routeLink(loadTrack(trip.id).map { com.sharkaawy.carlauncher.data.GeoPoint(it.lat, it.lon) })
    }

    private val ecoCache = java.util.concurrent.ConcurrentHashMap<Long, com.sharkaawy.carlauncher.data.EcoScore.Result>()
    private fun tripByStart(start: String): com.sharkaawy.carlauncher.data.Trip? {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return recorder.allTrips().firstOrNull { fmt.format(Date(it.startMs)) == start }
    }

    /** The route of any trip (archived too) as about 60 spread points, for the phone to keep and open in its own maps. */
    private fun trackJsonForStart(start: String): String? {
        val trip = tripByStart(start) ?: return null
        val pts = com.sharkaawy.carlauncher.data.MapLinks.sample(loadTrack(trip.id).map { com.sharkaawy.carlauncher.data.GeoPoint(it.lat, it.lon) }, 60)
        if (pts.size < 2) return null
        val arr = org.json.JSONArray()
        pts.forEach { arr.put(org.json.JSONArray().put(it.lat).put(it.lon)) }
        return org.json.JSONObject().put("pts", arr).toString()
    }

    /** A fuel entry written on the phone (the car log): added to the unit's fuel log unless it is already there. */
    private fun addFuelFromPhone(body: String): Boolean {
        val o = runCatching { org.json.JSONObject(body) }.getOrNull() ?: return false
        val liters = o.optDouble("liters", 0.0).toFloat()
        if (liters <= 0f) return false
        val date = o.optLong("date", System.currentTimeMillis())
        if (fuelRepo.entries.value.any { it.dateMs == date && it.liters == liters }) return true
        val price = o.optDouble("price", 0.0).toFloat().takeIf { it > 0f }
        val odo = o.optDouble("odo", 0.0).takeIf { it > 0.0 } ?: odometer.km.value
        fuelRepo.add(odo, liters, price, o.optBoolean("full", true), date)
        if (price != null) setFuelPrice(price)
        return true
    }

    /** The settings the phone edits too: applies what [body] (JSON from the phone) changes, then answers with all of them. Null when [body] is not JSON. */
    private fun carSettingsJson(body: String?): String? {
        if (body != null) {
            val o = runCatching { org.json.JSONObject(body) }.getOrNull() ?: return null
            if (o.has("odoStart")) o.optDouble("odoStart", -1.0).takeIf { it in 0.0..2_000_000.0 }?.let { setOdometerStart(it) }
            if (o.has("tank")) o.optInt("tank", 0).takeIf { it > 0 }?.let { setTankLiters(it) }
            if (o.has("price")) o.optDouble("price", -1.0).takeIf { it >= 0.0 }?.let { setFuelPrice(it.toFloat()) }
            // The look, the car's name and plate, set from the phone's "Look and car" page
            if (o.has("look")) o.optInt("look", -1).takeIf { it in 0 until LOOKS }?.let { val c = it; prefs.look = c; _look.value = c }
            if (o.has("accent")) o.optInt("accent", -1).takeIf { it in 0 until ACCENTS }?.let { setAccent(it) }
            if (o.has("carName")) setCarName(o.optString("carName").trim().take(40))
            if (o.has("carPlate")) setCarPlate(o.optString("carPlate").trim().take(20))
            if (o.has("carPct")) setCarImagePct(o.optInt("carPct", 100))
            if (o.has("gauge")) setGaugeStyle(o.optInt("gauge", 0))
            if (o.has("font")) setFontScalePct(o.optInt("font", 100))
            if (o.has("ui")) setUiScalePct(o.optInt("ui", 0))
            if (o.has("railSide")) o.optInt("railSide", -1).takeIf { it in 0..2 }?.let { setRailSide(it) }
            o.optJSONArray("tiles")?.let { a -> for (i in 0 until minOf(a.length(), com.sharkaawy.carlauncher.data.DashTiles.SLOTS)) setDashTile(i, a.optString(i)) }
            // a new language restarts the app: after the answer has gone
            if (o.has("lang")) o.optString("lang").takeIf { it in listOf(com.sharkaawy.carlauncher.data.Language.SYSTEM, com.sharkaawy.carlauncher.data.Language.ARABIC, com.sharkaawy.carlauncher.data.Language.ENGLISH) && it != prefs.language }?.let { code ->
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ setLanguage(code) }, 1500)
            }
        }
        return org.json.JSONObject()
            .put("odoStart", odometerStartKm.value).put("odoNow", odometerKm.value)
            .put("tank", tankLiters.value).put("price", fuelPrice.value.toDouble())
            // For the phone's home page: the fuel level and range shown on the unit (-1 = unknown), and whether the car is driving.
            .put("fuelPct", fuelLevel.value?.pct?.toDouble() ?: -1.0)
            .put("rangeKm", range.value?.km ?: -1)
            .put("moving", (speedKmh.value ?: 0f) > 5f)
            // For the phone's travel check: the trouble codes of the last scan and when it was made (-1 / 0 without a scan).
            .put("faults", scanHistory.value.firstOrNull()?.data?.stored?.size ?: -1)
            .put("scanAt", scanHistory.value.firstOrNull()?.id ?: 0L)
            .put("look", look.value).put("accent", accentIndex.value)
            .put("carName", carName.value).put("carPlate", carPlate.value)
            .put("carImage", carImage.value != null).put("carPct", carImagePct.value)
            .put("gauge", gaugeStyle.value).put("font", fontScalePct.value).put("ui", uiScalePct.value)
            .put("railSide", railSide.value).put("lang", prefs.language)
            .put("tiles", org.json.JSONArray(dashTiles.value))
            // the tiles to choose from, named in the unit's language
            .put("tileOptions", org.json.JSONArray().also { a ->
                com.sharkaawy.carlauncher.data.DashTiles.ids.forEach { id ->
                    com.sharkaawy.carlauncher.ui.pages.DashTileNames[id]?.let { a.put(org.json.JSONObject().put("id", id).put("name", app.getString(it))) }
                }
            }).toString()
    }

    /** The unit's fuel log for the phone's car log: the latest 300 fill-ups, newest first. */
    private fun fuelListJson(): String {
        val arr = org.json.JSONArray()
        fuelEntries.value.sortedByDescending { it.dateMs }.take(300).forEach { e ->
            arr.put(org.json.JSONObject().put("date", e.dateMs).put("liters", e.liters.toDouble()).put("price", (e.pricePerLiter ?: 0f).toDouble()).put("odo", e.odometerKm).put("full", e.full))
        }
        return org.json.JSONObject().put("entries", arr).toString()
    }

    /** Every trip, the archive included, as CSV, each with its driving score (read from its route; kept in memory once worked out). */
    private fun allTripsCsv(withEco: Boolean): String {
        val active = trips.value.map { it.id }.toSet()
        val score: ((com.sharkaawy.carlauncher.data.Trip) -> com.sharkaawy.carlauncher.data.EcoScore.Result?)? =
            if (withEco) ({ t ->
                ecoCache[t.id] ?: com.sharkaawy.carlauncher.data.EcoScore.of(loadTrack(t.id))?.also { if (t.id !in active) ecoCache[t.id] = it }
            }) else null
        val cc: ((com.sharkaawy.carlauncher.data.Trip) -> Pair<String?, String?>)? = if (withEco) ({ t ->
            ccCache[t.id] ?: loadTrack(t.id).let { pts ->
                val a = pts.firstOrNull()?.let { com.sharkaawy.carlauncher.shared.Gcc.countryAt(it.lat, it.lon)?.code }
                val b = pts.lastOrNull()?.let { com.sharkaawy.carlauncher.shared.Gcc.countryAt(it.lat, it.lon)?.code }
                (a to b).also { if (t.id !in active) ccCache[t.id] = it }
            }
        }) else null
        return tripsToCsv(recorder.allTrips(), tankLiters.value, eco = score, countries = cc)
    }
    private val ccCache = java.util.concurrent.ConcurrentHashMap<Long, Pair<String?, String?>>()

    /** The reports the unit offers to a phone (and can share from the screen): file name -> content. */
    private fun exportsNow(): Map<String, String> {
        val arabic = Locale.getDefault().language == "ar"
        val now = com.sharkaawy.carlauncher.data.MonthKey.of(System.currentTimeMillis())
        return buildMap {
            put("trips.csv", allTripsCsv(withEco = true))
            put("backup.json", Backup.create(app, prefs, System.currentTimeMillis()))
            put("monthly-report.txt", reportToText(monthlyReport(trips.value, fuelEntries.value, now), monthlyReport(trips.value, fuelEntries.value, now.previous()), arabic))
            scanHistory.value.firstOrNull()?.let { put("last-scan.txt", scanToText(it.data, it.id, arabic)) }
        }
    }

    // ---- Share from the screen to the phone ----
    private val outboxDir = java.io.File(app.filesDir, "outbox")
    private val _outbox = MutableStateFlow(listOutbox())
    /** Files the user chose on the unit to hand to the phone: the phone app lists them with the unit's other files. */
    val outbox: StateFlow<List<java.io.File>> = _outbox.asStateFlow()
    private fun listOutbox(): List<java.io.File> =
        outboxDir.listFiles { f -> f.isFile && !f.name.startsWith(".") }?.sortedBy { it.name.lowercase() }.orEmpty()

    /** Copies the chosen documents (photos, any files) into the outbox. Returns how many were added. Call off the main thread. */
    fun addToOutbox(uris: List<android.net.Uri>): Int {
        outboxDir.mkdirs()
        var added = 0
        for (uri in uris) runCatching {
            val name = app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: uri.lastPathSegment ?: "file"
            val target = java.io.File(outboxDir, com.sharkaawy.carlauncher.data.ReceiveRules.uniqueName(outboxDir, com.sharkaawy.carlauncher.data.ReceiveRules.safeName(name)))
            app.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
            if (target.isFile) added++
        }
        _outbox.value = listOutbox()
        return added
    }
    fun removeFromOutbox(file: java.io.File) { runCatching { file.delete() }; _outbox.value = listOutbox() }
    fun clearOutbox() { outboxDir.listFiles()?.forEach { runCatching { it.delete() } }; _outbox.value = listOutbox() }

    private fun launchShare(send: android.content.Intent) {
        runCatching { app.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Opens the share sheet with plain text (a place link, a song title). */
    fun shareText(text: String) = launchShare(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text))

    /** Puts one of the unit's reports ("trips.csv", "monthly-report.txt", "last-scan.txt") in the outbox: the phone app takes it by itself. False when there is none. */
    fun sendReportToPhone(name: String): Boolean {
        val text = exportsNow()[name] ?: return false
        return queueText(name, text)
    }

    /** Puts a small text file (a place link, a song title) in the outbox for the phone. */
    fun queueText(fileName: String, text: String): Boolean {
        outboxDir.mkdirs()
        val f = java.io.File(outboxDir, fileName)
        val ok = runCatching { f.writeText(text) }.isSuccess
        _outbox.value = listOutbox()
        return ok
    }

    /** Opens the share sheet with one of the unit's reports ("trips.csv", "monthly-report.txt", "last-scan.txt"). False when there is none. */
    fun shareReport(name: String): Boolean {
        val text = exportsNow()[name] ?: return false
        val dir = java.io.File(app.cacheDir, "share-out").apply { mkdirs() }
        val f = java.io.File(dir, name).apply { writeText(text) }
        shareFile(f, if (name.endsWith(".csv")) "text/csv" else "text/plain")
        return true
    }

    /** Opens the share sheet with a file from the outbox. */
    fun shareOutboxFile(file: java.io.File) = shareFile(file, android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*")

    private fun shareFile(file: java.io.File, mime: String) = runCatching {
        val uri = androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", file)
        launchShare(
            android.content.Intent(android.content.Intent.ACTION_SEND).setType(mime).putExtra(android.content.Intent.EXTRA_STREAM, uri)
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    /** The car's position as a Maps link for the share sheet (null until there is a fix). */
    fun carLocationLink(): String? = carSpotNow()?.url

    /** "Title - Artist" of what is playing now, for the share sheet (null when nothing is). */
    fun nowPlayingText(): String? = media.value.takeIf { it.active && !it.title.isNullOrBlank() }?.let { listOfNotNull(it.title, it.artist?.takeIf(String::isNotBlank)).joinToString(" - ") }

    /** Receives files sent from the phone's browser over the local network (see [PhoneReceiver]). */
    val phoneReceiver = com.sharkaawy.carlauncher.data.PhoneReceiver(
        app,
        exports = ::exportsNow,
        outbox = { _outbox.value },
        onDelivered = { f -> removeFromOutbox(f) },
        videoRoots = {
            Storage.roots(java.io.File("/storage"), android.os.Environment.getExternalStorageDirectory()) +
                listOfNotNull(app.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES))
        },
        unitName = { runCatching { carName.value.trim() }.getOrDefault("").ifEmpty { android.os.Build.MODEL ?: "Car Launcher" } },
        player = phonePlayer,
        licensing = { record ->
            object : com.sharkaawy.carlauncher.data.HttpReceiver.Licensing {
                override fun status() = deviceStatus()
                override fun install(license: String, from: String): String? =
                    installLicense(license).also { record("theme license", it == null, it.orEmpty(), from) }
                override fun remove(from: String) { removeLicense(); record("theme license removed", true, "", from) }
            }
        },
        routeFor = ::routeLinkForStart,
        spotFor = ::carSpotNow,
        maintSync = { body -> syncMaintenance(body) },
        trackFor = ::trackJsonForStart,
        fuelFrom = ::addFuelFromPhone,
        fuelJson = ::fuelListJson,
        carSettingsFor = ::carSettingsJson,
        carImageBytes = ::carImagePng,
        carImageSet = { png -> if (png == null) { resetCarImage(); null } else setCarImageBytes(png) },
        screenshot = ::screenshotJpeg,
    )

    // ---- Theme licence: the full look needs a licence signed on the owner's phone for this unit (see ThemeAccess) ----
    private val licenseFile = java.io.File(app.filesDir, "theme.license")

    /**
     * What this unit's id is made from (see [HardwareId]): the serial number or the Wi-Fi hardware address when the unit gives a real one,
     * otherwise the Android id. It is stored once chosen, and again when a licence is installed, so the id (and the licence for it) never
     * changes later, even if Wi-Fi was off the first time or a better source shows up afterwards.
     */
    private val deviceSeed: String by lazy {
        prefs.deviceSeed.ifEmpty {
            val strong = com.sharkaawy.carlauncher.data.HardwareId.pickStrong(readSerial(), readMac())
            if (strong != null) { prefs.deviceSeed = strong; strong }
            else com.sharkaawy.carlauncher.data.HardwareId.pickAndroidId(android.provider.Settings.Secure.getString(app.contentResolver, "android_id"))
                // Some units report no id at all; then a random one kept in the app's settings stands in.
                ?: ("random:" + prefs.fallbackDeviceId.ifEmpty { java.util.UUID.randomUUID().toString().also { prefs.fallbackDeviceId = it } })
        }
    }

    /** This unit's id: what the owner's phone signs to activate it. */
    val deviceId: String by lazy { com.sharkaawy.carlauncher.shared.License.deviceId(deviceSeed) }

    /** "serial", "mac", "androidid" or "random": shown next to the id. */
    val deviceIdSource: String get() = com.sharkaawy.carlauncher.data.HardwareId.sourceOf(deviceSeed)

    private fun readSerial(): String? {
        fun prop(key: String): String? = runCatching {
            val p = Runtime.getRuntime().exec(arrayOf("getprop", key))
            p.inputStream.bufferedReader().use { it.readLine() }?.trim()
        }.getOrNull()
        return listOf(prop("ro.serialno"), prop("ro.boot.serialno"), prop("persist.sys.serialno"), runCatching { android.os.Build.SERIAL }.getOrNull())
            .firstOrNull { com.sharkaawy.carlauncher.data.HardwareId.usableSerial(it) != null }
    }

    private fun readMac(): String? = listOf("wlan0", "eth0").firstNotNullOfOrNull { n ->
        runCatching { java.io.File("/sys/class/net/$n/address").readText().trim() }.getOrNull()?.takeIf { com.sharkaawy.carlauncher.data.HardwareId.usableMac(it) != null }
    }

    private fun onlineState() = com.sharkaawy.carlauncher.shared.OnlineState.fromJson(prefs.onlineState)

    private fun computeTheme(): com.sharkaawy.carlauncher.data.ThemeStatus {
        val now = System.currentTimeMillis()
        if (com.sharkaawy.carlauncher.data.OWNER_PUBLIC_KEY.isNotBlank() && prefs.trialStartMs == 0L) prefs.trialStartMs = now
        var online = onlineState()
        // The latest time ever seen is kept, so winding the clock back cannot give a licence's days back.
        if (now > online.maxSeenMs) { online = online.copy(maxSeenMs = now); prefs.onlineState = online.toJson() }
        return com.sharkaawy.carlauncher.data.ThemeAccess.status(
            com.sharkaawy.carlauncher.data.OWNER_PUBLIC_KEY, runCatching { licenseFile.takeIf { it.isFile }?.readText() }.getOrNull(), deviceId, prefs.trialStartMs, now, online,
        )
    }

    private fun versionCodeNow(): Int = runCatching {
        val i = app.packageManager.getPackageInfo(app.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) i.longVersionCode.toInt() else @Suppress("DEPRECATION") i.versionCode
    }.getOrDefault(0)

    /** The server address: the one the server announced (a move to another domain) or the built-in one. */
    private fun onlineBase(): String = onlineState().base.takeIf { it.isNotBlank() && !com.sharkaawy.carlauncher.shared.ServerBase.isBuiltIn(it) }
        ?: com.sharkaawy.carlauncher.shared.ServerBase.current

    /**
     * Asks the licence server how this unit's licence stands (at most once a day unless [force]). Silent on any failure: without an answer
     * nothing changes, so a unit that is offline for months keeps its theme. Only a reply signed by the server key is believed.
     */
    fun checkOnline(force: Boolean = false) {
        if (com.sharkaawy.carlauncher.data.SERVER_PUBLIC_KEY.isBlank() || com.sharkaawy.carlauncher.data.OWNER_PUBLIC_KEY.isBlank()) return
        if (!force && !com.sharkaawy.carlauncher.shared.OnlineCheck.due(onlineState(), System.currentTimeMillis())) return
        scope.launch { if (withContext(Dispatchers.IO) { checkOnlineBlocking() }) refreshTheme() }
    }

    /** The request itself (call off the main thread). True when a signed reply was received and stored. */
    private fun checkOnlineBlocking(): Boolean = runCatching {
        com.sharkaawy.carlauncher.shared.ServerBase.probe()   // the server's own domain, or the old address if that does not answer
        val serverKey = com.sharkaawy.carlauncher.data.SERVER_PUBLIC_KEY
        val lic = runCatching { licenseFile.takeIf { it.isFile }?.readText() }.getOrNull()
        val lid = lic?.let { com.sharkaawy.carlauncher.shared.License.verify(com.sharkaawy.carlauncher.data.OWNER_PUBLIC_KEY, it, deviceId)?.licenseId }.orEmpty()
        val nonce = com.sharkaawy.carlauncher.shared.OnlineCheck.newNonce()
        val body = com.sharkaawy.carlauncher.shared.OnlineCheck.requestBody(deviceId, nonce, versionCodeNow(), lid, profileSet().version)
        val c = java.net.URL(onlineBase() + "/api/check").openConnection() as java.net.HttpURLConnection
        try {
            c.connectTimeout = 8_000; c.readTimeout = 10_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("User-Agent", APP_USER_AGENT)
            c.outputStream.use { it.write(body.toByteArray()) }
            if (c.responseCode != 200) return@runCatching false
            val text = c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            val reply = com.sharkaawy.carlauncher.shared.OnlineCheck.parse(serverKey, text, deviceId, nonce) ?: return@runCatching false
            prefs.onlineState = com.sharkaawy.carlauncher.shared.OnlineCheck.apply(onlineState(), reply, System.currentTimeMillis()).toJson()
            _features.value = onlineState().features
            if ("live" !in _features.value) setLive(false)
            if ("rec" !in _features.value && _gearboxRecOn.value) recordGearbox(false)
            // The licence the owner made for this unit and put on the server: installed here by itself (it is checked against the owner's key and this unit's id).
            if (reply.license.isNotBlank() && reply.license.trim() != lic?.trim()) installLicense(reply.license)
            // newer car profiles (signed with the rest of the reply): kept and used from now on
            com.sharkaawy.carlauncher.shared.ProfileSet.parse(reply.profiles)?.let { set ->
                if (set.version > profileSet().version) { prefs.carProfiles = reply.profiles; refreshCarKind() }
            }
            true
        } finally { c.disconnect() }
    }.getOrDefault(false)

    private val _themeStatus = MutableStateFlow(computeTheme())
    val themeStatus: StateFlow<com.sharkaawy.carlauncher.data.ThemeStatus> = _themeStatus.asStateFlow()

    /**
     * True once the trial is over or the licence has ended (and its grace days are used up): the unit is not activated. Then only the speed,
     * the engine speed and the music player keep working; everything that rests on the OBD adapter (trips, faults, alerts, maintenance, fuel
     * and the other readings) stops until the unit is activated again.
     */
    val restricted: StateFlow<Boolean> = _themeStatus.map { it is com.sharkaawy.carlauncher.data.ThemeStatus.Locked }
        .stateIn(scope, SharingStarted.Eagerly, _themeStatus.value is com.sharkaawy.carlauncher.data.ThemeStatus.Locked)
    /** The speed and the readings the OBD-based services see: nothing at all while [restricted]. */
    private val serviceSpeed: StateFlow<Float?> = combine(speedKmh, restricted) { s, r -> if (r) null else s }.stateIn(scope, SharingStarted.Eagerly, null)
    private val serviceObd: StateFlow<com.sharkaawy.carlauncher.obd.ObdData> =
        combine(obd, restricted) { d, r -> if (r) com.sharkaawy.carlauncher.obd.ObdData() else d }.stateIn(scope, SharingStarted.Eagerly, com.sharkaawy.carlauncher.obd.ObdData())
    init {
        obdRepo.basicOnly = restricted.value
        scope.launch { restricted.collect { obdRepo.basicOnly = it } }
        // A trial or a licence can run out while the unit stays on: look again every few minutes.
        scope.launch { while (true) { kotlinx.coroutines.delay(10L * 60 * 1000); refreshTheme() } }
    }
    init {
        // On start, and then about once a day while the unit stays on; checkOnline does nothing before a day has passed.
        // A screen that is not activated (trial or locked) asks every hour, so a licence the owner puts in its account arrives soon.
        scope.launch {
            while (true) {
                val waiting = _themeStatus.value.let { it is com.sharkaawy.carlauncher.data.ThemeStatus.Trial || it is com.sharkaawy.carlauncher.data.ThemeStatus.Locked }
                checkOnline(force = waiting)
                kotlinx.coroutines.delay(if (waiting) 60L * 60 * 1000 else 6L * 60 * 60 * 1000)
            }
        }
    }
    /** The last crash report (see [CrashLog]), or null. */
    fun lastCrash(): String? = com.sharkaawy.carlauncher.data.CrashLog.read(java.io.File(app.filesDir, "crash.txt"))
    fun clearCrash() = com.sharkaawy.carlauncher.data.CrashLog.clear(java.io.File(app.filesDir, "crash.txt"))

    fun refreshTheme() { _themeStatus.value = computeTheme() }

    /** Grows when the notice was seen, and every hour (a day can pass into the next stage while the screen stays on). */
    private val _renewTick = MutableStateFlow(0)
    private val renewLoop = scope.launch { while (true) { kotlinx.coroutines.delay(3_600_000); _renewTick.value = _renewTick.value + 1 } }
    /** Days left on a yearly licence when the screen should say so now (30 and 7 days before the end, once each), else null. */
    val renewNotice: StateFlow<Int?> = combine(_themeStatus, _renewTick) { st, _ ->
        val lic = st as? com.sharkaawy.carlauncher.data.ThemeStatus.Licensed
        val now = System.currentTimeMillis()
        if (lic == null || lic.expiresMs <= 0L || lic.graceDaysLeft >= 0) null
        else if (com.sharkaawy.carlauncher.shared.RenewNotice.due(lic.expiresMs, now, prefs.renewTold) == 0) null
        else com.sharkaawy.carlauncher.shared.RenewNotice.daysLeft(lic.expiresMs, now)
    }.stateIn(scope, SharingStarted.Eagerly, null)
    fun renewNoticeSeen() {
        val lic = _themeStatus.value as? com.sharkaawy.carlauncher.data.ThemeStatus.Licensed ?: return
        prefs.renewTold = com.sharkaawy.carlauncher.shared.RenewNotice.mark(lic.expiresMs, com.sharkaawy.carlauncher.shared.RenewNotice.stage(lic.expiresMs, System.currentTimeMillis()))
        _renewTick.value = _renewTick.value + 1
    }

    /** Null when the licence was installed; otherwise "bad", "device" (made for another unit) or "nokey". */
    fun installLicense(text: String): String? {
        val key = com.sharkaawy.carlauncher.data.OWNER_PUBLIC_KEY
        val why = when {
            key.isBlank() -> "nokey"
            com.sharkaawy.carlauncher.shared.License.verify(key, text, deviceId) == null -> com.sharkaawy.carlauncher.data.ThemeAccess.refusal(key, text, deviceId)
            else -> null
        }
        if (why == null) { prefs.deviceSeed = deviceSeed; licenseFile.writeText(text.trim()); refreshTheme() }
        return why
    }

    fun removeLicense() { runCatching { licenseFile.delete() }; refreshTheme() }

    /**
     * Looks on the unit's storage and USB sticks for the licence file: carlauncher.license, or any *.license (chat apps rename a file they
     * receive, e.g. "carlauncher(1).license"). The first one that is valid for this unit is installed. Null when installed;
     * otherwise "missing" (no file) or why the last one was refused.
     */
    fun importLicenseFile(): String? {
        val roots = Storage.roots(java.io.File("/storage"), android.os.Environment.getExternalStorageDirectory())
        val files = roots.flatMap { r ->
            runCatching { r.listFiles { f -> f.isFile && f.name.endsWith(".license", ignoreCase = true) }?.toList().orEmpty() }.getOrDefault(emptyList())
        }.sortedBy { if (it.name.equals("carlauncher.license", ignoreCase = true)) 0 else 1 }
        if (files.isEmpty()) return "missing"
        var last = "bad"
        for (f in files) {
            val text = runCatching { f.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() && it.length <= 8192 } ?: continue
            val why = installLicense(text) ?: return null
            last = why
        }
        return last
    }

    private fun deviceStatus(): com.sharkaawy.carlauncher.shared.DeviceStatus {
        val st = themeStatus.value
        val (name, days) = when (st) {
            is com.sharkaawy.carlauncher.data.ThemeStatus.Open -> com.sharkaawy.carlauncher.shared.DeviceStatus.OPEN to 0
            is com.sharkaawy.carlauncher.data.ThemeStatus.Licensed -> com.sharkaawy.carlauncher.shared.DeviceStatus.LICENSED to 0
            is com.sharkaawy.carlauncher.data.ThemeStatus.Trial -> com.sharkaawy.carlauncher.shared.DeviceStatus.TRIAL to st.daysLeft
            is com.sharkaawy.carlauncher.data.ThemeStatus.Locked -> com.sharkaawy.carlauncher.shared.DeviceStatus.LOCKED to 0
        }
        val lic = st as? com.sharkaawy.carlauncher.data.ThemeStatus.Licensed
        return com.sharkaawy.carlauncher.shared.DeviceStatus(
            deviceId, name, days, com.sharkaawy.carlauncher.shared.License.fingerprint(com.sharkaawy.carlauncher.data.OWNER_PUBLIC_KEY),
            expiresMs = lic?.expiresMs ?: 0, graceDaysLeft = lic?.graceDaysLeft ?: -1, graceReason = lic?.graceReason.orEmpty(),
        )
    }

    private val _receiverAlways = MutableStateFlow(prefs.receiverAlways)
    /** Keep listening for the phone app for as long as the launcher runs (it still needs a Wi-Fi network). */
    val receiverAlways: StateFlow<Boolean> = _receiverAlways.asStateFlow()
    fun setReceiverAlways(on: Boolean) {
        prefs.receiverAlways = on; _receiverAlways.value = on
        if (on) phoneReceiver.start() else phoneReceiver.stop()
    }

    /** Package name and signing-certificate SHA-1 of this app, as Google's "Android apps" key restriction wants them. */
    val appIdentity: Pair<String, String> by lazy {
        val sha1 = runCatching {
            @Suppress("DEPRECATION")
            val signature = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
            java.security.MessageDigest.getInstance("SHA-1").digest(signature!!.toByteArray()).joinToString("") { "%02X".format(it) }
        }.getOrNull()
        app.packageName to (sha1 ?: "")
    }

    private val _youtubeHistory = MutableStateFlow(prefs.youtubeHistory)
    val youtubeHistory: StateFlow<List<String>> = _youtubeHistory.asStateFlow()
    fun rememberSearch(query: String) {
        val list = (listOf(query.trim()) + _youtubeHistory.value.filterNot { it.equals(query.trim(), true) }).filter { it.isNotEmpty() }.take(8)
        prefs.youtubeHistory = list
        _youtubeHistory.value = list
    }

    private val _blockVideoMoving = MutableStateFlow(prefs.blockVideoWhileMoving)
    val blockVideoMoving: StateFlow<Boolean> = _blockVideoMoving.asStateFlow()
    fun setBlockVideoMoving(on: Boolean) { prefs.blockVideoWhileMoving = on; _blockVideoMoving.value = on }

    /** The song stops when a video starts, so the two do not play over each other. */
    fun pauseForVideo() { if (media.value.playing) mediaToggle() }

    // ---- Diagnostics (fault codes and everything else the car will tell) ----
    private val _scan = MutableStateFlow<ScanState>(ScanState.Idle)
    val scan: StateFlow<ScanState> = _scan.asStateFlow()

    private val scanStore: ScanStorage = ScanDbStorage(app)
    private val _scanHistory = MutableStateFlow(scanStore.load())
    /** Every scan made, newest first, so one can be compared with the last. */
    val scanHistory: StateFlow<List<SavedScan>> = _scanHistory.asStateFlow()
    fun deleteScan(id: Long) { _scanHistory.value = _scanHistory.value.filter { it.id != id }.also(scanStore::save) }

    /** Writes plain text (a report) to the document the user picked. */
    fun exportText(uri: android.net.Uri, text: String): Boolean = runCatching {
        app.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
    }.getOrDefault(false)

    /** Writes a scan as a text report to the document the user picked. */
    fun exportScan(uri: android.net.Uri, scan: SavedScan): Boolean = runCatching {
        val text = scanToText(scan.data, scan.id, Locale.getDefault().language == "ar")
        app.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
    }.getOrDefault(false)

    /** Runs the full scan over the live OBD connection. */
    fun runScan() = scanJob(justCleared = false) { }

    /** Clears the codes (and turns the lamp off), then scans again so the screen shows what the car says now. */
    fun clearFaults() = scanJob(justCleared = true) { client ->
        if (!client.clearDtcs()) throw IOException("The car did not confirm clearing the codes")
    }

    private fun scanJob(justCleared: Boolean, first: (Elm327) -> Unit) {
        if (_scan.value is ScanState.Busy || restricted.value) return
        _scan.value = ScanState.Busy(SCAN_STEP_CODES)
        scope.launch {
            _scan.value = try {
                val data = withTimeout(120_000) { obdRepo.withClient { client -> first(client); client.fullScan { _scan.value = ScanState.Busy(it) } } }
                val now = System.currentTimeMillis()
                _scanHistory.value = (listOf(SavedScan(now, data)) + _scanHistory.value).take(ScanStore.MAX).also(scanStore::save)
                learnVin(data.vin)
                ScanState.Done(data, justCleared, now)
            } catch (e: Exception) {
                ScanState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    // ---- The gearbox ----
    private val gearFinder = com.sharkaawy.carlauncher.shared.GearEstimator().also { it.load(prefs.gearBins); it.gears = prefs.gearCount }
    private val _gearCount = MutableStateFlow(prefs.gearCount)
    /** How many forward gears the gearbox has (the gear finder places the ones it has not learnt by it). */
    val gearCount: StateFlow<Int> = _gearCount.asStateFlow()
    fun setGearCount(n: Int) { val c = n.coerceIn(4, 10); prefs.gearCount = c; gearFinder.gears = c; _gearCount.value = c }
    private val _gear = MutableStateFlow<Int?>(null)
    /** The gear in use, worked out from engine and road speed; null when not sure. */
    val gear: StateFlow<Int?> = _gear.asStateFlow()
    private var gearSavedAt = 0L
    private val gearChooser = com.sharkaawy.carlauncher.shared.GearChooser()
    private fun watchGear() = scope.launch {
        var lastRpm: Float? = null; var lastKmh: Float? = null; var shownAt = 0L
        obd.collect { d ->
            val rpm = d.rpm; val kmh = d.speed
            // the data changes whenever any reading does: learn only from a new engine or road speed, not the same pair again
            if (rpm != null && kmh != null && (rpm != lastRpm || kmh != lastKmh)) { gearFinder.add(rpm, kmh); lastRpm = rpm; lastKmh = kmh }
            // worked out from the speeds (quick to follow a shift); the gearbox computer's own gear when that gives none
            val t = System.currentTimeMillis()
            val g = gearChooser.choose(gearFinder.gear(rpm, kmh), d.gearboxGear.takeIf { (kmh ?: 0f) >= 3f }, t)
            // the two speeds are read a moment apart: a short doubt while accelerating keeps the gear shown instead of flickering
            if (g != null) { _gear.value = g; shownAt = t }
            else if ((kmh ?: 0f) < 5f || t - shownAt > 1500) _gear.value = null
            val now = System.currentTimeMillis()
            if (now - gearSavedAt > 60_000) { gearSavedAt = now; prefs.gearBins = gearFinder.save() }
        }
    }
    init { watchGear() }
    private val _gearbox = MutableStateFlow<String?>(null)
    /** The raw answers of the gearbox computer, from the last "read the gearbox". */
    val gearbox: StateFlow<String?> = _gearbox.asStateFlow()
    private val _gearboxBusy = MutableStateFlow(false)
    val gearboxBusy: StateFlow<Boolean> = _gearboxBusy.asStateFlow()
    private val _gearboxProgress = MutableStateFlow(0)
    /** How far the gearbox reading is, 0..100. */
    val gearboxProgress: StateFlow<Int> = _gearboxProgress.asStateFlow()
    // A recording of the gearbox computer while driving, to find which bytes are the gear, the speeds and the fluid temperature.
    private val gearboxSamples = java.util.Collections.synchronizedList(ArrayList<com.sharkaawy.carlauncher.shared.GearboxSample>())
    private val _gearboxRec = MutableStateFlow(0)
    /** Readings in the recording; -1 while not recording and none kept. */
    val gearboxRecCount: StateFlow<Int> = _gearboxRec.asStateFlow()
    private val _gearboxRecOn = MutableStateFlow(false)
    val gearboxRecOn: StateFlow<Boolean> = _gearboxRecOn.asStateFlow()
    private val _gearboxFindings = MutableStateFlow("")
    val gearboxFindings: StateFlow<String> = _gearboxFindings.asStateFlow()
    private var gearboxRecJob: kotlinx.coroutines.Job? = null
    fun recordGearbox(on: Boolean) {
        gearboxRecJob?.cancel(); gearboxRecJob = null
        _gearboxRecOn.value = on
        if (!on) { updateGearboxFindings(save = true); return }
        gearboxSamples.clear(); _gearboxRec.value = 0; _gearboxFindings.value = ""
        gearboxRecJob = scope.launch {
            val started = System.currentTimeMillis()
            // which standard readings the engine computer has (asked once)
            val pids = livePids()
            while (_gearboxRecOn.value && System.currentTimeMillis() - started < 60 * 60_000L) {
                runCatching {
                    val raw = withTimeout(30_000) { obdRepo.withClient { it.readEverything(pids, recordGroups()) } }
                    val blocks = raw.mapNotNull { (key, r) ->
                        val header = when { key.startsWith("G") -> "7E1"; key.startsWith("E") || key.startsWith("P") -> "7E0"; else -> key.substringBefore(':') }
                        val req = when { key.startsWith("P") -> "01" + key.drop(1); ':' in key -> key.substringAfter(':'); else -> key.drop(1) }
                        val rx = String.format(java.util.Locale.US, "%03X", (header.toIntOrNull(16) ?: 0x7E0) + 8)
                        val p = com.sharkaawy.carlauncher.shared.IsoTp.payload(r, rx) ?: return@mapNotNull null
                        val n = req.length / 2
                        val ok = p.size > n && p[0] == (req.take(2).toIntOrNull(16) ?: 0) + 0x40
                        if (ok) key to p.copyOfRange(n, p.size) else null
                    }.toMap()
                    if (blocks.isNotEmpty()) {
                        val d = obd.value
                        gearboxSamples += com.sharkaawy.carlauncher.shared.GearboxSample(System.currentTimeMillis(), d.rpm, d.speed, d.coolant, _gear.value, blocks)
                        _gearboxRec.value = gearboxSamples.size
                        if (gearboxSamples.size % 15 == 0) updateGearboxFindings()
                    }
                }
                kotlinx.coroutines.delay(1000)
            }
            _gearboxRecOn.value = false
            updateGearboxFindings(save = true)
        }
    }
    /** The standard readings the engine computer says it has (asked once per connection, then kept). */
    @Volatile private var livePidsCache: List<Int>? = null
    private suspend fun livePids(): List<Int> = livePidsCache ?: runCatching {
        val raw = withTimeout(20_000) { obdRepo.withClient { it.supportedPidsRaw() } }
        val maps = raw.mapNotNull { (base, r) -> com.sharkaawy.carlauncher.shared.IsoTp.payload(r, "7E8")?.takeIf { it.size >= 6 && it[0] == 0x41 && it[1] == base }?.let { base to it.copyOfRange(2, it.size) } }.toMap()
        com.sharkaawy.carlauncher.shared.PidSupport.live(com.sharkaawy.carlauncher.shared.PidSupport.supported(maps))
    }.getOrDefault(emptyList()).also { if (it.isNotEmpty()) livePidsCache = it }

    /** The extra tools the owner switched on for this screen (told in the server's signed reply): "live" readings, "rec" probe and recording. */
    private val _features = MutableStateFlow(onlineState().features)
    /** A tool shows only on an activated screen in good standing: never in the free trial, without a licence or once it has run out. */
    private fun toolAllowed(name: String) = kotlinx.coroutines.flow.combine(_features, _themeStatus) { f, t ->
        name in f && t is com.sharkaawy.carlauncher.data.ThemeStatus.Licensed && t.graceDaysLeft < 0
    }.stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, false)
    /** Opening the faults page asks the server again when the last answer is over an hour old, so a tool the owner just switched shows soon. */
    fun refreshToolsIfStale() { if (System.currentTimeMillis() - onlineState().checkedMs > 60 * 60_000L) checkOnline(force = true) }
    val liveAllowed: StateFlow<Boolean> = toolAllowed("live")
    val recAllowed: StateFlow<Boolean> = toolAllowed("rec")

    // ---- live readings: every sensor the engine and gearbox computers give, read over and over while the page is open ----
    data class LiveState(
        val on: Boolean = false,
        /** Still asking which readings the car has. */
        val starting: Boolean = false,
        val readings: List<com.sharkaawy.carlauncher.obd.PidReading> = emptyList(),
        val gearbox: com.sharkaawy.carlauncher.shared.GearboxLive? = null,
        /** Engine oil temperature from the engine computer's own block (cars without the standard reading), °C. */
        val oilC: Float? = null,
        val updatedMs: Long = 0L,
        /** How long one full round took, in ms (how fresh each value is). */
        val roundMs: Long = 0L,
        val failed: Boolean = false,
    )
    private val _live = MutableStateFlow(LiveState())
    val live: StateFlow<LiveState> = _live.asStateFlow()
    private var liveJob: kotlinx.coroutines.Job? = null

    fun setLive(on: Boolean) {
        liveJob?.cancel(); liveJob = null
        if (!on) { _live.value = LiveState(); return }
        _live.value = LiveState(on = true, starting = true)
        liveJob = scope.launch {
            // 0x2F (fuel level): this car always answers 100%, so it would only mislead
            val all = livePids().filter { com.sharkaawy.carlauncher.obd.PidTable.byPid(it) != null && it != 0x2F }
            if (all.isEmpty()) { _live.value = LiveState(on = true, failed = true); return@launch }
            // what hardly changes (counters, the standard…) is read every 10th round only
            val slow = all.filter { com.sharkaawy.carlauncher.obd.PidTable.byPid(it)?.group == com.sharkaawy.carlauncher.obd.ReadingGroup.VEHICLE || it == 0x03 || it == 0x33 }.toSet()
            val kept = LinkedHashMap<Int, com.sharkaawy.carlauncher.obd.PidReading>()
            var gearbox: com.sharkaawy.carlauncher.shared.GearboxLive? = null
            var oilC: Float? = null
            // the car's own readings from its profile; a block that does not answer as expected is left alone after three tries
            val prof = obdRepo.profile
            val engineBlocks = prof?.blocks.orEmpty().filter { it.header == "7E0" && it.session.isEmpty() }
            val otherBlocks = prof?.blocks.orEmpty() - engineBlocks.toSet()
            val blockMisses = HashMap<String, Int>()
            fun std(pid: Int) = kept[pid]?.value?.toFloat()
            fun use(m: Map<String, Float>) {
                m["oil"]?.let { oilC = it }
                com.sharkaawy.carlauncher.shared.GearboxLive.fromFields(m)?.let { gearbox = it }
            }
            // the readings that move with the pedal are read every pass; temperatures, voltage and trims every few passes
            val fast = all.filter { it in FAST_LIVE_PIDS }.toSet()
            val order = com.sharkaawy.carlauncher.obd.PidTable.all.map { it.pid }
            var multiOk = true // several readings per request ("010C0D…"), until the car shows it does not answer that way
            var multiMiss = 0
            var countOk = true // "010C1": the adapter returns as soon as the one answer is in, instead of waiting for more
            var pass = 0
            fun keep(pid: Int, r: String?) {
                val spec = com.sharkaawy.carlauncher.obd.PidTable.byPid(pid) ?: return
                val p = r?.let { com.sharkaawy.carlauncher.shared.IsoTp.payload(it, "7E8") } ?: return
                if (p.size >= 2 + spec.bytes && p[0] == 0x41 && p[1] == pid) kept[pid] = com.sharkaawy.carlauncher.obd.PidReading(spec, p.copyOfRange(2, 2 + spec.bytes))
            }
            fun publish(ms: Long) {
                _live.value = LiveState(on = true, readings = kept.values.sortedBy { order.indexOf(it.spec.pid) }, gearbox = gearbox, oilC = oilC,
                    updatedMs = System.currentTimeMillis(), roundMs = ms, failed = kept.isEmpty())
            }
            while (true) {
                // one turn with the adapter of about 2.5 s, publishing after every pass, then the dashboard's own readings get their turn
                val ok = runCatching {
                    withTimeout(30_000) {
                        obdRepo.withClient { c ->
                            val until = System.currentTimeMillis() + LIVE_TURN_MS
                            c.engineSession { ask ->
                                do {
                                    val t0 = System.currentTimeMillis()
                                    val list = when {
                                        pass % 20 == 0 -> all
                                        pass % 5 == 0 -> all.filter { it !in slow }
                                        else -> fast.toList()
                                    }
                                    // up to six readings per request; a car that does not answer that way is asked one by one from then on
                                    val left = list.toMutableList()
                                    if (multiOk) for (group in list.chunked(com.sharkaawy.carlauncher.shared.MultiPid.MAX)) {
                                        if (group.size < 2) break
                                        val got = ask(com.sharkaawy.carlauncher.shared.MultiPid.request(group))
                                            ?.let { com.sharkaawy.carlauncher.shared.IsoTp.payload(it, "7E8") }
                                            ?.let { p -> com.sharkaawy.carlauncher.shared.MultiPid.split(p) { com.sharkaawy.carlauncher.obd.PidTable.byPid(it)?.bytes } }
                                        if (got == null) { multiMiss++; if (multiMiss >= 2) multiOk = false; break }
                                        multiMiss = 0
                                        for ((pid, data) in got) {
                                            val spec = com.sharkaawy.carlauncher.obd.PidTable.byPid(pid) ?: continue
                                            if (pid in group) { kept[pid] = com.sharkaawy.carlauncher.obd.PidReading(spec, data); left.remove(pid) }
                                        }
                                        // a reading the car left out of a group answer is simply asked alone below
                                    }
                                    for (pid in left) {
                                        val code = String.format(java.util.Locale.US, "01%02X", pid)
                                        var r = ask(if (countOk) code + "1" else code)
                                        if (countOk && r != null && r.trim() == "?") { countOk = false; r = ask(code) }
                                        keep(pid, r)
                                    }
                                    for (b in engineBlocks) {
                                        val key = b.header + b.request
                                        if ((blockMisses[key] ?: 0) >= 3 || pass % b.every != 0) continue
                                        val m = ask(b.request)?.let { com.sharkaawy.carlauncher.shared.IsoTp.payload(it, b.rx) }?.let { b.data(it) }?.let { b.decode(it, ::std) }
                                        if (m != null) { use(m); blockMisses[key] = 0 } else blockMisses[key] = (blockMisses[key] ?: 0) + 1
                                    }
                                    publish(System.currentTimeMillis() - t0)
                                    pass++
                                } while (System.currentTimeMillis() < until)
                            }
                            // the other computers (the gearbox) once per turn: they need their own header and session
                            for (b in otherBlocks) {
                                val key = b.header + b.request
                                if ((blockMisses[key] ?: 0) >= 3) continue
                                val m = c.readBlocks(b.header, b.session, listOf(b.request))[b.request]
                                    ?.let { com.sharkaawy.carlauncher.shared.IsoTp.payload(it, b.rx) }?.let { b.data(it) }?.let { b.decode(it, ::std) }
                                if (m != null) { use(m); blockMisses[key] = 0 } else blockMisses[key] = (blockMisses[key] ?: 0) + 1
                            }
                            if (otherBlocks.isNotEmpty()) publish(_live.value.roundMs)
                        }
                    }
                }.isSuccess
                if (!ok) _live.value = _live.value.copy(starting = false, failed = kept.isEmpty())
                // a short breath so the dashboard's own readings keep flowing between turns
                kotlinx.coroutines.delay(if (ok) 50 else 1000)
            }
        }
    }

    private fun updateGearboxFindings(save: Boolean = false) = scope.launch(kotlinx.coroutines.Dispatchers.Default) {
        val list = synchronized(gearboxSamples) { gearboxSamples.toList() }
        val (found, unknown) = com.sharkaawy.carlauncher.shared.BlockMatcher.match(list)
        gearboxMatches = found.joinToString("\n") { "${it.where} ~ ${it.pid}  r=${String.format(java.util.Locale.US, "%.2f", it.r)}  ${it.range}" } +
            "\n\nchanging, not matched:\n" + unknown.joinToString("\n")
        val samplesNote = "${found.size} matched · ${unknown.size} still unknown"
        _gearboxFindings.value = samplesNote
        if (save) recordingCsv()?.let { saveLog("recording", "csv", it) }
    }
    /** What the matching found, for the recording file. */
    private var gearboxMatches = ""
    /** The recording as a table (one line per reading) for the phone. */
    fun sendGearboxRecordingToPhone(): Boolean = recordingCsv()?.let { queueText("car-recording.csv", it) } ?: false
    private fun recordingCsv(): String? {
        val list = synchronized(gearboxSamples) { gearboxSamples.toList() }
        if (list.isEmpty()) return null
        val ids = list.flatMap { it.blocks.keys }.distinct().sorted()
        val sb = StringBuilder("seconds,rpm,kmh,coolant,gear," + ids.joinToString(",") + "\n")
        val t0 = list[0].ms
        for (x in list) {
            sb.append((x.ms - t0) / 1000).append(',').append(x.rpm?.toInt() ?: "").append(',').append(x.kmh?.toInt() ?: "").append(',')
                .append(x.coolant?.toInt() ?: "").append(',').append(x.gear ?: "")
            for (id in ids) sb.append(',').append(x.blocks[id]?.joinToString(" ") { String.format(java.util.Locale.US, "%02X", it) } ?: "")
            sb.append('\n')
        }
        sb.append("\n").append(_gearboxFindings.value).append("\n\n").append(gearboxMatches).append('\n')
        return sb.toString()
    }

    // ---- Which car this is: the make and year (from the VIN, or chosen in Settings) pick how its own readings are read ----
    data class CarKind(val autoMake: String, val autoYear: Int, val make: String, val year: Int, val profile: com.sharkaawy.carlauncher.shared.CarProfile?)
    private fun profileSet(): com.sharkaawy.carlauncher.shared.ProfileSet {
        val builtin = com.sharkaawy.carlauncher.shared.ProfileSet.BUILTIN
        val server = com.sharkaawy.carlauncher.shared.ProfileSet.parse(prefs.carProfiles)
        return if (server != null && server.version > builtin.version) server else builtin
    }
    private fun computeCarKind(): CarKind {
        val make = prefs.carMake.ifEmpty { prefs.autoMake }
        val year = prefs.carYear.takeIf { it > 0 } ?: prefs.autoYear
        return CarKind(prefs.autoMake, prefs.autoYear, prefs.carMake, prefs.carYear, profileSet().pick(make.ifEmpty { null }, year.takeIf { it > 0 }))
    }
    private val _carKind = MutableStateFlow(computeCarKind())
    val carKind: StateFlow<CarKind> = _carKind.asStateFlow()
    private fun refreshCarKind() { _carKind.value = computeCarKind(); obdRepo.profile = _carKind.value.profile }
    init { obdRepo.profile = _carKind.value.profile }
    /** [make] "" for automatic; [year] 0 for automatic. */
    fun setCarKind(make: String, year: Int) { prefs.carMake = make; prefs.carYear = year; refreshCarKind() }
    /** The make and year from a VIN; the VIN itself is not kept. */
    private fun learnVin(vin: String?) {
        val make = com.sharkaawy.carlauncher.shared.Vin.make(vin)
        val year = com.sharkaawy.carlauncher.shared.Vin.year(vin, java.util.Calendar.getInstance().get(java.util.Calendar.YEAR))
        if (vin.isNullOrBlank()) return
        prefs.autoMake = make ?: "other"; prefs.autoYear = year ?: 0
        refreshCarKind()
    }
    @Volatile private var vinAsked = false
    init {
        // the first time the adapter is connected, the VIN is asked once (when no full scan has found it yet)
        scope.launch {
            obdStatus.collect { s ->
                if (s == ObdStatus.Connected && prefs.autoMake.isEmpty() && !vinAsked) {
                    vinAsked = true
                    kotlinx.coroutines.delay(5_000)
                    runCatching { withTimeout(20_000) { obdRepo.withClient { it.readVin() } } }.getOrNull()?.let { learnVin(it) }
                }
            }
        }
    }
    /** What the recording tool asks while driving: this car's profile, or every profile's list when the make is not known. */
    private fun recordGroups(): List<com.sharkaawy.carlauncher.shared.RecordGroup> =
        _carKind.value.profile?.record ?: profileSet().profiles.flatMap { it.record }
            .groupBy { it.header to it.session }.map { (k, v) -> com.sharkaawy.carlauncher.shared.RecordGroup(k.first, k.second, v.flatMap { it.requests }.distinct()) }

    // ---- Saved gearbox readings and drive recordings (kept on the unit, sent to the phone any time) ----
    data class SavedLog(val name: String, val recording: Boolean, val ms: Long, val bytes: Long, val rows: Int)
    private val logsDir = java.io.File(app.filesDir, "obd-logs")
    private fun listLogs(): List<SavedLog> = (logsDir.listFiles() ?: emptyArray()).filter { it.isFile }.map { f ->
        val rec = f.name.startsWith("recording")
        val rows = if (rec) runCatching { f.bufferedReader().useLines { l -> l.drop(1).takeWhile { it.isNotBlank() }.count() } }.getOrDefault(0) else 0
        SavedLog(f.name, rec, f.lastModified(), f.length(), rows)
    }.sortedByDescending { it.ms }
    private val _logs = MutableStateFlow<List<SavedLog>>(emptyList())
    /** Every saved gearbox reading and recording, newest first. */
    val obdLogs: StateFlow<List<SavedLog>> = _logs.asStateFlow()
    init { scope.launch(Dispatchers.IO) { _logs.value = listLogs() } }
    private fun saveLog(prefix: String, ext: String, text: String) = scope.launch(Dispatchers.IO) {
        logsDir.mkdirs()
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        runCatching { java.io.File(logsDir, "$prefix-$stamp.$ext").writeText(text) }
        // the newest 40 are kept
        listLogs().drop(40).forEach { java.io.File(logsDir, it.name).delete() }
        _logs.value = listLogs()
    }
    fun readLog(name: String): String? = runCatching { java.io.File(logsDir, java.io.File(name).name).readText() }.getOrNull()
    fun sendLogToPhone(name: String): Boolean = readLog(name)?.let { queueText(name, it) } ?: false
    fun deleteLog(name: String) { java.io.File(logsDir, java.io.File(name).name).delete(); _logs.value = listLogs() }

    /** Puts the last gearbox reading in the outbox for the phone. */
    fun sendGearboxToPhone(): Boolean = _gearbox.value?.let { queueText("gearbox-reading.txt", it) } ?: false
    fun probeGearbox() {
        if (_gearboxBusy.value || _scan.value is ScanState.Busy) return
        _gearboxBusy.value = true
        _gearboxProgress.value = 0
        scope.launch {
            _gearbox.value = try {
                val raw = withTimeout(900_000) { obdRepo.withClient { it.probeGearbox { d, t -> _gearboxProgress.value = d * 100 / t } } }
                val learnt = gearFinder.table().withIndex().joinToString(" · ") { (i, g) -> "D${i + 1} " + String.format(java.util.Locale.US, "%.1f", g.first) + if (g.second) "" else "*" }
                (raw + "learnt rpm/kmh → " + learnt.ifEmpty { "-" } + "\n").also { saveLog("gearbox", "txt", it) }
            } catch (e: Exception) { "Failed: " + (e.message ?: e.javaClass.simpleName) }
            _gearboxBusy.value = false
        }
    }

    // ---- Apps ----
    private val appsRepo = AppsRepository(app)
    val apps = appsRepo.apps
    fun refreshApps() { scope.launch { appsRepo.refresh() } }
    fun launchApp(app: AppEntry) = appsRepo.launch(app)

    // ---- Managing other apps ----
    private val appControl = AppControl(app)
    private val _managedApps = MutableStateFlow<List<ManagedApp>>(emptyList())
    val managedApps: StateFlow<List<ManagedApp>> = _managedApps.asStateFlow()
    private val _memory = MutableStateFlow(appControl.memory())
    val memory: StateFlow<MemoryState> = _memory.asStateFlow()
    private val _keepClosed = MutableStateFlow(AppRules.decode(prefs.keepClosed))
    /** Apps that are closed again every couple of minutes (and at start-up), so they stay out of the way. */
    val keepClosed: StateFlow<Set<String>> = _keepClosed.asStateFlow()
    private val _cleanNote = MutableStateFlow<String?>(null)
    /** The result of the last clean, in words, for the screen. */
    val cleanNote: StateFlow<String?> = _cleanNote.asStateFlow()

    fun refreshManaged() {
        scope.launch {
            _managedApps.value = withContext(Dispatchers.IO) { runCatching { appControl.installed() }.getOrDefault(emptyList()) }
            _memory.value = appControl.memory()
        }
    }

    fun closeApp(pkg: String) {
        appControl.close(pkg)
        scope.launch { delay(700); refreshManaged() }
    }

    fun openAppInfo(pkg: String) = appControl.openInfo(pkg)

    fun toggleKeepClosed(pkg: String) {
        val next = if (pkg in _keepClosed.value) _keepClosed.value - pkg else _keepClosed.value + pkg
        prefs.keepClosed = AppRules.encode(next)
        _keepClosed.value = next
        if (pkg in next) { appControl.close(pkg); setNeverClose(pkg, false) } // asking for both would contradict itself
    }

    private val _neverClose = MutableStateFlow(AppRules.decode(prefs.neverClose))
    /** Apps no clean (manual or automatic) may close. */
    val neverClose: StateFlow<Set<String>> = _neverClose.asStateFlow()

    fun toggleNeverClose(pkg: String) {
        val protect = pkg !in _neverClose.value
        setNeverClose(pkg, protect)
        if (protect && pkg in _keepClosed.value) toggleKeepClosed(pkg)
    }

    private fun setNeverClose(pkg: String, on: Boolean) {
        val next = if (on) _neverClose.value + pkg else _neverClose.value - pkg
        if (next == _neverClose.value) return
        prefs.neverClose = AppRules.encode(next)
        _neverClose.value = next
    }

    private val _autoClean = MutableStateFlow(prefs.autoCleanMemory)
    /** Whether low memory closes background apps by itself. */
    val autoClean: StateFlow<Boolean> = _autoClean.asStateFlow()
    fun setAutoClean(on: Boolean) { prefs.autoCleanMemory = on; _autoClean.value = on }
    private val _autoCleanMb = MutableStateFlow(prefs.autoCleanMb)
    val autoCleanMb: StateFlow<Int> = _autoCleanMb.asStateFlow()
    fun setAutoCleanMb(v: Int) { val c = v.coerceIn(100, 600); prefs.autoCleanMb = c; _autoCleanMb.value = c }
    private var lastAutoClean = 0L

    init {
        scope.launch {
            delay(30_000)
            while (true) {
                val free = appControl.memory().freeMb
                _memory.value = appControl.memory()
                if (_autoClean.value && AppRules.memoryLow(free, _autoCleanMb.value, lastAutoClean, System.currentTimeMillis())) {
                    lastAutoClean = System.currentTimeMillis()
                    cleanMemory()
                }
                delay(30_000)
            }
        }
    }

    /** Closes the apps in "keep closed". Cheap; called on a timer, at start-up and when the screen comes on. */
    fun enforceClosed() {
        val targets = AppRules.keepClosedTargets(_keepClosed.value, appControl.protectedPackages())
        for (p in targets) appControl.close(p)
    }

    /** Closes every user app that may be running in the background and reports how much memory came free. */
    fun cleanMemory() {
        scope.launch {
            val before = appControl.memory().freeMb
            val apps = withContext(Dispatchers.IO) { runCatching { appControl.installed() }.getOrDefault(emptyList()) }
            val targets = AppRules.cleanTargets(apps, appControl.protectedPackages() + _neverClose.value)
            for (p in targets) appControl.close(p)
            delay(1200) // the system takes a moment to give the memory back
            val after = appControl.memory()
            _memory.value = after
            _cleanNote.value = app.getString(R.string.manage_cleaned, targets.size, (after.freeMb - before).coerceAtLeast(0))
            _managedApps.value = withContext(Dispatchers.IO) { runCatching { appControl.installed() }.getOrDefault(emptyList()) }
        }
    }

    /** Clears this app's cache, then offers the system's cleaner for the other apps' caches. */
    fun clearCaches() {
        val freed = appControl.clearOwnCache()
        _cleanNote.value = app.getString(R.string.manage_cache_cleared, freed / 1_048_576L)
        appControl.openSystemCacheCleaner()
    }

    init {
        scope.launch {
            delay(8_000)
            while (true) { runCatching { enforceClosed() }; delay(120_000) }
        }
    }

    private val _radioAppKey = MutableStateFlow(prefs.radioAppKey)
    /** The app chosen for the Radio button ("package/activity"); empty = found automatically. */
    val radioAppKey: StateFlow<String> = _radioAppKey.asStateFlow()
    fun setRadioApp(key: String) { prefs.radioAppKey = key; _radioAppKey.value = key }

    /** The radio is the head unit's own app, so the Radio button just opens it. False if the unit has none. */
    fun openRadioApp(): Boolean {
        val chosen = _radioAppKey.value.takeIf { it.isNotEmpty() }?.let { k -> apps.value.firstOrNull { it.key == k } }
        val radioApp = chosen ?: apps.value.preferredRadioApp() ?: return false
        launchApp(radioApp)
        return true
    }

    // ---- Street map under the live map ----
    val tileStore = com.sharkaawy.carlauncher.data.TileStore(app)
    private val _mapTiles = MutableStateFlow(prefs.mapTiles)
    val mapTiles: StateFlow<Boolean> = _mapTiles.asStateFlow()
    fun setMapTiles(on: Boolean) { prefs.mapTiles = on; _mapTiles.value = on }

    /** What the offline-area download is doing: tiles done, tiles in all (0 = nothing running), and the stored size. */
    data class TileJob(val done: Int = 0, val total: Int = 0, val storedTiles: Int = 0, val storedMb: Long = 0, val noFix: Boolean = false, val tooBig: Boolean = false)
    private val _tileJob = MutableStateFlow(TileJob())
    val tileJob: StateFlow<TileJob> = _tileJob.asStateFlow()
    private var tileJobRunning: kotlinx.coroutines.Job? = null

    fun refreshTileUsage() {
        scope.launch(Dispatchers.IO) { val (n, mb) = tileStore.usage(); _tileJob.update { it.copy(storedTiles = n, storedMb = mb) } }
    }

    /** Keeps the street map of the area around the car on the unit, so it shows with no internet. */
    fun downloadMapArea(radiusKm: Int) {
        val here = track.value.points.lastOrNull()
        if (here == null) { _tileJob.update { it.copy(noFix = true, tooBig = false) }; return }
        val tiles = com.sharkaawy.carlauncher.data.TileStore.tilesFor(here.lat, here.lon, radiusKm * 1000.0)
        if (tiles.size > com.sharkaawy.carlauncher.data.TileStore.MAX_TILES) { _tileJob.update { it.copy(tooBig = true, noFix = false) }; return }
        tileJobRunning?.cancel()
        tileJobRunning = scope.launch(Dispatchers.IO) {
            _tileJob.update { it.copy(done = 0, total = tiles.size, noFix = false, tooBig = false) }
            tiles.forEachIndexed { i, (z, x, y) ->
                ensureActive()
                tileStore.download(z, x, y)
                if (i % 10 == 0 || i == tiles.lastIndex) _tileJob.update { it.copy(done = i + 1) }
            }
            val (n, mb) = tileStore.usage()
            _tileJob.update { it.copy(total = 0, done = 0, storedTiles = n, storedMb = mb) }
        }
    }

    fun cancelMapDownload() { tileJobRunning?.cancel(); _tileJob.update { it.copy(total = 0, done = 0) } }
    fun clearMapTiles() { scope.launch(Dispatchers.IO) { tileStore.clear(); _tileJob.update { it.copy(storedTiles = 0, storedMb = 0) } } }

    // ---- Trips ----
    private val trackStore = TrackStore(app)
    private val tripArchive = TripDbArchive(app)
    private val recorder = TripRecorder(
        TripDbStore(app), serviceSpeed, serviceObd, { fuelFlowLph(it.maf, it.map, it.rpm, it.intake, prefs.engineTenths / 10f) },
        position = { gps.lastFix.value }, tracks = trackStore, archive = tripArchive,
        bootTimeMs = { System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime() },
        loadLiveId = { prefs.tripLiveId }, saveLiveId = { prefs.tripLiveId = it },
    ).also {
        // Drives that older versions split at short stops become one trip again (once).
        if (!prefs.tripsJoined) { runCatching { it.mergeShortGaps() }; prefs.tripsJoined = true }
        // Trips counted short by a late timer get their distance from their route (once).
        if (!prefs.tripsRouteFixed) { runCatching { it.repairFromRoutes() }; prefs.tripsRouteFixed = true }
        it.start(scope)
        // The trips are in the database now, so the backup file takes them from there (and puts them back there).
        Backup.sources["trips.json"] = Backup.Source({ TripStore.encode(it.allTrips()) }, { body -> it.replaceAll(body?.let(TripStore::decode).orEmpty()) })
        val fuelDb = FuelDbStorage(app); val placesDb = PlacesDbStorage(app); val maintDb = MaintenanceDbStorage(app); val scanDb = ScanDbStorage(app); val textDb = OverridesDbStorage(app)
        Backup.sources["fuel.json"] = Backup.Source({ FileFuelStorage.encode(fuelDb.load()) }, { body -> fuelDb.save(body?.let(FileFuelStorage::decode).orEmpty()) })
        Backup.sources["places.json"] = Backup.Source({ FilePlacesStorage.encode(placesDb.load()) }, { body -> placesDb.save(body?.let(FilePlacesStorage::decode).orEmpty()) })
        Backup.sources["maintenance.json"] = Backup.Source({ FileMaintenanceStorage.encode(maintDb.load()) }, { body -> maintDb.save(body?.let(FileMaintenanceStorage::decode).orEmpty()) })
        Backup.sources["scans.json"] = Backup.Source({ ScanStore.encode(scanDb.load()) }, { body -> scanDb.save(body?.let(ScanStore::decode).orEmpty()) })
        Backup.sources[StringOverrides.FILE_NAME] = Backup.Source({ StringOverrides.encode(textDb.load()) }, { body -> textDb.save(body?.let(StringOverrides::decode).orEmpty()) })
    }

    /** The archived months ("2026-09", newest first) and the trips of one of them. They read files: call them off the main thread. */
    fun archiveMonths(): List<String> = tripArchive.months()
    fun archiveTrips(month: String): List<com.sharkaawy.carlauncher.data.Trip> = tripArchive.load(month)

    /** The route of a trip (empty for trips recorded before routes existed). Reads a file: call it off the main thread. */
    fun loadTrack(tripId: Long): List<TrackPoint> = trackStore.load(tripId)
    val trips = recorder.trips
    /** Trips, distance and fuel over the last seven days, for the dashboard card. */
    val weekSummary: StateFlow<com.sharkaawy.carlauncher.data.WeekSummary> = recorder.trips
        .map { com.sharkaawy.carlauncher.data.WeekSummary.of(it, System.currentTimeMillis()) }
        .stateIn(scope, SharingStarted.Eagerly, com.sharkaawy.carlauncher.data.WeekSummary(0, 0f, 0f))

    private val _autoParking = MutableStateFlow(prefs.autoParking)
    val autoParking: StateFlow<Boolean> = _autoParking.asStateFlow()
    fun setAutoParking(on: Boolean) { prefs.autoParking = on; _autoParking.value = on }
    val liveTrip = recorder.live
    fun clearTrips() = recorder.clear()
    /** Joins a trip to the one before it; returns the id of the joined trip (the earlier one), null when nothing was joined. */
    fun mergeTripWithPrevious(id: Long): Long? {
        val prev = recorder.trips.value.filter { it.startMs < (recorder.trips.value.firstOrNull { t -> t.id == id }?.startMs ?: return null) }.maxByOrNull { it.startMs } ?: return null
        return if (recorder.mergeWithPrevious(id)) prev.id else null
    }
    fun flushTrip() { recorder.flush(); odometer.flush() }

    init {
        // A trip ends after minutes of standing still: that is where the car is parked.
        recorder.onTripEnded = {
            val fix = gps.lastFix.value
            if (prefs.autoParking && fix != null) {
                placesRepo.setParked(app.getString(R.string.maps_parked), formatCoordinates(fix.first, fix.second))
            }
        }
    }

    private val _engineTenths = MutableStateFlow(prefs.engineTenths)
    /** Engine size in tenths of a litre. */
    val engineTenths: StateFlow<Int> = _engineTenths.asStateFlow()
    fun setEngineTenths(v: Int) { prefs.engineTenths = v; _engineTenths.value = prefs.engineTenths }

    // ---- Fuel log & export ----
    private val fuelRepo = FuelRepository(FuelDbStorage(app))
    val fuelEntries = fuelRepo.entries
    val fuelSummary: StateFlow<FuelSummary> = fuelRepo.entries.map { FuelStats.summarize(it) }
        .stateIn(scope, SharingStarted.Eagerly, FuelStats.summarize(emptyList()))

    fun addFuelEntry(liters: Float, pricePerLiter: Float?, odometerKm: Double, full: Boolean) =
        fuelRepo.add(odometerKm, liters, pricePerLiter, full, System.currentTimeMillis())
    fun deleteFuelEntry(id: Long) = fuelRepo.remove(id)

    /** Writes every trip as CSV to the document the user picked (e.g. on a USB stick). */
    fun exportTrips(uri: android.net.Uri): Boolean = runCatching {
        val csv = allTripsCsv(withEco = false)
        app.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) } != null
    }.getOrDefault(false)

    /** Reads trips from a CSV the user picked (a backup made by "Export"). Returns how many were added, or -1 if the file cannot be read. */
    fun importTrips(uri: android.net.Uri): Int = runCatching {
        val text = app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return -1
        recorder.import(csvToTrips(text))
    }.getOrDefault(-1)

    // ---- Look: language, font, text size, side-bar icons ----
    private val _useCairo = MutableStateFlow(prefs.useCairo)
    val useCairo: StateFlow<Boolean> = _useCairo.asStateFlow()
    fun setUseCairo(on: Boolean) { prefs.useCairo = on; _useCairo.value = on }

    private val _fontScalePct = MutableStateFlow(prefs.fontScalePct)
    /** All text size, in percent (80–130). */
    val fontScalePct: StateFlow<Int> = _fontScalePct.asStateFlow()
    fun setFontScalePct(v: Int) { val c = v.coerceIn(FONT_SCALE_MIN, FONT_SCALE_MAX); prefs.fontScalePct = c; _fontScalePct.value = c }

    private val _uiScalePct = MutableStateFlow(prefs.uiScalePct)
    /** 0 = fit the screen automatically; otherwise the whole interface size in percent. */
    val uiScalePct: StateFlow<Int> = _uiScalePct.asStateFlow()
    fun setUiScalePct(v: Int) { val c = if (v == UiScale.AUTO) UiScale.AUTO else v.coerceIn(UiScale.MIN_PCT, UiScale.MAX_PCT); prefs.uiScalePct = c; _uiScalePct.value = c }

    private val _railIconDp = MutableStateFlow(prefs.railIconDp)
    /** Side-bar icon size in dp (32–64); the bar widens with it. */
    val railIconDp: StateFlow<Int> = _railIconDp.asStateFlow()
    fun setRailIconDp(v: Int) { val c = v.coerceIn(RAIL_ICON_MIN, RAIL_ICON_MAX); prefs.railIconDp = c; _railIconDp.value = c }

    private val _railSide = MutableStateFlow(prefs.railSide)
    /** 0 = side bar on the left, 1 = on the right, 2 = follows the language (the right in Arabic). */
    val railSide: StateFlow<Int> = _railSide.asStateFlow()
    fun setRailSide(v: Int) { prefs.railSide = v; _railSide.value = v }

    val language: String get() = prefs.language

    // ---- A picture of the screen for the phone (only while this app is in front: other apps need a permission asked every time) ----
    @Volatile var shownActivity: java.lang.ref.WeakReference<android.app.Activity>? = null

    /** The app's screen as JPEG (at most 1280 px wide), or null when another app is in front. Call off the main thread. */
    fun screenshotJpeg(): ByteArray? {
        val activity = shownActivity?.get()?.takeIf { !it.isFinishing } ?: return null
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val done = java.util.concurrent.CountDownLatch(1)
        var bitmap: android.graphics.Bitmap? = null
        main.post {
            runCatching {
                val view = activity.window.decorView
                if (view.width <= 0 || view.height <= 0) { done.countDown(); return@runCatching }
                val b = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    // PixelCopy reads what is really on the glass (also hardware-drawn layers)
                    android.view.PixelCopy.request(activity.window, b, { r ->
                        if (r == android.view.PixelCopy.SUCCESS) bitmap = b else runCatching { view.draw(android.graphics.Canvas(b)); bitmap = b }
                        done.countDown()
                    }, main)
                } else { view.draw(android.graphics.Canvas(b)); bitmap = b; done.countDown() }
            }.onFailure { done.countDown() }
        }
        if (!done.await(5, java.util.concurrent.TimeUnit.SECONDS)) return null
        val b = bitmap ?: return null
        val scaled = if (b.width > 1280) android.graphics.Bitmap.createScaledBitmap(b, 1280, b.height * 1280 / b.width, true) else b
        return java.io.ByteArrayOutputStream().use { scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it); it.toByteArray() }
    }

    // ---- The car's picture and name on the dashboard ----
    private val carFile = java.io.File(app.filesDir, "car_logo.png")
    private val _carImage = MutableStateFlow(loadCarImage())
    /** The user's own PNG (see-through background), or null for the picture that comes with the app. */
    val carImage: StateFlow<android.graphics.Bitmap?> = _carImage.asStateFlow()
    private val _carName = MutableStateFlow(prefs.carName)
    val carName: StateFlow<String> = _carName.asStateFlow()
    private val _carPlate = MutableStateFlow(prefs.carPlate)
    val carPlate: StateFlow<String> = _carPlate.asStateFlow()
    fun setCarName(v: String) { prefs.carName = v; _carName.value = v }
    private val _carImagePct = MutableStateFlow(prefs.carImagePct.coerceIn(CAR_PCT_MIN, CAR_PCT_MAX))
    /** The car picture's size in the speedometer, % of normal. */
    val carImagePct: StateFlow<Int> = _carImagePct.asStateFlow()
    fun setCarImagePct(v: Int) { val c = v.coerceIn(CAR_PCT_MIN, CAR_PCT_MAX); prefs.carImagePct = c; _carImagePct.value = c }

    /** The picture the dashboard shows as PNG: the user's own, or the one that comes with the app drawn at 600 px. */
    fun carImagePng(): ByteArray? {
        if (carFile.isFile) return runCatching { carFile.readBytes() }.getOrNull()
        return runCatching {
            val d = androidx.core.content.ContextCompat.getDrawable(app, R.drawable.car) ?: return null
            val w = 600; val h = (w.toLong() * d.intrinsicHeight.coerceAtLeast(1) / d.intrinsicWidth.coerceAtLeast(1)).toInt().coerceIn(60, 600)
            val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, w, h); d.draw(android.graphics.Canvas(b))
            java.io.ByteArrayOutputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it); it.toByteArray() }
        }.getOrNull()
    }
    fun setCarPlate(v: String) { prefs.carPlate = v; _carPlate.value = v }

    private fun loadCarImage(): android.graphics.Bitmap? =
        if (carFile.isFile) runCatching { android.graphics.BitmapFactory.decodeFile(carFile.absolutePath) }.getOrNull() else null

    /** Result of [setCarImage]: null when it worked, otherwise the text to show. */
    fun setCarImage(uri: android.net.Uri): String? {
        val bytes = runCatching { app.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            ?: return app.getString(R.string.car_image_unreadable)
        return setCarImageBytes(bytes)
    }

    /** The same from the picture's bytes (also sent by the phone). Null when it worked, otherwise the text to show. */
    fun setCarImageBytes(bytes: ByteArray): String? {
        if (bytes.size > CAR_IMAGE_MAX_BYTES) return app.getString(R.string.car_image_too_big)
        if (!PngCheck.isPng(bytes)) return app.getString(R.string.car_image_not_png)
        if (!PngCheck.hasTransparency(bytes)) return app.getString(R.string.car_image_not_transparent)
        // Big pictures are made smaller while loading: the dashboard shows it at a few hundred pixels.
        val (w, h) = PngCheck.size(bytes) ?: return app.getString(R.string.car_image_not_png)
        var sample = 1
        while (maxOf(w, h) / (sample * 2) >= CAR_IMAGE_MAX_PX) sample *= 2
        val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = runCatching { android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) }.getOrNull()
            ?: return app.getString(R.string.car_image_unreadable)
        val saved = runCatching { carFile.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }.getOrDefault(false)
        if (!saved) return app.getString(R.string.car_image_unreadable)
        _carImage.value = bitmap
        return null
    }

    fun resetCarImage() { runCatching { carFile.delete() }; _carImage.value = null }

    // ---- The app's own words, editable by the user ----
    private val textStore: OverridesStorage = OverridesDbStorage(app)
    private val _textOverrides = MutableStateFlow(textStore.load())
    /** Changed texts: language -> string name -> text. They take effect when the app restarts ([applyTexts]). */
    val textOverrides: StateFlow<Map<String, Map<String, String>>> = _textOverrides.asStateFlow()

    /**
     * Names of every string in the app. Read from the installed resources (the ids of one type are consecutive), not from the
     * R class: the release build's shrinker removes that class, which left this list empty.
     */
    fun stringNames(): List<String> {
        val base = R.string.app_name and 0xFFFF0000.toInt()
        val names = ArrayList<String>()
        var misses = 0
        var i = 0
        while (i <= 0xFFFF && misses < 64) {
            val id = base or i
            val name = runCatching { if (app.resources.getResourceTypeName(id) == "string") app.resources.getResourceEntryName(id) else null }.getOrNull()
            if (name != null) { names += name; misses = 0 } else misses++
            i++
        }
        return names
    }

    /** The text the app ships with for [name] in [lang] ("ar" / "en"), whatever has been changed. */
    @Suppress("DEPRECATION")
    fun defaultText(name: String, lang: String): String? = runCatching {
        val config = android.content.res.Configuration(app.resources.configuration)
        config.setLocale(java.util.Locale(lang))
        val plain = app.createConfigurationContext(config)
        plain.getString(plain.resources.getIdentifier(name, "string", app.packageName))
    }.getOrNull()

    /** Saves a changed text. False when it does not keep the original's format markers (%1$d…), which would crash the screen that shows it. */
    fun saveText(lang: String, name: String, text: String): Boolean {
        val original = defaultText(name, lang) ?: return false
        if (!TextRules.compatible(original, text)) return false
        updateTexts(lang, name, text.takeIf { it != original })
        return true
    }

    fun resetText(lang: String, name: String) = updateTexts(lang, name, null)

    fun resetAllTexts(lang: String) {
        _textOverrides.value = (_textOverrides.value - lang).also(textStore::save)
    }

    private fun updateTexts(lang: String, name: String, text: String?) {
        val mine = _textOverrides.value[lang].orEmpty().let { if (text == null) it - name else it + (name to text) }
        _textOverrides.value = (_textOverrides.value + (lang to mine)).filterValues { it.isNotEmpty() }.also(textStore::save)
    }

    /** Restarts the app so every screen is built with the new words. */
    fun applyTexts() = restartApp()

    /** Switches the language, which restarts the app (every screen, the service and the notification are built in the new one). */
    fun setLanguage(code: String) {
        if (code == prefs.language) return
        prefs.language = code
        restartApp()
    }

    private fun restartApp() {
        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)
        if (launch != null) app.startActivity(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
        // The running copy holds the old data and language in memory: end it at once.
        Runtime.getRuntime().exit(0)
    }

    // ---- Updates from GitHub ----
    sealed interface UpdateState {
        data object Idle : UpdateState
        data object Checking : UpdateState
        data class UpToDate(val version: String) : UpdateState
        data class Available(val info: ReleaseInfo) : UpdateState
        data class Downloading(val info: ReleaseInfo, val percent: Int) : UpdateState
        data class Ready(val info: ReleaseInfo, val file: java.io.File) : UpdateState
        data class Failed(val message: String) : UpdateState
    }

    private val _update = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val update: StateFlow<UpdateState> = _update.asStateFlow()
    val installedVersion: String = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "?"

    /** The checksum the licence server gave for the update that is on offer (blank when it came from GitHub). */
    private var updateSha256 = ""

    /**
     * Asks for the newest version: first the licence server's signed answer (its address and checksum cannot be changed on the way),
     * which is the only source: nothing is read from GitHub any more.
     */
    fun checkForUpdate() {
        if (_update.value is UpdateState.Checking || _update.value is UpdateState.Downloading) return
        _update.value = UpdateState.Checking
        scope.launch {
            updateSha256 = ""
            if (com.sharkaawy.carlauncher.data.SERVER_PUBLIC_KEY.isNotBlank()) {
                withContext(Dispatchers.IO) { runCatching { checkOnlineBlocking() } }
                val o = onlineState()
                if (o.latestCode > versionCodeNow() && o.latestUrl.startsWith("https://") && o.latestSha256.isNotBlank()) {
                    updateSha256 = o.latestSha256
                    _update.value = UpdateState.Available(ReleaseInfo("v" + o.latestName, o.latestName, o.latestUrl, 0, o.latestNotes))
                    return@launch
                }
                // The server knows the newest version and it is not newer than this one.
                if (o.latestCode > 0 && o.latestName.isNotBlank()) {
                    _update.value = UpdateState.UpToDate(o.latestName)
                    return@launch
                }
            }
            // Updates come only from the licence server (its own storage on Cloudflare), never from GitHub.
            _update.value = UpdateState.Failed("The update server could not be reached")
        }
    }

    /** Downloads the APK of an available update into the app's cache (about 2 MB). */
    fun downloadUpdate() {
        val info = (_update.value as? UpdateState.Available)?.info ?: return
        val url = info.apkUrl ?: return
        _update.value = UpdateState.Downloading(info, 0)
        scope.launch {
            _update.value = try {
                val file = withContext(Dispatchers.IO) {
                    val dir = java.io.File(app.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                    val target = java.io.File(dir, "CarLauncher-${info.tag}.apk")
                    val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                    try {
                        c.connectTimeout = 10_000; c.readTimeout = 20_000
                        c.setRequestProperty("User-Agent", APP_USER_AGENT)
                        if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
                        val total = c.contentLengthLong.takeIf { it > 0 } ?: info.apkBytes
                        var done = 0L
                        var lastPct = -1
                        c.inputStream.use { input ->
                            target.outputStream().use { out ->
                                val buf = ByteArray(32 * 1024)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    done += n
                                    val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 99) else 0
                                    if (pct != lastPct) { lastPct = pct; _update.value = UpdateState.Downloading(info, pct) }
                                }
                            }
                        }
                    } finally { c.disconnect() }
                    if (target.length() < 100_000) throw IOException("incomplete download")
                    if (updateSha256.isNotBlank()) {
                        val got = com.sharkaawy.carlauncher.shared.License.hex(java.security.MessageDigest.getInstance("SHA-256").digest(target.readBytes()))
                        if (!got.equals(updateSha256, ignoreCase = true)) { target.delete(); throw IOException("checksum mismatch") }
                    }
                    target
                }
                UpdateState.Ready(info, file)
            } catch (e: Exception) {
                UpdateState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Hands the downloaded APK to the system installer (Android asks for "install unknown apps" the first time). */
    fun installUpdate() {
        val file = (_update.value as? UpdateState.Ready)?.file ?: return
        runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(app, app.packageName + ".files", file)
            app.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { _update.value = UpdateState.Failed(it.message ?: "cannot open the installer") }
    }

    private fun httpGet(url: String): String {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        try {
            c.connectTimeout = 8_000; c.readTimeout = 10_000
            c.setRequestProperty("User-Agent", APP_USER_AGENT)
            c.setRequestProperty("Accept", "application/vnd.github+json")
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    // ---- Backup ----
    /** Writes the full backup (settings, trips, fuel, maintenance, places, scans) to the document the user picked. */
    fun exportBackup(uri: android.net.Uri): Boolean = runCatching {
        flushTrip()
        app.contentResolver.openOutputStream(uri)?.use { it.write(Backup.create(app, prefs, System.currentTimeMillis()).toByteArray()) } != null
    }.getOrDefault(false)

    /** Restores a backup and starts the app again so every page loads the restored data. False (nothing changed) if the file is no backup. */
    fun importBackup(uri: android.net.Uri): Boolean {
        val text = runCatching { app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull() ?: return false
        if (!Backup.restore(app, prefs, text)) return false
        restartApp()
        return true
    }

    // ---- Odometer & maintenance ----
    private val odometer = Odometer(prefs, serviceSpeed).also { it.start(scope) }
    val odometerKm: StateFlow<Double> = odometer.km
    fun setOdometer(km: Double) = odometer.set(km)
    /** The reading the car had when counting began (settings). */
    val odometerStartKm: StateFlow<Double> = odometer.startKm
    /** A corrected start moves the current reading, and the fill-ups and services recorded against the old one move with it. */
    fun setOdometerStart(km: Double) {
        val delta = km - odometer.startKm.value
        odometer.setStart(km)
        if (kotlin.math.abs(delta) >= 0.001) { fuelRepo.shiftOdometer(delta); maintenance.shiftKm(delta) }
    }

    private val maintenance = MaintenanceRepository(MaintenanceDbStorage(app))

    /** The phone sent its service list: merge it with ours (the newer change of each item wins) and answer with the merged list and the odometer. */
    private fun syncMaintenance(body: String): String? {
        val o = runCatching { org.json.JSONObject(body) }.getOrNull() ?: return null
        val merged = maintenance.mergeFrom(o.optJSONArray("items") ?: return null)
        return org.json.JSONObject().put("items", merged).put("odo", odometer.km.value).toString()
    }
    private val minuteClock = flow { while (true) { emit(System.currentTimeMillis()); delay(60_000) } }

    val maintenanceStatuses: StateFlow<List<MaintenanceStatus>> =
        combine(maintenance.items, odometer.km, minuteClock) { items, odo, now ->
            items.map { Maintenance.status(it, odo, now) }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun markMaintenanceDone(id: String) =
        maintenance.markDone(id, odometer.km.value, System.currentTimeMillis())
    fun updateMaintenance(id: String, change: (MaintenanceItem) -> MaintenanceItem) = maintenance.update(id, change)

    /**
     * Banner for the most urgent due item. It only appears while the car is stopped (never distracts
     * while driving), and each (item, state) is shown at most once per app session.
     */
    private val shownBanners = mutableSetOf<Pair<String, DueState>>()
    private var currentBanner: Pair<String, DueState>? = null
    private val bannerTick = MutableStateFlow(0)

    val maintenanceBanner: StateFlow<MaintenanceStatus?> =
        combine(maintenanceStatuses, speedKmh, bannerTick, restricted) { list, v, _, locked ->
            if (locked) {
                null
            } else if ((v ?: 0f) >= 3f) {
                currentBanner?.let(shownBanners::add)
                currentBanner = null
                null
            } else {
                val now = System.currentTimeMillis()
                val next = list
                    .filter { (it.state == DueState.SOON || it.state == DueState.OVERDUE) && it.item.snoozedUntilMs <= now }
                    .filter { (it.item.id to it.state) !in shownBanners }
                    .maxByOrNull { it.state }
                currentBanner = next?.let { it.item.id to it.state }
                next
            }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    /** Hide the banner for good this session; [snoozeDay] also keeps it quiet for 24 h. */
    fun dismissMaintenanceBanner(id: String, snoozeDay: Boolean) {
        currentBanner?.let(shownBanners::add)
        currentBanner = null
        if (snoozeDay) maintenance.snooze(id, System.currentTimeMillis() + Maintenance.DAY_MS)
        bannerTick.update { it + 1 }
    }

    private val _tankLiters = MutableStateFlow(prefs.tankLiters)
    val tankLiters: StateFlow<Int> = _tankLiters.asStateFlow()
    private val _gaugeStyle = MutableStateFlow(prefs.gaugeStyle)
    val gaugeStyle: StateFlow<Int> = _gaugeStyle.asStateFlow()
    fun setGaugeStyle(v: Int) { val c = v.coerceIn(0, com.sharkaawy.carlauncher.ui.components.GaugeStyle.entries.size - 1); prefs.gaugeStyle = c; _gaugeStyle.value = c }
    private val _look = MutableStateFlow(prefs.look.coerceIn(0, LOOKS - 1))
    /** The whole-screen look (background colours); see ui.Looks. */
    val look: StateFlow<Int> = _look.asStateFlow()
    /** Picking a look also picks the accent colour that goes with it (it can still be changed afterwards). */
    fun setLook(v: Int, accent: Int) { val c = v.coerceIn(0, LOOKS - 1); prefs.look = c; _look.value = c; setAccent(accent) }
    private val _dashTiles = MutableStateFlow(com.sharkaawy.carlauncher.data.DashTiles.parse(prefs.dashTiles))
    /** Which stat each of the six dashboard tiles shows. */
    val dashTiles: StateFlow<List<String>> = _dashTiles.asStateFlow()
    fun setDashTile(slot: Int, id: String) {
        val n = com.sharkaawy.carlauncher.data.DashTiles.with(_dashTiles.value, slot, id)
        prefs.dashTiles = com.sharkaawy.carlauncher.data.DashTiles.encode(n); _dashTiles.value = n
    }
    private val _fuelPrice = MutableStateFlow(prefs.fuelPrice)
    /** The price of a litre, set once in the settings: fill-ups use it instead of asking every time. 0 = not set. */
    val fuelPrice: StateFlow<Float> = _fuelPrice.asStateFlow()
    fun setFuelPrice(v: Float?) { val c = (v ?: 0f).coerceIn(0f, 1000f); prefs.fuelPrice = c; _fuelPrice.value = c }
    fun setTankLiters(v: Int) { val c = v.coerceIn(20, 120); prefs.tankLiters = c; _tankLiters.value = c }

    // ---- Fuel range: a calmed fuel reading, refuels seen on the gauge, the tank size they reveal, and the blended estimate ----
    private val fuelSmoother = com.sharkaawy.carlauncher.data.FuelSmoother(last = prefs.lastFuelPct.takeIf { it >= 0f })
    private val rangeHold = com.sharkaawy.carlauncher.data.RangeHold()
    private val _refuels = MutableStateFlow(com.sharkaawy.carlauncher.data.RefuelLog.parse(prefs.refuels))
    /** The tank size learnt from fill-ups (null until two fill-ups agree); it is used instead of the typed size when known. */
    val calibratedTank: StateFlow<Int?> = combine(_refuels, fuelEntries) { r, e -> com.sharkaawy.carlauncher.data.TankCalibration.tankLiters(r, e) }
        .stateIn(scope, SharingStarted.Eagerly, null)
    private val _fuelReserve = MutableStateFlow(prefs.fuelReserveL)
    /** Litres kept back as a reserve: the range also says how far until only these are left. */
    val fuelReserve: StateFlow<Int> = _fuelReserve.asStateFlow()
    fun setFuelReserve(v: Int) { val c = v.coerceIn(0, 20); prefs.fuelReserveL = c; _fuelReserve.value = c }
    private val _range = MutableStateFlow<com.sharkaawy.carlauncher.data.RangeEstimate?>(null)
    val range: StateFlow<com.sharkaawy.carlauncher.data.RangeEstimate?> = _range.asStateFlow()

    /** The fuel level shown: [pct], and whether it was worked out from the fill-ups ([computed]) instead of read from the car. */
    data class FuelLevel(val pct: Float, val computed: Boolean)
    private val _fuelLevel = MutableStateFlow<FuelLevel?>(null)
    val fuelLevel: StateFlow<FuelLevel?> = _fuelLevel.asStateFlow()
    private var fuelWatch = com.sharkaawy.carlauncher.data.FuelSensorWatch.parse(prefs.fuelWatch)
    private val _fuelSensorStuck = MutableStateFlow(fuelWatch.stuck(prefs.fuelWatchOdo))
    /** True once the car's fuel reading has been seen not to move over many km (some cars always say 100 %). */
    val fuelSensorStuck: StateFlow<Boolean?> = _fuelSensorStuck.asStateFlow()
    private val _fuelSource = MutableStateFlow(prefs.fuelSource)
    /** Where the level comes from: 0 = automatic (the car, unless its reading is stuck or missing), 1 = the car, 2 = the fill-ups. */
    val fuelSource: StateFlow<Int> = _fuelSource.asStateFlow()
    fun setFuelSource(v: Int) { val c = v.coerceIn(0, 2); prefs.fuelSource = c; _fuelSource.value = c }
    private var fuelAnchor = com.sharkaawy.carlauncher.data.FuelAnchor.parse(prefs.fuelAnchor)
    /**
     * Sets how much fuel is in the tank now, by hand: from then on the level is worked out from it (the fill-ups take over again at the next
     * full one). The source becomes "fill-ups", since this is only needed when the car's own reading cannot be trusted.
     */
    fun setFuelNow(liters: Float) {
        val tank = calibratedTank.value ?: tankLiters.value
        val a = com.sharkaawy.carlauncher.data.FuelAnchor(System.currentTimeMillis(), liters.coerceIn(0f, tank.toFloat()))
        fuelAnchor = a; prefs.fuelAnchor = a.encode()
        setFuelSource(2)
        rangeHold.reset(); _fuelLevel.value = null
    }
    /** "The car says [km] km left": the litres that distance takes at the consumption the range is using. */
    fun setFuelFromCarRange(km: Int) {
        val l100 = _range.value?.l100 ?: fuelSummary.value.averageL100 ?: 10f
        setFuelNow(km * l100 / 100f)
    }
    /** The car's gauge shows [fraction] of a tank (¼, ½, ¾…). */
    fun setFuelFraction(fraction: Float) = setFuelNow((calibratedTank.value ?: tankLiters.value) * fraction)
    /** Starts watching the car's fuel reading afresh (after the adapter or the car changed). */
    fun resetFuelWatch() { fuelWatch = com.sharkaawy.carlauncher.data.FuelSensorWatch(); prefs.fuelWatch = fuelWatch.encode(); _fuelSensorStuck.value = null }

    init {
        scope.launch {
            var tick = 0
            while (true) {
                delay(1000)
                val now = System.currentTimeMillis()
                val f = obd.value.fuel
                val odo = odometerKm.value
                if (f != null) {
                    fuelSmoother.add(now, f, speedKmh.value)?.let { r ->
                        val list = (_refuels.value + r).takeLast(12)
                        _refuels.value = list; prefs.refuels = com.sharkaawy.carlauncher.data.RefuelLog.encode(list)
                    }
                    if (_fuelSensorStuck.value != false) {
                        fuelWatch = fuelWatch.add(f, odo)
                        _fuelSensorStuck.value = fuelWatch.stuck(odo)
                    }
                }
                // Kept every minute: the screen is usually off while filling up (the jump is found at the next start), and the watch goes on across drives.
                if (tick % 60 == 0) {
                    fuelSmoother.value?.let { prefs.lastFuelPct = it }
                    prefs.fuelWatch = fuelWatch.encode(); prefs.fuelWatchOdo = odo
                }
                // The level and the estimate every five seconds (they walk the trips); right away the first time.
                if (tick++ % 5 != 0 && _fuelLevel.value != null) continue
                val tank = calibratedTank.value ?: tankLiters.value
                val all = trips.value.take(200)
                val src = _fuelSource.value
                val fromCar = if (src != 2 && f != null && !(src == 0 && _fuelSensorStuck.value == true)) fuelSmoother.value else null
                val level = if (fromCar != null) FuelLevel(fromCar, false) else if (src == 1) null else runCatching {
                    val l100 = fuelSummary.value.averageL100 ?: com.sharkaawy.carlauncher.data.RangeEstimator.weighted(all, tank, com.sharkaawy.carlauncher.data.RangeEstimator.RECENT_KM)?.first
                    com.sharkaawy.carlauncher.data.VirtualTank.percent(fuelEntries.value, tank, all, liveTrip.value, l100, fuelAnchor)?.let { FuelLevel(it, true) }
                }.getOrNull()
                _fuelLevel.value = level
                val est = runCatching {
                    com.sharkaawy.carlauncher.data.RangeEstimator.estimate(level?.pct, tank, _fuelReserve.value, fuelSummary.value.averageL100, all, liveTrip.value)
                }.getOrNull()
                _range.value = rangeHold.update(est, now)
            }
        }
    }

    // ---- Alerts (temperature, battery, fuel) ----
    private val monitor = CarAlertMonitor()
    private val sound = AlertSound()
    private val loudAlarm = LoudAlarm(app)

    private val _speedSoundMinutes = MutableStateFlow(prefs.speedSoundMinutes)
    /** Minutes between speeding beeps; 0 = silent. */
    val speedSoundMinutes: StateFlow<Int> = _speedSoundMinutes.asStateFlow()
    fun setSpeedSoundMinutes(v: Int) { prefs.speedSoundMinutes = v; _speedSoundMinutes.value = prefs.speedSoundMinutes }
    private var lastSpeedBeepMs = 0L

    private val _alertTone = MutableStateFlow(prefs.alertTone)
    /** Which sound alerts make (index into the tones of CarAlerts.kt). */
    val alertTone: StateFlow<Int> = _alertTone.asStateFlow()
    fun setAlertTone(v: Int) { prefs.alertTone = v; _alertTone.value = prefs.alertTone; sound.beep(urgent = false, style = prefs.alertTone) }

    private val _toneByGroup = MutableStateFlow(AlertGroup.values().associateWith { prefs.alertToneOf(it) })
    /** Each kind of alert's own sound (-1 = the general one). */
    val toneByGroup: StateFlow<Map<AlertGroup, Int>> = _toneByGroup.asStateFlow()
    fun setToneOf(g: AlertGroup, v: Int) {
        prefs.setAlertToneOf(g, v); _toneByGroup.update { it + (g to prefs.alertToneOf(g)) }
        sound.beep(urgent = false, style = toneOf(g))
    }
    private fun toneOf(g: AlertGroup) = resolveTone(_toneByGroup.value[g] ?: -1, _alertTone.value)

    private val _alertCardSec = MutableStateFlow(prefs.alertCardSec)
    /** Seconds the alert card stays before hiding itself; 0 = until OK. */
    val alertCardSec: StateFlow<Int> = _alertCardSec.asStateFlow()
    fun setAlertCardSec(v: Int) { prefs.alertCardSec = v; _alertCardSec.value = prefs.alertCardSec }

    private val _dangerRepeatSec = MutableStateFlow(prefs.dangerRepeatSec)
    /** Seconds between repeats while a danger alert lasts. */
    val dangerRepeatSec: StateFlow<Int> = _dangerRepeatSec.asStateFlow()
    fun setDangerRepeatSec(v: Int) { prefs.dangerRepeatSec = v; _dangerRepeatSec.value = prefs.dangerRepeatSec }

    private val _warnRepeats = MutableStateFlow(prefs.warnRepeats)
    /** How many times a warning beeps. */
    val warnRepeats: StateFlow<Int> = _warnRepeats.asStateFlow()
    fun setWarnRepeats(v: Int) { prefs.warnRepeats = v; _warnRepeats.value = prefs.warnRepeats }

    private val _loudTempAlarm = MutableStateFlow(prefs.loudTempAlarm)
    val loudTempAlarm: StateFlow<Boolean> = _loudTempAlarm.asStateFlow()
    fun setLoudTempAlarm(on: Boolean) { prefs.loudTempAlarm = on; _loudTempAlarm.value = on }

    /** Engine and oil temperature alarms go through the loud path; everything else uses the ordinary beep. */
    private fun ring(source: AlertSource, urgent: Boolean) {
        if (_loudTempAlarm.value && (source == AlertSource.COOLANT || source == AlertSource.OIL || source == AlertSource.GEARBOX)) loudAlarm.play(urgent) else sound.beep(urgent, toneOf(source.group()))
    }

    private val _thresholds = MutableStateFlow(prefs.thresholds())
    val thresholds: StateFlow<Thresholds> = _thresholds.asStateFlow()

    private val _alertSound = MutableStateFlow(prefs.alertSound)
    val alertSound: StateFlow<Boolean> = _alertSound.asStateFlow()

    /** Per source: (level that was dismissed, until-when). A worse level breaks through the snooze. */
    private val snooze = MutableStateFlow<Map<AlertSource, Pair<AlertLevel, Long>>>(emptyMap())
    private val testAlert = MutableStateFlow<CarAlert?>(null)
    private var previewIndex = 0

    /** Evaluated once and shared: the monitor is stateful (hysteresis), so it must not run per collector. */
    private val rawAlerts: StateFlow<List<CarAlert>> =
        combine(serviceObd, _thresholds, serviceSpeed, _fuelLevel) { d, t, v, lvl ->
            // The low-fuel alert follows the level shown (worked out from the fill-ups when the car's reading is stuck), while the car is talking.
            val live = d.rpm != null || d.speed != null
            monitor.evaluate(if (live && lvl != null) d.copy(fuel = lvl.pct) else d, t, v)
        }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The single most severe alert that hasn't been snoozed, or null. */
    val alert: StateFlow<CarAlert?> = combine(rawAlerts, snooze, testAlert) { list, snoozed, test ->
        test ?: list.firstOrNull { a ->
            val z = snoozed[a.source]
            z == null || a.level > z.first || System.currentTimeMillis() >= z.second
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    init {
        // Once a problem is gone, forget its snooze so it alerts again if it comes back.
        scope.launch {
            rawAlerts.collect { list ->
                snooze.update { m -> m.filterKeys { k -> list.any { it.source == k } } }
            }
        }
        scope.launch {
            // The card hides itself after the chosen time (like pressing OK), unless it is set to stay until OK.
            alert.map { a -> a?.let { it.source to it.level } }.distinctUntilChanged().collectLatest { key ->
                val sec = _alertCardSec.value
                if (key == null || sec <= 0 || testAlert.value != null) return@collectLatest
                delay(sec * 1_000L)
                if (testAlert.value == null) dismissAlert()
            }
        }
        scope.launch {
            // Warn: one beep. Danger: repeat until it clears or is dismissed — every 4s for
            // engine/battery, only every 30s for low fuel (it's a nag, not an emergency).
            alert.map { a -> a?.let { it.source to it.level } }.distinctUntilChanged().collectLatest { key ->
                if (key == null || !_alertSound.value) return@collectLatest
                val (source, level) = key
                if (source == AlertSource.SPEED && level == AlertLevel.WARN) {
                    // Speeding: the banner shows for as long as you are over the limit, but the beep only comes every few
                    // minutes (or never, from Settings) so it does not nag. Dipping under and back over does not restart it.
                    while (true) {
                        val wait = speedBeepWaitMs(System.currentTimeMillis(), lastSpeedBeepMs, _speedSoundMinutes.value) ?: return@collectLatest
                        if (wait > 0) { delay(wait); continue }
                        sound.beep(urgent = false, style = toneOf(AlertGroup.SPEED))
                        lastSpeedBeepMs = System.currentTimeMillis()
                    }
                }
                when (level) {
                    AlertLevel.WARN -> repeat(_warnRepeats.value) { i -> if (i > 0) delay(2_000L); ring(source, urgent = false) }
                    AlertLevel.DANGER -> {
                        val every = if (source == AlertSource.FUEL) 30_000L else _dangerRepeatSec.value * 1_000L
                        while (true) { ring(source, urgent = true); delay(every) }
                    }
                    else -> Unit
                }
            }
        }
    }

    init {
        // A soft single beep when a service reminder shows up.
        scope.launch {
            maintenanceBanner.map { b -> b?.let { it.item.id to it.state } }.distinctUntilChanged().collect { key ->
                if (key != null && _alertSound.value) sound.beep(urgent = false)
            }
        }
    }

    fun dismissAlert() {
        val a = alert.value ?: return
        if (testAlert.value != null) { testAlert.value = null; return }
        val ms = if (a.source == AlertSource.FUEL) FUEL_SNOOZE_MS else SNOOZE_MS
        snooze.update { it + (a.source to (a.level to System.currentTimeMillis() + ms)) }
    }

    /** Each press previews the next alert type: coolant → battery → fuel. */
    fun previewAlert() {
        val t = _thresholds.value
        // With a speed limit set, one of the previews is the speeding card, so its design can be seen too.
        val a = when (previewIndex++ % (if (t.speedLimit > 0) 4 else 3)) {
            0 -> CarAlert(AlertSource.COOLANT, AlertLevel.DANGER, t.coolantDanger + 3f)
            1 -> CarAlert(AlertSource.BATTERY, AlertLevel.DANGER, t.batteryDanger / 10f - 0.3f)
            2 -> CarAlert(AlertSource.FUEL, AlertLevel.WARN, t.fuelWarn - 2f)
            else -> CarAlert(AlertSource.SPEED, AlertLevel.WARN, t.speedLimit + 16f, t.speedLimit.toFloat())
        }
        scope.launch {
            testAlert.value = a
            delay(6000)
            testAlert.value = null
        }
    }

    fun setThresholds(t: Thresholds) {
        prefs.coolantWarn = t.coolantWarn; prefs.coolantDanger = t.coolantDanger
        prefs.oilWarn = t.oilWarn; prefs.oilDanger = t.oilDanger
        prefs.batteryWarn = t.batteryWarn; prefs.batteryDanger = t.batteryDanger
        prefs.fuelWarn = t.fuelWarn; prefs.fuelDanger = t.fuelDanger
        prefs.speedLimit = t.speedLimit; prefs.speedDanger = t.speedDanger; prefs.smartAlerts = t.smart; prefs.batteryEngineOffAlert = t.batteryEngineOff
        _thresholds.value = t
    }

    private val _overlayEnabled = MutableStateFlow(prefs.overlayAlerts)
    val overlayEnabled: StateFlow<Boolean> = _overlayEnabled.asStateFlow()
    fun setOverlayEnabled(on: Boolean) { prefs.overlayAlerts = on; _overlayEnabled.value = on }

    fun setAlertSound(on: Boolean) { prefs.alertSound = on; _alertSound.value = on }

    // ---- Night dimming ----
    data class NightState(val mode: Int, val from: Int, val to: Int, val dim: Int, val on: Boolean, val sunrise: Int?, val sunset: Int?)
    private val _night = MutableStateFlow(NightState(prefs.nightMode, prefs.nightFrom, prefs.nightTo, prefs.nightDim, false, null, null))
    val night: StateFlow<NightState> = _night.asStateFlow()
    /** How dark the veil over the whole screen is now (0 = none). */
    val nightVeil: StateFlow<Float> = _night.map { if (it.on) com.sharkaawy.carlauncher.shared.NightMode.alpha(it.dim) else 0f }
        .stateIn(scope, SharingStarted.Eagerly, 0f)
    private fun nightTick() {
        val n = _night.value
        val times = if (n.mode == com.sharkaawy.carlauncher.shared.NightMode.SUN) runCatching { prayerToday()?.second }.getOrNull() else null
        val c = localCalendar()
        val nowMin = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE)
        val rise = times?.getOrNull(com.sharkaawy.carlauncher.data.PrayerTimes.SUNRISE)
        val set = times?.getOrNull(com.sharkaawy.carlauncher.data.PrayerTimes.MAGHRIB)
        _night.value = n.copy(on = com.sharkaawy.carlauncher.shared.NightMode.isNight(n.mode, nowMin, rise, set, n.from, n.to), sunrise = rise, sunset = set)
    }
    private val nightLoop = scope.launch { kotlinx.coroutines.delay(1_500); while (true) { nightTick(); kotlinx.coroutines.delay(30_000) } }
    fun setNight(mode: Int = _night.value.mode, from: Int = _night.value.from, to: Int = _night.value.to, dim: Int = _night.value.dim) {
        val m = mode.coerceIn(0, 2); val f = Math.floorMod(from, 1440); val t = Math.floorMod(to, 1440)
        val d = dim.coerceIn(com.sharkaawy.carlauncher.shared.NightMode.DIM_MIN, com.sharkaawy.carlauncher.shared.NightMode.DIM_MAX)
        prefs.nightMode = m; prefs.nightFrom = f; prefs.nightTo = t; prefs.nightDim = d
        _night.value = _night.value.copy(mode = m, from = f, to = t, dim = d)
        nightTick()
    }

    // ---- Screen area ----
    private val _marginTop = MutableStateFlow(prefs.marginTopDp)
    private val _marginBottom = MutableStateFlow(prefs.marginBottomDp)
    /** Space kept free at the top and bottom, in dp (0–120). */
    val marginTopDp: StateFlow<Int> = _marginTop.asStateFlow()
    val marginBottomDp: StateFlow<Int> = _marginBottom.asStateFlow()
    fun setMarginTopDp(v: Int) { val c = v.coerceIn(0, 120); prefs.marginTopDp = c; _marginTop.value = c }
    fun setMarginBottomDp(v: Int) { val c = v.coerceIn(0, 120); prefs.marginBottomDp = c; _marginBottom.value = c }

    private val _fullScreen = MutableStateFlow(prefs.useFullScreen)
    /** True: use the space the unit reserves for its (hidden) status bar. */
    val fullScreen: StateFlow<Boolean> = _fullScreen.asStateFlow()
    fun setFullScreen(on: Boolean) { prefs.useFullScreen = on; _fullScreen.value = on }

    // ---- Lite mode ----
    private val _liteMode = MutableStateFlow(prefs.liteMode)
    /** No frosted panels, gauge animation, blinking, map tiles; the dashboard refreshes about once a second. */
    val liteMode: StateFlow<Boolean> = _liteMode.asStateFlow()
    fun setLiteMode(on: Boolean) { prefs.liteMode = on; _liteMode.value = on; obdRepo.publishIntervalMs = if (on) LITE_PUBLISH_MS else 0L }
    init { obdRepo.publishIntervalMs = if (prefs.liteMode) LITE_PUBLISH_MS else 0L }

    // ---- Start at boot ----
    private val _autoStart = MutableStateFlow(prefs.autoStart)
    val autoStart: StateFlow<Boolean> = _autoStart.asStateFlow()
    fun setAutoStart(on: Boolean) { prefs.autoStart = on; _autoStart.value = on }

    // ---- Welcome sound ----
    private val welcome = WelcomeSound(app)
    private val _welcomeMode = MutableStateFlow(prefs.welcomeMode)
    val welcomeMode: StateFlow<WelcomeMode> = _welcomeMode.asStateFlow()
    private val _welcomeVolume = MutableStateFlow(prefs.welcomeVolume)
    val welcomeVolume: StateFlow<Int> = _welcomeVolume.asStateFlow()
    fun setWelcomeMode(m: WelcomeMode) { prefs.welcomeMode = m; _welcomeMode.value = m }
    fun setWelcomeVolume(v: Int) { prefs.welcomeVolume = v; _welcomeVolume.value = prefs.welcomeVolume }

    private fun welcomeFile() = WelcomeSound.findFile(Storage.roots(java.io.File("/storage"), android.os.Environment.getExternalStorageDirectory()))
    /** The sound file picked up from the storage root, for the Settings screen. */
    fun welcomeFileName(): String? = welcomeFile()?.absolutePath

    fun playWelcome() = welcome.play(_welcomeMode.value, _welcomeVolume.value, app.getString(R.string.welcome_phrase), welcomeFile())

    /** Greets the driver, but only if the car has been left alone for a while (so not at every screen wake-up). */
    fun maybeWelcome() {
        val now = System.currentTimeMillis()
        if (_welcomeMode.value == WelcomeMode.OFF || !welcomeDue(now, prefs.lastWelcomeMs)) return
        prefs.lastWelcomeMs = now
        playWelcome()
    }

    init {
        // The process starts when the unit boots with the ignition: that is the moment of getting in.
        scope.launch { delay(2500); maybeWelcome() }
    }

    // ---- Status icons (top bar) ----
    data class StatusIcons(val gps: Boolean = false, val wifi: Boolean = false, val bluetooth: Boolean = false, val usb: Boolean = false)

    val statusIcons: StateFlow<StatusIcons> = flow {
        while (true) {
            emit(readStatusIcons())
            delay(5_000)
        }
    }.flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.Eagerly, StatusIcons())

    private fun readStatusIcons(): StatusIcons {
        val wifi = runCatching {
            val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
            cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
        }.getOrDefault(false)
        val bluetooth = runCatching {
            val a = app.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter
            a != null && a.isEnabled
        }.getOrDefault(false)
        val primary = android.os.Environment.getExternalStorageDirectory()
        val usb = runCatching { Storage.roots(java.io.File("/storage"), primary).any { primary == null || it.absolutePath != primary.absolutePath } }.getOrDefault(false)
        return StatusIcons(gps = gps.speedKmh.value != null, wifi = wifi, bluetooth = bluetooth, usb = usb)
    }

    // ---- UI settings ----
    private val _accent = MutableStateFlow(prefs.accentIndex)
    val accentIndex: StateFlow<Int> = _accent.asStateFlow()

    private val _obdMode = MutableStateFlow(prefs.obdMode)
    val obdMode: StateFlow<ObdMode> = _obdMode.asStateFlow()

    private val _btAddress = MutableStateFlow(prefs.btAddress)
    val btAddress: StateFlow<String?> = _btAddress.asStateFlow()

    fun pairedDevices() = obdRepo.pairedDevices()

    private val bleScanner = BleScanner(app, scope)
    val bleFound: StateFlow<List<FoundDevice>> = bleScanner.found
    val bleScanning: StateFlow<Boolean> = bleScanner.scanning
    val bleScanFailed: StateFlow<Boolean> = bleScanner.failed
    fun scanBle() = bleScanner.start()
    fun bluetoothAvailable() = obdRepo.bluetoothAvailable()
    fun deviceInfo() = collectDeviceInfo(app, apps.value.radioApps())

    init {
        // The permission may only be granted after start-up, and some units switch their GPS on late: ask again every few seconds
        // (a no-op once it is listening).
        scope.launch { while (true) { gps.start(); delay(10_000) } }
    }

    /** Called once runtime permissions have been answered (and whenever the app resumes). */
    fun onPermissionsReady() {
        _resumes.update { it + 1 }
        gps.start()
        MediaHub.start(app)
        autoPickObdAdapter()
        if (prefs.autoConnect && !disconnectedByUser && obdStatus.value is ObdStatus.Disconnected && canConnect()) {
            connectObd()
        }
    }

    /** Bumped on every resume, so screens can refresh things that change outside the app (e.g. pairing). */
    private val _resumes = MutableStateFlow(0)
    val resumes: StateFlow<Int> = _resumes.asStateFlow()

    /** Nothing chosen yet and exactly one paired device looks like an OBD adapter: just use it. */
    private fun autoPickObdAdapter() {
        if (prefs.btAddress != null) return
        val candidates = obdRepo.pairedDevices().filter { looksLikeObdAdapter(runCatching { it.name }.getOrNull()) }
        candidates.singleOrNull()?.let {
            setBtAddress(it.address)
            // A BLE-only dongle cannot be reached with the classic serial profile.
            if (btKind(it.type) == BtKind.LE) setObdMode(ObdMode.BLE)
        }
    }

    private fun canConnect() = when (prefs.obdMode) {
        ObdMode.BLUETOOTH, ObdMode.BLE -> prefs.btAddress != null
        ObdMode.WIFI -> true
    }

    /** If the user pressed Disconnect, don't silently reconnect the next time the app resumes. */
    private var disconnectedByUser = false

    fun connectObd() { disconnectedByUser = false; obdRepo.connect(prefs.obdConfig()) }
    fun disconnectObd() { disconnectedByUser = true; obdRepo.disconnect() }

    fun setObdMode(m: ObdMode) { prefs.obdMode = m; _obdMode.value = m }
    fun setBtAddress(a: String) { prefs.btAddress = a; _btAddress.value = a }
    fun setAccent(i: Int) { prefs.accentIndex = i; _accent.value = i }

    /** Whether our own UI is on screen. The over-other-apps banner is only for when it is not. */
    private val _inForeground = MutableStateFlow(false)
    val inForeground: StateFlow<Boolean> = _inForeground.asStateFlow()
    fun setInForeground(value: Boolean) { _inForeground.value = value; if (value) refreshTheme() }

    // Last of all: everything above is built by now. Starting the receiver earlier (while the properties below it were still empty) crashed the
    // app on launch whenever "always on" was chosen: it asks for the car's name, which did not exist yet.
    init { if (prefs.receiverAlways) phoneReceiver.start() }

    private companion object {
        /** Live readings: how long one turn with the adapter lasts before the dashboard's own readings get theirs. */
        const val LIVE_TURN_MS = 2_500L
        /** The main live readings (rpm, speed, load, throttle): read on every pass; the rest every few passes. */
        val FAST_LIVE_PIDS = setOf(0x04, 0x0C, 0x0D, 0x11)
        const val LOOKS = 4
        const val ACCENTS = 5
        const val SNOOZE_MS = 120_000L
        const val FUEL_SNOOZE_MS = 15 * 60_000L
    }
}

/** The gearbox computer's live blocks (found by "read the gearbox": it answers these after the normal session). */


/** The engine computer's own blocks that answered "read the gearbox" with live-looking data. */

