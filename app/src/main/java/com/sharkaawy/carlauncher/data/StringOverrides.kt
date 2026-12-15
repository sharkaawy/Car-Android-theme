package com.sharkaawy.carlauncher.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Words of the app the user has changed, per language ("ar" / "en"), keyed by the string's name in strings.xml.
 * They sit in one small JSON file next to the other data (and go into the backup with it).
 */
interface OverridesStorage {
    fun load(): Map<String, Map<String, String>>
    fun save(all: Map<String, Map<String, String>>): Boolean
}

/** The plain-file version (used by tests, and to read what older versions wrote); the app itself keeps these in the database. */
class StringOverrides(context: Context) : OverridesStorage {
    private val file = File(context.filesDir, FILE_NAME)

    @Synchronized
    override fun load(): Map<String, Map<String, String>> = runCatching { decode(file.readText()) }.getOrDefault(emptyMap())

    @Synchronized
    override fun save(all: Map<String, Map<String, String>>): Boolean {
        val text = encode(all)
        return runCatching { if (text == null) file.delete() else file.writeText(text) }.isSuccess
    }

    companion object {
        const val FILE_NAME = "strings_override.json"

        fun decode(text: String): Map<String, Map<String, String>> = runCatching {
            val root = JSONObject(text)
            root.keys().asSequence().associateWith { lang ->
                val o = root.getJSONObject(lang)
                o.keys().asSequence().associateWith { o.getString(it) }
            }
        }.getOrDefault(emptyMap())

        /** The JSON text, or null when there is nothing to keep. */
        fun encode(all: Map<String, Map<String, String>>): String? {
            val root = JSONObject()
            for ((lang, texts) in all) if (texts.isNotEmpty()) root.put(lang, JSONObject(texts))
            return if (root.length() == 0) null else root.toString()
        }
    }
}

/** What makes a replacement text safe to use in place of the original. */
object TextRules {
    private val PLACEHOLDER = Regex("%(\\d+\\$)?[-#+ 0,(]*\\d*(\\.\\d+)?[a-zA-Z%]")

    /** The format markers in a text (%1$d, %2$s, %%…), in order: the app fills these in, so a replacement must keep them. */
    fun placeholders(text: String): List<String> = PLACEHOLDER.findAll(text).map { it.value }.toList()

    /** True when [custom] has the same markers as [original], in any order (the order may change in a translation with numbered markers). */
    fun compatible(original: String, custom: String): Boolean = placeholders(original).sorted() == placeholders(custom).sorted()
}
