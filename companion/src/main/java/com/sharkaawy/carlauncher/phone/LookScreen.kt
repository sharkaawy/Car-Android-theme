package com.sharkaawy.carlauncher.phone

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val LookNames = listOf(R.string.look_plum, R.string.look_neon, R.string.look_graphite, R.string.look_midnight)

/**
 * The look and the car, set from the phone: the background and accent colour (this app takes them at once, the unit when it is
 * reached), and the car's picture, name and plate shown on the unit's dashboard.
 */
@Composable
internal fun LookTab() {
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val reachable by Hub.reachable.collectAsStateWithLifecycle()
    val car by Hub.carLook.collectAsStateWithLifecycle()
    val picture by Hub.carPicture.collectAsStateWithLifecycle()
    val busy by Hub.pictureBusy.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    LaunchedEffect(unit?.host) { if (unit != null) { Hub.syncCarSettings(); Hub.loadCarPicture() } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val bytes = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes == null) Hub.say(Msg(R.string.look_pic_failed)) else Hub.setCarPicture(bytes)
        }
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.look_title), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        // where the changes go
        item {
            val (text, tone) = when {
                unit == null -> R.string.look_state_nounit to Color(0xFFFFD740)
                reachable == false -> R.string.look_state_off to Color(0xFFFFD740)
                reachable == true && !car.supported -> R.string.look_unit_old to Color(0xFFFFD740)
                else -> R.string.look_state_ok to Color(0xFF69F0AE)
            }
            Text(stringResource(text), fontSize = 13.sp, color = tone, lineHeight = 19.sp)
        }
        // to see the result on the screen without walking to the car
        if (unit != null) item { ScreenshotButton(Modifier.fillMaxWidth()) }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.look_bg), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    // the four backgrounds, two by two, each drawn as it looks
                    for (row in listOf(0..1, 2..3)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (i in row) {
                            val on = PhoneLook.look == i
                            val shape = RoundedCornerShape(16.dp)
                            Box(
                                Modifier.weight(1f).height(78.dp).clip(shape)
                                    .background(Brush.linearGradient(PhoneLook.Bands[i]))
                                    .border(if (on) 2.dp else 1.dp, if (on) Orange1 else Color(0x33FFFFFF), shape)
                                    .clickable { Hub.setLook(i) }.padding(10.dp),
                            ) {
                                Box(Modifier.size(14.dp).background(PhoneLook.Accents[PhoneLook.LookAccent[i]], CircleShape).align(Alignment.TopStart))
                                if (on) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp).align(Alignment.TopEnd), tint = Color.White)
                                Text(stringResource(LookNames[i]), Modifier.align(Alignment.BottomStart), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    }
                    Text(stringResource(R.string.look_accent), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        PhoneLook.Accents.forEachIndexed { i, c ->
                            val on = PhoneLook.accentIndex == i
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).background(c)
                                    .border(if (on) 3.dp else 0.dp, Color.White, CircleShape).clickable { Hub.setAccent(i) },
                                contentAlignment = Alignment.Center,
                            ) { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = Color(0xFF1A1A2E)) }
                        }
                    }
                    Text(stringResource(R.string.look_bg_hint), fontSize = 12.5.sp, color = muted, lineHeight = 18.sp)
                }
            }
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.look_car), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    // as it shows on the unit: the picture, then the name and the plate under it
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brush.verticalGradient(PhoneLook.Bands[PhoneLook.look]))
                            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp)).padding(vertical = 14.dp, horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val bmp = remember(picture) { picture?.let { runCatching { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() } }
                        if (bmp != null) Image(bmp, null, Modifier.fillMaxWidth().height(110.dp), contentScale = ContentScale.Fit)
                        else Icon(Icons.Rounded.DirectionsCar, null, Modifier.size(90.dp), tint = Color(0x99FFFFFF))
                        Text(car.name.ifBlank { stringResource(R.string.look_name_empty) }, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (car.name.isBlank()) muted else Color.White, textAlign = TextAlign.Center, maxLines = 1)
                        if (car.plate.isNotBlank()) Text(
                            car.plate, Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x26FFFFFF)).padding(horizontal = 10.dp, vertical = 1.dp),
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ pick.launch(arrayOf("image/png")) }, Modifier.weight(1f), enabled = unit != null && !busy) {
                            Text(stringResource(if (busy) R.string.look_pic_sending else R.string.look_pic_pick), maxLines = 1)
                        }
                        if (car.hasPicture || picture != null) OutlinedButton({ Hub.setCarPicture(null) }, enabled = !busy) { Text(stringResource(R.string.look_pic_reset), maxLines = 1) }
                    }
                    Text(stringResource(R.string.look_pic_hint), fontSize = 12.5.sp, color = muted, lineHeight = 18.sp)
                    var name by remember { mutableStateOf(car.name) }
                    var plate by remember { mutableStateOf(car.plate) }
                    // a name or plate changed on the unit comes in while the field is not being typed in
                    LaunchedEffect(car.name) { if (car.name != name.take(40)) name = car.name }
                    LaunchedEffect(car.plate) { if (car.plate != plate.take(20)) plate = car.plate }
                    OutlinedTextField(name, { name = it.take(40); Hub.setCarName(name) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.look_name)) }, singleLine = true)
                    OutlinedTextField(plate, { plate = it.take(20); Hub.setCarPlate(plate) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.look_plate)) }, singleLine = true)
                }
            }
        }
    }
}

/** "Picture of the screen": asks the unit for a picture of what it shows, then shows it with a share button. */
@Composable
internal fun ScreenshotButton(modifier: Modifier = Modifier) {
    val busy by Hub.shotBusy.collectAsStateWithLifecycle()
    val shot by Hub.shot.collectAsStateWithLifecycle()
    val unit by Hub.unit.collectAsStateWithLifecycle()
    val live by Hub.live.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    OutlinedButton({ Hub.takeScreenshot() }, modifier, enabled = unit != null && !busy) {
        Icon(Icons.Rounded.Screenshot, null, Modifier.size(18.dp))
        Text("  " + stringResource(if (busy) R.string.shot_taking else R.string.shot_take), maxLines = 1)
    }
    val b = shot ?: return
    val recording by Hub.recording.collectAsStateWithLifecycle()
    val recStart by Hub.recordStart.collectAsStateWithLifecycle()
    val bmp = remember(b) { runCatching { android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull() }
    androidx.compose.ui.window.Dialog({ Hub.closeShot() }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF231F44))
                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(22.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.shot_title), Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                if (recording) {
                    // the recording's length, ticking every second
                    var now by remember { mutableStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); now = System.currentTimeMillis() } }
                    val sec = ((now - recStart) / 1000).coerceAtLeast(0)
                    Text(
                        "● " + stringResource(R.string.shot_rec_on) + String.format(java.util.Locale.US, " %02d:%02d", sec / 60, sec % 60),
                        Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFE53935)).padding(horizontal = 8.dp, vertical = 2.dp),
                        fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
                    )
                } else if (live) Text(
                    stringResource(R.string.shot_live_on), Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFE53935)).padding(horizontal = 8.dp, vertical = 2.dp),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                )
            }
            if (bmp != null) Image(bmp, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.FillWidth)
            // picture: save, share, take again | video: live, record
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShotAction(Icons.Rounded.Download, R.string.shot_save, Modifier.weight(1f)) { Hub.saveShot() }
                ShotAction(Icons.Rounded.Share, R.string.shot_share, Modifier.weight(1f)) {
                    Hub.shotUri()?.let { uri ->
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/jpeg")
                            .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        runCatching { ctx.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
                ShotAction(Icons.Rounded.Refresh, R.string.shot_again, Modifier.weight(1f), enabled = !busy && !live) { Hub.takeScreenshot() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShotAction(if (live) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (live) R.string.shot_live_stop else R.string.shot_live, Modifier.weight(1f), enabled = !recording) {
                    if (live) Hub.stopLive() else Hub.startLive()
                }
                ShotAction(if (recording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord, if (recording) R.string.shot_rec_stop else R.string.shot_rec, Modifier.weight(1f), tint = Color(0xFFFF6E66)) {
                    if (recording) Hub.stopRecording() else Hub.startRecording()
                }
            }
            Text(stringResource(R.string.shot_note), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 17.sp)
            androidx.compose.material3.TextButton({ Hub.closeShot() }, Modifier.align(Alignment.End)) { Text(stringResource(R.string.shot_close)) }
        }
    }
}

/** One action under the picture: an icon over its name. */
@Composable
private fun ShotAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, modifier: Modifier, enabled: Boolean = true, tint: Color = Orange1, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x14FFFFFF)).border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick).padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = if (enabled) tint else tint.copy(alpha = 0.35f))
        Text(stringResource(label), fontSize = 12.sp, maxLines = 1, color = if (enabled) Color.White else Color(0x66FFFFFF))
    }
}
