package com.sharkaawy.carlauncher.obd

/** Check-engine lamp state from PID 01 01. */
data class MilStatus(val on: Boolean, val count: Int)

data class FaultReport(val codes: List<String>, val mil: MilStatus?)

sealed interface FaultsState {
    data object Idle : FaultsState
    data object Busy : FaultsState
    data class Report(val report: FaultReport, val justCleared: Boolean = false) : FaultsState
    data class Failed(val message: String) : FaultsState
}

/** Diagnostic trouble codes: decoding the ELM327's replies to modes 03 (stored codes) and 01 01 (lamp). */
object Dtc {
    /** Two bytes -> "P0133". Top two bits pick P/C/B/U, the next two the first digit, the rest are hex. */
    fun decode(b1: Int, b2: Int): String {
        val letter = "PCBU"[(b1 shr 6) and 3]
        val digit = (b1 shr 4) and 3
        return "$letter$digit${hex(b1 and 15)}${hex(b2 shr 4)}${hex(b2 and 15)}"
    }

    private fun hex(n: Int) = "0123456789ABCDEF"[n and 15]

    /**
     * Parses the reply to `03`.
     *
     * On CAN (ISO 15765) the reply is `43 <count> <code>…`, padded with zeros, and may be split over several
     * frames shown as `009` / `0: …` / `1: …`. On older protocols it is `43` followed by three 2-byte codes,
     * padded with `0000`, one line per frame. Several ECUs may each answer; duplicates are dropped.
     */
    fun parseStored(raw: String, can: Boolean): List<String> {
        val codes = LinkedHashSet<String>()
        for (message in messages(raw)) {
            if (!message.startsWith("43")) continue
            val bytes = message.substring(2).chunked(2).filter { it.length == 2 }.map { it.toInt(16) }
            val body = if (can) {
                val count = bytes.firstOrNull() ?: continue
                bytes.drop(1).chunked(2).filter { it.size == 2 }.take(count)
            } else {
                bytes.chunked(2).filter { it.size == 2 }
            }
            for ((a, b) in body.map { it[0] to it[1] }) {
                if (a == 0 && b == 0) continue
                codes += decode(a, b)
            }
        }
        return codes.toList()
    }

    /** Parses the reply to `01 01`: bit 7 of the first data byte is the lamp, the rest is the code count. */
    fun parseMil(raw: String): MilStatus? {
        val clean = raw.uppercase().filter { !it.isWhitespace() }
        val i = clean.indexOf("4101")
        if (i < 0 || clean.length < i + 6) return null
        val a = clean.substring(i + 4, i + 6).toIntOrNull(16) ?: return null
        return MilStatus(on = a and 0x80 != 0, count = a and 0x7F)
    }

    /** Splits the raw reply into one hex string per ECU message, joining multi-frame ones. */
    private fun messages(raw: String): List<String> {
        val out = mutableListOf<String>()
        var multi: StringBuilder? = null
        fun flush() { multi?.let { out += it.toString() }; multi = null }

        for (line in raw.uppercase().split('\r', '\n')) {
            val l = line.filter { !it.isWhitespace() }
            if (l.isEmpty()) continue
            // "SEARCHING...", "NO DATA", echoed commands with non-hex letters, etc.
            if (l.any { it !in "0123456789ABCDEF:" }) continue
            val indexed = l.length > 2 && l[1] == ':'
            when {
                indexed -> multi?.append(l.substring(2)) ?: run { out += l.substring(2) }
                l.length == 3 -> { flush(); multi = StringBuilder() } // byte-count header of a multi-frame reply
                else -> { flush(); out += l }
            }
        }
        flush()
        return out
    }
}

/** Stored codes plus lamp state in one go. */
fun Elm327.readReport(): FaultReport = FaultReport(readStoredDtcs(), readMil())
