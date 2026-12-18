package com.sharkaawy.carlauncher.phone

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

/** One permission the app needs: the Android names to ask for (empty = a switch only the settings page can turn on), its icon, name and reason. */
private class Need(val perms: List<String>, val icon: ImageVector, val title: Int, val why: Int, val granted: (Context) -> Boolean)

/** What this phone's Android version asks for. Notifications before Android 13 are not asked for: they can only be turned on in the settings. */
private fun needs(): List<Need> {
    val audio = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    val list = mutableListOf(
        Need(if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList(), Icons.Rounded.Notifications, R.string.perm_notif, R.string.perm_notif_why) {
            NotificationManagerCompat.from(it).areNotificationsEnabled()
        },
        Need(listOf(audio), Icons.Rounded.MusicNote, R.string.perm_audio, R.string.perm_audio_why) {
            ContextCompat.checkSelfPermission(it, audio) == PackageManager.PERMISSION_GRANTED
        },
    )
    if (Build.VERSION.SDK_INT <= 28) list += Need(listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), Icons.Rounded.Folder, R.string.perm_files, R.string.perm_files_why) {
        ContextCompat.checkSelfPermission(it, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
    return list
}

/**
 * The first screen until every permission is given: the list of what is needed and why, one button that asks for all of them,
 * and, for those Android no longer asks for (refused twice, or notifications on older phones), a button to the app's settings page.
 * Checked again each time the app comes back, so turning one off later brings this screen back.
 */
@Composable
internal fun PermissionGate(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val life = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(life) { life.repeatOnLifecycle(Lifecycle.State.RESUMED) { tick++ } }
    val all = remember { needs() }
    val missing = remember(tick) { all.filterNot { it.granted(ctx) } }
    if (missing.isEmpty()) { content(); return }

    val prefs = ctx.getSharedPreferences("ui", 0)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { prefs.edit().putBoolean("perm_asked", true).apply(); tick++ }
    val askable = missing.flatMap { it.perms }
    // Android stops showing its dialog once a permission was refused twice; then only the settings page can give it.
    val blocked = missing.any { n -> n.perms.isEmpty() } || (prefs.getBoolean("perm_asked", false) && askable.isNotEmpty() &&
        askable.none { p -> (ctx as? Activity)?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, p) } == true })

    // the app's own background (PhoneTheme) shows through
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.app_name), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Orange1)
            Text(stringResource(R.string.perm_title), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(stringResource(R.string.perm_intro), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            for (n in all) {
                val ok = n !in missing
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(44.dp).background(Color(0x24E3A55C), CircleShape), contentAlignment = Alignment.Center) { Icon(n.icon, null, tint = Orange1) }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(n.title), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(n.why), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (ok) Icon(Icons.Rounded.CheckCircle, stringResource(R.string.perm_given), tint = Color(0xFF69F0AE))
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            if (askable.isNotEmpty() && !blocked) {
                Button({ ask.launch(askable.toTypedArray()) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.perm_allow), fontSize = 17.sp) }
            } else {
                Text(stringResource(R.string.perm_settings_hint), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Button({ openSettings(ctx, missing.any { it.perms.isEmpty() } && askable.isEmpty()) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.perm_open_settings), fontSize = 17.sp) }
                if (askable.isNotEmpty()) OutlinedButton({ ask.launch(askable.toTypedArray()) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.perm_try_again)) }
            }
        }
    }
}

/** The app's page in the phone's settings ([notifications] = straight to its notification switches, Android 8 and later). */
private fun openSettings(ctx: Context, notifications: Boolean) {
    val i = if (notifications && Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
    runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
