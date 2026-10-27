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
    fun findings(d: ScanData): List<Finding> {
        val out = mutableListOf<Finding>()
        if (d.mil?.on == true) {
            out += Finding(2, "لمبة فحص المحرك شغّالة (${d.stored.size} كود مخزّن).", "The check-engine light is on (${d.stored.size} stored code(s)).")
        }
        if (d.stored.isNotEmpty()) out += Finding(2, "أكواد مخزّنة: ${d.stored.joinToString()}", "Stored codes: ${d.stored.joinToString()}")
        if (d.pending.isNotEmpty()) out += Finding(1, "أكواد معلّقة (ظهرت ولسه ما اتأكدتش): ${d.pending.joinToString()}", "Pending codes (seen, not yet confirmed): ${d.pending.joinToString()}")
        if (d.permanent.isNotEmpty()) out += Finding(1, "أكواد دائمة: ${d.permanent.joinToString()} — بتتمسح لوحدها بعد ما العطل يتصلّح وتتم السواقة.", "Permanent codes: ${d.permanent.joinToString()} — they clear by themselves after the repair and some driving.")

        // Fuel trim: the computer adds or removes fuel to hold the mixture right. Far from zero = something it cannot compensate.
        for ((pid, arName, enName) in listOf(Triple(0x07, "تصحيح الوقود الطويل (صف 1)", "Long-term fuel trim (bank 1)"), Triple(0x09, "تصحيح الوقود الطويل (صف 2)", "Long-term fuel trim (bank 2)"))) {
            val v = d.value(pid) ?: continue
            val level = when { abs(v) >= 25 -> 2; abs(v) >= 15 -> 1; else -> 0 }
            if (level > 0) {
                val lean = v > 0
                out += Finding(
                    level,
                    "$arName: ${f1(v)}% — " + if (lean) "الخليط فقير: افحص تسريب هواء بعد حساس MAF أو ضغط الوقود الضعيف أو المحقّنات." else "الخليط غني: افحص الفلتر، الحساسات، أو المحقّنات اللي بتسرّب.",
                    "$enName: ${f1(v)}% — " + if (lean) "mixture lean: look for an air leak after the MAF, low fuel pressure or weak injectors." else "mixture rich: look at the air filter, sensors or leaking injectors.",
                )
            }
        }
        val stft = d.value(0x06)
        if (stft != null && abs(stft) >= 25) {
            out += Finding(1, "تصحيح الوقود القصير ${f1(stft)}% بعيد عن الصفر.", "Short-term fuel trim ${f1(stft)}% is far from zero.")
        }

        // Charging: with the engine running the alternator should push ~13.5–14.7 V.
        val rpm = d.value(0x0C)
        val volts = d.value(0x42) ?: d.adapterVolts?.filter { it.isDigit() || it == '.' }?.toDoubleOrNull()
        if (volts != null) {
            val running = (rpm ?: 0.0) >= 500
            val text = f1(volts)
            when {
                running && volts < 12.4 -> out += Finding(2, "الشحن ضعيف جدًا: $text فولت والمحرك شغّال — الدينامو أو السيور أو البطارية.", "Charging very weak: $text V with the engine running — alternator, belt or battery.")
                running && volts < 13.0 -> out += Finding(1, "الشحن أقل من الطبيعي: $text فولت والمحرك شغّال (الطبيعي 13.5–14.7).", "Charging a little low: $text V with the engine running (normal 13.5–14.7).")
                running && volts > 15.0 -> out += Finding(1, "جهد الشحن عالي: $text فولت — منظّم الدينامو.", "Charging voltage high: $text V — voltage regulator.")
                !running && volts < 11.6 -> out += Finding(2, "البطارية ضعيفة: $text فولت والمحرك واقف.", "Battery weak: $text V with the engine off.")
                !running && volts < 12.2 -> out += Finding(1, "البطارية نصف مشحونة: $text فولت والمحرك واقف.", "Battery half charged: $text V with the engine off.")
            }
        }

        d.value(0x05)?.let { c ->
            if (c >= 105) out += Finding(2, "حرارة المحرك عالية جدًا: ${c.toInt()}°.", "Engine temperature very high: ${c.toInt()}°.")
            else if (c in 1.0..60.0 && (d.value(0x1F) ?: 0.0) > 900) out += Finding(1, "المحرك مش بيسخّن رغم تشغيله من فترة (${c.toInt()}°) — ثرموستات عالق مفتوح غالبًا.", "The engine is not warming up after a long run (${c.toInt()}°) — thermostat probably stuck open.")
        }
        val cats = listOf(0x3C, 0x3D, 0x3E, 0x3F).mapNotNull { d.value(it) }
        if (cats.any { it >= 950 }) out += Finding(1, "حرارة الرافد الحفاز عالية (${cats.max().toInt()}°) — احتراق خاطئ أو خليط غني.", "Catalyst temperature high (${cats.max().toInt()}°) — misfire or rich mixture.")

        val notReady = d.readiness?.monitors?.filter { !it.ready }.orEmpty()
        if (notReady.isNotEmpty()) {
            val sinceClear = d.value(0x31)
            if (sinceClear != null && sinceClear >= 400) {
                out += Finding(1, "اختبارات العادم دي لسه ما اكتملتش رغم ${sinceClear.toInt()} كم من آخر مسح: ${notReady.joinToString { it.ar }}.", "These emissions tests are still not finished after ${sinceClear.toInt()} km since the last clearing: ${notReady.joinToString { it.en }}.")
            } else {
                out += Finding(0, "${notReady.size} اختبار عادم لسه ما اكتملش (طبيعي بعد مسح الأعطال أو فصل البطارية).", "${notReady.size} emissions test(s) not finished yet (normal after clearing codes or a battery disconnect).")
            }
        }
        if (out.none { it.level > 0 }) {
            out.add(0, Finding(0, "ما فيش ملاحظات مقلقة في اللي السيارة بلّغت بيه.", "Nothing worrying in what the car reported."))
        }
        return out.sortedByDescending { it.level }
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
