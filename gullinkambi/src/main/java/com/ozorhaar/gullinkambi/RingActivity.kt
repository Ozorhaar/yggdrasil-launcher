package com.ozorhaar.gullinkambi

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalTime

/** The wake-up screen: dawn comes up over the hall while Gullinkambi crows. Snooze or rise; the volume keys snooze too. */
class RingActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val from = SystemClock.uptimeMillis()
    private lateinit var sky: DawnSky; private lateinit var time: TextView; private lateinit var title: TextView; private lateinit var snooze: TextView; private lateinit var rise: TextView
    private val tick = object : Runnable { override fun run() { frame(); main.postDelayed(this, 50L) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = 0; window.navigationBarColor = 0; window.setDecorFitsSystemWindows(false)
        val root = FrameLayout(this)
        sky = DawnSky(this); root.addView(sky, FrameLayout.LayoutParams(-1, -1))
        val top = Look.col(this).apply { gravity = Gravity.CENTER_HORIZONTAL }
        time = Look.text(this, "", 68f, Look.GOLD_HI, runic = true).apply { gravity = Gravity.CENTER; maxLines = 1 }; title = Look.text(this, "", 24f, Look.BONE, runic = true).apply { gravity = Gravity.CENTER }
        top.addView(time); top.addView(title, Look.lp(-1, -2, t = Look.dp(this, 10), l = Look.dp(this, 24), r = Look.dp(this, 24)))
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = Look.dp(this@RingActivity, 96) })
        val foot = Look.col(this).apply { setPadding(Look.dp(context, 28), 0, Look.dp(context, 28), Look.dp(context, 28)) }
        snooze = Look.button(this, "Snooze") { RingService.tell(this, RingService.SNOOZE) }.apply { textSize = 24f }
        foot.addView(snooze, LinearLayout.LayoutParams(-1, Look.dp(this, 92)))
        foot.addView(Look.button(this, "Rise", strong = true) { RingService.tell(this, RingService.STOP) }.apply { textSize = 26f; rise = this }, Look.lp(-1, Look.dp(this, 92), t = Look.dp(this, 16)))
        root.addView(foot, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        root.setOnApplyWindowInsetsListener { _, i -> val s = i.getInsets(WindowInsets.Type.systemBars()); foot.setPadding(foot.paddingLeft, 0, foot.paddingRight, Look.dp(this, 28) + s.bottom); i }
        setContentView(root)
        refresh()
    }

    private fun refresh() {
        val r = RingService.current ?: return finish()
        title.text = r.title
        val timerOnly = r.alarms.isEmpty()
        snooze.visibility = if (timerOnly) android.view.View.GONE else android.view.View.VISIBLE
        rise.text = if (timerOnly) "Done" else "Rise"
        snooze.text = "Snooze ${Clock.read(this).snoozeMinutes} min"
    }

    internal fun frame(at: Long = SystemClock.uptimeMillis() - from) {
        sky.dawn = 0.15f + 0.85f * (at / 60_000f).coerceIn(0f, 1f); sky.t = at
        val n = LocalTime.now(); val s = Words.time(n.hour, n.minute, DateFormat.is24HourFormat(this)); if (time.text.toString() != s) time.text = s
    }

    override fun onStart() { super.onStart(); RingService.changed = { main.post { refresh() } }; refresh(); main.post(tick) }
    override fun onStop() { main.removeCallbacks(tick); RingService.changed = null; super.onStop() }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (code != KeyEvent.KEYCODE_VOLUME_DOWN && code != KeyEvent.KEYCODE_VOLUME_UP) return super.onKeyDown(code, e)
        if (e.repeatCount == 0) RingService.tell(this, if (RingService.current?.alarms?.isEmpty() == true) RingService.STOP else RingService.SNOOZE)
        return true
    }
    /** Back leaves the alarm ringing in its notification rather than silencing it by accident. */
    @Deprecated("Deprecated in Java") override fun onBackPressed() { moveTaskToBack(true) }
}
