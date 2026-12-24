package com.ozorhaar.gullinkambi

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * Plain spoken English to a change of the clock: "wake me at 6:30 on weekdays", "ten minute pizza timer",
 * "skip tomorrow's alarm", "what's my next alarm". Hafnir hands over what it heard; [hear] answers null
 * for anything that isn't the clock's business (the house alarm, the smoker), so Hafnir carries on as usual.
 */
object Speech {
    /** What to do to the ringing alarm, if anything. */
    enum class Ring { STOP, SNOOZE }
    class Answer(val reply: String, val state: State? = null, val ring: Ring? = null, val snoozeMinutes: Int = 0)

    fun hear(said: String, s: State, now: Long, zone: ZoneId, ringing: Boolean = false): Answer? {
        val t = tidy(said)
        if (t.isEmpty() || OTHERS.containsMatchIn(t)) return null
        val hasTimer = Regex("""\b(timers?|countdown)\b""").containsMatchIn(t)
        val hasAlarm = Regex("""\balarms?\b""").containsMatchIn(t)
        val wake = Regex("""\bwake (me|us)\b""").containsMatchIn(t)
        if (Regex("""\bsnooze\b""").containsMatchIn(t) || (ringing && Regex("""\b(\d+ more minutes|let me sleep)\b""").containsMatchIn(t))) {
            if (!ringing) return Answer("Nothing is ringing.")
            val m = (span(t) ?: 0L) / 60_000
            val n = if (m in 1..60) m.toInt() else s.snoozeMinutes
            return Answer("Snoozing for ${Words.span(n * 60_000L)}.", ring = Ring.SNOOZE, snoozeMinutes = n)
        }
        if (ringing && Regex("""^(please )?(stop|quiet|silence|enough|shut up|dismiss|okay|ok|turn (it|that|the alarm|the timer|this) off|turn off( the)? (alarm|timer)|(stop|dismiss|silence|cancel) (it|that|the alarm|the timer|alarm|timer)|i'?m (up|awake))( now)?$""").matches(t))
            return Answer("Good. Up you get.", ring = Ring.STOP)
        return when {
            hasTimer && !hasAlarm -> timer(t, s, now)
            hasAlarm || wake -> alarm(t, s, now, zone, wake)
            else -> null
        }
    }

    // ------------------------------------------------------------------ timers
    private fun timer(t: String, s: State, now: Long): Answer? {
        val len = span(t)
        val named = s.timers.filter { it.label.isNotEmpty() && Regex("""\b${Regex.escape(it.label.lowercase())}\b""").containsMatchIn(t) }
        val which = named.ifEmpty { s.timers.filter { len != null && it.total == len }.ifEmpty { s.timers } }
        fun name(x: Timer) = if (x.label.isEmpty()) "${Words.span(x.total).replace(Regex("(hour|minute|second)s"), "$1")} timer" else "${x.label} timer"
        fun one(verb: String, f: (Timer) -> Answer): Answer = when {
            s.timers.isEmpty() -> Answer("There's no timer running.")
            which.size == 1 -> f(which[0])
            else -> Answer("There are ${which.size} timers: ${Words.list(which.map { name(it) })}. Which one should I $verb?")
        }
        return when {
            Regex("""\b(cancel|delete|remove|stop|clear|end|turn off)\b""").containsMatchIn(t) ->
                if (s.timers.isNotEmpty() && Regex("""\b(all|every|timers)\b""").containsMatchIn(t)) Answer("All timers cleared.", s.copy(timers = emptyList()))
                else one("cancel") { Answer("The ${name(it)} is gone.", s.dropTimer(it.id)) }
            Regex("""\b(pause|hold)\b""").containsMatchIn(t) -> one("pause") {
                if (!it.running) Answer("The ${name(it)} is already paused.") else Answer("Paused the ${name(it)} with ${Words.span(it.remaining(now))} left.", s.toggleTimer(it.id, now)) }
            Regex("""\b(resume|continue|unpause)\b""").containsMatchIn(t) -> one("resume") {
                if (it.running) Answer("The ${name(it)} is already running.") else Answer("The ${name(it)} is running again.", s.toggleTimer(it.id, now)) }
            Regex("""\b(how (long|much)|what'?s|what is|what are|left|remaining|check|status)\b""").containsMatchIn(t) ->
                if (s.timers.isEmpty()) Answer("There's no timer running.")
                else Answer(which.joinToString(" ") { "The ${name(it)} has ${Words.span(it.remaining(now))} left" + (if (it.running) "." else ", paused.") })
            len != null && len > 24 * 3600_000L -> Answer("A timer can run for a day at most. Set an alarm for that.")
            len != null && len > 0 -> {
                val label = timerLabel(t)
                Answer("${Words.span(len)}${if (label.isEmpty()) "" else " for $label"}, starting now.", s.addTimer(len, label, now))
            }
            Regex("""\b(set|start|make|create|new)\b""").containsMatchIn(t) -> Answer("For how long? Say, set a timer for ten minutes.")
            else -> null
        }
    }

    private fun timerLabel(t: String): String {
        val a = Regex("""\b(?:called|named|labell?ed)\s+(.+?)(?=\s+for\s+\d|$)""").find(t)?.groupValues?.get(1)
        if (a != null) return clean(a)
        // "for the pasta" after the length; or "pizza timer"
        val rest = SPAN.replace(t, " # ")
        Regex("""\bfor (?:the |my )?([a-z' ]+)$""").find(rest.trim())?.groupValues?.get(1)?.let { val c = clean(it); if (c.isNotEmpty()) return c }
        return clean(Regex("""([a-z']+)\s+timer\b""").find(rest)?.groupValues?.get(1).orEmpty())
    }
    private fun clean(l: String) = l.split(' ').filter { it.isNotBlank() && it !in FILL }.joinToString(" ").trim()

    // ------------------------------------------------------------------ alarms
    private fun alarm(t: String, s: State, now: Long, zone: ZoneId, wake: Boolean): Answer? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val clock = clock(t); val days = dayMask(t, today)
        val setting = wake || Regex("""\b(set|make|create|add|new|put)\b""").containsMatchIn(t)
        val off = Regex("""\b(cancel|delete|remove|clear|turn off|switch off|disable|stop|skip|no|don'?t|forget|kill)\b""").containsMatchIn(t)

        if (off) {
            if (s.alarms.isEmpty()) return Answer("You have no alarms.")
            val forGood = Regex("""\b(delete|remove)\b""").containsMatchIn(t)
            if (Regex("""\b(all|every|alarms)\b""").containsMatchIn(t) && clock == null && days.day == null && !days.repeat && !Regex("""\b(tomorrow|today|tonight|next)\b""").containsMatchIn(t)) {
                if (forGood) return Answer("All alarms deleted.", s.copy(alarms = emptyList()))
                return Answer("All alarms are off.", s.alarms.fold(s) { st, a -> st.turn(a.id, false, now, zone) })
            }
            val date = days.day ?: if (Regex("""\btomorrow\b""").containsMatchIn(t)) today.plusDays(1) else if (Regex("""\b(today|tonight)\b""").containsMatchIn(t)) today else null
            var fit = matching(s, clock, t).filter { forGood || it.on }
            if (date != null) fit = fit.filter { it.at > 0 && Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == date }
            if (fit.isEmpty()) return Answer("I can't find an alarm like that.")
            val once = date != null || Regex("""\b(skip|next)\b""").containsMatchIn(t)
            if (fit.size > 1) {
                if (Regex("""\b(skip|next)\b""").containsMatchIn(t) && date == null || Regex("""\balarm\b""").containsMatchIn(t) && once) fit = listOf(fit.minBy { if (it.at > 0) it.at else Long.MAX_VALUE })
                else if (!Regex("""\balarms\b""").containsMatchIn(t)) return Answer("Which one: ${Words.list(fit.map { say(it) })}?")
            }
            var st = s
            for (a in fit) st = if (forGood && !once) st.drop(a.id) else if (once) st.skipNext(a.id, now, zone) else st.turn(a.id, false, now, zone)
            val names = Words.list(fit.map { say(it) })
            return Answer(when {
                forGood && !once -> "Deleted the $names alarm."
                once && fit.any { it.days != 0 } -> "Skipping the $names alarm ${Words.day(fit[0].at, now, zone)}. It rings again after that."
                else -> "The $names alarm is off."
            }, st)
        }
        if (Regex("""\b(turn on|switch on|enable|turn .* on)\b""").containsMatchIn(t)) {
            val fit = matching(s, clock, t)
            if (fit.isEmpty()) return Answer("I can't find an alarm like that.")
            if (fit.size > 1) return Answer("Which one: ${Words.list(fit.map { say(it) })}?")
            val st = s.turn(fit[0].id, true, now, zone); val a = st.alarms.first { it.id == fit[0].id }
            return Answer("The ${say(a)} alarm is on. It rings ${Words.day(a.at, now, zone)}.", st)
        }
        if (!setting && clock == null || Regex("""^(what|when|which|do i|is there|are there|how many|list|show|tell me|read)\b""").containsMatchIn(t)) {
            if (!hasQuestion(t)) return null
            val on = s.alarms.filter { it.on }
            if (on.isEmpty()) return Answer("You have no alarms set.")
            if (Regex("""\b(alarms|how many|list|all)\b""").containsMatchIn(t))
                return Answer((if (on.size == 1) "One alarm: " else "${on.size} alarms: ") + Words.list(on.map { say(it) + if (it.days != 0) " ${Words.spokenDays(it.days)}" else " ${Words.day(it.at, now, zone)}" }) + ".")
            val a = s.nextAlarm()!!; val z = Instant.ofEpochMilli(a.at).atZone(zone)
            return Answer("Your next alarm is at ${Words.time(z.hour, z.minute)} ${Words.day(a.at, now, zone)}, in ${Words.span((a.at - now + 30_000) / 60_000 * 60_000)}.")
        }

        // "wake me in 20 minutes", "set an alarm for 8 hours from now"
        val len = span(t)
        if (clock == null) {
            if (len == null || len < 60_000L || len > 7 * 86_400_000L) return if (setting) Answer("For what time? Say, wake me at half past six.") else null
            // to the whole minute, never earlier than asked
            val z = Instant.ofEpochMilli((now + len + 59_999) / 60_000 * 60_000).atZone(zone)
            val st = s.put(Alarm(0, z.hour, z.minute, date = z.toLocalDate().toEpochDay(), label = alarmLabel(t)), now, zone)
            return Answer("Alarm set for ${Words.time(z.hour, z.minute)}, in ${Words.span(len)}.", st)
        }

        var hour = clock.hour
        if (!clock.sure && hour in 1..12) {
            val pm = Regex("""\b(afternoon|evening|tonight|night)\b""").containsMatchIn(t)
            val am = Regex("""\bmorning\b""").containsMatchIn(t) || wake || days.repeat || days.day != null || Regex("""\btomorrow\b""").containsMatchIn(t)
            hour = when {
                pm && hour == 12 -> 0                                           // twelve at night
                pm -> hour + 12
                am -> if (hour == 12) 12 else hour
                // no hint at all: whichever half of the day comes round first
                else -> listOf(hour % 12, hour % 12 + 12).minBy { Alarm(0, it, clock.minute).next(now, zone)!! }
            }
        }
        val date = when {
            days.repeat -> null
            Regex("""\btomorrow\b""").containsMatchIn(t) -> today.plusDays(1)
            // twelve at night belongs to the day after
            Regex("""\b(today|tonight)\b""").containsMatchIn(t) -> if (hour < 5 && Regex("""\btonight\b""").containsMatchIn(t) && Instant.ofEpochMilli(now).atZone(zone).hour >= 5) today.plusDays(1) else today
            else -> days.day
        }
        val a = Alarm(0, hour, clock.minute, days = if (days.repeat) days.mask else 0, date = date?.toEpochDay() ?: Alarm.NO_DATE, label = alarmLabel(t))
        val next = a.next(now, zone) ?: return Answer("${Words.time(hour, clock.minute)} today has already gone by.")
        // the same alarm already there: switch it on rather than add a twin
        val twin = s.alarms.firstOrNull { it.hour == a.hour && it.minute == a.minute && it.days == a.days && (a.label.isEmpty() || a.label == it.label) }
        val st = s.put(if (twin == null) a else twin.copy(on = true, date = a.date, skip = Alarm.NO_DATE), now, zone)
        return Answer("Alarm set for ${Words.time(hour, clock.minute)} ${if (days.repeat) Words.spokenDays(days.mask) else Words.day(next, now, zone)}${if (a.label.isEmpty()) "" else ", for ${a.label}"}.", st)
    }

    private fun hasQuestion(t: String) = Regex("""\b(what|when|which|do i|is there|are there|how many|list|show|tell|read|next)\b""").containsMatchIn(t)
    private fun say(a: Alarm) = Words.time(a.hour, a.minute) + if (a.label.isEmpty()) "" else " ${a.label}"

    private fun matching(s: State, c: Clock?, t: String): List<Alarm> {
        if (c != null) return s.alarms.filter { it.minute == c.minute && (it.hour == c.hour || !c.sure && it.hour % 12 == c.hour % 12) }
        val named = s.alarms.filter { it.label.isNotEmpty() && Regex("""\b${Regex.escape(it.label.lowercase())}\b""").containsMatchIn(t) }
        return named.ifEmpty { s.alarms }
    }

    private fun alarmLabel(t: String): String {
        Regex("""\b(?:called|named|labell?ed)\s+(.+?)(?=\s+(?:at|for|on|every)\s|$)""").find(t)?.groupValues?.get(1)?.let { return clean(it) }
        return clean(Regex("""\bto ((?!\d)[a-z' ]+)$""").find(t)?.groupValues?.get(1).orEmpty())
    }

    // ------------------------------------------------------------------ hours, days, lengths
    private class Clock(val hour: Int, val minute: Int, val sure: Boolean)
    private fun clock(t: String): Clock? {
        if (Regex("""\bnoon\b|\bmidday\b""").containsMatchIn(t)) return Clock(12, 0, true)
        if (Regex("""\bmidnight\b""").containsMatchIn(t)) return Clock(0, 0, true)
        fun make(h: Int, m: Int, half: String): Clock? {
            if (m !in 0..59 || h !in 0..23) return null
            return when {
                half == "am" && h in 1..12 -> Clock(h % 12, m, true)
                half == "pm" && h in 1..12 -> Clock(h % 12 + 12, m, true)
                else -> Clock(h, m, h == 0 || h > 12)
            }
        }
        val bare = SPAN.replace(t, " # ")
        Regex("""\b(half|quarter|\d{1,2})(?: minutes?)? (past|after|to|till|before) (\d{1,2})\b(?: ?(am|pm))?""").find(t)?.let { m ->
            val n = when (m.groupValues[1]) { "half" -> 30; "quarter" -> 15; else -> m.groupValues[1].toInt() }
            val h = m.groupValues[3].toInt(); val half = m.groupValues[4]
            if (h !in 1..12) return null
            if (m.groupValues[2] in listOf("past", "after")) return make(h, n, half)
            // quarter to twelve pm is 11:45 in the morning: step back over the whole clock
            val base = make(h, 0, half) ?: return null
            if (n !in 1..59) return null
            return if (base.sure) Clock((base.hour + 23) % 24, 60 - n, true) else Clock(if (h == 1) 12 else h - 1, 60 - n, false)
        }
        Regex("""\b(\d{1,2})[: ](\d{2})(?: ?(am|pm))?\b""").find(bare)?.let { m -> make(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3])?.let { return it } }
        Regex("""\b(\d{1,2})(\d{2})(?: ?(am|pm)| hours)?\b""").find(bare)?.let { m -> make(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3])?.let { return it } }
        Regex("""\b(\d{1,2}) ?(am|pm)\b""").find(bare)?.let { m -> make(m.groupValues[1].toInt(), 0, m.groupValues[2])?.let { return it } }
        Regex("""\b(?:at|for|my|the|to) (\d{1,2})(?: o'?clock)?\b""").find(bare)?.let { m -> return make(m.groupValues[1].toInt(), 0, "") }
        Regex("""\b(\d{1,2}) o'?clock\b""").find(bare)?.let { m -> return make(m.groupValues[1].toInt(), 0, "") }
        return null
    }

    private class Days(val mask: Int, val repeat: Boolean, val day: LocalDate?)
    private fun dayMask(t: String, today: LocalDate): Days {
        if (Regex("""\b(every ?day|daily|every (morning|night|evening)|each (day|morning))\b""").containsMatchIn(t)) return Days(Alarm.EVERY_DAY, true, null)
        var mask = 0; var repeat = false
        if (Regex("""\b(weekdays?|week days?|work ?days?)\b""").containsMatchIn(t)) { mask = mask or Alarm.WEEKDAYS; repeat = true }
        if (Regex("""\bweekends?\b""").containsMatchIn(t)) { mask = mask or Alarm.WEEKEND; repeat = true }
        val names = DayOfWeek.entries.associateWith { it.getDisplayName(TextStyle.FULL, Locale.US).lowercase() }
        val found = names.filter { Regex("""\b${it.value}s?\b""").containsMatchIn(t) }
        Regex("""\b(\w+day) (?:through|thru|to|until) (\w+day)\b""").find(t)?.let { m ->
            val a = names.entries.firstOrNull { it.value == m.groupValues[1] }?.key; val b = names.entries.firstOrNull { it.value == m.groupValues[2] }?.key
            if (a != null && b != null) { var d: DayOfWeek = a; while (true) { mask = mask or (1 shl (d.value - 1)); if (d == b) break; d = d.plus(1) }; return Days(mask, true, null) }
        }
        for (d in found.keys) mask = mask or (1 shl (d.value - 1))
        if (found.size > 1 || found.values.any { Regex("""\b${it}s\b""").containsMatchIn(t) } || found.isNotEmpty() && Regex("""\b(every|each)\b""").containsMatchIn(t)) repeat = true
        val one = if (!repeat && found.size == 1) found.keys.first() else null
        // a single day's name is its next coming, never today
        return Days(mask, repeat, one?.let { d -> today.plusDays(((d.value - today.dayOfWeek.value + 6) % 7 + 1).toLong()) })
    }

    private val SPAN = Regex("""\b(\d+(?:\.\d+)?|half an?|an?)(?: ?-? ?)(hours?|hrs?|minutes?|mins?|seconds?|secs?)\b(?: and a (half|quarter))?""")
    /** The length named in the words, in ms: "1 hour 30 minutes", "half an hour", "an hour and a half". */
    private fun span(t: String): Long? {
        var ms = 0.0; var any = false
        for (m in SPAN.findAll(t)) {
            val n = when (val g = m.groupValues[1]) { "a", "an" -> 1.0; "half a", "half an" -> 0.5; else -> g.toDouble() }
            val unit = m.groupValues[2].let { if (it.startsWith("h")) 3600_000.0 else if (it.startsWith("m")) 60_000.0 else 1000.0 }
            val extra = when (m.groupValues[3]) { "half" -> 0.5; "quarter" -> 0.25; else -> 0.0 }
            ms += (n + extra) * unit; any = true
        }
        return if (any) ms.toLong() else null
    }

    private val ONES = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
        "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen").withIndex().associate { it.value to it.index }
    private val TENS = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "ninety" to 90)
    private val FILL = setOf("a", "an", "the", "my", "set", "start", "new", "make", "create", "me", "please", "another", "for", "#", "minute", "hour", "second", "and", "up", "timer", "alarm", "at", "it", "to", "of", "that")
    /** Alarms and timers that belong to the house, not the clock. */
    private val OTHERS = Regex("""\b(house|home|security|burglar|fire|smoke|leak|car|smoker|surtur|panel|system)( \w+)? alarms?\b|\b(smoker|surtur)('s)?( \w+)? timers?\b|\b(arm|disarm)\b|\balarm (system|panel)\b""")

    /** Lower case, number words as digits, "a.m." as am, and none of the politeness. */
    fun tidy(said: String): String {
        var t = " " + said.lowercase().replace('’', '\'').replace(Regex("""\b([ap])\.? ?m\b\.?"""), "$1m") + " "
        t = t.replace(Regex("""(\d)([ap]m)\b"""), "$1 $2").replace(Regex("""(\d+)-(minute|hour|second)"""), "$1 $2")
        t = t.replace(Regex("""[^a-z0-9:.' ]"""), " ").replace(Regex("""\.(?!\d)"""), " ")
        val out = ArrayList<String>(); var lastWasTen = false
        for (w in t.split(' ').filter { it.isNotEmpty() }) {
            val one = ONES[w]; val ten = TENS[w]; val last = out.lastOrNull()
            when {
                // "twenty five" is one number; "six thirty" stays two, for the clock
                one != null && one in 1..9 && last != null && last.length == 2 && last.endsWith("0") && last[0] in '2'..'9' && lastWasTen -> { out[out.size - 1] = (last.toInt() + one).toString(); lastWasTen = false }
                one != null -> { out += if (w == "zero") "0" else "$one"; lastWasTen = false }
                ten != null -> { out += "$ten"; lastWasTen = true }
                else -> { out += w; lastWasTen = false }
            }
        }
        t = out.joinToString(" ").replace(Regex("""\b(\d+) and a half (hours?|minutes?|seconds?)\b"""), "$1.5 $2").replace(Regex("""\b(\d{1,2}) (?:oh|o|0) (\d)\b"""), "$1:0$2")
        t = t.replace(Regex("""^((hey|ok|okay) )?hafnir\b"""), "").replace(Regex("""\b(please|could you|can you|would you|will you)\b"""), " ")
        return t.replace(Regex(" +"), " ").trim()
    }
}
