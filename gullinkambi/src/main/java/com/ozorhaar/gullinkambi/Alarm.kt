package com.ozorhaar.gullinkambi

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * One alarm. [days] has a bit for each weekday it repeats on (Monday = bit 0); 0 rings once, on [date]
 * (an epoch day) or, with no date, the next time the clock shows its time.
 * [at] is when it rings next, in epoch ms (0 = off); a snooze moves [at] and nothing else.
 */
data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val days: Int = 0,
    val date: Long = NO_DATE,
    val label: String = "",
    val on: Boolean = true,
    val sound: String = Sounds.DEFAULT,
    val vibrate: Boolean = true,
    val skip: Long = NO_DATE,        // a day (epoch day) a repeating alarm stays quiet
    val at: Long = 0L,
    val snoozed: Boolean = false,
    val autoSnoozes: Int = 0,        // how often it has snoozed itself because nobody answered
) {
    val time: LocalTime get() = LocalTime.of(hour, minute)
    fun rings(d: DayOfWeek) = days and (1 shl (d.value - 1)) != 0

    /** The next time it should ring after [now], or null for a one-off whose day has gone by. */
    fun next(now: Long, zone: ZoneId): Long? {
        val z = Instant.ofEpochMilli(now).atZone(zone)
        if (days == 0 && date != NO_DATE)
            return ZonedDateTime.of(LocalDate.ofEpochDay(date), time, zone).toInstant().toEpochMilli().takeIf { it > now }
        for (i in 0L..15L) {
            val d = z.toLocalDate().plusDays(i)
            if (days != 0 && (!rings(d.dayOfWeek) || d.toEpochDay() == skip)) continue
            // in the spring gap java.time moves a time that doesn't exist an hour later, so it still rings
            val t = ZonedDateTime.of(d, time, zone).toInstant().toEpochMilli()
            if (t > now) return t
        }
        return null
    }

    companion object {
        const val NO_DATE = -1L
        const val WEEKDAYS = 0b0011111
        const val WEEKEND = 0b1100000
        const val EVERY_DAY = 0b1111111
    }
}

/** A countdown: running until [endAt] (epoch ms), or paused with [left] ms to go (endAt = 0). */
data class Timer(val id: Int, val total: Long, val label: String = "", val endAt: Long = 0L, val left: Long = 0L) {
    val running get() = endAt > 0L
    fun remaining(now: Long) = if (running) (endAt - now).coerceAtLeast(0L) else left
}

data class Stopwatch(val startedAt: Long = 0L, val banked: Long = 0L, val laps: List<Long> = emptyList()) {
    val running get() = startedAt > 0L
    fun elapsed(now: Long) = banked + if (running) (now - startedAt).coerceAtLeast(0L) else 0L
}

/** Everything the clock knows. All changes are plain functions of it and the time, so they can be tested. */
data class State(
    val alarms: List<Alarm> = emptyList(),
    val timers: List<Timer> = emptyList(),
    val watch: Stopwatch = Stopwatch(),
    val snoozeMinutes: Int = 10,
    val gentle: Boolean = true,      // start quietly and grow louder
    val nextId: Int = 1,
) {
    /** What goes off next, in epoch ms, or null. */
    fun nextEvent(): Long? = (alarms.filter { it.on && it.at > 0 }.map { it.at } + timers.filter { it.running }.map { it.endAt }).minOrNull()
    fun nextAlarm(): Alarm? = alarms.filter { it.on && it.at > 0 }.minByOrNull { it.at }

    fun put(a: Alarm, now: Long, zone: ZoneId): State {
        val fresh = a.copy(id = if (a.id == 0) nextId else a.id, snoozed = false, autoSnoozes = 0)
        val at = if (fresh.on) fresh.next(now, zone) else null
        val done = fresh.copy(at = at ?: 0L, on = at != null)
        return copy(alarms = (alarms.filter { it.id != done.id } + done).sortedBy { it.hour * 60 + it.minute }, nextId = if (a.id == 0) nextId + 1 else nextId)
    }

    fun turn(id: Int, on: Boolean, now: Long, zone: ZoneId): State {
        val a = alarms.firstOrNull { it.id == id } ?: return this
        // a one-off for a day gone by, switched on again, rings the next time its hour comes round
        return put(a.copy(on = on, skip = Alarm.NO_DATE, date = if (on && a.next(now, zone) == null) Alarm.NO_DATE else a.date), now, zone)
    }

    /** The next ring of a repeating alarm is skipped; a one-off is switched off. */
    fun skipNext(id: Int, now: Long, zone: ZoneId): State {
        val a = alarms.firstOrNull { it.id == id } ?: return this
        if (a.days == 0) return turn(id, false, now, zone)
        val next = a.next(now, zone) ?: return this
        return put(a.copy(skip = Instant.ofEpochMilli(next).atZone(zone).toLocalDate().toEpochDay()), now, zone)
    }

    fun drop(id: Int) = copy(alarms = alarms.filter { it.id != id })

    fun addTimer(ms: Long, label: String, now: Long) = copy(timers = timers + Timer(nextId, ms, label, endAt = now + ms), nextId = nextId + 1)
    fun toggleTimer(id: Int, now: Long) = copy(timers = timers.map {
        if (it.id != id) it else if (it.running) it.copy(endAt = 0L, left = it.remaining(now)) else it.copy(endAt = now + it.left, left = 0L)
    })
    fun dropTimer(id: Int) = copy(timers = timers.filter { it.id != id })

    /** What is due at [now], and the state after it has been handed over to ring. */
    fun fire(now: Long, zone: ZoneId): Fired {
        val due = alarms.filter { it.on && it.at in 1..now }
        val done = timers.filter { it.running && it.endAt <= now }
        val (ring, missed) = due.partition { now - it.at <= LATE_MS }
        var s = copy(timers = timers - done.toSet())
        for (a in due) s = s.rolled(a, now, zone)
        return Fired(s, ring, done, missed)
    }

    private fun rolled(a: Alarm, now: Long, zone: ZoneId): State {
        val at = if (a.days == 0) null else a.next(now, zone)
        return copy(alarms = alarms.map { if (it.id == a.id) a.copy(at = at ?: 0L, on = at != null, snoozed = false) else it })
    }

    fun snooze(id: Int, until: Long, auto: Boolean = false) = copy(alarms = alarms.map {
        if (it.id == id) it.copy(on = true, at = until, snoozed = true, autoSnoozes = if (auto) it.autoSnoozes + 1 else 0) else it
    })

    /** The alarm was answered: any snooze is over and it waits for its next day (a one-off goes off). */
    fun answered(id: Int, now: Long, zone: ZoneId): State {
        val a = alarms.firstOrNull { it.id == id } ?: return this
        return rolled(a.copy(autoSnoozes = 0), now, zone)
    }

    /** After a restart or a change of clock or time zone: work every alarm out again, leaving snoozes and anything due. */
    fun rescheduled(now: Long, zone: ZoneId) = copy(alarms = alarms.map { a ->
        if (!a.on || a.snoozed || a.at in 1..now) a
        else { val at = a.next(now, zone); a.copy(at = at ?: 0L, on = at != null) }
    })

    class Fired(val state: State, val ring: List<Alarm>, val timers: List<Timer>, val missed: List<Alarm>)

    companion object {
        /** An alarm the phone slept through switched off still rings if it's at most this late. */
        const val LATE_MS = 15 * 60_000L
    }
}
