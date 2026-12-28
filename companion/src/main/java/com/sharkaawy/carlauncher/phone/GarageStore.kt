package com.sharkaawy.carlauncher.phone

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sharkaawy.carlauncher.shared.GData
import com.sharkaawy.carlauncher.shared.GDoc
import com.sharkaawy.carlauncher.shared.GEntry
import com.sharkaawy.carlauncher.shared.GReminder
import com.sharkaawy.carlauncher.shared.GState
import com.sharkaawy.carlauncher.shared.Garage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Calendar
import java.util.UUID

/** The car's book on the phone: expenses and documents live in the database ([PhoneDb]), their photos in the app's private folder; nothing is sent anywhere. */
object GarageStore {
    private lateinit var app: Application
    private val _data = MutableStateFlow(GData())
    val data: StateFlow<GData> = _data.asStateFlow()

    private fun photoDir(c: Context) = File(c.filesDir, "garage").also { it.mkdirs() }

    fun init(a: Application) {
        app = a
        _data.value = runCatching { PhoneDb.get(a).garage() }.getOrDefault(GData())
        GarageAlarm.schedule(a)
        GarageAlarm.notifyDue(a)
        Thread { CarNotes.run(a) }.start()
    }

    fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

    private fun refresh() { _data.value = runCatching { PhoneDb.get(app).garage() }.getOrDefault(_data.value) }

    fun upsert(e: GEntry) {
        val old = _data.value.entries.firstOrNull { it.id == e.id }
        PhoneDb.get(app).put(e); refresh()
        if (old?.photo != null && old.photo != e.photo) deletePhoto(old.photo)
        // A new fuel entry also sets the price used for the trips' cost and goes to the unit's fuel log.
        if (old == null && e.cat == "fuel") Hub.onFuelEntry(e)
    }

    /** Adds the unit's fill-ups that the car log does not have yet (same time and litres = the same fill-up); they are not sent back. Returns how many were added. */
    fun addFromUnit(list: List<GEntry>): Int {
        val have = _data.value.entries.filter { it.cat == "fuel" }
        val ids = _data.value.entries.map { it.id }.toSet()
        val fresh = list.filter { n -> n.id !in ids && have.none { h -> kotlin.math.abs(h.ts - n.ts) < 120_000 && kotlin.math.abs((h.liters ?: 0.0) - (n.liters ?: 0.0)) < 0.05 } }
        // Fill-ups taken before keep the unit's reading (it moves when the odometer start is corrected there).
        val moved = list.mapNotNull { n -> have.firstOrNull { it.id == n.id && n.odo != null && it.odo != n.odo }?.copy(odo = n.odo) }
        if (fresh.isEmpty() && moved.isEmpty()) return 0
        val db = PhoneDb.get(app)
        fresh.forEach { db.put(it) }
        moved.forEach { db.put(it) }
        refresh()
        return fresh.size
    }

    /** The odometer start was corrected by [deltaKm]: the readings kept with the entries (start + driven) move with it. */
    fun shiftOdo(deltaKm: Double) {
        val d = Math.round(deltaKm).toInt()
        if (d == 0) return
        val db = PhoneDb.get(app)
        _data.value.entries.filter { it.odo != null }.forEach { db.put(it.copy(odo = it.odo!! + d)) }
        refresh()
    }

    fun remove(e: GEntry) { PhoneDb.get(app).deleteEntry(e.id); refresh(); deletePhoto(e.photo) }

    fun upsert(d: GDoc) {
        val old = _data.value.docs.firstOrNull { it.id == d.id }
        PhoneDb.get(app).put(d); refresh()
        if (old?.photo != null && old.photo != d.photo) deletePhoto(old.photo)
    }

    fun remove(d: GDoc) { PhoneDb.get(app).deleteDoc(d.id); refresh(); deletePhoto(d.photo) }

    fun deletePhoto(name: String?) { if (name != null) runCatching { File(photoDir(app), name).delete() } }

    /** The shot taken by the camera app is written here first (see the file provider paths). */
    fun cameraFile(): File = File(File(app.cacheDir, "cam").also { it.mkdirs() }, "shot.jpg")

    /** Copies a picked or shot picture into the private folder, turned upright and no bigger than 1600 px (a phone photo is several MB). Returns its file name. */
    fun savePhoto(uri: Uri): String? = runCatching {
        val tmp = File(File(app.cacheDir, "cam").also { it.mkdirs() }, "in.tmp")
        app.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
        val name = "p" + newId() + ".jpg"
        val ok = decode(tmp, 1600)?.let { b ->
            val rot = when (android.media.ExifInterface(tmp.absolutePath).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f
            }
            val up = if (rot == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(rot) }, true)
            File(photoDir(app), name).outputStream().use { up.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        } ?: false
        tmp.delete()
        if (ok) name else null
    }.getOrNull()

    private fun decode(f: File, maxSide: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        if (o.outWidth <= 0) return null
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxSide) s *= 2
        val b = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
        val big = maxOf(b.width, b.height)
        return if (big <= maxSide) b else Bitmap.createScaledBitmap(b, b.width * maxSide / big, b.height * maxSide / big, true)
    }

    /** A saved picture, scaled down to [maxSide] px (small for the lists, large for viewing). Null when it is gone. */
    fun bitmap(name: String, maxSide: Int): Bitmap? = runCatching { decode(File(photoDir(app), name), maxSide) }.getOrNull()
}

/** The text of a reminder, the same in the page and in the notification. */
internal fun reminderText(c: Context, r: GReminder): String {
    val what = if (r.doc) docLabel(c, r.kind, r.title) else c.getString(R.string.garage_war_name, r.title.ifBlank { catLabel(c, r.kind) })
    return when {
        r.days > 0 -> c.getString(R.string.garage_notif_left, what, r.days)
        r.days == 0 -> c.getString(R.string.garage_notif_today, what)
        else -> c.getString(R.string.garage_notif_expired, what, -r.days)
    }
}

internal fun docLabel(c: Context, kind: String, title: String): String =
    title.ifBlank { c.getString(when (kind) { "insurance" -> R.string.garage_doc_insurance; "registration" -> R.string.garage_doc_registration; "license" -> R.string.garage_doc_license; "inspection" -> R.string.garage_doc_inspection; else -> R.string.garage_doc_other }) }

internal fun catLabel(c: Context, id: String): String = c.getString(
    when (id) {
        "fuel" -> R.string.garage_cat_fuel; "maint" -> R.string.garage_cat_maint; "repair" -> R.string.garage_cat_repair; "tires" -> R.string.garage_cat_tires
        "oil" -> R.string.garage_cat_oil; "parts" -> R.string.garage_cat_parts; "insurance" -> R.string.garage_cat_insurance; "fees" -> R.string.garage_cat_fees
        "wash" -> R.string.garage_cat_wash; else -> R.string.garage_cat_other
    },
)

/** A check once a day (and when the app starts or the phone restarts): a notification for each document or warranty that is ending, as [Garage.dueNow] decides. */
class GarageReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED) GarageAlarm.schedule(c)
        GarageAlarm.notifyDue(c)
        val app = c.applicationContext; val done = goAsync(); Thread { try { CarNotes.run(app) } finally { done.finish() } }.start()
    }
}

internal object GarageAlarm {
    private const val CHANNEL = "garage"
    private const val ACTION = "com.sharkaawy.carlauncher.phone.GARAGE_CHECK"

    fun schedule(c: Context) {
        runCatching {
            val at = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); if (timeInMillis < System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
            val pi = PendingIntent.getBroadcast(c, 7, Intent(c, GarageReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).setInexactRepeating(AlarmManager.RTC_WAKEUP, at, AlarmManager.INTERVAL_DAY, pi)
        }
    }

    fun notifyDue(c: Context) {
        runCatching {
            val nm = NotificationManagerCompat.from(c)
            if (!nm.areNotificationsEnabled()) return
            val now = System.currentTimeMillis()
            val sp = c.getSharedPreferences("garage_n", 0)
            val last = sp.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()
            val today = now / Garage.DAY
            val rs = Garage.reminders(PhoneDb.get(c).garage(), now)
            val due = Garage.dueNow(rs, last, today)
            if (due.isEmpty()) return
            if (Build.VERSION.SDK_INT >= 26) {
                (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                    .createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.garage_notif_title), NotificationManager.IMPORTANCE_DEFAULT))
            }
            val open = PendingIntent.getActivity(c, 8, Intent(c, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val ed = sp.edit()
            for (r in due) {
                val n = NotificationCompat.Builder(c, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
                    .setContentTitle(c.getString(R.string.garage_notif_title))
                    .setContentText(reminderText(c, r))
                    .setColor(if (r.state == GState.EXPIRED) 0xFFE53935.toInt() else 0xFFFB8C00.toInt())
                    .setAutoCancel(true).setContentIntent(open).build()
                try { nm.notify(r.key.hashCode(), n); ed.putLong(r.key, today) } catch (_: SecurityException) { }
            }
            ed.apply()
        }
    }
}
