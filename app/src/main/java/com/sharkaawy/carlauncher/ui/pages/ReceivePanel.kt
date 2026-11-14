package com.sharkaawy.carlauncher.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.ui.Warn
import com.sharkaawy.carlauncher.ui.components.GlassChip

/**
 * "Send files from your phone": while this is open the unit runs a small web page; the phone opens its address in a browser,
 * types the PIN shown here and sends files (videos, music, anything). It stops by itself when this panel is closed.
 */
@Composable
fun ReceivePanel(vm: CarCore, onFinished: () -> Unit = {}) {
    val receiver = vm.phoneReceiver
    val state by receiver.state.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        receiver.start()
        onDispose { receiver.stop(); onFinished() }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.recv_steps), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.error?.let { Text(stringResource(R.string.recv_error, it), color = Warn, fontSize = 16.sp) }
        if (state.running) {
            if (state.urls.isEmpty()) {
                Text(stringResource(R.string.recv_no_network), color = Warn, fontSize = 17.sp)
            } else {
                Text(stringResource(R.string.recv_address), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                state.urls.forEach { Text(it, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
            }
            Text(stringResource(R.string.recv_pin), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(state.pin, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            state.current?.let { c ->
                Text(c.name, fontSize = 16.sp, maxLines = 1)
                LinearProgressIndicator(progress = { if (c.total > 0) (c.done.toFloat() / c.total).coerceIn(0f, 1f) else 0f }, modifier = Modifier.fillMaxWidth())
                Text("%.0f / %.0f MB".format(c.done / 1_048_576.0, c.total / 1_048_576.0), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            state.failed?.let { Text(stringResource(R.string.recv_failed, it), color = Warn, fontSize = 15.sp) }
            if (state.received.isNotEmpty()) {
                Text(stringResource(R.string.recv_received), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                state.received.take(6).forEach {
                    Text("✓ ${it.name}", fontSize = 16.sp, maxLines = 1)
                    Text(it.folder, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(bottom = 2.dp))
                }
            }
        }
    }
}
