package com.sharkaawy.carlauncher.data

import android.content.ContentValues
import android.content.Context
import org.json.JSONObject

/*
 * The database versions of the stores (tables in car.db, see CarDb). Each has the same small interface as its file version, and "save" replaces
 * the whole table in one step: these lists are short (a few hundred rows at most), so that is simple, and a stop in the middle changes nothing.
 * The routes of the trips are the only data left as files (tracks/), and the settings stay in the Android preferences.
 */

class FuelDbStorage(private val db: CarDb) : FuelStorage {
    constructor(context: Context) : this(CarDb.get(context))

    @Synchronized
    override fun load(): List<FuelEntry> = runCatching {
        db.readableDatabase.rawQuery("SELECT id, date_ms, odo, liters, price, full FROM fuel ORDER BY id", null).use { c ->
            val l = ArrayList<FuelEntry>()
            while (c.moveToNext()) l += FuelEntry(c.getLong(0), c.getLong(1), c.getDouble(2), c.getFloat(3), if (c.isNull(4)) null else c.getFloat(4), c.getInt(5) != 0)
            l
        }
    }.getOrDefault(emptyList())

    @Synchronized
    override fun save(entries: List<FuelEntry>): Boolean = db.replaceAll("fuel", entries.map {
        ContentValues().apply {
            put("id", it.id); put("date_ms", it.dateMs); put("odo", it.odometerKm); put("liters", it.liters.toDouble())
            put("price", it.pricePerLiter?.toDouble()); put("full", if (it.full) 1 else 0)
        }
    })
}

class PlacesDbStorage(private val db: CarDb) : PlacesStorage {
    constructor(context: Context) : this(CarDb.get(context))

    @Synchronized
    override fun load(): List<SavedPlace> = runCatching {
        db.readableDatabase.rawQuery("SELECT id, name, place_query, auto FROM places ORDER BY id", null).use { c ->
            val l = ArrayList<SavedPlace>()
            while (c.moveToNext()) l += SavedPlace(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3) != 0)
            l
        }
    }.getOrDefault(emptyList())

    @Synchronized
    override fun save(places: List<SavedPlace>): Boolean = db.replaceAll("places", places.map {
        ContentValues().apply { put("id", it.id); put("name", it.name); put("place_query", it.query); put("auto", if (it.auto) 1 else 0) }
    })
}

class MaintenanceDbStorage(private val db: CarDb) : MaintenanceStorage {
    constructor(context: Context) : this(CarDb.get(context))

    @Synchronized
    override fun load(): List<MaintenanceItem> = runCatching {
        db.readableDatabase.rawQuery("SELECT id, km, months, last_km, last_ms, snooze, mod_ms FROM maintenance", null).use { c ->
            val l = ArrayList<MaintenanceItem>()
            while (c.moveToNext()) l += MaintenanceItem(
                c.getString(0), if (c.isNull(1)) null else c.getInt(1), if (c.isNull(2)) null else c.getInt(2),
                if (c.isNull(3)) null else c.getDouble(3), if (c.isNull(4)) null else c.getLong(4), c.getLong(5), c.getLong(6),
            )
            l
        }
    }.getOrDefault(emptyList())

    @Synchronized
    override fun save(items: List<MaintenanceItem>): Boolean = db.replaceAll("maintenance", items.map {
        ContentValues().apply {
            put("id", it.id); put("km", it.intervalKm); put("months", it.intervalMonths); put("last_km", it.lastKm); put("last_ms", it.lastMs)
            put("snooze", it.snoozedUntilMs); put("mod_ms", it.modMs)
        }
    })
}

/** The scan history: a scan is a nested document (readings, codes, readiness), so each row holds its id and the scan as JSON. */
class ScanDbStorage(private val db: CarDb) : ScanStorage {
    constructor(context: Context) : this(CarDb.get(context))

    @Synchronized
    override fun load(): List<SavedScan> = runCatching {
        db.readableDatabase.rawQuery("SELECT body FROM scans ORDER BY id DESC", null).use { c ->
            val l = ArrayList<SavedScan>()
            while (c.moveToNext()) runCatching { ScanStore.fromJson(JSONObject(c.getString(0))) }.getOrNull()?.let { l += it }
            l
        }
    }.getOrDefault(emptyList())

    @Synchronized
    override fun save(scans: List<SavedScan>): Boolean = db.replaceAll("scans", scans.take(ScanStore.MAX).map {
        ContentValues().apply { put("id", it.id); put("body", ScanStore.toJson(it).toString()) }
    })
}

/** The words the user changed: one row for each language and string name. */
class OverridesDbStorage(private val db: CarDb) : OverridesStorage {
    constructor(context: Context) : this(CarDb.get(context))

    @Synchronized
    override fun load(): Map<String, Map<String, String>> = runCatching {
        db.readableDatabase.rawQuery("SELECT lang, name, text FROM text_overrides", null).use { c ->
            val m = HashMap<String, HashMap<String, String>>()
            while (c.moveToNext()) m.getOrPut(c.getString(0)) { HashMap() }[c.getString(1)] = c.getString(2)
            m as Map<String, Map<String, String>>
        }
    }.getOrDefault(emptyMap())

    @Synchronized
    override fun save(all: Map<String, Map<String, String>>): Boolean = db.replaceAll("text_overrides", all.flatMap { (lang, texts) ->
        texts.map { (name, text) -> ContentValues().apply { put("lang", lang); put("name", name); put("text", text) } }
    })
}

/** The log of files exchanged with phones: one row per transfer; "save" keeps the order the log gives (newest first). */
class TransferDbStore(private val db: CarDb) : com.sharkaawy.carlauncher.shared.TransferStore {
    constructor(context: Context) : this(CarDb.get(context))

    @Synchronized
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

    @Synchronized
    override fun save(list: List<com.sharkaawy.carlauncher.shared.TransferEntry>) {
        db.replaceAll("transfers", list.map {
            ContentValues().apply { put("time_ms", it.timeMs); put("direction", it.direction.name); put("name", it.name); put("bytes", it.bytes); put("peer", it.peer); put("ok", if (it.ok) 1 else 0); put("note", it.note) }
        })
    }

    @Synchronized
    override fun clear() { runCatching { db.writableDatabase.delete("transfers", null, null) } }
}
