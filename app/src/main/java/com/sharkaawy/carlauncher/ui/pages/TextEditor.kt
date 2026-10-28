package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.ui.Danger
import com.sharkaawy.carlauncher.ui.components.Glass
import com.sharkaawy.carlauncher.ui.components.GlassChip
import java.util.Locale

/** Every word of the app, in Arabic or English, with the user's own wording where they changed it. */
@Composable
fun TextEditor(vm: CarCore, onClose: () -> Unit) {
    val overrides by vm.textOverrides.collectAsStateWithLifecycle()
    var lang by rememberSaveable { mutableStateOf(if (Locale.getDefault().language == "ar") "ar" else "en") }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var changed by rememberSaveable { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    val names = remember { vm.stringNames() }
    val defaults = remember(lang) { names.associateWith { vm.defaultText(it, lang).orEmpty() } }
    val mine = overrides[lang].orEmpty()
    val shown = remember(query, lang, overrides) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) names else names.filter { n ->
            n.lowercase().contains(q) || defaults[n].orEmpty().lowercase().contains(q) || mine[n].orEmpty().lowercase().contains(q)
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassChip(false, onClose) { Text(stringResource(R.string.texts_back), fontSize = 17.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) }
            Text(stringResource(R.string.texts_title), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            for ((code, label) in listOf("ar" to "العربية", "en" to "English")) {
                GlassChip(lang == code, { lang = code; editing = null }) {
                    Text(
                        label, fontSize = 17.sp,
                        color = if (lang == code) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
            if (changed) GlassChip(true, { vm.applyTexts() }) {
                Text(stringResource(R.string.texts_apply), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
            }
            if (mine.isNotEmpty()) GlassChip(false, {
                if (confirmReset) { vm.resetAllTexts(lang); confirmReset = false; changed = true } else confirmReset = true
            }) {
                Text(
                    stringResource(if (confirmReset) R.string.texts_reset_all_confirm else R.string.texts_reset_all), fontSize = 15.sp,
                    color = if (confirmReset) Danger else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
        Text(stringResource(R.string.texts_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.texts_search)) })

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it }) { name ->
                val original = defaults[name].orEmpty()
                val custom = mine[name]
                Glass(Modifier.fillMaxWidth(), RoundedCornerShape(16.dp), onClick = { if (editing != name) editing = name }) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            name + if (custom != null) "  •  " + stringResource(R.string.texts_changed) else "",
                            fontSize = 12.sp, color = if (custom != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (editing == name) {
                            var text by remember(name, lang) { mutableStateOf(custom ?: original) }
                            var bad by remember(name, lang) { mutableStateOf(false) }
                            OutlinedTextField(text, { text = it; bad = false }, Modifier.fillMaxWidth())
                            if (bad) Text(stringResource(R.string.texts_bad_markers), fontSize = 14.sp, color = Danger)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                GlassChip(true, { if (vm.saveText(lang, name, text)) { editing = null; changed = true } else bad = true }) {
                                    Text(stringResource(R.string.texts_save), fontSize = 16.sp, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                                }
                                if (custom != null) GlassChip(false, { vm.resetText(lang, name); editing = null; changed = true }) {
                                    Text(stringResource(R.string.texts_reset), fontSize = 16.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                                }
                                GlassChip(false, { editing = null }) {
                                    Text(stringResource(R.string.texts_cancel), fontSize = 16.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                                }
                            }
                        } else {
                            Text(custom ?: original, fontSize = 17.sp, maxLines = 3)
                        }
                    }
                }
            }
        }
    }
}
