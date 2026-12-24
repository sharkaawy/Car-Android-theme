package com.sharkaawy.carlauncher.phone

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Keeps pictures and videos of the unit's screen in the phone's gallery (Pictures / Movies → "Car Launcher"). */
object ScreenMedia {
    fun save(c: Context, src: File, mime: String, video: Boolean): Boolean = runCatching {
        val name = src.name
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/Car Launcher")
            }
            val table = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val u = c.contentResolver.insert(table, v) ?: return false
            c.contentResolver.openOutputStream(u)?.use { out -> src.inputStream().use { it.copyTo(out) } } ?: return false
        } else {
            @Suppress("DEPRECATION")
            val d = File(Environment.getExternalStoragePublicDirectory(if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES), "Car Launcher").apply { mkdirs() }
            val to = File(d, name)
            src.copyTo(to, overwrite = true)
            android.media.MediaScannerConnection.scanFile(c, arrayOf(to.path), arrayOf(mime), null)
        }
        true
    }.getOrDefault(false)
}

/**
 * Records the live view of the unit's screen as an MP4: the newest picture is drawn into the encoder about ten times a
 * second, so the video runs in real time (it changes as often as pictures arrive, about once a second).
 */
class ScreenRecorder(private val dir: File) {
    private var recorder: MediaRecorder? = null
    private var thread: Thread? = null
    @Volatile private var frame: Bitmap? = null
    @Volatile private var running = false
    var file: File? = null
        private set
    private var drawn = 0

    /** Starts with the first picture's size (at most 1280 wide). False when this phone's encoder refuses. */
    fun start(first: ByteArray): Boolean {
        val bmp = BitmapFactory.decodeByteArray(first, 0, first.size) ?: return false
        val w = minOf(1280, bmp.width) / 16 * 16
        val h = (bmp.height.toLong() * w / bmp.width).toInt() / 16 * 16
        if (w < 160 || h < 96) return false
        dir.mkdirs()
        val f = File(dir, "CarLauncher-screen-${System.currentTimeMillis()}.mp4")
        val r = @Suppress("DEPRECATION") MediaRecorder()
        return try {
            r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            r.setVideoSize(w, h)
            r.setVideoFrameRate(10)
            r.setVideoEncodingBitRate(3_000_000)
            r.setMaxDuration(10 * 60_000)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            recorder = r; file = f; frame = bmp; running = true; drawn = 0
            val surface = r.surface
            val dst = Rect(0, 0, w, h)
            thread = Thread {
                while (running) {
                    val b = frame
                    if (b != null) runCatching {
                        val canvas = surface.lockHardwareCanvas()
                        try { canvas.drawColor(Color.BLACK); canvas.drawBitmap(b, null, dst, null) } finally { surface.unlockCanvasAndPost(canvas) }
                        drawn++
                    }
                    try { Thread.sleep(100) } catch (_: InterruptedException) { break }
                }
            }.apply { name = "screen-rec"; start() }
            true
        } catch (_: Exception) {
            runCatching { r.release() }; runCatching { f.delete() }; false
        }
    }

    /** A new picture arrived from the unit. */
    fun add(jpeg: ByteArray) { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.let { frame = it } }

    /** Ends the video: the finished file, or null when nothing was recorded. */
    fun stop(): File? {
        running = false
        thread?.let { it.interrupt(); runCatching { it.join(1000) } }
        thread = null
        val r = recorder ?: return null
        recorder = null
        val ok = runCatching { r.stop() }.isSuccess && drawn > 0
        runCatching { r.release() }
        val f = file
        file = null
        return if (ok && f != null && f.length() > 0) f else { runCatching { f?.delete() }; null }
    }
}
