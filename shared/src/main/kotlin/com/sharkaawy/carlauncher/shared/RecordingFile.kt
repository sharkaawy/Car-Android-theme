package com.sharkaawy.carlauncher.shared

/**
 * A drive recording as a file (made on the screen, read back on the owner's phone to find a car's own readings):
 * a first line "# car,<make>,<year>,<profile>,<app version>", then "seconds,rpm,kmh,coolant,gear,<block ids>" and one line per
 * reading (each block as hex bytes), then a blank line and the screen's own notes. The VIN is never in it.
 */
object RecordingFile {
    data class Parsed(val make: String, val year: Int, val profile: String, val app: String, val samples: List<GearboxSample>) {
        val seconds: Long get() = if (samples.size < 2) 0 else (samples.last().ms - samples.first().ms) / 1000
    }

    fun write(samples: List<GearboxSample>, make: String, year: Int, profile: String, app: String, notes: String = ""): String {
        val ids = samples.flatMap { it.blocks.keys }.distinct().sorted()
        val sb = StringBuilder("# car,").append(make.ifEmpty { "unknown" }).append(',').append(year).append(',').append(profile).append(',').append(app).append('\n')
        sb.append("seconds,rpm,kmh,coolant,gear,").append(ids.joinToString(",")).append('\n')
        val t0 = samples.firstOrNull()?.ms ?: 0L
        for (x in samples) {
            sb.append((x.ms - t0) / 1000).append(',').append(x.rpm?.toInt() ?: "").append(',').append(x.kmh?.toInt() ?: "").append(',')
                .append(x.coolant?.toInt() ?: "").append(',').append(x.gear ?: "")
            for (id in ids) sb.append(',').append(x.blocks[id]?.joinToString(" ") { String.format(java.util.Locale.US, "%02X", it) } ?: "")
            sb.append('\n')
        }
        if (notes.isNotBlank()) sb.append('\n').append(notes.trim()).append('\n')
        return sb.toString()
    }

    /** The recording in [text] (also the older files without the "# car" line), or null when it is not one. */
    fun parse(text: String): Parsed? {
        val lines = text.replace("\r", "").lines()
        var i = 0
        var make = "unknown"; var year = 0; var profile = ""; var app = ""
        if (lines.firstOrNull()?.startsWith("# car,") == true) {
            val p = lines[0].split(',')
            make = p.getOrNull(1).orEmpty().ifEmpty { "unknown" }; year = p.getOrNull(2)?.toIntOrNull() ?: 0
            profile = p.getOrNull(3).orEmpty(); app = p.getOrNull(4).orEmpty()
            i = 1
        }
        val head = lines.getOrNull(i)?.split(',') ?: return null
        if (head.size < 5 || head[0] != "seconds" || head[1] != "rpm") return null
        val ids = head.drop(5)
        val out = ArrayList<GearboxSample>()
        for (line in lines.drop(i + 1)) {
            if (line.isBlank()) break
            val c = line.split(',')
            val sec = c[0].toLongOrNull() ?: continue
            val blocks = HashMap<String, IntArray>()
            for ((k, id) in ids.withIndex()) {
                val cell = c.getOrNull(5 + k)?.trim().orEmpty()
                if (cell.isEmpty()) continue
                val bytes = cell.split(' ').mapNotNull { it.toIntOrNull(16) }
                if (bytes.isNotEmpty()) blocks[id] = bytes.toIntArray()
            }
            out += GearboxSample(sec * 1000, c.getOrNull(1)?.toFloatOrNull(), c.getOrNull(2)?.toFloatOrNull(), c.getOrNull(3)?.toFloatOrNull(),
                c.getOrNull(4)?.toIntOrNull(), blocks)
        }
        return if (out.isEmpty()) null else Parsed(make, year, profile, app, out)
    }

    /** What a recording shows, for the owner: the likely meaning of changing bytes, and which standard reading each one follows. */
    data class Analysis(
        val findings: List<GearboxFinder.Finding>,
        val matches: List<BlockMatcher.Match>,
        /** Bytes that change but follow none of the standard readings (where the maker's own readings hide). */
        val unknown: List<String>,
    )

    fun analyse(p: Parsed): Analysis {
        val (m, u) = BlockMatcher.match(p.samples)
        // the gearbox-style search looks at all the computers' blocks, not only the gearbox's
        val f = GearboxFinder.find(p.samples.map { s -> s.copy(blocks = s.blocks.filterKeys { !it.startsWith("P") }) })
        return Analysis(f, m.sortedByDescending { kotlin.math.abs(it.r) }, u)
    }
}
