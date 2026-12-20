package com.sharkaawy.carlauncher.phone

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.sharkaawy.carlauncher.shared.GData
import com.sharkaawy.carlauncher.shared.GDoc
import com.sharkaawy.carlauncher.shared.GEntry
import com.sharkaawy.carlauncher.shared.Garage
import com.sharkaawy.carlauncher.shared.PhoneTrip
import com.sharkaawy.carlauncher.shared.TripsCsv
import java.io.File

/**
 * The phone's own database (SQLite, part of Android: nothing to add to the app): every trip the phone has seen, and the car log (expenses and
 * documents). A write is atomic, so a crash or a full disk in the middle never leaves a half-written file. Pictures stay as files; the rows
 * hold their names. The old files (trips.csv, garage.json) are read once into the tables and kept next to them with a ".bak" ending.
 */
class PhoneDb private constructor(private val ctx: Context) : SQLiteOpenHelper(ctx, "car.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) = createAll(db)

    // Version 3 added the routes and the fuel entries waiting for the unit. Version 2 added the service list, the music queue and the transfer log; every statement is "if not exists", so a new and an upgraded database end up the same.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = createAll(db)

    private fun createAll(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS maint(id TEXT PRIMARY KEY, km INTEGER, months INTEGER, last_km REAL, last_ms INTEGER, snooze INTEGER NOT NULL, mod_ms INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS routes(start TEXT PRIMARY KEY, pts TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS fuel_sync(id INTEGER PRIMARY KEY AUTOINCREMENT, body TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS music_sets(song_id TEXT NOT NULL, kind TEXT NOT NULL, PRIMARY KEY(song_id, kind))")
        db.execSQL("CREATE TABLE IF NOT EXISTS transfers(seq INTEGER PRIMARY KEY AUTOINCREMENT, time_ms INTEGER NOT NULL, direction TEXT NOT NULL, name TEXT NOT NULL, bytes INTEGER, peer TEXT, ok INTEGER NOT NULL, note TEXT)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS trips(start TEXT PRIMARY KEY, end_ TEXT NOT NULL, minutes INTEGER, km REAL, avg INTEGER, max INTEGER, cool INTEGER, rpm INTEGER, " +
                "l100 REAL, liters REAL, eco INTEGER, brakes INTEGER, accels INTEGER)",
        )
        db.execSQL("CREATE TABLE IF NOT EXISTS entries(id TEXT PRIMARY KEY, ts INTEGER NOT NULL, cat TEXT NOT NULL, amount REAL, odo INTEGER, liters REAL, note TEXT, photo TEXT, war INTEGER)")
        db.execSQL("CREATE INDEX IF NOT EXISTS entries_ts ON entries(ts)")
        db.execSQL("CREATE TABLE IF NOT EXISTS docs(id TEXT PRIMARY KEY, kind TEXT NOT NULL, title TEXT, expiry INTEGER NOT NULL, photo TEXT, remind INTEGER)")
    }

    // ---- trips ----
    /** Adds the trips, replacing one that starts at the same minute (the newer copy may have more details). Nothing is ever deleted. */
    fun putTrips(list: List<PhoneTrip>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (t in list) {
                db.insertWithOnConflict("trips", null, ContentValues().apply {
                    put("start", t.start); put("end_", t.end); put("minutes", t.minutes); put("km", t.km.toDouble()); put("avg", t.avgKmh); put("max", t.maxKmh)
                    put("cool", t.maxCoolantC); put("rpm", t.maxRpm); put("l100", t.lPer100?.toDouble()); put("liters", t.liters?.toDouble())
                    put("eco", t.ecoScore); put("brakes", t.hardBrakes); put("accels", t.hardAccels)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    /** Removes the trips that start at [starts] (pieces the unit joined into one trip), with their routes. */
    fun deleteTrips(starts: List<String>) {
        if (starts.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (st in starts) { db.delete("trips", "start = ?", arrayOf(st)); db.delete("routes", "start = ?", arrayOf(st)) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun deleteRoutes(starts: List<String>) {
        if (starts.isEmpty()) return
        val db = writableDatabase
        for (st in starts) db.delete("routes", "start = ?", arrayOf(st))
    }

    fun trips(): List<PhoneTrip> = readableDatabase.rawQuery("SELECT * FROM trips ORDER BY start DESC", null).use { c ->
        val out = ArrayList<PhoneTrip>(c.count)
        while (c.moveToNext()) out += PhoneTrip(
            c.str("start")!!, c.str("end_")!!, c.int("minutes") ?: 0, (c.dbl("km") ?: 0.0).toFloat(), c.int("avg") ?: 0, c.int("max") ?: 0, c.int("cool"), c.int("rpm"),
            c.dbl("l100")?.toFloat(), c.dbl("liters")?.toFloat(), c.int("eco"), c.int("brakes"), c.int("accels"),
        )
        out
    }

    // ---- the routes of the trips: kept so a trip opens on the map without the screen ("" = the unit has no route for it) ----
    fun route(start: String): String? = readableDatabase.rawQuery("SELECT pts FROM routes WHERE start = ?", arrayOf(start)).use { if (it.moveToFirst()) it.getString(0) else null }

    fun putRoute(start: String, pts: String) {
        writableDatabase.insertWithOnConflict("routes", null, ContentValues().apply { put("start", start); put("pts", pts) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** The newest [limit] trips (not shorter than 0.2 km) that have no stored route yet. */
    fun tripsWithoutRoute(limit: Int): List<String> = readableDatabase.rawQuery(
        "SELECT start FROM trips WHERE km >= 0.2 AND start NOT IN (SELECT start FROM routes) ORDER BY start DESC LIMIT ?", arrayOf(limit.toString()),
    ).use { c -> val l = ArrayList<String>(); while (c.moveToNext()) l += c.getString(0); l }

    // ---- fuel entries from the car log that the unit has not received yet ----
    fun queueFuel(body: String) { writableDatabase.insert("fuel_sync", null, ContentValues().apply { put("body", body) }) }

    fun queuedFuel(): List<Pair<Long, String>> = readableDatabase.rawQuery("SELECT id, body FROM fuel_sync ORDER BY id", null).use { c ->
        val l = ArrayList<Pair<Long, String>>(); while (c.moveToNext()) l += c.getLong(0) to c.getString(1); l
    }

    fun unqueueFuel(id: Long) { writableDatabase.delete("fuel_sync", "id=?", arrayOf(id.toString())) }

    // ---- the car log ----
    fun garage(): GData {
        val db = readableDatabase
        val es = db.rawQuery("SELECT * FROM entries ORDER BY ts DESC", null).use { c ->
            val l = ArrayList<GEntry>()
            while (c.moveToNext()) l += GEntry(c.str("id")!!, c.lng("ts") ?: 0L, c.str("cat") ?: "other", c.dbl("amount") ?: 0.0, c.int("odo"), c.dbl("liters"), c.str("note") ?: "", c.str("photo"), c.lng("war"))
            l
        }
        val ds = db.rawQuery("SELECT * FROM docs ORDER BY expiry ASC", null).use { c ->
            val l = ArrayList<GDoc>()
            while (c.moveToNext()) l += GDoc(c.str("id")!!, c.str("kind") ?: "other", c.str("title") ?: "", c.lng("expiry") ?: 0L, c.str("photo"), c.int("remind") ?: 30)
            l
        }
        return GData(es, ds)
    }

    fun put(e: GEntry) {
        writableDatabase.insertWithOnConflict("entries", null, ContentValues().apply {
            put("id", e.id); put("ts", e.ts); put("cat", e.cat); put("amount", e.amount); put("odo", e.odo); put("liters", e.liters)
            put("note", e.note); put("photo", e.photo); put("war", e.warrantyEnd)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteEntry(id: String) { writableDatabase.delete("entries", "id=?", arrayOf(id)) }

    fun put(d: GDoc) {
        writableDatabase.insertWithOnConflict("docs", null, ContentValues().apply {
            put("id", d.id); put("kind", d.kind); put("title", d.title); put("expiry", d.expiry); put("photo", d.photo); put("remind", d.remindDays)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteDoc(id: String) { writableDatabase.delete("docs", "id=?", arrayOf(id)) }

    // ---- the service list (the odometer reading stays in the preferences with the other single values) ----
    fun maint(): List<com.sharkaawy.carlauncher.shared.MaintRow> = readableDatabase.rawQuery("SELECT id, km, months, last_km, last_ms, snooze, mod_ms FROM maint", null).use { c ->
        val l = ArrayList<com.sharkaawy.carlauncher.shared.MaintRow>()
        while (c.moveToNext()) l += com.sharkaawy.carlauncher.shared.MaintRow(c.getString(0), c.int("km"), c.int("months"), c.dbl("last_km"), c.lng("last_ms"), c.getLong(5), c.getLong(6))
        l
    }

    fun putMaint(rows: List<com.sharkaawy.carlauncher.shared.MaintRow>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("maint", null, null)
            for (r in rows) db.insert("maint", null, ContentValues().apply {
                put("id", r.id); put("km", r.km); put("months", r.months); put("last_km", r.lastKm); put("last_ms", r.lastMs); put("snooze", r.snoozedUntilMs); put("mod_ms", r.mod)
            })
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    // ---- the music queue: songs waiting to be sent to the screen ("queued") and songs already sent ("sent") ----
    fun musicSet(kind: String): Set<String> = readableDatabase.rawQuery("SELECT song_id FROM music_sets WHERE kind = ?", arrayOf(kind)).use { c ->
        val s = HashSet<String>(); while (c.moveToNext()) s += c.getString(0); s
    }

    fun putMusicSets(queued: Set<String>, sent: Set<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("music_sets", null, null)
            for (id in queued) db.insert("music_sets", null, ContentValues().apply { put("song_id", id); put("kind", "queued") })
            for (id in sent) db.insert("music_sets", null, ContentValues().apply { put("song_id", id); put("kind", "sent") })
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    /** Reads the old files once, then renames them (".bak"). If anything fails the files are left alone and it is tried again at the next start. */
    private fun migrate() {
        val sp = ctx.getSharedPreferences("db", 0)
        migratePrefs(sp)
        if (sp.getBoolean("migrated", false)) return
        try {
            val csv = File(ctx.filesDir, "trips.csv")
            if (csv.isFile) putTrips(TripsCsv.parse(csv.readText()))
            val json = File(ctx.filesDir, "garage.json")
            if (json.isFile) {
                val g = Garage.parse(json.readText())
                val db = writableDatabase
                db.beginTransaction()
                try { g.entries.forEach { put(it) }; g.docs.forEach { put(it) }; db.setTransactionSuccessful() } finally { db.endTransaction() }
            }
            csv.takeIf { it.isFile }?.renameTo(File(ctx.filesDir, "trips.csv.bak"))
            json.takeIf { it.isFile }?.renameTo(File(ctx.filesDir, "garage.json.bak"))
            sp.edit().putBoolean("migrated", true).apply()
        } catch (_: Exception) { }
    }

    /** The service list and the music queue used to sit in the preferences: moved once into their tables. */
    private fun migratePrefs(sp: android.content.SharedPreferences) {
        if (!sp.getBoolean("maint_migrated", false)) runCatching {
            val m = ctx.getSharedPreferences("maint", 0)
            val saved = com.sharkaawy.carlauncher.shared.MaintSync.parse(org.json.JSONArray(m.getString("items", "[]")))
            if (saved.isNotEmpty()) putMaint(saved)
            m.edit().remove("items").apply()
            sp.edit().putBoolean("maint_migrated", true).apply()
        }
        if (!sp.getBoolean("music_migrated", false)) runCatching {
            val m = ctx.getSharedPreferences("music", 0)
            val q = m.getStringSet("queued", emptySet()).orEmpty(); val s = m.getStringSet("sent", emptySet()).orEmpty()
            if (q.isNotEmpty() || s.isNotEmpty()) putMusicSets(q, s)
            m.edit().remove("queued").remove("sent").apply()
            sp.edit().putBoolean("music_migrated", true).apply()
        }
        if (!sp.getBoolean("transfers_migrated", false)) runCatching {
            val f = File(ctx.filesDir, "transfers.json")
            if (f.isFile) {
                val list = com.sharkaawy.carlauncher.shared.FileTransferStore(f).load()
                TransferDbStore(this).save(list)
                f.renameTo(File(ctx.filesDir, "transfers.json.bak"))
            }
            sp.edit().putBoolean("transfers_migrated", true).apply()
        }
    }

    companion object {
        @Volatile private var instance: PhoneDb? = null

        /** The one database of the app (also used by the daily reminder, which can run with no screen open). */
        fun get(c: Context): PhoneDb = instance ?: synchronized(this) {
            instance ?: PhoneDb(c.applicationContext).also { it.migrate(); instance = it }
        }
    }
}

private fun Cursor.col(n: String) = getColumnIndexOrThrow(n)
private fun Cursor.str(n: String): String? = col(n).let { if (isNull(it)) null else getString(it) }
private fun Cursor.int(n: String): Int? = col(n).let { if (isNull(it)) null else getInt(it) }
private fun Cursor.lng(n: String): Long? = col(n).let { if (isNull(it)) null else getLong(it) }
private fun Cursor.dbl(n: String): Double? = col(n).let { if (isNull(it)) null else getDouble(it) }

/** The log of files exchanged with the unit: one row per transfer, in the order the log gives (newest first). */
class TransferDbStore(private val db: PhoneDb) : com.sharkaawy.carlauncher.shared.TransferStore {
    override fun load(): List<com.sharkaawy.carlauncher.shared.TransferEntry> = runCatching {
        db.readableDatabase.rawQuery("SELECT time_ms, direction, name, bytes, peer, ok, note FROM transfers ORDER BY seq", null).use { c ->
            val l = ArrayList<com.sharkaawy.carlauncher.shared.TransferEntry>()
            while (c.moveToNext()) l += com.sharkaawy.carlauncher.shared.TransferEntry(
                c.getLong(0), runCatching { com.sharkaawy.carlauncher.shared.Direction.valueOf(c.getString(1)) }.getOrDefault(com.sharkaawy.carlauncher.shared.Direction.RECEIVED),
                c.getString(2), c.getLong(3), c.getString(4) ?: "", c.getInt(5) != 0, c.getString(6) ?: "",
            )
            l
        }
    }.getOrDefault(emptyList())

    override fun save(list: List<com.sharkaawy.carlauncher.shared.TransferEntry>) {
        val d = db.writableDatabase
        d.beginTransaction()
        try {
            d.delete("transfers", null, null)
            for (it in list) d.insert("transfers", null, ContentValues().apply {
                put("time_ms", it.timeMs); put("direction", it.direction.name); put("name", it.name); put("bytes", it.bytes); put("peer", it.peer); put("ok", if (it.ok) 1 else 0); put("note", it.note)
            })
            d.setTransactionSuccessful()
        } finally { d.endTransaction() }
    }

    override fun clear() { runCatching { db.writableDatabase.delete("transfers", null, null) } }
}
