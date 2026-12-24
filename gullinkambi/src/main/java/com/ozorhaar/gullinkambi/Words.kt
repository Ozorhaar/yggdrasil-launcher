package com.ozorhaar.gullinkambi

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** How the clock says times and days, on screen and through Hafnir. */
object Words {
    private val H12 = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val H24 = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    fun time(hour: Int, minute: Int, h24: Boolean = false): String = java.time.LocalTime.of(hour, minute).format(if (h24) H24 else H12)

    fun days(mask: Int): String = when (mask) {
        0 -> "Once"
        Alarm.EVERY_DAY -> "Every day"
        Alarm.WEEKDAYS -> "Weekdays"
        Alarm.WEEKEND -> "Weekends"
        else -> DayOfWeek.entries.filter { mask and (1 shl (it.value - 1)) != 0 }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.US) }
    }

    fun spokenDays(mask: Int): String = when (mask) {
        Alarm.EVERY_DAY -> "every day"
        Alarm.WEEKDAYS -> "on weekdays"
        Alarm.WEEKEND -> "on weekends"
        else -> "every " + list(DayOfWeek.entries.filter { mask and (1 shl (it.value - 1)) != 0 }.map { it.getDisplayName(TextStyle.FULL, Locale.US) })
    }

    fun list(l: List<String>) = when (l.size) { 0 -> ""; 1 -> l[0]; else -> l.dropLast(1).joinToString(", ") + " and " + l.last() }

    /** today, tomorrow, Friday, or December 31. */
    fun day(at: Long, now: Long, zone: ZoneId): String {
        val d: LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate(); val t = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (val n = d.toEpochDay() - t.toEpochDay()) {
            0L -> "today"; 1L -> "tomorrow"
            in 2L..6L -> d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)
            else -> if (n < 0) "earlier" else d.format(DateTimeFormatter.ofPattern("MMMM d", Locale.US))
        }
    }

    /** 1 hour 20 minutes; seconds only under ten minutes. */
    fun span(ms: Long): String {
        val s = (ms + 500) / 1000; val h = s / 3600; val m = s % 3600 / 60; val sec = s % 60
        val out = ArrayList<String>()
        fun add(n: Long, w: String) { if (n > 0) out += "$n $w" + if (n == 1L) "" else "s" }
        add(h, "hour"); add(m, "minute"); if (s < 600 || out.isEmpty()) add(sec, "second")
        return if (out.isEmpty()) "no time" else out.joinToString(" ")
    }

    /** "6 h 59 m" until something, rounded up to the minute. */
    fun until(ms: Long): String {
        val m = (ms + 59_999) / 60_000
        return when { m >= 1440 -> "${m / 1440} d ${m % 1440 / 60} h"; m >= 60 -> "${m / 60} h ${m % 60} m"; else -> "$m min" }
    }

    /** 1:02:03 or 02:03. */
    fun count(ms: Long): String {
        val s = (ms + 999) / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }

    fun watch(ms: Long): String {
        val s = ms / 1000
        return (if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)) + ".%d".format(ms % 1000 / 100)
    }
}
