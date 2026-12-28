package com.sharkaawy.carlauncher.phone

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import com.sharkaawy.carlauncher.shared.NoticeApi
import kotlinx.coroutines.launch
import com.sharkaawy.carlauncher.shared.NoticeRead
import com.sharkaawy.carlauncher.shared.NoticeRow
import java.text.DateFormat
import java.util.Date

/**
 * The owner's notices page: three numbers on top (sent, read rate, read by no one), filters, and the sent notices as short cards.
 * A tap opens a card (the whole text, who read it, send again to who has not, delete); "New notice" opens the sheet to write one.
 */
@Composable
internal fun NoticesTab() {
    val owner by Hub.owner.collectAsStateWithLifecycle()
    if (owner == null) { Text(stringResource(R.string.msg_no_owner_key), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    val s by NoticeHub.state.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(0) } // 0 all, 1 everyone, 2 one customer, 3 read by no one
    var open by rememberSaveable { mutableStateOf(-1L) }
    var writing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { NoticeHub.load() }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val stats = NoticeApi.stats(s.sent)
    val rows = s.sent.filter {
        when (filter) { 1 -> it.target == "all"; 2 -> it.target != "all"; 3 -> it.reads == 0; else -> true }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(stats.sent.toString(), stringResource(R.string.notice_stat_sent), Modifier.weight(1f))
                    StatTile(if (stats.ratePct < 0) "—" else "${stats.ratePct}%", stringResource(R.string.notice_stat_rate), Modifier.weight(1f))
                    StatTile(stats.unread.toString(), stringResource(R.string.notice_stat_unread), Modifier.weight(1f))
                }
            }
            item {
                ChipFlow {
                    listOf(R.string.notice_f_all, R.string.notice_f_everyone, R.string.notice_f_one, R.string.notice_f_unread).forEachIndexed { i, r ->
                        FilterChip(filter == i, { filter = i }, label = { Text(stringResource(r)) })
                    }
                }
            }
            s.error?.let { e -> item { Text(errorText(e), color = MaterialTheme.colorScheme.error, fontSize = 13.sp) } }
            if (s.busy && s.sent.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            else if (rows.isEmpty()) item { Text(stringResource(R.string.notice_filter_empty), Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(rows, key = { "n" + it.id }) { n ->
                SentNoticeCard(n, open == n.id, fmt) { open = if (open == n.id) -1L else n.id }
            }
            item { androidx.compose.foundation.layout.Spacer(Modifier.size(80.dp)) } // room under the button
        }
        androidx.compose.material3.ExtendedFloatingActionButton(
            onClick = { writing = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 8.dp),
            containerColor = Orange2, contentColor = Color(0xFF1B1B2A),
            icon = { Icon(Icons.Rounded.Add, null) },
            text = { Text(stringResource(R.string.notice_new), fontWeight = FontWeight.Bold) },
        )
    }
    if (writing) NewNoticeSheet { writing = false }
}

@Composable
private fun errorText(e: String) = when (e) {
    "push off" -> stringResource(R.string.notice_push_off)
    "no push" -> stringResource(R.string.notice_no_push)
    "offline" -> stringResource(R.string.chat_offline)
    else -> stringResource(R.string.chat_failed, e)
}

/** One number on top of the owner's notices page. */
@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Orange1)
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A sent notice: closed it is one line of text and how it was read; open it shows everything, who read it and the actions. */
@Composable
private fun SentNoticeCard(n: NoticeRow, open: Boolean, fmt: DateFormat, onTap: () -> Unit) {
    var ask by remember { mutableStateOf(0) } // 1 send again, 2 delete
    var note by remember(n.id) { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Card(Modifier.fillMaxWidth().clip(CardShape).then(if (open) Modifier.border(1.5.dp, OrangeEdge, CardShape) else Modifier).clickable(onClick = onTap)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(n.title, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val one = n.target != "all"
                val tone = if (one) Color(0xFFA9CBFF) else MaterialTheme.colorScheme.onSurfaceVariant
                Text(
                    if (one) n.name.ifBlank { n.device.ifBlank { "#" + n.target.take(6) } } else stringResource(R.string.notice_all),
                    Modifier.clip(RoundedCornerShape(50)).border(1.dp, tone.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
                    fontSize = 11.sp, color = tone, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(n.body, fontSize = 13.sp, maxLines = if (open) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(fmt.format(Date(n.createdMs)), Modifier.weight(1f), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (n.reads >= 0) ReadState(n)
            }
            if (open) {
                if (n.reads >= 0) Readers(n, fmt)
                note?.let { Text(it, fontSize = 12.sp, color = PhoneColors.green) }
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val unread = n.reads < 0 || n.reads < maxOf(n.recipients, 1)
                    if (unread) androidx.compose.material3.OutlinedButton({ ask = 1 }, Modifier.weight(1f)) {
                        Text(stringResource(R.string.notice_resend), fontSize = 12.sp, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    androidx.compose.material3.OutlinedButton(
                        { ask = 2 }, if (unread) Modifier else Modifier.weight(1f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DangerColor.copy(alpha = 0.7f)),
                    ) {
                        Icon(Icons.Rounded.Delete, null, Modifier.size(16.dp), tint = DangerColor)
                        Text(stringResource(R.string.notice_delete), Modifier.padding(start = 4.dp), fontSize = 12.sp, color = DangerColor)
                    }
                }
            }
        }
    }
    when (ask) {
        1 -> ConfirmDialog(stringResource(R.string.notice_resend_q), stringResource(R.string.notice_resend_body), stringResource(R.string.notice_send), onConfirm = {
            scope.launch {
                val k = NoticeHub.resend(n.id) ?: return@launch
                note = if (k > 0) ctx.getString(R.string.notice_resent, k) else ctx.getString(R.string.notice_resent_none)
            }
        }) { ask = 0 }
        2 -> ConfirmDialog(stringResource(R.string.notice_delete_q), stringResource(R.string.notice_delete_body), stringResource(R.string.notice_delete), danger = true, onConfirm = { NoticeHub.delete(n.id) }) { ask = 0 }
    }
}

/** How a sent notice was read: a bar and "Read by 3 of 10" for everyone, "Read" or "Not read yet" for one customer. */
@Composable
private fun ReadState(n: NoticeRow) {
    val good = Color(0xFF5FD39A)
    if (n.target == "all") {
        val of = maxOf(n.reads, n.recipients)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(width = 54.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(PhoneColors.veil(0x26))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(if (of == 0) 0f else n.reads.toFloat() / of).background(good))
            }
            Text(stringResource(R.string.notice_read_n, n.reads, of), fontSize = 11.sp)
        }
    } else {
        val read = n.reads > 0
        val tone = if (read) good else MaterialTheme.colorScheme.onSurfaceVariant
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(if (read) Icons.Rounded.DoneAll else Icons.Rounded.Done, null, Modifier.size(15.dp), tint = tone)
            Text(stringResource(if (read) R.string.notice_read_one else R.string.notice_unread_one), fontSize = 11.sp, color = tone, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Inside an open card: the customer apps that read it, newest first. */
@Composable
private fun Readers(n: NoticeRow, fmt: DateFormat) {
    var rows by remember(n.id, n.reads) { mutableStateOf<List<NoticeRead>?>(null) }
    var failed by remember(n.id, n.reads) { mutableStateOf(false) }
    LaunchedEffect(n.id, n.reads) { if (n.reads == 0) rows = emptyList() else { val r = NoticeHub.readers(n.id); if (r == null) failed = true else rows = r } }
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val list = rows
        Text(stringResource(R.string.notice_readers_n, list?.size ?: n.reads), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Orange1)
        when {
            failed -> Text(stringResource(R.string.notice_offline), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            list == null -> CircularProgressIndicator(Modifier.size(20.dp).padding(2.dp), strokeWidth = 2.dp)
            list.isEmpty() -> Text(stringResource(R.string.notice_readers_none), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> list.take(30).forEach { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(r.title, Modifier.weight(1f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(fmt.format(Date(r.atMs)), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (n.target == "all" && list != null) {
            val left = maxOf(n.recipients, n.reads) - list.size
            if (left > 0) Text(stringResource(R.string.notice_readers_left, left), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The sheet to write a notice: to everyone or one customer (picked from a searchable list), title, text, send. */
@Composable
private fun NewNoticeSheet(onClose: () -> Unit) {
    val s by NoticeHub.state.collectAsStateWithLifecycle()
    var toAll by rememberSaveable { mutableStateOf(true) }
    var picked by remember { mutableStateOf<InstallRow?>(null) }
    var q by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var sentHere by remember { mutableStateOf(false) }
    LaunchedEffect(q) { if (q.isNotEmpty()) kotlinx.coroutines.delay(400); NoticeHub.load(q) }
    LaunchedEffect(s.done) { if (s.done && sentHere) { NoticeHub.clearDone(); onClose() } }
    val target = if (toAll) stringResource(R.string.notice_to_all_n, s.installs?.reachable ?: 0) else picked?.title.orEmpty()
    val canSend = !s.sending && title.isNotBlank() && body.isNotBlank() && (toAll || picked != null)
    if (confirm) ConfirmDialog(stringResource(R.string.notice_confirm_title), stringResource(R.string.notice_confirm, target), stringResource(R.string.notice_send), onConfirm = {
        sentHere = true; NoticeHub.send(title, body, if (toAll) "all" else picked!!.fp)
    }) { confirm = false }
    DetailSheet(onClose) {
        Text(stringResource(R.string.notice_new), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(toAll, { toAll = true }, label = { Text(stringResource(R.string.notice_to_all_n, s.installs?.reachable ?: 0)) })
            FilterChip(!toAll, { toAll = false }, label = { Text(stringResource(R.string.notice_to_one)) })
        }
        if (!toAll) {
            val p = picked
            if (p != null) Text(stringResource(R.string.notice_to_picked, p.title), fontSize = 14.sp, color = Orange1)
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.notice_search)) }, singleLine = true)
            val rows = s.installs?.rows.orEmpty()
            if (s.installs != null && rows.isEmpty()) Text(stringResource(R.string.notice_no_installs), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.take(60).forEach { r ->
                    val on = picked?.fp == r.fp
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(PhoneColors.veil(0x14))
                            .then(if (on) Modifier.border(1.5.dp, OrangeEdge, RoundedCornerShape(14.dp)) else Modifier)
                            .clickable(enabled = r.push) { picked = r }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(r.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(r.device, r.ver.takeIf { it.isNotBlank() }?.let { "v$it" }.orEmpty()).filter { it.isNotBlank() }.joinToString("  ·  "), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!r.push) Icon(Icons.Rounded.NotificationsOff, stringResource(R.string.notice_unreachable), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        else if (on) Icon(Icons.Rounded.CheckCircle, null, tint = Orange1)
                    }
                }
            }
        }
        OutlinedTextField(title, { if (it.length <= 80) title = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.notice_title)) }, singleLine = true)
        OutlinedTextField(
            body, { if (it.length <= 500) body = it }, Modifier.fillMaxWidth().heightIn(min = 110.dp), label = { Text(stringResource(R.string.notice_body)) }, maxLines = 6,
            supportingText = { Text(stringResource(R.string.notice_chars, body.length, 500), Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End) },
        )
        s.error?.let { Text(errorText(it), color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
        Button({ confirm = true }, Modifier.fillMaxWidth(), enabled = canSend) { Text(stringResource(if (s.sending) R.string.notice_sending else R.string.notice_send), fontSize = 16.sp) }
        androidx.compose.foundation.layout.Spacer(Modifier.imePadding())
    }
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
    val good = PhoneColors.green; val warn = PhoneColors.amber; val bad = PhoneColors.red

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
