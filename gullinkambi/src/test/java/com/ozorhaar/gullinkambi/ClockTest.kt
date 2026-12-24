package com.ozorhaar.gullinkambi

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ClockTest {
    private val zone = ZoneId.of("America/New_York")
    private fun ms(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private val now = ms("2026-12-23T23:31:00")                       // a Wednesday night
    private fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime().toString()
    private fun say(t: String, s: State = State(), n: Long = now, ringing: Boolean = false) = Speech.hear(t, s, n, zone, ringing)
    private fun set(t: String, n: Long = now): Alarm = say(t, n = n).let { assertNotNull(t, it); assertNotNull(it!!.reply, it.state); it.state!!.alarms.single() }

    // --- the engine
    @Test fun repeatsOnItsDays() {
        val a = Alarm(1, 6, 30, Alarm.WEEKDAYS)
        assertEquals("2026-12-24T06:30", at(a.next(now, zone)!!))
        assertEquals("2026-12-28T06:30", at(a.next(ms("2026-12-25T06:30:00"), zone)!!))
    }
    @Test fun springGapStillRings() = assertEquals("2027-03-14T03:30", at(Alarm(1, 2, 30, Alarm.EVERY_DAY).next(ms("2027-03-13T12:00:00"), zone)!!))
    @Test fun autumnRingsOnce() {
        val a = Alarm(1, 1, 30, Alarm.EVERY_DAY); val first = a.next(ms("2026-10-31T12:00:00"), zone)!!
        assertEquals("2026-11-02T01:30", at(a.next(first, zone)!!))
    }
    @Test fun onceGoesOffAfterRinging() {
        val s = State().put(Alarm(0, 6, 30), now, zone); val f = s.fire(s.nextEvent()!!, zone)
        assertEquals(1, f.ring.size); assertFalse(f.state.alarms[0].on); assertNull(f.state.nextEvent())
    }
    @Test fun repeatingRollsOnAndSnoozeComesBack() {
        val s = State().put(Alarm(0, 6, 30, Alarm.WEEKDAYS), now, zone); val t = s.nextEvent()!!
        val f = s.fire(t, zone); assertEquals("2026-12-25T06:30", at(f.state.nextEvent()!!))
        val z = f.state.snooze(1, t + 600_000); assertEquals("2026-12-24T06:40", at(z.nextEvent()!!))
        assertEquals("2026-12-24T06:40", at(z.rescheduled(t + 1000, zone).nextEvent()!!))   // a restart keeps the snooze
        assertEquals("2026-12-25T06:30", at(z.answered(1, t + 1000, zone).nextEvent()!!))
    }
    @Test fun snoozedOneOffComesBackAndEnds() {
        val s = State().put(Alarm(0, 6, 30), now, zone); val t = s.nextEvent()!!
        val z = s.fire(t, zone).state.snooze(1, t + 600_000); val again = z.fire(t + 600_000, zone)
        assertEquals(1, again.ring.size); assertFalse(again.state.alarms[0].on)
    }
    @Test fun slightlyLateRingsVeryLateIsMissed() {
        val s = State().put(Alarm(0, 6, 30, Alarm.WEEKDAYS), now, zone); val t = s.nextEvent()!!
        assertEquals(1, s.rescheduled(t + 300_000, zone).fire(t + 300_000, zone).ring.size)
        val f = s.rescheduled(t + 3600_000, zone).fire(t + 3600_000, zone)
        assertEquals(0, f.ring.size); assertEquals(1, f.missed.size); assertEquals("2026-12-25T06:30", at(f.state.nextEvent()!!))
    }
    @Test fun skipOnlyOnce() {
        val s = State().put(Alarm(0, 6, 30, Alarm.WEEKDAYS), now, zone).skipNext(1, now, zone)
        assertEquals("2026-12-25T06:30", at(s.nextEvent()!!)); assertTrue(s.alarms[0].on)
    }
    @Test fun timeZoneChangeKeepsTheWallClock() {
        val s = State().put(Alarm(0, 6, 30, Alarm.EVERY_DAY), now, zone); val la = ZoneId.of("America/Los_Angeles")
        assertEquals("06:30", Instant.ofEpochMilli(s.rescheduled(now, la).nextEvent()!!).atZone(la).toLocalTime().toString())
    }
    @Test fun timersPauseAndFire() {
        var s = State().addTimer(600_000, "tea", now).toggleTimer(1, now + 60_000)
        assertNull(s.nextEvent()); assertEquals(540_000, s.timers[0].left)
        s = s.toggleTimer(1, now + 100_000); assertEquals(now + 640_000, s.nextEvent())
        val f = s.fire(now + 640_000, zone); assertEquals("tea", f.timers.single().label); assertTrue(f.state.timers.isEmpty())
    }

    // --- spoken alarms
    @Test fun wakeMe() {
        for (t in listOf("Wake me at 6:30.", "Hey Hafnir, wake me up at six thirty", "set an alarm for 6:30 a.m.", "set an alarm for half past six tomorrow", "Please set an alarm for 630 AM", "wake me at 6 30 in the morning"))
            assertEquals(t, "2026-12-24T06:30", at(set(t).at))
        assertEquals("2026-12-24T06:45", at(set("wake me at quarter to seven").at))
        assertEquals("2026-12-24T07:05", at(set("wake me at seven oh five").at))
        assertEquals("2026-12-24T07:25", at(set("wake me at seven twenty five").at))
        assertEquals("2026-12-24T07:00", at(set("wake me up at 7").at))
        assertEquals("2026-12-24T11:45", at(set("set an alarm for quarter to twelve pm").at))
    }
    @Test fun halfOfTheDay() {
        val noon = ms("2026-12-23T12:00:00")
        assertEquals("2026-12-23T17:00", at(set("set an alarm for 5", noon).at))
        assertEquals("2026-12-23T21:15", at(set("set an alarm for 9:15 tonight", noon).at))
        assertEquals("2026-12-24T12:00", at(set("set an alarm for noon tomorrow", noon).at))
        assertEquals("2026-12-24T00:00", at(set("set an alarm for midnight", noon).at))
        assertEquals("2026-12-23T18:00", at(set("set an alarm for 1800", noon).at))
        assertEquals("2026-12-25T07:00", at(set("set an alarm for 7 on Friday", noon).at))
        assertEquals("2026-12-30T07:00", at(set("wake me at 7 am wednesday", ms("2026-12-23T05:00:00")).at))
        assertEquals("2026-12-24T07:00", at(set("wake me tomorrow at 7", ms("2026-12-23T05:00:00")).at))
    }
    @Test fun repeats() {
        assertEquals(Alarm.WEEKDAYS, set("wake me at 6:30 on weekdays").days)
        assertEquals(Alarm.WEEKDAYS, set("set an alarm for 6 am monday through friday").days)
        assertEquals(Alarm.EVERY_DAY, set("wake me up every day at 7 am").days)
        assertEquals(0b0010101, set("set an alarm every monday, wednesday and friday at 6").days)
        assertEquals(0b1000000, set("set an alarm for 9 am on sundays").days)
    }
    @Test fun fromNow() {
        assertEquals("2026-12-24T07:31", at(set("wake me in eight hours").at))
        assertEquals("2026-12-23T23:51", at(set("wake me up in 20 minutes").at))
        assertEquals("2026-12-24T01:01", at(set("set an alarm for an hour and a half from now").at))
    }
    @Test fun labels() = assertEquals("take out bins", set("set an alarm for 7 pm to take out the bins").label)
    @Test fun todayGoneBy() = assertNull(say("set an alarm for 7 am today")!!.state)
    @Test fun noTwins() {
        val s = say("wake me at 6:30 on weekdays")!!.state!!; assertEquals(1, say("wake me at 6:30 on weekdays", s)!!.state!!.alarms.size)
    }
    private val two = State().put(Alarm(0, 6, 30, Alarm.WEEKDAYS), now, zone).put(Alarm(0, 9, 0, Alarm.WEEKEND, label = "sauna"), now, zone)
    @Test fun askAndCancel() {
        assertEquals("Your next alarm is at 6:30 AM tomorrow, in 6 hours 59 minutes.", say("what's my next alarm?", two)!!.reply)
        assertTrue(say("what alarms do I have", two)!!.reply.startsWith("2 alarms: 6:30 AM on weekdays"))
        assertFalse(say("cancel my 6:30 alarm", two)!!.state!!.alarms[0].on)
        assertTrue(say("cancel my 6:30 alarm", two)!!.state!!.alarms[1].on)
        assertFalse(say("turn off the sauna alarm", two)!!.state!!.alarms[1].on)
        assertEquals(1, say("delete the 9 am alarm", two)!!.state!!.alarms.size)
        val skip = say("skip tomorrow's alarm", two)!!.state!!
        assertTrue(skip.alarms[0].on); assertEquals("2026-12-25T06:30", at(skip.alarms[0].at))
        assertNull(say("cancel the alarm", two)!!.state)                            // asks which
        assertTrue(say("cancel all my alarms", two)!!.state!!.alarms.none { it.on })
        assertTrue(say("turn on my 6:30 alarm", say("cancel all alarms", two)!!.state!!)!!.state!!.alarms[0].on)
        assertEquals("You have no alarms set.", say("do I have any alarms")!!.reply)
    }

    // --- spoken timers
    @Test fun timers() {
        fun len(t: String) = say(t).let { assertNotNull(t, it); assertNotNull(it!!.reply, it.state); it.state!!.timers.single() }
        assertEquals(600_000L, len("set a timer for ten minutes").total)
        assertEquals(600_000L, len("10-minute timer").total)
        assertEquals(5_400_000L, len("start a timer for 1 hour and 30 minutes").total)
        assertEquals(1_800_000L, len("set a timer for half an hour").total)
        assertEquals(1_500_000L, len("set a twenty five minute timer").total)
        assertEquals(150_000L, len("timer for two and a half minutes").total)
        assertEquals("oven", len("set an oven timer for 20 minutes").label)
        assertEquals("pizza", len("set a pizza timer for 12 minutes").label)
        assertEquals("pasta", len("set a timer for 9 minutes for the pasta").label)
        assertEquals("", len("set a timer for 9 minutes").label)
        val s = State().addTimer(600_000, "pizza", now).addTimer(300_000, "", now)
        assertEquals(1, say("cancel the pizza timer", s)!!.state!!.timers.size)
        assertEquals("The pizza timer has 8 minutes left.", say("how long is left on the pizza timer", s, now + 120_000)!!.reply)
        assertNull(say("cancel the timer", s)!!.state)
        assertTrue(say("cancel all timers", s)!!.state!!.timers.isEmpty())
        assertFalse(say("pause the 5 minute timer", s)!!.state!!.timers[1].running)
    }

    // --- while it rings
    @Test fun ringing() {
        assertEquals(Speech.Ring.STOP, say("stop", ringing = true)!!.ring)
        assertEquals(Speech.Ring.STOP, say("Hafnir, turn off the alarm", two, ringing = true)!!.ring)
        assertEquals(Speech.Ring.STOP, say("I'm awake", ringing = true)!!.ring)
        val z = say("snooze for five minutes", ringing = true)!!; assertEquals(Speech.Ring.SNOOZE, z.ring); assertEquals(5, z.snoozeMinutes)
        assertEquals(10, say("snooze", ringing = true)!!.snoozeMinutes)
    }

    // --- none of the clock's business
    @Test fun leavesOthersAlone() {
        for (t in listOf("stop", "turn off the kitchen lights", "turn off the house alarm", "arm the alarm", "disarm the security alarm", "is the smoke alarm okay",
            "what's the smoker timer at", "what time is it", "lock the side door", "wake up the computer", "play some music", "call Leah at 6:30", ""))
            assertNull(t, say(t, two))
    }
}
