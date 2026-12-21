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
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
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
import com.sharkaawy.carlauncher.shared.NoticeRead
import com.sharkaawy.carlauncher.shared.NoticeRow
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
    var readersOf by remember { mutableStateOf<NoticeRow?>(null) }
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(fmt.format(Date(n.createdMs)), Modifier.weight(1f), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (n.reads >= 0) ReadBadge(n) { readersOf = n }
                        }
                    }
                }
            }
        }
    }
    readersOf?.let { n -> ReadersDialog(n, fmt) { readersOf = null } }
}

/** How many read a sent notice: "Read by 3 of 10" for everyone, "Read" or "Not read yet" for one; a tap shows who. */
@Composable
private fun ReadBadge(n: NoticeRow, onClick: () -> Unit) {
    val all = n.target == "all"
    val read = n.reads > 0
    val tone = if (read) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick).border(1.dp, tone.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(if (read) Icons.Rounded.DoneAll else Icons.Rounded.Done, null, Modifier.size(15.dp), tint = tone)
        Text(
            when {
                all -> stringResource(R.string.notice_read_n, n.reads, maxOf(n.reads, n.recipients))
                read -> stringResource(R.string.notice_read_one)
                else -> stringResource(R.string.notice_unread_one)
            },
            fontSize = 12.sp, color = tone, fontWeight = FontWeight.SemiBold,
        )
    }
}

/** The customer apps that read one notice, newest read first. */
@Composable
private fun ReadersDialog(n: NoticeRow, fmt: DateFormat, onDismiss: () -> Unit) {
    var rows by remember(n.id) { mutableStateOf<List<NoticeRead>?>(null) }
    var failed by remember(n.id) { mutableStateOf(false) }
    LaunchedEffect(n.id) { val r = NoticeHub.readers(n.id); if (r == null) failed = true else rows = r }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.notice_readers)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(n.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val list = rows
                when {
                    failed -> Text(stringResource(R.string.notice_offline), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    list == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    list.isEmpty() -> Text(stringResource(R.string.notice_readers_none), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(list, key = { it.fp }) { r ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Rounded.DoneAll, null, Modifier.size(18.dp), tint = Color(0xFF4CAF50))
                                Column(Modifier.weight(1f)) {
                                    Text(r.title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(fmt.format(Date(r.atMs)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                if (n.target == "all" && rows != null) {
                    val left = n.recipients - (rows?.size ?: 0)
                    if (left > 0) Text(stringResource(R.string.notice_readers_left, left), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.notice_close)) } },
    )
}

/**
 * The owner's list of customer apps: when each was first seen (its free week), what it can use now, and a menu to close it, open it,
 * or leave it to the licence.
 */
@Composable
internal fun InstallsTab() {
    val owner by Hub.owner.collectAsStateWithLifecycle()
    if (owner == null) { Text(stringResource(R.string.msg_no_owner_key), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    val s by NoticeHub.state.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    var ask by remember { mutableStateOf<Pair<InstallRow, Int>?>(null) }
    LaunchedEffect(q) { if (q.isNotEmpty()) kotlinx.coroutines.delay(400); NoticeHub.load(q) }
    val fmt = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val now = System.currentTimeMillis()
    val good = Color(0xFF69F0AE); val warn = Color(0xFFFFD740); val bad = Color(0xFFFF8A80)

    ask?.let { (r, lock) ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(stringResource(when (lock) { 1 -> R.string.inst_close_q; 2 -> R.string.inst_open_q; else -> R.string.inst_auto_q })) },
            text = { Text(stringResource(when (lock) { 1 -> R.string.inst_close_body; 2 -> R.string.inst_open_body; else -> R.string.inst_auto_body }, r.title)) },
            confirmButton = { TextButton({ ask = null; NoticeHub.setLock(r.fp, lock, q) }) { Text(stringResource(R.string.inst_confirm)) } },
            dismissButton = { TextButton({ ask = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.inst_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.notice_search)) }, singleLine = true)
                s.error?.let { Text(stringResource(R.string.chat_failed, it), color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            }
        }
        val rows = s.installs?.rows.orEmpty()
        if (s.installs == null) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        else if (rows.isEmpty()) item { Text(stringResource(R.string.notice_no_installs), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(rows, key = { "i" + it.fp }) { r ->
            val trialLeft = com.sharkaawy.carlauncher.shared.LicenceGate.trialDaysLeft(r.createdMs, now)
            val (label, color) = when (r.lock) {
                1 -> stringResource(R.string.inst_closed) to bad
                2 -> stringResource(R.string.inst_opened) to good
                else -> if (trialLeft > 0) stringResource(R.string.inst_trial, trialLeft) to warn else stringResource(R.string.inst_by_licence) to MaterialTheme.colorScheme.onSurfaceVariant
            }
            var menu by remember { mutableStateOf(false) }
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(r.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(r.device, r.ver.takeIf { it.isNotBlank() }?.let { "v$it" }.orEmpty(), stringResource(R.string.inst_since, fmt.format(Date(r.createdMs))))
                                .filter { it.isNotBlank() }.joinToString("  ·  "),
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                        )
                        Text(label, Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 2.dp), fontSize = 12.sp, color = color, fontWeight = FontWeight.SemiBold)
                    }
                    Box {
                        androidx.compose.material3.IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.inst_menu)) }
                        androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                            if (r.lock != 1) androidx.compose.material3.DropdownMenuItem({ Text(stringResource(R.string.inst_close)) }, { menu = false; ask = r to 1 }, leadingIcon = { Icon(Icons.Rounded.Lock, null) })
                            if (r.lock != 2) androidx.compose.material3.DropdownMenuItem({ Text(stringResource(R.string.inst_open)) }, { menu = false; ask = r to 2 }, leadingIcon = { Icon(Icons.Rounded.LockOpen, null) })
                            if (r.lock != 0) androidx.compose.material3.DropdownMenuItem({ Text(stringResource(R.string.inst_auto)) }, { menu = false; ask = r to 0 }, leadingIcon = { Icon(Icons.Rounded.VerifiedUser, null) })
                        }
                    }
                }
            }
        }
        item { androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp)) }
    }
}

/** The customer app's notices page: what the owner sent, newest first; the ones not seen before are marked. */
@Composable
internal fun MyNoticesTab() {
    val s by NoticeHub.inbox.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // what was new when the page opened stays marked while it is open
    val seenAtOpen = remember { ctx.getSharedPreferences("notices", 0).getLong("seen", 0L) }
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(life) { life.repeatOnLifecycle(Lifecycle.State.RESUMED) { NoticeHub.loadMine() } }
    // what the page showed stays on it while it is open, though the server now counts it read (and will not list it again)
    val kept = remember { androidx.compose.runtime.mutableStateListOf<NoticeRow>() }
    LaunchedEffect(s.rows) {
        val now = s.rows ?: return@LaunchedEffect
        NoticeHub.markSeen()
        val fresh = now.filter { r -> kept.none { it.id == r.id } }
        kept.addAll(fresh); kept.sortByDescending { it.id }
        NoticeHub.markRead(fresh.map { it.id })
    }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val rows = if (s.rows == null && kept.isEmpty()) null else kept.toList()
    when {
        rows == null && !s.offline -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        rows.isNullOrEmpty() -> Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.NotificationsNone, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(if (rows == null) R.string.notice_offline else R.string.notice_none), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (s.offline) item { Text(stringResource(R.string.notice_offline), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(rows, key = { it.id }) { n ->
                val fresh = n.id > seenAtOpen
                Card(Modifier.fillMaxWidth().then(if (fresh) Modifier.clip(CardShape).border(1.5.dp, OrangeEdge, CardShape) else Modifier)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (fresh) Box(Modifier.size(9.dp).clip(RoundedCornerShape(50)).background(Orange1))
                            Text(n.title.ifBlank { stringResource(R.string.app_name) }, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(n.body, fontSize = 15.sp)
                        Text(fmt.format(Date(n.createdMs)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { Text(stringResource(R.string.notice_gone_hint), Modifier.fillMaxWidth().padding(vertical = 6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
