package com.sharkaawy.carlauncher.obd

import java.io.IOException
import java.util.Locale

/** Where a reading is shown on the diagnostics page. */
enum class ReadingGroup { ENGINE, FUEL_AIR, EMISSIONS, VEHICLE }

/**
 * One standard mode-01 PID the full scan can ask for: what it is called, how its bytes turn into a number, and its unit.
 * [label] (when set) turns the bytes into words instead, for the PIDs that are a status and not a measurement.
 */
class PidSpec(
    val pid: Int,
    val group: ReadingGroup,
    val ar: String,
    val en: String,
    val unit: String,
    val bytes: Int,
    val digits: Int = 0,
    val label: ((IntArray, Boolean) -> String)? = null,
    val decode: (IntArray) -> Double = { 0.0 },
) {
    fun name(arabic: Boolean) = if (arabic) ar else en

    fun format(data: IntArray, arabic: Boolean): String {
        label?.let { return it(data, arabic) }
        val v = decode(data)
        val number = String.format(Locale.US, "%.${digits}f", v)
        return if (unit.isEmpty()) number else "$number $unit"
    }
}

/** A value as the car sent it; [text] words it for the screen in the language asked for. */
class PidReading(val spec: PidSpec, val data: IntArray) {
    fun text(arabic: Boolean) = spec.format(data, arabic)

    /** The number, or null for a status that is words rather than a measurement. */
    val value: Double? get() = if (spec.label == null) spec.decode(data) else null
}

/** One emissions self-test ("monitor") the car runs by itself; only the ones this car supports are listed. */
data class Monitor(val ar: String, val en: String, val ready: Boolean) {
    fun name(arabic: Boolean) = if (arabic) ar else en
}

data class Readiness(val mil: MilStatus, val monitors: List<Monitor>)

sealed interface ScanState {
    data object Idle : ScanState
    /** [step] is one of the SCAN_STEP_* constants. */
    data class Busy(val step: Int) : ScanState
    data class Done(val data: ScanData, val justCleared: Boolean = false, val timeMs: Long = 0L) : ScanState
    data class Failed(val message: String) : ScanState
}

/** Everything the full scan found. Anything the car does not answer is simply empty or null. */
data class ScanData(
    val mil: MilStatus?,
    val stored: List<String>,
    val pending: List<String>,
    val permanent: List<String>,
    val freezeCode: String?,
    val freeze: List<PidReading>,
    val readiness: Readiness?,
    val readings: List<PidReading>,
    val supported: Set<Int>,
    val vin: String?,
    val calibration: String?,
    val ecuName: String?,
    val protocol: String?,
    val adapter: String?,
    val adapterVolts: String?,
) {
    /** The number the car reported for a PID, if it did. */
    fun value(pid: Int): Double? = readings.firstOrNull { it.spec.pid == pid }?.value
}

private fun pct(b: Int) = b * 100.0 / 255.0
private fun word(a: IntArray) = a[0] * 256 + a[1]
private fun trim(b: Int) = (b - 128) * 100.0 / 128.0

private fun fuelSystem(a: IntArray, arabic: Boolean): String = when (a[0]) {
    0 -> "—"
    1 -> if (arabic) "حلقة مفتوحة (المحرك لسه بارد)" else "Open loop (engine still cold)"
    2 -> if (arabic) "حلقة مغلقة (بيعتمد على حساس الأكسجين)" else "Closed loop (using the oxygen sensor)"
    4 -> if (arabic) "حلقة مفتوحة (حمل أو تباطؤ)" else "Open loop (load or deceleration)"
    8 -> if (arabic) "حلقة مفتوحة (عطل في النظام)" else "Open loop (system fault)"
    16 -> if (arabic) "حلقة مغلقة (مع عطل في الحساس)" else "Closed loop (sensor fault)"
    else -> "0x" + Integer.toHexString(a[0]).uppercase()
}

private fun fuelType(a: IntArray, arabic: Boolean): String {
    val names = mapOf(
        1 to ("بنزين" to "Gasoline"), 2 to ("ميثانول" to "Methanol"), 3 to ("إيثانول" to "Ethanol"), 4 to ("ديزل" to "Diesel"),
        5 to ("غاز بترول مسال" to "LPG"), 6 to ("غاز طبيعي" to "Natural gas"), 7 to ("بروبان" to "Propane"), 8 to ("كهرباء" to "Electric"),
        17 to ("هجين بنزين" to "Hybrid gasoline"), 18 to ("هجين إيثانول" to "Hybrid ethanol"), 19 to ("هجين ديزل" to "Hybrid diesel"),
    )
    val n = names[a[0]] ?: return "#${a[0]}"
    return if (arabic) n.first else n.second
}

private fun obdStandard(a: IntArray, arabic: Boolean): String = when (a[0]) {
    1 -> "OBD-II (CARB)"
    2 -> "OBD (EPA)"
    3 -> "OBD + OBD-II"
    5, 6 -> if (arabic) "EOBD (أوروبا)" else "EOBD (Europe)"
    7 -> "EOBD + OBD-II"
    9 -> "EOBD + OBD"
    11 -> if (arabic) "JOBD (اليابان)" else "JOBD (Japan)"
    else -> "#${a[0]}"
}

/** The PIDs the scan knows how to read, in the order they are shown. Units are metric. */
object PidTable {
    private fun o2(pid: Int, name: String) = PidSpec(pid, ReadingGroup.EMISSIONS, "حساس الأكسجين $name", "Oxygen sensor $name", "V", 2, 2) { it[0] / 200.0 }
    private fun wide(pid: Int, name: String) = PidSpec(pid, ReadingGroup.EMISSIONS, "حساس نسبة الهواء/الوقود $name (λ)", "Air/fuel sensor $name (λ)", "", 4, 3) { word(it) * 2.0 / 65536.0 }
    private fun cat(pid: Int, name: String) = PidSpec(pid, ReadingGroup.EMISSIONS, "حرارة الرافد الحفاز $name", "Catalyst temperature $name", "°C", 2, 0) { word(it) / 10.0 - 40 }

    val all: List<PidSpec> = listOf(
        // engine
        PidSpec(0x04, ReadingGroup.ENGINE, "حمل المحرك", "Engine load", "%", 1) { pct(it[0]) },
        PidSpec(0x43, ReadingGroup.ENGINE, "الحمل المطلق", "Absolute load", "%", 2) { word(it) * 100.0 / 255.0 },
        PidSpec(0x05, ReadingGroup.ENGINE, "حرارة سائل التبريد", "Coolant temperature", "°C", 1) { it[0] - 40.0 },
        PidSpec(0x5C, ReadingGroup.ENGINE, "حرارة زيت المحرك", "Oil temperature", "°C", 1) { it[0] - 40.0 },
        PidSpec(0x0C, ReadingGroup.ENGINE, "سرعة المحرك", "Engine speed", "rpm", 2) { word(it) / 4.0 },
        PidSpec(0x0D, ReadingGroup.ENGINE, "السرعة", "Vehicle speed", "km/h", 1) { it[0].toDouble() },
        PidSpec(0x0E, ReadingGroup.ENGINE, "توقيت الإشعال", "Ignition timing", "°", 1, 1) { it[0] / 2.0 - 64 },
        PidSpec(0x11, ReadingGroup.ENGINE, "فتحة الخانق (دواسة الوقود)", "Throttle position", "%", 1) { pct(it[0]) },
        PidSpec(0x45, ReadingGroup.ENGINE, "فتحة الخانق النسبية", "Relative throttle position", "%", 1) { pct(it[0]) },
        PidSpec(0x47, ReadingGroup.ENGINE, "فتحة الخانق B", "Throttle position B", "%", 1) { pct(it[0]) },
        PidSpec(0x4C, ReadingGroup.ENGINE, "فتحة الخانق المطلوبة", "Commanded throttle", "%", 1) { pct(it[0]) },
        PidSpec(0x49, ReadingGroup.ENGINE, "وضع دواسة الوقود D", "Accelerator pedal D", "%", 1) { pct(it[0]) },
        PidSpec(0x4A, ReadingGroup.ENGINE, "وضع دواسة الوقود E", "Accelerator pedal E", "%", 1) { pct(it[0]) },
        PidSpec(0x61, ReadingGroup.ENGINE, "عزم السائق المطلوب", "Driver-demanded torque", "%", 1) { it[0] - 125.0 },
        PidSpec(0x62, ReadingGroup.ENGINE, "عزم المحرك الفعلي", "Actual engine torque", "%", 1) { it[0] - 125.0 },
        PidSpec(0x63, ReadingGroup.ENGINE, "عزم المحرك المرجعي", "Engine reference torque", "Nm", 2) { word(it).toDouble() },
        PidSpec(0x42, ReadingGroup.ENGINE, "جهد الكمبيوتر (البطارية)", "Control module voltage", "V", 2, 2) { word(it) / 1000.0 },
        PidSpec(0x1F, ReadingGroup.ENGINE, "مدة تشغيل المحرك", "Time since engine start", "s", 2) { word(it).toDouble() },
        // fuel and air
        PidSpec(0x03, ReadingGroup.FUEL_AIR, "حالة نظام الوقود", "Fuel system status", "", 2, label = { a, ar -> fuelSystem(a, ar) }),
        PidSpec(0x06, ReadingGroup.FUEL_AIR, "تصحيح الوقود القصير (صف 1)", "Short-term fuel trim (bank 1)", "%", 1, 1) { trim(it[0]) },
        PidSpec(0x07, ReadingGroup.FUEL_AIR, "تصحيح الوقود الطويل (صف 1)", "Long-term fuel trim (bank 1)", "%", 1, 1) { trim(it[0]) },
        PidSpec(0x08, ReadingGroup.FUEL_AIR, "تصحيح الوقود القصير (صف 2)", "Short-term fuel trim (bank 2)", "%", 1, 1) { trim(it[0]) },
        PidSpec(0x09, ReadingGroup.FUEL_AIR, "تصحيح الوقود الطويل (صف 2)", "Long-term fuel trim (bank 2)", "%", 1, 1) { trim(it[0]) },
        PidSpec(0x0A, ReadingGroup.FUEL_AIR, "ضغط الوقود", "Fuel pressure", "kPa", 1) { it[0] * 3.0 },
        PidSpec(0x22, ReadingGroup.FUEL_AIR, "ضغط سكة الوقود (نسبي)", "Fuel rail pressure (relative)", "kPa", 2, 0) { word(it) * 0.079 },
        PidSpec(0x23, ReadingGroup.FUEL_AIR, "ضغط سكة الوقود", "Fuel rail pressure", "kPa", 2) { word(it) * 10.0 },
        PidSpec(0x2F, ReadingGroup.FUEL_AIR, "مستوى الوقود", "Fuel level", "%", 1) { pct(it[0]) },
        PidSpec(0x5E, ReadingGroup.FUEL_AIR, "معدل استهلاك الوقود", "Engine fuel rate", "L/h", 2, 2) { word(it) / 20.0 },
        PidSpec(0x51, ReadingGroup.FUEL_AIR, "نوع الوقود", "Fuel type", "", 1, label = { a, ar -> fuelType(a, ar) }),
        PidSpec(0x52, ReadingGroup.FUEL_AIR, "نسبة الإيثانول", "Ethanol fuel", "%", 1) { pct(it[0]) },
        PidSpec(0x44, ReadingGroup.FUEL_AIR, "نسبة الهواء/الوقود المطلوبة (λ)", "Commanded air/fuel ratio (λ)", "", 2, 3) { word(it) / 32768.0 },
        PidSpec(0x0B, ReadingGroup.FUEL_AIR, "ضغط مشعب السحب", "Intake manifold pressure", "kPa", 1) { it[0].toDouble() },
        PidSpec(0x0F, ReadingGroup.FUEL_AIR, "حرارة هواء السحب", "Intake air temperature", "°C", 1) { it[0] - 40.0 },
        PidSpec(0x10, ReadingGroup.FUEL_AIR, "تدفق الهواء (MAF)", "Mass air flow", "g/s", 2, 2) { word(it) / 100.0 },
        PidSpec(0x33, ReadingGroup.FUEL_AIR, "الضغط الجوي", "Barometric pressure", "kPa", 1) { it[0].toDouble() },
        PidSpec(0x46, ReadingGroup.FUEL_AIR, "حرارة الجو", "Ambient temperature", "°C", 1) { it[0] - 40.0 },
        // exhaust and emissions
        o2(0x14, "1-1"), o2(0x15, "1-2"), o2(0x16, "1-3"), o2(0x17, "1-4"),
        o2(0x18, "2-1"), o2(0x19, "2-2"), o2(0x1A, "2-3"), o2(0x1B, "2-4"),
        wide(0x24, "1-1"), wide(0x25, "1-2"), wide(0x26, "1-3"), wide(0x27, "1-4"),
        wide(0x28, "2-1"), wide(0x29, "2-2"), wide(0x2A, "2-3"), wide(0x2B, "2-4"),
        cat(0x3C, "1-1"), cat(0x3D, "2-1"), cat(0x3E, "1-2"), cat(0x3F, "2-2"),
        PidSpec(0x2C, ReadingGroup.EMISSIONS, "إعادة تدوير العادم (EGR) المطلوبة", "Commanded EGR", "%", 1) { pct(it[0]) },
        PidSpec(0x2D, ReadingGroup.EMISSIONS, "خطأ إعادة تدوير العادم", "EGR error", "%", 1, 1) { trim(it[0]) },
        PidSpec(0x2E, ReadingGroup.EMISSIONS, "تنقية أبخرة الوقود (EVAP)", "Commanded evaporative purge", "%", 1) { pct(it[0]) },
        PidSpec(0x32, ReadingGroup.EMISSIONS, "ضغط أبخرة الوقود", "Evap system vapour pressure", "Pa", 2) { ((word(it) shl 16) shr 16) / 4.0 },
        // the car itself
        PidSpec(0x1C, ReadingGroup.VEHICLE, "معيار التشخيص", "OBD standard", "", 1, label = { a, ar -> obdStandard(a, ar) }),
        PidSpec(0x21, ReadingGroup.VEHICLE, "مسافة السير مع لمبة العطل", "Distance driven with the lamp on", "km", 2) { word(it).toDouble() },
        PidSpec(0x4D, ReadingGroup.VEHICLE, "مدة تشغيل لمبة العطل", "Time with the lamp on", "min", 2) { word(it).toDouble() },
        PidSpec(0x30, ReadingGroup.VEHICLE, "مرات الإحماء منذ مسح الأعطال", "Warm-ups since codes cleared", "", 1) { it[0].toDouble() },
        PidSpec(0x31, ReadingGroup.VEHICLE, "المسافة منذ مسح الأعطال", "Distance since codes cleared", "km", 2) { word(it).toDouble() },
        PidSpec(0x4E, ReadingGroup.VEHICLE, "الوقت منذ مسح الأعطال", "Time since codes cleared", "min", 2) { word(it).toDouble() },
    )

    fun byPid(pid: Int): PidSpec? = all.firstOrNull { it.pid == pid }

    /** The few values most worth having beside a freeze-frame code (what the car was doing when the fault was recorded). */
    val freezeFrame: List<Int> = listOf(0x04, 0x05, 0x06, 0x07, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x11)

    /** Read three times during a scan and averaged: the fuel trims, the voltage, the coolant temperature and the engine speed. */
    val sampled: Set<Int> = setOf(0x05, 0x06, 0x07, 0x08, 0x09, 0x0C, 0x42)
}

/** Pure parsing of the ELM327's replies to the scan commands. */
object Diagnostics {
    private fun clean(raw: String) = raw.uppercase().filter { !it.isWhitespace() }

    /** The data bytes after [prefix] (e.g. "410C"), or null when the reply is not an answer to that request. */
    fun dataAfter(raw: String, prefix: String, count: Int): IntArray? {
        val c = clean(raw)
        val i = c.indexOf(prefix)
        if (i < 0) return null
        val hex = c.substring(i + prefix.length)
        if (hex.length < count * 2) return null
        return IntArray(count) { hex.substring(it * 2, it * 2 + 2).toIntOrNull(16) ?: return null }
    }

    /** Reply to `01 00`, `01 20`… : the PIDs from base+1 to base+32 the car answers. Null if it did not answer. */
    fun parseSupported(raw: String, base: Int): Set<Int>? {
        val d = dataAfter(raw, "41" + hex2(base), 4) ?: return null
        val out = sortedSetOf<Int>()
        for (i in 0 until 32) if (d[i / 8] and (0x80 shr (i % 8)) != 0) out += base + i + 1
        return out
    }

    /** Reply to `01 01`: lamp, and which of the self-tests this car runs have finished. */
    fun parseReadiness(raw: String): Readiness? {
        val d = dataAfter(raw, "4101", 4) ?: return null
        val mil = MilStatus(on = d[0] and 0x80 != 0, count = d[0] and 0x7F)
        val diesel = d[1] and 0x08 != 0
        val monitors = mutableListOf<Monitor>()
        // continuous tests: supported in the low bits of byte 2, "not finished" in the high ones
        fun continuous(bit: Int, ar: String, en: String) {
            if (d[1] and (1 shl bit) != 0) monitors += Monitor(ar, en, ready = d[1] and (1 shl (bit + 4)) == 0)
        }
        continuous(0, "كشف الاحتراق الخاطئ", "Misfire")
        continuous(1, "نظام الوقود", "Fuel system")
        continuous(2, "المكونات الشاملة", "Comprehensive components")
        val tests = if (diesel) listOf(
            0 to ("الرافد الحفاز (NMHC)" to "NMHC catalyst"), 1 to ("معالجة أكاسيد النيتروجين (NOx)" to "NOx aftertreatment"),
            3 to ("ضغط الشحن" to "Boost pressure"), 5 to ("حساس العادم" to "Exhaust gas sensor"),
            6 to ("فلتر الجسيمات" to "Particulate filter"), 7 to ("إعادة تدوير العادم (EGR)" to "EGR / VVT"),
        ) else listOf(
            0 to ("الرافد الحفاز" to "Catalyst"), 1 to ("الرافد الحفاز المسخّن" to "Heated catalyst"),
            2 to ("نظام أبخرة الوقود (EVAP)" to "Evaporative system"), 3 to ("الهواء الثانوي" to "Secondary air"),
            4 to ("غاز تكييف الهواء" to "A/C refrigerant"), 5 to ("حساس الأكسجين" to "Oxygen sensor"),
            6 to ("سخّان حساس الأكسجين" to "Oxygen sensor heater"), 7 to ("إعادة تدوير العادم (EGR)" to "EGR / VVT"),
        )
        for ((bit, name) in tests) {
            if (d[2] and (1 shl bit) != 0) monitors += Monitor(name.first, name.second, ready = d[3] and (1 shl bit) == 0)
        }
        return Readiness(mil, monitors)
    }

    /** Text answers of mode 09 (VIN, calibration id, ECU name): printable characters after the 3-byte header. */
    fun parseInfoText(raw: String, pid: Int): String? {
        val prefix = "49" + hex2(pid)
        val text = StringBuilder()
        for (message in Dtc.messages(raw)) {
            if (!message.startsWith(prefix)) continue
            val bytes = message.chunked(2).filter { it.length == 2 }.mapNotNull { it.toIntOrNull(16) }.drop(3)
            for (b in bytes) if (b in 0x20..0x7E) text.append(b.toChar())
        }
        val s = text.toString().trim()
        if (pid == 0x02) return Regex("[A-HJ-NPR-Z0-9]{17}").find(s)?.value
        return s.ifEmpty { null }
    }

    /** Reply to `02 02 00`: the code that made the car store a freeze frame. */
    fun parseFreezeCode(raw: String): String? {
        val d = dataAfter(raw, "420200", 2) ?: return null
        return if (d[0] == 0 && d[1] == 0) null else Dtc.decode(d[0], d[1])
    }

    fun hex2(n: Int) = String.format(Locale.US, "%02X", n)

    /** Several readings of the same PID averaged: the bytes are read as one big-endian number, averaged and split back. */
    fun average(list: List<IntArray>): IntArray {
        if (list.size == 1) return list[0]
        val n = list[0].size
        val nums = list.filter { it.size == n }.map { a -> a.fold(0L) { acc, b -> acc * 256 + b } }
        var v = Math.round(nums.average())
        val out = IntArray(n)
        for (i in n - 1 downTo 0) { out[i] = (v % 256).toInt(); v /= 256 }
        return out
    }
}

private fun Elm327.readValue(spec: PidSpec, mode: Int, frame: Boolean): PidReading? {
    val cmd = hexMode(mode, spec.pid, frame)
    val prefix = Diagnostics.hex2(mode + 0x40) + Diagnostics.hex2(spec.pid) + if (frame) "00" else ""
    return Diagnostics.dataAfter(send(cmd, 4000), prefix, spec.bytes)?.let { PidReading(spec, it) }
}

private fun hexMode(mode: Int, pid: Int, frame: Boolean) = Diagnostics.hex2(mode) + Diagnostics.hex2(pid) + if (frame) "00" else ""

/** Which PIDs the car supports: asks 00, then 20, 40… for as long as the car says there is another block. */
fun Elm327.readSupportedPids(): Set<Int> {
    val all = sortedSetOf<Int>()
    var base = 0
    while (base <= 0xA0) {
        val block = Diagnostics.parseSupported(send(Diagnostics.hex2(1) + Diagnostics.hex2(base), 5000), base) ?: break
        all += block
        if ((base + 0x20) !in block) break
        base += 0x20
    }
    return all
}

/**
 * The whole check: codes (stored, pending, permanent), the freeze frame, the readiness tests, every standard reading the
 * car answers, the VIN and calibration, and what the adapter itself reports. [progress] gets a short step name before
 * each part. A part the car does not answer is left out; only a connection that is really gone stops the scan.
 */
fun Elm327.fullScan(progress: (Int) -> Unit = {}): ScanData {
    var failures = 0
    fun <T> part(step: Int, block: () -> T?): T? {
        progress(step)
        return try {
            block().also { failures = 0 }
        } catch (e: IOException) {
            if (++failures >= 3) throw e
            null
        }
    }

    val can = part(SCAN_STEP_CODES) { isCan() } ?: false
    val stored = part(SCAN_STEP_CODES) { readStoredDtcs() }.orEmpty()
    val pending = part(SCAN_STEP_CODES) { Dtc.parseStored(send("07", 10_000), can, "47") }.orEmpty()
    val permanent = part(SCAN_STEP_CODES) { Dtc.parseStored(send("0A", 10_000), can, "4A") }.orEmpty()
    val readiness = part(SCAN_STEP_READINESS) { Diagnostics.parseReadiness(send("0101", 5000)) }

    var freezeCode: String? = null
    val freeze = mutableListOf<PidReading>()
    part(SCAN_STEP_FREEZE) {
        freezeCode = Diagnostics.parseFreezeCode(send("020200", 5000))
        if (freezeCode != null) {
            for (pid in PidTable.freezeFrame) {
                val spec = PidTable.byPid(pid) ?: continue
                readValue(spec, 2, true)?.let { freeze += it }
            }
        }
    }

    val supported = part(SCAN_STEP_LIVE) { readSupportedPids() }.orEmpty()
    val readings = mutableListOf<PidReading>()
    val samples = HashMap<Int, MutableList<IntArray>>()
    for (spec in PidTable.all) {
        if (spec.pid !in supported) continue
        part(SCAN_STEP_LIVE) { readValue(spec, 1, false)?.let { readings += it } }
    }
    // The few readings the verdict leans on are read twice more and averaged, so one odd moment does not decide it.
    for (pass in 0 until 2) {
        for (i in readings.indices) {
            val r = readings[i]
            if (r.spec.pid !in PidTable.sampled) continue
            part(SCAN_STEP_LIVE) { readValue(r.spec, 1, false) }?.let { extra -> samples.getOrPut(r.spec.pid) { mutableListOf(r.data) } += extra.data }
        }
    }
    for (i in readings.indices) samples[readings[i].spec.pid]?.let { readings[i] = PidReading(readings[i].spec, Diagnostics.average(it)) }

    val vin = part(SCAN_STEP_INFO) { Diagnostics.parseInfoText(send("0902", 8000), 0x02) }
    val calibration = part(SCAN_STEP_INFO) { Diagnostics.parseInfoText(send("0904", 8000), 0x04) }
    val ecuName = part(SCAN_STEP_INFO) { Diagnostics.parseInfoText(send("090A", 8000), 0x0A) }
    fun adapterText(cmd: String) = send(cmd).lines().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.equals(cmd, true) }
    return ScanData(
        mil = readiness?.mil, stored = stored, pending = pending, permanent = permanent,
        freezeCode = freezeCode, freeze = freeze, readiness = readiness, readings = readings, supported = supported,
        vin = vin, calibration = calibration, ecuName = ecuName,
        protocol = part(SCAN_STEP_INFO) { adapterText("ATDP") },
        adapter = part(SCAN_STEP_INFO) { adapterText("ATI") },
        adapterVolts = part(SCAN_STEP_INFO) { adapterText("ATRV") },
    )
}

const val SCAN_STEP_CODES = 0
const val SCAN_STEP_READINESS = 1
const val SCAN_STEP_FREEZE = 2
const val SCAN_STEP_LIVE = 3
const val SCAN_STEP_INFO = 4
