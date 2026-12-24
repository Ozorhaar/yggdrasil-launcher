package com.ozorhaar.gullinkambi

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId

/**
 * Keeps the clock's state and tells Android when to wake it. Everything is in device-protected storage, so
 * alarms still ring after a restart in the night, before the phone has been unlocked.
 */
object Clock {
    private const val KEY = "state"
    private fun prefs(ctx: Context): SharedPreferences =
        ctx.createDeviceProtectedStorageContext().getSharedPreferences("clock", Context.MODE_PRIVATE)

    val zone: ZoneId get() = ZoneId.systemDefault()

    @Synchronized fun read(ctx: Context): State = prefs(ctx).getString(KEY, null)?.let { runCatching { decode(JSONObject(it)) }.getOrNull() } ?: State()

    /** Changes the state, saves it at once (an alarm must not be lost to a crash) and sets the next wake-up. */
    @Synchronized fun change(ctx: Context, f: (State) -> State): State {
        val s = f(read(ctx))
        prefs(ctx).edit().putString(KEY, encode(s).toString()).commit()
        schedule(ctx, s)
        return s
    }

    /** One wake-up, for whatever comes next. As an alarm clock, Android never delays it, even in deep sleep. */
    fun schedule(ctx: Context, s: State = read(ctx)) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, WakeReceiver::class.java).setAction(WakeReceiver.WAKE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val at = s.nextEvent()
        if (at == null) { am.cancel(pi); return }
        val show = PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
    }

    fun listen(ctx: Context, l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs(ctx).registerOnSharedPreferenceChangeListener(l)
    fun unlisten(ctx: Context, l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs(ctx).unregisterOnSharedPreferenceChangeListener(l)

    fun encode(s: State): JSONObject = JSONObject()
        .put("alarms", JSONArray(s.alarms.map { a ->
            JSONObject().put("id", a.id).put("h", a.hour).put("m", a.minute).put("days", a.days).put("date", a.date).put("label", a.label).put("on", a.on)
                .put("sound", a.sound).put("vibrate", a.vibrate).put("skip", a.skip).put("at", a.at).put("snoozed", a.snoozed).put("auto", a.autoSnoozes)
        }))
        .put("timers", JSONArray(s.timers.map { t -> JSONObject().put("id", t.id).put("total", t.total).put("label", t.label).put("end", t.endAt).put("left", t.left) }))
        .put("watch", JSONObject().put("start", s.watch.startedAt).put("banked", s.watch.banked).put("laps", JSONArray(s.watch.laps)))
        .put("snooze", s.snoozeMinutes).put("gentle", s.gentle).put("next", s.nextId)

    fun decode(o: JSONObject): State {
        fun <T> each(k: String, f: (JSONObject) -> T): List<T> = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { f(a.getJSONObject(it)) } } ?: emptyList()
        val w = o.optJSONObject("watch") ?: JSONObject()
        return State(
            each("alarms") {
                Alarm(it.getInt("id"), it.getInt("h"), it.getInt("m"), it.optInt("days"), it.optLong("date", Alarm.NO_DATE), it.optString("label"), it.optBoolean("on", true),
                    it.optString("sound", Sounds.DEFAULT), it.optBoolean("vibrate", true), it.optLong("skip", Alarm.NO_DATE), it.optLong("at"), it.optBoolean("snoozed"), it.optInt("auto"))
            },
            each("timers") { Timer(it.getInt("id"), it.getLong("total"), it.optString("label"), it.optLong("end"), it.optLong("left")) },
            Stopwatch(w.optLong("start"), w.optLong("banked"), w.optJSONArray("laps")?.let { a -> (0 until a.length()).map { a.getLong(it) } } ?: emptyList()),
            o.optInt("snooze", 10), o.optBoolean("gentle", true), o.optInt("next", 1),
        )
    }
}
