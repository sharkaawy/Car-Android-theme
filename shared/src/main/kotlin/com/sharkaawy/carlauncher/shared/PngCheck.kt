package com.sharkaawy.carlauncher.shared

/** Looks inside a file to see whether it is a PNG that has a see-through background. No decoding, so it is cheap and exact. */
object PngCheck {
    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    fun isPng(bytes: ByteArray): Boolean = bytes.size > 33 && SIGNATURE.indices.all { bytes[it] == SIGNATURE[it] }

    /**
     * True when the picture can have transparent pixels: a colour type with an alpha channel (grey+alpha, RGBA), or a
     * palette / grey / RGB picture that carries a transparency chunk (tRNS). A normal opaque PNG gives false.
     */
    fun hasTransparency(bytes: ByteArray): Boolean {
        if (!isPng(bytes)) return false
        val colorType = bytes[25].toInt() and 0xFF           // IHDR: 8 signature + 4 length + 4 type + 4 w + 4 h + 1 depth, then colour type
        if (colorType == 4 || colorType == 6) return true
        var pos = 8
        while (pos + 8 <= bytes.size) {
            val length = ((bytes[pos].toInt() and 0xFF) shl 24) or ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or (bytes[pos + 3].toInt() and 0xFF)
            val type = String(bytes, pos + 4, 4, Charsets.ISO_8859_1)
            if (type == "tRNS") return true
            if (type == "IDAT" || type == "IEND" || length < 0) return false   // the data starts: a tRNS chunk must come before it
            pos += 12 + length
        }
        return false
    }

    /** Width and height from the header, or null if it is not a PNG. */
    fun size(bytes: ByteArray): Pair<Int, Int>? {
        if (!isPng(bytes)) return null
        fun int(at: Int) = ((bytes[at].toInt() and 0xFF) shl 24) or ((bytes[at + 1].toInt() and 0xFF) shl 16) or ((bytes[at + 2].toInt() and 0xFF) shl 8) or (bytes[at + 3].toInt() and 0xFF)
        return int(16) to int(20)
    }
}
