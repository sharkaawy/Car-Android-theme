package com.sharkaawy.carlauncher.phone

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

/** One check ticked by hand before a trip: a built-in one ([text] null, named in the phone's language) or the driver's own wording. */
data class CheckItem(val id: String, val text: String?)

/**
 * The hand-ticked checks of "Ready for the road", which the driver can add to, reword, reorder and remove. Kept in the same preferences as
 * the ticks (an item's tick is stored under its id), so removing an item also forgets its tick.
 */
object TravelChecklist {
    private const val KEY = "items_v1"
    val BUILT_IN = listOf("tires", "fluids", "lights", "kit")

    fun nameRes(id: String): Int? = when (id) {
        "tires" -> R.string.tc_m_tires
        "fluids" -> R.string.tc_m_fluids
        "lights" -> R.string.tc_m_lights
        "kit" -> R.string.tc_m_kit
        else -> null
    }

    fun defaults() = BUILT_IN.map { CheckItem(it, null) }

    fun load(ctx: Context): List<CheckItem> {
        val raw = prefs(ctx).getString(KEY, null) ?: return defaults()
        return runCatching {
            val a = JSONArray(raw)
            List(a.length()) { a.getJSONObject(it) }.mapNotNull { o ->
                val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val text = if (o.has("text")) o.optString("text").trim().takeIf { it.isNotEmpty() } else null
                if (text == null && nameRes(id) == null) null else CheckItem(id, text)
            }
        }.getOrElse { defaults() }
    }

    fun save(ctx: Context, items: List<CheckItem>) {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).apply { it.text?.let { t -> put("text", t) } }) }
        val e = prefs(ctx).edit().putString(KEY, a.toString())
        // Ticks of removed items go with them.
        val keep = items.map { it.id }.toSet()
        prefs(ctx).all.keys.filter { it != KEY && it !in keep && prefs(ctx).all[it] is Long }.forEach { e.remove(it) }
        e.apply()
    }

    fun newId() = "c" + System.currentTimeMillis().toString(36)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("travel_check", Context.MODE_PRIVATE)
}

@Composable
internal fun checkName(item: CheckItem): String = item.text ?: TravelChecklist.nameRes(item.id)?.let { stringResource(it) } ?: item.id

/**
 * The page for changing the hand-ticked checks: reword, move, remove, add; and back to the review. Changes are kept as they are made.
 */
@Composable
internal fun TravelChecklistEditor(onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var items by remember { mutableStateOf(TravelChecklist.load(ctx)) }
    fun update(l: List<CheckItem>) { items = l; TravelChecklist.save(ctx, l) }
    var editing by remember { mutableStateOf<CheckItem?>(null) }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<CheckItem?>(null) }
    var resetting by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack = onBack)

    editing?.let { item ->
        CheckTextDialog(R.string.tc_edit_item, checkName(item), { editing = null }) { t -> update(items.map { if (it.id == item.id) it.copy(text = t) else it }); editing = null }
    }
    if (adding) CheckTextDialog(R.string.tc_add_item, "", { adding = false }) { t -> update(items + CheckItem(TravelChecklist.newId(), t)); adding = false }
    removing?.let { item ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.tc_remove_q)) },
            text = { Text(checkName(item)) },
            confirmButton = { TextButton({ update(items.filter { it.id != item.id }); removing = null }) { Text(stringResource(R.string.tc_remove), color = DangerColor) } },
            dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.tc_cancel)) } },
        )
    }
    if (resetting) AlertDialog(
        onDismissRequest = { resetting = false },
        title = { Text(stringResource(R.string.tc_reset_q)) },
        text = { Text(stringResource(R.string.tc_reset_body)) },
        confirmButton = { TextButton({ update(TravelChecklist.defaults()); resetting = false }) { Text(stringResource(R.string.tc_reset)) } },
        dismissButton = { TextButton({ resetting = false }) { Text(stringResource(R.string.tc_cancel)) } },
    )

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.tc_back)) }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.tc_edit_title), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.tc_edit_sub), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    if (items.isEmpty()) Text(stringResource(R.string.tc_empty), Modifier.fillMaxWidth().padding(16.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    items.forEachIndexed { i, item ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(26.dp).background(Orange1.copy(alpha = 0.18f), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                                Text("${i + 1}", fontSize = 13.sp, color = Orange1, fontWeight = FontWeight.Bold)
                            }
                            Text(checkName(item), Modifier.weight(1f).padding(horizontal = 10.dp), fontSize = 15.sp)
                            Column {
                                IconButton({ update(items.toMutableList().also { l -> l.add(i - 1, l.removeAt(i)) }) }, Modifier.size(30.dp), enabled = i > 0) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.tc_up), Modifier.size(20.dp))
                                }
                                IconButton({ update(items.toMutableList().also { l -> l.add(i + 1, l.removeAt(i)) }) }, Modifier.size(30.dp), enabled = i < items.lastIndex) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.tc_down), Modifier.size(20.dp))
                                }
                            }
                            IconButton({ editing = item }) { Icon(Icons.Rounded.Edit, stringResource(R.string.tc_edit_item)) }
                            IconButton({ removing = item }) { Icon(Icons.Rounded.Delete, stringResource(R.string.tc_remove), tint = DangerColor) }
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedButton({ adding = true }, Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(stringResource(R.string.tc_add_item))
                }
                TextButton({ resetting = true }) { Text(stringResource(R.string.tc_reset)) }
            }
        }
        item { Button(onBack, Modifier.fillMaxWidth()) { Text(stringResource(R.string.tc_done_review)) } }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun CheckTextDialog(title: Int, start: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(text, { text = it.take(80) }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.tc_item_hint)) })
        },
        confirmButton = { TextButton({ onSave(text.trim()) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.tc_save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.tc_cancel)) } },
    )
}
