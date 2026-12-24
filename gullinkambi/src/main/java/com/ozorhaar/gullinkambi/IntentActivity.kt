package com.ozorhaar.gullinkambi

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.widget.Toast
import java.util.Calendar

/** Android's standard clock requests, so any assistant or app that can set an alarm can set one here. No screen of its own. */
class IntentActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        runCatching { handle(intent) }.onFailure { open(MainActivity.ALARMS) }
        finish()
    }

    private fun open(tab: Int) = startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.TAB, tab))
    private fun say(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun handle(i: Intent) {
        val now = System.currentTimeMillis()
        val quiet = i.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)
        val label = i.getStringExtra(AlarmClock.EXTRA_MESSAGE).orEmpty().take(60)
        // the open door only shows the lists; anything that changes the clock must come through the guarded one
        if (componentName.className.endsWith("ShowActivity")) return open(if (i.action == AlarmClock.ACTION_SHOW_TIMERS) MainActivity.TIMERS else MainActivity.ALARMS)
        when (i.action) {
            AlarmClock.ACTION_SET_ALARM -> {
                val h = i.getIntExtra(AlarmClock.EXTRA_HOUR, -1); val m = i.getIntExtra(AlarmClock.EXTRA_MINUTES, 0)
                if (h !in 0..23 || m !in 0..59) return open(MainActivity.ALARMS)
                val days = (i.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS) ?: arrayListOf()).filter { it in 1..7 }
                    .fold(0) { mask, d -> mask or (1 shl (if (d == Calendar.SUNDAY) 6 else d - 2)) }
                val s = Clock.change(this) { it.put(Alarm(0, h, m, days, label = label, vibrate = i.getBooleanExtra(AlarmClock.EXTRA_VIBRATE, true)), now, Clock.zone) }
                val a = s.alarms.maxBy { it.id }
                say("Alarm set for ${Words.time(h, m)} ${if (days != 0) Words.spokenDays(days) else Words.day(a.at, now, Clock.zone)}")
                if (!quiet) open(MainActivity.ALARMS)
            }
            AlarmClock.ACTION_SET_TIMER -> {
                val sec = i.getIntExtra(AlarmClock.EXTRA_LENGTH, 0)
                if (sec !in 1..86_400) return open(MainActivity.TIMERS)
                Clock.change(this) { it.addTimer(sec * 1000L, label, now) }
                say("Timer: ${Words.span(sec * 1000L)}")
                if (!quiet) open(MainActivity.TIMERS)
            }
            AlarmClock.ACTION_DISMISS_ALARM, AlarmClock.ACTION_DISMISS_TIMER -> if (RingService.current != null) RingService.tell(this, RingService.STOP) else open(if (i.action == AlarmClock.ACTION_DISMISS_TIMER) MainActivity.TIMERS else MainActivity.ALARMS)
            AlarmClock.ACTION_SNOOZE_ALARM -> RingService.tell(this, RingService.SNOOZE, i.getIntExtra(AlarmClock.EXTRA_ALARM_SNOOZE_DURATION, 0).coerceIn(0, 60))
            else -> open(MainActivity.ALARMS)
        }
    }
}
