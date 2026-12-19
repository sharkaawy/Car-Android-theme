package com.sharkaawy.carlauncher.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A whole page closed until the screen is activated: what it does, and the way to activate (or to ask us). */
@Composable
internal fun LockedPage(title: Int, body: Int, onTab: (Int) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(Color(0x33E3A55C)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Lock, null, Modifier.size(38.dp), tint = OnOrange)
                }
                Text(stringResource(title), fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                // Closed by the owner for this phone: say so, rather than "activate".
                val ownerLock by Hub.ownerLock.collectAsStateWithLifecycle()
                val closed = ownerLock == com.sharkaawy.carlauncher.shared.LicenceGate.LOCK_CLOSED
                Text(stringResource(if (closed) R.string.lock_owner_closed else body), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Button({ onTab(5) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.lock_activate)) }
                OutlinedButton({ onTab(9) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.lock_contact)) }
            }
        }
    }
}

/** A thin line on a page that stays open but has locked actions (the car log, the player). */
@Composable
internal fun LockedNote(text: Int) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(20.dp), tint = OnOrange)
            Text(stringResource(text), Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ Hub.requireLicence() }) { Text(stringResource(R.string.lock_activate_short), color = OnOrange) }
        }
    }
}

/** Shown when a locked action is tried (sending a song to the screen, adding to the car log…). */
@Composable
internal fun ActivationDialog(onTab: (Int) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        icon = { Icon(Icons.Rounded.Lock, null, tint = OnOrange) },
        title = { Text(stringResource(R.string.lock_title)) },
        text = { Text(stringResource(if (Hub.ownerLock.value == com.sharkaawy.carlauncher.shared.LicenceGate.LOCK_CLOSED) R.string.lock_owner_closed else R.string.lock_dialog_body)) },
        confirmButton = { TextButton({ onClose(); onTab(5) }) { Text(stringResource(R.string.lock_activate), color = OnOrange) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.lock_later)) } },
    )
}
