package com.sharkaawy.carlauncher.phone

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.shared.InstallRow
import java.text.DateFormat
import java.util.Date

/** The owner's notices page: write a notice, send it to every customer app or to one, and see what was sent. */
@Composable
internal fun NoticesTab() {
    val owner by Hub.owner.collectAsStateWithLifecycle()
    if (owner == null) { Text(stringResource(R.string.msg_no_owner_key), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    val s by NoticeHub.state.collectAsStateWithLifecycle()
    var toAll by rememberSaveable { mutableStateOf(true) }
    var picked by remember { mutableStateOf<InstallRow?>(null) }
    var q by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { NoticeHub.load() }
    LaunchedEffect(q) { kotlinx.coroutines.delay(400); NoticeHub.load(q) }
    LaunchedEffect(s.done) { if (s.done) { title = ""; body = ""; kotlinx.coroutines.delay(4000); NoticeHub.clearDone() } }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val target = if (toAll) stringResource(R.string.notice_to_all_n, s.installs?.reachable ?: 0) else picked?.title.orEmpty()
    val canSend = !s.sending && title.isNotBlank() && body.isNotBlank() && (toAll || picked != null)

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.notice_confirm_title)) },
        text = { Text(stringResource(R.string.notice_confirm, target)) },
        confirmButton = { TextButton({ confirm = false; NoticeHub.send(title, body, if (toAll) "all" else picked!!.fp) }) { Text(stringResource(R.string.notice_send)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(stringResource(android.R.string.cancel)) } },
    )

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.notice_new), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(toAll, { toAll = true }, label = { Text(stringResource(R.string.notice_to_all_n, s.installs?.reachable ?: 0)) })
                        FilterChip(!toAll, { toAll = false }, label = { Text(stringResource(R.string.notice_to_one)) })
                    }
                    if (!toAll) {
                        val p = picked
                        if (p != null) Text(stringResource(R.string.notice_to_picked, p.title), fontSize = 14.sp, color = Orange1)
                        else Text(stringResource(R.string.notice_pick_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedTextField(title, { if (it.length <= 80) title = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.notice_title)) }, singleLine = true)
                    OutlinedTextField(body, { if (it.length <= 500) body = it }, Modifier.fillMaxWidth().heightIn(min = 110.dp), label = { Text(stringResource(R.string.notice_body)) }, maxLines = 6)
                    when {
                        s.done -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF69F0AE)); Text(stringResource(R.string.notice_sent), color = Color(0xFF69F0AE))
                        }
                        s.error != null -> Text(when (s.error) {
                            "push off" -> stringResource(R.string.notice_push_off)
                            "no push" -> stringResource(R.string.notice_no_push)
                            "offline" -> stringResource(R.string.chat_offline)
                            else -> stringResource(R.string.chat_failed, s.error!!)
                        }, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                    Button({ confirm = true }, Modifier.fillMaxWidth(), enabled = canSend) { Text(stringResource(if (s.sending) R.string.notice_sending else R.string.notice_send), fontSize = 16.sp) }
                }
            }
        }
        if (!toAll) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionTitle(stringResource(R.string.notice_installs, s.installs?.total ?: 0))
                    OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.notice_search)) }, singleLine = true)
                }
            }
            val rows = s.installs?.rows.orEmpty()
            if (s.installs != null && rows.isEmpty()) item { Text(stringResource(R.string.notice_no_installs), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(rows, key = { it.fp }) { r ->
                val on = picked?.fp == r.fp
                Card(
                    Modifier.fillMaxWidth().clip(CardShape).then(if (on) Modifier.border(1.5.dp, OrangeEdge, CardShape) else Modifier)
                        .clickable(enabled = r.push) { picked = r },
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(r.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(r.device, r.ver.takeIf { it.isNotBlank() }?.let { "v$it" }.orEmpty(), stringResource(R.string.notice_last_seen, fmt.format(Date(r.lastMs))))
                                .filter { it.isNotBlank() }.joinToString("  ·  "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!r.push) Icon(Icons.Rounded.NotificationsOff, stringResource(R.string.notice_unreachable), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        else if (on) Icon(Icons.Rounded.CheckCircle, null, tint = Orange1)
                    }
                }
            }
        }
        if (s.sent.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.notice_history)) }
            items(s.sent, key = { "n" + it.id }) { n ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(n.title, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (n.target == "all") stringResource(R.string.notice_all) else n.name.ifBlank { n.device.ifBlank { "#" + n.target.take(6) } },
                                Modifier.clip(RoundedCornerShape(50)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 11.sp,
                            )
                        }
                        Text(n.body, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(fmt.format(Date(n.createdMs)), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
