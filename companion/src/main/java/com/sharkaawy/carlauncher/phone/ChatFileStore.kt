package com.sharkaawy.carlauncher.phone

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.core.content.FileProvider
import com.sharkaawy.carlauncher.shared.AdminError
import com.sharkaawy.carlauncher.shared.ChatFile
import com.sharkaawy.carlauncher.shared.ChatFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Chat pictures and files on this phone: each kept in the app's own storage (files/chat/<id>/<name>), the sender's copy from the
 * moment it is sent, the receiver's once downloaded (the server then deletes its copy). Removing the app removes them.
 */
internal object ChatFileStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val MAX_SIDE = 1600

    enum class Fetch { LOADING, GONE, FAILED }
    private val _fetching = MutableStateFlow<Map<String, Fetch>>(emptyMap())
    /** Downloads under way or failed, by file id (a file not here and not in it: not asked for yet). */
    val fetching: StateFlow<Map<String, Fetch>> = _fetching.asStateFlow()
    /** Bumped when a file arrives, so the page shows it. */
    private val _arrived = MutableStateFlow(0)
    val arrived: StateFlow<Int> = _arrived.asStateFlow()

    fun dir(c: Context) = File(c.filesDir, "chat")
    fun local(c: Context, f: ChatFile) = File(File(dir(c), f.id), ChatFiles.safeName(f.name))
    fun has(c: Context, f: ChatFile) = local(c, f).isFile

    private fun keep(c: Context, f: ChatFile, bytes: ByteArray) {
        val to = local(c, f)
        to.parentFile?.mkdirs()
        val tmp = File(to.parentFile, to.name + ".part")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(to)) { to.writeBytes(bytes); tmp.delete() }
    }

    /** How much the chat files take on this phone. */
    fun usedBytes(c: Context): Long = dir(c).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun clear(c: Context) { dir(c).deleteRecursively(); thumbs.evictAll(); _arrived.value++ }

    // ---- sending ----

    class TooBig : Exception()
    /** A picked file ready to go: pictures made smaller (JPEG, the longest side 1600), anything else as it is. */
    class Picked(val name: String, val mime: String, val bytes: ByteArray)

    /** Reads what was picked. Throws [TooBig] over 5 MB (after a picture was made smaller). */
    fun read(c: Context, uri: Uri): Picked {
        val cr = c.contentResolver
        var name = "file"
        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { q ->
            if (q.moveToFirst()) {
                q.getString(0)?.let { name = it }
                if (!q.isNull(1) && q.getLong(1) > 40L * 1024 * 1024) throw TooBig()
            }
        }
        val mime = (cr.getType(uri) ?: "application/octet-stream").lowercase()
        if (mime.startsWith("image/") && mime != "image/gif") shrink(c, uri)?.let { return Picked(name.substringBeforeLast('.') + ".jpg", "image/jpeg", it) }
        val bytes = cr.openInputStream(uri)?.use { s ->
            val out = ByteArrayOutputStream(); val buf = ByteArray(64 * 1024)
            while (true) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > ChatFiles.MAX_BYTES) throw TooBig() }
            out.toByteArray()
        } ?: throw java.io.IOException("cannot read")
        return Picked(name, if (mime == "application/octet-stream" && name.endsWith(".pdf", true)) "application/pdf" else mime, bytes)
    }

    private fun shrink(c: Context, uri: Uri): ByteArray? = runCatching {
        val cr = c.contentResolver
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0) return null
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        var bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val side = maxOf(bmp.width, bmp.height)
        if (side > MAX_SIDE) { val k = MAX_SIDE.toFloat() / side; bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true) }
        // a phone photo is often stored sideways with a note to turn it
        val turn = if (Build.VERSION.SDK_INT >= 24) cr.openInputStream(uri)?.use {
            when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
        } ?: 0f else 0f
        if (turn != 0f) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(turn) }, true)
        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
    }.getOrNull()

    /**
     * Encrypts [p], hands it to [upload] (name, type, key, encrypted bytes -> the message the server wrote) and keeps this phone's copy.
     * Returns the message.
     */
    fun send(c: Context, p: Picked, upload: (String, String, String, ByteArray) -> com.sharkaawy.carlauncher.shared.ChatMsg): com.sharkaawy.carlauncher.shared.ChatMsg {
        val key = ChatFiles.newKey()
        val m = upload(p.name, p.mime, key, ChatFiles.encrypt(key, p.bytes))
        ChatFiles.parse(m.body)?.let { keep(c, it, p.bytes); _arrived.value++ }
        return m
    }

    // ---- receiving ----

    /** Downloads [f] (sent by the other side), keeps it and tells the server it arrived. Nothing when it is here or on its way. */
    fun fetch(c: Context, f: ChatFile) {
        if (has(c, f) || _fetching.value[f.id] == Fetch.LOADING) return
        _fetching.update { it + (f.id to Fetch.LOADING) }
        scope.launch {
            val r = try {
                val plain = ChatFiles.decrypt(f.key, ChatFiles.download(Hub.serverBase(), f.id))
                keep(c, f, plain)
                ChatFiles.got(Hub.serverBase(), f.id)
                null
            } catch (e: AdminError) { if (e.http == 410 || e.http == 404) Fetch.GONE else Fetch.FAILED
            } catch (_: Exception) { Fetch.FAILED }
            _fetching.update { if (r == null) it - f.id else it + (f.id to r) }
            if (r == null) _arrived.value++
        }
    }

    // ---- showing ----

    private val thumbs = LruCache<String, Bitmap>(24)

    /** A picture small enough for the chat bubble (cached). */
    fun thumb(c: Context, f: ChatFile, side: Int = 720): Bitmap? = thumbs.get(f.id) ?: decode(local(c, f), side)?.also { thumbs.put(f.id, it) }

    fun decode(file: File, side: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= side) s *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = s })
    }.getOrNull()

    private fun uri(c: Context, f: ChatFile): Uri = FileProvider.getUriForFile(c, c.packageName + ".files", local(c, f))

    /** Opens the file in an app that can show it; false when the phone has none. */
    fun open(c: Context, f: ChatFile): Boolean = try {
        c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri(c, f), f.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (_: Exception) { false }

    fun share(c: Context, f: ChatFile) = runCatching {
        c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(f.mime).putExtra(Intent.EXTRA_STREAM, uri(c, f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    /** A copy in the phone's gallery (Pictures/Car Launcher). */
    fun saveToGallery(c: Context, f: ChatFile): Boolean = runCatching {
        val src = local(c, f)
        val name = "CL_" + System.currentTimeMillis() + "_" + ChatFiles.safeName(f.name)
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, f.mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Car Launcher")
            }
            val u = c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return false
            c.contentResolver.openOutputStream(u)?.use { out -> src.inputStream().use { it.copyTo(out) } } ?: return false
        } else {
            @Suppress("DEPRECATION")
            val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Car Launcher").apply { mkdirs() }
            val to = File(d, name)
            src.copyTo(to, overwrite = true)
            android.media.MediaScannerConnection.scanFile(c, arrayOf(to.path), arrayOf(f.mime), null)
        }
        true
    }.getOrDefault(false)

    /** "12.3 MB" / "850 KB". */
    fun sizeText(bytes: Long): String = when {
        bytes >= 1024L * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
        else -> "${(bytes + 1023) / 1024} KB"
    }
}
