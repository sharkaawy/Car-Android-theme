package com.sharkaawy.carlauncher.obd

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** One thing the scan notices. [level]: 0 = fine / for information, 1 = look at it, 2 = act on it. */
data class Finding(val level: Int, val ar: String, val en: String) {
    fun text(arabic: Boolean) = if (arabic) ar else en
}

private fun f1(v: Double) = String.format(Locale.US, "%.1f", v)

/** Reads the scan like a mechanic would, and says in words what looks wrong. Only what the car actually reported is judged. */
object ScanAnalysis {
    /** The engine turning (a scan with the engine off says nothing about trims or charging). Null when the car did not say. */
    fun running(d: ScanData): Boolean? = d.value(0x0C)?.let { it >= 500 }

    /**
     * Whether the fuel trims can be judged now: they only mean something with the engine running, warm and using its oxygen
     * sensor (closed loop). What the car did not report does not stop the judgement.
     */
    fun trimsMeaningful(d: ScanData): Boolean {
        if (running(d) == false) return false
        d.value(0x05)?.let { if (it < 70) return false }
        val status = d.readings.firstOrNull { it.spec.pid == 0x03 }?.data?.firstOrNull()
        if (status != null && status != 0 && status != 2 && status != 16) return false
        return true
    }

    /** The total trim of a bank: short-term plus long-term (what the computer really adds or removes). Null without a long-term figure. */
    fun totalTrim(d: ScanData, bank: Int): Double? {
        val lt = d.value(if (bank == 1) 0x07 else 0x09) ?: return null
        return lt + (d.value(if (bank == 1) 0x06 else 0x08) ?: 0.0)
    }

    private fun volts(d: ScanData): Double? = d.value(0x42) ?: d.adapterVolts?.filter { it.isDigit() || it == '.' }?.toDoubleOrNull()

    private fun genericCodes(d: ScanData) = (d.stored + d.pending).filter { !DtcInfo.isManufacturerSpecific(it) }

    fun findings(d: ScanData): List<Finding> {
        val out = mutableListOf<Finding>()
        if (d.mil?.on == true) {
            out += Finding(2, "لمبة فحص المحرك مضيئة (${d.stored.size} عطل مخزّن).", "The check-engine light is on (${d.stored.size} stored code(s)).")
            if (genericCodes(d).isEmpty()) out += Finding(
                1, "اللمبة مضيئة دون كود عام: العطل غالبًا بكود خاص بالشركة المصنّعة، ويُقرأ بجهاز الوكالة.",
                "The light is on without a generic code: the fault is probably a carmaker code, read with the dealer's tool.",
            )
        }
        if (d.pending.isNotEmpty()) out += Finding(1, "أعطال قيد المراقبة (ظهرت مرة ولم تتأكد بعد): ${d.pending.joinToString()}", "Pending codes (seen, not yet confirmed): ${d.pending.joinToString()}")
        if (d.permanent.isNotEmpty()) out += Finding(1, "أعطال دائمة: ${d.permanent.joinToString()}، وتُمسح وحدها بعد إصلاح العطل والقيادة مدة.", "Permanent codes: ${d.permanent.joinToString()} — they clear by themselves after the repair and some driving.")

        // Fuel trim: the computer adds or removes fuel to hold the mixture right. Far from zero = something it cannot compensate.
        if (trimsMeaningful(d)) {
            for ((bank, arName, enName) in listOf(Triple(1, "تصحيح الوقود (الصف 1)", "Fuel trim (bank 1)"), Triple(2, "تصحيح الوقود (الصف 2)", "Fuel trim (bank 2)"))) {
                val v = totalTrim(d, bank) ?: continue
                val level = when { abs(v) >= 25 -> 2; abs(v) >= 15 -> 1; else -> 0 }
                if (level > 0) {
                    val lean = v > 0
                    out += Finding(
                        level,
                        "$arName: ${sign(v)}% — " + if (lean) "الخليط فقير: افحص تسريب الهواء بعد حساس MAF وضغط الوقود والمحاقن." else "الخليط غني: افحص فلتر الهواء والحساسات والمحاقن التي قد تسرّب.",
                        "$enName: ${sign(v)}% — " + if (lean) "mixture lean: look for an air leak after the MAF, low fuel pressure or weak injectors." else "mixture rich: look at the air filter, sensors or leaking injectors.",
                    )
                }
            }
        } else if (running(d) == false && d.value(0x07) != null) {
            out += Finding(0, "المحرك متوقف: لا يُحكم على خليط الوقود والشحن إلا والمحرك يعمل.", "The engine is off: the mixture and charging are judged only with the engine running.")
        }

        // Charging: with the engine running the alternator should push ~13.5–14.7 V.
        volts(d)?.let { v ->
            val on = running(d) == true
            val t = f1(v)
            when {
                on && v < 12.4 -> out += Finding(2, "الشحن ضعيف جدًا: $t فولت والمحرك يعمل؛ افحص الدينامو والسير والبطارية.", "Charging very weak: $t V with the engine running — alternator, belt or battery.")
                on && v < 13.0 -> out += Finding(1, "الشحن أقل من الطبيعي: $t فولت والمحرك يعمل (الطبيعي 13.5–14.7).", "Charging a little low: $t V with the engine running (normal 13.5–14.7).")
                on && v > 15.0 -> out += Finding(1, "جهد الشحن مرتفع: $t فولت؛ افحص منظّم الدينامو.", "Charging voltage high: $t V — voltage regulator.")
                !on && v < 11.6 -> out += Finding(2, "البطارية ضعيفة: $t فولت والمحرك متوقف.", "Battery weak: $t V with the engine off.")
                !on && v < 12.2 -> out += Finding(1, "البطارية نصف مشحونة: $t فولت والمحرك متوقف.", "Battery half charged: $t V with the engine off.")
            }
        }

        d.value(0x05)?.let { c ->
            if (c >= 105) out += Finding(2, "حرارة المحرك مرتفعة جدًا: ${c.toInt()}°.", "Engine temperature very high: ${c.toInt()}°.")
            else if (c in 1.0..60.0 && (d.value(0x1F) ?: 0.0) > 900) out += Finding(1, "المحرك لا يسخن رغم تشغيله مدة (${c.toInt()}°)، والثرموستات عالق مفتوحًا غالبًا.", "The engine is not warming up after a long run (${c.toInt()}°) — thermostat probably stuck open.")
        }
        val cats = listOf(0x3C, 0x3D, 0x3E, 0x3F).mapNotNull { d.value(it) }
        if (cats.any { it >= 950 }) out += Finding(1, "حرارة الرافد الحفاز مرتفعة (${cats.max().toInt()}°): احتراق خاطئ أو خليط غني.", "Catalyst temperature high (${cats.max().toInt()}°) — misfire or rich mixture.")

        val notReady = d.readiness?.monitors?.filter { !it.ready }.orEmpty()
        if (notReady.isNotEmpty()) {
            val sinceClear = d.value(0x31)
            if (sinceClear != null && sinceClear >= 400) {
                out += Finding(1, "اختبارات عادم لم تكتمل رغم ${sinceClear.toInt()} كم منذ آخر مسح: ${notReady.joinToString { it.ar }}.", "These emissions tests are still not finished after ${sinceClear.toInt()} km since the last clearing: ${notReady.joinToString { it.en }}.")
            } else {
                out += Finding(0, "${notReady.size} من اختبارات العادم لم تكتمل بعد (طبيعي بعد مسح الأعطال أو فصل البطارية).", "${notReady.size} emissions test(s) not finished yet (normal after clearing codes or a battery disconnect).")
            }
        }
        if (out.none { it.level > 0 } && d.stored.isEmpty()) {
            out.add(0, Finding(0, "لا ملاحظات مقلقة فيما أبلغت به السيارة.", "Nothing worrying in what the car reported."))
        }
        return out.sortedByDescending { it.level }
    }

    private fun sign(v: Double) = (if (v > 0) "+" else "") + f1(v)

    /** Each code with its advice: stored first, then pending, then permanent; a code in several lists only once. */
    fun codes(d: ScanData): List<Pair<CodeAdvice, Int>> {
        val seen = HashSet<String>()
        val out = ArrayList<Pair<CodeAdvice, Int>>()
        listOf(d.stored to 0, d.pending to 1, d.permanent to 2).forEach { (list, kind) -> list.forEach { if (seen.add(it)) out += CodeAdvice.of(it) to kind } }
        return out.sortedWith(compareBy({ it.second == 1 }, { -it.first.severity }))
    }

    /** The six parts of the car, each with how it stands and a line saying why. */
    fun systems(d: ScanData): List<SystemCheck> {
        val codes = codes(d)
        fun fromCodes(sys: Int) = codes.filter { it.first.system == sys }.maxOfOrNull { (a, kind) -> if (kind == 1) 1 else if (a.severity == 2) 2 else 1 } ?: 0
        fun codeLine(sys: Int): Pair<String, String>? = codes.firstOrNull { it.first.system == sys }?.let { (a, _) ->
            val more = codes.count { it.first.system == sys } - 1
            val name = DtcInfo.describe(a.code, true) ?: a.code
            val nameEn = DtcInfo.describe(a.code, false) ?: a.code
            (a.code + ": " + name + if (more > 0) " (+$more)" else "") to (a.code + ": " + nameEn + if (more > 0) " (+$more)" else "")
        }
        val isRunning = running(d)
        val out = ArrayList<SystemCheck>()

        // Engine
        run {
            var level = fromCodes(CarSystem.ENGINE)
            val rpm = d.value(0x0C)
            val line = codeLine(CarSystem.ENGINE) ?: when {
                rpm == null -> null
                rpm < 300 -> "المحرك متوقف أثناء الفحص" to "The engine was off during the scan"
                else -> "يعمل بـ ${rpm.toInt()} دورة/د" + (d.value(0x04)?.let { "، الحمل ${it.toInt()}%" } ?: "") to
                    "Running at ${rpm.toInt()} rpm" + (d.value(0x04)?.let { ", load ${it.toInt()}%" } ?: "")
            }
            if (line == null && codes.none { it.first.system == CarSystem.ENGINE }) level = -1
            out += SystemCheck(CarSystem.ENGINE, level, line?.first ?: "لا توجد قراءة", line?.second ?: "No reading")
        }
        // Fuel and air
        run {
            var level = fromCodes(CarSystem.FUEL)
            val t1 = totalTrim(d, 1)
            val t2 = totalTrim(d, 2)
            val worst = listOfNotNull(t1, t2).maxByOrNull { abs(it) }
            var line = codeLine(CarSystem.FUEL)
            if (worst != null && trimsMeaningful(d)) {
                val tl = when { abs(worst) >= 25 -> 2; abs(worst) >= 15 -> 1; else -> 0 }
                level = maxOf(level, tl)
                if (line == null) line = when {
                    tl == 0 -> "الخليط متوازن (تصحيح ${sign(worst)}%)" to "Mixture balanced (trim ${sign(worst)}%)"
                    worst > 0 -> "الخليط فقير: تصحيح ${sign(worst)}%" to "Running lean: trim ${sign(worst)}%"
                    else -> "الخليط غني: تصحيح ${sign(worst)}%" to "Running rich: trim ${sign(worst)}%"
                }
            } else if (line == null && worst != null) line = "يُحكم عليه والمحرك ساخن ويعمل" to "Judged with the engine warm and running"
            if (line == null) level = if (level == 0) -1 else level
            out += SystemCheck(CarSystem.FUEL, level, line?.first ?: "لا توجد قراءة", line?.second ?: "No reading")
        }
        // Battery and charging
        run {
            var level = fromCodes(CarSystem.BATTERY)
            val v = volts(d)
            var line = codeLine(CarSystem.BATTERY)
            if (v != null) {
                val on = isRunning == true
                val vl = when {
                    on && v < 12.4 -> 2; on && (v < 13.0 || v > 15.0) -> 1
                    !on && v < 11.6 -> 2; !on && v < 12.2 -> 1
                    else -> 0
                }
                level = maxOf(level, vl)
                if (line == null) line = when {
                    vl == 0 && on -> "${f1(v)} فولت، الشحن سليم" to "${f1(v)} V, charging fine"
                    vl == 0 -> "${f1(v)} فولت، البطارية جيدة" to "${f1(v)} V, battery good"
                    on && v > 15.0 -> "${f1(v)} فولت، الشحن مرتفع" to "${f1(v)} V, charging high"
                    on -> "${f1(v)} فولت، الشحن ضعيف" to "${f1(v)} V, charging weak"
                    else -> "${f1(v)} فولت، البطارية ضعيفة" to "${f1(v)} V, battery weak"
                }
            }
            if (line == null) level = -1
            out += SystemCheck(CarSystem.BATTERY, level, line?.first ?: "لا توجد قراءة", line?.second ?: "No reading")
        }
        // Cooling
        run {
            var level = fromCodes(CarSystem.COOLING)
            val c = d.value(0x05)
            var line = codeLine(CarSystem.COOLING)
            if (c != null) {
                val cl = when { c >= 105 -> 2; c in 1.0..60.0 && (d.value(0x1F) ?: 0.0) > 900 -> 1; else -> 0 }
                level = maxOf(level, cl)
                if (line == null) line = when {
                    cl == 2 -> "${c.toInt()}°، مرتفعة جدًا" to "${c.toInt()}°, very high"
                    cl == 1 -> "${c.toInt()}°، لا يسخن كما يجب" to "${c.toInt()}°, not warming up"
                    c < 70 -> "${c.toInt()}°، لم يسخن بعد" to "${c.toInt()}°, still warming up"
                    else -> "${c.toInt()}°، طبيعية" to "${c.toInt()}°, normal"
                }
            }
            if (line == null) level = -1
            out += SystemCheck(CarSystem.COOLING, level, line?.first ?: "لا توجد قراءة", line?.second ?: "No reading")
        }
        // Exhaust and emissions
        run {
            var level = fromCodes(CarSystem.EMISSIONS)
            val mons = d.readiness?.monitors.orEmpty()
            var line = codeLine(CarSystem.EMISSIONS)
            if (mons.isNotEmpty()) {
                val done = mons.count { it.ready }
                val late = done < mons.size && (d.value(0x31) ?: 0.0) >= 400
                if (late) level = maxOf(level, 1)
                if (line == null) line = "$done من ${mons.size} اختبارات مكتملة" to "$done of ${mons.size} tests finished"
            }
            if (listOf(0x3C, 0x3D, 0x3E, 0x3F).mapNotNull { d.value(it) }.any { it >= 950 }) level = maxOf(level, 1)
            if (line == null) level = -1
            out += SystemCheck(CarSystem.EMISSIONS, level, line?.first ?: "لا توجد قراءة", line?.second ?: "No reading")
        }
        // The check-engine light
        out += when (d.mil?.on) {
            true -> SystemCheck(CarSystem.LAMP, 2, "مضيئة", "On")
            false -> SystemCheck(CarSystem.LAMP, 0, "مطفأة", "Off")
            null -> SystemCheck(CarSystem.LAMP, -1, "لا توجد قراءة", "No reading")
        }
        return out
    }

    /** The answer at the top of the page, with what to do. */
    fun verdict(d: ScanData): ScanVerdict {
        val codes = codes(d)
        val confirmed = codes.filter { it.second != 1 }
        val pending = codes.count { it.second == 1 }
        val f = findings(d)
        val stop = (d.value(0x05) ?: 0.0) >= 105 || (running(d) == true && (volts(d) ?: 13.5) < 12.0) ||
            confirmed.any { (a, _) -> a.code.removePrefix("P0").toIntOrNull()?.let { it in 217..218 || it in 520..524 } == true }
        val serious = confirmed.any { it.first.severity == 2 } || f.any { it.level == 2 } || d.mil?.on == true
        val medium = confirmed.any { it.first.severity == 1 }
        fun counts(): Pair<String, String> {
            val ar = buildList {
                if (confirmed.isNotEmpty()) add(if (confirmed.size == 1) "عطل مؤكد واحد" else "أعطال مؤكدة: ${confirmed.size}")
                if (pending > 0) add(if (pending == 1) "عطل قيد المراقبة" else "أعطال قيد المراقبة: $pending")
            }.joinToString(" و")
            val en = buildList {
                if (confirmed.isNotEmpty()) add("${confirmed.size} confirmed fault(s)")
                if (pending > 0) add("$pending pending")
            }.joinToString(" and ")
            return (if (ar.isEmpty()) "" else "$ar. ") to (if (en.isEmpty()) "" else "$en. ")
        }
        val (ca, ce) = counts()
        return when {
            stop -> ScanVerdict(3, "توقّف وافحصها", ca + "لا تكمل القيادة لمسافة طويلة قبل فحصها، فقد يتضرر المحرك.", "Stop and have it checked", ce + "Do not drive far before it is checked: the engine may be damaged.")
            serious -> ScanVerdict(2, "افحصها قريبًا", ca + "يمكنك القيادة بهدوء، وافحصها خلال أيام وتجنّب السفر الطويل.", "Have it checked soon", ce + "You can drive gently; have it checked within days and avoid long trips.")
            medium -> ScanVerdict(1, "تحتاج متابعة", ca + "يمكنك القيادة بأمان، وافحصها لدى فني خلال أسبوع.", "Needs attention", ce + "Safe to drive; have it checked within a week.")
            pending > 0 || f.any { it.level == 1 } || codes.isNotEmpty() -> ScanVerdict(1, "تحتاج متابعة", ca + "لا شيء عاجل. راقبها وأعد الفحص بعد أيام.", "Needs watching", ce + "Nothing urgent. Keep an eye on it and scan again in a few days.")
            else -> ScanVerdict(0, "السيارة سليمة", "لا أعطال مسجّلة، والقراءات التي أبلغت بها السيارة طبيعية.", "All good", "No stored faults, and what the car reported looks normal.")
        }
    }
}

/** A reading that moved noticeably between two scans. */
data class ReadingChange(val before: PidReading, val after: PidReading)

data class ScanDiff(
    val newCodes: List<String>,
    val goneCodes: List<String>,
    val changes: List<ReadingChange>,
    /** Readiness tests whose state flipped: name and whether they are ready now. */
    val readiness: List<Pair<Monitor, Boolean>>,
) {
    val isEmpty get() = newCodes.isEmpty() && goneCodes.isEmpty() && changes.isEmpty() && readiness.isEmpty()
}

/** What changed from [old] to [new]: codes that appeared or went, health readings that moved, tests that finished. */
fun compareScans(old: ScanData, new: ScanData): ScanDiff {
    fun codes(d: ScanData) = (d.stored + d.pending + d.permanent).toSet()
    val oc = codes(old); val nc = codes(new)
    val changes = mutableListOf<ReadingChange>()
    for (after in new.readings) {
        val before = old.readings.firstOrNull { it.spec.pid == after.spec.pid } ?: continue
        val a = before.value ?: continue
        val b = after.value ?: continue
        val moved = when (after.spec.pid) {
            0x06, 0x07, 0x08, 0x09 -> abs(b - a) >= 3.0
            0x42 -> abs(b - a) >= 0.5
            0x0A, 0x22, 0x23 -> abs(a) > 0 && abs(b - a) / abs(a) >= 0.15
            else -> false
        }
        if (moved) changes += ReadingChange(before, after)
    }
    val oldReady = old.readiness?.monitors?.associate { it.en to it.ready }.orEmpty()
    val flipped = new.readiness?.monitors.orEmpty().filter { oldReady[it.en] != null && oldReady[it.en] != it.ready }.map { it to it.ready }
    return ScanDiff((nc - oc).sorted(), (oc - nc).sorted(), changes, flipped)
}

/** The whole scan as plain text, to keep or to show a mechanic. */
fun scanToText(d: ScanData, timeMs: Long, arabic: Boolean): String = buildString {
    val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(timeMs))
    fun t(ar: String, en: String) = if (arabic) ar else en
    appendLine(t("تقرير فحص السيارة — $date", "Car scan report — $date"))
    d.vin?.let { appendLine("VIN: $it") }
    d.ecuName?.let { appendLine(t("كمبيوتر المحرك: $it", "Engine computer: $it")) }
    d.calibration?.let { appendLine(t("المعايرة: $it", "Calibration: $it")) }
    d.protocol?.let { appendLine(t("البروتوكول: $it", "Protocol: $it")) }
    appendLine()
    appendLine(t("== الملاحظات ==", "== Findings =="))
    for (f in ScanAnalysis.findings(d)) appendLine("- " + f.text(arabic))
    appendLine()
    fun codeBlock(title: String, codes: List<String>) {
        appendLine("== $title ==")
        if (codes.isEmpty()) appendLine(t("لا يوجد", "None"))
        for (c in codes) appendLine("$c  ${DtcInfo.describe(c, arabic) ?: ""}".trimEnd())
        appendLine()
    }
    codeBlock(t("أكواد مخزّنة", "Stored codes"), d.stored)
    codeBlock(t("أكواد معلّقة", "Pending codes"), d.pending)
    codeBlock(t("أكواد دائمة", "Permanent codes"), d.permanent)
    d.readiness?.let { r ->
        appendLine(t("== جاهزية الاختبارات ==", "== Readiness tests =="))
        for (m in r.monitors) appendLine("${m.name(arabic)}: " + if (m.ready) t("جاهز", "ready") else t("لم يكتمل", "not finished"))
        appendLine()
    }
    if (d.freezeCode != null) {
        appendLine(t("== لقطة الحالة (${d.freezeCode}) ==", "== Freeze frame (${d.freezeCode}) =="))
        for (r in d.freeze) appendLine("${r.spec.name(arabic)}: ${r.text(arabic)}")
        appendLine()
    }
    appendLine(t("== القراءات ==", "== Readings =="))
    for (r in d.readings) appendLine("${r.spec.name(arabic)}: ${r.text(arabic)}")
}
