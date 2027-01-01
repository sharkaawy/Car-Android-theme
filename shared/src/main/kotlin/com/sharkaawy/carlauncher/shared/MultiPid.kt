package com.sharkaawy.carlauncher.shared

/**
 * Several standard readings in one request ("010C0D0411": up to six on CAN cars), so a pass over the readings that move
 * with the pedal costs one round trip to the adapter instead of one per reading.
 */
object MultiPid {
    const val MAX = 6

    /** The request for [pids] (at most [MAX]). */
    fun request(pids: List<Int>): String = "01" + pids.joinToString("") { String.format(java.util.Locale.US, "%02X", it) }

    /**
     * Splits the answer [payload] ("41 0C aa bb 0D cc …", the data after the ISO-TP framing) by reading, with each reading's
     * length from [bytes]. Null when the answer is not one the request could have made (the car then takes them one by one).
     */
    fun split(payload: IntArray, bytes: (Int) -> Int?): Map<Int, IntArray>? {
        if (payload.isEmpty() || payload[0] != 0x41) return null
        val out = LinkedHashMap<Int, IntArray>()
        var i = 1
        while (i < payload.size) {
            val pid = payload[i]
            val n = bytes(pid) ?: return null
            if (i + 1 + n > payload.size) return null
            out[pid] = payload.copyOfRange(i + 1, i + 1 + n)
            i += 1 + n
        }
        return out.takeIf { it.isNotEmpty() }
    }
}
