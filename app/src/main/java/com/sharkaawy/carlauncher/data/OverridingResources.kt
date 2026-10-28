package com.sharkaawy.carlauncher.data

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import java.util.Locale

/** Resources that hand out the user's own words for the strings they changed, and the normal ones for everything else. */
@Suppress("DEPRECATION")
class OverridingResources(base: Resources, private val texts: Map<Int, String>) :
    Resources(base.assets, base.displayMetrics, base.configuration) {
    override fun getString(id: Int): String = texts[id] ?: super.getString(id)
    override fun getString(id: Int, vararg formatArgs: Any?): String =
        texts[id]?.let { String.format(Locale.getDefault(), it, *formatArgs) } ?: super.getString(id, *formatArgs)
    override fun getText(id: Int): CharSequence = texts[id] ?: super.getText(id)
}

class OverridingContext(base: Context, private val res: Resources) : ContextWrapper(base) {
    override fun getResources(): Resources = res
}
