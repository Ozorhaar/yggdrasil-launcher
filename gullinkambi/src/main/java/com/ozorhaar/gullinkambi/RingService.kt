package com.ozorhaar.gullinkambi

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager

/**
 * Sounds the alarm until it's answered. A foreground service, since Android 17 only lets those play from the
 * background. After ten minutes unanswered an alarm snoozes itself, three times at most, then counts as missed.
 */
class RingService : Service() {
    /** What rings right now: the alarms and the finished timers. */
    class Ringing(val alarms: List<Alarm>, val timers: List<Timer>) {
        val title get() = when {
            alarms.isNotEmpty() -> alarms.last().label.ifEmpty { "Gullinkambi crows" }
            else -> timers.last().label.ifEmpty { Words.span(timers.last().total) }.replaceFirstChar { it.uppercase() } + " timer"
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var fallback: android.media.Ringtone? = null
    private var lock: PowerManager.WakeLock? = null
    private var startedAt = 0L
    private val giveUp = Runnable { unanswered() }
    private var gentle = false
    private var hushed = false
    private val louder = object : Runnable {
        override fun run() { level(); if (gentle && SystemClock.elapsedRealtime() - startedAt < GENTLE_MS) main.postDelayed(this, 250L) }
    }
    private fun level() {
        val k = if (gentle) ((SystemClock.elapsedRealtime() - startedAt) / GENTLE_MS.toFloat()).coerceIn(0f, 1f) else 1f
        val v = (0.06f + 0.94f * k * k).coerceAtMost(if (hushed) HUSH else 1f)
        runCatching { player?.setVolume(v, v) }
        runCatching { fallback?.volume = v }
    }

    /**
     * Someone else needs to be heard for a moment, Hafnir listening for "snooze" or a phone call: ring softly, never
     * silently, and not for longer than [HUSH_MS], so nothing can talk an alarm out of waking anyone.
     */
    private val focus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            .setWillPauseWhenDucked(true)                          // so we are told, and do the softening ourselves
            .setOnAudioFocusChangeListener({ hush(it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) }, main)
            .build()
    }
    private val unhush = Runnable { hush(false) }
    private fun hush(on: Boolean) {
        main.removeCallbacks(unhush); hushed = on; level()
        if (on) main.postDelayed(unhush, HUSH_MS)
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        val now = System.currentTimeMillis()
        when (i?.action) {
            RING -> {
                val s = Clock.read(this)
                val ids = i.getIntArrayExtra("alarms") ?: IntArray(0)
                val timers = (i.getStringArrayExtra("timers") ?: emptyArray()).map { it.split('|', limit = 3).let { p -> Timer(p[0].toInt(), p[1].toLong(), p[2]) } }
                val before = current
                val r = Ringing(((before?.alarms ?: emptyList()) + s.alarms.filter { it.id in ids }).distinctBy { it.id }, (before?.timers ?: emptyList()) + timers)
                if (r.alarms.isEmpty() && r.timers.isEmpty()) { if (before == null) quietStart() ; return START_NOT_STICKY }
                current = r
                val text = Words.time(java.time.LocalTime.now().hour, java.time.LocalTime.now().minute, android.text.format.DateFormat.is24HourFormat(this))
                startForeground(Notices.RING_ID, Notices.ringing(this, r.title, text, r.alarms.isNotEmpty()), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                if (lock == null) lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gullinkambi:ring").apply { acquire(GIVE_UP_MS + 60_000L) }
                sound(r, s.gentle && r.alarms.isNotEmpty())
                main.removeCallbacks(giveUp); main.postDelayed(giveUp, GIVE_UP_MS)
                changed?.invoke()
                return START_REDELIVER_INTENT                      // killed while ringing: Android starts it again with the same alarm
            }
            STOP -> { answer(now); return START_NOT_STICKY }
            SNOOZE -> { snooze(now, i.getIntExtra("minutes", 0)); return START_NOT_STICKY }
        }
        if (current == null) stopSelf()
        return START_NOT_STICKY
    }

    /** Started for an alarm deleted a moment before: Android still wants the notification it was promised. */
    private fun quietStart() {
        startForeground(Notices.RING_ID, Notices.ringing(this, "Gullinkambi", "", false), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        end()
    }

    private fun answer(now: Long) {
        val r = current
        if (r != null) Clock.change(this) { s -> r.alarms.fold(s) { st, a -> st.answered(a.id, now, Clock.zone) } }
        end()
    }

    private fun snooze(now: Long, minutes: Int, auto: Boolean = false) {
        val r = current
        if (r != null) Clock.change(this) { s ->
            val until = (now / 60_000 + (if (minutes > 0) minutes else s.snoozeMinutes)) * 60_000L
            r.alarms.fold(s) { st, a -> st.snooze(a.id, until, auto) }
        }
        end()
    }

    private fun unanswered() {
        val r = current ?: return end()
        val now = System.currentTimeMillis()
        val spent = Clock.read(this).alarms.filter { a -> r.alarms.any { it.id == a.id } }.any { it.autoSnoozes >= 3 }
        if (r.alarms.isNotEmpty() && !spent) snooze(now, 0, auto = true)
        else { r.alarms.forEach { Notices.missed(this, it) }; answer(now) }
    }

    private fun end() {
        current = null
        silence()
        main.removeCallbacksAndMessages(null)
        lock?.let { if (it.isHeld) it.release() }; lock = null
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
        changed?.invoke()
    }

    override fun onDestroy() { silence(); lock?.let { if (it.isHeld) it.release() }; super.onDestroy() }

    private fun silence() {
        main.removeCallbacks(louder); main.removeCallbacks(unhush); hushed = false
        getSystemService(AudioManager::class.java).abandonAudioFocusRequest(focus)
        player?.let { runCatching { it.stop() }; it.release() }; player = null
        fallback?.stop(); fallback = null
        getSystemService(VibratorManager::class.java).defaultVibrator.cancel()
    }

    private fun sound(r: Ringing, gentle: Boolean) {
        silence()
        startedAt = SystemClock.elapsedRealtime(); this.gentle = gentle
        getSystemService(AudioManager::class.java).requestAudioFocus(focus)    // music steps aside; refused or not, we ring
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val key = r.alarms.lastOrNull()?.sound ?: "heimdall"
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(attrs)
                resources.openRawResourceFd(Sounds.of(key).res).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                isLooping = true
                if (gentle) setVolume(0.06f, 0.06f)
                setOnErrorListener { _, _, _ -> phoneSound(attrs); true }
                prepare(); start()
            }
            if (gentle) main.post(louder)
        } catch (_: Exception) { phoneSound(attrs) }
        if (r.alarms.isEmpty() || r.alarms.any { it.vibrate })
            runCatching { getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(
                VibrationEffect.createWaveform(longArrayOf(if (gentle) 8000 else 300, 500, 250, 500, 1400), 1), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)) }
    }

    /** Our own sound failed: the phone's alarm sound, because something has to ring. */
    private fun phoneSound(attrs: AudioAttributes) {
        runCatching { player?.release() }; player = null
        fallback = runCatching { RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))?.apply { audioAttributes = attrs; isLooping = true; play() } }.getOrNull()
    }

    companion object {
        const val RING = "ring"; const val STOP = "stop"; const val SNOOZE = "snooze"
        private const val GIVE_UP_MS = 10 * 60_000L
        private const val GENTLE_MS = 45_000L
        private const val HUSH = 0.08f
        private const val HUSH_MS = 30_000L

        @Volatile var current: Ringing? = null; private set
        /** The wake-up screen, told when what's ringing changes. */
        @Volatile var changed: (() -> Unit)? = null

        fun ring(ctx: Context, alarms: List<Alarm>, timers: List<Timer>) {
            ctx.startForegroundService(Intent(ctx, RingService::class.java).setAction(RING)
                .putExtra("alarms", alarms.map { it.id }.toIntArray()).putExtra("timers", timers.map { "${it.id}|${it.total}|${it.label}" }.toTypedArray()))
        }
        /** Answers what's ringing. Only while it rings, so the service is already up and may be reached from the background. */
        fun tell(ctx: Context, what: String, minutes: Int = 0) {
            if (current != null) ctx.startService(Intent(ctx, RingService::class.java).setAction(what).putExtra("minutes", minutes))
        }
    }
}
