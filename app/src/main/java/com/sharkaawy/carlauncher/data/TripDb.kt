package com.sharkaawy.carlauncher.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

/**
 * The unit's database (SQLite, built into Android: it adds nothing to the app). One table, "trips": the trips of the list (arch = 0) and the
 * archived months (arch = 1) are the same rows, told apart by that column. The routes stay as files (tracks/), named by trip id. The old files
 * (trips.json and trip-archive/) are read once into the table and kept next to it with a ".bak" ending.
 */
class CarDb private constructor(private val ctx: Context) : SQLiteOpenHelper(ctx, "car.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) = createAll(db)

    // Version 2 added the tables after "trips"; every statement is "if not exists", so both a new and an upgraded database end up the same.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = createAll(db)

    private fun createAll(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS trips(id INTEGER PRIMARY KEY, minute INTEGER NOT NULL UNIQUE, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL, km REAL, max_speed REAL, " +
                "moving INTEGER, coolant REAL, rpm REAL, fuel_start REAL, fuel_end REAL, liters REAL, arch INTEGER NOT NULL DEFAULT 0, month TEXT NOT NULL)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS trips_arch_month ON trips(arch, month)")
        db.execSQL("CREATE TABLE IF NOT EXISTS fuel(id INTEGER PRIMARY KEY, date_ms INTEGER NOT NULL, odo REAL, liters REAL, price REAL, full INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS places(id INTEGER PRIMARY KEY, name TEXT NOT NULL, place_query TEXT NOT NULL, auto INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS maintenance(id TEXT PRIMARY KEY, km INTEGER, months INTEGER, last_km REAL, last_ms INTEGER, snooze INTEGER NOT NULL, mod_ms INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS scans(id INTEGER PRIMARY KEY, body TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS transfers(seq INTEGER PRIMARY KEY AUTOINCREMENT, time_ms INTEGER NOT NULL, direction TEXT NOT NULL, name TEXT NOT NULL, bytes INTEGER, peer TEXT, ok INTEGER NOT NULL, note TEXT)")
        db.execSQL("CREATE TABLE IF NOT EXISTS text_overrides(lang TEXT NOT NULL, name TEXT NOT NULL, text TEXT NOT NULL, PRIMARY KEY(lang, name))")
    }

    /** Writes [t] as a row (a trip that starts in the same minute as another one replaces it: they are the same trip). */
    internal fun put(db: SQLiteDatabase, t: Trip, arch: Int) {
        db.insertWithOnConflict("trips", null, ContentValues().apply {
            put("id", t.id); put("minute", t.startMs / 60_000); put("start_ms", t.startMs); put("end_ms", t.endMs); put("km", t.distanceKm.toDouble())
            put("max_speed", t.maxSpeed.toDouble()); put("moving", t.movingSeconds); put("coolant", t.maxCoolant?.toDouble()); put("rpm", t.maxRpm?.toDouble())
            put("fuel_start", t.fuelStart?.toDouble()); put("fuel_end", t.fuelEnd?.toDouble()); put("liters", t.usedLiters.toDouble())
            put("arch", arch); put("month", TripArchive.monthOf(t.startMs))
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    internal fun query(where: String, args: Array<String>?): List<Trip> = readableDatabase.rawQuery("SELECT * FROM trips WHERE $where ORDER BY start_ms DESC", args).use { c ->
        fun f(n: String) = c.getColumnIndexOrThrow(n).let { if (c.isNull(it)) null else c.getFloat(it) }
        val out = ArrayList<Trip>(c.count)
        while (c.moveToNext()) out += Trip(
            id = c.getLong(c.getColumnIndexOrThrow("id")), startMs = c.getLong(c.getColumnIndexOrThrow("start_ms")), endMs = c.getLong(c.getColumnIndexOrThrow("end_ms")),
            distanceKm = f("km") ?: 0f, maxSpeed = f("max_speed") ?: 0f, movingSeconds = c.getInt(c.getColumnIndexOrThrow("moving")),
            maxCoolant = f("coolant"), maxRpm = f("rpm"), fuelStart = f("fuel_start"), fuelEnd = f("fuel_end"), usedLiters = f("liters") ?: 0f,
        )
        out
    }

    internal inline fun inTransaction(block: (SQLiteDatabase) -> Unit): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        return try { block(db); db.setTransactionSuccessful(); true } catch (_: Exception) { false } finally { db.endTransaction() }
    }

    /** Replaces all the rows of [table] with [rows] in one step. */
    internal fun replaceAll(table: String, rows: List<ContentValues>): Boolean = inTransaction { d ->
        d.delete(table, null, null)
        rows.forEach { d.insert(table, null, it) }
    }

    /**
     * Reads the old data files once: each is imported (in one step) and renamed with a ".bak" ending. A file that fails is left alone and is
     * tried again at the next start.
     */
    private fun migrate() {
        val sp = ctx.getSharedPreferences("db", 0)
        fun once(flag: String, run: () -> Boolean) {
            if (sp.getBoolean(flag, false)) return
            if (run()) sp.edit().putBoolean(flag, true).apply()
        }
        fun bak(name: String) { File(ctx.filesDir, name).takeIf { it.exists() }?.renameTo(File(ctx.filesDir, "$name.bak")) }
        once("trips_migrated") {
            val json = File(ctx.filesDir, "trips.json")
            val dir = File(ctx.filesDir, "trip-archive")
            val ok = inTransaction { db ->
                if (json.isFile) TripStore(json).load().forEach { put(db, it, 0) }
                if (dir.isDirectory) TripArchive(ctx).all().forEach { put(db, it, 1) }
            }
            if (ok) { bak("trips.json"); bak("trip-archive") }
            ok
        }
        once("fuel_migrated") { val f = File(ctx.filesDir, "fuel.json"); (!f.isFile || FuelDbStorage(this).save(FileFuelStorage(ctx).load()).also { if (it) bak("fuel.json") }) }
        once("places_migrated") { val f = File(ctx.filesDir, "places.json"); (!f.isFile || PlacesDbStorage(this).save(FilePlacesStorage(ctx).load()).also { if (it) bak("places.json") }) }
        once("maintenance_migrated") { val f = File(ctx.filesDir, "maintenance.json"); (!f.isFile || MaintenanceDbStorage(this).save(FileMaintenanceStorage(ctx).load()).also { if (it) bak("maintenance.json") }) }
        once("scans_migrated") { val f = File(ctx.filesDir, "scans.json"); (!f.isFile || ScanDbStorage(this).save(ScanStore(ctx).load()).also { if (it) bak("scans.json") }) }
        once("transfers_migrated") { val f = File(ctx.filesDir, "transfers.json"); (!f.isFile || TransferDbStore(this).let { st -> val list = com.sharkaawy.carlauncher.shared.FileTransferStore(f).load(); st.save(list); st.load().size == list.size }.also { if (it) bak("transfers.json") }) }
        once("overrides_migrated") { val f = File(ctx.filesDir, StringOverrides.FILE_NAME); (!f.isFile || OverridesDbStorage(this).save(StringOverrides(ctx).load()).also { if (it) bak(StringOverrides.FILE_NAME) }) }
    }

    companion object {
        @Volatile private var instance: CarDb? = null
        fun get(c: Context): CarDb = instance ?: synchronized(this) { instance ?: CarDb(c.applicationContext ?: c).also { it.migrate(); instance = it } }
    }
}

/** The trips of the list, kept in the database ("save" replaces them all in one step, so a stop in the middle leaves the old list). */
class TripDbStore(context: Context) : TripStorage {
    private val db = CarDb.get(context)

    @Synchronized
    override fun load(): List<Trip> = runCatching { db.query("arch = 0", null) }.getOrDefault(emptyList())

    @Synchronized
    override fun save(trips: List<Trip>): Boolean = db.inTransaction { d ->
        d.delete("trips", "arch = 0", null)
        trips.forEach { db.put(d, it, 0) }
    }
}

/** The archived months, in the same table. */
class TripDbArchive(context: Context) : TripArchiveStore {
    private val db = CarDb.get(context)

    @Synchronized
    override fun add(trips: List<Trip>): Boolean = db.inTransaction { d -> trips.forEach { db.put(d, it, 1) } }

    @Synchronized
    override fun months(): List<String> = runCatching {
        db.readableDatabase.rawQuery("SELECT DISTINCT month FROM trips WHERE arch = 1 ORDER BY month DESC", null).use { c -> val l = ArrayList<String>(); while (c.moveToNext()) l += c.getString(0); l }
    }.getOrDefault(emptyList())

    @Synchronized
    override fun load(month: String): List<Trip> = runCatching { db.query("arch = 1 AND month = ?", arrayOf(month)) }.getOrDefault(emptyList())

    @Synchronized
    override fun all(): List<Trip> = runCatching { db.query("arch = 1", null) }.getOrDefault(emptyList())

    @Synchronized
    override fun clear() { runCatching { db.writableDatabase.delete("trips", "arch = 1", null) } }
}
