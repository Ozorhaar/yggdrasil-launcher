package com.ozorhaar.gullinkambi

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The clock itself: the dial and the alarms, the timers, and the stopwatch. */
class MainActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var scroll: ScrollView
    private lateinit var tabs: LinearLayout
    private var tab = ALARMS
    /** Redraws only what moves, between full rebuilds. */
    private var moving: ((Long) -> Unit)? = null
    private var every = 1000L
    private val tick = object : Runnable {
        override fun run() { val n = System.currentTimeMillis(); moving?.invoke(n); main.postDelayed(this, every - n % every) }
    }
    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> main.post { show() } }
    private val h24 get() = DateFormat.is24HourFormat(this)
    private fun dp(v: Int) = Look.dp(this, v)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        volumeControlStream = AudioManager.STREAM_ALARM
        window.statusBarColor = Look.NIGHT; window.navigationBarColor = Look.NIGHT; window.setDecorFitsSystemWindows(false)
        tab = b?.getInt(TAB) ?: intent.getIntExtra(TAB, ALARMS)
        val root = Look.col(this).apply { setBackgroundColor(Look.NIGHT) }
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; clipToPadding = false }
        tabs = Look.row(this).apply { setPadding(dp(12), dp(8), dp(12), dp(10)); setBackgroundColor(Look.NIGHT2) }
        root.addView(scroll, Look.lp(-1, 0, 1f)); root.addView(tabs, Look.lp(-1, -2))
        root.setOnApplyWindowInsetsListener { v, i -> val s = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); v.setPadding(s.left, s.top, s.right, s.bottom); i }
        setContentView(root)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (i.hasExtra(TAB)) tab = i.getIntExtra(TAB, ALARMS); show() }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt(TAB, tab) }
    override fun onStart() { super.onStart(); Clock.listen(this, changed); Clock.schedule(this); show() }
    override fun onStop() { Clock.unlisten(this, changed); main.removeCallbacks(tick); super.onStop() }
    override fun onRequestPermissionsResult(code: Int, p: Array<String>, r: IntArray) { super.onRequestPermissionsResult(code, p, r); show() }

    private fun edit(f: (State) -> State) { Clock.change(this, f) }

    internal fun show(to: Int = tab) {
        val same = to == tab && scroll.childCount > 0; val y = scroll.scrollY
        tab = to; moving = null; every = 1000L
        val s = Clock.read(this)
        val page = Look.col(this).apply { setPadding(dp(18), dp(14), dp(18), dp(28)) }
        when (tab) { TIMERS -> timers(page, s); WATCH -> stopwatch(page, s); else -> alarms(page, s) }
        scroll.removeAllViews(); scroll.addView(page)
        if (same) scroll.post { scroll.scrollTo(0, y) }
        tabs.removeAllViews()
        for ((i, n) in listOf("Alarms", "Timers", "Stopwatch").withIndex()) tabs.addView(
            Look.text(this, n, 16f, if (i == tab) Look.GOLD_HI else Look.ASH, runic = true).apply {
                gravity = Gravity.CENTER; minHeight = dp(48); isClickable = true; isFocusable = true; isSelected = i == tab
                background = Look.plate(this@MainActivity, if (i == tab) Look.fade(Look.GOLD, 0.16f) else 0, if (i == tab) Look.GOLD else 0)
                setOnClickListener { show(i) }
            }, Look.lp(0, -2, 1f, l = dp(4), r = dp(4)))
        main.removeCallbacks(tick); main.post(tick)
    }

    // ------------------------------------------------------------------ alarms
    private fun alarms(page: LinearLayout, s: State) {
        val dial = Dial(this)
        page.addView(dial, Look.lp(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val time = Look.text(this, "", 44f, Look.GOLD_HI, runic = true); val day = Look.text(this, "", 16f, Look.BONE, runic = true); val until = Look.text(this, "", 15f, Look.FROST)
        for ((v, t) in listOf(time to 14, day to 6, until to 10)) page.addView(v, Look.lp(-2, -2, t = dp(t)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        moving = { n ->
            val z = Instant.ofEpochMilli(n).atZone(Clock.zone); dial.zone = Clock.zone; dial.now = n
            val next = s.nextAlarm(); dial.next = next?.at ?: 0L
            time.text = Words.time(z.hour, z.minute, h24)
            day.text = DAYS[z.dayOfWeek.value % 7] + " · " + z.format(DateTimeFormatter.ofPattern("MMMM d", Locale.US))
            until.text = when {
                next == null -> "No alarm set"
                next.snoozed -> "Snoozing for ${Words.until(next.at - n)}"
                else -> "Gullinkambi crows in ${Words.until(next.at - n)}"
            }
        }
        warnings(page)
        page.addView(Look.button(this, "New alarm", strong = true) { AlarmSheet(this, null, s) { a -> edit { it.put(a, System.currentTimeMillis(), Clock.zone) } }.show() }, Look.lp(-1, -2, t = dp(20), b = dp(4)))
        for (a in s.alarms) page.addView(alarmCard(a, s), Look.lp(-1, -2, t = dp(10)))
        page.addView(Look.text(this, "When he crows", 15f, Look.GOLD, runic = true), Look.lp(-2, -2, t = dp(26), b = dp(4)))
        page.addView(setting("Snooze for", "${s.snoozeMinutes} minutes") { edit { val l = listOf(5, 10, 15, 20, 30); it.copy(snoozeMinutes = l[(l.indexOf(it.snoozeMinutes) + 1) % l.size]) } })
        page.addView(setting("Start softly", if (s.gentle) "Grows louder over 45 seconds" else "Full volume at once") { edit { it.copy(gentle = !it.gentle) } })
    }

    private fun setting(name: String, value: String, tap: () -> Unit): View = Look.row(this).apply {
        minimumHeight = dp(52); isClickable = true; isFocusable = true; background = Look.plate(context, 0, 0); setPadding(dp(4), 0, dp(4), 0)
        addView(Look.text(context, name, 16f), Look.lp(0, -2, 1f)); addView(Look.text(context, value, 15f, Look.FROST)); setOnClickListener { tap() }
    }

    private fun alarmCard(a: Alarm, s: State): View {
        val now = System.currentTimeMillis(); val ink = if (a.on) Look.GOLD_HI else Look.ASH
        val words = Look.col(this)
        words.addView(Look.text(this, Words.time(a.hour, a.minute, h24), 32f, ink, runic = true))
        val when_ = when {
            a.snoozed && a.on -> Instant.ofEpochMilli(a.at).atZone(Clock.zone).let { "Snoozing until ${Words.time(it.hour, it.minute, h24)}" }
            a.days != 0 -> Words.days(a.days) + if (a.on && a.skip != Alarm.NO_DATE && a.skip >= Instant.ofEpochMilli(now).atZone(Clock.zone).toLocalDate().toEpochDay()) " · skipping " + java.time.LocalDate.ofEpochDay(a.skip).format(DateTimeFormatter.ofPattern("EEE", Locale.US)) else ""
            a.on -> Words.day(a.at, now, Clock.zone).replaceFirstChar { it.uppercase() }
            else -> "Once"
        }
        words.addView(Look.text(this, listOf(a.label, when_).filter { it.isNotEmpty() }.joinToString(" · "), 14f, if (a.on) Look.BONE else Look.ASH), Look.lp(-2, -2, t = dp(6)))
        return Look.row(this).apply {
            background = Look.plate(context, Look.NIGHT2, if (a.on) Look.fade(Look.GOLD, 0.7f) else Look.IRON); setPadding(dp(18), dp(14), dp(10), dp(14))
            isClickable = true; isFocusable = true
            addView(words, Look.lp(0, -2, 1f))
            addView(Shield(context).apply {
                on = a.on; contentDescription = "Alarm ${Words.time(a.hour, a.minute)}"
                setOnClickListener { edit { it.turn(a.id, !a.on, System.currentTimeMillis(), Clock.zone) } }
            })
            setOnClickListener {
                AlarmSheet(this@MainActivity, a, s,
                    onSkip = if (a.on && a.days != 0 && !a.snoozed) ({ edit { it.skipNext(a.id, System.currentTimeMillis(), Clock.zone) } }) else null,
                    onDelete = { edit { it.drop(a.id) } }) { b -> edit { it.put(b, System.currentTimeMillis(), Clock.zone) } }.show()
            }
        }
    }

    /** Anything on the phone that would keep an alarm from being seen or heard. */
    private fun warnings(page: LinearLayout) {
        fun warn(text: String, act: String, go: () -> Unit) = page.addView(Look.col(this).apply {
            background = Look.plate(context, Look.fade(Look.EMBER, 0.14f), Look.EMBER); setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(Look.text(context, text, 15f)); addView(Look.button(context, act) { go() }, Look.lp(-2, -2, t = dp(10)))
        }, Look.lp(-1, -2, t = dp(16)))
        if (!Notices.allowed(this)) warn("Notifications are off, so the wake-up screen can't open. Alarms would only sound.", "Allow notifications") {
            if (Build.VERSION.SDK_INT >= 33 && !asked) { asked = true; requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1) }
            else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        } else if (Build.VERSION.SDK_INT >= 34 && !Notices.fullScreen(this)) warn("Android isn't letting the wake-up screen open over the lock screen.", "Allow it") {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
        }
        if (getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) <= 1) warn("The phone's alarm volume is all the way down.", "Raise it") {
            getSystemService(AudioManager::class.java).let { it.setStreamVolume(AudioManager.STREAM_ALARM, it.getStreamMaxVolume(AudioManager.STREAM_ALARM) * 3 / 4, AudioManager.FLAG_SHOW_UI) }
            show()
        }
    }
    private var asked = false

    // ------------------------------------------------------------------ timers
    private fun timers(page: LinearLayout, s: State) {
        page.addView(Look.text(this, "Timers", 30f, Look.GOLD_HI, runic = true), Look.lp(-2, -2, t = dp(8), b = dp(16)))
        val faces = ArrayList<Triple<Timer, Burn, TextView>>()
        for (t in s.timers) {
            val burn = Burn(this).apply { lit = t.running }; val left = Look.text(this, "", 38f, if (t.running) Look.GOLD_HI else Look.ASH, runic = true)
            faces += Triple(t, burn, left)
            page.addView(Look.row(this).apply {
                background = Look.plate(context, Look.NIGHT2, Look.fade(Look.GOLD, 0.6f)); setPadding(dp(14), dp(14), dp(14), dp(14))
                addView(burn, Look.lp(dp(72), dp(72), r = dp(16)))
                addView(Look.col(context).apply {
                    addView(left); addView(Look.text(context, t.label.replaceFirstChar { it.uppercase() }.ifEmpty { Words.span(t.total) }, 14f), Look.lp(-2, -2, t = dp(4)))
                    addView(Look.row(context).apply {
                        addView(Look.button(context, if (t.running) "Pause" else "Go on") { edit { it.toggleTimer(t.id, System.currentTimeMillis()) } }, Look.lp(0, -2, 1f, r = dp(8)))
                        addView(Look.button(context, "End") { edit { it.dropTimer(t.id) } }, Look.lp(0, -2, 1f))
                    }, Look.lp(-1, -2, t = dp(12)))
                }, Look.lp(0, -2, 1f))
            }, Look.lp(-1, -2, b = dp(12)))
        }
        if (s.timers.isEmpty()) page.addView(Look.text(this, "Nothing on the fire. Pick a length to start one.", 16f, Look.ASH), Look.lp(-2, -2, b = dp(18)))
        for (line in listOf(listOf(1, 3, 5), listOf(10, 15, 20), listOf(30, 45, 60))) page.addView(Look.row(this).apply {
            for (m in line) addView(Look.button(context, if (m == 60) "1 hour" else "$m min") { edit { it.addTimer(m * 60_000L, "", System.currentTimeMillis()) } }, Look.lp(0, dp(60), 1f, l = dp(4), r = dp(4)))
        }, Look.lp(-1, -2, t = dp(8)))
        page.addView(Look.button(this, "Another length", strong = true) { TimerSheet(this) { ms, l -> edit { it.addTimer(ms, l, System.currentTimeMillis()) } }.show() }, Look.lp(-1, -2, t = dp(18), l = dp(4), r = dp(4)))
        moving = { n -> for ((t, burn, left) in faces) { val r = t.remaining(n); left.text = Words.count(r); burn.left = r / t.total.toFloat() } }
        if (s.timers.any { it.running }) every = 200L
    }

    // ------------------------------------------------------------------ stopwatch
    private fun stopwatch(page: LinearLayout, s: State) {
        val w = s.watch
        page.addView(Look.text(this, "Stopwatch", 30f, Look.GOLD_HI, runic = true), Look.lp(-2, -2, t = dp(8)))
        val face = Look.text(this, "", 62f, Look.BONE, runic = true)
        page.addView(face, Look.lp(-2, -2, t = dp(56), b = dp(48)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        fun set(f: (Stopwatch, Long) -> Stopwatch) = edit { it.copy(watch = f(it.watch, System.currentTimeMillis())) }
        page.addView(Look.row(this).apply {
            val fresh = !w.running && w.banked == 0L
            addView(Look.button(context, if (w.running) "Lap" else "Clear") { set { x, n -> if (x.running) x.copy(laps = x.laps + x.elapsed(n)) else Stopwatch() } }.apply { isEnabled = !fresh; alpha = if (fresh) 0.4f else 1f }, Look.lp(0, dp(68), 1f, r = dp(12)))
            addView(Look.button(context, if (w.running) "Stop" else if (fresh) "Start" else "Go on", strong = true) { set { x, n -> if (x.running) x.copy(startedAt = 0L, banked = x.elapsed(n)) else x.copy(startedAt = n) } }, Look.lp(0, dp(68), 1f))
        }, Look.lp(-1, -2))
        for (i in w.laps.indices.reversed()) page.addView(Look.row(this).apply {
            minimumHeight = dp(46)
            addView(Look.text(context, "Lap ${i + 1}", 16f, Look.ASH), Look.lp(0, -2, 1f))
            addView(Look.text(context, Words.watch(w.laps[i] - (if (i > 0) w.laps[i - 1] else 0L)), 18f, Look.GOLD_HI, runic = true), Look.lp(0, -2, 1f))
            addView(Look.text(context, Words.watch(w.laps[i]), 16f, Look.BONE).apply { gravity = Gravity.END }, Look.lp(0, -2, 1f))
        }, Look.lp(-1, -2, t = if (i == w.laps.lastIndex) dp(24) else 0))
        moving = { n -> face.text = Words.watch(w.elapsed(n)) }
        if (w.running) every = 100L
    }

    companion object {
        const val TAB = "tab"; const val ALARMS = 0; const val TIMERS = 1; const val WATCH = 2
        /** Old Norse day names, Sunday first, as on the runestone clock. */
        private val DAYS = arrayOf("Sunnudagr", "Manadagr", "Tysdagr", "Odinsdagr", "Thorsdagr", "Frjadagr", "Laugardagr")
    }
}
