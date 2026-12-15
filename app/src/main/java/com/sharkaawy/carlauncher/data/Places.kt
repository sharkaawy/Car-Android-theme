package com.sharkaawy.carlauncher.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** A destination: [query] is either an address / place name or "lat,lng". */
data class SavedPlace(
    val id: Long,
    val name: String,
    val query: String,
    /** The one automatically remembered "where I parked" spot; replaced each time, never edited by hand. */
    val auto: Boolean = false,
)

private val COORDINATES = Regex("""^\s*-?\d{1,3}(\.\d+)?\s*,\s*-?\d{1,3}(\.\d+)?\s*$""")

fun isCoordinates(query: String): Boolean = COORDINATES.matches(query)

/** The position of a place saved from GPS ("lat,lng"); null for places saved as an address. */
fun SavedPlace.geoPoint(): GeoPoint? {
    if (!isCoordinates(query)) return null
    val (lat, lng) = query.split(",").map { it.trim().toDoubleOrNull() ?: return null }
    return GeoPoint(lat, lng)
}

/** Always uses '.' and Latin digits, whatever the device language is — Maps would not parse "٣٠٫٠٤". */
fun formatCoordinates(lat: Double, lng: Double): String = String.format(Locale.US, "%.6f,%.6f", lat, lng)

/** Where the saved places are kept: a JSON file ([FilePlacesStorage], used by tests) or the database. */
interface PlacesStorage {
    fun load(): List<SavedPlace>
    fun save(places: List<SavedPlace>): Boolean
}

class FilePlacesStorage(context: Context) : PlacesStorage {
    private val file = File(context.filesDir, "places.json")
    override fun load(): List<SavedPlace> = runCatching { decode(file.readText()) }.getOrDefault(emptyList())
    override fun save(places: List<SavedPlace>): Boolean = runCatching { file.writeText(encode(places)) }.isSuccess

    companion object {
        fun decode(text: String): List<SavedPlace> = runCatching {
            val arr = JSONArray(text)
            List(arr.length()) {
                val o = arr.getJSONObject(it)
                SavedPlace(o.getLong("id"), o.getString("name"), o.getString("query"), o.optBoolean("auto", false))
            }
        }.getOrDefault(emptyList())

        fun encode(places: List<SavedPlace>): String =
            JSONArray(places.map { JSONObject().put("id", it.id).put("name", it.name).put("query", it.query).put("auto", it.auto) }).toString()
    }
}

class PlacesRepository(private val storage: PlacesStorage) {
    constructor(context: Context) : this(FilePlacesStorage(context))
    private val _places = MutableStateFlow(storage.load())
    val places: StateFlow<List<SavedPlace>> = _places.asStateFlow()

    @Synchronized
    fun add(name: String, query: String, auto: Boolean = false) {
        val id = (_places.value.maxOfOrNull { it.id } ?: 0L) + 1
        _places.value = _places.value + SavedPlace(id, name.trim(), query.trim(), auto)
        save()
    }

    /** Replaces the previous automatic parking spot (manual places are untouched). */
    @Synchronized
    fun setParked(name: String, query: String) {
        _places.value = _places.value.filterNot { it.auto }
        add(name, query, auto = true)
    }

    @Synchronized
    fun remove(id: Long) {
        _places.value = _places.value.filter { it.id != id }
        save()
    }

    private fun save() = storage.save(_places.value)
}
