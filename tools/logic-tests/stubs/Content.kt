@file:Suppress("unused", "UNUSED_PARAMETER")

package android.content

import java.io.File

interface SharedPreferences {
    fun getString(key: String, def: String?): String?
    fun getInt(key: String, def: Int): Int
    fun getBoolean(key: String, def: Boolean): Boolean
    fun getFloat(key: String, def: Float): Float
    fun getLong(key: String, def: Long): Long
    fun edit(): Editor
    val all: Map<String, *>

    interface Editor {
        fun clear(): Editor
        fun commit(): Boolean
        fun putString(key: String, v: String?): Editor
        fun putInt(key: String, v: Int): Editor
        fun putBoolean(key: String, v: Boolean): Editor
        fun putFloat(key: String, v: Float): Editor
        fun putLong(key: String, v: Long): Editor
        fun apply()
    }
}

class MemoryPrefs : SharedPreferences {
    val map = mutableMapOf<String, Any?>()
    override fun getString(key: String, def: String?) = map[key] as String? ?: def
    override fun getInt(key: String, def: Int) = map[key] as Int? ?: def
    override fun getBoolean(key: String, def: Boolean) = map[key] as Boolean? ?: def
    override fun getFloat(key: String, def: Float) = map[key] as Float? ?: def
    override fun getLong(key: String, def: Long) = map[key] as Long? ?: def
    override val all: Map<String, *> get() = map.filterValues { it != null }
    override fun edit() = object : SharedPreferences.Editor {
        override fun putString(key: String, v: String?) = apply { map[key] = v }
        override fun putInt(key: String, v: Int) = apply { map[key] = v }
        override fun putBoolean(key: String, v: Boolean) = apply { map[key] = v }
        override fun putFloat(key: String, v: Float) = apply { map[key] = v }
        override fun putLong(key: String, v: Long) = apply { map[key] = v }
        override fun clear() = apply { map.clear() }
        override fun commit() = true
        override fun apply() {}
    }
}

open class Context(val filesDir: File, private val prefs: SharedPreferences = MemoryPrefs()) {
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs
    companion object { const val MODE_PRIVATE = 0 }
}
