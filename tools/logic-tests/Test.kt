import android.content.Context
import com.sharkaawy.carlauncher.data.*
import com.sharkaawy.carlauncher.shared.*
import com.sharkaawy.carlauncher.media.*
import com.sharkaawy.carlauncher.obd.*
import com.sharkaawy.carlauncher.ui.components.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.abs

var checks = 0
var failures = 0

fun check(name: String, cond: Boolean, detail: () -> String = { "" }) {
    checks++
    if (!cond) { failures++; println("FAIL: $name ${detail()}") }
}
fun <T> eq(name: String, actual: T, expected: T) = check(name, actual == expected) { "expected=$expected actual=$actual" }
fun near(name: String, actual: Double, expected: Double, tol: Double = 1e-3) =
    check(name, abs(actual - expected) <= tol) { "expected=$expected actual=$actual" }

fun tmpDir(): File = File.createTempFile("cartest", "").apply { delete(); mkdirs() }

// ------------------------------------------------------------------ alerts
fun alertTests() {
    val t = Thresholds()

    // coolant: rising / falling with hysteresis
    run {
        val m = CarAlertMonitor()
        fun lv(v: Float) = m.evaluate(ObdData(coolant = v), t).firstOrNull { it.source == AlertSource.COOLANT }?.level ?: AlertLevel.NORMAL
        eq("coolant 90 normal", lv(90f), AlertLevel.NORMAL)
        eq("coolant 97.9 normal", lv(97.9f), AlertLevel.NORMAL)
        eq("coolant 98 warn", lv(98f), AlertLevel.WARN)
        eq("coolant 104 warn", lv(104f), AlertLevel.WARN)
        eq("coolant 105 danger", lv(105f), AlertLevel.DANGER)
        eq("coolant 103 stays danger (hyst)", lv(103f), AlertLevel.DANGER)
        eq("coolant 101 drops to warn", lv(101f), AlertLevel.WARN)
        eq("coolant 96 stays warn (hyst)", lv(96f), AlertLevel.WARN)
        eq("coolant 94 normal", lv(94f), AlertLevel.NORMAL)
        eq("coolant null normal", m.evaluate(ObdData(), t).isEmpty(), true)
    }
    // falling must never escalate
    run {
        val m = CarAlertMonitor()
        m.evaluate(ObdData(coolant = 100f), t) // WARN
        val a = m.evaluate(ObdData(coolant = 103.9f), t).first()
        eq("warn does not jump to danger below limit", a.level, AlertLevel.WARN)
    }
    // battery, engine off
    run {
        val m = CarAlertMonitor()
        val te = t.copy(batteryEngineOff = true)
        fun lv(v: Float, rpm: Float? = null) = m.evaluate(ObdData(voltage = v, rpm = rpm), te).firstOrNull { it.source == AlertSource.BATTERY }?.level ?: AlertLevel.NORMAL
        eq("by default the resting battery raises no alert", CarAlertMonitor().evaluate(ObdData(voltage = 10.9f, rpm = 0f), t).isEmpty(), true)
        eq("by default no alert with no rpm either", CarAlertMonitor().evaluate(ObdData(voltage = 11.0f), t).isEmpty(), true)
        eq("batt 12.4 ok", lv(12.4f), AlertLevel.NORMAL)
        eq("batt 11.9 ok", lv(11.9f), AlertLevel.NORMAL)
        eq("batt 11.8 warn", lv(11.8f), AlertLevel.WARN)
        eq("batt 11.0 danger", lv(11.0f), AlertLevel.DANGER)
        eq("batt 11.15 stays danger", lv(11.15f), AlertLevel.DANGER)
        eq("batt 11.3 warn", lv(11.3f), AlertLevel.WARN)
        eq("batt 12.1 normal", lv(12.1f), AlertLevel.NORMAL)
    }
    // battery, engine running => +0.8 V
    run {
        // judged once the engine has run for a few seconds
        fun lv(v: Float): AlertLevel {
            val m = CarAlertMonitor()
            m.evaluate(ObdData(voltage = v, rpm = 800f), t, null, 0L)
            return m.evaluate(ObdData(voltage = v, rpm = 800f), t, null, 9_000L).firstOrNull { it.source == AlertSource.BATTERY }?.level ?: AlertLevel.NORMAL
        }
        eq("cranking dip is not judged", CarAlertMonitor().evaluate(ObdData(voltage = 10.5f, rpm = 800f), t, null, 1_000L).isEmpty(), true)
        run {
            val m = CarAlertMonitor()
            m.evaluate(ObdData(voltage = 12.0f, rpm = 800f), t, null, 0L)
            eq("still settling at 7 s", m.evaluate(ObdData(voltage = 12.0f, rpm = 800f), t, null, 7_000L).isEmpty(), true)
            eq("judged at 8 s", m.evaluate(ObdData(voltage = 12.0f, rpm = 800f), t, null, 8_000L).firstOrNull()?.source, AlertSource.BATTERY)
            m.evaluate(ObdData(voltage = 12.0f, rpm = 0f), t, null, 9_000L)   // engine stops: the clock restarts
            eq("a restart has to settle again", m.evaluate(ObdData(voltage = 12.0f, rpm = 800f), t, null, 10_000L).isEmpty(), true)
        }
        eq("running 13.8 ok", lv(13.8f), AlertLevel.NORMAL)
        eq("running 12.7 ok", lv(12.7f), AlertLevel.NORMAL)
        eq("running 12.5 warn", lv(12.5f), AlertLevel.WARN)
        eq("running 11.7 danger", lv(11.7f), AlertLevel.DANGER)
        eq("same 12.5 engine-off is fine", CarAlertMonitor().evaluate(ObdData(voltage = 12.5f, rpm = 0f), t.copy(batteryEngineOff = true)).isEmpty(), true)
    }
    // fuel
    run {
        val m = CarAlertMonitor()
        fun lv(v: Float) = m.evaluate(ObdData(fuel = v), t).firstOrNull { it.source == AlertSource.FUEL }?.level ?: AlertLevel.NORMAL
        eq("fuel 40 ok", lv(40f), AlertLevel.NORMAL)
        eq("fuel 15 warn", lv(15f), AlertLevel.WARN)
        eq("fuel 8 danger", lv(8f), AlertLevel.DANGER)
        eq("fuel 9.5 stays danger", lv(9.5f), AlertLevel.DANGER)
        eq("fuel 16 stays warn", lv(16f), AlertLevel.WARN)
        eq("fuel 18 normal", lv(18f), AlertLevel.NORMAL)
    }
    // priority: higher level first, then source order
    run {
        val list = CarAlertMonitor().evaluate(ObdData(coolant = 110f, fuel = 14f, oil = 135f), t)
        eq("priority order", list.map { it.source }, listOf(AlertSource.COOLANT, AlertSource.OIL, AlertSource.FUEL))
        eq("danger first", list.first().level, AlertLevel.DANGER)
    }
    // custom thresholds are respected
    run {
        val custom = t.copy(coolantWarn = 90, coolantDanger = 95)
        eq("custom coolant 92 warn", CarAlertMonitor().evaluate(ObdData(coolant = 92f), custom).first().level, AlertLevel.WARN)
    }
    // speed limit
    run {
        val m = CarAlertMonitor()
        val limit = Thresholds(speedLimit = 120)
        fun lv(v: Float?) = m.evaluate(ObdData(), limit, v).firstOrNull { it.source == AlertSource.SPEED }?.level ?: AlertLevel.NORMAL
        eq("speed 119 ok", lv(119f), AlertLevel.NORMAL)
        eq("speed 120 warn", lv(120f), AlertLevel.WARN)
        eq("speed 145 warn", lv(145f), AlertLevel.WARN)
        eq("speed 150 danger (limit + 30 by default)", lv(150f), AlertLevel.DANGER)
        eq("speed 117 keeps warn after dropping from danger", lv(117f), AlertLevel.WARN)
        eq("speed 114 clears", lv(114f), AlertLevel.NORMAL)
        eq("unknown speed clears", lv(null), AlertLevel.NORMAL)
        eq("second warning is the one set", Thresholds(speedLimit = 100, speedDanger = 130).speedDangerAt(), 130)
        eq("second warning never at or under the limit", Thresholds(speedLimit = 100, speedDanger = 90).speedDangerAt(), 130)
        val own = Thresholds(speedLimit = 100, speedDanger = 120)
        eq("own danger speed 125", CarAlertMonitor().evaluate(ObdData(), own, 125f).first().level, AlertLevel.DANGER)
        eq("card knows the limit", CarAlertMonitor().evaluate(ObdData(), own, 116f).first().limit, 100f)
        eq("own tone wins", resolveTone(2, 0), 2)
        eq("general tone when none chosen", resolveTone(-1, 1), 1)
        eq("coolant and oil share a group", AlertSource.COOLANT.group(), AlertSource.OIL.group())
        eq("limit off ignores speed", CarAlertMonitor().evaluate(ObdData(), Thresholds(), 220f).isEmpty(), true)
    }
    // smoothing converges even when the raw value stops changing
    run {
        var s: Float? = null
        s = smooth(s, 20f, 0.25f)
        eq("ema first sample", s, 20f)
        s = smooth(s, 14f, 0.25f)
        near("ema one step", s!!.toDouble(), 18.5)
        repeat(20) { s = smooth(s, 14f, 0.25f) }
        check("ema converges to steady value", abs(s!! - 14f) < 0.1f) { "s=$s" }
    }
}

// ------------------------------------------------------------------ maintenance
fun maintenanceTests() {
    val t0 = 1_700_000_000_000L
    val day = Maintenance.DAY_MS
    val oil = MaintenanceItem("oil", 10_000, 6)

    eq("unknown", Maintenance.status(oil, 84_000.0, t0).state, DueState.UNKNOWN)

    val done = oil.copy(lastKm = 80_000.0, lastMs = t0)
    Maintenance.status(done, 84_000.0, t0).let {
        eq("ok state", it.state, DueState.OK)
        eq("km left", it.kmLeft, 6_000)
        eq("days left (6 mo)", it.daysLeft, 183)
        near("used fraction", it.usedFraction.toDouble(), 0.4)
    }
    eq("soon at 300 km left", Maintenance.status(done, 89_700.0, t0).state, DueState.SOON)
    eq("soon at exactly 500", Maintenance.status(done, 89_500.0, t0).state, DueState.SOON)
    eq("ok at 501 left", Maintenance.status(done, 89_499.0, t0).state, DueState.OK)
    eq("overdue at 0 left", Maintenance.status(done, 90_000.0, t0).state, DueState.OVERDUE)
    Maintenance.status(done, 90_380.0, t0).let {
        eq("overdue by 380", it.kmLeft, -380)
        eq("overdue state", it.state, DueState.OVERDUE)
        near("used fraction clamped", it.usedFraction.toDouble(), 1.0)
    }
    // time part decides when it comes first
    eq("soon by time (13 days)", Maintenance.status(done, 80_100.0, t0 + 170 * day).state, DueState.SOON)
    eq("ok by time (20 days)", Maintenance.status(done, 80_100.0, t0 + 162 * day).state, DueState.OK)
    eq("overdue by time", Maintenance.status(done, 80_100.0, t0 + 190 * day).state, DueState.OVERDUE)
    eq("overdue exactly at expiry", Maintenance.status(done, 80_100.0, t0 + (6 * Maintenance.DAYS_PER_MONTH * day).toLong()).state, DueState.OVERDUE)
    // time-only / km-only items
    val fluid = MaintenanceItem("brake_fluid", null, 24, lastMs = t0)
    Maintenance.status(fluid, 1.0, t0 + 100 * day).let {
        eq("time-only ok", it.state, DueState.OK)
        eq("time-only has no km", it.kmLeft, null)
    }
    val tires = MaintenanceItem("tires", 10_000, null, lastKm = 50_000.0)
    Maintenance.status(tires, 59_700.0, t0).let {
        eq("km-only soon", it.state, DueState.SOON)
        eq("km-only has no days", it.daysLeft, null)
    }
    // user corrects the odometer below the last-service reading: never negative progress, never crash
    Maintenance.status(done, 70_000.0, t0).let {
        eq("odo below last service ok", it.state, DueState.OK)
        near("fraction not negative", it.usedFraction.toDouble(), 0.0)
    }
    // only one of the two "last done" values known
    eq("only lastKm known still works", Maintenance.status(oil.copy(lastKm = 80_000.0), 89_800.0, t0).state, DueState.SOON)
    eq("only lastMs known still works", Maintenance.status(oil.copy(lastMs = t0), 0.0, t0 + 200 * day).state, DueState.OVERDUE)
}

fun maintenanceRepoTests() {
    val dir = tmpDir()
    val ctx = Context(dir)
    val t0 = 1_700_000_000_000L

    var repo = MaintenanceRepository(ctx)
    eq("defaults count", repo.items.value.size, Maintenance.defaults.size)
    check("all unknown at first", repo.items.value.all { it.lastKm == null && it.lastMs == null })

    repo.markDone("oil", 84_620.0, t0)
    repo.update("tires") { it.copy(intervalKm = 12_000) }
    repo.snooze("coolant", t0 + 5)

    repo = MaintenanceRepository(ctx)
    repo.items.value.first { it.id == "oil" }.let {
        near("persisted lastKm", it.lastKm!!, 84_620.0)
        eq("persisted lastMs", it.lastMs, t0)
    }
    eq("persisted interval edit", repo.items.value.first { it.id == "tires" }.intervalKm, 12_000)
    eq("persisted snooze", repo.items.value.first { it.id == "coolant" }.snoozedUntilMs, t0 + 5)
    eq("null interval stays null", repo.items.value.first { it.id == "brake_fluid" }.intervalKm, null)

    // a saved file that only knows some items: the rest come from defaults
    File(dir, "maintenance.json").writeText("""[{"id":"oil","km":9000,"months":5}]""")
    repo = MaintenanceRepository(ctx)
    eq("merge keeps all defaults", repo.items.value.size, Maintenance.defaults.size)
    eq("merge keeps saved value", repo.items.value.first { it.id == "oil" }.intervalKm, 9_000)

    // a corrupt file must not crash or lose the defaults
    File(dir, "maintenance.json").writeText("not json {{{")
    repo = MaintenanceRepository(ctx)
    eq("corrupt file falls back to defaults", repo.items.value, Maintenance.defaults)

    // marking done clears a snooze
    repo.snooze("oil", t0 + 1000)
    repo.markDone("oil", 1.0, t0)
    eq("done clears snooze", repo.items.value.first { it.id == "oil" }.snoozedUntilMs, 0L)

    // a corrected odometer start moves the service readings, and only those that have one
    val modBefore = repo.items.value.first { it.id == "oil" }.modMs
    repo.shiftKm(270_000.0)
    near("shift moves lastKm", repo.items.value.first { it.id == "oil" }.lastKm!!, 270_001.0)
    eq("shift leaves unknown readings", repo.items.value.first { it.id == "brake_fluid" }.lastKm, null)
    check("shift counts as a change", repo.items.value.first { it.id == "oil" }.modMs > modBefore)
}

fun odometerTests() {
    val ctx = Context(tmpDir())
    val prefs = Prefs(ctx)
    val speed = MutableStateFlow<Float?>(36f)

    prefs.odometerKm = 100_000.0
    val odo = Odometer(prefs, speed)
    check("odometer reads saved value", odo.km.value == 100_000.0)
    repeat(100) { odo.tick() }
    near("100 s at 36 km/h = 1 km", odo.km.value - 100_000.0, 1.0, 1e-6)

    // the reason it is a Double: 10 km/h for an hour at 100,000 km
    odo.set(100_000.0)
    speed.value = 10f
    repeat(3600) { odo.tick() }
    near("10 km/h for 1 h = 10 km (no float drop-out)", odo.km.value - 100_000.0, 10.0, 1e-6)

    speed.value = 2f
    val before = odo.km.value
    repeat(100) { odo.tick() }
    check("below 3 km/h not counted", odo.km.value == before)
    speed.value = null
    repeat(10) { odo.tick() }
    check("null speed not counted", odo.km.value == before)

    odo.flush()
    near("persisted", Prefs(ctx).odometerKm, before, 1e-9)

    // fixed start + distance driven
    val c2 = Context(tmpDir()); val p2 = Prefs(c2)
    p2.odometerKm = 50_000.0                       // an older version saved only the reading: it becomes the start
    val sp2 = MutableStateFlow<Float?>(36f)
    val o2 = Odometer(p2, sp2)
    near("old reading is the start", o2.startKm.value, 50_000.0, 1e-9)
    repeat(100) { o2.tick() }
    near("reading = start + driven", o2.km.value, 50_001.0, 1e-6)
    o2.setStart(40_000.0)
    near("changing the start moves the reading", o2.km.value, 40_001.0, 1e-6)
    o2.set(45_000.0)
    near("setting the reading keeps the driven part", o2.startKm.value, 44_999.0, 1e-6)
    o2.flush()
    val o3 = Odometer(Prefs(c2), sp2)
    near("start survives a restart", o3.startKm.value, 44_999.0, 1e-6)
    near("reading survives a restart", o3.km.value, 45_000.0, 1e-6)
}

fun routeLinkTests() {
    val a = RoutePoint(23.5880, 58.3829); val b = RoutePoint(23.6000, 58.4000)
    check("route under 2 points has no link", RouteLink.link(listOf(a)) == null)
    check("route under 150 m has no link", RouteLink.link(listOf(a, RoutePoint(23.58801, 58.38291))) == null)
    val pts = (0..59).map { RoutePoint(23.5880 + it * 0.0003, 58.3829 + it * 0.0003) }
    val link = RouteLink.link(pts)!!
    check("link has origin and destination", link.contains("origin=23.588000,58.382900") && link.contains("destination=23.605700,58.400600"))
    check("link has at most 8 waypoints", link.substringAfter("waypoints=").split("%7C").size == 8)
    eq("encode/decode", RouteLink.decode(RouteLink.encode(listOf(a, b))), listOf(a, b))
    check("two points make a link", RouteLink.link(listOf(a, b))?.contains("waypoints") == false)
}

// ------------------------------------------------------------------ trips
fun tripTests() {
    val dir = tmpDir()
    val ctx = Context(dir)
    val speed = MutableStateFlow<Float?>(null)
    val obd = MutableStateFlow(ObdData(coolant = 85f, rpm = 2000f, fuel = 50f))
    val rec = TripRecorder(TripStore(ctx), speed, obd)

    repeat(5) { rec.tick() }
    check("no trip while stopped", rec.live.value == null)

    speed.value = 36f
    repeat(100) { i ->
        if (i == 50) obd.value = obd.value.copy(coolant = 92f)
        if (i == 99) obd.value = obd.value.copy(fuel = 49f)
        rec.tick()
    }
    rec.live.value!!.let {
        near("live distance 1 km", it.distanceKm.toDouble(), 1.0, 1e-3)
        near("avg speed", it.avgSpeed.toDouble(), 36.0, 0.01)
        near("max speed", it.maxSpeed.toDouble(), 36.0)
        near("max coolant", it.maxCoolant!!.toDouble(), 92.0)
        near("max rpm", it.maxRpm!!.toDouble(), 2000.0)
        eq("fuel start", it.fuelStart, 50f)
        eq("fuel end", it.fuelEnd, 49f)
        near("fuel used %", it.fuelUsedPct!!.toDouble(), 1.0)
    }
    check("in-progress trip was auto-saved", rec.trips.value.isNotEmpty())

    // a short red light does not end the trip
    speed.value = 0f
    repeat(100) { rec.tick() }
    check("trip survives a stop", rec.live.value != null)
    speed.value = 36f
    repeat(10) { rec.tick() }
    check("same trip continues", rec.live.value!!.distanceKm > 1.0f)

    // the unit going to sleep (a long gap between ticks) ends the trip even though the timer never counted the stop
    run {
        var now = 1_000_000_000L
        val sp = MutableStateFlow<Float?>(36f)
        val r = TripRecorder(TripStore(Context(tmpDir())), sp, MutableStateFlow(ObdData()), clock = { now })
        repeat(100) { now += 1000; r.tick() }
        val first = r.live.value!!.id
        now += 8 * 3600_000L // parked overnight, unit asleep
        repeat(100) { now += 1000; r.tick() }
        check("new trip after sleep", r.live.value!!.id != first)
        eq("old trip kept", r.trips.value.count { it.id == first }, 1)
        eq("two trips in the list", r.trips.value.size, 2)
        near("new trip starts from zero", r.live.value!!.distanceKm.toDouble(), 1.0, 0.02)
        repeat(30) { now += 1000; r.tick() }
        eq("no extra trips while driving on", r.trips.value.size, 2)
    }

    // the engine switched off: 2 minutes of standing end it
    speed.value = 0f
    obd.value = obd.value.copy(rpm = 0f)
    repeat(119) { rec.tick() }
    check("not yet ended at 119 s", rec.live.value != null)
    rec.tick()
    check("ended at 120 s", rec.live.value == null)
    obd.value = obd.value.copy(rpm = 2000f)
    eq("one trip saved", rec.trips.value.size, 1)
    near("saved distance ~1.1 km", rec.trips.value[0].distanceKm.toDouble(), 1.1, 0.01)

    // callback for "parked": fires for real trips only
    val ended = mutableListOf<Trip>()
    rec.onTripEnded = { ended += it }
    speed.value = 36f
    repeat(100) { rec.tick() }
    speed.value = 0f
    obd.value = obd.value.copy(rpm = 0f)
    repeat(120) { rec.tick() }
    obd.value = obd.value.copy(rpm = 2000f)
    eq("onTripEnded fired once", ended.size, 1)
    check("onTripEnded got a real trip", ended[0].distanceKm > 0.9f)
    rec.onTripEnded = null
    rec.clear()
    // re-create the state the following checks expect: one saved trip
    speed.value = 36f
    repeat(110) { rec.tick() }
    speed.value = 0f
    repeat(900) { rec.tick() }

    // a tiny move is discarded (and its auto-save removed)
    speed.value = 36f
    repeat(20) { rec.tick() }
    speed.value = 0f
    repeat(900) { rec.tick() }
    eq("short trip discarded", rec.trips.value.size, 1)

    // survives restart
    eq("reload from disk", TripRecorder(TripStore(ctx), speed, obd).trips.value.size, 1)
    TripStore(ctx).load()[0].let {
        near("json distance", it.distanceKm.toDouble(), rec.trips.value[0].distanceKm.toDouble(), 1e-6)
        eq("json coolant", it.maxCoolant, 92f)
    }

    // flush saves a long-enough live trip, ignores a short one
    speed.value = 60f
    repeat(60) { rec.tick() } // 1 km
    rec.flush()
    eq("flush saved live trip", rec.trips.value.size, 2)

    rec.clear()
    eq("cleared", rec.trips.value.size, 0)
    eq("cleared on disk", TripStore(ctx).load().size, 0)

    // consumption estimate
    val trip = Trip(1, 0, 3_600_000, distanceKm = 10f, fuelStart = 60f, fuelEnd = 58f)
    near("L/100km", trip.consumptionL100(64)!!.toDouble(), 12.8, 1e-3)
    eq("too short", trip.copy(distanceKm = 2f).consumptionL100(64), null)
    eq("too little fuel", trip.copy(fuelEnd = 59f).consumptionL100(64), null)
    eq("no fuel data", trip.copy(fuelStart = null).consumptionL100(64), null)
    eq("refuel mid trip", trip.copy(fuelEnd = 80f).fuelUsedPct, null)
    // JSON with all-null optionals
    val store = TripStore(Context(tmpDir()))
    store.save(listOf(Trip(7, 1, 2, 3f, 4f, 5)))
    store.load()[0].let { eq("json nulls", it.maxCoolant, null); eq("json id", it.id, 7L) }
}

// ------------------------------------------------------------------ ELM327
class ScriptedTransport(private val responses: Map<String, String>, private val silent: Boolean = false) : ObdTransport {
    private val buf = ArrayDeque<Int>()
    val sent = mutableListOf<String>()
    override val input = object : InputStream() {
        override fun read() = if (buf.isEmpty()) -1 else buf.removeFirst()
        override fun available() = buf.size
    }
    override val output = object : OutputStream() {
        private val cur = StringBuilder()
        override fun write(b: Int) {
            if (b.toChar() == '\r') {
                val cmd = cur.toString(); cur.clear(); sent += cmd
                if (!silent) ("${responses[cmd] ?: "NO DATA"}\r\r>").forEach { buf.add(it.code) }
            } else cur.append(b.toChar())
        }
    }
    override fun connect() {}
    override fun close() {}
}

fun liveMapTests() {
    val o = GeoPoint(30.0, 31.0)
    val north = GeoPoint(30.001, 31.0)   // ~110 m north
    val east = GeoPoint(30.0, 31.001)    // ~96 m east
    near("north is ~110 m", distanceMeters(o, north), 110.5, 1.0)
    near("bearing north", bearingDegrees(o, north), 0.0, 0.5)
    near("bearing east", bearingDegrees(o, east), 90.0, 0.5)
    near("bearing south-west wraps", bearingDegrees(o, GeoPoint(29.999, 30.999)), 220.0, 3.0)
    val (x1, y1) = toHeadingUp(o, north, 0.0)
    near("north when heading north: ahead", y1.toDouble(), 110.5, 1.0); near("north when heading north: centred", x1.toDouble(), 0.0, 0.5)
    val (x2, y2) = toHeadingUp(o, north, 90.0)
    near("north when heading east: on the left", x2.toDouble(), -110.5, 1.0); near("north when heading east: level", y2.toDouble(), 0.0, 0.5)
    val (x3, y3) = toHeadingUp(o, east, 90.0)
    near("east when heading east: ahead", y3.toDouble(), 96.4, 1.0); near("east when heading east: centred", x3.toDouble(), 0.0, 0.5)

    val track = LiveTrack(maxPoints = 3, minStepM = 8.0)
    track.add(o)
    eq("first point kept", track.state.value.points.size, 1)
    track.add(GeoPoint(30.00002, 31.0))   // ~2 m: GPS jitter
    eq("jitter ignored", track.state.value.points.size, 1)
    track.add(north)
    eq("moved point added", track.state.value.points.size, 2)
    near("heading follows movement", track.state.value.headingDeg, 0.0, 0.5)
    track.add(GeoPoint(30.001, 31.001))
    near("heading turns east", track.state.value.headingDeg, 90.0, 0.5)
    track.add(GeoPoint(30.002, 31.001)); track.add(GeoPoint(30.003, 31.001))
    eq("history capped", track.state.value.points.size, 3)

    eq("no MAF -> no consumption", liveConsumption(null, 60f), null)
    val moving = liveConsumption(10f, 100f) as Consumption.PerHundredKm
    near("10 g/s at 100 km/h", moving.value.toDouble(), 3.29, 0.02)
    val idle = liveConsumption(2.5f, 0f) as Consumption.PerHour
    near("idle 2.5 g/s", idle.value.toDouble(), 0.822, 0.01)
    eq("crawling counts as standing", liveConsumption(2f, 3f) is Consumption.PerHour, true)
    eq("nonsense flow", liveConsumption(-1f, 50f), null)
    eq("range", estimatedRangeKm(50f, 64, 8.0f), 400)
    eq("range unknown", estimatedRangeKm(50f, 64, null), null)
    eq("range empty tank", estimatedRangeKm(0f, 64, 8f), null)
    eq("MAF decode", Pid.MAF.decode(intArrayOf(0x03, 0xE8)).toDouble(), 10.0)
    eq("coordinates place", SavedPlace(1, "x", "30.5, 31.25").geoPoint(), GeoPoint(30.5, 31.25))
    eq("address place has no point", SavedPlace(1, "x", "Cairo Tower").geoPoint(), null)
}

fun tileMathTests() {
    eq("lon 0 at zoom 1 is the middle", TileMath.worldX(0.0, 1), 256.0)
    near("lat 0 at zoom 1 is the middle", TileMath.worldY(0.0, 1), 256.0)
    eq("Muscat tile x at zoom 10", (TileMath.worldX(58.54, 10) / TileMath.SIZE).toInt(), 678)
    check("tile y at zoom 10 is in the world", (TileMath.worldY(23.59, 10) / TileMath.SIZE).toInt() in 0..1023)
    check("closer view picks a higher zoom", TileMath.zoomFor(2.0, 23.5) > TileMath.zoomFor(0.2, 23.5))
    check("zoom stays in range", TileMath.zoomFor(1e9, 23.5) == TileMath.MAX_ZOOM && TileMath.zoomFor(1e-9, 23.5) == TileMath.MIN_ZOOM)
    val cx = (TileMath.worldX(58.54, 12) / TileMath.SIZE).toInt()
    val cy = (TileMath.worldY(23.59, 12) / TileMath.SIZE).toInt()
    check("area includes the tile under the car", (cx to cy) in TileMath.tilesAround(23.59, 58.54, 1000.0, 12))
    check("bigger radius, more tiles", TileMath.tilesAround(23.59, 58.54, 20_000.0, 14).size > TileMath.tilesAround(23.59, 58.54, 2_000.0, 14).size)
    eq("keys differ per tile", TileMath.key(12, 5, 6) != TileMath.key(12, 6, 5), true)
    check("zoom 15 radius 20 km stays a sane count", TileMath.tilesAround(23.59, 58.54, 20_000.0, 15).size < 2500)
}

fun welcomeAndSpeedBeepTests() {
    val min = 60_000L
    check("first time greets", welcomeDue(1_000_000, 0))
    check("not again within 3 minutes", !welcomeDue(1_000_000 + 2 * min, 1_000_000))
    check("again after 3 minutes", welcomeDue(1_000_000 + 3 * min, 1_000_000))
    check("clock set back greets", welcomeDue(500_000, 1_000_000))

    eq("beep off", speedBeepWaitMs(10 * min, 0, 0), null)
    eq("first beep now", speedBeepWaitMs(10 * min, 0, 5), 0L)
    eq("next beep in 3 min", speedBeepWaitMs(12 * min, 10 * min, 5), 3 * min)
    eq("due again after 5 min", speedBeepWaitMs(15 * min, 10 * min, 5), 0L)
    eq("clock set back beeps", speedBeepWaitMs(5 * min, 10 * min, 5), 0L)

    val samples = chimeSamples(22_050)
    check("chime is about 1.6 s", samples.size in 30_000..40_000)
    check("chime is audible", samples.maxOf { kotlin.math.abs(it.toInt()) } > 3_000)
    check("chime does not clip", samples.maxOf { kotlin.math.abs(it.toInt()) } < 32_000)
    check("chime fades out", samples.takeLast(200).maxOf { kotlin.math.abs(it.toInt()) } < 500)
}

fun fuelFlowTests() {
    near("air from manifold pressure", estimateAirflowGs(100f, 3000f, 27f, 2.4f).toDouble(), 59.2, 0.3)
    near("half the pressure, half the air", estimateAirflowGs(50f, 3000f, 27f, 2.4f).toDouble(), 29.6, 0.2)
    eq("engine stopped burns nothing", estimateAirflowGs(100f, 0f, 27f, 2.4f), 0f)
    near("cruise ~5 L/h", fuelFlowLph(null, 40f, 2000f, 30f, 2.4f)!!.toDouble(), 5.1, 0.4)
    near("air-flow sensor wins", fuelFlowLph(10f, 99f, 9999f, 99f, 2.4f)!!.toDouble(), 3.287, 0.01)
    eq("nothing to work with", fuelFlowLph(null, null, 2000f, 30f, 2.4f), null)
    eq("no engine speed", fuelFlowLph(null, 40f, null, 30f, 2.4f), null)
    val moving = consumptionFromFlow(5f, 100f) as Consumption.PerHundredKm
    near("5 L/h at 100 km/h", moving.value.toDouble(), 5.0, 0.001)
    check("standing gives L/h", consumptionFromFlow(1.2f, 0f) is Consumption.PerHour)
    eq("unknown flow", consumptionFromFlow(null, 50f), null)

    // The trip adds up the fuel burnt second by second.
    val sp = MutableStateFlow<Float?>(36f)
    val rec = TripRecorder(TripStore(Context(tmpDir())), sp, MutableStateFlow(ObdData(rpm = 2000f)), { 1.8f })
    repeat(360) { rec.tick() }
    val live = rec.live.value!!
    near("fuel burnt", live.usedLiters.toDouble(), 0.18, 0.001)
    near("trip average L/100", live.avgConsumptionL100(64)!!.toDouble(), 5.0, 0.05)
    eq("short trips are not averaged", Trip(1, 0, 1, distanceKm = 0.2f, usedLiters = 0.05f).avgConsumptionL100(64), null)
    near("falls back on the fuel level", Trip(1, 0, 1, distanceKm = 100f, fuelStart = 80f, fuelEnd = 70f).avgConsumptionL100(60)!!.toDouble(), 6.0, 0.01)
    eq("no data, no average", TripRecorder(TripStore(Context(tmpDir())), sp, MutableStateFlow(ObdData())).also { repeat(120) { _ -> it.tick() } }.live.value!!.usedLiters, 0f)
}

fun mapAndYoutubeTests() {
    val json = """{"items":[{"id":{"kind":"youtube#video","videoId":"abc123"},"snippet":{"title":"Tom &amp; Jerry &#39;best&#39;","channelTitle":"Fun &quot;TV&quot;","thumbnails":{"default":{"url":"https://i/d.jpg"},"medium":{"url":"https://i/m.jpg"}}}},
        {"id":{"kind":"youtube#channel","channelId":"c"},"snippet":{"title":"not a video"}},
        {"id":{"videoId":"zzz"},"snippet":{"title":"no thumb","channelTitle":"X"}}]}"""
    val found = parseSearch(json)
    eq("only videos are kept", found.map { it.id }, listOf("abc123", "zzz"))
    eq("title unescaped", found[0].title, "Tom & Jerry 'best'")
    eq("channel unescaped", found[0].channel, "Fun \"TV\"")
    eq("medium thumbnail preferred", found[0].thumb, "https://i/m.jpg")
    eq("no thumbnail", found[1].thumb, null)
    eq("empty reply", parseSearch("{}"), emptyList())
    eq("quota", parseFailure(403, "{\"error\":{\"message\":\"quota\",\"errors\":[{\"reason\":\"quotaExceeded\"}]}}").problem, SearchProblem.QUOTA)
    eq("bad key", parseFailure(400, "{\"error\":{\"message\":\"API key not valid. Please pass a valid API key.\",\"errors\":[{\"reason\":\"badRequest\"}]}}").problem, SearchProblem.BAD_KEY)
    eq("api not enabled", parseFailure(403, "{\"error\":{\"message\":\"YouTube Data API v3 has not been used in project 1 before or it is disabled.\",\"errors\":[{\"reason\":\"accessNotConfigured\"}]}}").problem, SearchProblem.NOT_ENABLED)
    eq("android restriction", parseFailure(403, "{\"error\":{\"message\":\"Requests from this Android client application <empty> are blocked.\",\"errors\":[{\"reason\":\"forbidden\"}]}}").problem, SearchProblem.RESTRICTED)
    eq("referer restriction", parseFailure(403, "{\"error\":{\"message\":\"Requests from referer <empty> are blocked.\",\"errors\":[{\"reason\":\"forbidden\"}]}}").problem, SearchProblem.RESTRICTED)
    eq("the message is kept", parseFailure(403, "{\"error\":{\"message\":\"Requests from referer <empty> are blocked.\"}}").detail, "Requests from referer <empty> are blocked.")
    eq("garbage body", parseFailure(500, "<html>").problem, SearchProblem.OTHER)
    eq("search needs a key", (YouTubeApi.search("x", null) as SearchResult.Failed).problem, SearchProblem.NO_KEY)
    check("search url is encoded", searchUrl("a b&c", "K").contains("q=a+b%26c"))
}

fun bleTests() {
    fun u(id: Int) = java.util.UUID.fromString(String.format("0000%04x-0000-1000-8000-00805f9b34fb", id))
    fun ch(svc: Int, id: Int, n: Boolean, w: Boolean) = GattChannel(u(svc), u(id), n, w)
    val vgate = listOf(ch(0x1800, 0x2A00, false, false), ch(0xFFF0, 0xFFF1, true, false), ch(0xFFF0, 0xFFF2, false, true))
    val (n1, w1) = pickUartChannel(vgate)!!
    eq("FFF0 notify", n1.uuid, u(0xFFF1)); eq("FFF0 write", w1.uuid, u(0xFFF2))
    val ffe = listOf(ch(0xFFE0, 0xFFE1, true, true))
    val (n2, w2) = pickUartChannel(ffe)!!
    eq("FFE1 both", n2.uuid == w2.uuid && n2.uuid == u(0xFFE1), true)
    val unknown = listOf(ch(0x1800, 0x2A00, true, true), ch(0xABCD, 0x0001, true, false), ch(0xABCD, 0x0002, false, true))
    eq("unknown service used", pickUartChannel(unknown)?.first?.service, u(0xABCD))
    eq("known beats unknown", pickUartChannel(unknown + vgate)?.first?.service, u(0xFFF0))
    eq("nothing usable", pickUartChannel(listOf(ch(0x1800, 0x2A00, true, true), ch(0x180F, 0x2A19, true, false))), null)
    eq("chunks", chunks(ByteArray(45) { it.toByte() }, 20).map { it.size }, listOf(20, 20, 5))
    eq("chunks empty", chunks(ByteArray(0), 20).size, 0)
    val q = ByteQueueInputStream()
    q.push(byteArrayOf(0x41, 0xFF.toByte(), 0x3E))
    eq("queue available", q.available(), 3)
    eq("queue bytes", listOf(q.read(), q.read(), q.read()), listOf(0x41, 0xFF, 0x3E))
    eq("empty reads -1", q.read(), -1)
    eq("empty open stream has nothing", q.available(), 0)
    q.close()
    eq("closed stream wakes a poller", q.available(), 1)
    eq("kinds", listOf(1, 2, 3, 0).map { btKind(it) }, listOf(BtKind.CLASSIC, BtKind.LE, BtKind.DUAL, BtKind.UNKNOWN))
}

fun promptTests() {
    fun stream(text: String, hangUp: Boolean = false) = object : InputStream() {
        private val buf = ArrayDeque(text.map { it.code })
        override fun read() = if (buf.isEmpty()) -1 else buf.removeFirst()
        override fun available() = if (buf.isEmpty() && hangUp) 1 else buf.size
    }
    eq("prompt after banner", runCatching { awaitPrompt(stream("ELM327 v1.5\r\r>"), 200) }.isSuccess, true)
    eq("silent adapter times out", runCatching { awaitPrompt(stream(""), 60) }.exceptionOrNull()?.message, "no answer from the adapter")
    eq("hang up is reported", runCatching { awaitPrompt(stream("", hangUp = true), 200) }.exceptionOrNull()?.message, "the adapter hung up")
}

fun elmTests() {
    val base = mapOf("ATZ" to "ELM327 v1.5", "ATE0" to "OK", "ATL0" to "OK", "ATS0" to "OK", "ATH0" to "OK", "ATSP0" to "OK")
    fun client(extra: Map<String, String>) = Elm327(ScriptedTransport(base + extra)).also { it.open() }

    val c = client(mapOf(
        "010C" to "41 0C 1A F8", "010D" to "410D3C", "0105" to "41057B", "012F" to "412F80",
        "0142" to "41423528", "015C" to "415C82",
    ))
    near("rpm", c.read(Pid.RPM)!!.toDouble(), 1726.0)
    near("speed", c.read(Pid.SPEED)!!.toDouble(), 60.0)
    near("coolant", c.read(Pid.COOLANT)!!.toDouble(), 83.0)
    near("fuel", c.read(Pid.FUEL)!!.toDouble(), 50.196, 1e-2)
    near("voltage", c.read(Pid.VOLTAGE)!!.toDouble(), 13.608, 1e-3)
    near("oil", c.read(Pid.OIL)!!.toDouble(), 90.0)
    eq("unsupported pid -> null", c.read(Pid.LOAD), null)

    val odd = client(mapOf(
        "010D" to "SEARCHING...\r410D3C", "010C" to "010C\r410C0BB8", "0105" to "7F0112",
        "012F" to "412F", "0142" to "4142ZZZZ", "0104" to "410D3C",
        "010F" to "410F3C\r410F50", "015C" to "UNABLE TO CONNECT",
    ))
    near("searching prefix", odd.read(Pid.SPEED)!!.toDouble(), 60.0)
    near("echo on", odd.read(Pid.RPM)!!.toDouble(), 750.0)
    eq("negative response", odd.read(Pid.COOLANT), null)
    eq("truncated", odd.read(Pid.FUEL), null)
    eq("garbage hex", odd.read(Pid.VOLTAGE), null)
    eq("answer for a different pid", odd.read(Pid.LOAD), null)
    eq("unable to connect", odd.read(Pid.OIL), null)
    near("two ECUs: first wins", odd.read(Pid.INTAKE)!!.toDouble(), 20.0)

    val tr = ScriptedTransport(base + mapOf("010D" to "410D00"))
    Elm327(tr).also { it.open() }.read(Pid.SPEED)
    check("init commands sent in order", tr.sent.take(6) == listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0")) { "${tr.sent}" }

    // dead adapter: IOException, not a hang
    val t0 = System.nanoTime()
    val silent = Elm327(ScriptedTransport(emptyMap(), silent = true))
    var threw = false
    try { silent.read(Pid.SPEED) } catch (e: IOException) { threw = true }
    check("silent adapter times out with IOException", threw)
    val secs = (System.nanoTime() - t0) / 1e9
    check("timeout is bounded (~5 s)", secs in 4.5..6.5) { "took $secs s" }
}

fun diagnosticsTests() {
    eq("supported 00", Diagnostics.parseSupported("41 00 BE 1F A8 13", 0)!!.take(8), listOf(1, 3, 4, 5, 6, 7, 12, 13))
    check("supported 00 has 0x20 (next block)", 0x20 in Diagnostics.parseSupported("41 00 BE 1F A8 13", 0)!!)
    eq("supported 20 offset", Diagnostics.parseSupported("41 20 80 00 00 00", 0x20)!!.toList(), listOf(0x21))
    eq("supported none", Diagnostics.parseSupported("NO DATA", 0), null)

    // readiness: lamp on, 2 codes; misfire ready, fuel system not ready; catalyst + evap supported (evap not ready)
    val r = Diagnostics.parseReadiness("41 01 82 23 05 04")!!
    eq("readiness mil", r.mil, MilStatus(true, 2))
    eq("readiness monitors", r.monitors.map { it.en to it.ready }, listOf(
        "Misfire" to true, "Fuel system" to false, "Catalyst" to true, "Evaporative system" to false))
    check("diesel flag switches test names", Diagnostics.parseReadiness("41 01 00 08 01 00")!!.monitors.map { it.en } == listOf("NMHC catalyst"))
    eq("readiness junk", Diagnostics.parseReadiness("NO DATA"), null)

    // VIN over CAN (multi-frame) and over a legacy protocol
    eq("vin can", Diagnostics.parseInfoText("014\r0: 49 02 01 4B 4D 48\r1: 4A 55 34 31 44 46 46\r2: 31 32 33 34 35 36 37", 2), "KMHJU41DFF1234567".take(17))
    eq("vin legacy", Diagnostics.parseInfoText("49 02 01 00 00 00 4B\r49 02 02 4D 48 4A 55\r49 02 03 34 31 44 46\r49 02 04 46 31 32 33\r49 02 05 34 35 36 37", 2), "KMHJU41DFF1234567")
    eq("vin none", Diagnostics.parseInfoText("NO DATA", 2), null)
    eq("calibration text", Diagnostics.parseInfoText("49 04 01 41 42 43 00 00", 4), "ABC")

    eq("freeze code", Diagnostics.parseFreezeCode("42 02 00 01 33"), "P0133")
    eq("freeze none", Diagnostics.parseFreezeCode("42 02 00 00 00"), null)
    eq("pending header", Dtc.parseStored("47 02 01 33 03 00", true, "47"), listOf("P0133", "P0300"))
    eq("permanent header ignores 43", Dtc.parseStored("43 01 01 33", true, "4A"), emptyList<String>())

    fun spec(pid: Int) = PidTable.byPid(pid)!!
    eq("coolant text", spec(0x05).format(intArrayOf(0x7B), false), "83 °C")
    eq("rpm text", spec(0x0C).format(intArrayOf(0x1A, 0xF8), false), "1726 rpm")
    eq("trim text", spec(0x06).format(intArrayOf(0x90), false), "12.5 %")
    eq("o2 text", spec(0x14).format(intArrayOf(0x5A, 0xFF), false), "0.45 V")
    eq("maf text", spec(0x10).format(intArrayOf(0x01, 0xF4), false), "5.00 g/s")
    eq("fuel status ar", spec(0x03).format(intArrayOf(2, 0), true), "حلقة مغلقة (بيعتمد على حساس الأكسجين)")
    eq("fuel type", spec(0x51).format(intArrayOf(1), false), "Gasoline")
    check("pids are unique", PidTable.all.map { it.pid }.toSet().size == PidTable.all.size)

    // a whole scan against a scripted car
    val base = mapOf("ATZ" to "ELM327 v1.5", "ATE0" to "OK", "ATL0" to "OK", "ATS0" to "OK", "ATH0" to "OK", "ATSP0" to "OK")
    val car = Elm327(ScriptedTransport(base + mapOf(
        "ATDPN" to "A6", "ATDP" to "ISO 15765-4 (CAN 11/500)", "ATI" to "ELM327 v1.5", "ATRV" to "12.4V",
        "03" to "43 01 01 33", "07" to "NO DATA", "0A" to "47 00", "0101" to "41 01 81 07 E5 00",
        "020200" to "42 02 00 01 33", "02040 0".replace(" ", "") to "420400 80", "020C00" to "420C00 1AF8",
        "0100" to "41 00 18 18 80 01", "0104" to "41 04 80", "0120" to "41 20 00 00 00 00",
        "0105" to "41 05 7B", "0111" to "41 11 33", "010C" to "41 0C 1A F8",
        "0902" to "014\r0: 49 02 01 4B 4D 48\r1: 4A 55 34 31 44 46 46\r2: 31 32 33 34 35 36 37",
    ))).also { it.open() }
    val steps = mutableListOf<Int>()
    val scan = car.fullScan { steps += it }
    eq("scan stored", scan.stored, listOf("P0133"))
    eq("scan pending", scan.pending, emptyList<String>())
    eq("scan mil", scan.mil, MilStatus(true, 1))
    eq("scan freeze code", scan.freezeCode, "P0133")
    eq("scan freeze readings", scan.freeze.map { it.spec.pid to it.text(false) }, listOf(0x04 to "50 %", 0x0C to "1726 rpm"))
    eq("scan supported has 0x05", 0x05 in scan.supported, true)
    eq("scan live readings", scan.readings.map { it.spec.pid }, listOf(0x04, 0x05, 0x0C, 0x11))
    eq("scan vin", scan.vin, "KMHJU41DFF1234567")
    eq("scan adapter", scan.adapter, "ELM327 v1.5")
    eq("scan volts", scan.adapterVolts, "12.4V")
    eq("scan protocol", scan.protocol, "ISO 15765-4 (CAN 11/500)")
    check("scan reports its steps in order", steps == steps.sorted() && steps.first() == SCAN_STEP_CODES && steps.last() == SCAN_STEP_INFO)

    // analysis, history and comparison
    fun reading(pid: Int, vararg b: Int) = PidReading(PidTable.byPid(pid)!!, b)
    fun data(
        stored: List<String> = emptyList(), mil: Boolean = false, readings: List<PidReading> = emptyList(),
        monitors: List<Monitor> = emptyList(), volts: String? = null,
    ) = ScanData(
        mil = MilStatus(mil, stored.size), stored = stored, pending = emptyList(), permanent = emptyList(),
        freezeCode = null, freeze = emptyList(), readiness = Readiness(MilStatus(mil, stored.size), monitors), readings = readings,
        supported = readings.map { it.spec.pid }.toSet(), vin = null, calibration = null, ecuName = null, protocol = null, adapter = null, adapterVolts = volts,
    )
    eq("healthy car", ScanAnalysis.findings(data(readings = listOf(reading(0x07, 0x80), reading(0x0C, 0x0D, 0xAC), reading(0x42, 0x37, 0x0C)))).map { it.level }, listOf(0))
    val lean = ScanAnalysis.findings(data(readings = listOf(reading(0x07, 0xA0))))   // +25%
    eq("lean trim is danger", lean.first().level, 2)
    check("lean trim text names a leak", lean.first().en.contains("air leak"))
    eq("rich trim warns", ScanAnalysis.findings(data(readings = listOf(reading(0x09, 0x6C)))).first().level, 1)
    eq("mil + code", ScanAnalysis.findings(data(stored = listOf("P0133"), mil = true)).map { it.level }, listOf(2))
    check("mil with a maker code only", ScanAnalysis.findings(data(stored = listOf("P1234"), mil = true)).any { it.en.contains("carmaker") })
    check("cold engine: trims not judged", ScanAnalysis.findings(data(readings = listOf(reading(0x07, 0xA0), reading(0x05, 90)))).none { it.en.contains("trim") })
    check("open loop: trims not judged", ScanAnalysis.findings(data(readings = listOf(reading(0x07, 0xA0), reading(0x03, 1, 0)))).none { it.en.contains("trim") })
    check("engine off: trims not judged", ScanAnalysis.findings(data(readings = listOf(reading(0x07, 0xA0), reading(0x0C, 0, 0)))).none { it.en.contains("trim (") })
    check("short + long trim add up", ScanAnalysis.findings(data(readings = listOf(reading(0x06, 0x8D), reading(0x07, 0x8A)))).any { it.level == 1 && it.en.contains("+18") })
    eq("average bytes", Diagnostics.average(listOf(intArrayOf(0x80), intArrayOf(0x84), intArrayOf(0x88))).toList(), listOf(0x84))
    eq("average words", Diagnostics.average(listOf(intArrayOf(0x37, 0x0C), intArrayOf(0x37, 0x10))).toList(), listOf(0x37, 0x0E))
    val adv = listOf("P0301", "P0442", "P0171", "P0118", "P0562", "U0100", "P1234", "B1234").map { CodeAdvice.of(it) }
    eq("advice severity", adv.map { it.severity }, listOf(2, 0, 1, 1, 1, 1, 1, 1))
    eq("advice system", adv.map { it.system }, listOf(CarSystem.ENGINE, CarSystem.EMISSIONS, CarSystem.FUEL, CarSystem.COOLING, CarSystem.BATTERY, CarSystem.ENGINE, CarSystem.ENGINE, null))
    check("advice causes", adv[0].causesEn!!.contains("cylinder 1") && adv[1].causesEn!!.contains("fuel cap") && adv[7].causesEn == null)
    check("misfire drive advice", adv[0].drive(false, false).contains("flashes"))
    val warm = listOf(reading(0x05, 130), reading(0x0C, 0x0D, 0xAC), reading(0x42, 0x37, 0x0C), reading(0x07, 0x80))
    eq("verdict healthy", ScanAnalysis.verdict(data(readings = warm)).level, 0)
    eq("verdict medium code", ScanAnalysis.verdict(data(stored = listOf("P0171"), readings = warm)).level, 1)
    eq("verdict misfire", ScanAnalysis.verdict(data(stored = listOf("P0300"), mil = true, readings = warm)).level, 2)
    eq("verdict overheating", ScanAnalysis.verdict(data(readings = listOf(reading(0x05, 150)))).level, 3)
    val sys = ScanAnalysis.systems(data(stored = listOf("P0171"), readings = warm + reading(0x06, 0x80)))
    eq("systems levels", sys.map { it.level }, listOf(0, 1, 0, 0, -1, 0))
    check("systems lines", sys[2].en.contains("14.1 V") && sys[3].en.contains("90°") && sys[1].en.startsWith("P0171"))
    eq("systems unknown", ScanAnalysis.systems(data()).map { it.level }, listOf(-1, -1, -1, -1, -1, 0))
    check("weak charging while running", ScanAnalysis.findings(data(readings = listOf(reading(0x0C, 0x0D, 0xAC), reading(0x42, 0x2D, 0xE0)))).any { it.level == 2 && it.en.contains("Charging") })
    check("weak battery engine off", ScanAnalysis.findings(data(volts = "11.2V")).any { it.level == 2 && it.en.contains("Battery") })
    check("normal battery engine off", ScanAnalysis.findings(data(volts = "12.6V")).all { it.level == 0 })
    check("unfinished tests are only information soon after clearing", ScanAnalysis.findings(data(monitors = listOf(Monitor("ا", "Catalyst", false)))).all { it.level == 0 })
    check("unfinished tests after many km warn", ScanAnalysis.findings(data(monitors = listOf(Monitor("ا", "Catalyst", false)), readings = listOf(reading(0x31, 0x02, 0x58)))).any { it.level == 1 })

    val before = data(stored = listOf("P0133"), readings = listOf(reading(0x07, 0x80), reading(0x42, 0x32, 0xC8)), monitors = listOf(Monitor("ا", "Catalyst", false)))
    val after = data(stored = listOf("P0300"), readings = listOf(reading(0x07, 0xA0), reading(0x42, 0x32, 0xD0)), monitors = listOf(Monitor("ا", "Catalyst", true)))
    val diff = compareScans(before, after)
    eq("diff new codes", diff.newCodes, listOf("P0300"))
    eq("diff gone codes", diff.goneCodes, listOf("P0133"))
    eq("diff only the trim moved", diff.changes.map { it.after.spec.pid }, listOf(0x07))
    eq("diff test finished", diff.readiness.map { it.first.en to it.second }, listOf("Catalyst" to true))
    check("same scan has no diff", compareScans(before, before).isEmpty)

    val dir = java.nio.file.Files.createTempDirectory("scans").toFile()
    val store = ScanStore(Context(dir))
    store.save(listOf(SavedScan(2000, after), SavedScan(1000, before)))
    val loaded = ScanStore(Context(dir)).load()
    eq("history size", loaded.size, 2)
    eq("history order and id", loaded.map { it.id }, listOf(2000L, 1000L))
    eq("history codes", loaded[0].data.stored, listOf("P0300"))
    eq("history readings", loaded[0].data.readings.map { it.text(false) }, after.readings.map { it.text(false) })
    eq("history readiness", loaded[1].data.readiness!!.monitors.map { it.en to it.ready }, listOf("Catalyst" to false))
    store.save(List(40) { SavedScan(it.toLong(), before) })
    eq("history is capped", ScanStore(Context(dir)).load().size, ScanStore.MAX)
    java.io.File(dir, "scans.json").writeText("garbage")
    eq("corrupt history", ScanStore(Context(dir)).load().size, 0)
    val report = scanToText(after, 0, false)
    check("report lists codes and findings", report.contains("P0300") && report.contains("Findings") && report.contains("Catalyst"))

    // live alerts from the new PIDs
    val mon = CarAlertMonitor()
    val th = Thresholds()
    eq("no mil, no alert", mon.evaluate(ObdData(milByte = 3f), th).map { it.source }, emptyList<AlertSource>())
    eq("mil alert", mon.evaluate(ObdData(milByte = 130f), th).map { it.source }, listOf(AlertSource.CHECK_ENGINE))
    eq("trim warn", CarAlertMonitor().evaluate(ObdData(ltft = -18f), th).map { it.source to it.level }, listOf(AlertSource.FUEL_TRIM to AlertLevel.WARN))
    eq("trim danger", CarAlertMonitor().evaluate(ObdData(ltft = 26f), th).first().level, AlertLevel.DANGER)
    eq("smart alerts can be off", CarAlertMonitor().evaluate(ObdData(ltft = 26f, milByte = 130f), th.copy(smart = false)), emptyList<CarAlert>())
    eq("milOn", listOf(ObdData(milByte = 130f).milOn, ObdData(milByte = 3f).milOn, ObdData().milOn), listOf(true, false, null))
    check("ltft decodes", Math.abs(Pid.LTFT.decode(intArrayOf(0x90)) - 12.5f) < 0.01f)

    // a silent car (nothing answers): empty result, no crash
    val mute = Elm327(ScriptedTransport(base)).also { it.open() }.fullScan()
    eq("mute car: no codes", mute.stored, emptyList<String>())
    eq("mute car: no readings", mute.readings, emptyList<PidReading>())
    eq("mute car: no vin", mute.vin, null)
}

fun dtcTests() {
    eq("decode P0133", Dtc.decode(0x01, 0x33), "P0133")
    eq("decode P0300", Dtc.decode(0x03, 0x00), "P0300")
    eq("decode C0123", Dtc.decode(0x41, 0x23), "C0123")
    eq("decode B1123", Dtc.decode(0x91, 0x23), "B1123")
    eq("decode U0100", Dtc.decode(0xC1, 0x00), "U0100")
    eq("decode P2345", Dtc.decode(0x23, 0x45), "P2345")
    eq("decode P0AF1 hex digits", Dtc.decode(0x0A, 0xF1), "P0AF1")

    // CAN, single frame, with and without padding
    eq("can two codes", Dtc.parseStored("43 02 01 33 03 00", true), listOf("P0133", "P0300"))
    eq("can padded", Dtc.parseStored("43 02 01 33 03 00 00 00", true), listOf("P0133", "P0300"))
    eq("can no codes", Dtc.parseStored("43 00", true), emptyList<String>())
    eq("can no codes padded", Dtc.parseStored("43 00 00 00 00 00 00 00", true), emptyList<String>())
    eq("can count limits padding garbage", Dtc.parseStored("43 01 01 33 03 00 00 00", true), listOf("P0133"))
    // CAN, multi frame (header + indexed lines)
    eq("can multi-frame", Dtc.parseStored("008\r0: 43 03 01 33 03 00\r1: 01 71", true), listOf("P0133", "P0300", "P0171"))
    // older protocols: three code slots per frame, padded with 0000, no count byte
    eq("legacy", Dtc.parseStored("43 01 33 03 00 00 00 00", false), listOf("P0133", "P0300"))
    eq("legacy none", Dtc.parseStored("43 00 00 00 00 00 00", false), emptyList<String>())
    eq("legacy two frames", Dtc.parseStored("43 01 33 03 00 00 00 00\r43 01 71 00 00 00 00", false), listOf("P0133", "P0300", "P0171"))
    // noise and several ECUs
    eq("searching prefix", Dtc.parseStored("SEARCHING...\r43 01 01 33", true), listOf("P0133"))
    eq("echo", Dtc.parseStored("03\r43 01 01 33", true), listOf("P0133"))
    eq("no data", Dtc.parseStored("NO DATA", true), emptyList<String>())
    eq("two ECUs, dedupe", Dtc.parseStored("43 01 01 33\r43 02 01 33 03 00", true), listOf("P0133", "P0300"))
    eq("empty", Dtc.parseStored("", true), emptyList<String>())
    eq("garbage hex does not crash", Dtc.parseStored("43 0Z", false), emptyList<String>())

    Dtc.parseMil("41 01 83 07 65 00")!!.let { eq("mil on", it.on, true); eq("mil count", it.count, 3) }
    Dtc.parseMil("4101 00 07 E5 00")!!.let { eq("mil off", it.on, false); eq("mil off count", it.count, 0) }
    eq("mil junk", Dtc.parseMil("NO DATA"), null)
    eq("mil truncated", Dtc.parseMil("4101"), null)

    // descriptions
    eq("known code ar", DtcInfo.describe("P0301", true), "احتراق خاطئ (تفويت اشتعال) في الأسطوانة 1")
    eq("known code en", DtcInfo.describe("p0171", false), "System too lean (bank 1)")
    eq("misfire cyl 8", DtcInfo.describe("P0308", false), "Cylinder 8 misfire")
    eq("unknown code", DtcInfo.describe("P1234", false), null)
    check("maker code P1234", DtcInfo.isManufacturerSpecific("P1234"))
    check("maker code P3000", DtcInfo.isManufacturerSpecific("P3000"))
    check("maker code C1234", DtcInfo.isManufacturerSpecific("C1234"))
    check("generic P0420 is not maker", !DtcInfo.isManufacturerSpecific("P0420"))
    check("generic P2096 is not maker", !DtcInfo.isManufacturerSpecific("P2096"))
    check("generic P3400 is not maker", !DtcInfo.isManufacturerSpecific("P3400"))
    check("generic U0100 is not maker", !DtcInfo.isManufacturerSpecific("U0100"))

    // over the wire, with the scripted adapter
    val base = mapOf("ATZ" to "ELM327 v1.5", "ATE0" to "OK", "ATL0" to "OK", "ATS0" to "OK", "ATH0" to "OK", "ATSP0" to "OK")
    fun client(extra: Map<String, String>) = Elm327(ScriptedTransport(base + extra)).also { it.open() }

    val can = client(mapOf("ATDPN" to "A6", "03" to "43 02 01 33 03 00", "0101" to "41 01 82 07 65 00", "04" to "44"))
    eq("isCan A6", can.isCan(), true)
    val report = can.readReport()
    eq("report codes", report.codes, listOf("P0133", "P0300"))
    eq("report mil", report.mil, MilStatus(true, 2))
    eq("clear confirmed", can.clearDtcs(), true)

    val old = client(mapOf("ATDPN" to "A3", "03" to "43 01 33 00 00 00 00", "0101" to "41 01 81 07 65 00"))
    eq("isCan A3 (ISO 9141) is false", old.isCan(), false)
    eq("legacy over the wire", old.readStoredDtcs(), listOf("P0133"))
    eq("isCan manual protocol 6", client(mapOf("ATDPN" to "6")).isCan(), true)
    eq("isCan junk", client(mapOf("ATDPN" to "?")).isCan(), false)

    eq("no codes via NO DATA", client(mapOf("ATDPN" to "A6", "03" to "NO DATA")).readStoredDtcs(), emptyList<String>())
    var threw = false
    try { client(mapOf("03" to "UNABLE TO CONNECT")).readStoredDtcs() } catch (e: IOException) { threw = true }
    check("unable to connect throws", threw)
    threw = false
    try { client(mapOf("03" to "CAN ERROR")).readStoredDtcs() } catch (e: IOException) { threw = true }
    check("can error throws", threw)
    eq("clear not confirmed", client(mapOf("04" to "NO DATA")).clearDtcs(), false)
    threw = false
    try { client(mapOf("04" to "BUS INIT: ERROR")).clearDtcs() } catch (e: IOException) { threw = true }
    check("clear on a dead bus throws", threw)
}

fun fuelTests() {
    fun e(id: Long, odo: Double, liters: Float, price: Float?, full: Boolean) = FuelEntry(id, id * 1000, odo, liters, price, full)

    // full-to-full: A(base) -> B 35 L / 500 km = 7.0 ; C part 10 L + D 30 L over 500 km = 8.0
    val entries = listOf(
        e(1, 1000.0, 40f, 1f, true), e(2, 1500.0, 35f, 1f, true),
        e(3, 1800.0, 10f, 1f, false), e(4, 2000.0, 30f, 1f, true),
    )
    FuelStats.summarize(entries).let {
        near("fuel B l/100", it.perEntryL100[2]!!.toDouble(), 7.0, 1e-3)
        near("fuel D l/100 (part fill-up counted)", it.perEntryL100[4]!!.toDouble(), 8.0, 1e-3)
        check("baseline has no figure", 1L !in it.perEntryL100 && 3L !in it.perEntryL100)
        near("fuel average", it.averageL100!!.toDouble(), 7.5, 1e-3)
        near("fuel last", it.lastL100!!.toDouble(), 8.0, 1e-3)
        near("cost per km", it.costPerKm!!.toDouble(), 0.075, 1e-4)
    }
    eq("input order does not matter", FuelStats.summarize(entries.reversed()).averageL100, FuelStats.summarize(entries).averageL100)
    FuelStats.summarize(listOf(e(1, 1000.0, 40f, null, true))).let { eq("one fill-up: nothing to measure", it.averageL100, null) }
    FuelStats.summarize(emptyList()).let { eq("no entries", it.averageL100, null); eq("no entries cost", it.costPerKm, null) }
    FuelStats.summarize(listOf(e(1, 1000.0, 10f, null, false), e(2, 1200.0, 30f, null, true), e(3, 1700.0, 35f, null, true))).let {
        eq("part fill-up before the first full one is ignored", it.perEntryL100.keys.toList(), listOf(3L))
        eq("no prices -> no cost", it.costPerKm, null)
    }
    FuelStats.summarize(listOf(e(1, 1000.0, 40f, 1f, true), e(2, 1000.0, 35f, 1f, true))).let { eq("same odometer is skipped", it.averageL100, null) }
    FuelStats.summarize(listOf(e(1, 1000.0, 40f, 1f, true), e(2, 1500.0, 35f, null, true))).let {
        near("missing price keeps consumption", it.averageL100!!.toDouble(), 7.0, 1e-3)
        eq("missing price drops cost", it.costPerKm, null)
    }

    run {
        // A corrected odometer start moves every fill-up by the same km: the consumption stays the same.
        val store = object : FuelStorage { var saved: List<FuelEntry> = entries; override fun load() = saved; override fun save(entries: List<FuelEntry>): Boolean { saved = entries; return true } }
        val repo = FuelRepository(store)
        repo.shiftOdometer(250_000.0)
        near("shift moves the reading", repo.entries.value.first { it.id == 1L }.odometerKm, 251_000.0, 1e-6)
        near("shift keeps the consumption", FuelStats.summarize(repo.entries.value).averageL100!!.toDouble(), 7.5, 1e-3)
        check("shift is saved", store.saved.first { it.id == 4L }.odometerKm == 252_000.0)
    }

    eq("decimal dot", parseDecimal("30.5"), 30.5f)
    eq("decimal comma", parseDecimal("30,5"), 30.5f)
    eq("arabic digits", parseDecimal("٣٠٫٥"), 30.5f)
    eq("arabic comma", parseDecimal("٣٠،٥"), 30.5f)
    eq("persian digits", parseDecimal("۴۵"), 45f)
    eq("spaces trimmed", parseDecimal("  12 "), 12f)
    eq("zero rejected", parseDecimal("0"), null)
    eq("negative rejected", parseDecimal("-5"), null)
    eq("text rejected", parseDecimal("abc"), null)
    eq("empty rejected", parseDecimal(""), null)

    val ctx = Context(tmpDir())
    var repo = FuelRepository(ctx)
    repo.add(1000.0, 40f, 1.5f, true, 1_000L)
    repo.add(1500.0, 35f, null, false, 2_000L)
    repo = FuelRepository(ctx)
    eq("fuel persisted", repo.entries.value.size, 2)
    eq("fuel price roundtrip", repo.entries.value.map { it.pricePerLiter }, listOf(1.5f, null))
    eq("fuel full roundtrip", repo.entries.value.map { it.full }, listOf(true, false))
    repo.remove(repo.entries.value[0].id)
    eq("fuel delete", FuelRepository(ctx).entries.value.size, 1)
    java.io.File(ctx.filesDir, "fuel.json").writeText("nope")
    eq("corrupt fuel file", FuelRepository(ctx).entries.value.size, 0)

    // CSV: ASCII digits and dots whatever the language
    val saved = java.util.Locale.getDefault()
    try {
        java.util.Locale.setDefault(java.util.Locale("ar", "EG"))
        val trip = Trip(1, 1_700_000_000_000, 1_700_000_000_000 + 45 * 60_000, 31.5f, 120f, 1800, 96f, 3100f, 60f, 56f)
        val csv = tripsToCsv(listOf(trip), 64).trim().split("\n")
        eq("csv header", csv[0], "start,end,duration_min,distance_km,avg_kmh,max_kmh,max_coolant_c,max_rpm,fuel_used_pct,l_per_100km,used_liters")
        val cols = csv[1].split(",")
        eq("csv column count", cols.size, 11)
        eq("csv duration", cols[2], "45")
        eq("csv distance", cols[3], "31.50")
        eq("csv avg speed", cols[4], "63")
        eq("csv coolant", cols[6], "96")
        eq("csv fuel used", cols[8], "4.0")
        eq("csv l/100", cols[9], "8.1")
        check("csv date is ASCII", cols[0].all { it.code < 128 })
        val bare = tripsToCsv(listOf(Trip(2, 0, 60_000)), 64).trim().split("\n")[1].split(",")
        eq("csv empty optionals", bare.subList(6, 11), listOf("", "", "", "", ""))
        // and back again
        val back = csvToTrips(tripsToCsv(listOf(trip), 64))
        eq("csv import count", back.size, 1)
        check("csv import distance", Math.abs(back[0].distanceKm - 31.5f) < 0.01f)
        check("csv import duration", Math.abs(back[0].durationMs - 45 * 60_000L) < 60_000)
        check("csv import avg speed", Math.abs(back[0].avgSpeed - 63f) < 1f)
        eq("csv import coolant", back[0].maxCoolant, 96f)
        check("csv import fuel drop", back[0].fuelUsedPct == 4f)
        eq("csv import skips junk", csvToTrips("start,end\nhello,world\n\n2024-01-01 10:00,2024-01-01 09:00,1,2,3,4").size, 0)
        eq("csv import of nothing", csvToTrips("").size, 0)
    } finally { java.util.Locale.setDefault(saved) }
}

class FakeSocket(val name: String) : java.io.Closeable {
    var closed = false
    override fun close() { closed = true }
}

fun connectTests() {
    val pauses = mutableListOf<Long>()
    fun attempts(vararg results: Pair<String, Boolean>) = results.map { (name, ok) ->
        name to { if (ok) FakeSocket(name) else throw IOException("$name failed: read ret: -1") }
    }

    val first = connectFirstWorking(attempts("secure" to true, "insecure" to true), 700) { pauses += it }
    eq("first working attempt wins", first.name, "secure")
    eq("no pause when the first works", pauses.size, 0)

    val second = connectFirstWorking(attempts("secure" to false, "insecure" to true, "channel 1" to true), 700) { pauses += it }
    eq("falls back to the next way", second.name, "insecure")
    eq("pauses once between attempts", pauses, listOf(700L))

    pauses.clear()
    val third = connectFirstWorking(attempts("secure" to false, "insecure" to false, "channel 1" to true), 700) { pauses += it }
    eq("falls back twice", third.name, "channel 1")
    eq("pauses between each failed attempt", pauses, listOf(700L, 700L))

    pauses.clear()
    var thrown: AdapterUnreachable? = null
    try { connectFirstWorking(attempts("secure" to false, "insecure" to false, "channel 1" to false), 700) { pauses += it } }
    catch (e: AdapterUnreachable) { thrown = e }
    check("all failed -> AdapterUnreachable", thrown != null)
    check("error names every attempt", thrown!!.message!!.let { "secure" in it && "insecure" in it && "channel 1" in it }) { thrown!!.message ?: "" }
    eq("no pause after the last attempt", pauses.size, 2)
    check("AdapterUnreachable is an IOException", thrown is IOException)

    var propagated = false
    try { connectFirstWorking(listOf<Pair<String, () -> FakeSocket>>("boom" to { error("bug") }), 0) { } }
    catch (e: IllegalStateException) { propagated = true }
    check("programming errors are not swallowed", propagated)
    eq("no attempts -> unreachable", runCatching { connectFirstWorking(emptyList<Pair<String, () -> FakeSocket>>(), 0) { } }.exceptionOrNull() is AdapterUnreachable, true)
}

fun playlistTests() {
    for (n in listOf("a.mp3", "A.MP3", "x.m4a", "song.FLAC", "b.ogg", "c.wav", "d.aac", "e.opus", "my.song.mp3"))
        check("audio: $n", Audio.isAudio(n))
    for (n in listOf("a.txt", "a.jpg", "mp3", "a.mp3.part", "a.wma", "", "folder", "a."))
        check("not audio: '$n'", !Audio.isAudio(n))

    eq("title: underscores", Audio.titleOf("Habbeitak_Bisayf.mp3"), "Habbeitak Bisayf")
    eq("title: track number dash", Audio.titleOf("03 - Habbeitak Bisayf.mp3"), "Habbeitak Bisayf")
    eq("title: track number dot", Audio.titleOf("03. Habbeitak.mp3"), "Habbeitak")
    eq("title: number only name is kept", Audio.titleOf("2024.mp3"), "2024")
    eq("title: a number that is part of the name", Audio.titleOf("1999 Prince.mp3"), "1999 Prince")
    eq("title: arabic", Audio.titleOf("حبيتك_بالصيف.mp3"), "حبيتك بالصيف")
    eq("title: dots in name", Audio.titleOf("a.b.c.mp3"), "a.b.c")
    eq("title: no extension", Audio.titleOf("track"), "track")

    eq("natural: 2 before 10", naturalCompare("Track 2", "Track 10") < 0, true)
    eq("natural: case ignored", naturalCompare("abc", "ABD") < 0, true)
    eq("natural: equal", naturalCompare("Song 01", "song 1"), 0)
    eq("natural: prefix first", naturalCompare("a", "ab") < 0, true)
    eq("natural: leading zeros", naturalCompare("t007", "t8") < 0, true)
    val names = listOf("10 z", "2 b", "1 a", "B", "a")
    eq("natural sort", names.sortedWith { x, y -> naturalCompare(x, y) }, listOf("1 a", "2 b", "10 z", "a", "B"))

    val q = PlayQueue(listOf("a", "b", "c"), 1)
    eq("queue current", q.current, "b")
    eq("queue next", q.next(), "c")
    eq("queue next wraps", q.next(), "a")
    eq("queue previous wraps", q.previous(), "c")
    eq("queue previous", q.previous(), "b")
    eq("queue start clamped high", PlayQueue(listOf("a", "b"), 9).current, "b")
    eq("queue start clamped low", PlayQueue(listOf("a", "b"), -3).current, "a")
    PlayQueue(emptyList()).let { eq("empty queue current", it.current, null); eq("empty next", it.next(), null); eq("empty previous", it.previous(), null) }

    // real folders
    val root = tmpDir()
    val usb = File(root, "udisk").apply { mkdirs() }
    File(usb, "Album 10").mkdirs(); File(usb, "Album 2").mkdirs(); File(usb, ".Trash").mkdirs()
    File(usb, "b.mp3").writeText("x"); File(usb, "a.mp3").writeText("x"); File(usb, "cover.jpg").writeText("x"); File(usb, ".hidden.mp3").writeText("x")
    val listing = Storage.list(usb)!!
    eq("folders first, natural order, audio only", listing.map { it.name }, listOf("Album 2", "Album 10", "a.mp3", "b.mp3"))
    eq("tracks are the files", Storage.tracks(listing).map { it.name }, listOf("a.mp3", "b.mp3"))
    eq("unreadable folder is null", Storage.list(File(root, "nope")), null)
    eq("empty folder is an empty list", Storage.list(File(usb, "Album 2")), emptyList<File>())

    val storage = File(root, "storage").apply { mkdirs() }
    File(storage, "emulated").mkdirs(); File(storage, "self").mkdirs()
    File(storage, "udisk2").mkdirs(); File(storage, "udisk10").mkdirs(); File(storage, "usbotg").mkdirs(); File(storage, ".x").mkdirs(); File(storage, "file.txt").writeText("x")
    val primary = File(root, "primary").apply { mkdirs() }
    eq("roots: primary first, volumes in order, no emulated/self/files",
        Storage.roots(storage, primary).map { it.name }, listOf("primary", "udisk2", "udisk10", "usbotg"))
    eq("roots: primary may be one of the volumes", Storage.roots(storage, File(storage, "usbotg")).map { it.name }, listOf("usbotg", "udisk2", "udisk10"))
    eq("roots: missing primary", Storage.roots(storage, null).map { it.name }, listOf("udisk2", "udisk10", "usbotg"))
    eq("roots: unreadable storage dir", Storage.roots(File(root, "nowhere"), primary).map { it.name }, listOf("primary"))
}

fun adapterNameTests() {
    for (n in listOf("OBDII", "KONNWEI", "Konnwei KW902", "OBD2", "ELM327", "ELM 327", "V-LINK", "obdlink", "Veepeak OBDCheck"))
        check("adapter name '$n'", looksLikeObdAdapter(n))
    for (n in listOf("JBL Flip 5", "Galaxy S23", "Car Audio", "My Phone", "", null))
        check("not an adapter: '$n'", !looksLikeObdAdapter(n))
}

fun pidTests() {
    near("rpm decode", Pid.RPM.decode(intArrayOf(0x1A, 0xF8)).toDouble(), 1726.0)
    near("temp decode", Pid.COOLANT.decode(intArrayOf(0)).toDouble(), -40.0)
    near("fuel 100%", Pid.FUEL.decode(intArrayOf(255)).toDouble(), 100.0, 1e-3)
    var d = ObdData()
    for (p in Pid.entries) d = d.with(p, 1f)
    check("ObdData.with covers every PID", d.speed == 1f && d.rpm == 1f && d.load == 1f &&
        d.coolant == 1f && d.intake == 1f && d.fuel == 1f && d.voltage == 1f && d.oil == 1f)
    check("all PID codes unique", Pid.entries.map { it.code }.toSet().size == Pid.entries.size)
}

fun maintSyncTests() {
    val now = 1_800_000_000_000L
    val phone = MaintSync.defaults().map { if (it.id == "oil") MaintSync.done(it, 50_000.0, now) else it }
    val unitOld = MaintSync.defaults().map { if (it.id == "brakes") it.copy(lastKm = 40_000.0, lastMs = now - 1000) else it }
    val m = MaintSync.merge(unitOld, phone)
    eq("phone's newer oil wins", m.first { it.id == "oil" }.lastKm, 50_000.0)
    eq("unit's old data beats the phone's empty default", m.first { it.id == "brakes" }.lastKm, 40_000.0)
    eq("all eight items", m.size, 8)
    val edited = phone.map { if (it.id == "oil") it.copy(km = 7_500, mod = now + 5) else it }
    eq("a later edit wins", MaintSync.merge(phone, edited).first { it.id == "oil" }.km, 7_500)
    eq("an earlier edit loses", MaintSync.merge(edited, phone).first { it.id == "oil" }.km, 7_500)
    eq("roundtrip", MaintSync.parse(MaintSync.toJson(m)), m)
    val hostile = org.json.JSONArray("""[{"id":"evil","km":1},{"id":"oil","km":-5,"months":99999,"mod":-3}]""")
    val p2 = MaintSync.parse(hostile)
    eq("unknown id dropped, numbers clamped", p2.map { Triple(it.id, it.km, it.months) }, listOf(Triple("oil", 1, 240)))
    val st = MaintSync.standing(MaintSync.done(MaintSync.defaults()[0], 50_000.0, now), 59_900.0, now)
    eq("due soon by distance", st.state to st.kmLeft, MaintState.SOON to 100)
    eq("unknown when never done", MaintSync.standing(MaintSync.defaults()[0], 1.0, now).state, MaintState.UNKNOWN)
}

/** The whole sync as it runs in the car: the phone's list over HTTP to the unit's repository and the merged answer back. */
fun maintSyncWireTests() {
    val store = object : MaintenanceStorage {
        var saved: List<MaintenanceItem> = emptyList()
        override fun load() = saved
        override fun save(items: List<MaintenanceItem>): Boolean { saved = items; return true }
    }
    val repo = MaintenanceRepository(store)
    val tokens = object : HttpReceiver.Tokens { override fun issue(device: String) = "t1"; override fun nameOf(token: String) = if (token == "t1") "Phone" else null }
    val provider = object : HttpReceiver.Provider {
        override fun items() = emptyList<UnitItem>()
        override fun fileFor(id: String): java.io.File? = null
        override fun maintenanceSync(body: String): String? {
            val o = runCatching { org.json.JSONObject(body) }.getOrNull() ?: return null
            val merged = repo.mergeFrom(o.optJSONArray("items") ?: return null)
            return org.json.JSONObject().put("items", merged).put("odo", 61_234.5).toString()
        }
    }
    val out = java.nio.file.Files.createTempDirectory("maint").toFile()
    val server = HttpReceiver("1357", { k -> java.io.File(out, k.name) }, object : HttpReceiver.Listener {
        override fun onProgress(name: String, done: Long, total: Long) {}
        override fun onSaved(file: java.io.File, kind: ReceiveKind, device: String) {}
        override fun onFailed(name: String, reason: String, device: String) {}
    }, tokens, provider)
    val port = server.start(20165)
    val now = System.currentTimeMillis()
    // The unit changed the tires, the phone (later) the oil: after one sync both sides hold both changes.
    repo.update("tires") { it.copy(intervalKm = 12_000) }
    var phone = MaintSync.defaults().map { if (it.id == "oil") MaintSync.done(it, 60_000.0, now + 10) else it }
    val answer = org.json.JSONObject(UnitClient.syncMaintenance("127.0.0.1", port, "t1", MaintSync.body(phone, 0.0)))
    phone = MaintSync.merge(phone, MaintSync.parse(answer.optJSONArray("items")))
    eq("wire: the phone gets the unit's tires", phone.first { it.id == "tires" }.km, 12_000)
    eq("wire: the unit gets the phone's oil", repo.items.value.first { it.id == "oil" }.lastKm, 60_000.0)
    eq("wire: the unit keeps it", store.saved.first { it.id == "oil" }.lastKm, 60_000.0)
    eq("wire: the odometer comes back", answer.optDouble("odo"), 61_234.5)
    eq("wire: a full list with long notes fits", MaintSync.body(phone.map { it.copy(lastKm = 9_999_999.9, lastMs = Long.MAX_VALUE / 2, mod = Long.MAX_VALUE / 2) }, 9_999_999.9).length < HttpReceiver.MAX_LICENSE_BYTES, true)
    // A change on the unit after that reaches the phone on the next sync.
    repo.markDone("brakes", 61_000.0, now + 20)
    val a2 = org.json.JSONObject(UnitClient.syncMaintenance("127.0.0.1", port, "t1", MaintSync.body(phone, 0.0)))
    phone = MaintSync.merge(phone, MaintSync.parse(a2.optJSONArray("items")))
    eq("wire: a later unit change reaches the phone", phone.first { it.id == "brakes" }.lastKm, 61_000.0)
    eq("wire: the phone's oil is not lost", phone.first { it.id == "oil" }.lastKm, 60_000.0)
    eq("wire: a wrong token is refused", (runCatching { UnitClient.syncMaintenance("127.0.0.1", port, "x", MaintSync.body(phone, 0.0)) }.exceptionOrNull() as? UnitException)?.status, 403)
    server.stop()
}

fun roadTripCatTests() {
    val rt = RoadTrip(1, "x", "2026-12-17 06:10", expenses = listOf(
        TripExpense(1, "2026-12-17", TripExpense.PERSONAL, 5.0, "omr"), TripExpense(2, "2026-12-17", TripExpense.CAR, 3.0, "omr"),
        TripExpense(3, "2026-12-17", TripExpense.SHOP, 2.0, "omr"),
    ))
    val back = RoadTrips.fromJson(RoadTrips.toJson(listOf(rt))).single()
    eq("new kinds kept", back.expenses.map { it.cat }, listOf(TripExpense.PERSONAL, TripExpense.CAR, TripExpense.SHOP))
    val odd = RoadTrips.toJson(listOf(rt)).replace("\"cat\":6", "\"cat\":42")
    eq("unknown kind is other", RoadTrips.fromJson(odd).single().expenses.first().cat, TripExpense.OTHER)
    eq("other offered last", TripExpense.CATS.last(), TripExpense.OTHER)
    eq("every kind offered once", TripExpense.CATS.sorted(), (0..TripExpense.MAX_CAT).toList())
}

fun fuelPlanTests() {
    // A road due north from (20.0, 57.0): a station every ~0.1° of latitude (~11 km) up to 21.0, then nothing until 23.0.
    val pts = (1..10).map { 20.0 + it * 0.1 to 57.0 } + listOf(23.0 to 57.0, 23.1 to 57.0) + listOf(20.5 to 59.0)
    val bytes = java.nio.ByteBuffer.allocate(4 + pts.size * 8).apply { putInt(pts.size); pts.forEach { (a, b) -> putInt(Math.round(a * 1e5).toInt()); putInt(Math.round(b * 1e5).toInt()) } }.array()
    val st = FuelStations.parse(bytes)
    eq("stations parsed", st.size, pts.size)
    eq("damaged file is empty", FuelStations.parse(byteArrayOf(0, 0, 0, 9)).size, 0)
    val track = (0..30).map { GeoPoint(20.0 + it * 0.003, 57.0) }   // ~10 km driven north
    val h = FuelPlan.heading(track)!!
    check("heading north", h < 1.0 || h > 359.0)
    eq("no heading on a short track", FuelPlan.heading(track.take(3)), null)
    val here = track.last()
    val ahead = FuelPlan.ahead(st, here, h)
    check("the side station is not ahead", ahead.none { it.place.lon > 58 })
    check("stations sorted", ahead.map { it.km } == ahead.map { it.km }.sorted())
    eq("all twelve on the road ahead are seen", ahead.size, 12)
    // Far from the gap: plenty of stations within reach, nothing to say.
    eq("dense road, enough fuel", FuelPlan.advise(ahead, 300, null), null)
    // At the last station before the gap (21.0), with fuel for 150 km and ~240 km to the next one.
    val atEnd = GeoPoint(20.95, 57.0)
    val a2 = FuelPlan.ahead(st, atEnd, 0.0)
    val adv = FuelPlan.advise(a2, 150, FuelPlan.nearest(st, atEnd))!!
    eq("fill up at the next", adv.kind, FuelAdvice.NEXT)
    check("the next is the 21.0 one", kotlin.math.abs(adv.next.place.lat - 21.0) < 1e-6)
    check("the gap is long", adv.gapKm > 200)
    eq("enough fuel for the gap: nothing", FuelPlan.advise(a2, 300, null), null)
    // Past the last station, inside the gap with too little fuel: no station ahead within reach.
    val inGap = GeoPoint(21.3, 57.0)
    val adv3 = FuelPlan.advise(FuelPlan.ahead(st, inGap, 0.0), 100, FuelPlan.nearest(st, inGap))!!
    eq("no station within reach", adv3.kind, FuelAdvice.NOW)
    check("nearest is the one behind", kotlin.math.abs(adv3.next.place.lat - 21.0) < 1e-6)
    eq("lots of fuel: never", FuelPlan.advise(a2, 600, null), null)
}

fun idMaskTests() {
    eq("mask typed", License.maskId("ab12cd34ef56"), "AB12-CD34-EF56")
    eq("mask junk", License.maskId("Fdsr67hgvcfd"), "FD67-CFD")
    eq("mask partial", License.maskId("ab12c"), "AB12-C")
    eq("mask pasted dashes", License.maskId("ab12-cd34-ef56-zz"), "AB12-CD34-EF56")
    check("valid id", License.isValidId("AB12-CD34-EF56"))
    check("short id invalid", !License.isValidId("AB12-CD34"))
}

fun prefsTests() {
    val ctx = Context(tmpDir())
    val p = Prefs(ctx)
    eq("default obd mode", p.obdMode, ObdMode.BLUETOOTH)
    p.obdMode = ObdMode.WIFI
    eq("obd mode saved", Prefs(ctx).obdMode, ObdMode.WIFI)
    eq("default thresholds", p.thresholds(), Thresholds())
    p.coolantWarn = 92; p.fuelDanger = 6
    eq("thresholds saved", Prefs(ctx).thresholds().let { it.coolantWarn to it.fuelDanger }, 92 to 6)
    eq("default dash tiles", DashTiles.parse(p.dashTiles), DashTiles.DEFAULT)
    eq("junk dash tiles", DashTiles.parse("fuel,bogus"), listOf("fuel") + DashTiles.DEFAULT.drop(1))
    p.dashTiles = DashTiles.encode(DashTiles.with(DashTiles.DEFAULT, 5, "voltage"))
    eq("dash tile saved", DashTiles.parse(Prefs(ctx).dashTiles)[5], "voltage")
    eq("dash tile bad slot", DashTiles.with(DashTiles.DEFAULT, 9, "fuel"), DashTiles.DEFAULT)
    eq("default wifi", p.wifiHost to p.wifiPort, "192.168.0.10" to 35000)
    eq("presets padded", p.presets("x", 6), List(6) { 0f })
    p.savePresets("x", listOf(91.5f, 0f, 100.6f, 0f, 0f, 0f))
    eq("presets roundtrip", p.presets("x", 6)[2], 100.6f)
    p.odometerKm = 123456.789
    near("odometer double roundtrip", Prefs(ctx).odometerKm, 123456.789, 1e-9)
    eq("odometer default", Prefs(Context(tmpDir())).odometerKm, 0.0)
}

fun placesTests() {
    eq("coords plain", isCoordinates("30.044420,31.235712"), true)
    eq("coords with spaces", isCoordinates(" 30.04 , 31.23 "), true)
    eq("coords negative", isCoordinates("-33.86,151.2"), true)
    eq("coords integers", isCoordinates("30,31"), true)
    eq("address is not coords", isCoordinates("Tahrir Square, Cairo"), false)
    eq("arabic address is not coords", isCoordinates("ميدان التحرير"), false)
    eq("phone-like is not coords", isCoordinates("0100 123 4567"), false)
    eq("empty is not coords", isCoordinates(""), false)

    val saved = java.util.Locale.getDefault()
    try {
        // Arabic locales may format digits as ٣٠ and use a decimal comma; Maps needs plain ASCII.
        java.util.Locale.setDefault(java.util.Locale("ar", "EG"))
        eq("coords format ignores locale", formatCoordinates(30.04442, 31.235712), "30.044420,31.235712")
        eq("negative coords format", formatCoordinates(-33.8688, 151.2093), "-33.868800,151.209300")
        eq("formatted coords are recognised", isCoordinates(formatCoordinates(30.04442, 31.235712)), true)
    } finally { java.util.Locale.setDefault(saved) }

    val ctx = Context(tmpDir())
    var repo = PlacesRepository(ctx)
    eq("starts empty", repo.places.value.size, 0)
    repo.add("  Home ", " Tahrir Square, Cairo ")
    repo.add("Parked", "30.044420,31.235712")
    eq("two places", repo.places.value.size, 2)
    eq("names trimmed", repo.places.value[0].name to repo.places.value[0].query, "Home" to "Tahrir Square, Cairo")
    eq("ids unique", repo.places.value.map { it.id }.toSet().size, 2)

    repo = PlacesRepository(ctx)
    eq("persisted", repo.places.value.map { it.name }, listOf("Home", "Parked"))
    val first = repo.places.value[0].id
    repo.remove(first)
    repo.add("Work", "Smart Village")
    eq("ids stay unique after delete", repo.places.value.map { it.id }.toSet().size, 2)
    eq("delete persisted", PlacesRepository(ctx).places.value.map { it.name }, listOf("Parked", "Work"))

    repo.add("اسم عربي", "شارع التسعين")
    eq("arabic text roundtrip", PlacesRepository(ctx).places.value.last().let { it.name to it.query }, "اسم عربي" to "شارع التسعين")

    // automatic parking spot: always exactly one, manual places untouched
    repo.setParked("Parked car", "30.000000,31.000000")
    repo.setParked("Parked car", "30.100000,31.100000")
    eq("one auto place", repo.places.value.count { it.auto }, 1)
    eq("auto place is the latest", repo.places.value.first { it.auto }.query, "30.100000,31.100000")
    eq("manual places kept", repo.places.value.count { !it.auto }, 3)
    eq("auto flag persisted", PlacesRepository(ctx).places.value.count { it.auto }, 1)
    repo.remove(repo.places.value.first { it.auto }.id)
    eq("auto place can be deleted", repo.places.value.count { it.auto }, 0)

    java.io.File(ctx.filesDir, "places.json").writeText("garbage [")
    eq("corrupt file falls back to empty", PlacesRepository(ctx).places.value.size, 0)
}

fun homeBitsTests() {
    eq("compass north", Compass.point(0.0), 0)
    eq("compass ne", Compass.point(45.0), 1)
    eq("compass nw edge", Compass.point(337.4), 7)
    eq("compass wraps to north", Compass.point(359.0), 0)
    eq("compass negative", Compass.point(-90.0), 6)
    eq("compass degrees", Compass.degrees(-10.0), 350)
    val now = 30L * 24 * 3600 * 1000
    val day = 24L * 3600 * 1000
    val ts = listOf(
        Trip(1, now - day, now - day + 1000, distanceKm = 10f, usedLiters = 1f),
        Trip(2, now - 6 * day, now - 6 * day + 1000, distanceKm = 20.5f, usedLiters = 2f),
        Trip(3, now - 8 * day, now - 8 * day + 1000, distanceKm = 99f, usedLiters = 9f),
    )
    eq("week summary", WeekSummary.of(ts, now), WeekSummary(2, 30.5f, 3f))
    eq("week empty", WeekSummary.of(emptyList(), now), WeekSummary(0, 0f, 0f))
    eq("battery unknown", Battery.state(null, 800f), null)
    eq("battery charging", Battery.state(14.4f, 800f), BatteryState.Charging)
    eq("battery not charging", Battery.state(12.6f, 800f), BatteryState.NotCharging)
    eq("battery low engine off", Battery.state(11.9f, 0f), BatteryState.Low)
    eq("battery ok engine off", Battery.state(12.6f, null), BatteryState.Normal)
    eq("speed no limit", SpeedLimit.over(150f, 0), null)
    eq("speed under", SpeedLimit.over(118f, 120), null)
    eq("speed at limit", SpeedLimit.over(120.4f, 120), null)
    eq("speed over", SpeedLimit.over(128f, 120), 8)
    eq("speed unknown", SpeedLimit.over(null, 120), null)
    eq("fuel segs null", fuelSegments(null), 0)
    eq("fuel segs empty", fuelSegments(0f), 0)
    eq("fuel segs tiny", fuelSegments(2f), 1)
    eq("fuel segs 68", fuelSegments(68f), 7)
    eq("fuel segs full", fuelSegments(100f), 10)
    eq("gate licensed", LicenceGate.allowed(DeviceStatus.LICENSED, false, false), true)
    eq("gate trial", LicenceGate.allowed(DeviceStatus.TRIAL, false, false), true)
    eq("gate open", LicenceGate.allowed(DeviceStatus.OPEN, false, false), true)
    eq("gate locked", LicenceGate.allowed(DeviceStatus.LOCKED, false, false), false)
    eq("gate unknown", LicenceGate.allowed(null, false, false), false)
    eq("gate account", LicenceGate.allowed(DeviceStatus.LOCKED, true, false), true)
    eq("gate owner app", LicenceGate.allowed(null, false, true), true)
    val gday = 86_400_000L; val t0 = 1_700_000_000_000L
    eq("trial day 1", LicenceGate.trialDaysLeft(t0, t0 + 1000), 7)
    eq("trial day 7", LicenceGate.trialDaysLeft(t0, t0 + 6 * gday + 1), 1)
    eq("trial over", LicenceGate.trialDaysLeft(t0, t0 + 7 * gday), 0)
    eq("trial unset", LicenceGate.trialDaysLeft(0L, t0), 0)
    eq("gate within trial", LicenceGate.allowed(DeviceStatus.LOCKED, false, false, t0, t0 + 2 * gday), true)
    eq("gate after trial", LicenceGate.allowed(DeviceStatus.LOCKED, false, false, t0, t0 + 8 * gday), false)
    eq("gate licensed after trial", LicenceGate.allowed(DeviceStatus.LICENSED, false, false, t0, t0 + 30 * gday), true)
    eq("gate owner closed", LicenceGate.allowed(DeviceStatus.LICENSED, true, false, t0, t0, LicenceGate.LOCK_CLOSED), false)
    eq("gate owner opened", LicenceGate.allowed(null, false, false, t0, t0 + 30 * gday, LicenceGate.LOCK_OPEN), true)
    eq("gate owner app ignores lock", LicenceGate.allowed(null, false, true, 0L, 0L, LicenceGate.LOCK_CLOSED), true)
    eq("range is a tile", "range" in DashTiles.ids && DashTiles.DEFAULT.first() == "range", true)
}

fun main() {
    tripSplitTests()
    tripAbsorbTests()
    tripsViewTests()
    travelTests()
    journeyTests()
    gccTests()
    roadTripTests()
    navChoiceTests()
    homeBitsTests()
    maintPlanTests()
    rangeTests()
    alertTests()
    maintenanceTests()
    maintenanceRepoTests()
    odometerTests()
    routeLinkTests()
    tripTests()
    pidTests()
    adapterNameTests()
    playlistTests()
    connectTests()
    dtcTests()
    diagnosticsTests()
    receiveTests()
    transferLogTests()
    licenseTests()
    onlineLicenseTests()
    latestVersionTests()
    accountTests()
    ownerKeysTests()
    mapLinksTests()
    youtubeAudioTests()
    youtubeSavedTests()
    tripsCsvTests()
    placeShareTests()
    ecoAndCostTests()
    webVideoTests()
    crashLogTests()
    hardwareIdTests()
    ownerKeyTests()
    themeAccessTests()
    licenseOverWifiTests()
    carLookOverWifiTests()
    lookPickTests()
    gearTests()
    gearFirstMissedTests()
    lateTickTests()
    gearboxFinderTests()
    gearboxLiveTests()
    gearChooserTests()
    pidSupportTests()
    serverBaseTests()
    phonePlayerTests()
    localVideoTests()
    uiScaleTests()
    backupTests()
    appRulesTests()
    autoCleanTests()
    tripTrackTests()
    textOverrideTests()
    pngTests()
    fitTests()
    fitHeightTests()
    loopTests()
    monthlyReportTests()
    updaterTests()
    lastPlayedTests()
    fuelTests()
    prefsTests()
    idMaskTests()
    maintSyncTests()
    maintSyncWireTests()
    fuelPlanTests()
    roadTripCatTests()
    garageTests()
    pairQrTests()
    chatTests()
    tripsKeepTests()
    tripArchiveTests()
    placesTests()
    elmTests()
    promptTests()
    bleTests()
    liveMapTests()
    mapAndYoutubeTests()
    fuelFlowTests()
    welcomeAndSpeedBeepTests()
    tileMathTests()
    println("checks=$checks failures=$failures")
    if (failures > 0) kotlin.system.exitProcess(1)
}

fun lastPlayedTests() {
    val dir = java.nio.file.Files.createTempDirectory("lastplayed").toFile()
    val store = LastPlayedStore(Context(dir))
    eq("nothing yet", store.load(), null)
    store.save(LastPlayed(listOf("/a/1.mp3", "/a/2.mp3", "/a/3 ع.mp3"), 2, 83_500))
    eq("round trip", LastPlayedStore(Context(dir)).load(), LastPlayed(listOf("/a/1.mp3", "/a/2.mp3", "/a/3 ع.mp3"), 2, 83_500))
    store.save(LastPlayed(listOf("/a/1.mp3"), 5, -4))
    eq("index and position are brought into range", store.load(), LastPlayed(listOf("/a/1.mp3"), 0, 0))
    store.clear()
    eq("cleared", store.load(), null)
    java.io.File(dir, "last_played.json").writeText("garbage")
    eq("corrupt file", store.load(), null)
    java.io.File(dir, "last_played.json").writeText("{\"paths\":[],\"index\":0,\"position\":5}")
    eq("empty list", store.load(), null)
}

fun updaterTests() {
    check("1.11.3 is newer than 1.11.2", Updater.isNewer("1.11.2", "v1.11.3"))
    check("1.12.0 is newer than 1.11.9", Updater.isNewer("1.11.9", "1.12.0"))
    check("1.10.0 is newer than 1.9.0 (numbers, not text)", Updater.isNewer("1.9.0", "1.10.0"))
    check("same version is not newer", !Updater.isNewer("1.11.2", "v1.11.2"))
    check("older is not newer", !Updater.isNewer("1.11.2", "1.11.1"))
    check("a missing part counts as 0", !Updater.isNewer("1.11", "1.11.0") && Updater.isNewer("1.11", "1.11.1"))
    eq("version parts", Updater.versionParts("v1.11.3-beta"), listOf(1, 11, 3))
    eq("junk version", Updater.versionParts("?"), listOf(0))
    val body = "# Car Launcher 1.9.0\n\n## التثبيت\n1. x\n\n## الجديد في 1.9.0\n- a\n- b\n\n## الجديد في 1.8.0\n- old\n\n## ملاحظات\n- n"
    eq("newest notes only", Updater.newestNotes(body), "- a\n- b")
    eq("no sections", Updater.newestNotes("nothing here"), "")
    val json = "{\"tag_name\":\"v1.9.0\",\"body\":" + org.json.JSONObject.quote(body) + ",\"assets\":[{\"name\":\"notes.txt\",\"browser_download_url\":\"https://x/n\",\"size\":3},{\"name\":\"CarLauncher-v1.9.0.apk\",\"browser_download_url\":\"https://x/a.apk\",\"size\":2190459}]}"
    val info = Updater.parseRelease(json)!!
    eq("release tag", info.tag, "v1.9.0")
    eq("release version", info.version, "1.9.0")
    eq("release apk is the .apk asset", info.apkUrl, "https://x/a.apk")
    eq("release size", info.apkBytes, 2190459L)
    eq("release notes", info.notes, "- a\n- b")
    val both = """{"tag_name":"v3","assets":[{"name":"CarLauncherPhone-v3.apk","browser_download_url":"https://x/phone.apk","size":5},{"name":"CarLauncher-v3.apk","browser_download_url":"https://x/unit.apk","size":9}]}"""
    eq("the unit never takes the phone app's apk", Updater.parseRelease(both)!!.apkUrl, "https://x/unit.apk")
    val three = """{"tag_name":"v3","assets":[{"name":"CarLauncherLink-v3.apk","browser_download_url":"https://x/link.apk","size":5},{"name":"CarLauncherPhone-v3.apk","browser_download_url":"https://x/phone.apk","size":5},{"name":"CarLauncher-v3.apk","browser_download_url":"https://x/unit.apk","size":9}]}"""
    eq("nor the customers' phone app", Updater.parseRelease(three)!!.apkUrl, "https://x/unit.apk")
    eq("release without an apk", Updater.parseRelease("{\"tag_name\":\"v2\",\"assets\":[]}")!!.apkUrl, null)
    eq("garbage answer", Updater.parseRelease("<html>"), null)
}

fun monthlyReportTests() {
    val utc = java.util.TimeZone.getTimeZone("UTC")
    fun ms(y: Int, m: Int, d: Int, h: Int = 12): Long = java.util.Calendar.getInstance(utc).apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis
    eq("month key", MonthKey.of(ms(2026, 3, 31, 23), utc), MonthKey(2026, 3))
    eq("previous in January", MonthKey(2026, 1).previous(), MonthKey(2025, 12))
    eq("next in December", MonthKey(2025, 12).next(), MonthKey(2026, 1))
    val trips = listOf(
        Trip(1, ms(2026, 3, 2), ms(2026, 3, 2) + 3_600_000, distanceKm = 60f, maxSpeed = 110f, movingSeconds = 3600, usedLiters = 5f),
        Trip(2, ms(2026, 3, 10), ms(2026, 3, 10) + 1_800_000, distanceKm = 30f, maxSpeed = 140f, movingSeconds = 1800, usedLiters = 3f),
        Trip(3, ms(2026, 3, 15), ms(2026, 3, 15) + 600_000, distanceKm = 10f, maxSpeed = 70f, movingSeconds = 600),     // no fuel data
        Trip(4, ms(2026, 2, 20), ms(2026, 2, 20) + 3_600_000, distanceKm = 50f, maxSpeed = 100f, movingSeconds = 3600, usedLiters = 5f),
    )
    val fuel = listOf(
        FuelEntry(1, ms(2026, 3, 5), 1000.0, 40f, 0.5f, true),
        FuelEntry(2, ms(2026, 3, 20), 1300.0, 20f, null, false),
        FuelEntry(3, ms(2026, 2, 5), 700.0, 30f, 0.4f, true),
    )
    val r = monthlyReport(trips, fuel, MonthKey(2026, 3), utc)
    eq("trips in the month", r.trips, 3)
    near("distance", r.km.toDouble(), 100.0, 0.01)
    near("driving hours", r.movingHours.toDouble(), 1.0 + 0.5 + 600 / 3600.0, 0.01)
    near("average speed", r.avgSpeed.toDouble(), 100.0 / (6000 / 3600.0), 0.1)
    eq("top speed", r.maxSpeed, 140f)
    near("burnt litres count only measured trips", r.litersBurned.toDouble(), 8.0, 0.001)
    near("L/100 from measured trips only", r.avgL100!!.toDouble(), 8.0 / 90.0 * 100.0, 0.01)
    eq("refills", r.refills, 2)
    near("refilled litres", r.refillLiters.toDouble(), 60.0, 0.001)
    near("spent counts priced fill-ups", r.spend!!.toDouble(), 20.0, 0.001)
    eq("one fill-up has no price", r.unpriced, 1)
    near("cost per km", r.costPerKm!!.toDouble(), 0.2, 0.001)
    val feb = monthlyReport(trips, fuel, MonthKey(2026, 2), utc)
    eq("percent change", percentChange(feb.km, r.km), 100)
    eq("percent change without a base", percentChange(null, 5f), null)
    eq("percent change from zero", percentChange(0f, 5f), null)
    val empty = monthlyReport(trips, fuel, MonthKey(2026, 1), utc)
    check("an empty month", empty.isEmpty && empty.avgL100 == null && empty.spend == null && empty.costPerKm == null)
    val text = reportToText(r, feb, false)
    check("text has the figures and the change", text.contains("Trips: 3") && text.contains("Distance: 100.0 km  (+100%)") && text.contains("March 2026"))
}

fun loopTests() {
    var l = Loop()
    check("a new loop is not active", !l.active)
    l = l.step(10_000)
    eq("first press marks A", l, Loop(start = 10_000))
    check("A alone is not active", !l.active)
    check("A alone never jumps", l.jumpFor(50_000) == null)
    eq("B too close to A moves A", l.step(10_500), Loop(start = 10_500))
    l = l.step(25_000)
    eq("second press marks B", l, Loop(10_000, 25_000))
    check("loop is active", l.active)
    eq("before B plays on", l.jumpFor(24_900), null)
    eq("at B jumps to A", l.jumpFor(25_000), 10_000)
    eq("past B jumps to A", l.jumpFor(25_300), 10_000)
    eq("before A plays on (user seeked there)", l.jumpFor(2_000), null)
    eq("third press clears", l.step(30_000), Loop())
    eq("minimum loop is accepted", Loop(start = 5_000).step(6_000), Loop(5_000, 6_000))
}

fun fitHeightTests() {
    eq("a tall tile keeps the full size", fitValueHeightSp(120f, 1f, false), 46f)
    check("a short tile shrinks the number", fitValueHeightSp(70f, 1f, false) < 46f)
    check("a bigger text setting shrinks it more", fitValueHeightSp(70f, 1.3f, false) < fitValueHeightSp(70f, 1f, false))
    check("a second line takes room too", fitValueHeightSp(90f, 1f, true) < fitValueHeightSp(90f, 1f, false))
    eq("never below the minimum", fitValueHeightSp(10f, 1f, true), 20f)
    // what the lines need fits the tile: label 18 + value + sub 16, each ~1.6 line heights
    val sp = fitValueHeightSp(80f, 1f, false)
    check("shrunk number fits the height", (18f + sp) * 1.6f <= 80f + 0.5f)
}

fun fitTests() {
    eq("short value keeps the full size", fitValueSp(180f, 3, 2, 1f), 46f)
    check("a long value with a long unit shrinks", fitValueSp(150f, 4, 5, 1f) < 46f)
    check("shrunk value still fits", 4 * 0.62f * fitValueSp(150f, 4, 5, 1f) + 5 * 0.6f * 18f + 5f <= 150f + 0.5f)
    eq("never below the minimum", fitValueSp(40f, 6, 6, 1f), 26f)
    check("bigger text setting shrinks more", fitValueSp(150f, 4, 5, 1.3f) < fitValueSp(150f, 4, 5, 1f))
    eq("no value, no change", fitValueSp(100f, 0, 3, 1f), 46f)
}

fun pngTests() {
    fun png(colorType: Int, vararg chunks: Pair<String, ByteArray>): ByteArray {
        fun chunk(type: String, data: ByteArray) = byteArrayOf(0, 0, 0, data.size.toByte()) + type.toByteArray(Charsets.ISO_8859_1) + data + byteArrayOf(0, 0, 0, 0)
        val ihdr = byteArrayOf(0, 0, 2, 0x58, 0, 0, 1, 0x2C, 8, colorType.toByte(), 0, 0, 0)   // 600 x 300
        return byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + chunk("IHDR", ihdr) +
            chunks.fold(ByteArray(0)) { a, c -> a + chunk(c.first, c.second) } + chunk("IDAT", ByteArray(4)) + chunk("IEND", ByteArray(0))
    }
    check("RGBA png is transparent", PngCheck.hasTransparency(png(6)))
    check("grey+alpha png is transparent", PngCheck.hasTransparency(png(4)))
    check("plain RGB png is not", !PngCheck.hasTransparency(png(2)))
    check("palette png without tRNS is not", !PngCheck.hasTransparency(png(3, "PLTE" to ByteArray(3))))
    check("palette png with tRNS is transparent", PngCheck.hasTransparency(png(3, "PLTE" to ByteArray(3), "tRNS" to ByteArray(1))))
    check("RGB png with tRNS is transparent", PngCheck.hasTransparency(png(2, "tRNS" to ByteArray(6))))
    check("tRNS after the data does not count", !PngCheck.hasTransparency(png(2) + byteArrayOf(0, 0, 0, 1) + "tRNS".toByteArray() + byteArrayOf(0, 0, 0, 0, 0)))
    check("a png is a png", PngCheck.isPng(png(6)))
    check("jpeg is not a png", !PngCheck.isPng(byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + ByteArray(60)))
    check("empty is not a png", !PngCheck.isPng(ByteArray(0)) && !PngCheck.hasTransparency(ByteArray(10)))
    eq("png size", PngCheck.size(png(6)), 600 to 300)
    eq("size of a non-png", PngCheck.size(ByteArray(50)), null)
}

fun textOverrideTests() {
    eq("markers of a plain text", TextRules.placeholders("Hello"), emptyList<String>())
    eq("numbered markers", TextRules.placeholders("Free: %1\$d of %2\$d MB"), listOf("%1\$d", "%2\$d"))
    eq("percent sign", TextRules.placeholders("100%% done"), listOf("%%"))
    eq("decimal marker", TextRules.placeholders("Low: %1\$.1f V"), listOf("%1\$.1f"))
    check("same markers are fine", TextRules.compatible("Closed %1\$d apps; %2\$d MB", "تم %2\$d ميجا و%1\$d تطبيق"))
    check("missing marker is refused", !TextRules.compatible("Closed %1\$d apps; %2\$d MB", "Closed %1\$d apps"))
    check("extra marker is refused", !TextRules.compatible("Hello", "Hello %1\$d"))
    check("changed type is refused", !TextRules.compatible("%1\$d km", "%1\$s km"))
    check("plain text is fine", TextRules.compatible("Back", "رجوع"))

    val dir = java.nio.file.Files.createTempDirectory("texts").toFile()
    val store = StringOverrides(Context(dir))
    eq("nothing yet", store.load(), emptyMap<String, Map<String, String>>())
    store.save(mapOf("ar" to mapOf("texts_back" to "عودة"), "en" to mapOf("texts_back" to "Return", "texts_save" to "Store")))
    eq("round trip", StringOverrides(Context(dir)).load(), mapOf("ar" to mapOf("texts_back" to "عودة"), "en" to mapOf("texts_back" to "Return", "texts_save" to "Store")))
    store.save(mapOf("ar" to emptyMap()))
    check("empty means no file", !java.io.File(dir, StringOverrides.FILE_NAME).exists())
    java.io.File(dir, StringOverrides.FILE_NAME).writeText("garbage")
    eq("corrupt file", StringOverrides(Context(dir)).load(), emptyMap<String, Map<String, String>>())
}

fun tripTrackTests() {
    check("hard braking: 60 to 40 in one second", TrackRules.hardBrake(60f, 40f, 1f))      // 5.6 m/s²
    check("not hard: 60 to 55 in one second", !TrackRules.hardBrake(60f, 55f, 1f))          // 1.4 m/s²
    check("not judged below 20 km/h", !TrackRules.hardBrake(15f, 0f, 1f))
    check("speeding up is not braking", !TrackRules.hardBrake(40f, 60f, 1f))
    check("a longer interval softens it", !TrackRules.hardBrake(60f, 40f, 3f))
    check("thirsty: 12 L/h at 40 km/h is 30 L/100", TrackRules.thirsty(12f, 40f))
    check("not thirsty: 6 L/h at 80 km/h is 7.5 L/100", !TrackRules.thirsty(6f, 80f))
    check("not judged without fuel data or when slow", !TrackRules.thirsty(null, 80f) && !TrackRules.thirsty(30f, 10f))
    val p = TrackPoint(30.044420, 31.235712, 63.4f, TrackPoint.FLAG_BRAKE or TrackPoint.FLAG_THIRSTY)
    eq("a point round trips", TrackRules.decode(TrackRules.encode(p)), TrackPoint(30.044420, 31.235712, 63f, 3))
    check("flags read back", p.hardBrake && p.thirsty && !TrackPoint(1.0, 2.0, 3f).hardBrake)
    eq("a line without a flag", TrackRules.decode("30.1,31.2,50"), TrackPoint(30.1, 31.2, 50f, 0))
    eq("junk line", TrackRules.decode("hello"), null)

    val dir = java.nio.file.Files.createTempDirectory("tracks").toFile()
    val store = TrackStore(Context(dir))
    eq("no route yet", store.load(7), emptyList<TrackPoint>())
    store.append(7, listOf(TrackPoint(30.0, 31.0, 40f), TrackPoint(30.001, 31.0, 55f, 1)))
    store.append(7, listOf(TrackPoint(30.002, 31.0, 20f)))
    eq("points are appended in order", store.load(7).map { it.speedKmh }, listOf(40f, 55f, 20f))
    store.append(8, listOf(TrackPoint(1.0, 1.0, 1f)))
    store.keepOnly(setOf(8))
    eq("old routes are removed", store.load(7), emptyList<TrackPoint>())
    eq("kept routes stay", store.load(8).size, 1)
    store.delete(8)
    eq("a deleted route is gone", store.load(8), emptyList<TrackPoint>())

    // the recorder writes a route while driving: a point every 25 m, and one at the hard brake
    val tdir = java.nio.file.Files.createTempDirectory("rec").toFile()
    val ctx = Context(tdir)
    val speed = MutableStateFlow<Float?>(0f)
    val obd = MutableStateFlow(ObdData())
    var lat = 30.0
    var now = 1_000_000L
    val rec = TripRecorder(TripStore(ctx), speed, obd, clock = { now }, position = { lat to 31.0 }, tracks = TrackStore(ctx))
    fun tick(kmh: Float) { speed.value = kmh; lat += kmh / 3.6 / 110_540.0; now += 1000; rec.tick() }
    repeat(30) { tick(50f) }          // 30 s at 50 km/h: ~416 m
    tick(25f)                          // 50 -> 25 km/h in a second: hard braking
    repeat(5) { tick(25f) }
    rec.flush()
    val id = rec.live.value!!.id
    val route = TrackStore(ctx).load(id)
    check("a route was recorded", route.size in 15..25)
    check("the hard brake is marked", route.count { it.hardBrake } == 1)
    check("points are spaced out", route.zipWithNext().all { (a, b) -> distanceMeters(GeoPoint(a.lat, a.lon), GeoPoint(b.lat, b.lon)) >= 4.0 })
    // a recorder without a track store or without GPS records nothing
    val quiet = TripRecorder(TripStore(Context(java.nio.file.Files.createTempDirectory("q").toFile())), speed, obd, clock = { now })
    repeat(5) { tick(50f); quiet.tick() }
    check("no route store, no problem", quiet.live.value != null)
}

fun autoCleanTests() {
    val min = 60_000L
    check("low memory, never cleaned: clean", AppRules.memoryLow(150, 200, 0, 1_000_000))
    check("enough memory: no clean", !AppRules.memoryLow(250, 200, 0, 1_000_000))
    check("exactly at the limit is enough", !AppRules.memoryLow(200, 200, 0, 1_000_000))
    check("cleaned 2 minutes ago: wait", !AppRules.memoryLow(100, 200, 1_000_000, 1_000_000 + 2 * min))
    check("cleaned 5 minutes ago: allowed again", AppRules.memoryLow(100, 200, 1_000_000, 1_000_000 + 5 * min))
    check("clock set back: allowed", AppRules.memoryLow(100, 200, 5_000_000, 1_000_000))
    check("a limit of 0 is off", !AppRules.memoryLow(10, 0, 0, 1_000_000))
    // the protected list wins over everything a clean would close
    val apps = listOf(ManagedApp("Cam", "dash.cam", system = false, stopped = false), ManagedApp("Other", "other.app", system = false, stopped = false))
    eq("a never-close app is skipped", AppRules.cleanTargets(apps, setOf("me") + setOf("dash.cam")), listOf("other.app"))
}

fun appRulesTests() {
    val apps = listOf(
        ManagedApp("Zeta", "z.app", system = false, stopped = false),
        ManagedApp("Alpha", "a.app", system = false, stopped = false),
        ManagedApp("Idle", "i.app", system = false, stopped = true),
        ManagedApp("Settings", "sys.settings", system = true, stopped = false),
        ManagedApp("Mine", "me.launcher", system = false, stopped = false),
    )
    eq("clean closes running user apps only", AppRules.cleanTargets(apps, setOf("me.launcher")), listOf("z.app", "a.app"))
    eq("protected is never closed", AppRules.cleanTargets(apps, setOf("me.launcher", "a.app")), listOf("z.app"))
    eq("keep-closed skips protected", AppRules.keepClosedTargets(setOf("b", "a", "me"), setOf("me")), listOf("a", "b"))
    eq("list hides system apps", AppRules.listFor(apps, false).map { it.packageName }, listOf("a.app", "me.launcher", "z.app", "i.app"))
    eq("list can show system apps", AppRules.listFor(apps, true).map { it.packageName }, listOf("a.app", "me.launcher", "sys.settings", "z.app", "i.app"))
    eq("encode round trip", AppRules.decode(AppRules.encode(setOf("b.app", "a.app"))), setOf("a.app", "b.app"))
    eq("decode nothing", AppRules.decode(null), emptySet<String>())
    eq("decode blank lines", AppRules.decode("\n a \n\nb\n"), setOf("a", "b"))
}

fun receiveTests() {
    eq("video kind", ReceiveRules.kindOf("a.MP4"), ReceiveKind.VIDEO)
    eq("audio kind", ReceiveRules.kindOf("a.mp3"), ReceiveKind.AUDIO)
    eq("other kind", ReceiveRules.kindOf("a.pdf"), ReceiveKind.OTHER)
    eq("path is dropped", ReceiveRules.safeName("../../etc/passwd"), "passwd")
    eq("windows path is dropped", ReceiveRules.safeName("C:\\x\\clip.mp4"), "clip.mp4")
    eq("odd characters go", ReceiveRules.safeName("a<b>:c?.mp4"), "abc.mp4")
    eq("dots only is not a name", ReceiveRules.safeName("..."), "file")
    eq("empty is not a name", ReceiveRules.safeName(""), "file")
    eq("arabic names stay", ReceiveRules.safeName("انت عمري.mp3"), "انت عمري.mp3")
    val long = ReceiveRules.safeName("x".repeat(300) + ".mp4")
    check("long name is cut, extension kept", long.length <= 120 && long.endsWith(".mp4"))
    val dir = java.nio.file.Files.createTempDirectory("recv").toFile()
    eq("free name is kept", ReceiveRules.uniqueName(dir, "a.mp4"), "a.mp4")
    java.io.File(dir, "a.mp4").writeText("x"); java.io.File(dir, "a (1).mp4").writeText("x")
    eq("taken names get a number", ReceiveRules.uniqueName(dir, "a.mp4"), "a (2).mp4")
    check("pin is four digits", Regex("\\d{4}").matches(ReceiveRules.newPin()))

    // the real server, on this machine
    val saved = java.util.concurrent.CopyOnWriteArrayList<String>()
    val failed = java.util.concurrent.CopyOnWriteArrayList<String>()
    val out = java.nio.file.Files.createTempDirectory("recvout").toFile()
    val server = HttpReceiver("4321", { k -> java.io.File(out, k.name) }, object : HttpReceiver.Listener {
        override fun onProgress(name: String, done: Long, total: Long) {}
        override fun onSaved(file: java.io.File, kind: ReceiveKind, device: String) { saved += kind.name + ":" + file.name }
        override fun onFailed(name: String, reason: String, device: String) { failed += "$name:$reason" }
    })
    val port = server.start(18765)
    fun post(path: String, body: ByteArray): Int {
        val c = java.net.URL("http://127.0.0.1:$port$path").openConnection() as java.net.HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.setFixedLengthStreamingMode(body.size)
        c.outputStream.use { it.write(body) }
        return c.responseCode
    }
    val page = java.net.URL("http://127.0.0.1:$port/").openStream().readBytes().toString(Charsets.UTF_8)
    check("the page is served", page.contains("<input id=\"pin\""))
    eq("unknown path", (java.net.URL("http://127.0.0.1:$port/nope").openConnection() as java.net.HttpURLConnection).responseCode, 404)
    val data = ByteArray(300_000) { (it % 251).toByte() }
    eq("upload accepted", post("/upload?pin=4321&name=clip.mp4", data), 200)
    check("video saved with every byte", java.io.File(out, "VIDEO/clip.mp4").readBytes().contentEquals(data))
    eq("same name again gets a number", post("/upload?pin=4321&name=clip.mp4", data), 200)
    check("second copy exists", java.io.File(out, "VIDEO/clip (1).mp4").exists())
    eq("music goes to its folder", post("/upload?pin=4321&name=%D8%A7%D9%86%D8%AA.mp3", "abc".toByteArray()), 200)
    check("arabic name decoded", java.io.File(out, "AUDIO/انت.mp3").exists())
    eq("path tricks are neutralised", post("/upload?pin=4321&name=..%2F..%2Fevil.txt", "x".toByteArray()), 200)
    check("saved inside its folder", java.io.File(out, "OTHER/evil.txt").exists() && !java.io.File(out.parentFile, "evil.txt").exists())
    eq("wrong pin", post("/upload?pin=0000&name=a.mp4", "x".toByteArray()), 403)
    check("nothing half-written is left", out.walkTopDown().none { it.name.endsWith(".part") })
    check("listener heard the saves", saved.size == 4)
    repeat(HttpReceiver.MAX_WRONG_PINS) { post("/upload?pin=9999&name=a.mp4", "x".toByteArray()) }
    eq("locked after many wrong pins, even with the right one", post("/upload?pin=4321&name=late.mp4", "x".toByteArray()), 429)
    server.stop()
    phoneLinkTests()
}

fun phoneLinkTests() {
    val out = java.nio.file.Files.createTempDirectory("link").toFile()
    val tokenMap = java.util.concurrent.ConcurrentHashMap<String, String>()
    val tokens = object : HttpReceiver.Tokens {
        override fun issue(device: String): String = "tok" + (tokenMap.size + 1).also { n -> tokenMap["tok$n"] = device }
        override fun nameOf(token: String): String? = tokenMap[token]
    }
    val shareDir = java.nio.file.Files.createTempDirectory("share").toFile()
    val trips = java.io.File(shareDir, "trips.csv").also { it.writeText("a,b\n1,2\n") }
    val outside = java.io.File(shareDir, "secret.txt").also { it.writeText("no") }
    val provider = object : HttpReceiver.Provider {
        override fun items() = listOf(UnitItem("i1", "trips.csv", trips.length(), Protocol.GROUP_EXPORT))
        override fun fileFor(id: String): java.io.File? = if (id == "i1") trips else null
        override fun carSpot(): CarSpot? = CarSpot("https://www.google.com/maps/search/?api=1&query=30.1,31.2", 1234L, true)
        override fun tripRoute(start: String): String? = if (start == "2026-11-22 07:38") "https://www.google.com/maps/dir/?api=1&origin=1,2&destination=3,4" else null
    }
    val events = java.util.concurrent.CopyOnWriteArrayList<String>()
    val server = HttpReceiver("2468", { k -> java.io.File(out, k.name) }, object : HttpReceiver.Listener {
        override fun onProgress(name: String, done: Long, total: Long) {}
        override fun onSaved(file: java.io.File, kind: ReceiveKind, device: String) { events += "saved:${file.name}:$device" }
        override fun onFailed(name: String, reason: String, device: String) { events += "failed:$name:$reason" }
        override fun onServed(name: String, bytes: Long, device: String, ok: Boolean) { events += "served:$name:$bytes:$device:$ok" }
    }, tokens, provider, unitName = "Test Unit")
    val port = server.start(19765)

    val info = UnitClient.info("127.0.0.1", port)
    eq("the unit says who it is", info?.unitName, "Test Unit")
    eq("nothing listening is not a unit", UnitClient.info("127.0.0.1", 1), null)
    val badPair = runCatching { UnitClient.pair("127.0.0.1", port, "0000", "Phone") }.exceptionOrNull() as? UnitException
    eq("wrong pin cannot pair", badPair?.status, 403)
    val token = UnitClient.pair("127.0.0.1", port, "2468", "My Phone")
    eq("a token comes back", token, "tok1")
    eq("the route link of a trip", UnitClient.tripRoute("127.0.0.1", port, token, "2026-11-22 07:38"), "https://www.google.com/maps/dir/?api=1&origin=1,2&destination=3,4")
    UnitClient.carSpot("127.0.0.1", port, token).let { spot -> eq("where the car is", Triple(spot.url, spot.whenMs, spot.parked), Triple("https://www.google.com/maps/search/?api=1&query=30.1,31.2", 1234L, true)) }
    eq("navigation to a place nobody can read is refused", (runCatching { UnitClient.navigate("127.0.0.1", port, token, "hello") }.exceptionOrNull() as? UnitException)?.code, "place")
    eq("a trip with no route", (runCatching { UnitClient.tripRoute("127.0.0.1", port, token, "2000-01-01 00:00") }.exceptionOrNull() as? UnitException)?.code, "noroute")
    eq("the route needs the token", (runCatching { UnitClient.tripRoute("127.0.0.1", port, "wrong", "2026-11-22 07:38") }.exceptionOrNull() as? UnitException)?.status, 403)

    val bytes = ByteArray(200_000) { (it % 199).toByte() }
    UnitClient.upload("127.0.0.1", port, token, "clip.mp4", bytes.inputStream(), bytes.size.toLong())
    check("uploaded with the token, every byte", java.io.File(out, "VIDEO/clip.mp4").readBytes().contentEquals(bytes))
    check("the unit knows which phone sent it", "saved:clip.mp4:My Phone" in events)

    val items = UnitClient.list("127.0.0.1", port, token)
    eq("the list the unit offers", items.map { it.name }, listOf("trips.csv"))
    val got = java.io.ByteArrayOutputStream()
    val n = UnitClient.download("127.0.0.1", port, token, "i1", got)
    eq("downloaded size", n, trips.length())
    eq("downloaded content", got.toString(), "a,b\n1,2\n")
    // The server writes its log line after the last byte is sent, so the client can get here a moment first: wait for it.
    var logged = false
    for (i in 0 until 40) {
        logged = synchronized(events) { events.toList() }.any { it.startsWith("served:trips.csv:") && it.endsWith(":My Phone:true") }
        if (logged) break
        Thread.sleep(50)
    }
    check("the unit logged the download", logged)

    val gone = runCatching { UnitClient.download("127.0.0.1", port, token, "../secret.txt", java.io.ByteArrayOutputStream()) }.exceptionOrNull() as? UnitException
    eq("an id the unit never offered gives nothing", gone?.status, 404)
    val noToken = runCatching { UnitClient.list("127.0.0.1", port, "nope") }.exceptionOrNull() as? UnitException
    eq("an unknown token is refused", noToken?.status, 403)
    check("the outside file is untouched", outside.readText() == "no")
    server.stop()
}

fun licenseTests() {
    val owner = License.generateKeyPair()
    val pub = License.publicHex(owner)
    val priv = License.privateHex(owner)
    val id = License.deviceId("android-id-123")
    check("device id looks like ABCD-EFGH-IJKL", Regex("[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}").matches(id))
    eq("device id is stable", License.deviceId("android-id-123"), id)
    check("another unit has another id", License.deviceId("android-id-456") != id)
    eq("typed ids are tolerated", License.normalizeId(id.lowercase().replace("-", " ")), id)

    val lic = License.sign(priv, id, 1_700_000_000_000, "My car")
    val info = License.verify(pub, lic, id)
    eq("a real licence verifies", info, LicenseInfo(id, 1_700_000_000_000, "My car"))
    eq("typed id also verifies", License.verify(pub, lic, id.lowercase())?.deviceId, id)
    eq("another unit's id does not", License.verify(pub, lic, License.deviceId("other")), null)
    val other = License.generateKeyPair()
    eq("another owner's key does not", License.verify(License.publicHex(other), lic, id), null)
    val parts = lic.split('.')
    val tampered = parts[0] + "." + License.hex(String(License.unhex(parts[1])!!).replace("My car", "Hacked").toByteArray()) + "." + parts[2]
    eq("a changed payload does not", License.verify(pub, tampered, id), null)
    eq("garbage does not", License.verify(pub, "hello", id), null)
    eq("empty key does not", License.verify("", lic, id), null)
    eq("peek reads the unit id", License.peekDevice(lic), id)
    eq("fingerprint is stable and short", License.fingerprint(pub), License.fingerprint(pub))
    check("fingerprint shape", Regex("[0-9A-F]{4}-[0-9A-F]{4}").matches(License.fingerprint(pub)))
    eq("no key, no fingerprint", License.fingerprint(""), "")

    val backup = License.encryptKeys(priv, pub, "correct horse")
    eq("backup opens with the password", License.decryptKeys(backup, "correct horse"), priv to pub)
    eq("wrong password does not open it", License.decryptKeys(backup, "wrong"), null)
    eq("damaged backup does not open", License.decryptKeys(backup.dropLast(4), "correct horse"), null)
    check("the backup does not show the key", !backup.contains(priv.take(20)))
    val restored = License.sign(License.decryptKeys(backup, "correct horse")!!.first, id, 5, "again")
    check("a restored key signs licences the unit accepts", License.verify(pub, restored, id) != null)
}

fun latestVersionTests() {
    val json = """{"ok":true,"apps":{"unit":{"code":51,"name":"1.26.0","url":"https://x/dl/a.apk","sha256":"aa","size":5,"notes":"n"},"owner":{"code":21,"name":"1.26.0","url":"http://bad","sha256":"bb"},"link":{"code":0,"name":"1.26.0","url":"https://x/l.apk","sha256":"cc"}}}"""
    val m = LatestVersions.parse(json)
    check("two good entries (http and code 0 are dropped)", m.keys == setOf("unit"))
    check("fields read", m["unit"]?.code == 51 && m["unit"]?.name == "1.26.0" && m["unit"]?.size == 5L)
    check("garbage gives nothing", LatestVersions.parse("nope").isEmpty() && LatestVersions.parse("{}").isEmpty())
    val r = m["unit"]
    check("same code is up to date", LatestVersions.compare(51, "1.26.0", r) == VersionStatus.UP_TO_DATE)
    check("lower code has a newer one", LatestVersions.compare(50, "1.25.0", r) == VersionStatus.NEWER_AVAILABLE)
    check("higher code is ahead", LatestVersions.compare(52, "1.27.0", r) == VersionStatus.AHEAD)
    check("no answer is unknown", LatestVersions.compare(51, "1.26.0", null) == VersionStatus.UNKNOWN)
    val byName = AppRelease(0, "1.26.0", "https://x", "", 0, "")
    check("by name: older installed", LatestVersions.compare(1, "1.9.0", byName) == VersionStatus.NEWER_AVAILABLE)
    check("by name: 1.10 beats 1.9", LatestVersions.compare(1, "1.9.0", AppRelease(0, "1.10.0", "https://x", "", 0, "")) == VersionStatus.NEWER_AVAILABLE)
    check("by name: same", LatestVersions.compare(1, "v1.26.0", byName) == VersionStatus.UP_TO_DATE)
    check("by name: ahead", LatestVersions.compare(1, "1.27.0", byName) == VersionStatus.AHEAD)
}

fun onlineLicenseTests() {
    val owner = License.generateKeyPair(); val ownerPriv = License.privateHex(owner); val ownerPub = License.publicHex(owner)
    val srv = License.generateKeyPair(); val srvPriv = License.privateHex(srv); val srvPub = License.publicHex(srv)
    val id = License.deviceId("unit-1")
    val day = Entitlement.DAY_MS
    val t0 = 1_800_000_000_000L

    // licence v2 carries type, expiry, grace and number; old ones read as open
    val old = License.verify(ownerPub, License.sign(ownerPriv, id, 5, "old"), id)!!
    check("an old licence is open", !old.annual && old.expiresMs == 0L && old.graceDays == -1 && old.licenseId == "")
    val yearly = License.sign(ownerPriv, id, t0, "Ali", annual = true, expiresMs = t0 + 365 * day, graceDays = 20, licenseId = "L-0001")
    val yi = License.verify(ownerPub, yearly, id)!!
    eq("a yearly licence reads back", listOf(yi.annual, yi.expiresMs, yi.graceDays, yi.licenseId), listOf(true, t0 + 365 * day, 20, "L-0001"))
    val tampered = yearly.split('.').let { it[0] + "." + License.hex(String(License.unhex(it[1])!!).replace("20", "99").toByteArray()) + "." + it[2] }
    eq("a longer expiry cannot be written in", License.verify(ownerPub, tampered, id), null)

    // grace and expiry
    val st = OnlineState()
    eq("open licence is active", Entitlement.evaluate(old, st, t0).phase, Entitlement.Phase.ACTIVE)
    eq("yearly licence in term", Entitlement.evaluate(yi, st, t0 + 100 * day).phase, Entitlement.Phase.ACTIVE)
    eq("days to the end", Entitlement.evaluate(yi, st, t0 + 360 * day).daysLeft, 5)
    val g = Entitlement.evaluate(yi, st, t0 + 365 * day + 5 * day)
    eq("after the end the grace days start", listOf(g.phase, g.reason, g.daysLeft), listOf(Entitlement.Phase.GRACE, "expired", 15))
    eq("grace over: locked", Entitlement.evaluate(yi, st, t0 + 365 * day + 21 * day).phase, Entitlement.Phase.LOCKED)
    val noGrace = License.verify(ownerPub, License.sign(ownerPriv, id, t0, "x", annual = true, expiresMs = t0 + day), id)!!
    eq("default expiry grace is 30 days", Entitlement.evaluate(noGrace, st, t0 + day + 29 * day).phase, Entitlement.Phase.GRACE)
    eq("then locked", Entitlement.evaluate(noGrace, st, t0 + day + 31 * day).phase, Entitlement.Phase.LOCKED)
    val renewed = st.copy(expMs = t0 + 800 * day)
    eq("a renewal pushed by the server extends it", Entitlement.evaluate(yi, renewed, t0 + 500 * day).phase, Entitlement.Phase.ACTIVE)
    val revoked = st.copy(revoked = true, revokedSinceMs = t0)
    eq("revoked: default 14 days of grace", Entitlement.evaluate(old, revoked, t0 + 10 * day).let { it.phase to it.daysLeft }, Entitlement.Phase.GRACE to 4)
    eq("revoked: then locked", Entitlement.evaluate(old, revoked, t0 + 15 * day).phase, Entitlement.Phase.LOCKED)
    eq("revoked: the licence's own grace wins", Entitlement.evaluate(yi, revoked, t0 + 15 * day).phase, Entitlement.Phase.GRACE)
    eq("revoked: the server's grace wins over it", Entitlement.evaluate(yi, revoked.copy(graceDays = 0), t0 + 1).phase, Entitlement.Phase.LOCKED)
    val back = st.copy(maxSeenMs = t0 + 30 * day, revoked = true, revokedSinceMs = t0)
    eq("a clock set back changes nothing", Entitlement.evaluate(old, back, t0 + 1).phase, Entitlement.Phase.LOCKED)

    // the signed reply
    val nonce = OnlineCheck.newNonce()
    check("nonces differ", nonce != OnlineCheck.newNonce())
    val body = org.json.JSONObject(OnlineCheck.requestBody(id.lowercase(), nonce, 49, "L-1"))
    eq("request carries id, nonce, version", listOf(body.getString("dev"), body.getString("nonce"), body.getInt("ver")), listOf(id, nonce, 49))
    fun reply(extra: String = "", dev: String = id, n: String = nonce, key: String = srvPriv) =
        OnlineCheck.signReply(key, "{\"dev\":\"$dev\",\"nonce\":\"$n\",\"now\":${t0 + day}$extra}")
    val ok = OnlineCheck.parse(srvPub, reply(",\"status\":\"revoked\",\"grace\":7,\"msg\":\"hi\",\"latest\":{\"code\":50,\"name\":\"1.24.0\",\"url\":\"https://x/a.apk\",\"sha256\":\"ab\",\"notes\":\"n\"}"), id, nonce)
    check("a good reply parses", ok != null && ok.status == "revoked" && ok.graceDays == 7 && ok.latestCode == 50 && ok.message == "hi")
    eq("another nonce is refused (replay)", OnlineCheck.parse(srvPub, reply(), id, "other"), null)
    eq("another unit's reply is refused", OnlineCheck.parse(srvPub, reply(dev = License.deviceId("u2")), id, nonce), null)
    eq("a reply signed with another key is refused", OnlineCheck.parse(srvPub, reply(key = ownerPriv), id, nonce), null)
    eq("the owner key is not the server key", OnlineCheck.parse(ownerPub, reply(), id, nonce), null)
    val bad = reply().split('.').let { it[0] + "." + License.hex(String(License.unhex(it[1])!!).replace("now", "nox").toByteArray()) + "." + it[2] }
    eq("a changed reply is refused", OnlineCheck.parse(srvPub, bad, id, nonce), null)
    eq("garbage is refused", OnlineCheck.parse(srvPub, "<html>captive portal</html>", id, nonce), null)
    eq("no server key, no check", OnlineCheck.parse("", reply(), id, nonce), null)
    eq("DER signatures are accepted too", Sig.verify(srvPub, "x".toByteArray(), Sig.sign(srvPriv, "x".toByteArray())), true)
    eq("raw signatures are accepted too", Sig.verify(srvPub, "x".toByteArray(), Sig.sign(srvPriv, "x".toByteArray(), raw = true)), true)

    // applying replies
    fun rep(status: String, nowMs: Long = t0 + day, exp: Long = 0, grace: Int = -1, base: String = "") =
        OnlineCheck.Reply(status, nowMs, exp, grace, "", 0, "", "", "", "", base)
    val r1 = OnlineCheck.apply(st, rep("revoked"), t0 + day)
    check("revoked starts the countdown at the server's time", r1.revoked && r1.revokedSinceMs == t0 + day)
    val r2 = OnlineCheck.apply(r1, rep("revoked", nowMs = t0 + 5 * day), t0 + 5 * day)
    eq("a second revoked answer does not restart it", r2.revokedSinceMs, t0 + day)
    val r3 = OnlineCheck.apply(r2, rep("active", nowMs = t0 + 6 * day, exp = t0 + 900 * day), t0 + 6 * day)
    check("reinstated clears it and keeps the renewal", !r3.revoked && r3.expMs == t0 + 900 * day && r3.revokedSinceMs == 0L)
    // telling the customer that a yearly licence ends soon
    run {
        val D = 86_400_000L; val now = 1_800_000_000_000L
        eq("stages", listOf(RenewNotice.stage(now + 40 * D, now), RenewNotice.stage(now + 30 * D, now), RenewNotice.stage(now + 7 * D, now), RenewNotice.stage(now - D, now), RenewNotice.stage(0L, now)), listOf(0, 30, 7, 0, 0))
        val exp = now + 20 * D
        eq("first time at 30", RenewNotice.due(exp, now, null), 30)
        eq("told once", RenewNotice.due(exp, now, RenewNotice.mark(exp, 30)), 0)
        eq("then at 7", RenewNotice.due(exp, exp - 6 * D, RenewNotice.mark(exp, 30)), 7)
        eq("not twice at 7", RenewNotice.due(exp, exp - 3 * D, RenewNotice.mark(exp, 7)), 0)
        eq("a renewal starts over", RenewNotice.due(exp + 365 * D, exp + 340 * D, RenewNotice.mark(exp, 7)), 30)
        eq("days left", RenewNotice.daysLeft(now + 20 * D - 1000, now), 20)
    }
    // the owner's figures
    run {
        val st = OwnerStats.parse(org.json.JSONObject("""{"active":5,"soon":2,"ended":1,"seen7":4,"newMonth":1,"month":{"OMR":39,"USD":10},"prev":{"OMR":30},"waiting":3}"""))!!
        eq("owner stats", listOf(st.active, st.soon, st.ended, st.waiting, st.month["OMR"]), listOf<Any?>(5, 2, 1, 3, 39.0))
        eq("main currency and change", listOf(st.mainCurrency("OMR"), st.changePct("OMR"), st.changePct("USD")), listOf<Any?>("OMR", 30, null))
        eq("an old server has no figures", OwnerStats.parse(org.json.JSONObject("{}")), null)
        eq("empty months", OwnerStats.parse(org.json.JSONObject("""{"active":0}"""))!!.mainCurrency("OMR"), "OMR")
    }
    // planning a long drive
    run {
        val far = TripPlan.plan(450.0, false, 10.0, 600, 64, 100, 0.25)
        eq("enough fuel now", listOf(far.enoughNow, far.stops, far.fillFirst), listOf<Any?>(true, 0, false))
        check("fuel and cost", kotlin.math.abs(far.liters - 45.0) < 1e-9 && kotlin.math.abs(far.cost!! - 11.25) < 1e-9)
        eq("time with rests", listOf(far.driveMin, far.rests, far.totalMin), listOf(270, 2, 300))
        val back = TripPlan.plan(450.0, true, 10.0, 100, 64, 100, null)
        eq("there and back, nearly empty: fill first, then on the way", listOf(back.km, back.enoughNow, back.fillFirst, back.stops), listOf<Any?>(900.0, false, true, 1))
        val mid = TripPlan.plan(700.0, false, 10.0, 400, 64, 100, null)
        eq("half a tank: one stop", listOf(mid.fillFirst, mid.stops), listOf<Any?>(false, 1))
        eq("tank unknown", TripPlan.plan(100.0, false, 10.0, null, null, 100, null).enoughNow, null)
        val tr = listOf(
            PhoneTrip("2026-12-01 08:00", "09:00", 60, 100f, 90, 120, 90, 3000, 9f, 9f),
            PhoneTrip("2026-12-02 08:00", "08:20", 20, 5f, 20, 50, 90, 3000, 20f, 1f),
        )
        check("highway use first", kotlin.math.abs(TripPlan.highwayL100(tr, "2026-12-28")!! - 9.0) < 1e-6)
        eq("no measured trips", TripPlan.highwayL100(emptyList(), "2026-12-28"), null)
    }
    // night dimming
    check("night across midnight", NightMode.inWindow(23 * 60, 19 * 60, 6 * 60) && NightMode.inWindow(5 * 60, 19 * 60, 6 * 60) && !NightMode.inWindow(12 * 60, 19 * 60, 6 * 60))
    check("sun times win", NightMode.isNight(NightMode.SUN, 18 * 60 + 30, 6 * 60 + 10, 17 * 60 + 50, 20 * 60, 6 * 60) && !NightMode.isNight(NightMode.SUN, 17 * 60, 6 * 60 + 10, 17 * 60 + 50, 1, 2))
    check("no place: fixed times", NightMode.isNight(NightMode.SUN, 21 * 60, null, null, 20 * 60, 6 * 60) && !NightMode.isNight(NightMode.OFF, 23 * 60, 1, 2, 20 * 60, 6 * 60))
    eq("dim level bounds", listOf(NightMode.alpha(0), NightMode.alpha(35), NightMode.alpha(99)), listOf(0.1f, 0.35f, 0.7f))
    // the car's own notifications on the phone
    run {
        val S = MaintState.SOON; val O = MaintState.OVERDUE; val K = MaintState.OK
        eq("new soon and overdue items are told", MaintAlert.due(mapOf("oil" to S, "tires" to O, "air" to K), emptyMap(), 100), listOf("oil", "tires"))
        eq("told once while it stays", MaintAlert.due(mapOf("oil" to S), mapOf("oil" to MaintAlert.mark(S, 100)), 103), emptyList<String>())
        eq("getting worse is told", MaintAlert.due(mapOf("oil" to O), mapOf("oil" to MaintAlert.mark(S, 100)), 101), listOf("oil"))
        eq("overdue again after a week", MaintAlert.due(mapOf("oil" to O), mapOf("oil" to MaintAlert.mark(O, 100)), 107), listOf("oil"))
        eq("done: its mark goes", MaintAlert.cleared(mapOf("oil" to K), mapOf("oil" to MaintAlert.mark(O, 100))), listOf("oil"))
        eq("report due for last month", MonthReport.dueMonth("2027-01-01", "2026-11"), "2026-12")
        eq("not twice", MonthReport.dueMonth("2027-01-14", "2026-12"), null)
        eq("first ever", MonthReport.dueMonth("2026-12-28", null), "2026-11")
        val tr = listOf(
            PhoneTrip("2026-11-02 08:00", "08:30", 30, 20f, 40, 80, 90, 3000, 10f, 2f, ecoScore = 80),
            PhoneTrip("2026-11-05 08:00", "08:30", 30, 60f, 60, 100, 90, 3000, 8f, 4.8f, ecoScore = 60),
            PhoneTrip("2026-10-05 08:00", "08:30", 30, 50f, 60, 100, 90, 3000, 8f, 4f),
        )
        val sm = MonthReport.summary(tr, "2026-11", 10.0, 0.25f)
        eq("month summary", listOf(sm.trips, sm.km, sm.minutes, sm.score), listOf<Any?>(2, 80f, 60, 65))
        check("month fuel", sm.l100 != null && kotlin.math.abs(sm.l100!! - 8.5f) < 0.01f && kotlin.math.abs(sm.fuelCost!! - 1.7) < 0.001)
        eq("change against the month before", MonthReport.changePct(sm.km, MonthReport.summary(tr, "2026-10", 0.0, null).km), 60)
    }
    // a licence's own choice of the extra tools, as the owner app reads and writes it
    val lr = LicenseRow("L1", "D", "", "open", 0, -1, "active", "", 0, 0, 0, "", "live,-rec")
    check("own choices read", lr.own("live") == true && lr.own("rec") == false)
    eq("back to the switch for everyone", lr.withOwn("rec", null), listOf("live"))
    eq("switched off replaces on", lr.withOwn("live", false), listOf("-rec", "-live"))
    // extra tools the owner switched on, kept between checks and dropped when revoked
    val f1 = OnlineCheck.apply(st, OnlineCheck.Reply("active", t0 + day, 0, -1, "", 0, "", "", "", "", "", features = setOf("live")), t0 + day)
    eq("features from the server are kept", OnlineState.fromJson(f1.toJson()).features, setOf("live"))
    eq("a revoked licence loses them", OnlineCheck.apply(f1, rep("revoked"), t0 + 2 * day).features, emptySet<String>())
    eq("switched off on the server: gone", OnlineCheck.apply(f1, rep("active"), t0 + 2 * day).features, emptySet<String>())
    val r4 = OnlineCheck.apply(r2, rep("unknown"), t0 + 7 * day)
    check("unknown changes nothing about the licence", r4.revoked && r4.revokedSinceMs == r2.revokedSinceMs)
    eq("a http base is ignored", OnlineCheck.apply(st, rep("active", base = "http://evil"), t0).base, "")
    eq("an https base is taken", OnlineCheck.apply(st, rep("active", base = "https://new.example.com/"), t0).base, "https://new.example.com")
    check("an old exp cannot shorten a renewal", OnlineCheck.apply(r3, rep("active", exp = t0 + 10 * day), t0).expMs == t0 + 900 * day)
    eq("state survives storage", OnlineState.fromJson(r3.toJson()), r3)
    eq("no state is the empty state", OnlineState.fromJson(null), OnlineState())
    eq("garbage state is the empty state", OnlineState.fromJson("{{"), OnlineState())
    check("due after a day", OnlineCheck.due(OnlineState(checkedMs = t0), t0 + day + 1))
    check("not due within a day", !OnlineCheck.due(OnlineState(checkedMs = t0), t0 + day - 1))
    check("due when the clock went back", OnlineCheck.due(OnlineState(checkedMs = t0), t0 - 1))

    val ds = DeviceStatus(id, DeviceStatus.LICENSED, 0, "AB12-CD34", expiresMs = t0, graceDaysLeft = 5, graceReason = "expired")
    eq("device status keeps expiry and grace over the wire", DeviceStatus.fromJson(DeviceStatus.toJson(ds)), ds)
    eq("an old unit's status still reads", DeviceStatus.fromJson("{\"deviceId\":\"$id\",\"status\":\"licensed\"}").graceDaysLeft, -1)

    // the real Worker's reply (server/test/fixture.json, written by server/test/test.mjs) verifies here: same format on both sides
    val fxFile = listOf("server/test/fixture.json", "../../server/test/fixture.json").map { File(it) }.firstOrNull { it.isFile }
    if (fxFile != null) {
        val fx = org.json.JSONObject(fxFile.readText())
        val rp = OnlineCheck.parse(fx.getString("serverPublicKey"), fx.getString("reply"), fx.getString("device"), fx.getString("nonce"))
        check("the Worker's reply verifies", rp != null)
        if (rp != null) {
            eq("the Worker's reply reads", listOf(rp.status, rp.latestCode, rp.base), listOf("active", 50, "https://new.example.com"))
            check("the Worker's renewal date arrives", rp.expMs > 0 && rp.graceDays == 5)
        }
        eq("the Worker's reply for another nonce is refused", OnlineCheck.parse(fx.getString("serverPublicKey"), fx.getString("reply"), fx.getString("device"), "ffff"), null)
    }

    // an admin request signed here (raw 64-byte form) is what server/test/interop.mjs checks with WebCrypto
    File("tools/logic-tests/build").takeIf { it.isDirectory }?.let { dir ->
        val body = "{\"action\":\"list\",\"ts\":1,\"rid\":\"00112233aabbccdd\"}"
        File(dir, "admin-sample.json").writeText(org.json.JSONObject().put("pub", ownerPub).put("body", body)
            .put("sig", License.hex(Sig.sign(ownerPriv, body.toByteArray(), raw = true))).toString())
    }

    // the owner's requests to the server: signed body, a loopback server, the list
    run {
        val (b, sg) = AdminApi.signedBody(ownerPriv, "create", mapOf("id" to "L-1", "name" to null, "type" to "annual"), t0, "00112233aabbccdd")
        val jo = org.json.JSONObject(b)
        eq("body carries action, time, rid", listOf(jo.getString("action"), jo.getLong("ts"), jo.getString("rid")), listOf("create", t0, "00112233aabbccdd"))
        check("empty fields are left out", !jo.has("name") && jo.getString("type") == "annual")
        check("the owner signature covers the exact body", Sig.verify(ownerPub, b.toByteArray(), License.unhex(sg)!!))
        check("another key's signature does not", !Sig.verify(License.publicHex(License.generateKeyPair()), b.toByteArray(), License.unhex(sg)!!))
        check("licence numbers look right and differ", Regex("L-[0-9A-F]{8}").matches(AdminApi.newLicenseId()) && AdminApi.newLicenseId() != AdminApi.newLicenseId())
        var seen: Triple<String, String?, String>? = null
        val http = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/api/admin") { ex ->
            val body = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            seen = Triple(ex.requestMethod, ex.requestHeaders.getFirst("X-Sig"), body)
            val act = org.json.JSONObject(body).getString("action")
            val (code, out) = when (act) {
                "list" -> 200 to """{"ok":true,"now":5,"total":2,"rows":[{"id":"L-1","device":"$id","name":"Ali","type":"annual","exp":99,"grace":20,"status":"revoked","message":"","created":1,"last_seen":7,"ver":49},{"id":"L-2","device":"X","type":"open","status":"active","created":2}]}"""
                else -> 401 to """{"error":"not allowed"}"""
            }
            ex.sendResponseHeaders(code, out.length.toLong()); ex.responseBody.use { it.write(out.toByteArray()) }
        }
        http.start()
        val base = "http://127.0.0.1:${http.address.port}"
        try {
            val l = AdminApi.list(base, ownerPriv, "ali")
            eq("list reads rows", l.rows.map { it.id to it.name }, listOf("L-1" to "Ali", "L-2" to ""))
            check("row fields", l.rows[0].annual && l.rows[0].revoked && l.rows[0].expMs == 99L && l.rows[0].grace == 20 && l.rows[0].lastSeenMs == 7L && l.rows[1].grace == -1 && !l.rows[1].annual)
            eq("total and server time", l.total to l.nowMs, 2 to 5L)
            eq("it was a POST with a signature that verifies", seen!!.first to Sig.verify(ownerPub, seen!!.third.toByteArray(), License.unhex(seen!!.second!!)!!), "POST" to true)
            val err = runCatching { AdminApi.call(base, ownerPriv, "revoke", mapOf("id" to "L-1")) }.exceptionOrNull() as? AdminError
            eq("a refusal says why", err?.http to err?.message, 401 to "not allowed")
        } finally { http.stop(0) }
        val down = runCatching { AdminApi.call("http://127.0.0.1:1", ownerPriv, "list") }.exceptionOrNull() as? AdminError
        eq("no server: error with http 0", down?.http, 0)
    }

    // the theme status
    val yst = ThemeAccess.status(ownerPub, yearly, id, 0, t0 + 360 * day) as ThemeStatus.Licensed
    eq("status shows days to the end", yst.daysToExpiry, 5)
    val gst = ThemeAccess.status(ownerPub, yearly, id, 0, t0 + 380 * day) as ThemeStatus.Licensed
    eq("status shows the grace", gst.graceDaysLeft to gst.graceReason, 5 to "expired")
    eq("past the grace the look is plain", ThemeAccess.status(ownerPub, yearly, id, 0, t0 + 400 * day), ThemeStatus.Locked)
    eq("a revoked old licence is plain after its days", ThemeAccess.status(ownerPub, License.sign(ownerPriv, id, 5, "o"), id, 0, t0 + 20 * day, revoked), ThemeStatus.Locked)
    check("a revoked old licence still shows inside its days", (ThemeAccess.status(ownerPub, License.sign(ownerPriv, id, 5, "o"), id, 0, t0 + 2 * day, revoked) as ThemeStatus.Licensed).graceDaysLeft > 0)
    check("an open licence is not locked by being offline for years", ThemeAccess.status(ownerPub, License.sign(ownerPriv, id, 5, "o"), id, 0, t0 + 3000 * day) is ThemeStatus.Licensed)
}

fun mapLinksTests() {
    val here = GeoPoint(22.690351, 58.549730)
    eq("coordinates have six decimals", MapLinks.coords(here), "22.690351,58.549730")
    eq("a marker link", MapLinks.placeUri(here, "My car"), "geo:22.690351,58.549730?q=22.690351,58.549730(My%20car)")
    check("arabic labels are encoded", !MapLinks.placeUri(here, "سيارتي").contains("س"))
    check("a share link", MapLinks.shareLink(here).endsWith("query=22.690351,58.549730"))
    // a straight drive north: 41 points about 110 m apart
    val drive = (0..40).map { GeoPoint(30.0 + it * 0.001, 31.0) }
    val few = MapLinks.sample(drive, 10)
    eq("ten points are kept", few.size, 10)
    eq("first and last are kept", few.first() to few.last(), drive.first() to drive.last())
    check("they are spread evenly", few.zipWithNext().all { (a, b) -> distanceMeters(a, b) in 400.0..600.0 })
    eq("a short route is left alone", MapLinks.sample(drive.take(5), 10), drive.take(5))
    val link = MapLinks.routeLink(drive)!!
    check("directions link starts with origin and destination", link.startsWith("https://www.google.com/maps/dir/?api=1&origin=30.000000,31.000000&destination=30.040000,31.000000"))
    eq("eight waypoints between", link.substringAfter("&waypoints=").split("%7C").size, 8)
    check("driving mode", link.contains("travelmode=driving"))
    eq("one point is no route", MapLinks.routeLink(listOf(here)), null)
    eq("standing still is no route", MapLinks.routeLink(List(30) { GeoPoint(30.0, 31.0) }), null)
    eq("a tiny hop is no route", MapLinks.routeLink(listOf(GeoPoint(30.0, 31.0), GeoPoint(30.0005, 31.0))), null)
    eq("two far points are a route without waypoints", MapLinks.routeLink(listOf(GeoPoint(30.0, 31.0), GeoPoint(30.05, 31.0)))!!.contains("waypoints"), false)
}

fun crashLogTests() {
    val f = java.io.File(java.nio.file.Files.createTempDirectory("crash").toFile(), "crash.txt")
    eq("no crash yet", CrashLog.read(f), null)
    CrashLog.record(f, IllegalStateException("boom", RuntimeException("root cause")), "1.2.3", "main", 1_700_000_000_000)
    val text = CrashLog.read(f)!!
    check("the report names the error, its cause, the version and the thread", text.contains("IllegalStateException: boom") && text.contains("root cause") && text.contains("v1.2.3") && text.contains("thread main"))
    CrashLog.record(f, NullPointerException("again"), "1.2.4", "worker", 1_700_000_001_000)
    check("a new report replaces the old one", CrashLog.read(f)!!.contains("again") && !CrashLog.read(f)!!.contains("boom"))
    CrashLog.record(java.io.File("/nonexistent-dir/x"), RuntimeException("x"), "1", "t", 0) // must not throw
    CrashLog.record(f, RuntimeException("android.os.DeadSystemException"), "1.2.5", "main", 1_700_000_002_000)
    check("a dead Android system is named as such", CrashLog.read(f)!!.contains("not a fault of the app"))
    CrashLog.clear(f)
    eq("cleared", CrashLog.read(f), null)
}

fun hardwareIdTests() {
    eq("a real serial is kept (lower case)", HardwareId.usableSerial(" ABC123XYZ "), "abc123xyz")
    for (bad in listOf(null, "", "unknown", "UNKNOWN", "0123456789ABCDEF", "12345678", "aaaaaaaa", "010101", "abc", "null", "N/A"))
        eq("placeholder serial is refused: $bad", HardwareId.usableSerial(bad), null)
    eq("a real mac", HardwareId.usableMac("AA:BB:CC:11:22:33"), "aa:bb:cc:11:22:33")
    eq("the made-up mac is refused", HardwareId.usableMac("02:00:00:00:00:00"), null)
    eq("a blank mac is refused", HardwareId.usableMac("00:00:00:00:00:00"), null)
    eq("junk is refused", HardwareId.usableMac("hello"), null)
    eq("serial wins over mac", HardwareId.pickStrong("SN123456", "aa:bb:cc:11:22:33"), "serial:sn123456")
    eq("mac when the serial is a placeholder", HardwareId.pickStrong("unknown", "aa:bb:cc:11:22:33"), "mac:aa:bb:cc:11:22:33")
    eq("nothing strong", HardwareId.pickStrong("unknown", null), null)
    eq("android id", HardwareId.pickAndroidId("abcdef0123456789"), "androidid:abcdef0123456789")
    eq("the broken android id is refused", HardwareId.pickAndroidId("9774d56d682e549c"), null)
    eq("source of a seed", listOf("serial:x", "mac:aa", "androidid:z", "random:q", "weird").map(HardwareId::sourceOf), listOf("serial", "mac", "androidid", "random", "random"))
    check("different seeds give different ids", License.deviceId("serial:aaa111") != License.deviceId("serial:aaa112"))
}

fun ownerKeyTests() {
    // The key built into the unit app must be a real EC public key, or every unit would lock after the trial with no way to activate.
    check("the built-in owner key is a valid public key", OWNER_PUBLIC_KEY.isEmpty() || runCatching {
        java.security.KeyFactory.getInstance("EC").generatePublic(java.security.spec.X509EncodedKeySpec(License.unhex(OWNER_PUBLIC_KEY.substringBefore(','))!!)); true
    }.getOrDefault(false))
    check("its fingerprint has the expected shape", OWNER_PUBLIC_KEY.isEmpty() || Regex("[0-9A-F]{4}-[0-9A-F]{4}").matches(License.fingerprint(OWNER_PUBLIC_KEY)))
    println("owner key fingerprint: " + License.fingerprint(OWNER_PUBLIC_KEY))
}

fun themeAccessTests() {
    val owner = License.generateKeyPair()
    val pub = License.publicHex(owner)
    val id = License.deviceId("unit-A")
    val day = 24L * 60 * 60 * 1000
    val t0 = 1_700_000_000_000L
    eq("no owner key: nothing is locked", ThemeAccess.status("", null, id, 0, t0), ThemeStatus.Open)
    eq("first run: a full trial", ThemeAccess.status(pub, null, id, 0, t0), ThemeStatus.Trial(7))
    eq("day 2: six days left", ThemeAccess.status(pub, null, id, t0, t0 + day + 1), ThemeStatus.Trial(6))
    eq("just before the end: one day left", ThemeAccess.status(pub, null, id, t0, t0 + 7 * day - 1000), ThemeStatus.Trial(1))
    eq("after 7 days: plain look", ThemeAccess.status(pub, null, id, t0, t0 + 7 * day), ThemeStatus.Locked)
    eq("a clock set back gives nothing back", ThemeAccess.status(pub, null, id, t0, t0 - 30 * day), ThemeStatus.Trial(7))
    val lic = License.sign(License.privateHex(owner), id, t0, "Car")
    eq("licensed even after the trial", ThemeAccess.status(pub, lic, id, t0, t0 + 400 * day), ThemeStatus.Licensed("Car", t0))
    val forOther = License.sign(License.privateHex(owner), License.deviceId("unit-B"), t0, "Other")
    eq("a licence for another unit does not unlock this one", ThemeAccess.status(pub, forOther, id, t0, t0 + 400 * day), ThemeStatus.Locked)
    eq("and the reason is given", ThemeAccess.refusal(pub, forOther, id), "device")
    eq("garbage is just bad", ThemeAccess.refusal(pub, "nonsense", id), "bad")
    eq("no key built in", ThemeAccess.refusal("", lic, id), "nokey")
    check("locked means not themed", !ThemeStatus.Locked.themed && ThemeStatus.Open.themed && ThemeStatus.Trial(3).themed)
}

fun phonePlayerTests() {
    eq("a plain link", StreamLinks.isStreamUrl("https://radio.example.com/stream.mp3"), true)
    eq("http works too", StreamLinks.isStreamUrl("http://a.b/c"), true)
    eq("a file path is not a link", StreamLinks.isStreamUrl("/sdcard/a.mp3"), false)
    eq("other schemes are refused", StreamLinks.isStreamUrl("file:///etc/passwd"), false)
    eq("spaces are refused", StreamLinks.isStreamUrl("https://a.b/c d"), false)
    eq("youtube is played by the unit (sound only)", StreamLinks.isUnsupportedPage("https://www.youtube.com/watch?v=abc"), false)
    eq("short youtube link too", StreamLinks.isUnsupportedPage("https://youtu.be/abc"), false)
    eq("spotify is not a stream", StreamLinks.isUnsupportedPage("https://open.spotify.com/track/1"), true)
    eq("a radio is fine", StreamLinks.isUnsupportedPage("https://radio.example.com/live"), false)
    eq("link found in a shared text", StreamLinks.firstUrl("Listen: https://a.b/c.mp3, enjoy"), "https://a.b/c.mp3")
    eq("no link in a text", StreamLinks.firstUrl("hello"), null)
    eq("title from the file name", StreamLinks.titleOf("https://a.b/music/my_song-one.mp3"), "my song one")
    eq("title from the host when there is no file name", StreamLinks.titleOf("https://radio.example.com/"), "radio.example.com")
    val np = NowPlaying(true, "Song", "Artist", true, 12_000, 200_000)
    eq("now playing survives json", NowPlaying.fromJson(NowPlaying.toJson(np)), np)

    val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
    val player = object : HttpReceiver.Player {
        override fun nowPlaying() = NowPlaying(true, "Now", "Me", false, 5, 10)
        override fun playPath(path: String, enqueue: Boolean) { calls += (if (enqueue) "queue:" else "play:") + java.io.File(path).name }
        override fun playUrl(url: String, title: String): String? { calls += "url:$url:$title"; return null }
        override fun control(cmd: String, positionMs: Long) { calls += "ctl:$cmd:$positionMs" }
    }
    val out = java.nio.file.Files.createTempDirectory("pp").toFile()
    val music = java.io.File(out, "m").apply { mkdirs() }
    val song = java.io.File(music, "song.mp3").also { it.writeText("abc") }
    val doc = java.io.File(music, "report.txt").also { it.writeText("abc") }
    val tokens = object : HttpReceiver.Tokens { override fun issue(device: String) = "t1"; override fun nameOf(token: String) = if (token == "t1") "Phone" else null }
    val provider = object : HttpReceiver.Provider {
        override fun items() = listOf(UnitItem("a1", "song.mp3", 3, Protocol.GROUP_FILES), UnitItem("d1", "report.txt", 3, Protocol.GROUP_EXPORT))
        override fun fileFor(id: String) = when (id) { "a1" -> song; "d1" -> doc; else -> null }
    }
    val server = HttpReceiver("1111", { k -> java.io.File(out, k.name) }, object : HttpReceiver.Listener {
        override fun onProgress(name: String, done: Long, total: Long) {}
        override fun onSaved(file: java.io.File, kind: ReceiveKind, device: String) {}
        override fun onFailed(name: String, reason: String, device: String) {}
    }, tokens, provider, player = player)
    val port = server.start(19965)
    val token = UnitClient.pair("127.0.0.1", port, "1111", "Phone")

    eq("the phone sees what plays", UnitClient.nowPlaying("127.0.0.1", port, token), NowPlaying(true, "Now", "Me", false, 5, 10))
    UnitClient.control("127.0.0.1", port, token, "toggle")
    UnitClient.control("127.0.0.1", port, token, "seek", 42_000)
    check("controls reach the player", calls.containsAll(listOf("ctl:toggle:0", "ctl:seek:42000")))
    UnitClient.playUrl("127.0.0.1", port, token, "https://radio.example.com/live.mp3", "Radio One")
    check("a link is played with its title", "url:https://radio.example.com/live.mp3:Radio One" in calls)
    eq("a non-link is refused", (runCatching { UnitClient.playUrl("127.0.0.1", port, token, "file:///etc/passwd", "x") }.exceptionOrNull() as? UnitException)?.status, 400)
    UnitClient.playItem("127.0.0.1", port, token, "a1")
    check("an offered song is played", "play:song.mp3" in calls)
    eq("an offered document is not played", (runCatching { UnitClient.playItem("127.0.0.1", port, token, "d1") }.exceptionOrNull() as? UnitException)?.status, 404)
    eq("an id that was never offered is not played", (runCatching { UnitClient.playItem("127.0.0.1", port, token, "../x") }.exceptionOrNull() as? UnitException)?.status, 404)
    val noToken = runCatching { UnitClient.nowPlaying("127.0.0.1", port, "bad") }.exceptionOrNull() as? UnitException
    eq("the player needs the token", noToken?.status, 403)

    calls.clear()
    val bytes = "x".repeat(5000).toByteArray()
    UnitClient.upload("127.0.0.1", port, token, "one.mp3", bytes.inputStream(), bytes.size.toLong(), play = "1")
    UnitClient.upload("127.0.0.1", port, token, "two.mp3", bytes.inputStream(), bytes.size.toLong(), play = "queue")
    UnitClient.upload("127.0.0.1", port, token, "three.mp3", bytes.inputStream(), bytes.size.toLong())
    UnitClient.upload("127.0.0.1", port, token, "clip.mp4", bytes.inputStream(), bytes.size.toLong(), play = "1")
    eq("first plays, next ones queue, plain upload and video do not play", calls.toList(), listOf("play:one.mp3", "queue:two.mp3"))
    server.stop()
}

fun licenseOverWifiTests() {
    val owner = License.generateKeyPair()
    val pub = License.publicHex(owner)
    val unitId = License.deviceId("the-unit")
    var installed: String? = null
    val licensing = object : HttpReceiver.Licensing {
        override fun status() = DeviceStatus(unitId, if (installed == null) DeviceStatus.TRIAL else DeviceStatus.LICENSED, if (installed == null) 5 else 0, License.fingerprint(pub))
        override fun install(license: String, from: String): String? =
            if (License.verify(pub, license, unitId) != null) { installed = license; null } else ThemeAccess.refusal(pub, license, unitId)
        override fun remove(from: String) { installed = null }
    }
    val tokens = object : HttpReceiver.Tokens {
        override fun issue(device: String) = "t1"
        override fun nameOf(token: String) = if (token == "t1") "Phone" else null
    }
    val out = java.nio.file.Files.createTempDirectory("lic").toFile()
    val server = HttpReceiver("1357", { k -> java.io.File(out, k.name) }, object : HttpReceiver.Listener {
        override fun onProgress(name: String, done: Long, total: Long) {}
        override fun onSaved(file: java.io.File, kind: ReceiveKind, device: String) {}
        override fun onFailed(name: String, reason: String, device: String) {}
    }, tokens, licensing = licensing)
    val port = server.start(19865)
    val token = UnitClient.pair("127.0.0.1", port, "1357", "Phone")
    val status = UnitClient.device("127.0.0.1", port, token)
    eq("the phone reads the unit id and state", status, DeviceStatus(unitId, DeviceStatus.TRIAL, 5, License.fingerprint(pub)))
    val noToken = runCatching { UnitClient.device("127.0.0.1", port, "nope") }.exceptionOrNull() as? UnitException
    eq("an unknown token cannot read it", noToken?.status, 403)

    val wrong = License.sign(License.privateHex(License.generateKeyPair()), unitId, 1, "Thief")
    eq("a licence from a stranger is refused", (runCatching { UnitClient.installLicense("127.0.0.1", port, token, wrong) }.exceptionOrNull() as? UnitException)?.code, "bad")
    val forOtherUnit = License.sign(License.privateHex(owner), License.deviceId("elsewhere"), 1, "Elsewhere")
    eq("a licence for another unit is refused", (runCatching { UnitClient.installLicense("127.0.0.1", port, token, forOtherUnit) }.exceptionOrNull() as? UnitException)?.code, "device")
    check("nothing was installed", installed == null)

    val good = License.sign(License.privateHex(owner), unitId, 2, "Mine")
    UnitClient.installLicense("127.0.0.1", port, token, good)
    eq("the right licence is installed", installed, good)
    eq("and the unit reports it", UnitClient.device("127.0.0.1", port, token).status, DeviceStatus.LICENSED)
    UnitClient.removeLicense("127.0.0.1", port, token)
    check("a licence can be taken back", installed == null)
    server.stop()
}

fun transferLogTests() {
    val f = java.io.File(java.nio.file.Files.createTempDirectory("log").toFile(), "transfers.json")
    val log = TransferLog(f, limit = 3)
    eq("starts empty", log.entries().size, 0)
    log.add(TransferEntry(1_000, Direction.SENT, "a.mp4", 5_000_000, "Unit", true))
    log.add(TransferEntry(2_000, Direction.RECEIVED, "trips.csv", 1_200, "Unit", true))
    log.add(TransferEntry(3_000, Direction.SENT, "b.mp3", 0, "Unit", false, "space"))
    eq("newest first", log.entries().map { it.name }, listOf("b.mp3", "trips.csv", "a.mp4"))
    log.add(TransferEntry(4_000, Direction.SENT, "c.mp4", 1, "Unit", true))
    eq("only the newest are kept", log.entries().map { it.name }, listOf("c.mp4", "b.mp3", "trips.csv"))
    val again = TransferLog(f, limit = 3).entries()
    eq("survives a restart", again.map { it.name }, listOf("c.mp4", "b.mp3", "trips.csv"))
    eq("failure and note are kept", again[1].ok to again[1].note, false to "space")
    val text = TransferLog.toText(again, arabic = false, zone = java.util.TimeZone.getTimeZone("UTC"))
    check("text shows a failure", text.contains("b.mp3") && text.contains("[failed: space]"))
    check("text shows direction", text.contains("received") && text.contains("sent"))
    eq("sizes", listOf(TransferLog.size(512), TransferLog.size(1536), TransferLog.size(5_242_880)), listOf("512 B", "1.5 KB", "5.0 MB"))
    check("a broken file is an empty log", run { f.writeText("not json"); TransferLog(f).entries().isEmpty() })
    log.clear()
    check("clear empties it", log.entries().isEmpty() && !f.exists())
    val items = listOf(UnitItem("a", "x.mp4", 10, Protocol.GROUP_VIDEOS), UnitItem("b", "انت.csv", -1, Protocol.GROUP_EXPORT))
    eq("items survive json", Protocol.itemsFromJson(Protocol.itemsToJson(items)), items)
}

fun localVideoTests() {
    check("mp4 is a video", LocalVideos.isVideo("a.MP4"))
    check("mkv is a video", LocalVideos.isVideo("clip.mkv"))
    check("mp3 is not a video", !LocalVideos.isVideo("a.mp3"))
    check("no extension is not a video", !LocalVideos.isVideo("video"))
    eq("title drops extension and underscores", LocalVideos.titleOf("VID_2024_01.mp4"), "VID 2024 01")
    val root = java.nio.file.Files.createTempDirectory("vids").toFile()
    java.io.File(root, "DCIM/front").mkdirs(); java.io.File(root, "Android/data").mkdirs(); java.io.File(root, ".hidden").mkdirs()
    java.io.File(root, "DCIM/front/clip10.mp4").writeText("x")
    java.io.File(root, "DCIM/front/clip2.mp4").writeText("x")
    java.io.File(root, "DCIM/notes.txt").writeText("x")
    java.io.File(root, "Android/data/secret.mp4").writeText("x")
    java.io.File(root, ".hidden/h.mp4").writeText("x")
    java.io.File(root, "movie.mkv").writeText("x")
    eq("found, natural order, skipping system and hidden folders", LocalVideos.scan(listOf(root)).map { it.name }, listOf("clip2.mp4", "clip10.mp4", "movie.mkv"))
    eq("the limit is respected", LocalVideos.scan(listOf(root), limit = 2).size, 2)
    eq("depth is respected", LocalVideos.scan(listOf(root), maxDepth = 0).map { it.name }, listOf("movie.mkv"))
    eq("a missing root is fine", LocalVideos.scan(listOf(java.io.File(root, "nope"))), emptyList<java.io.File>())
}

fun uiScaleTests() {
    near("car screen is untouched", UiScale.factor(1280f, 720f, 0).toDouble(), (1f).toDouble(), 0.001)
    near("small head unit is untouched", UiScale.factor(860f, 480f, 0).toDouble(), (1f).toDouble(), 0.001)
    near("phone sideways shrinks by height", UiScale.factor(873f, 393f, 0).toDouble(), (393f / 430f).toDouble(), 0.001)
    near("narrow phone shrinks by width", UiScale.factor(640f, 400f, 0).toDouble(), (0.8).toDouble(), 0.001)
    near("never below the floor", UiScale.factor(300f, 150f, 0).toDouble(), (0.55).toDouble(), 0.001)
    near("manual percentage wins", UiScale.factor(1280f, 720f, 85).toDouble(), (0.85).toDouble(), 0.001)
    near("manual is clamped low", UiScale.factor(1280f, 720f, 10).toDouble(), (0.6).toDouble(), 0.001)
    near("manual is clamped high", UiScale.factor(1280f, 720f, 400).toDouble(), (1.5).toDouble(), 0.001)
    near("unknown size is safe", UiScale.factor(0f, 0f, 0).toDouble(), (1f).toDouble(), 0.001)
}

fun backupTests() {
    val dir = java.nio.file.Files.createTempDirectory("backup").toFile()
    val ctx = Context(dir)
    val prefs = Prefs(ctx)
    prefs.speedLimit = 110; prefs.engineTenths = 24; prefs.youtubeKey = "KEY"; prefs.autoStart = false
    java.io.File(dir, "trips.json").writeText("[{\"id\":1}]")
    java.io.File(dir, "fuel.json").writeText("[]")
    val text = Backup.create(ctx, prefs, 5L)
    check("backup is valid", Backup.isValid(text))
    check("backup has the key", text.contains("KEY"))

    // another unit: empty, then restored
    val dir2 = java.nio.file.Files.createTempDirectory("backup2").toFile()
    val ctx2 = Context(dir2)
    val prefs2 = Prefs(ctx2)
    java.io.File(dir2, "places.json").writeText("[1]")  // not in the backup: must be gone afterwards
    check("restore works", Backup.restore(ctx2, prefs2, text))
    eq("restored speed limit", Prefs(ctx2).speedLimit, 110)
    eq("restored engine", Prefs(ctx2).engineTenths, 24)
    eq("restored key", Prefs(ctx2).youtubeKey, "KEY")
    eq("restored boolean", Prefs(ctx2).autoStart, false)
    eq("restored trips file", java.io.File(dir2, "trips.json").readText(), "[{\"id\":1}]")
    check("file missing in backup is removed", !java.io.File(dir2, "places.json").exists())

    // bad input changes nothing
    java.io.File(dir2, "trips.json").writeText("[]")
    check("garbage is refused", !Backup.restore(ctx2, prefs2, "nope"))
    check("another app's json is refused", !Backup.restore(ctx2, prefs2, "{\"app\":\"x\"}"))
    check("newer version is refused", !Backup.isValid(text.replace("\"version\":1", "\"version\":9")))
    check("damaged data file is refused", !Backup.restore(ctx2, prefs2, text.replace("[{\\\"id\\\":1}]", "{broken")))
    eq("refused restore left files alone", java.io.File(dir2, "trips.json").readText(), "[]")
    eq("refused restore left settings alone", Prefs(ctx2).speedLimit, 110)
}

fun youtubeAudioTests() {
    val id = "dQw4w9WgXcQ"
    eq("bare id", YouTubeAudio.videoIdOf(id), id)
    eq("watch link", YouTubeAudio.videoIdOf("https://www.youtube.com/watch?v=$id&t=30s"), id)
    eq("mobile watch link", YouTubeAudio.videoIdOf("https://m.youtube.com/watch?feature=share&v=$id"), id)
    eq("short link", YouTubeAudio.videoIdOf("https://youtu.be/$id?si=abc"), id)
    eq("shorts link", YouTubeAudio.videoIdOf("https://www.youtube.com/shorts/$id"), id)
    eq("music link", YouTubeAudio.videoIdOf("https://music.youtube.com/watch?v=$id&list=x"), id)
    eq("link without scheme", YouTubeAudio.videoIdOf("youtu.be/$id"), id)
    eq("a search is not a link", YouTubeAudio.videoIdOf("amr diab"), null)
    eq("another site", YouTubeAudio.videoIdOf("https://example.com/watch?v=$id"), null)
    eq("channel page", YouTubeAudio.videoIdOf("https://www.youtube.com/@someone"), null)

    val search = """{"contents":{"twoColumn":{"primary":{"sections":[{"itemSection":{"contents":[
        {"videoRenderer":{"videoId":"aaaaaaaaaaa","title":{"runs":[{"text":"Song "},{"text":"One"}]},"ownerText":{"runs":[{"text":"Singer"}]},"lengthText":{"simpleText":"3:21"}}},
        {"shelfRenderer":{"content":{"verticalListRenderer":{"items":[{"videoRenderer":{"videoId":"bbbbbbbbbbb","title":{"runs":[{"text":"Two"}]},"longBylineText":{"runs":[{"text":"Other"}]}}}]}}}},
        {"videoRenderer":{"videoId":"aaaaaaaaaaa","title":{"runs":[{"text":"duplicate"}]}}},
        {"channelRenderer":{"channelId":"c"}}]}}]}}}}"""
    val found = YouTubeAudio.parseSearch(search)
    eq("search: two videos, duplicate and channel dropped", found.map { it.id }, listOf("aaaaaaaaaaa", "bbbbbbbbbbb"))
    eq("search: title from runs", found[0].title, "Song One")
    eq("search: channel and duration", found[0].channel to found[0].duration, "Singer" to "3:21")
    eq("search: channel from byline", found[1].channel, "Other")
    eq("search: bad json", YouTubeAudio.parseSearch("not json").size, 0)

    val player = """{"playabilityStatus":{"status":"OK"},"videoDetails":{"title":"T","author":"A"},"streamingData":{"adaptiveFormats":[
        {"mimeType":"video/mp4; codecs=\"avc1\"","url":"https://v/1","bitrate":900000},
        {"mimeType":"audio/webm; codecs=\"opus\"","url":"https://a/webm","bitrate":160000},
        {"mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","url":"https://a/low","bitrate":48000},
        {"mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","url":"https://a/high","bitrate":128000},
        {"mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","signatureCipher":"s=x","bitrate":999999}]}}"""
    val ok = YouTubeAudio.parseStream(player)
    eq("stream: AAC with the best bitrate, no cipher", (ok as? YtResult.Ok)?.value?.url, "https://a/high")
    eq("stream: title and author", (ok as? YtResult.Ok)?.value?.let { it.title to it.channel }, "T" to "A")
    val onlyWebm = YouTubeAudio.parseStream("""{"streamingData":{"adaptiveFormats":[{"mimeType":"audio/webm; codecs=\"opus\"","url":"https://a/webm","bitrate":1}]}}""")
    eq("stream: falls back to webm", (onlyWebm as? YtResult.Ok)?.value?.url, "https://a/webm")
    eq("stream: login required is blocked", (YouTubeAudio.parseStream("""{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in"}}""") as? YtResult.Failed)?.problem, YtProblem.BLOCKED)
    eq("stream: unplayable", (YouTubeAudio.parseStream("""{"playabilityStatus":{"status":"UNPLAYABLE"}}""") as? YtResult.Failed)?.problem, YtProblem.UNAVAILABLE)
    eq("stream: no audio formats", (YouTubeAudio.parseStream("""{"streamingData":{"adaptiveFormats":[{"mimeType":"video/mp4","url":"https://v"}]}}""") as? YtResult.Failed)?.problem, YtProblem.NO_AUDIO)
    eq("stream: nothing streamable is blocked", (YouTubeAudio.parseStream("""{"playabilityStatus":{"status":"OK"}}""") as? YtResult.Failed)?.problem, YtProblem.BLOCKED)
    eq("player body names the video", org.json.JSONObject(YouTubeAudio.playerBody(id)).getString("videoId"), id)
    eq("every client is asked in its own name", YouTubeAudio.CLIENTS.map { org.json.JSONObject(YouTubeAudio.playerBody(id, it)).getJSONObject("context").getJSONObject("client").getString("clientName") }, YouTubeAudio.CLIENTS.map { it.name })
    eq("the stream remembers which agent it was issued to", (YouTubeAudio.parseStream(player, "AGENT") as? YtResult.Ok)?.value?.agent, "AGENT")
}

fun youtubeSavedTests() {
    val id = "dQw4w9WgXcQ"
    eq("file name keeps the title and the id", YtFiles.fileName("Umm Kulthum - Alf Leila", id, "m4a"), "Umm Kulthum - Alf Leila [$id].m4a")
    eq("file name drops characters a file system dislikes", YtFiles.fileName("A/B:C*D?\"E<F>G|H", id, "m4a"), "A B C D E F G H [$id].m4a")
    eq("file name of an empty title", YtFiles.fileName("  ", id, "webm"), "YouTube [$id].webm")
    eq("long titles are cut", YtFiles.fileName("x".repeat(300), id, "m4a").length, 80 + " [$id].m4a".length)
    eq("id from a saved file", YtFiles.idOf(File("/m/Song [$id].m4a")), id)
    eq("a normal file has no id", YtFiles.idOf(File("/m/Song.m4a")), null)
    eq("a half-downloaded file has no id", YtFiles.idOf(File("/m/Song [$id].m4a.part")), null)
    eq("the title shown hides the id", Audio.titleOf("Alf Leila [$id].m4a"), "Alf Leila")

    val dir = File.createTempFile("ytsaved", "").also { it.delete(); it.mkdirs() }
    File(dir, "Old [aaaaaaaaaaa].m4a").also { it.writeText("x"); it.setLastModified(1_000_000) }
    File(dir, "New [bbbbbbbbbbb].m4a").also { it.writeText("x"); it.setLastModified(9_000_000) }
    File(dir, "Partial [ccccccccccc].m4a.part").writeText("x")
    File(dir, "Other.mp3").writeText("x")
    File(dir, "Empty [ddddddddddd].m4a").writeText("")
    eq("saved list: finished songs only, newest first", YtFiles.list(dir).map { YtFiles.idOf(it) }, listOf("bbbbbbbbbbb", "aaaaaaaaaaa"))
    dir.deleteRecursively()

    val player = """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[{"mimeType":"audio/webm; codecs=\"opus\"","url":"https://a/webm","bitrate":1}]}}"""
    eq("a webm stream is saved as .webm", (YouTubeAudio.parseStream(player) as? YtResult.Ok)?.value?.ext, "webm")
    eq("an AAC stream is saved as .m4a", (YouTubeAudio.parseStream("""{"streamingData":{"adaptiveFormats":[{"mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","url":"https://a/m","bitrate":1}]}}""") as? YtResult.Ok)?.value?.ext, "m4a")
}

fun tripsCsvTests() {
    val csv = "start,end,duration_min,distance_km,avg_kmh,max_kmh,max_coolant_c,max_rpm,fuel_used_pct,l_per_100km,used_liters\n" +
        "2026-11-22 07:38,2026-11-22 08:00,22,13.89,40,117,100,4030,,17.5,2.44\n" +
        "2026-11-22 13:47,2026-11-22 14:03,15,15.74,63,121,91,2368,,12.6,1.98\n" +
        "2026-11-22 22:34,2026-11-22 22:35,0,0.44,29,55,96,1883,,,0.08\n" +
        "2026-11-07 12:18,2026-11-07 12:18,0,0.00,3,3,,,,,\n" +
        "garbage line\n" +
        "2026-11-21 10:00,2026-11-21 10:10,10,5.00,30,60,90,2000,,,\n"
    val trips = TripsCsv.parse(csv)
    eq("parsed trips (bad line skipped)", trips.size, 5)
    eq("newest first", trips.map { it.start.take(10) }, listOf("2026-11-22", "2026-11-22", "2026-11-22", "2026-11-21", "2026-11-07"))
    eq("fields", trips.last { it.start.startsWith("2026-11-22 07") }.let { listOf(it.minutes, it.km, it.avgKmh, it.maxKmh, it.maxRpm, it.lPer100, it.liters) }, listOf(22, 13.89f, 40, 117, 4030, 17.5f, 2.44f))
    eq("empty cells are null", trips.last().let { it.maxCoolantC to it.lPer100 }, (null as Int?) to (null as Float?))
    eq("times of a trip", trips.last { it.start.startsWith("2026-11-22 07") }.times, "07:38 – 08:00")
    eq("tiny trips are hidden (0.00 km), a 0.44 km one stays", TripsCsv.withoutTiny(trips).size, 4)
    val s = TripsCsv.summary(TripsCsv.withoutTiny(trips))
    eq("a custom minimum distance", TripsCsv.withoutTiny(trips, 5f).map { it.km }, listOf(15.74f, 13.89f, 5.00f))
    eq("a minimum of 0 keeps every trip", TripsCsv.withoutTiny(trips, 0f).size, trips.size)
    eq("summary: trips and days", s.trips to s.days, 4 to 2)
    check("summary: km", Math.abs(s.km - (13.89f + 15.74f + 0.44f + 5.00f)) < 0.01f)
    eq("summary: top speed", s.maxKmh, 121)
    check("summary: l/100 km over trips with fuel", Math.abs((s.lPer100 ?: 0f) - ((2.44f + 1.98f) / (13.89f + 15.74f) * 100f)) < 0.01f)
    val days = TripsCsv.byDay(trips)
    eq("days newest first", days.map { it.day }, listOf("2026-11-22", "2026-11-21", "2026-11-07"))
    eq("day: trips", days[0].trips.size, 3)
    check("day: liters", Math.abs(days[0].liters - (2.44f + 1.98f + 0.08f)) < 0.01f)
    eq("empty file", TripsCsv.parse("").size, 0)
    eq("BOM and no header", TripsCsv.parse("\uFEFF2026-11-22 07:38,2026-11-22 08:00,22,13.89,40,117,100,4030,,17.5,2.44").size, 1)
    eq("reordered columns are read by name", TripsCsv.parse("distance_km,start,end\n3.5,2026-11-22 07:38,2026-11-22 07:50").map { it.km }, listOf(3.5f))
}

fun placeShareTests() {
    fun p(text: String) = PlaceShare.parse(text)
    eq("plain coordinates", p("30.0444, 31.2357")?.target, "30.044400,31.235700")
    eq("negative coordinates", p("-33.8688,151.2093")?.let { it.lat to it.lon }, -33.8688 to 151.2093)
    eq("maps link with @", p("https://www.google.com/maps/place/Cairo+Tower/@30.0459,31.2243,17z/data=!3m1")?.let { it.lat to it.lon }, 30.0459 to 31.2243)
    eq("the pin beats the view centre", p("https://www.google.com/maps/place/X/@30.0,31.0,17z/data=!3d30.0459!4d31.2243")?.let { it.lat to it.lon }, 30.0459 to 31.2243)
    eq("q= coordinates", p("https://maps.google.com/?q=30.1,31.2")?.target, "30.100000,31.200000")
    eq("destination= coordinates", p("https://www.google.com/maps/dir/?api=1&destination=30.1,31.2")?.target, "30.100000,31.200000")
    eq("waze link", p("https://waze.com/ul?ll=30.1,31.2&navigate=yes")?.target, "30.100000,31.200000")
    eq("geo link", p("geo:30.1,31.2?q=30.1,31.2(Home)")?.target, "30.100000,31.200000")
    eq("geo link with a name only", p("geo:0,0?q=Cairo%20Tower")?.target, "Cairo Tower")
    eq("place name in the path", p("https://www.google.com/maps/place/Cairo+Tower/data=x")?.target, "Cairo Tower")
    eq("shared text with name and link", p("Cairo Tower\nhttps://www.google.com/maps/place/Cairo+Tower/@30.0459,31.2243,17z")?.target, "30.045900,31.224300")
    eq("a short link has no place until followed", p("Cairo Tower https://maps.app.goo.gl/abc123"), null)
    check("a short link needs following", PlaceShare.needsFollowing("Cairo Tower https://maps.app.goo.gl/abc123"))
    check("a long link does not", !PlaceShare.needsFollowing("https://www.google.com/maps/@30.0,31.0,17z"))
    check("a maps share is a place", PlaceShare.isPlace("Home\nhttps://maps.app.goo.gl/xyz"))
    check("coordinates are a place", PlaceShare.isPlace("30.1,31.2"))
    check("a geo link is a place", PlaceShare.isPlace("geo:30.1,31.2"))
    check("a radio link is not a place", !PlaceShare.isPlace("https://radio.example.com/live.mp3"))
    check("a YouTube link is not a place", !PlaceShare.isPlace("https://youtu.be/dQw4w9WgXcQ"))
    check("a sentence is not a place", !PlaceShare.isPlace("see you at 5, bring 2"))
    eq("out of range is no place", p("123.0,200.0"), null)
    eq("0,0 is no place", p("0,0"), null)
}

fun ecoAndCostTests() {
    // A smooth drive: 60 points, 25 m apart, a steady 50 km/h.
    fun line(n: Int, speed: (Int) -> Float, flag: (Int) -> Int = { 0 }) =
        List(n) { i -> TrackPoint(30.0 + i * 0.000225, 31.0, speed(i), flag(i)) }   // 0.000225 deg of latitude is about 25 m
    val smooth = EcoScore.of(line(60, { 50f }))
    eq("a smooth trip scores 100", smooth?.score, 100)
    eq("too few points", EcoScore.of(line(5, { 50f })), null)
    eq("too short a trip", EcoScore.of(line(12, { 50f })), null)   // 12 points x 25 m = 0.3 km
    val brakes = EcoScore.of(line(60, { 50f }, { if (it in 20..21 || it == 40) TrackPoint.FLAG_BRAKE else 0 }))
    eq("two braking events (neighbours count once)", brakes?.hardBrakes, 2)
    check("hard braking lowers the score", (brakes?.score ?: 100) < 100)
    // 20 -> 60 km/h within 25 m is about 6 m/s2.
    val launch = EcoScore.of(line(60, { if (it == 30) 60f else if (it < 30) 20f else 60f }))
    eq("one hard acceleration", launch?.hardAccels, 1)
    val speeding = EcoScore.of(line(60, { 130f }))
    check("speeding lowers the score", (speeding?.score ?: 100) < 100)
    eq("speeding share", speeding?.fastPct, 100)
    check("the score never goes below 0", (EcoScore.of(line(60, { 150f }, { TrackPoint.FLAG_BRAKE or TrackPoint.FLAG_THIRSTY }))?.score ?: 0) >= 0)

    val trips = Trip(1, 0, 60_000, 12f, 80f, 600).let { listOf(it) }
    val csv = tripsToCsv(trips, 50, eco = { EcoScore.Result(87, 2, 1, 0, 0) }).trim().split("\n")
    eq("eco columns in the header", csv[0].endsWith(",used_liters,eco_score,hard_brakes,hard_accels"), true)
    eq("eco values in the row", csv[1].split(",").takeLast(3), listOf("87", "2", "1"))
    eq("no eco columns by default", tripsToCsv(trips, 50).lines()[0].endsWith(",used_liters"), true)
    val read = TripsCsv.parse(tripsToCsv(trips, 50, eco = { EcoScore.Result(87, 2, 1, 0, 0) })).first()
    eq("the phone reads the eco columns", Triple(read.ecoScore, read.hardBrakes, read.hardAccels), Triple(87, 2, 1))
    eq("an old file has no eco", TripsCsv.parse("start,end,distance_km\n2026-11-22 07:38,2026-11-22 08:00,5.0").first().ecoScore, null)
    eq("average eco", TripsCsv.summary(listOf(
        PhoneTrip("2026-11-22 07:00", "2026-11-22 07:10", 10, 5f, 30, 60, null, null, null, null, 80),
        PhoneTrip("2026-11-22 08:00", "2026-11-22 08:10", 10, 5f, 30, 60, null, null, null, null, 60),
        PhoneTrip("2026-11-22 09:00", "2026-11-22 09:10", 10, 5f, 30, 60, null, null, null, null, null),
    )).avgEco, 70)

    check("cost of fuel", Math.abs((TripsCsv.cost(10f, 2.5f) ?: 0f) - 25f) < 0.001f)
    eq("no price, no cost", TripsCsv.cost(10f, null), null)
    eq("no litres, no cost", TripsCsv.cost(null, 2.5f), null)
    eq("zero price is no price", TripsCsv.cost(10f, 0f), null)
    val months = TripsCsv.byMonth(listOf(
        PhoneTrip("2026-11-22 07:00", "2026-11-22 07:10", 10, 5f, 30, 60, null, null, null, 1f),
        PhoneTrip("2026-11-03 07:00", "2026-11-03 07:10", 10, 15f, 30, 60, null, null, null, 2f),
        PhoneTrip("2026-10-30 07:00", "2026-10-30 07:10", 10, 7f, 30, 60, null, null, null, null),
    ))
    eq("months newest first", months.map { it.month }, listOf("2026-11", "2026-10"))
    eq("a month's totals", months[0].let { Triple(it.trips, it.km, it.liters) }, Triple(2, 20f, 3f))
}

fun webVideoTests() {
    val dm = """{"page":1,"list":[{"id":"x8abc","title":"Tom &amp; Jerry","owner.screenname":"Cartoons","thumbnail_240_url":"https://s/t.jpg","duration":125},{"id":"","title":"no id"},{"id":"x9","title":"Second","owner.screenname":"B","duration":0}]}"""
    val d = WebVideoApi.parseDailymotion(dm)
    eq("dailymotion: two videos (one without an id is dropped)", d.map { it.id }, listOf("x8abc", "x9"))
    eq("dailymotion: title, author, thumb, duration", d[0].let { listOf(it.title, it.author, it.thumb, it.durationSec) }, listOf("Tom & Jerry", "Cartoons", "https://s/t.jpg", 125))
    eq("dailymotion: no thumbnail is null", d[1].thumb, null)
    eq("dailymotion: bad json", WebVideoApi.parseDailymotion("nope").size, 0)

    val ar = """{"response":{"numFound":2,"docs":[{"identifier":"night_of_the_living_dead","title":"Night of the Living Dead","creator":["George Romero","Other"]},{"identifier":"b","title":["Array title"],"creator":"Someone"},{"identifier":"c"}]}}"""
    val a = WebVideoApi.parseArchive(ar)
    eq("archive: items with a title only", a.map { it.id }, listOf("night_of_the_living_dead", "b"))
    eq("archive: creator as a list or text", a.map { it.author }, listOf("George Romero", "Someone"))
    eq("archive: title as a list", a[1].title, "Array title")
    eq("archive: thumbnail address", a[0].thumb, "https://archive.org/services/img/night_of_the_living_dead")

    val files = """{"files":[
        {"name":"movie.ogv","format":"Ogg Video","size":"100"},
        {"name":"movie_thumb.mp4","format":"h.264","size":"500"},
        {"name":"movie.mp4","format":"h.264","size":"300000000"},
        {"name":"movie_512kb.mp4","format":"512Kb MPEG4","size":"60000000"},
        {"name":"huge.mp4","format":"h.264","size":"5000000000"},
        {"name":"sub dir/odd name.mp4","format":"MPEG4","size":"100000000"}]}"""
    eq("archive: the biggest h.264 mp4 under 800 MB", WebVideoApi.archiveFile(files), "movie.mp4")
    eq("archive: no video file", WebVideoApi.archiveFile("""{"files":[{"name":"a.txt"},{"name":"b.ogv"}]}"""), null)
    eq("archive: only a huge file still plays", WebVideoApi.archiveFile("""{"files":[{"name":"x.mp4","format":"h.264","size":"5000000000"}]}"""), "x.mp4")
    eq("archive: address encodes spaces, keeps slashes", WebVideoApi.archiveDownloadUrl("id1", "sub dir/odd name.mp4"), "https://archive.org/download/id1/sub%20dir/odd%20name.mp4")
    check("search addresses carry the query", "search=tom+%26+jerry" in WebVideoApi.dailymotionUrl("tom & jerry"))

    val m3u = "#EXTM3U\n" +
        "#EXTINF:-1 tvg-id=\"a\" tvg-logo=\"http://l/a.png\" group-title=\"News, World\",Channel A\n" +
        "http://s/a.m3u8\n" +
        "#EXTVLCOPT:http-user-agent=x\n" +
        "#EXTINF:-1,Channel B\n" +
        "https://s/b.m3u8?token=1\n" +
        "#EXTINF:-1 group-title=\"Sport\",\n" +
        "http://s/c/live.m3u8\n" +
        "ftp://nope/d.m3u8\n" +
        "http://s/plain.mp4\n"
    val ch = M3u.parse(m3u)
    eq("m3u: channels", ch.map { it.name }, listOf("Channel A", "Channel B", "live.m3u8", "plain.mp4"))
    eq("m3u: attributes (a comma inside quotes is not the name's comma)", ch[0].let { listOf(it.group, it.logo, it.url) }, listOf("News, World", "http://l/a.png", "http://s/a.m3u8"))
    eq("m3u: no attributes", ch[1].let { listOf(it.group, it.logo) }, listOf("", null))
    eq("m3u: empty name falls back to the address", ch[2].group, "Sport")
    eq("m3u: unsupported address is skipped", ch.none { it.url.startsWith("ftp") }, true)
    eq("m3u: filter by name or group", M3u.filter(ch, "news").map { it.name }, listOf("Channel A"))
    eq("m3u: empty filter keeps all", M3u.filter(ch, " ").size, 4)
    eq("m3u: empty text", M3u.parse("").size, 0)

    val pt = """{"total":3,"data":[
        {"uuid":"aaa-111","name":"Arabic &amp; talk","thumbnailUrl":"https://p/t.jpg","duration":300,"channel":{"displayName":"Chan","host":"peertube.example"},"url":"https://peertube.example/w/xyz"},
        {"uuid":"bbb-222","name":"Live now","isLive":true,"channel":{"host":"h"}},
        {"uuid":"ccc-333","name":"No channel host","duration":10,"url":"https://other.example/w/q"},
        {"name":"no uuid","channel":{"host":"h"}}]}"""
    val p = WebVideoApi.parsePeertube(pt)
    eq("peertube: videos (live and incomplete are dropped)", p.map { it.id }, listOf("peertube.example|aaa-111", "other.example|ccc-333"))
    eq("peertube: title, author with its site, duration", p[0].let { listOf(it.title, it.author, it.durationSec) }, listOf("Arabic & talk", "Chan · peertube.example", 300))
    eq("peertube: video address from its id", WebVideoApi.peertubeVideoUrl("peertube.example|aaa-111"), "https://peertube.example/api/v1/videos/aaa-111")
    eq("peertube: a bad host is refused", WebVideoApi.peertubeVideoUrl("evil/../x|1"), null)
    eq("peertube: no id", WebVideoApi.peertubeVideoUrl("nothing"), null)
    val pv = """{"files":[{"resolution":{"id":1080},"fileUrl":"https://h/1080.mp4"},{"resolution":{"id":480},"fileUrl":"https://h/480.mp4"},{"resolution":{"id":720},"fileUrl":"https://h/720.mp4?x=1"}],"streamingPlaylists":[{"playlistUrl":"https://h/master.m3u8","files":[{"resolution":{"id":360},"fileUrl":"https://h/360.mp4"}]}]}"""
    eq("peertube: the best mp4 up to 720p", WebVideoApi.peertubeFile(pv), "https://h/720.mp4?x=1")
    eq("peertube: hls when there is no mp4", WebVideoApi.peertubeFile("""{"files":[],"streamingPlaylists":[{"playlistUrl":"https://h/master.m3u8","files":[{"resolution":{"id":360},"fileUrl":"https://h/seg.m3u8"}]}]}"""), "https://h/master.m3u8")
    eq("peertube: only a huge mp4", WebVideoApi.peertubeFile("""{"files":[{"resolution":{"id":1080},"fileUrl":"https://h/1080.mp4"}]}"""), "https://h/1080.mp4")
    eq("peertube: nothing to play", WebVideoApi.peertubeFile("""{"files":[],"streamingPlaylists":[]}"""), null)

    val dmMeta = """{"qualities":{"auto":[{"type":"application/x-mpegURL","url":"https://d/master.m3u8#cell=cf3"}],"480":[{"type":"video/mp4","url":"https://d/480.mp4"}],"720":[{"type":"video/mp4","url":"https://d/720.mp4"}]}}"""
    eq("dailymotion: the adaptive stream first, fragment removed", WebVideoApi.parseDailymotionStream(dmMeta), "https://d/master.m3u8")
    eq("dailymotion: else the best fixed quality", WebVideoApi.parseDailymotionStream("""{"qualities":{"240":[{"type":"video/mp4","url":"https://d/240.mp4"}],"720":[{"type":"video/mp4","url":"https://d/720.mp4"}],"2160":[{"type":"video/mp4","url":"https://d/4k.mp4"}]}}"""), "https://d/720.mp4")
    eq("dailymotion: nothing to play", WebVideoApi.parseDailymotionStream("""{"error":{"title":"Private"}}"""), null)
    eq("dailymotion: bad json", WebVideoApi.parseDailymotionStream("x"), null)

    val idA = "a".repeat(40)
    val idB = "b".repeat(40)
    val idC = "c".repeat(40)
    eq("odysee: claim ids from Lighthouse, in order, bad ones dropped", WebVideoApi.parseLighthouseIds("""[{"claimId":"$idB","name":"x"},{"claim_id":"$idA"},{"claimId":"short"},{"name":"none"},{"claimId":"$idB"}]"""), listOf(idB, idA))
    eq("odysee: not a list", WebVideoApi.parseLighthouseIds("""{"error":"x"}"""), emptyList<String>())
    val body = org.json.JSONObject(WebVideoApi.claimSearchBody(listOf(idA, idB)))
    eq("odysee: the request asks for those claims", body.getJSONObject("params").getJSONArray("claim_ids").let { listOf(it.getString(0), it.getString(1)) } to body.getString("method"), listOf(idA, idB) to "claim_search")
    val claims = """{"jsonrpc":"2.0","result":{"items":[
        {"claim_id":"$idA","name":"first-video","canonical_url":"lbry://@chan#1/first-video#a","value":{"title":"First &amp; best","thumbnail":{"url":"https://t/a.webp"},"video":{"duration":125},"source":{"sd_hash":"abcdef0123456789","media_type":"video/mp4"}},"signing_channel":{"name":"@chan","value":{"title":"The Channel"}}},
        {"claim_id":"$idB","name":"a-song","value":{"title":"Song","source":{"media_type":"audio/mpeg"}}},
        {"claim_id":"$idC","name":"second","value":{"video":{"duration":9},"source":{"media_type":"video/mp4"}},"signing_channel":{"name":"@other"},"streaming_url":"https://cdn.example/stream/xyz"}]}}"""
    val od = WebVideoApi.parseOdyseeItems(claims, listOf(idC, idA, idB, "d".repeat(40)))
    eq("odysee: videos only, in Lighthouse's order", od.map { it.id }, listOf(idC, idA))
    eq("odysee: title, channel, thumbnail, duration", od[1].let { listOf(it.title, it.author, it.thumb, it.durationSec) }, listOf("First & best", "The Channel", "https://t/a.webp", 125))
    eq("odysee: a missing title falls back to the name, channel to its handle", od[0].let { it.title to it.author }, "second" to "@other")
    val play = WebVideoApi.parseOdyseePlay(claims)
    eq("odysee: the stream address is built from the claim", play?.streams, listOf("https://player.odycdn.com/api/v3/streams/free/first-video/$idA/abcdef.mp4"))
    eq("odysee: the page of the video", play?.page, "https://odysee.com/@chan:1/first-video:a")
    eq("odysee: a given streaming address is tried first", WebVideoApi.parseOdyseePlay("""{"result":{"items":[{"claim_id":"$idC","name":"second","streaming_url":"https://cdn.example/stream/xyz","value":{"source":{"sd_hash":"123456789"}}}]}}""")?.streams?.first(), "https://cdn.example/stream/xyz")
    eq("odysee: nothing to play", WebVideoApi.parseOdyseePlay("""{"result":{"items":[]}}"""), null)
    eq("odysee: page from a plain claim url", WebVideoApi.odyseePage("lbry://name#abc"), "https://odysee.com/name:abc")
}

fun accountTests() {
    val srv = License.generateKeyPair(); val srvPriv = License.privateHex(srv); val srvPub = License.publicHex(srv)
    val dev = License.deviceId("unit-acc")
    // the reply can carry the signed licence file; without one it is empty
    val with = OnlineCheck.signReply(srvPriv, """{"dev":"$dev","nonce":"aa11","now":5,"status":"active","lic":"CLL1.x.y"}""")
    eq("the licence file in the reply", OnlineCheck.parse(srvPub, with, dev, "aa11")?.license, "CLL1.x.y")
    val without = OnlineCheck.signReply(srvPriv, """{"dev":"$dev","nonce":"aa11","now":5,"status":"active"}""")
    eq("no file in the reply", OnlineCheck.parse(srvPub, without, dev, "aa11")?.license, "")
    // login and licence list answers
    val s = AccountApi.parseSession(org.json.JSONObject("""{"ok":true,"token":"t","user":"ali","exp":9}"""))
    eq("session", listOf(s.token, s.user, s.expMs), listOf("t", "ali", 9L))
    val l = AccountApi.parseLicenses(org.json.JSONObject("""{"ok":true,"licenses":[{"id":"L-1","device":"$dev","name":"Ali","type":"annual","exp":7,"status":"revoked","message":"m","file":"f"}]}"""))
    eq("licence list", l.map { listOf(it.id, it.annual, it.active, it.file) }, listOf(listOf("L-1", true, false, "f")))
    eq("no licences", AccountApi.parseLicenses(org.json.JSONObject("""{"ok":true}""")), emptyList<AccountLicense>())
    eq("account list", AccountApi.parseUsers(org.json.JSONObject("""{"users":[{"user":"ali","licenses":2}]}""")), listOf(AccountRow("ali", 2)))
}

fun ownerKeysTests() {
    val oldK = License.generateKeyPair(); val newK = License.generateKeyPair()
    val id = License.deviceId("unit-keys")
    val both = License.publicHex(newK) + "," + License.publicHex(oldK)
    val byOld = License.sign(License.privateHex(oldK), id, 1, "Old")
    val byNew = License.sign(License.privateHex(newK), id, 2, "New")
    check("a licence by the old key still counts when both keys are built in", License.verify(both, byOld, id) != null)
    check("a licence by the new key counts", License.verify(both, byNew, id) != null)
    check("with only the new key the old licence is refused", License.verify(License.publicHex(newK), byOld, id) == null)
    check("a stranger's licence is refused", License.verify(both, License.sign(License.privateHex(License.generateKeyPair()), id, 3, "X"), id) == null)
    eq("the code shown is the first key's", License.fingerprint(both), License.fingerprint(License.publicHex(newK)))
    // the customer's plans and the parts that can be ordered with them
    val pj = org.json.JSONObject("""{"ok":true,"currency":{"ar":"ر.ع","en":"OMR"},"whatsapp":"","email":"","plans":[{"id":"annual","ar":"سنوية","en":"Annual","price":9}],"parts":[{"id":1,"ar":"قارئ","en":"Reader","price":5,"inStock":true,"lead":7},{"id":2,"ar":"واي فاي","en":"WiFi","price":8,"inStock":false,"lead":4}]}""")
    val rp = RenewApi.parsePlans(pj)
    eq("plans carry the parts", rp.parts.map { Triple(it.id, it.inStock, it.lead) }, listOf(Triple(1, true, 7), Triple(2, false, 4)))
    eq("an old server without parts gives none", RenewApi.parsePlans(org.json.JSONObject("""{"plans":[],"currency":{}}""")).parts.size, 0)
    val pj2 = org.json.JSONObject("""{"plans":[],"currency":{},"places":[{"ar":"مسقط","en":"Muscat","w":[{"ar":"السيب","en":"As Seeb"},{"ar":"بوشر","en":"Bawshar"}]}]}""")
    eq("the places come with their wilayats", RenewApi.parsePlans(pj2).places.map { it.en to it.wilayats.map { w -> w.second } }, listOf("Muscat" to listOf("As Seeb", "Bawshar")))
}


fun tripArchiveTests() {
    val ctx = Context(tmpDir())
    val cal = java.util.Calendar.getInstance().apply { set(2026, 11, 15, 10, 0, 0); set(java.util.Calendar.MILLISECOND, 0) }
    val now = cal.timeInMillis
    fun trip(monthsAgo: Int): Trip { val st = java.util.Calendar.getInstance().apply { timeInMillis = now; add(java.util.Calendar.MONTH, -monthsAgo) }.timeInMillis; return Trip(st, st, st + 600_000, 10f, 80f, 600) }
    val store = TripStore(ctx)
    store.save(listOf(trip(0), trip(1), trip(2), trip(5), trip(5).copy(id = 1, startMs = trip(5).startMs + 3_600_000)))
    val rec = TripRecorder(store, MutableStateFlow<Float?>(0f), MutableStateFlow(ObdData()), clock = { now }, archive = TripArchive(ctx))
    eq("list keeps this and last month", rec.trips.value.size, 2)
    eq("older months archived", TripArchive(ctx).months().size, 2)
    eq("nothing lost", rec.allTrips().size, 5)
    eq("reload keeps the same split", TripRecorder(TripStore(ctx), MutableStateFlow<Float?>(0f), MutableStateFlow(ObdData()), clock = { now }, archive = TripArchive(ctx)).trips.value.size, 2)
    rec.import(listOf(trip(2)))
    eq("importing a known old trip adds nothing", rec.allTrips().size, 5)
    rec.clear()
    eq("clear empties the archive", rec.allTrips().size, 0)
}

fun tripsKeepTests() {
    val a = PhoneTrip("2026-11-01 08:00", "2026-11-01 08:30", 30, 12.5f, 25, 80, 90, 3000, 7.1f, 0.9f, 82, 1, 2)
    val b = PhoneTrip("2026-11-02 08:00", "2026-11-02 08:20", 20, 5f, 15, 60, null, null, null, null)
    val b2 = b.copy(km = 5.5f)
    val c = PhoneTrip("2026-11-03 09:00", "2026-11-03 09:10", 10, 3f, 18, 50, null, null, null, null)
    val m = TripsCsv.merge(listOf(a, b), listOf(b2, c))
    eq("kept trip survives", m.map { it.start }, listOf(c.start, b.start, a.start))
    eq("unit copy wins", m.first { it.start == b.start }.km, 5.5f)
    eq("csv round trip", TripsCsv.parse(TripsCsv.toCsv(m)), m)
}

fun garageTests() {
    val d = 86_400_000L
    val now = 1_800_000_000_000L
    eq("days today", Garage.daysLeft(now, now), 0)
    eq("days ahead", Garage.daysLeft(now + 10 * d, now), 10)
    eq("days past", Garage.daysLeft(now - 3 * d, now), -3)
    check("state ok", Garage.state(40, 30) == GState.OK)
    check("state soon", Garage.state(30, 30) == GState.SOON)
    check("state today", Garage.state(0, 30) == GState.SOON)
    check("state expired", Garage.state(-1, 30) == GState.EXPIRED)
    val es = listOf(
        GEntry("a", now - 2 * d, "fuel", 10.0, 1000, 40.0), GEntry("b", now - d, "fuel", 12.0, 1500, 30.0),
        GEntry("c", now - d, "maint", 50.5, 1500), GEntry("e", now - 400 * d, "fuel", 99.0),
    )
    eq("by cat order", Garage.byCategory(es).map { it.first }, listOf("fuel", "maint"))
    eq("by cat window", Garage.byCategory(es, now - 5 * d, now).map { it.first }, listOf("maint", "fuel"))
    check("total", Garage.total(es, now - 5 * d, now) == 72.5)
    check("l100 uses litres after the first fill", Garage.litersPer100(es)?.let { abs(it - 6.0) < 1e-9 } == true)
    check("l100 needs two", Garage.litersPer100(es.take(1)) == null)
    check("cost per km", Garage.costPerKm(es)?.let { abs(it - 171.5 / 500.0) < 1e-9 } == true)
    check("fuel cost per km counts the fills after the first", Garage.fuelCostPerKm(es)?.let { abs(it - 12.0 / 500.0) < 1e-9 } == true)
    check("fuel cost per km needs two", Garage.fuelCostPerKm(es.take(1)) == null)
    eq("money 2", Garage.money(12.5), "12.50")
    eq("money 3", Garage.money(3.125), "3.125")
    eq("money big", Garage.money(290.75), "290.75")
    val data = GData(
        listOf(GEntry("w1", now, "parts", 20.0, note = "Battery", warrantyEnd = now + 10 * d), GEntry("w2", now, "parts", 20.0, warrantyEnd = now + 90 * d), GEntry("w3", now, "parts", 1.0, warrantyEnd = now - d)),
        listOf(GDoc("i", "insurance", "Ins", now + 5 * d), GDoc("r", "registration", "Reg", now + 200 * d), GDoc("l", "license", "Lic", now - 2 * d, remindDays = 14)),
    )
    val rs = Garage.reminders(data, now)
    eq("reminder order", rs.map { it.key }, listOf("dl", "di", "ww1"))
    check("expired flagged", rs.first().state == GState.EXPIRED)
    val today = now / d
    eq("all due first time", Garage.dueNow(rs, emptyMap(), today).size, 3)
    eq("week-away waits 7 days", Garage.dueNow(rs, mapOf("ww1" to today - 3), today).map { it.key }, listOf("dl", "di"))
    eq("last week is daily", Garage.dueNow(rs, mapOf("di" to today), today).map { it.key }, listOf("dl", "ww1"))
    val back = Garage.parse(Garage.toJson(data))
    eq("json round trip", back, data)
    eq("junk json", Garage.parse("{not json"), GData())
    val hostile = Garage.parse("""{"entries":[{"id":"x","cat":"zzz","amount":-5,"photo":"../etc/passwd"},{"id":"","amount":1}],"docs":[{"id":"y","kind":"?","expiry":-9,"remind":99999}]}""")
    eq("hostile entry kept clean", hostile.entries, listOf(GEntry("x", 0L, "other", 0.0)))
    eq("hostile doc kept clean", hostile.docs, listOf(GDoc("y", "other", "", 0L, null, 365)))
}

fun pairQrTests() {
    val code = PairQr.build("http://10.0.0.5:8765", "6982")
    eq("qr text", code, "http://10.0.0.5:8765/#pin=6982")
    eq("qr round trip", PairQr.parse(code), PairQr.Target("10.0.0.5", 8765, "6982"))
    eq("qr default port", PairQr.parse("http://192.168.1.2/#pin=1234"), PairQr.Target("192.168.1.2", 8765, "1234"))
    eq("qr needs a pin", PairQr.parse("http://10.0.0.5:8765/"), null)
    eq("qr pin is 4 digits", PairQr.parse("http://10.0.0.5:8765/#pin=12345"), null)
    eq("qr other site", PairQr.parse("https://example.com/#pin=1234"), null)
    eq("qr bad host", PairQr.parse("http://a b:8765/#pin=1234"), null)
    eq("qr bad port", PairQr.parse("http://10.0.0.5:99999/#pin=1234"), null)
}

fun chatTests() {
    run {
        val key = ChatFiles.newKey()
        val plain = "صورة السيارة".toByteArray() + ByteArray(5000) { it.toByte() }
        val enc = ChatFiles.encrypt(key, plain)
        check("a file is encrypted (12-byte iv + 16-byte tag)", enc.size == plain.size + 28 && !enc.copyOfRange(12, 40).contentEquals(plain.copyOfRange(0, 28)))
        check("and decrypted back", ChatFiles.decrypt(key, enc).contentEquals(plain))
        check("a wrong key fails", runCatching { ChatFiles.decrypt(ChatFiles.newKey(), enc) }.isFailure)
        val bad = enc.copyOf().also { it[50] = (it[50] + 1).toByte() }
        check("changed bytes fail", runCatching { ChatFiles.decrypt(key, bad) }.isFailure)
        check("two keys differ", ChatFiles.newKey() != ChatFiles.newKey() && Regex("^[0-9a-f]{64}$").matches(key))
        val body = "\u0001" + """{"m":"image/jpeg","n":"car.jpg","s":1028,"f":"${"a".repeat(32)}","k":"$key","x":99}"""
        eq("a file message parsed", ChatFiles.parse(body), ChatFile("image/jpeg", "car.jpg", 1028, "a".repeat(32), key, 99))
        check("it is a picture", ChatFiles.parse(body)!!.isImage && ChatFiles.looksLikeImage(body) && ChatFiles.looksLikeImage(body.take(30)))
        eq("a text message is no file", ChatFiles.parse("hello"), null)
        eq("a damaged file message is no file", ChatFiles.parse("\u0001{\"f\":\"x\"}"), null)
        check("but still marked as one (so it is not shown raw)", ChatFiles.isFile("\u0001{\"f\""))
        val h = ChatFiles.asciiJson(org.json.JSONObject().put("n", "فاتورة.pdf"))
        check("a header keeps only ASCII", h.all { it.code in 0x20..0x7e } && org.json.JSONObject(h).getString("n") == "فاتورة.pdf")
        eq("names lose folders and odd characters", ChatFiles.safeName("../a/b:c?.pdf"), "b_c_.pdf")
        eq("an empty name", ChatFiles.safeName("  "), "file")
        val l = ChatApi.parseList(org.json.JSONObject("""{"unread":0,"files":{"used":12,"cap":500},"chats":[]}"""))
        eq("the owner's list says the space used", l.filesUsed to l.filesCap, 12L to 500L)
        val off = ChatApi.parseList(org.json.JSONObject("""{"unread":0,"off":true,"note":"Back Sunday","chats":[]}"""))
        eq("the owner's list says messages are off", off.off to off.note, true to "Back Sunday")
        eq("on by default", ChatApi.parseList(org.json.JSONObject("""{"chats":[]}""")).off, false)
    }
    val fp = ChatApi.fingerprint("A1B2c3d4e5f60718")!!
    eq("fingerprint is 64 hex", Regex("^[0-9a-f]{64}$").matches(fp), true)
    eq("fingerprint ignores case and spaces", ChatApi.fingerprint(" a1b2C3D4E5F60718 "), fp)
    eq("another phone, another fingerprint", ChatApi.fingerprint("a1b2c3d4e5f60719") == fp, false)
    eq("no id, no fingerprint", ChatApi.fingerprint(""), null)
    eq("the broken emulator id is refused", ChatApi.fingerprint("9774d56d682e549c"), null)
    eq("all zeros refused", ChatApi.fingerprint("0000000000000000"), null)
    val a = ChatMsg(1, 10, false, "hi"); val b = ChatMsg(2, 20, true, "hello"); val c = ChatMsg(3, 30, false, "ok")
    eq("poll adds new ones", ChatApi.apply(listOf(a), ChatPoll(0, "open", false, listOf(b, c))), listOf(a, b, c))
    eq("poll does not repeat", ChatApi.apply(listOf(a, b), ChatPoll(0, "open", false, listOf(b, c))), listOf(a, b, c))
    eq("reset replaces", ChatApi.apply(listOf(a, b, c), ChatPoll(1, "open", true, listOf(b))), listOf(b))
    eq("kept in order", ChatApi.apply(listOf(c), ChatPoll(0, "open", false, listOf(a))), listOf(a, c))
    eq("last id", ChatApi.lastId(listOf(a, c, b)), 3L)
    eq("last id of nothing", ChatApi.lastId(emptyList()), 0L)
    eq("new from the owner", ChatApi.newFromOwner(listOf(a, b, c, ChatMsg(4, 40, true, "x")), 2), listOf(ChatMsg(4, 40, true, "x")))
    val o = org.json.JSONObject("""{"ok":true,"unread":3,"chats":[{"id":5,"created":1,"last":2,"name":"","device":"AAAA-1111-2222","user":"","info":"v","status":"open","hint":2,"hintName":"Salim","un_o":3,"un_c":0,"lastBody":"hey","lastFrom":"c"},{"id":2,"created":1,"last":1,"name":"Salim","device":"","user":"","info":"","status":"closed","hint":0,"hintName":null,"un_o":0,"un_c":1,"lastBody":null,"lastFrom":null}]}""")
    val l = ChatApi.parseList(o)
    eq("list unread", l.unread, 3)
    eq("list rows", l.rows.map { it.title }, listOf("AAAA-1111-2222", "Salim"))
    eq("hint parsed", listOf(l.rows[0].hint, l.rows[0].hintName, l.rows[1].hintName, l.rows[1].lastBody), listOf<Any>(2L, "Salim", "", ""))
    eq("title falls back to the number", l.rows[0].copy(device = "").title, "#5")
    val il = NoticeApi.parseInstalls(org.json.JSONObject("""{"total":3,"reachable":2,"installs":[{"fp":"abcdef123456","created":1,"last":2,"name":"","device":"","ver":"1.56.0","push":true,"chatName":"Salim"},{"fp":"99887766","name":"","device":"","ver":"","push":false,"chatName":""}]}"""))
    eq("installs parsed", listOf(il.total, il.reachable, il.rows.size), listOf(3, 2, 2))
    eq("install titles", il.rows.map { it.title }, listOf("Salim", "#998877"))
    eq("notices parsed", NoticeApi.parseNotices(org.json.JSONObject("""{"notices":[{"id":1,"created":5,"title":"t","body":"b","target":"all","name":"","device":""}]}""")), listOf(NoticeRow(1, 5, "t", "b", "all", "", "")))
    eq("notice reads parsed", NoticeApi.parseNotices(org.json.JSONObject("""{"notices":[{"id":2,"created":5,"title":"t","body":"b","target":"all","reads":3,"recipients":10}]}""")).map { it.reads to it.recipients }, listOf(3 to 10))
    eq("old server: reads unknown", NoticeApi.parseNotices(org.json.JSONObject("""{"notices":[{"id":2}]}"""))[0].reads, -1)
    val rdx = NoticeApi.parseReads(org.json.JSONObject("""{"reads":[{"fp":"abcdef123","at":9,"name":"","device":"AAAA","chatName":""},{"fp":"999999x","at":8,"name":"","device":"","chatName":"Sara"}]}"""))
    eq("readers parsed", rdx.map { it.title to it.atMs }, listOf("AAAA" to 9L, "Sara" to 8L))
    eq("reader without a name", NoticeRead("abcdef123", 1, "", "", "").title, "#abcdef")
    eq("latin digits in Arabic", String.format(LatinDigits.of(java.util.Locale("ar")), "%d km %.1f", 110, 5.25f), "110 km 5.3")
    eq("latin digits keep the language", LatinDigits.of(java.util.Locale("ar")).language, "ar")
    eq("other languages as they are", LatinDigits.of(java.util.Locale.ENGLISH), java.util.Locale.ENGLISH)
    run {
        val old = LatinDigits.of(java.util.Locale("ar", "OM"), 27)
        eq("android 8: no -u- ending the resources cannot read", old.toLanguageTag().contains("-u-"), false)
        eq("android 8: still Arabic", old.language, "ar")
        eq("android 8: digits 0-9", String.format(old, "%d", 1234), "1234")
        eq("android 9+: the ending", LatinDigits.of(java.util.Locale("ar"), 28).toLanguageTag(), "ar-u-nu-latn")
    }
    eq("morning and evening", listOf(3, 4, 11, 12, 23).map { HomeFigures.morning(it) }, listOf(false, true, true, false, false))
    eq("running month", HomeFigures.running(listOf(1 to 2f, 3 to 1f, 3 to 1f, 9 to 5f), 4), listOf(2f, 2f, 4f, 4f))
    eq("running l/100", HomeFigures.runningL100(listOf(1 to 100f, 2 to 100f), listOf(2 to 20f), 2), listOf(10f))
    eq("change in percent", listOf(HomeFigures.changePct(112f, 100f), HomeFigures.changePct(5f, 0f), HomeFigures.changePct(0f, 3f)), listOf(12, null, null))
    eq("a flat line is not drawn", listOf(HomeFigures.drawable(listOf(1f, 1f)), HomeFigures.drawable(listOf(1f)), HomeFigures.drawable(listOf(1f, 2f))), listOf(false, false, true))
    val st = NoticeApi.stats(listOf(NoticeRow(1, 1, "a", "", "all", "", "", 6, 10), NoticeRow(2, 1, "b", "", "fp", "", "", 1, 1), NoticeRow(3, 1, "c", "", "fp2", "", "", 0, 1)))
    eq("owner stats: sent, read rate of recipients, read by no one", listOf(st.sent, st.ratePct, st.unread), listOf(3, 58, 1))
    eq("owner stats on an old server", NoticeApi.stats(listOf(NoticeRow(1, 1, "a", "", "all", "", ""))).let { listOf(it.sent, it.ratePct, it.unread) }, listOf(1, -1, 0))
    eq("owner stats with nothing sent", NoticeApi.stats(emptyList()).ratePct, -1)
    val mineRows = NoticeApi.parseNotices(org.json.JSONObject("""{"ok":true,"notices":[{"id":9,"created":7,"title":"Hi","body":"x"},{"id":4,"created":3,"title":"Old","body":"y"}]}"""))
    eq("the customer's notices parsed without target", mineRows.map { it.id to it.target }, listOf(9L to "", 4L to ""))
    eq("unseen counts newer than the last seen", NoticeApi.unseen(mineRows, 4), 1)
    eq("nothing unseen after the newest was seen", NoticeApi.unseen(mineRows, 9), 0)
    eq("all unseen at first", NoticeApi.unseen(mineRows, 0), 2)
    eq("messages parsed", ChatApi.parseMessages(org.json.JSONArray("""[{"id":7,"created":9,"sender":"o","body":"x"}]""")), listOf(ChatMsg(7, 9, true, "x")))
}

fun maintPlanTests() {
    val d = 86_400_000L; val now = 1_800_000_000_000L
    val oil = MaintRow("oil", 10_000, 6, lastKm = 40_000.0, lastMs = now - 30 * d)
    eq("plan progress km", MaintPlan.progress(oil, 45_000.0, now), 0.5f)
    eq("plan progress unknown", MaintPlan.progress(MaintRow("oil", 10_000, 6), 45_000.0, now), null)
    eq("plan progress capped", MaintPlan.progress(oil, 60_000.0, now), 1f)
    val over = MaintPlan.state(oil, 51_000.0, now)
    eq("plan overdue", over.state, MaintState.OVERDUE)
    val snoozed = MaintPlan.snooze(oil, now)
    eq("plan snoozed is soon", MaintPlan.state(snoozed, 51_000.0, now + d).state, MaintState.SOON)
    eq("plan snooze ends", MaintPlan.state(snoozed, 51_000.0, now + 8 * d).state, MaintState.OVERDUE)
    fun trip(day: String, km: Float) = PhoneTrip("$day 08:00", "$day 08:30", 30, km, 40, 80, null, null, null, null)
    val trips = listOf(trip("2026-12-01", 100f), trip("2026-12-10", 100f), trip("2026-10-01", 999f))
    eq("plan km/day", MaintPlan.kmPerDay(trips, "2026-12-10"), 20.0)
    eq("plan km/day short span is a week", MaintPlan.kmPerDay(listOf(trip("2026-12-10", 70f)), "2026-12-10"), 10.0)
    eq("plan km/day none", MaintPlan.kmPerDay(emptyList(), "2026-12-10"), null)
    eq("plan eta by km", MaintPlan.etaDays(MaintStanding(MaintState.OK, 1000, 90), 20.0), 50)
    eq("plan eta by days", MaintPlan.etaDays(MaintStanding(MaintState.OK, 1000, 30), 20.0), 30)
    eq("plan eta none", MaintPlan.etaDays(MaintStanding(MaintState.UNKNOWN, null, null), 20.0), null)
    val done = MaintPlan.doneAt(snoozed, 50_500.0, now - 2 * d, now)
    eq("plan done keeps date", done.lastMs, now - 2 * d)
    eq("plan done clears snooze", done.snoozedUntilMs, 0L)
    val g = MaintPlan.groups(MaintSync.defaults().map { if (it.id == "oil") oil else it }, 51_000.0, now, null)
    eq("plan groups order", g.map { it.state }, listOf(MaintState.OVERDUE, MaintState.SOON, MaintState.OK, MaintState.UNKNOWN))
    eq("plan overdue group", g[0].rows.map { it.first.id }, listOf("oil"))
    eq("plan unknown group", g[3].rows.size, 7)
}

fun rangeTests() {
    val h = 3_600_000L
    fun trip(i: Int, km: Float, liters: Float, kmh: Float) = Trip(i.toLong(), i * 10 * h, i * 10 * h + h, distanceKm = km, movingSeconds = (km / kmh * 3600).toInt(), usedLiters = liters)
    eq("range mode city", RangeEstimator.mode(30f), DriveMode.City)
    eq("range mode highway", RangeEstimator.mode(100f), DriveMode.Highway)
    val city = (1..5).map { trip(it, 20f, 3f, 30f) }       // 15 L/100
    val road = (6..8).map { trip(it, 100f, 9f, 100f) }    // 9 L/100
    val w = RangeEstimator.weighted(city + road, 64, RangeEstimator.RECENT_KM)!!
    eq("range weighted km", w.second, 300f)
    eq("range weighted l100", Math.round(w.first * 10) / 10f, 9f)
    val modes = RangeEstimator.byMode(city + road, 64)
    eq("range by mode city", modes[DriveMode.City]?.first?.let { Math.round(it) }, 15)
    eq("range by mode highway", modes[DriveMode.Highway]?.first?.let { Math.round(it) }, 9)
    eq("range blend log only", RangeEstimator.blend(12f, null, null, null), 12f)
    eq("range blend short live ignored", RangeEstimator.blend(12f, null, null, 30f to 1f), 12f)
    val b = RangeEstimator.blend(12f, null, 9f to 300f, null)!!
    eq("range blend leans to context", b in 10f..10.5f, true)
    val e = RangeEstimator.estimate(50f, 60, 5, 10f, emptyList(), null)!!
    eq("range km", e.km, 300)
    eq("range to reserve", e.toReserveKm, 250)
    eq("range confident with log", e.confident, true)
    eq("range not confident", RangeEstimator.estimate(50f, 60, 5, null, listOf(trip(1, 20f, 2f, 40f)), null)!!.confident, false)
    eq("range no fuel", RangeEstimator.estimate(null, 60, 5, 10f, emptyList(), null), null)
    eq("range highway context", RangeEstimator.estimate(50f, 60, 5, null, city + road, trip(9, 40f, 3.6f, 100f))!!.mode, DriveMode.Highway)
    val hold = RangeHold(120_000L)
    val r1 = RangeEstimate(400, 330, 12f, null, true)
    eq("hold first", hold.update(r1, 0)?.km, 400)
    eq("hold keeps", hold.update(r1.copy(km = 390), 30_000)?.km, 400)
    eq("hold moves later", hold.update(r1.copy(km = 390), 130_000)?.km, 390)
    eq("hold jumps on refuel", hold.update(r1.copy(km = 700), 140_000)?.km, 700)
    val sm = FuelSmoother()
    listOf(50f, 51f, 49f, 70f, 50f).forEachIndexed { i, v -> sm.add(i * 1000L, v, 60f) }
    eq("smoother median ignores spike", sm.value, 50f)
    var rf: Refuel? = null
    for (i in 0 until 3) rf = sm.add(10_000L + i * 1000, 95f, 0f) ?: rf
    eq("smoother refuel", rf?.let { it.beforePct to it.afterPct }, 50f to 95f)
    eq("smoother after refuel", sm.value, 95f)
    val cold = FuelSmoother(last = 30f)
    var rf2: Refuel? = null
    for (i in 0 until 3) rf2 = cold.add(i * 1000L, 90f, 0f) ?: rf2
    eq("smoother refuel while off", rf2?.beforePct, 30f)
    val refuels = listOf(Refuel(10 * h, 25f, 100f), Refuel(100 * h, 40f, 100f))
    val entries = listOf(FuelEntry(1, 10 * h + 600_000, 1000.0, 48f, null, true), FuelEntry(2, 101 * h, 1500.0, 39f, null, true))
    eq("tank calibration", TankCalibration.tankLiters(refuels, entries), 65)
    var watch = FuelSensorWatch()
    watch = watch.add(100f, 1000.0).add(100f, 1050.0)
    eq("sensor pinned at 100 is stuck sooner", watch.stuck(1050.0), true)
    eq("sensor not sure yet", FuelSensorWatch().add(60f, 1000.0).add(60f, 1050.0).stuck(1050.0), null)
    eq("sensor stuck", watch.add(100f, 1090.0).stuck(1090.0), true)
    eq("sensor moves", watch.add(96f, 1020.0).stuck(1020.0), false)
    eq("sensor watch round trip", FuelSensorWatch.parse(watch.encode()), watch)
    val fe = listOf(FuelEntry(1, 0L, 1000.0, 50f, null, true), FuelEntry(2, 50 * h, 1300.0, 10f, null, false))
    val vt = listOf(trip(1, 100f, 10f, 60f), trip(6, 100f, 0f, 60f))   // 10 L measured, then 100 km at 10 L/100
    eq("virtual tank", VirtualTank.percent(fe, 60, vt, null, 10f), (60f - 10f + 10f - 10f) / 60f * 100f)
    eq("virtual tank from a hand-set level", VirtualTank.percent(fe, 60, vt, null, 10f, FuelAnchor(55 * h, 30f)), (30f - 10f) / 60f * 100f)
    eq("anchor round trip", FuelAnchor.parse(FuelAnchor(5L, 12.5f).encode()), FuelAnchor(5L, 12.5f))
    eq("virtual tank needs a full fill-up", VirtualTank.percent(fe.drop(1), 60, vt, null, 10f), null)
    eq("tank calibration needs two", TankCalibration.tankLiters(refuels.take(1), entries.take(1)), null)
}

fun navChoiceTests() {
    val N = com.sharkaawy.carlauncher.data.NavChoice
    check("nav auto prefers osmand", N.pick(N.AUTO, N.OSMAND_PLUS_PKG, true) == N.OSMAND_PLUS_PKG)
    check("nav auto falls back to google", N.pick(N.AUTO, null, true) == N.GOOGLE_PKG)
    check("nav google chosen", N.pick(N.GOOGLE, N.OSMAND_FREE_PKG, true) == N.GOOGLE_PKG)
    check("nav google missing -> osmand", N.pick(N.GOOGLE, N.OSMAND_FREE_PKG, false) == N.OSMAND_FREE_PKG)
    check("nav none", N.pick(N.OSMAND, null, false) == null)
    check("osmand full first", N.osmandOf { true } == N.OSMAND_PLUS_PKG)
    check("osmand free found", N.osmandOf { it == N.OSMAND_FREE_PKG } == N.OSMAND_FREE_PKG)
    check("osmand none", N.osmandOf { false } == null)
    check("setup shown when missing", N.needsSetup(N.AUTO, false, false))
    check("setup shown until map done", N.needsSetup(N.OSMAND, true, false))
    check("setup hidden when done", !N.needsSetup(N.AUTO, true, true))
    check("setup hidden for google", !N.needsSetup(N.GOOGLE, false, false))
    var r = N.addRecent(emptyList(), "  مستشفى   المدينة ")
    check("recent trims", r == listOf("مستشفى المدينة")) { r.toString() }
    r = N.addRecent(listOf("a", "B", "c"), "b")
    check("recent dedupes to front", r == listOf("b", "a", "c")) { r.toString() }
    r = (1..12).fold(emptyList<String>()) { acc, i -> N.addRecent(acc, "q$i") }
    check("recent limit", r.size == 8 && r.first() == "q12")
    check("recent blank ignored", N.addRecent(listOf("a"), "  ") == listOf("a"))
    check("recent round trip", N.decodeRecent(N.encodeRecent(listOf("x y", "z"))) == listOf("x y", "z"))
    check("recent decode null", N.decodeRecent(null).isEmpty())
    val u = N.searchUri("محطة وقود", com.sharkaawy.carlauncher.data.GeoPoint(23.5, 58.25))
    check("search uri near", u.startsWith("geo:23.500000,58.250000?q=") && !u.contains("+") && u.contains("%20")) { u }
    check("search uri no fix", N.searchUri("x", null) == "geo:0,0?q=x")
    val fd = """{"packageName":"net.osmand.plus","suggestedVersionCode":4862,"packages":[{"versionName":"4.8.6","versionCode":4861},{"versionName":"4.8.6","versionCode":4862},{"versionName":"4.8.6","versionCode":4863},{"versionName":"4.7.9","versionCode":4792}]}"""
    val apks = N.fdroidApks(fd)
    check("fdroid suggested first, same version next", apks == listOf(4862, 4863, 4861).map { "https://f-droid.org/repo/net.osmand.plus_$it.apk" }) { apks.toString() }
    check("fdroid none", N.fdroidApks("{}").isEmpty())
    check("fdroid only suggested", N.fdroidApks("""{"suggestedVersionCode":5}""") == listOf("https://f-droid.org/repo/net.osmand.plus_5.apk"))
    fun cd(name: String): ByteArray {
        val n = name.toByteArray()
        val h = ByteArray(46); h[0] = 0x50; h[1] = 0x4B; h[2] = 1; h[3] = 2; h[28] = (n.size and 0xFF).toByte(); h[29] = (n.size shr 8).toByte()
        return h + n
    }
    val tail = byteArrayOf(1, 2, 3) + cd("lib/armeabi-v7a/libosmand.so") + cd("classes.dex") + cd("lib/armeabi-v7a/libgnustl.so") + byteArrayOf(9)
    val abis = N.abisInZipTail(tail)
    check("zip tail abis", abis == setOf("armeabi-v7a")) { abis.toString() }
    check("zip tail no lib", N.abisInZipTail(cd("classes.dex")) == emptySet<String>())
    check("zip tail garbage", N.abisInZipTail(ByteArray(100)) == null)
    check("abi fits", N.abiFits(setOf("armeabi-v7a"), listOf("arm64-v8a", "armeabi-v7a", "armeabi")))
    check("abi does not fit", !N.abiFits(setOf("x86_64"), listOf("arm64-v8a", "armeabi-v7a")))
    check("abi no native code fits", N.abiFits(emptySet(), listOf("x86")))
}

fun tripSplitTests() {
    fun recorder(sp: MutableStateFlow<Float?>, obd: MutableStateFlow<ObdData>, clock: () -> Long, boot: Long = 0L, live: LongArray = longArrayOf(0L), dir: java.io.File = tmpDir()) =
        TripRecorder(TripStore(Context(dir)), sp, obd, clock = clock, bootTimeMs = { boot }, loadLiveId = { live[0] }, saveLiveId = { live[0] = it })
    run {
        var now = 1_000_000_000L
        val sp = MutableStateFlow<Float?>(50f); val obd = MutableStateFlow(ObdData(rpm = 1500f))
        val r = recorder(sp, obd, { now })
        repeat(60) { now += 1000; r.tick() }
        sp.value = 0f; obd.value = ObdData(rpm = 800f)
        repeat(10 * 60) { now += 1000; r.tick() }
        check("engine running: a 10 min stop keeps the trip", r.live.value != null)
        repeat(5 * 60) { now += 1000; r.tick() }
        check("engine running: ends after 15 min", r.live.value == null)
    }
    run {
        var now = 1_000_000_000L
        val sp = MutableStateFlow<Float?>(50f); val obd = MutableStateFlow(ObdData(rpm = 1500f))
        val r = recorder(sp, obd, { now })
        repeat(60) { now += 1000; r.tick() }
        sp.value = 0f; obd.value = ObdData(rpm = 0f)
        repeat(119) { now += 1000; r.tick() }
        check("engine off: not before 2 min", r.live.value != null)
        now += 1000; r.tick()
        check("engine off: ends at 2 min", r.live.value == null)
    }
    run {
        var now = 1_000_000_000L
        val sp = MutableStateFlow<Float?>(50f); val obd = MutableStateFlow(ObdData(rpm = 1500f, speed = 50f))
        val r = recorder(sp, obd, { now })
        repeat(60) { now += 1000; r.tick() }
        sp.value = null; obd.value = ObdData()
        repeat(119) { now += 1000; r.tick() }
        check("adapter went quiet after talking: not before 2 min", r.live.value != null)
        repeat(2) { now += 1000; r.tick() }
        check("adapter went quiet: engine off, trip ends", r.live.value == null)
    }
    run {
        var now = 1_000_000_000L
        val sp = MutableStateFlow<Float?>(50f); val obd = MutableStateFlow(ObdData())
        val r = recorder(sp, obd, { now })
        repeat(60) { now += 1000; r.tick() }
        sp.value = null
        repeat(10 * 60) { now += 1000; r.tick() }
        check("no speed at all (GPS only, tunnel): not a stop", r.live.value != null)
        sp.value = 50f
        repeat(60) { now += 1000; r.tick() }
        eq("still one trip", r.trips.value.size + (if (r.live.value != null) 1 else 0) - r.trips.value.count { it.id == r.live.value?.id }, 1)
    }
    run {
        var now = 1_000_000_000L
        val dir = tmpDir(); val live = longArrayOf(0L)
        val sp = MutableStateFlow<Float?>(50f); val obd = MutableStateFlow(ObdData(rpm = 1500f))
        val r1 = recorder(sp, obd, { now }, live = live, dir = dir)
        repeat(120) { now += 1000; r1.tick() }
        val id = r1.live.value!!.id
        check("live id remembered", live[0] == id)
        // the app is killed and starts again 2 minutes later, no reboot
        now += 120_000L
        val r2 = recorder(sp, obd, { now }, boot = 1L, live = live, dir = dir)
        r2.resumeCutTrip()
        check("restart: the trip goes on", r2.live.value?.id == id)
        repeat(60) { now += 1000; r2.tick() }
        eq("restart: one trip only", r2.trips.value.size, 1)
        near("restart: distance adds up", r2.live.value!!.distanceKm.toDouble(), 180 * 50 / 3600.0, 0.3)
        // a reboot (ignition) after the trip's end: a new trip
        val bootAfter = now + 1
        now += 120_000L
        val r3 = recorder(sp, obd, { now }, boot = bootAfter, live = live, dir = dir)
        r3.resumeCutTrip()
        check("reboot: not resumed", r3.live.value == null && live[0] == 0L)
    }
    run {
        var now = 1_000_000_000L
        val live = longArrayOf(0L); val dir = tmpDir()
        val sp = MutableStateFlow<Float?>(50f); val obd = MutableStateFlow(ObdData(rpm = 1500f))
        val r1 = recorder(sp, obd, { now }, live = live, dir = dir)
        repeat(120) { now += 1000; r1.tick() }
        now += 30 * 60_000L
        val r2 = recorder(sp, obd, { now }, boot = 0L, live = live, dir = dir)
        r2.resumeCutTrip()
        check("too long ago: not resumed", r2.live.value == null)
    }
    // joining split trips
    val a = Trip(1, 1_000_000L, 1_600_000L, distanceKm = 5f, maxSpeed = 80f, movingSeconds = 500, maxCoolant = 90f, fuelStart = 60f, fuelEnd = 58f, usedLiters = 0.5f)
    val b = Trip(2, 1_840_000L, 2_400_000L, distanceKm = 3f, maxSpeed = 95f, movingSeconds = 400, maxCoolant = 97f, fuelStart = 58f, fuelEnd = 56f, usedLiters = 0.3f)
    val j = TripRecorder.joinTrips(a, b)
    check("join keeps first id and start", j.id == 1L && j.startMs == a.startMs && j.endMs == b.endMs)
    near("join km", j.distanceKm.toDouble(), 8.0, 1e-4)
    check("join max/fuel", j.maxSpeed == 95f && j.maxCoolant == 97f && j.fuelStart == 60f && j.fuelEnd == 56f && j.movingSeconds == 900)
    near("join liters", j.usedLiters.toDouble(), 0.8, 1e-4)
    run {
        val st = TripStore(Context(tmpDir()))
        val c = Trip(3, 9_000_000L, 9_500_000L, distanceKm = 2f)
        st.save(listOf(c, b, a))
        val r = TripRecorder(st, MutableStateFlow<Float?>(null), MutableStateFlow(ObdData()))
        eq("merge short gaps", r.mergeShortGaps(), 1)
        eq("merged list", r.trips.value.size, 2)
        check("merged trip", r.trips.value.any { it.id == 1L && it.endMs == b.endMs } && r.trips.value.any { it.id == 3L })
        check("merge previous", r.mergeWithPrevious(3L) && r.trips.value.size == 1)
        check("merge previous: none before", !r.mergeWithPrevious(1L))
    }
}

fun tripAbsorbTests() {
    fun t(start: String, end: String, km: Float) = com.sharkaawy.carlauncher.shared.PhoneTrip(start, end, 5, km, 40, 80, null, null, null, null)
    val kept = listOf(t("2026-12-20 21:42", "2026-12-20 21:46", 1.9f), t("2026-12-20 21:30", "2026-12-20 21:38", 6.6f), t("2026-12-20 17:45", "2026-12-20 17:48", 2f))
    val fresh = listOf(t("2026-12-20 21:30", "2026-12-20 21:46", 8.5f), t("2026-12-20 17:45", "2026-12-20 17:48", 2f))
    val gone = com.sharkaawy.carlauncher.shared.TripsCsv.absorbed(kept, fresh)
    check("absorbed piece found", gone == listOf("2026-12-20 21:42")) { gone.toString() }
    val m = com.sharkaawy.carlauncher.shared.TripsCsv.merge(kept, fresh)
    check("merge drops absorbed piece", m.size == 2 && m[0].km == 8.5f) { m.toString() }
    check("old trip outside unit's range stays", com.sharkaawy.carlauncher.shared.TripsCsv.absorbed(listOf(t("2026-01-01 10:00", "2026-01-01 10:10", 3f)), fresh).isEmpty())
}

fun tripsViewTests() {
    val D = com.sharkaawy.carlauncher.shared.Days
    val V = com.sharkaawy.carlauncher.shared.TripsView
    check("day 0 is 1970-01-01", D.of("1970-01-01") == 0L)
    check("known day number", D.of("2026-12-19") == 20806L) { D.of("2026-12-19").toString() }
    check("round trip many days", (-800_000L..80_000L step 37).all { D.of(D.text(it)) == it })
    check("bad dates rejected", D.of("2026-02-29") == null && D.of("2024-02-29") != null && D.of("x") == null && D.of("2026-13-01") == null)
    check("weekday: 2026-12-19 is Saturday", D.weekday(D.of("2026-12-19")!!) == 6)
    check("plusMonths clamps", D.text(D.plusMonths(D.of("2026-03-31")!!, -1)) == "2026-02-28" && D.text(D.plusMonths(D.of("2026-01-15")!!, -1)) == "2025-12-15")
    val today = D.of("2026-12-19")!!
    val m = V.range(V.MONTH, today, 0)!!
    check("month range", D.text(m.from) == "2026-12-01" && D.text(m.to) == "2026-12-31")
    val m1 = V.range(V.MONTH, today, 1)!!
    check("previous month range", D.text(m1.from) == "2026-11-01" && D.text(m1.to) == "2026-11-30")
    val c = V.compareRange(V.MONTH, today, 0)!!
    check("running month compares same days", D.text(c.from) == "2026-11-01" && D.text(c.to) == "2026-11-19") { D.text(c.to) }
    val c1 = V.compareRange(V.MONTH, today, 1)!!
    check("past month compares the whole one before", D.text(c1.from) == "2026-10-01" && D.text(c1.to) == "2026-10-31")
    val w = V.range(V.WEEK, today, 1)!!
    check("week back one", D.text(w.from) == "2026-12-06" && D.text(w.to) == "2026-12-12")
    check("all has no range", V.range(V.ALL, today, 0) == null)
    val y = V.range(V.YEAR, today, 0)!!
    check("year range", D.text(y.from) == "2026-01-01" && D.text(y.to) == "2026-12-31")
    fun t(start: String, km: Float, liters: Float? = null, eco: Int? = null) =
        com.sharkaawy.carlauncher.shared.PhoneTrip(start, start, 10, km, 40, 80, null, null, null, liters, eco)
    val trips = listOf(t("2026-12-19 08:00", 10f, 1.5f, 70), t("2026-12-18 08:10", 10f, 1.5f, 90), t("2026-12-17 08:20", 10f, 1.4f, 60),
        t("2026-12-16 12:00", 20f, 1.8f), t("2026-12-15 13:00", 20f, 1.8f), t("2026-12-14 14:00", 20f, 1.8f), t("2026-12-13 11:00", 1f, 0.2f), t("2026-12-12 11:00", 2f, 0.3f))
    val b = V.bars(trips, V.MONTH, m, today)
    check("month bars", b.km.size == 31 && b.km[18] == 10f && b.today == 18 && b.labels[0] == "1") { b.toString() }
    val yb = V.bars(trips, V.ALL, null, today)
    check("all bars: last 12 months, today last", yb.km.size == 12 && yb.today == 11 && yb.km[11] == 93f) { yb.toString() }
    val ins = V.insights(trips, listOf(t("2026-11-10 12:00", 50f, 4f)))
    check("fuel change found", ins.any { it is com.sharkaawy.carlauncher.shared.TripInsight.FuelChange && it.pct > 0 }) { ins.toString() }
    check("rush hour found", ins.any { it is com.sharkaawy.carlauncher.shared.TripInsight.RushHour }) { ins.toString() }
    check("short trips found", ins.any { it is com.sharkaawy.carlauncher.shared.TripInsight.ShortTrips && it.sharePct == 25 }) { ins.toString() }
    check("best trip found", ins.any { it is com.sharkaawy.carlauncher.shared.TripInsight.BestTrip && it.trip.ecoScore == 90 }) { ins.toString() }
    check("at most four", ins.size <= 4)
    check("few trips: no findings", V.insights(trips.take(2), emptyList()).isEmpty())
    check("kmPerDay without java.time", com.sharkaawy.carlauncher.shared.MaintPlan.kmPerDay(trips, "2026-12-19") == 93.0 / 8) {
        com.sharkaawy.carlauncher.shared.MaintPlan.kmPerDay(trips, "2026-12-19").toString()
    }
}

fun travelTests() {
    fun hm(m: Int?) = m?.let { "%02d:%02d".format(it / 60, it % 60) } ?: "-"
    val P = com.sharkaawy.carlauncher.data.PrayerTimes
    val muscat = P.day(23.588, 58.383, 4.0, 2026, 12, 19, com.sharkaawy.carlauncher.data.PrayerMethod.OMAN)
    val mecca = P.day(21.4225, 39.8262, 3.0, 2026, 12, 19, com.sharkaawy.carlauncher.data.PrayerMethod.UMM_AL_QURA)
    println("muscat " + muscat.map(::hm) + "  mecca " + mecca.map(::hm))
    fun near(a: Int?, h: Int, m: Int, tol: Int = 8) = a != null && kotlin.math.abs(a - (h * 60 + m)) <= tol
    check("muscat fajr", near(muscat[0], 5, 23)); check("muscat sunrise", near(muscat[1], 6, 42)); check("muscat dhuhr", near(muscat[2], 12, 6))
    check("muscat asr", near(muscat[3], 15, 11)); check("muscat maghrib", near(muscat[4], 17, 31)); check("muscat isha", near(muscat[5], 18, 46))
    check("mecca isha 90 after maghrib", mecca[5]!! - mecca[4]!! == 90)
    check("mecca dhuhr", near(mecca[2], 12, 16)); check("mecca fajr", near(mecca[0], 5, 32))
    check("next prayer after 15:20 is maghrib", P.next(muscat, 15 * 60 + 20)?.first == P.MAGHRIB)
    check("none after isha", P.next(muscat, 23 * 60) == null)
    check("method from place", com.sharkaawy.carlauncher.data.PrayerMethod.forPlace(23.6, 58.4, "US") == com.sharkaawy.carlauncher.data.PrayerMethod.OMAN && com.sharkaawy.carlauncher.data.PrayerMethod.forPlace(21.4, 39.8, null) == com.sharkaawy.carlauncher.data.PrayerMethod.UMM_AL_QURA && com.sharkaawy.carlauncher.data.PrayerMethod.forPlace(25.2, 55.3, null) == com.sharkaawy.carlauncher.data.PrayerMethod.DUBAI && com.sharkaawy.carlauncher.data.PrayerMethod.forPlace(25.3, 51.5, null) == com.sharkaawy.carlauncher.data.PrayerMethod.QATAR)
    check("method from country", com.sharkaawy.carlauncher.data.PrayerMethod.forPlace(null, null, "eg") == com.sharkaawy.carlauncher.data.PrayerMethod.EGYPT && com.sharkaawy.carlauncher.data.PrayerMethod.forPlace(null, null, "FR") == com.sharkaawy.carlauncher.data.PrayerMethod.MWL && com.sharkaawy.carlauncher.data.PrayerMethod.forPlace(51.5, -0.1, "GB") == com.sharkaawy.carlauncher.data.PrayerMethod.MWL)

    val r = com.sharkaawy.carlauncher.data.RestTimer()
    var now = 0L
    fun drive(min: Int, kmh: Float?) { repeat(min * 6) { r.feed(now, kmh); now += 10_000L } }
    drive(60, 90f); drive(3, 0f); drive(60, 90f)
    check("red-light stops are not a rest", r.minutes(now) in 122..124 && r.due(now, 120)) { r.minutes(now).toString() }
    check("off when 0", !r.due(now, 0))
    r.snooze(now); check("snoozed", !r.due(now, 120)); drive(21, 90f); check("back after snooze", r.due(now, 120))
    drive(11, 0f); check("a real stop resets", r.minutes(now) == 0 && !r.due(now, 120))
    drive(30, null); check("no speed is not driving", r.minutes(now) == 0)

    val h = com.sharkaawy.carlauncher.data.HeatTrend()
    now = 0L
    for (i in 0..90) { h.feed(now, 88f + i * 0.1f); now += 10_000L }   // 15 min, +9°
    now -= 10_000L
    val hr = h.rising(now, 98)
    check("slow rise found", hr != null && hr.first >= 96f && hr.second >= 6f) { hr.toString() }
    check("above the limit is the real alert's job", h.rising(now, 96) == null)
    h.snooze(now); check("heat snoozed", h.rising(now, 98) == null)
    val flat = com.sharkaawy.carlauncher.data.HeatTrend(); now = 0L
    for (i in 0..90) { flat.feed(now, 92f); now += 10_000L }
    check("steady temperature is fine", flat.rising(now - 10_000L, 98) == null)
}

fun journeyTests() {
    fun t(start: String, end: String, km: Float, min: Int, liters: Float? = null, cool: Int? = null) =
        com.sharkaawy.carlauncher.shared.PhoneTrip(start, end, min, km, 80, 120, cool, null, null, liters, 80)
    val J = com.sharkaawy.carlauncher.shared.Journeys
    val trips = listOf(
        t("2026-12-24 18:00", "2026-12-24 18:20", 12f, 20),
        t("2026-12-25 07:00", "2026-12-25 10:40", 330f, 220, 30f, 95),
        t("2026-12-25 11:05", "2026-12-25 14:55", 350f, 230, 32f, 104),
        t("2026-12-25 15:15", "2026-12-25 18:40", 330f, 205, 31f, 99),
    )
    val j = J.latest(trips)
    check("journey found", j != null && j.trips.size == 3 && j.km == 1010f) { j.toString() }
    check("journey rests", j!!.rests == listOf("10:40" to 25, "14:55" to 20)) { j.rests.toString() }
    check("journey times", j.totalMin == 700 && j.driveMin == 655 && j.liters == 93f && j.maxCoolant == 104 && j.eco == 80)
    check("short day is no journey", J.latest(trips.take(1)) == null)
    check("across midnight", J.minutes("2026-12-26 00:10")!! - J.minutes("2026-12-25 23:50")!! == 20L)
}

fun gccTests() {
    val G = com.sharkaawy.carlauncher.shared.Gcc
    val places = listOf(
        "Muscat" to Triple(23.59, 58.41, GccCountry.OM), "Sohar" to Triple(24.35, 56.73, GccCountry.OM), "Salalah" to Triple(17.02, 54.09, GccCountry.OM),
        "Buraimi" to Triple(24.27, 55.85, GccCountry.OM), "Khasab" to Triple(26.18, 56.25, GccCountry.OM), "Nizwa" to Triple(22.93, 57.53, GccCountry.OM),
        "Dubai" to Triple(25.20, 55.27, GccCountry.AE), "Abu Dhabi" to Triple(24.47, 54.37, GccCountry.AE), "Al Ain" to Triple(24.21, 55.74, GccCountry.AE),
        "Sharjah" to Triple(25.35, 55.40, GccCountry.AE), "Fujairah" to Triple(25.12, 56.33, GccCountry.AE), "Ruwais" to Triple(24.11, 52.73, GccCountry.AE),
        "Riyadh" to Triple(24.71, 46.68, GccCountry.SA), "Jeddah" to Triple(21.49, 39.19, GccCountry.SA), "Dammam" to Triple(26.43, 50.10, GccCountry.SA),
        "Al-Ahsa" to Triple(25.38, 49.59, GccCountry.SA), "Batha" to Triple(24.05, 51.45, GccCountry.SA), "Doha" to Triple(25.29, 51.53, GccCountry.QA),
        "Manama" to Triple(26.22, 50.58, GccCountry.BH), "Kuwait City" to Triple(29.37, 47.98, GccCountry.KW),
    )
    places.forEach { (n, p) -> check("gcc $n", G.countryAt(p.first, p.second) == p.third) { G.countryAt(p.first, p.second).toString() } }
    check("gcc outside", G.countryAt(30.04, 31.24) == null && G.countryAt(31.95, 35.93) == null)
    val w = com.sharkaawy.carlauncher.shared.BorderWatch(GccCountry.OM)
    var out: Pair<com.sharkaawy.carlauncher.shared.GccCountry, com.sharkaawy.carlauncher.shared.GccCountry>? = null
    for (i in 0 until 3) out = w.feed(GccCountry.AE, i * 10_000L) ?: out
    check("border waits", out == null && w.settled == GccCountry.OM)
    w.feed(GccCountry.OM, 30_000L)
    for (i in 0 until 3) out = w.feed(GccCountry.AE, 40_000L + i * 10_000L) ?: out
    check("border flicker resets", out == null)
    out = w.feed(GccCountry.AE, 70_000L)
    check("border crossed", out == (GccCountry.OM to GccCountry.AE) && w.settled == GccCountry.AE) { out.toString() }
    check("border once", w.feed(GccCountry.AE, 80_000L) == null && w.feed(null, 90_000L) == null)
    val fresh = com.sharkaawy.carlauncher.shared.BorderWatch(null)
    var o2: Any? = null
    for (i in 0 until 5) o2 = fresh.feed(GccCountry.SA, i * 10_000L) ?: o2
    check("border first fix is not a crossing", o2 == null && fresh.settled == GccCountry.SA)
}

fun roadTripTests() {
    fun t(start: String, end: String, km: Float, min: Int, liters: Float?, a: String?, b: String?, cool: Int? = null) =
        com.sharkaawy.carlauncher.shared.PhoneTrip(start, end, min, km, 80, 120, cool, null, null, liters, null, null, null, a, b)
    val R = com.sharkaawy.carlauncher.shared.RoadTrips
    val all = listOf(
        t("2026-12-16 20:00", "2026-12-16 20:20", 15f, 20, 1.5f, "OM", "OM"),
        t("2026-12-17 06:00", "2026-12-17 08:30", 230f, 150, 23f, "OM", "OM", 95),
        t("2026-12-17 08:50", "2026-12-17 11:20", 232f, 150, 24f, "OM", "AE", 97),
        t("2026-12-18 07:00", "2026-12-18 09:00", 200f, 120, 21f, "AE", "AE"),
        t("2026-12-18 09:05", "2026-12-18 12:00", 300f, 175, 32f, "AE", "SA"),
        t("2026-12-18 13:00", "2026-12-18 17:00", 444f, 240, 47f, "SA", "SA", 101),
    )
    val rt = com.sharkaawy.carlauncher.shared.RoadTrip(
        7L, "Riyadh", "2026-12-17 05:00", null,
        listOf(
            TripExpense(1, "2026-12-17", TripExpense.FUEL, 14.0, "omr", 60.0), TripExpense(2, "2026-12-18", TripExpense.FUEL, 141.0, "aed", 48.0),
            TripExpense(3, "2026-12-18", TripExpense.HOTEL, 380.0, "sar"), TripExpense(4, "2026-12-18", TripExpense.FOOD, 20.0, "qar"),
        ),
        mapOf("aed" to 9.54, "sar" to 9.75),
    )
    check("road trips in range", R.tripsOf(rt, all).size == 5)
    val days = R.days(rt, all, "2026-12-19")
    check("road days", days.size == 3 && days.map { it.index } == listOf(1, 2, 3)) { days.map { it.day }.toString() }
    check("road day 1", days[0].km == 462f && days[0].rests == 1 && days[0].longestStretch == 150 && days[0].countries == listOf("OM", "AE")) { days[0].toString() }
    check("road crossings", days[0].crossings == listOf("OM" to "AE") && days[1].crossings == listOf("AE" to "SA")) { days.map { it.crossings }.toString() }
    check("road day 2 stretch", days[1].rests == 1 && days[1].longestStretch == 295 && days[1].maxCoolant == 101) { days[1].toString() }
    check("road empty day", days[2].trips.isEmpty() && days[2].km == 0f)
    val s = R.summary(rt, all, "2026-12-19", "omr")
    check("road summary km", s.km == 1406f && s.days == 3 && s.crossings == 2 && s.countries == listOf("OM", "AE", "SA")) { s.toString() }
    check("road summary cost", Math.abs(s.total - (14.0 + 141 / 9.54 + 380 / 9.75)) < 1e-6 && s.unrated == setOf("qar")) { s.toString() }
    check("road by country", Math.abs((s.costByCountry["SA"] ?: 0.0) - 380 / 9.75) < 1e-6 && s.kmByCountry["OM"] == 462f && s.kmByCountry["AE"] == 500f) { s.toString() }
    check("road cheapest fuel", s.cheapestFuel?.first?.id == 1L) { s.cheapestFuel.toString() }
    check("road longest day", s.longestDay?.index == 2)
    check("road currencies", R.currenciesNeeded(rt, days, "omr") == listOf("aed", "sar", "qar")) { R.currenciesNeeded(rt, days, "omr").toString() }
    val back = R.fromJson(R.toJson(listOf(rt, rt.copy(id = 8, end = "2026-12-20 18:00"))))
    check("road json", back.size == 2 && back[0] == rt && back[1].end == "2026-12-20 18:00") { back.toString() }
    check("road json junk", R.fromJson("nope").isEmpty() && R.fromJson(null).isEmpty())
    check("road ended range", R.tripsOf(rt.copy(end = "2026-12-17 23:59"), all).size == 2)
    val csv = com.sharkaawy.carlauncher.shared.TripsCsv.toCsv(all.take(3))
    val again = com.sharkaawy.carlauncher.shared.TripsCsv.parse(csv)
    check("csv keeps countries", again.first { it.start == "2026-12-17 08:50" }.let { it.startCc == "OM" && it.endCc == "AE" })
}


fun carLookOverWifiTests() {
    val out = java.nio.file.Files.createTempDirectory("look").toFile()
    val tokens = object : HttpReceiver.Tokens { override fun issue(device: String) = "t1"; override fun nameOf(token: String) = if (token == "t1") "Phone" else null }
    var picture: ByteArray? = null
    var settings = org.json.JSONObject().put("look", 0).put("accent", 0).put("carName", "").put("carPlate", "").put("odoStart", 0.0).put("odoNow", 0.0).put("tank", 60).put("price", 0.0)
    val provider = object : HttpReceiver.Provider {
        override fun items() = emptyList<UnitItem>()
        override fun fileFor(id: String): java.io.File? = null
        override fun carSettings(body: String?): String? {
            if (body != null) { val o = org.json.JSONObject(body); o.keys().forEach { settings.put(it, o.get(it)) } }
            return settings.put("carImage", picture != null).toString()
        }
        override fun carImage() = picture
        override fun screenshot(): ByteArray? = if (picture != null) byteArrayOf(1, 2, 3) else null
        override fun setCarImage(png: ByteArray?): String? = when {
            png == null -> { picture = null; null }
            !PngCheck.hasTransparency(png) -> "not transparent"
            else -> { picture = png; null }
        }
    }
    val server = HttpReceiver("2222", { k -> java.io.File(out, k.name) }, object : HttpReceiver.Listener {
        override fun onProgress(name: String, done: Long, total: Long) {}
        override fun onSaved(file: java.io.File, kind: ReceiveKind, device: String) {}
        override fun onFailed(name: String, reason: String, device: String) {}
    }, tokens, provider)
    val port = server.start(19971)
    val h = "127.0.0.1"
    val s1 = UnitClient.carSettings(h, port, "t1", org.json.JSONObject().put("look", 3).put("accent", 1).put("carName", "Santa Fe 2019").put("carPlate", "1234 AB").toString())
    eq("look sent from the phone", s1.look, 3)
    eq("accent sent from the phone", s1.accent, 1)
    eq("car name sent", s1.carName, "Santa Fe 2019")
    eq("plate sent", s1.carPlate, "1234 AB")
    eq("no picture yet", s1.carImage, false)
    eq("no picture to fetch", UnitClient.carImage(h, port, "t1"), null)
    fun png(colorType: Int) = ByteArray(40).also { b ->
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A).copyInto(b); b[25] = colorType.toByte()
    }
    val pic = png(6)
    UnitClient.setCarImage(h, port, "t1", pic)
    check("picture arrives as sent", UnitClient.carImage(h, port, "t1")?.contentEquals(pic) == true)
    eq("settings say it has a picture", UnitClient.carSettings(h, port, "t1", null).carImage, true)
    eq("an opaque picture is refused", (runCatching { UnitClient.setCarImage(h, port, "t1", png(2)) }.exceptionOrNull() as? UnitException)?.status, 400)
    UnitClient.setCarImage(h, port, "t1", null)
    eq("back to the app's picture", UnitClient.carImage(h, port, "t1"), null)
    eq("the picture needs the token", (runCatching { UnitClient.setCarImage(h, port, "bad", pic) }.exceptionOrNull() as? UnitException)?.status, 403)
    eq("an older unit: no look in its answer", CarSettings(0.0, 0.0, 0, 0.0).look, null)
    settings.put("tiles", org.json.JSONArray(listOf("range", "coolant"))).put("tileOptions", org.json.JSONArray().put(org.json.JSONObject().put("id", "oil").put("name", "Oil")))
    val s2 = UnitClient.carSettings(h, port, "t1", org.json.JSONObject().put("gauge", 4).put("font", 110).put("ui", 0).put("railSide", 2).put("carPct", 130).put("lang", "ar").toString())
    eq("gauge style sent", s2.gauge, 4)
    eq("text size sent", s2.font, 110)
    eq("screen size auto", s2.ui, 0)
    eq("side bar sent", s2.railSide, 2)
    eq("car picture size sent", s2.carPct, 130)
    eq("language sent", s2.lang, "ar")
    eq("tiles read", s2.tiles, listOf("range", "coolant"))
    eq("tile choices read with names", s2.tileOptions, listOf("oil" to "Oil"))
    eq("no screenshot while another app is in front", (runCatching { UnitClient.screenshot(h, port, "t1") }.exceptionOrNull() as? UnitException)?.status, 409)
    UnitClient.setCarImage(h, port, "t1", pic)
    check("a screenshot comes as sent", UnitClient.screenshot(h, port, "t1").contentEquals(byteArrayOf(1, 2, 3)))
    eq("a screenshot needs the token", (runCatching { UnitClient.screenshot(h, port, "bad") }.exceptionOrNull() as? UnitException)?.status, 403)
    server.stop()
}


fun lookPickTests() {
    fun px(r: Int, g: Int, b: Int, a: Int = 255) = (a shl 24) or (r shl 16) or (g shl 8) or b
    val red = IntArray(100) { if (it < 60) px(200, 30, 45) else px(0, 0, 0, 0) }
    eq("a red car suggests pink (nearest to red)", LookPick.mainHue(red)?.let { LookPick.nearestAccent(it) }, 3)
    val blue = IntArray(100) { px(40, 170, 210) }
    eq("a light blue car suggests cyan", LookPick.mainHue(blue)?.let { LookPick.nearestAccent(it) }, 1)
    val white = IntArray(100) { px(240, 240, 240) }
    eq("a white car has no colour to follow", LookPick.mainHue(white), null)
    eq("orange hue gives orange", LookPick.nearestAccent(25f), 0)
    eq("around the wheel: 355 is near pink", LookPick.nearestAccent(355f), 3)
}


fun gearTests() {
    // a 6-speed: rpm per km/h in each gear
    val real = listOf(118f, 72f, 47f, 35f, 26f, 20f)
    val g = GearEstimator()
    eq("no gear before learning", g.gear(2000f, 50f), null)
    val rnd = java.util.Random(3)
    for (k in 0 until 6000) {
        val gear = rnd.nextInt(6); val kmh = 15f + rnd.nextInt(100)
        val rpm = real[gear] * kmh * (1f + (rnd.nextFloat() - 0.5f) * 0.03f)
        if (rpm in 800f..5500f) g.add(rpm, kmh)
        if (k % 7 == 0) g.add(900f + rnd.nextInt(3000), 15f + rnd.nextInt(90))   // shifting and slipping noise
    }
    val rs = g.ratios()
    eq("six gears learnt", rs.size, 6)
    eq("first gear ratio near 118", rs.isNotEmpty() && kotlin.math.abs(rs[0] - 118f) < 6f, true)
    eq("third gear named", g.gear(47f * 60f, 60f), 3)
    eq("sixth gear named", g.gear(20f * 110f, 110f), 6)
    eq("between gears: not sure", g.gear(41f * 60f, 60f), null)
    eq("standing: no gear", g.gear(800f, 0f), null)
    val h = GearEstimator(); h.load(g.save())
    eq("kept and read back", h.gear(26f * 90f, 90f), 5)
}


fun gearFirstMissedTests() {
    // the car in the field: first gear never learnt (converter slip), the other five were
    val real = listOf(123f, 75f, 48.7f, 35.5f, 25.5f, 19.5f)
    val g = GearEstimator()
    val rnd = java.util.Random(5)
    for (k in 0 until 6000) {
        val gear = 1 + rnd.nextInt(5); val kmh = 20f + rnd.nextInt(100)
        val rpm = real[gear] * kmh * (1f + (rnd.nextFloat() - 0.5f) * 0.03f)
        if (rpm in 800f..5500f) g.add(rpm, kmh)
    }
    eq("five learnt", g.ratios().size, 5)
    eq("second gear is called 2 (not 1)", g.gear(75f * 40f, 40f), 2)
    eq("third gear is called 3", g.gear(48.7f * 50f, 50f), 3)
    eq("sixth gear is called 6", g.gear(19.5f * 110f, 110f), 6)
    eq("first gear placed and named", g.gear(123f * 15f, 15f), 1)
    eq("first gear with converter slip", g.gear(123f * 1.12f * 12f, 12f), 1)
    eq("first gear pulling away (big slip)", g.gear(123f * 1.35f * 8f, 8f), 1)
    eq("between 1st and 2nd: not sure", g.gear(97f * 30f, 30f), null)
    // a smear from converter slip in town must not become a seventh gear
    for (k in 0 until 400) g.add(98f * 25f, 25f)
    eq("never more gears than the gearbox has", g.ratios().size <= 6, true)
    eq("second gear still 2 with the smear", g.gear(75f * 40f, 40f), 2)
}


fun lateTickTests() {
    eq("on time: one second", TripRecorder.tickSeconds(10_000, 11_000), 1f)
    eq("clock not moving: one second", TripRecorder.tickSeconds(10_000, 10_000), 1f)
    eq("late tick counts its length", TripRecorder.tickSeconds(10_000, 12_500), 2.5f)
    eq("very late tick capped", TripRecorder.tickSeconds(10_000, 40_000), 10f)
    eq("waking from sleep: one second", TripRecorder.tickSeconds(10_000, 10_000 + 3600_000), 1f)
    // a busy unit ticking every 2 s at 60 km/h for 10 minutes: 10 km, not 5
    var now = 1_000_000L
    val sp = MutableStateFlow<Float?>(60f)
    val r = TripRecorder(TripStore(Context(tmpDir())), sp, MutableStateFlow(ObdData()), clock = { now })
    repeat(300) { r.tick(); now += 2000 }
    val t = r.live.value!!
    eq("distance with late ticks", kotlin.math.abs(t.distanceKm - 10f) < 0.1f, true)
    eq("moving time with late ticks", t.movingSeconds in 595..600, true)
    eq("average stays right", kotlin.math.abs(t.avgSpeed - 60f) < 1f, true)
    // the route corrects a trip counted short
    val pts = (0..80).map { TrackPoint(23.5 + it * 0.0005, 58.4, 50f) }   // 80 steps of ~55 m = ~4.4 km
    val short = Trip(id = 1, startMs = 0, endMs = 600_000, distanceKm = 2.2f, movingSeconds = 160)
    val fixed = TripRecorder.checkedByRoute(short, pts)
    eq("route length used", kotlin.math.abs(fixed.distanceKm - 4.45f) < 0.1f, true)
    eq("moving time scaled with it", fixed.movingSeconds in 315..330, true)
    eq("route not longer: kept", TripRecorder.checkedByRoute(short.copy(distanceKm = 4.4f), pts).distanceKm, 4.4f)
    eq("too few points: kept", TripRecorder.checkedByRoute(short, pts.take(5)).distanceKm, 2.2f)
}


fun gearboxFinderTests() {
    // the gearbox computer's real answer (21A0 at idle)
    val p = IsoTp.payload("7E9101E61A0FFFF0000 7E9210A0000050009A2 7E9220000640000085C 7E923C51D090001FCF0 7E92400100000000000", "7E9")!!
    eq("multi-frame length", p.size, 30)
    eq("answer header", p[0] to p[1], 0x61 to 0xA0)
    eq("last byte", p[29], 0x00)
    eq("single frame", IsoTp.payload("7E90562001F0052", "7E9")!!.toList(), listOf(0x62, 0x00, 0x1F, 0x00, 0x52))
    eq("other module ignored", IsoTp.payload("7E803617B00", "7E9"), null)
    // a made-up recording: byte 3 is the gear, bytes 5..6 the engine speed, byte 8 the fluid warming up
    val rnd = java.util.Random(9)
    val samples = (0 until 200).map { k ->
        val g = 1 + (k / 30) % 6; val rpm = 1200f + rnd.nextInt(2000); val temp = 30 + k / 5
        val b = IntArray(12) { rnd.nextInt(3) }
        b[3] = g * 16; b[5] = rpm.toInt() / 256; b[6] = rpm.toInt() % 256; b[8] = temp + 40
        GearboxSample(k * 3000L, rpm, rpm / 40f, 60f + k / 4f, g, mapOf("21A0" to b))
    }
    val f = GearboxFinder.find(samples)
    eq("gear found", f.firstOrNull { it.what == "gear" }?.where, "21A0[3]")
    eq("engine speed found", f.firstOrNull { it.what == "engine/input speed" }?.where, "21A0[5..6]")
    eq("fluid temperature found", f.firstOrNull { it.what == "fluid temperature?" }?.where, "21A0[8]")
}


fun gearboxLiveTests() {
    fun hex(s: String) = s.split(' ').map { it.toInt(16) }.toIntArray()
    // from the recording: 6th at 96 km/h, locked up; 3rd at 15 km/h, slipping
    // several readings in one request
    eq("multi: request", MultiPid.request(listOf(0x0C, 0x0D, 0x04, 0x11)), "010C0D0411")
    val mp = MultiPid.split(hex("41 0C 10 D0 0D 3E 04 30 11 26")) { mapOf(0x0C to 2, 0x0D to 1, 0x04 to 1, 0x11 to 1)[it] }!!
    check("multi: four readings", mp.keys.toList() == listOf(0x0C, 0x0D, 0x04, 0x11) && mp[0x0C]!!.toList() == listOf(0x10, 0xD0) && mp[0x11]!!.toList() == listOf(0x26))
    eq("multi: not a reading answer", MultiPid.split(hex("7F 01 12")) { 1 }, null)
    eq("multi: unknown reading in the answer", MultiPid.split(hex("41 0C 10 D0 99 01")) { mapOf(0x0C to 2)[it] }, null)
    eq("multi: cut short", MultiPid.split(hex("41 0C 10")) { 2 }, null)
    // engine oil from the engine computer's block 21 01 (two drive recordings of the 2015 Santa Fe)
    val cold2101 = hex("B9 FC F0 00 D4 00 C6 40 19 5D 00 00 00 00 5C 02 88 4A 60 39 2D 78 17 59 01 8E 00 00 00 FB 02 83 01 64 77 00 00 00")
    eq("oil: cold start, behind the coolant", EngineBlock.oilC(cold2101, 58f), 41.25f)
    eq("oil: the coolant copy must agree with the standard coolant", EngineBlock.oilC(cold2101, 80f), null)
    eq("oil: no coolant yet, not trusted", EngineBlock.oilC(cold2101, null), null)
    eq("oil: too short a block", EngineBlock.oilC(cold2101.copyOfRange(0, 30), 58f), null)
    val g6 = GearboxLive.parse(hex("FF FF 00 00 1C F6 60 25 00 1C F0 25 7C 55 03 03 08 06 C7 65 08 06 16 FC F0 00 00 00"))!!
    eq("6th gear", g6.gear, 6)
    eq("locked up", g6.lockedUp, true)
    eq("fluid 45 C", g6.fluidC, 45f)
    eq("6th ratio 0.77", kotlin.math.abs(g6.turbineRpm!! / g6.outputRpm!! - 0.772f) < 0.01f, true)
    val g3 = GearboxLive.parse(hex("FF FF 00 00 0B 82 0B 09 00 07 EC 04 4C 5C 07 33 0B 94 C8 22 08 03 03 FC F0 00 00 00"))!!
    eq("3rd gear", g3.gear, 3)
    eq("not locked", g3.lockedUp, false)
    eq("engine faster than turbine when slipping", g3.engineRpm!! > g3.turbineRpm!!, true)
    eq("first reading: fluid as cold as the engine", GearboxLive.parse(hex("FF FF 00 00 18 C2 54 15 00 19 08 20 68 4F 03 03 07 B8 C7 14 08 06 16 FC F1 00 00 00"))!!.fluidC, 39f)
    eq("short block refused", GearboxLive.parse(IntArray(10) { 0xFF }), null)

    // dashboard tile figure size
    eq("tile: plain tile gets the largest figure", fitTileValueSp(116f, 1f, false, false), 56f)
    check("tile: with a second line and a bar still large", fitTileValueSp(116f, 1f, true, true) in 44f..50f)
    check("tile: a big font setting shrinks it", fitTileValueSp(116f, 1.3f, true, false) < fitTileValueSp(116f, 1f, true, false))
    eq("tile: never below the floor", fitTileValueSp(40f, 1f, true, true), 20f)
    // car profiles
    eq("vin: Hyundai", Vin.make("KMHSU81CDFU000000"), "hyundai")
    eq("vin: Kia", Vin.make("KNAPB81ABF7000000"), "kia")
    eq("vin: Toyota", Vin.make("JTMHV05J604000000"), "toyota")
    eq("vin: Toyota US", Vin.make("4T1BF1FK5CU000000"), "toyota")
    eq("vin: Nissan", Vin.make("JN8AZ08W04W000000"), "nissan")
    eq("vin: Nissan US", Vin.make("1N4AL3AP8FC000000"), "nissan")
    eq("vin: GMC", Vin.make("1GKS2CKJ5FR000000"), "gm")
    eq("vin: Chevrolet", Vin.make("1GNSKBKC0FR000000"), "gm")
    eq("vin: another make", Vin.make("WVWZZZ1KZAW000000"), null)
    eq("vin: too short", Vin.make("KMHSU81"), null)
    eq("vin: 2015", Vin.year("KMHSU81CDFU000000", 2027), 2015)
    eq("vin: 2009", Vin.year("KMHSU81CD9U000000", 2027), 2009)
    eq("vin: 2027 model in 2026", Vin.year("KMHSU81CDVU000000", 2026), 2027)
    eq("vin: X is 1999 until 2029 can be", Vin.year("KMHSU81CDXU000000", 2027), 1999)
    val ps = ProfileSet.BUILTIN
    check("profiles: built-in parses", ps.version >= 1 && ps.profiles.size >= 2)
    eq("profiles: Hyundai 2015", ps.pick("hyundai", 2015)?.id, "hkmc-6at")
    eq("profiles: Kia without year", ps.pick("kia", null)?.id, "hkmc-6at")
    eq("profiles: Toyota", ps.pick("toyota", 2018)?.id, "toyota")
    eq("profiles: Nissan", ps.pick("nissan", 2016)?.id, "nissan")
    eq("profiles: GMC", ps.pick("gm", 2016)?.id, "gm")
    eq("profiles: GM gearbox computer answers from 7EA", ps.pick("gm", 2016)?.record?.map { it.header }, listOf("7E0", "7E2"))
    eq("profiles: Toyota gives nothing until checked", ps.pick("toyota", 2018)?.gives, emptySet<String>())
    eq("profiles: another make, standard only", ps.pick("other", 2018), null)
    eq("profiles: unknown make tries the checked one", ps.pick(null, null)?.id, "hkmc-6at")
    val hk = ps.pick("hyundai", 2015)!!
    val oilB = hk.blocks.first { it.request == "2101" }
    eq("profile oil: from the real block", oilB.decode(cold2101) { if (it == 5) 58f else null }?.get("oil"), 41.25f)
    eq("profile oil: coolant disagrees, refused", oilB.decode(cold2101) { if (it == 5) 80f else null }, null)
    eq("profile oil: the answer header", oilB.data(intArrayOf(0x61, 0x01) + cold2101)?.size, cold2101.size)
    eq("profile oil: another request's answer", oilB.data(intArrayOf(0x61, 0x02) + cold2101), null)
    val gbB = hk.blocks.first { it.request == "21A0" }
    val g6raw = hex("FF FF 00 00 1C F6 60 25 00 1C F0 25 7C 55 03 03 08 06 C7 65 08 06 16 FC F0 00 00 00")
    val g6p = gbB.decode(g6raw) { if (it == 12) 1880f else null }!!
    check("profile gearbox: as the old decoder", g6p["atf"] == 45f && g6p["gear"] == 6f && g6p["lock"] == 1f && g6p["eng_rpm"] == g6.engineRpm)
    eq("profile gearbox: as the old parse", GearboxLive.fromFields(g6p), g6)
    eq("profile gearbox: engine speed far from the car's, refused", gbB.decode(g6raw) { if (it == 12) 4500f else null }, null)
    eq("profile gearbox: no engine speed yet, refused", gbB.decode(g6raw) { null }, null)
    eq("profile gearbox: park gives no gear", gbB.decode(g6raw.copyOf().also { it[21] = 0 }) { 1880f }?.containsKey("gear"), false)
    eq("profile gearbox: answer must start FF", gbB.data(intArrayOf(0x61, 0xA0, 0x12) + g6raw), null)
    eq("profile gearbox: answers from 7E9", gbB.rx, "7E9")
    eq("profiles: a write request is refused", ProfileSet.parse(ProfileSet.BUILTIN_JSON.replace("\"request\":\"2101\"", "\"request\":\"2E0101\"")), null)
    eq("profiles: the programming session is refused", ProfileSet.parse(ProfileSet.BUILTIN_JSON.replace("\"session\":\"1081\"", "\"session\":\"1002\"")), null)
    eq("profiles: broken text", ProfileSet.parse("{"), null)
    // a recording file, written on the screen and read back on the owner's phone
    val recS = (0 until 60).map { i ->
        val cool = 40f + i * 0.8f
        val rpmV = 800f + (i % 7) * 300f
        GearboxSample(i * 2000L, rpmV, (i % 9) * 10f, cool, null, mapOf(
            "P05" to intArrayOf((cool + 40).toInt()), "P0C" to intArrayOf((rpmV * 4).toInt() / 256, (rpmV * 4).toInt() % 256),
            "E2101" to intArrayOf(0x11, (cool + 40).toInt(), (30 + i * 0.5).toInt() + 40, 7),
            "7E2:221940" to intArrayOf((30 + i * 0.4).toInt() + 40)))
    }
    val recText = RecordingFile.write(recS, "toyota", 2018, "toyota", "1.89.0", "notes here")
    check("recording: no VIN in the file", !recText.contains("VIN", ignoreCase = true))
    val recP = RecordingFile.parse(recText)!!
    check("recording: car read back", recP.make == "toyota" && recP.year == 2018 && recP.profile == "toyota" && recP.app == "1.89.0")
    check("recording: rows and blocks read back", recP.samples.size == 60 && recP.samples[10].blocks["E2101"]!!.toList() == recS[10].blocks["E2101"]!!.toList())
    eq("recording: seconds", recP.seconds, 118L)
    check("recording: another computer's block kept", recP.samples[5].blocks["7E2:221940"] != null)
    val recOld = RecordingFile.parse(recText.substringAfter('\n'))!!
    check("recording: the older files without the car line", recOld.make == "unknown" && recOld.samples.size == 60)
    eq("recording: not a recording", RecordingFile.parse("hello,world\n1,2"), null)
    val recA = RecordingFile.analyse(recP)
    check("recording: the coolant copy found", recA.matches.any { it.where == "E2101[1]" && it.pid.startsWith("P05") })
    check("recording: a slow-warming figure offered as a temperature", recA.findings.any { it.what.startsWith("fluid") })

}


fun gearChooserTests() {
    val c = GearChooser(4000)
    eq("no computer: worked-out", c.choose(3, null, 0), 3)
    eq("agree", c.choose(4, 4, 1000), 4)
    eq("computer only", c.choose(null, 5, 2000), 5)
    eq("just shifted: worked-out first", c.choose(6, 5, 3000), 6)
    eq("still within the moment", c.choose(6, 5, 6000), 6)
    eq("computer caught up", c.choose(6, 6, 6500), 6)
    eq("worked-out wrong for long: computer wins", c.choose(2, 3, 10_000).let { c.choose(2, 3, 15_000) }, 3)
}


fun pidSupportTests() {
    // this car's engine computer: 0100 → BF BE B9 93
    val s = PidSupport.supported(mapOf(0 to intArrayOf(0xBF, 0xBE, 0xB9, 0x93)))
    eq("supported list", s, listOf(0x01, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x11, 0x13, 0x14, 0x15, 0x18, 0x19, 0x1C, 0x1F, 0x20))
    eq("no MAF on this car", 0x10 in s, false)
    eq("live ones skip the lists", PidSupport.live(s).contains(0x20) || PidSupport.live(s).contains(0x01), false)
    eq("next range followed", PidSupport.supported(mapOf(0 to intArrayOf(0, 0, 0, 1), 0x20 to intArrayOf(0x80, 0, 0, 0))), listOf(0x20, 0x21))
    // a block byte that is the coolant + 40 is matched to PID 05
    val rnd = java.util.Random(4)
    val samples = (0 until 60).map { k ->
        val c = 40 + k; val other = rnd.nextInt(200)
        GearboxSample(k * 1000L, null, null, null, null, mapOf("P05" to intArrayOf(c + 40), "E2101" to intArrayOf(7, c + 40, other, other / 2)))
    }
    val (found, unknown) = BlockMatcher.match(samples)
    eq("coolant byte matched", found.firstOrNull { it.where == "E2101[1]" }?.pid, "P05[0]")
    eq("random byte left unknown", unknown.any { it.startsWith("E2101[2] ") }, true)
}


fun serverBaseTests() {
    eq("new domain when it answers", ServerBase.choose(true, true), ServerBase.PRIMARY)
    eq("old address when only it answers", ServerBase.choose(false, true), ServerBase.FALLBACK)
    eq("neither answers: keep the new one", ServerBase.choose(false, false), ServerBase.PRIMARY)
    val asked = mutableListOf<String>()
    eq("probe falls back", ServerBase.probe { asked += it; it == ServerBase.FALLBACK }, ServerBase.FALLBACK)
    eq("current follows", ServerBase.current, ServerBase.FALLBACK)
    asked.clear()
    eq("probe back to the new one", ServerBase.probe { asked += it; true }, ServerBase.PRIMARY)
    eq("old one not asked when the new one answers", asked, listOf(ServerBase.PRIMARY))
    eq("site on the bare domain", listOf(ServerBase.site("https://api.carlaunch.app/"), ServerBase.site("https://api.carlink.workers.dev"), ServerBase.site("https://x.example")),
        listOf("https://carlaunch.app", "https://api.carlink.workers.dev", "https://x.example"))
    eq("built-in addresses", ServerBase.isBuiltIn("https://api.carlink.workers.dev/") && !ServerBase.isBuiltIn("https://example.com"), true)
}
