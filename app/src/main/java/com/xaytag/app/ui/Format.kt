package com.xaytag.app.ui

import android.content.Context
import android.text.format.DateFormat
import com.xaytag.app.core.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TWENTYFOUR = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private val TWELVE = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)
private val MONTHDAY = DateTimeFormatter.ofPattern("MMMM d", Locale.ENGLISH)
private val FULL = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH)

fun clock(c: Context, time: Long): String = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(if (DateFormat.is24HourFormat(c)) TWENTYFOUR else TWELVE)

fun dayName(day: LocalDate, today: LocalDate = LocalDate.now()): String = when {
    day == today -> "Today"
    day == today.minusDays(1) -> "Yesterday"
    day == today.plusDays(1) -> "Tomorrow"
    day < today && day > today.minusDays(7) || day > today && day < today.plusDays(7) -> day.format(WEEKDAY)
    day.year == today.year -> day.format(MONTHDAY)
    else -> day.format(FULL)
}

fun dayTime(c: Context, time: Long) = "${dayName(dayOf(time))}, ${clock(c, time)}"

fun birthText(text: String): String? = birthDate(text)?.let { it.format(if (it.year == 1600) MONTHDAY else FULL) }

/** "Turns 24 in 26 days". */
fun birthNext(text: String, today: LocalDate = LocalDate.now()): String? {
    val b = birthDate(text) ?: return null
    fun on(year: Int) = LocalDate.of(year, b.month, minOf(b.dayOfMonth, java.time.YearMonth.of(year, b.month).lengthOfMonth()))
    val next = on(today.year).let { if (it < today) on(today.year + 1) else it }
    val days = java.time.temporal.ChronoUnit.DAYS.between(today, next)
    val whenText = when (days) { 0L -> "today"; 1L -> "tomorrow"; else -> "in $days days" }
    return if (b.year == 1600) whenText.replaceFirstChar(Char::uppercase) else "Turns ${next.year - b.year} $whenText"
}

fun callIcon(t: CallType) = when (t) { CallType.IN -> com.xaytag.app.R.drawable.incoming; CallType.OUT -> com.xaytag.app.R.drawable.outgoing; CallType.MISSED, CallType.REJECTED -> com.xaytag.app.R.drawable.missed; CallType.BLOCKED -> com.xaytag.app.R.drawable.block }
fun callName(c: CallEntry): String = when (c.type) { CallType.IN -> "Incoming"; CallType.OUT -> if (c.seconds == 0L) "Outgoing, not answered" else "Outgoing"; CallType.MISSED -> "Missed"; CallType.REJECTED -> "Declined"; CallType.BLOCKED -> "Blocked" }

/** Vorschläge fürs Zurückrufen. */
fun remindTimes(c: Context, now: LocalDateTime = LocalDateTime.now()): List<Pair<Long, String>> {
    fun ms(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val evening = now.toLocalDate().atTime(LocalTime.of(18, 0))
    val morning = now.toLocalDate().plusDays(1).atTime(LocalTime.of(8, 0))
    return listOfNotNull(
        ms(now.plusMinutes(15)) to "In 15 minutes", ms(now.plusHours(1)) to "In 1 hour", ms(now.plusHours(3)) to "In 3 hours",
        if (now.plusHours(1) < evening) ms(evening) to "This evening, ${clock(c, ms(evening))}" else null, ms(morning) to "Tomorrow, ${clock(c, ms(morning))}",
    )
}
