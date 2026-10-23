package com.sharkaawy.carlauncher.data

import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Build
import com.sharkaawy.carlauncher.media.MediaHub

/** Apps that look like the head unit's own radio app (by package or label). */
fun List<AppEntry>.radioApps(): List<AppEntry> = filter {
    val pkg = it.packageName.lowercase()
    val label = it.label.lowercase()
    "radio" in pkg || "tuner" in pkg || "radio" in label || "tuner" in label || "راديو" in label || label == "fm"
}

/**
 * A short, copy-able summary of the head unit. Every unit is wired differently (Bluetooth may live in
 * a separate MCU, the radio is a vendor app…), so this is what tells us what the launcher can control.
 */
fun collectDeviceInfo(context: Context, radioApps: List<AppEntry>): List<Pair<String, String>> {
    val dm = context.resources.displayMetrics
    val adapter = runCatching { context.getSystemService(BluetoothManager::class.java).adapter }.getOrNull()
    val bluetooth = if (adapter == null) {
        "not available to apps"
    } else {
        val paired = runCatching { adapter.bondedDevices.size.toString() }.getOrDefault("?")
        "${if (adapter.isEnabled) "on" else "off"}, $paired paired"
    }
    return listOf(
        "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        "Device" to "${Build.MANUFACTURER} ${Build.MODEL}",
        "Hardware" to "${Build.HARDWARE} / ${Build.BOARD}",
        "Screen" to "${dm.widthPixels}×${dm.heightPixels} px · ${dm.densityDpi} dpi · " +
            "${(dm.widthPixels / dm.density).toInt()}×${(dm.heightPixels / dm.density).toInt()} dp",
        "Bluetooth" to bluetooth,
        "Notification access" to if (MediaHub.hasAccess(context)) "granted" else "not granted",
        "Radio apps" to if (radioApps.isEmpty()) "none found" else radioApps.joinToString("\n") { "${it.label} (${it.packageName})" },
    )
}
