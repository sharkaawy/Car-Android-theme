package com.sharkaawy.carlauncher.ui

import android.content.Context
import com.sharkaawy.carlauncher.CarCore
import com.sharkaawy.carlauncher.R

/** What a travel card says: its title and line, its main button and, for the break, the "later" one. Shared by the in-app card and the one over other apps. */
data class TravelText(val title: String, val body: String, val ok: String, val later: String?, val tone: Int)

const val TRAVEL_GREEN = 0xFF69F0AE.toInt()
const val TRAVEL_AMBER = 0xFFFFD740.toInt()
const val TRAVEL_BLUE = 0xFF82B1FF.toInt()

/** "3:18 م" in the unit's language. */
fun clockText(minOfDay: Int): String {
    val c = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, minOfDay / 60); set(java.util.Calendar.MINUTE, minOfDay % 60) }
    return java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(c.time)
}

fun prayerName(context: Context, which: Int): String = context.resources.getStringArray(R.array.prayer_names).getOrElse(which) { "" }

fun travelText(context: Context, card: CarCore.TravelCard): TravelText = when (card) {
    is CarCore.TravelCard.Rest -> TravelText(
        context.getString(R.string.travel_rest_title),
        context.getString(R.string.travel_rest_body, card.minutes / 60, card.minutes % 60),
        context.getString(R.string.travel_rest_ok), context.getString(R.string.travel_rest_later), TRAVEL_GREEN,
    )
    is CarCore.TravelCard.Heat -> TravelText(
        context.getString(R.string.travel_heat_title),
        context.getString(R.string.travel_heat_body, card.celsius, card.rise),
        context.getString(R.string.travel_ok), null, TRAVEL_AMBER,
    )
    is CarCore.TravelCard.Prayer -> TravelText(
        context.getString(R.string.travel_prayer_title, prayerName(context, card.which), clockText(card.atMin)),
        if (card.inMin <= 0) context.getString(R.string.travel_prayer_now) else context.getString(R.string.travel_prayer_in, card.inMin),
        context.getString(R.string.travel_ok), null, TRAVEL_BLUE,
    )
}
