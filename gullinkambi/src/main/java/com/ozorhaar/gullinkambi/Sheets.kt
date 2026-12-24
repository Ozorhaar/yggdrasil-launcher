package com.ozorhaar.gullinkambi

import android.app.Dialog
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalTime

/** A carved plate rising from the foot of the screen. */
open class Sheet(ctx: Context) : Dialog(ctx, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar) {
    protected val page: LinearLayout = Look.col(ctx).apply { setPadding(dp(20), dp(20), dp(20), dp(20)) }
    protected fun dp(v: Int) = Look.dp(context, v)
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContentView(ScrollView(context).apply { background = Look.plate(context, Look.NIGHT2, Look.GOLD, 18f, 1.5f); addView(page) })
        window?.apply { setBackgroundDrawable(null); setLayout(-1, -2); setGravity(Gravity.BOTTOM); setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }
    }
    protected fun wheel(max: Int, min: Int, at: Int, two: Boolean = true, name: String) = NumberPicker(context).apply {
        minValue = min; maxValue = max; wrapSelectorWheel = true
        // spelled out rather than a formatter, which NumberPicker forgets for the first number shown
        if (two) displayedValues = Array(max - min + 1) { "%02d".format(min + it) }
        value = at
        setTextColor(Look.GOLD_HI); textSize = 30f * resources.displayMetrics.scaledDensity; contentDescription = name
    }
    protected fun name(hint: String, was: String) = EditText(context).apply {
        setHint(hint); setText(was); textSize = 17f; setTextColor(Look.BONE); setHintTextColor(Look.ASH); isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; filters = arrayOf(InputFilter.LengthFilter(40))
        background = Look.plate(context, Look.NIGHT, Look.IRON); setPadding(dp(14), dp(12), dp(14), dp(12)); minHeight = dp(48)
    }
}

/** Makes or changes an alarm. */
class AlarmSheet(ctx: Context, private val was: Alarm?, s: State, private val onSkip: (() -> Unit)? = null, private val onDelete: (() -> Unit)? = null, private val onSave: (Alarm) -> Unit) : Sheet(ctx) {
    private var days = was?.days ?: 0
    private var sound = was?.sound ?: s.alarms.lastOrNull()?.sound ?: Sounds.DEFAULT
    private var vibrate = was?.vibrate ?: true
    private var player: MediaPlayer? = null

    init {
        val h24 = DateFormat.is24HourFormat(ctx); val start = was?.time ?: LocalTime.of(6, 30)
        val hour = if (h24) wheel(23, 0, start.hour, name = "Hour") else wheel(12, 1, (start.hour + 11) % 12 + 1, two = false, name = "Hour")
        val minute = wheel(59, 0, start.minute, name = "Minute")
        val half = if (h24) null else wheel(1, 0, start.hour / 12, two = false, name = "Morning or afternoon").apply { wrapSelectorWheel = false; displayedValues = arrayOf("AM", "PM") }
        page.addView(Look.text(ctx, if (was == null) "New alarm" else "Alarm", 22f, Look.GOLD_HI, runic = true))
        page.addView(Look.row(ctx).apply {
            gravity = Gravity.CENTER
            for (v in listOfNotNull(hour, minute, half)) addView(v, Look.lp(dp(84), dp(168), l = dp(6), r = dp(6)))
        }, Look.lp(-1, -2, t = dp(8)))

        val line = Look.text(ctx, "", 14f, Look.FROST)
        val chips = ArrayList<TextView>()
        fun paint() {
            line.text = if (days == 0) "Rings once" else Words.days(days)
            chips.forEachIndexed { i, c -> val on = days and (1 shl i) != 0; c.setTextColor(if (on) Look.NIGHT else Look.BONE); c.background = Look.plate(ctx, if (on) Look.GOLD else Look.NIGHT, if (on) Look.GOLD_HI else Look.IRON, 24f); c.isSelected = on }
        }
        page.addView(line, Look.lp(-2, -2, t = dp(10), b = dp(8)))
        val row = Look.row(ctx)
        for ((i, d) in listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").withIndex()) row.addView(Look.text(ctx, d, 15f).apply {
            gravity = Gravity.CENTER; isClickable = true; isFocusable = true; setOnClickListener { days = days xor (1 shl i); paint() }; chips += this
        }, Look.lp(0, dp(48), 1f, l = dp(2), r = dp(2)))
        page.addView(row, Look.lp(-1, -2)); paint()

        val label = name("Name (optional)", was?.label.orEmpty()); page.addView(label, Look.lp(-1, -2, t = dp(16)))
        val snd = Look.button(ctx, "") {}; fun named() { snd.text = "Sound: ${Sounds.of(sound).name}" }; named()
        snd.setOnClickListener { val i = Sounds.ALL.indexOfFirst { it.key == sound }; sound = Sounds.ALL[(i + 1) % Sounds.ALL.size].key; named(); play() }
        page.addView(snd, Look.lp(-1, -2, t = dp(12)))
        page.addView(Look.row(ctx).apply {
            addView(Look.text(ctx, "Vibrate", 16f), Look.lp(0, -2, 1f))
            addView(Shield(ctx).apply { on = vibrate; contentDescription = "Vibrate"; setOnClickListener { vibrate = !vibrate; on = vibrate } })
        }, Look.lp(-1, -2, t = dp(8)))
        if (onSkip != null) page.addView(Look.button(ctx, "Skip the next one") { onSkip.invoke(); dismiss() }, Look.lp(-1, -2, t = dp(8)))
        page.addView(Look.row(ctx).apply {
            addView(Look.button(ctx, if (was == null) "Cancel" else "Delete") { onDelete?.invoke(); dismiss() }, Look.lp(0, -2, 1f, r = dp(12)))
            addView(Look.button(ctx, "Save", strong = true) {
                hour.clearFocus(); minute.clearFocus()                    // a number being typed counts too
                val h = if (half == null) hour.value else hour.value % 12 + 12 * half.value
                val moved = was == null || was.hour != h || was.minute != minute.value || was.days != days
                onSave((was ?: Alarm(0, h, 0)).copy(hour = h, minute = minute.value, days = days, label = label.text.toString().trim(), sound = sound, vibrate = vibrate, on = true,
                    date = if (moved) Alarm.NO_DATE else was!!.date, skip = if (moved) Alarm.NO_DATE else was!!.skip))
                dismiss()
            }, Look.lp(0, -2, 1f))
        }, Look.lp(-1, -2, t = dp(18)))
        setOnDismissListener { hush() }
    }

    private fun hush() { player?.release(); player = null }
    /** A few seconds of the sound, at the alarm volume it will have. */
    private fun play() {
        hush()
        runCatching {
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                context.resources.openRawResourceFd(Sounds.of(sound).res).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setOnCompletionListener { hush() }; prepare(); start()
            }
        }
    }
}

/** A timer of any length up to a day. */
class TimerSheet(ctx: Context, onStart: (Long, String) -> Unit) : Sheet(ctx) {
    init {
        val h = wheel(23, 0, 0, name = "Hours"); val m = wheel(59, 0, 10, name = "Minutes"); val s = wheel(59, 0, 0, name = "Seconds")
        page.addView(Look.text(ctx, "New timer", 22f, Look.GOLD_HI, runic = true))
        page.addView(Look.row(ctx).apply {
            gravity = Gravity.CENTER
            for ((v, n) in listOf(h to "hours", m to "minutes", s to "seconds")) addView(Look.col(ctx).apply {
                gravity = Gravity.CENTER_HORIZONTAL; addView(v, Look.lp(dp(84), dp(168))); addView(Look.text(ctx, n, 13f, Look.ASH)) }, Look.lp(-2, -2, l = dp(6), r = dp(6)))
        }, Look.lp(-1, -2, t = dp(8)))
        val label = name("Name (optional)", ""); page.addView(label, Look.lp(-1, -2, t = dp(16)))
        page.addView(Look.row(ctx).apply {
            addView(Look.button(ctx, "Cancel") { dismiss() }, Look.lp(0, -2, 1f, r = dp(12)))
            addView(Look.button(ctx, "Start", strong = true) {
                for (w in listOf(h, m, s)) w.clearFocus()
                val ms = (h.value * 3600L + m.value * 60L + s.value) * 1000L
                if (ms > 0) { onStart(ms, label.text.toString().trim()); dismiss() }
            }, Look.lp(0, -2, 1f))
        }, Look.lp(-1, -2, t = dp(18)))
    }
}
