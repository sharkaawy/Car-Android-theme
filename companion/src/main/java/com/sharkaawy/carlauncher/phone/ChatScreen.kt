package com.sharkaawy.carlauncher.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.sharkaawy.carlauncher.shared.ChatApi
import com.sharkaawy.carlauncher.shared.ChatFiles
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Share
import androidx.compose.ui.graphics.asImageBitmap
import com.sharkaawy.carlauncher.shared.ChatMsg
import com.sharkaawy.carlauncher.shared.ChatRow
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/** Runs [tick] every [everyMs] while the app is on screen (not in the background), first at once; meanwhile a push only refreshes the page. */
@Composable
private fun WhileShown(key: Any?, everyMs: Long, tick: () -> Unit) {
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(key, life) {
        life.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            ChatHub.onScreen = true
            try { while (true) { tick(); delay(everyMs) } } finally { ChatHub.onScreen = false }
        }
    }
}

/** The chat page: the customer's one chat, or the owner's list of chats. */
@Composable
internal fun ChatTab() {
    if (BuildConfig.OWNER_TOOLS) OwnerChats() else CustomerChat()
}

@Composable
private fun CustomerChat() {
    val s by ChatHub.mine.collectAsStateWithLifecycle()
    var first by remember { mutableStateOf(true) }
    WhileShown(Unit, 3000) { if (first) { first = false; ChatHub.openMine() } else ChatHub.pollMine() }
    // a question or a problem written on the contact page goes as soon as the chat is open
    LaunchedEffect(s.loaded) { if (s.loaded) ChatHub.pending?.let { ChatHub.pending = null; ChatHub.sendMine(it) } }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChatError(s.error)
        Messages(s.messages, mineIsOwner = false, loaded = s.loaded, empty = R.string.chat_empty_customer)
        if (s.status == "blocked") Text(stringResource(R.string.chat_blocked), color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
        else if (s.off) Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), tint = Color(0xFFFB8C00)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.chat_off_customer), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (s.note.isNotBlank()) Text(s.note, fontSize = 14.sp)
            }
        }
        else Composer(s.sending, enabled = s.loaded, onFile = { ChatHub.sendFileMine(it) }) { ChatHub.sendMine(it) }
    }
}

@Composable
private fun ChatError(e: String?) {
    e ?: return
    val text = when (e) {
        "offline" -> stringResource(R.string.chat_offline)
        "blocked" -> stringResource(R.string.chat_blocked)
        "slow" -> stringResource(R.string.chat_slow)
        "off" -> stringResource(R.string.chat_off_customer)
        "too big" -> stringResource(R.string.chat_file_too_big)
        "full" -> stringResource(R.string.chat_file_full)
        "files limit" -> stringResource(R.string.chat_file_limit)
        "unreadable" -> stringResource(R.string.chat_file_unreadable)
        else -> stringResource(R.string.chat_failed, e)
    }
    Card(Modifier.fillMaxWidth(), tint = Color(0xFFE53935)) { Text(text, Modifier.padding(10.dp), fontSize = 13.sp) }
}

/** The messages, newest at the bottom (the list starts there and follows a new one), with a date line between days.
 *  Messages of one side within a few minutes sit close together; [mineIsOwner]: whose messages sit on this side (the end). */
@Composable
private fun ColumnScope.Messages(list: List<ChatMsg>, mineIsOwner: Boolean, loaded: Boolean, empty: Int) {
    val state = rememberLazyListState()
    // reversed: item 0 is the newest, so the list opens at the bottom and stays there as messages come
    val rows = remember(list) { list.asReversed() }
    LaunchedEffect(list.size) { if (list.isNotEmpty()) state.animateScrollToItem(0) }
    val clock = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
    val dayFmt = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val today = stringResource(R.string.chat_today)
    val yesterday = stringResource(R.string.chat_yesterday)
    fun dayOf(ms: Long): Long { val c = java.util.Calendar.getInstance(); c.timeInMillis = ms; return c.get(java.util.Calendar.YEAR) * 1000L + c.get(java.util.Calendar.DAY_OF_YEAR) }
    val nowDay = dayOf(System.currentTimeMillis())
    val yDay = dayOf(System.currentTimeMillis() - 86_400_000L)
    Box(Modifier.weight(1f).fillMaxWidth()) {
        if (list.isEmpty()) Text(stringResource(if (loaded) empty else R.string.site_loading), Modifier.align(Alignment.Center).padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        LazyColumn(Modifier.fillMaxSize(), state = state, reverseLayout = true, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
            items(rows.size, key = { rows[it].id }) { i ->
                val m = rows[i]
                val older = rows.getOrNull(i + 1)   // the message above this one
                val newer = rows.getOrNull(i - 1)   // the message below
                val mine = m.fromOwner == mineIsOwner
                val day = dayOf(m.createdMs)
                val newDay = older == null || dayOf(older.createdMs) != day
                val joinUp = !newDay && older!!.fromOwner == m.fromOwner && m.createdMs - older.createdMs < 5 * 60_000
                val joinDown = newer != null && dayOf(newer.createdMs) == day && newer.fromOwner == m.fromOwner && newer.createdMs - m.createdMs < 5 * 60_000
                Column(Modifier.fillMaxWidth().padding(top = if (newDay) 4.dp else if (joinUp) 2.dp else 10.dp)) {
                    if (newDay) {
                        val label = when (day) { nowDay -> today; yDay -> yesterday; else -> dayFmt.format(Date(m.createdMs)) }
                        Text(label, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp).clip(RoundedCornerShape(50)).background(PhoneColors.veil(0x26)).padding(horizontal = 12.dp, vertical = 3.dp),
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val big = 18.dp; val small = 6.dp
                    // the corner on this side is small where the next message of the same side follows
                    val shape = if (mine) RoundedCornerShape(topStart = big, topEnd = if (joinUp) small else big, bottomEnd = if (joinDown) small else big, bottomStart = big)
                                else RoundedCornerShape(topStart = if (joinUp) small else big, topEnd = big, bottomEnd = big, bottomStart = if (joinDown) small else big)
                    Row(Modifier.fillMaxWidth().padding(start = if (mine) 48.dp else 0.dp, end = if (mine) 0.dp else 48.dp), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        val file = ChatFiles.isFile(m.body)
                        Column(
                            Modifier.clip(shape)
                                .background(if (mine) Color(0x40E3A55C) else PhoneColors.veil(0x24))
                                .border(1.dp, if (mine) Color(0x80E3A55C) else PhoneColors.veil(0x1F), shape)
                                .padding(start = if (file) 5.dp else 12.dp, end = if (file) 5.dp else 12.dp, top = if (file) 5.dp else 7.dp, bottom = 5.dp),
                        ) {
                            if (file) FileBubble(m.body, mine)
                            else androidx.compose.foundation.text.selection.SelectionContainer { Text(m.body, fontSize = 16.sp, lineHeight = 22.sp) }
                            Text(clock.format(Date(m.createdMs)), Modifier.align(Alignment.End).padding(end = if (file) 6.dp else 0.dp), fontSize = 10.sp, color = PhoneColors.text.copy(alpha = 0.55f))
                        }
                    }
                }
            }
        }
    }
}

/** The box to write in, the attach button (a picture or a file) and the send button. The text stays when sending fails. */
@Composable
private fun Composer(sending: Boolean, enabled: Boolean, onFile: (android.net.Uri) -> Unit, onSend: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val can = enabled && !sending && text.isNotBlank()
    var attach by remember { mutableStateOf(false) }
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(onFile) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(onFile) }
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(50)).background(PhoneColors.veil(0x26)).border(1.dp, PhoneColors.veil(0x33), RoundedCornerShape(50))
                    .clickable(enabled = enabled && !sending) { attach = true },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.AttachFile, stringResource(R.string.chat_file_attach), Modifier.size(22.dp), tint = if (enabled && !sending) Orange1 else Color.White.copy(alpha = 0.4f)) }
            DropdownMenu(attach, { attach = false }) {
                DropdownMenuItem({ Text(stringResource(R.string.chat_file_picture)) }, {
                    attach = false; pickPicture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, leadingIcon = { Icon(Icons.Rounded.Image, null) })
                DropdownMenuItem({ Text(stringResource(R.string.chat_file_file)) }, { attach = false; pickFile.launch("*/*") }, leadingIcon = { Icon(Icons.Rounded.Description, null) })
            }
        }
        androidx.compose.foundation.text.BasicTextField(
            text, { if (it.length <= ChatApi.MAX_BODY) text = it },
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(PhoneColors.veil(0x26)).border(1.dp, PhoneColors.veil(0x33), RoundedCornerShape(24.dp)),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Orange1), maxLines = 5,
            decorationBox = { inner ->
                Box(Modifier.padding(horizontal = 18.dp, vertical = 13.dp), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) Text(stringResource(R.string.chat_hint), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    inner()
                }
            },
        )
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(50)).background(if (can) Orange1 else PhoneColors.veil(0x26))
                .clickable(enabled = can) { onSend(text); text = "" },
            contentAlignment = Alignment.Center,
        ) {
            if (sending) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = OnOrange)
            else Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.chat_send), Modifier.size(22.dp), tint = if (can) Color(0xFF22204A) else Color.White.copy(alpha = 0.4f))
        }
    }
}

// ---- the owner ----

@Composable
private fun OwnerChats() {
    val owner by Hub.owner.collectAsStateWithLifecycle()
    if (owner == null) { Text(stringResource(R.string.msg_no_owner_key), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    val t by ChatHub.thread.collectAsStateWithLifecycle()
    val l by ChatHub.list.collectAsStateWithLifecycle()
    val open = t
    if (open != null) {
        androidx.activity.compose.BackHandler { ChatHub.closeThread() }
        WhileShown(open.id, 3000) { ChatHub.pollThread() }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) { OwnerThread(open, l?.rows?.firstOrNull { it.id == open.id }) }
        return
    }
    WhileShown(Unit, 5000) { ChatHub.loadList() }
    val list = l
    val time = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    if (list == null) { Text(stringResource(R.string.site_loading), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "switch") { ChatSwitch(list.off, list.note) }
        if (list.filesCap > 0) item {
            // what waits on the server to be downloaded; it empties itself as files arrive (or after 3 days)
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.chat_file_server_use, ChatFileStore.sizeText(list.filesUsed), ChatFileStore.sizeText(list.filesCap)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.material3.LinearProgressIndicator({ (list.filesUsed.toFloat() / list.filesCap).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                    color = if (list.filesUsed * 10 > list.filesCap * 8) Color(0xFFE53935) else Orange1, trackColor = PhoneColors.veil(0x26))
            }
        }
        if (list.rows.isEmpty()) item { Text(stringResource(R.string.chat_none), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list.rows, key = { it.id }) { c ->
            Card(Modifier.fillMaxWidth().clip(CardShape).clickable { ChatHub.openThread(c.id) }) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(c.title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        StatusTag(c.status)
                        if (c.unreadOwner > 0) Badge { Text(c.unreadOwner.toString()) }
                    }
                    if (c.lastBody.isNotBlank()) Text((if (c.lastFromOwner) stringResource(R.string.chat_you) + " " else "") + ChatHub.preview(ctx, c.lastBody), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (c.unreadOwner > 0) FontWeight.SemiBold else FontWeight.Normal)
                    Text(listOf(c.device, time.format(Date(c.lastMs))).filter { it.isNotBlank() }.joinToString("  ·  "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (c.hint > 0) HintBox(c)
                }
            }
        }
    }
}

@Composable
private fun StatusTag(status: String) {
    val res = when (status) { "closed" -> R.string.chat_closed; "blocked" -> R.string.chat_blocked_tag; else -> return }
    Text(stringResource(res), Modifier.clip(RoundedCornerShape(50)).background(PhoneColors.veil(0x22)).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 11.sp)
}

/** "Maybe the same customer as …": merge this chat into the older one, or say they are different people. */
@Composable
private fun HintBox(c: ChatRow) {
    Card(Modifier.fillMaxWidth().padding(top = 4.dp), tint = Color(0xFFFB8C00)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.chat_hint_same, c.hintName.ifBlank { "#" + c.hint }), fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ ChatHub.merge(c.id, c.hint) }) { Text(stringResource(R.string.chat_merge), fontSize = 13.sp) }
                OutlinedButton({ ChatHub.dismissHint(c.id) }) { Text(stringResource(R.string.chat_not_same), fontSize = 13.sp) }
            }
        }
    }
}

@Composable
private fun ColumnScope.OwnerThread(t: ChatHub.Thread, row: ChatRow?) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ ChatHub.closeThread() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.garage_back)) }
        Column(Modifier.weight(1f)) {
            Text(row?.title ?: "#${t.id}", fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            row?.let { r -> listOf(r.device, r.user, r.info).filter { it.isNotBlank() }.joinToString("  ·  ").takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2) } }
        }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, null) }
            DropdownMenu(menu, { menu = false }) {
                val st = row?.status ?: "open"
                if (st != "closed") DropdownMenuItem({ Text(stringResource(R.string.chat_do_close)) }, { menu = false; ChatHub.setStatus(t.id, "closed") })
                if (st != "open") DropdownMenuItem({ Text(stringResource(R.string.chat_do_open)) }, { menu = false; ChatHub.setStatus(t.id, "open") })
                if (st != "blocked") DropdownMenuItem({ Text(stringResource(R.string.chat_do_block)) }, { menu = false; ChatHub.setStatus(t.id, "blocked") })
            }
        }
    }
    if (row != null && row.hint > 0) HintBox(row)
    ChatError(t.error)
    Messages(t.messages, mineIsOwner = true, loaded = t.loaded, empty = R.string.chat_empty_owner)
    Composer(t.sending, enabled = t.loaded, onFile = { ChatHub.replyFile(it) }) { ChatHub.reply(it) }
}

// ---- pictures and files in the chat ----

/** A picture (shown, a tap opens it big) or a file (its name and size, a tap opens it). The other side's download by themselves when small. */
@Composable
private fun FileBubble(body: String, mine: Boolean) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val f = remember(body) { ChatFiles.parse(body) }
    if (f == null) { Text("📎", Modifier.padding(8.dp), fontSize = 16.sp); return }
    val arrived by ChatFileStore.arrived.collectAsStateWithLifecycle()
    val fetching by ChatFileStore.fetching.collectAsStateWithLifecycle()
    val here = remember(f.id, arrived) { ChatFileStore.has(ctx, f) }
    val st = fetching[f.id]
    // only the receiver downloads (the server deletes the bytes then); the sender has its own copy
    LaunchedEffect(f.id, here) { if (!here && !mine && f.isImage && f.size <= ChatFiles.AUTO_BYTES + 28) ChatFileStore.fetch(ctx, f) }
    var big by remember { mutableStateOf(false) }
    val plainSize = (f.size - 28).coerceAtLeast(0)
    val shape = RoundedCornerShape(14.dp)
    if (f.isImage) {
        val bmp by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, f.id, here) {
            value = if (here) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ChatFileStore.thumb(ctx, f) } else null
        }
        val b = bmp
        if (b != null) {
            androidx.compose.foundation.Image(b.asImageBitmap(), stringResource(R.string.chat_file_picture),
                Modifier.widthIn(max = 240.dp).heightIn(max = 300.dp).clip(shape).clickable { big = true }, contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        } else {
            Box(Modifier.size(220.dp, 150.dp).clip(shape).background(Color(0x33000000)).clickable(enabled = !here && !mine && st != ChatFileStore.Fetch.LOADING && st != ChatFileStore.Fetch.GONE) { ChatFileStore.fetch(ctx, f) },
                contentAlignment = Alignment.Center) { FileState(here, mine, st, plainSize) }
        }
        if (big && here) PictureViewer(f) { big = false }
    } else {
        Row(
            Modifier.widthIn(min = 200.dp, max = 260.dp).clip(shape).background(Color(0x26000000))
                .clickable(enabled = here || (!mine && st != ChatFileStore.Fetch.LOADING && st != ChatFileStore.Fetch.GONE)) {
                    if (here) { if (!ChatFileStore.open(ctx, f)) ChatFileStore.share(ctx, f) } else ChatFileStore.fetch(ctx, f)
                }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x33E3A55C)), contentAlignment = Alignment.Center) {
                if (st == ChatFileStore.Fetch.LOADING) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Orange1)
                else Icon(if (here) Icons.Rounded.Description else Icons.Rounded.Download, null, tint = Orange1)
            }
            Column(Modifier.weight(1f)) {
                Text(f.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(when {
                    here -> ChatFileStore.sizeText(plainSize)
                    st == ChatFileStore.Fetch.GONE || mine -> stringResource(R.string.chat_file_gone)
                    st == ChatFileStore.Fetch.FAILED -> stringResource(R.string.chat_file_retry)
                    else -> stringResource(R.string.chat_file_tap, ChatFileStore.sizeText(plainSize))
                }, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Inside a picture that is not here yet: loading, tap to download, or no longer available. */
@Composable
private fun FileState(here: Boolean, mine: Boolean, st: ChatFileStore.Fetch?, size: Long) {
    when {
        here || st == ChatFileStore.Fetch.LOADING -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.5.dp, color = Orange1)
        st == ChatFileStore.Fetch.GONE || mine -> Text(stringResource(R.string.chat_file_gone), Modifier.padding(12.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Rounded.Download, null, Modifier.size(30.dp), tint = Orange1)
            Text(if (st == ChatFileStore.Fetch.FAILED) stringResource(R.string.chat_file_retry) else ChatFileStore.sizeText(size), fontSize = 12.sp)
        }
    }
}

/** The picture on the whole screen, with "save to gallery" and "share". */
@Composable
private fun PictureViewer(f: com.sharkaawy.carlauncher.shared.ChatFile, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        val bmp by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, f.id) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ChatFileStore.decode(ChatFileStore.local(ctx, f), 2048) }
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            bmp?.let { androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.fillMaxSize().clickable { onClose() }, contentScale = androidx.compose.ui.layout.ContentScale.Fit) }
            IconButton(onClose, Modifier.align(Alignment.TopStart).padding(8.dp)) { Icon(Icons.Rounded.Close, stringResource(android.R.string.cancel), tint = Color.White) }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                Button({
                    val ok = ChatFileStore.saveToGallery(ctx, f)
                    android.widget.Toast.makeText(ctx, if (ok) R.string.chat_file_saved else R.string.chat_file_not_saved, android.widget.Toast.LENGTH_SHORT).show()
                }) { Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Text("  " + stringResource(R.string.chat_file_save)) }
                OutlinedButton({ ChatFileStore.share(ctx, f) }) { Icon(Icons.Rounded.Share, null, Modifier.size(18.dp), tint = Color.White); Text("  " + stringResource(R.string.chat_file_share), color = Color.White) }
            }
        }
    }
}

/** The owner's switch: customers can write, or not (with a note they read, e.g. "back on Sunday"). The owner can still write either way. */
@Composable
private fun ChatSwitch(off: Boolean, note: String) {
    var text by rememberSaveable(note) { mutableStateOf(note) }
    var ask by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), tint = if (off) Color(0xFFFB8C00) else null) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.chat_switch), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(if (off) R.string.chat_switch_off else R.string.chat_switch_on), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.Switch(!off, { on -> if (on) ChatHub.setOff(false, "") else ask = true })
            }
            if (off) {
                androidx.compose.material3.OutlinedTextField(text, { text = it.take(300) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.chat_switch_note)) }, maxLines = 3)
                if (text.trim() != note) Button({ ChatHub.setOff(true, text) }) { Text(stringResource(R.string.chat_switch_save)) }
            }
        }
    }
    if (ask) androidx.compose.material3.AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text(stringResource(R.string.chat_switch_ask_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.chat_switch_ask))
                androidx.compose.material3.OutlinedTextField(text, { text = it.take(300) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.chat_switch_note)) }, maxLines = 3)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton({ ask = false; ChatHub.setOff(true, text) }) { Text(stringResource(R.string.chat_switch_do_off)) } },
        dismissButton = { androidx.compose.material3.TextButton({ ask = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
}
