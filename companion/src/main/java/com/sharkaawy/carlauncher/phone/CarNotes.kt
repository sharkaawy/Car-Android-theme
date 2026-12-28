package com.sharkaawy.carlauncher.phone

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sharkaawy.carlauncher.shared.MaintAlert
import com.sharkaawy.carlauncher.shared.MaintPlan
import com.sharkaawy.carlauncher.shared.MaintState
import com.sharkaawy.carlauncher.shared.MaintSync
import com.sharkaawy.carlauncher.shared.MonthReport
import com.sharkaawy.carlauncher.shared.RenewNotice
import com.sharkaawy.carlauncher.shared.TripsCsv
import java.util.Locale

/**
 * What the phone tells its owner about the car on its own, from the daily morning check (and when the app starts):
 * a service item that comes due, and on the first days of a month the report of the month before. Each can be switched off in Settings.
 */
internal object CarNotes {
    private const val CHANNEL_MAINT = "maint"
    private const val CHANNEL_MONTH = "month"
    private const val CHANNEL_RENEW = "renew"
    private const val DAY = 86_400_000L

    private fun prefs(c: Context) = c.getSharedPreferences("car_notes", 0)
    fun maintOn(c: Context) = prefs(c).getBoolean("maint_on", true)
    fun monthOn(c: Context) = prefs(c).getBoolean("month_on", true)
    fun setMaintOn(c: Context, on: Boolean) = prefs(c).edit().putBoolean("maint_on", on).apply()
    fun setMonthOn(c: Context, on: Boolean) = prefs(c).edit().putBoolean("month_on", on).apply()

    fun run(c: Context) {
        runCatching { maint(c) }
        runCatching { month(c) }
        runCatching { renew(c) }
    }

    /** The paired screen's yearly licence end, as it last said (0 = none); a change is looked at right away. */
    fun setLicenceEnd(c: Context, expMs: Long) {
        if (prefs(c).getLong("lic_exp", -1L) != expMs) prefs(c).edit().putLong("lic_exp", expMs).apply()
        runCatching { renew(c) }
    }

    /** The screen's yearly licence ends in 30 days, then in 7: told once each, opening the licence page. */
    private fun renew(c: Context) {
        val nm = NotificationManagerCompat.from(c)
        val exp = prefs(c).getLong("lic_exp", 0L)
        val now = System.currentTimeMillis()
        val stage = RenewNotice.due(exp, now, prefs(c).getString("lic_told", null))
        if (stage == 0 || !nm.areNotificationsEnabled()) return
        channel(c, CHANNEL_RENEW, R.string.renew_notif_channel)
        val days = RenewNotice.daysLeft(exp, now)
        val n = NotificationCompat.Builder(c, CHANNEL_RENEW)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(c.resources.getQuantityString(R.plurals.renew_notif_title, days, days))
            .setContentText(c.getString(R.string.renew_notif_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(c.getString(R.string.renew_notif_text)))
            .setColor(if (stage == 7) 0xFFE53935.toInt() else 0xFFFB8C00.toInt())
            .setAutoCancel(true).setContentIntent(open(c, MainActivity.TAB_LICENCE, 32)).build()
        try { nm.notify(CHANNEL_RENEW.hashCode(), n); prefs(c).edit().putString("lic_told", RenewNotice.mark(exp, stage)).apply() } catch (_: SecurityException) { }
    }

    private fun channel(c: Context, id: String, name: Int) {
        if (Build.VERSION.SDK_INT >= 26) (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(NotificationChannel(id, c.getString(name), NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun open(c: Context, tab: Int, code: Int) = PendingIntent.getActivity(
        c, code, Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tab).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun maint(c: Context) {
        val nm = NotificationManagerCompat.from(c)
        if (!maintOn(c) || !nm.areNotificationsEnabled()) return
        val now = System.currentTimeMillis()
        val odo = c.getSharedPreferences("maint", 0).getString("odo", "0")?.toDoubleOrNull() ?: 0.0
        if (odo <= 0.0) return
        val rows = MaintSync.merge(MaintSync.defaults(), PhoneDb.get(c).maint())
        val standing = rows.associate { it.id to MaintPlan.state(it, odo, now) }
        val sp = c.getSharedPreferences("maint_n", 0)
        val last = sp.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
        val states = standing.mapValues { it.value.state }
        val today = now / DAY
        val ed = sp.edit()
        for (id in MaintAlert.cleared(states, last)) ed.remove(id)
        val due = MaintAlert.due(states, last, today)
        if (due.isNotEmpty()) channel(c, CHANNEL_MAINT, R.string.maint_notif_channel)
        for (id in due) {
            val st = standing.getValue(id)
            val parts = listOfNotNull(
                st.kmLeft?.let { c.getString(R.string.maint_km_fmt, kotlin.math.abs(it)) },
                st.daysLeft?.let { c.getString(R.string.maint_days_fmt, kotlin.math.abs(it)) },
            ).joinToString(" · ")
            val over = st.state == MaintState.OVERDUE
            val name = c.getString(maintName(id))
            val n = NotificationCompat.Builder(c, CHANNEL_MAINT)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle(c.getString(if (over) R.string.maint_notif_over else R.string.maint_notif_soon, name))
                .setContentText(c.getString(if (over) R.string.maint_overdue else R.string.maint_left, parts))
                .setColor(if (over) 0xFFE53935.toInt() else 0xFFFB8C00.toInt())
                .setAutoCancel(true).setContentIntent(open(c, MainActivity.TAB_MAINT, 30)).build()
            try { nm.notify("maint_$id".hashCode(), n); ed.putString(id, MaintAlert.mark(st.state, today)) } catch (_: SecurityException) { }
        }
        ed.apply()
    }

    private fun month(c: Context) {
        val nm = NotificationManagerCompat.from(c)
        if (!monthOn(c) || !nm.areNotificationsEnabled()) return
        val sp = prefs(c)
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
        val month = MonthReport.dueMonth(today, sp.getString("month_sent", null)) ?: return
        val tp = c.getSharedPreferences("trips", 0)
        val minKm = tp.getString("minKm", null)?.replace(',', '.')?.toFloatOrNull() ?: 0.3f
        val price = tp.getString("price", null)?.replace(',', '.')?.toFloatOrNull()
        val cur = curSignOf(tp.getString("currency", null).orEmpty().ifBlank { c.getString(R.string.garage_cur_default) }, PhoneLocale.isArabic(c))
        val trips = TripsCsv.withoutTiny(PhoneDb.get(c).trips(), minKm)
        val log = PhoneDb.get(c).garage().entries
        fun spentIn(m: String): Double {
            val f = java.text.SimpleDateFormat("yyyy-MM", Locale.US)
            return com.sharkaawy.carlauncher.shared.Garage.total(log.filter { f.format(java.util.Date(it.ts)) == m })
        }
        val s = MonthReport.summary(trips, month, spentIn(month), price)
        // a month with no driving is not reported, but counts as done so it is not looked at again
        if (s.trips == 0) { sp.edit().putString("month_sent", month).apply(); return }
        val before = MonthReport.summary(trips, MonthReport.before(month), 0.0, price)
        val f1 = { v: Float -> String.format(Locale.US, "%.1f", v) }
        val f2 = { v: Double -> String.format(Locale.US, "%.2f", v) }
        val line = listOfNotNull(
            c.getString(R.string.month_notif_km, f1(s.km)),
            c.getString(R.string.month_notif_trips, s.trips),
            s.l100?.let { c.getString(R.string.month_notif_l100, f1(it)) },
            (s.fuelCost ?: 0.0).plus(s.spent).takeIf { it > 0.0 }?.let { c.getString(R.string.month_notif_cost, f2(it), cur) },
        ).joinToString(" · ")
        val more = listOfNotNull(
            line,
            MonthReport.changePct(s.km, before.km)?.let { c.getString(R.string.month_notif_vs, (if (it > 0) "+" else "") + it + "%", monthName(c, before.month)) },
            s.score?.let { c.getString(R.string.month_notif_score, it) },
        ).joinToString("\n")
        channel(c, CHANNEL_MONTH, R.string.month_notif_channel)
        val n = NotificationCompat.Builder(c, CHANNEL_MONTH)
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle(c.getString(R.string.month_notif_title, monthName(c, month)))
            .setContentText(line)
            .setStyle(NotificationCompat.BigTextStyle().bigText(more))
            .setAutoCancel(true).setContentIntent(open(c, MainActivity.TAB_TRIPS, 31)).build()
        try { nm.notify("month_report".hashCode(), n); sp.edit().putString("month_sent", month).apply() } catch (_: SecurityException) { }
    }

    /** "November" / «نوفمبر» for "2026-11". */
    private fun monthName(c: Context, month: String): String {
        val cal = java.util.Calendar.getInstance().apply { set(month.take(4).toInt(), month.drop(5).take(2).toInt() - 1, 1) }
        return java.text.SimpleDateFormat("LLLL", if (PhoneLocale.isArabic(c)) Locale("ar") else Locale.ENGLISH).format(cal.time)
    }
}
