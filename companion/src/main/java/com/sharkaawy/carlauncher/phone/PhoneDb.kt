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
class PhoneDb private constructor(private val ctx: Context) : SQLiteOpenHelper(ctx, "car.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE trips(start TEXT PRIMARY KEY, end_ TEXT NOT NULL, minutes INTEGER, km REAL, avg INTEGER, max INTEGER, cool INTEGER, rpm INTEGER, " +
                "l100 REAL, liters REAL, eco INTEGER, brakes INTEGER, accels INTEGER)",
        )
        db.execSQL("CREATE TABLE entries(id TEXT PRIMARY KEY, ts INTEGER NOT NULL, cat TEXT NOT NULL, amount REAL, odo INTEGER, liters REAL, note TEXT, photo TEXT, war INTEGER)")
        db.execSQL("CREATE INDEX entries_ts ON entries(ts)")
        db.execSQL("CREATE TABLE docs(id TEXT PRIMARY KEY, kind TEXT NOT NULL, title TEXT, expiry INTEGER NOT NULL, photo TEXT, remind INTEGER)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { }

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

    fun trips(): List<PhoneTrip> = readableDatabase.rawQuery("SELECT * FROM trips ORDER BY start DESC", null).use { c ->
        val out = ArrayList<PhoneTrip>(c.count)
        while (c.moveToNext()) out += PhoneTrip(
            c.str("start")!!, c.str("end_")!!, c.int("minutes") ?: 0, (c.dbl("km") ?: 0.0).toFloat(), c.int("avg") ?: 0, c.int("max") ?: 0, c.int("cool"), c.int("rpm"),
            c.dbl("l100")?.toFloat(), c.dbl("liters")?.toFloat(), c.int("eco"), c.int("brakes"), c.int("accels"),
        )
        out
    }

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

    /** Reads the old files once, then renames them (".bak"). If anything fails the files are left alone and it is tried again at the next start. */
    private fun migrate() {
        val sp = ctx.getSharedPreferences("db", 0)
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
