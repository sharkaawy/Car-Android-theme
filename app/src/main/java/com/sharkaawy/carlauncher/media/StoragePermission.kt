package com.sharkaawy.carlauncher.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Android 13 split "read storage" into per-type permissions; we only need audio. */
fun storagePermission(): String =
    if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_AUDIO" else Manifest.permission.READ_EXTERNAL_STORAGE

fun hasStoragePermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, storagePermission()) == PackageManager.PERMISSION_GRANTED
