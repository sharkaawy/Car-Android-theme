package com.sharkaawy.carlauncher.phone

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.OutlinedTextField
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
    // the first visit asks for the permission to show a notification when a reply comes (Android 13 and later)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
    if (BuildConfig.OWNER_TOOLS) OwnerChats() else CustomerChat()
}

@Composable
private fun CustomerChat() {
    val s by ChatHub.mine.collectAsStateWithLifecycle()
    var first by remember { mutableStateOf(true) }
    WhileShown(Unit, 3000) { if (first) { first = false; ChatHub.openMine() } else ChatHub.pollMine() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.chat_intro), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChatError(s.error)
        Messages(s.messages, mineIsOwner = false, loaded = s.loaded, empty = R.string.chat_empty_customer)
        if (s.status == "blocked") Text(stringResource(R.string.chat_blocked), color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
        else Composer(s.sending, enabled = s.loaded) { ChatHub.sendMine(it) }
    }
}

@Composable
private fun ChatError(e: String?) {
    e ?: return
    val text = when (e) {
        "offline" -> stringResource(R.string.chat_offline)
        "blocked" -> stringResource(R.string.chat_blocked)
        "slow" -> stringResource(R.string.chat_slow)
        else -> stringResource(R.string.chat_failed, e)
    }
    Card(Modifier.fillMaxWidth(), tint = Color(0xFFE53935)) { Text(text, Modifier.padding(10.dp), fontSize = 13.sp) }
}

/** The messages, newest at the bottom; the list follows a new one. [mineIsOwner]: whose messages sit on this side (the end). */
@Composable
private fun ColumnScope.Messages(list: List<ChatMsg>, mineIsOwner: Boolean, loaded: Boolean, empty: Int) {
    val state = rememberLazyListState()
    LaunchedEffect(list.size) { if (list.isNotEmpty()) state.animateScrollToItem(list.size - 1) }
    val time = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        if (list.isEmpty()) Text(stringResource(if (loaded) empty else R.string.site_loading), Modifier.align(Alignment.Center).padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        LazyColumn(Modifier.fillMaxSize(), state = state, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(list, key = { it.id }) { m ->
                val mine = m.fromOwner == mineIsOwner
                val shape = RoundedCornerShape(18.dp, 18.dp, if (mine) 4.dp else 18.dp, if (mine) 18.dp else 4.dp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Column(
                        Modifier.widthIn(max = 300.dp).clip(shape)
                            .background(if (mine) Color(0x33E3A55C) else Color(0x1FFFFFFF))
                            .border(1.dp, if (mine) OrangeEdge else Color(0x22FFFFFF), shape).padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        androidx.compose.foundation.text.selection.SelectionContainer { Text(m.body, fontSize = 16.sp) }
                        Text(time.format(Date(m.createdMs)), Modifier.align(Alignment.End), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** The box to write in and the send button. The text stays when sending fails. */
@Composable
private fun Composer(sending: Boolean, enabled: Boolean, onSend: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(text, { if (it.length <= ChatApi.MAX_BODY) text = it }, Modifier.weight(1f), placeholder = { Text(stringResource(R.string.chat_hint)) }, maxLines = 4, shape = RoundedCornerShape(24.dp))
        val can = enabled && !sending && text.isNotBlank()
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(50)).background(OrangeBrush).border(1.5.dp, OrangeEdge, RoundedCornerShape(50))
                .clickable(enabled = can) { onSend(text); text = "" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.chat_send), tint = if (can) OnOrange else OnOrange.copy(alpha = 0.35f)) }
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
    if (list.rows.isEmpty()) { Text(stringResource(R.string.chat_none), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list.rows, key = { it.id }) { c ->
            Card(Modifier.fillMaxWidth().clip(CardShape).clickable { ChatHub.openThread(c.id) }) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(c.title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        StatusTag(c.status)
                        if (c.unreadOwner > 0) Badge { Text(c.unreadOwner.toString()) }
                    }
                    if (c.lastBody.isNotBlank()) Text((if (c.lastFromOwner) stringResource(R.string.chat_you) + " " else "") + c.lastBody, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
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
    Text(stringResource(res), Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF)).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 11.sp)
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
    Composer(t.sending, enabled = t.loaded) { ChatHub.reply(it) }
}
