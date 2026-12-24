package com.ozorhaar.gullinkambi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

object Notices {
    const val RING_ID = 1
    private const val RING = "ring"; private const val QUIET = "missed"

    private fun manager(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).also { m ->
        // silent on purpose: RingService plays the sound itself, on the alarm volume
        m.createNotificationChannel(NotificationChannel(RING, "Ringing alarms and timers", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null); enableVibration(false); setBypassDnd(true); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        m.createNotificationChannel(NotificationChannel(QUIET, "Missed alarms", NotificationManager.IMPORTANCE_DEFAULT))
    }

    /** What's ringing; Android opens the wake-up screen from it when the phone is locked. */
    fun ringing(ctx: Context, title: String, text: String, canSnooze: Boolean): Notification {
        manager(ctx)
        val open = PendingIntent.getActivity(ctx, 2, Intent(ctx, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun act(what: String, code: Int) = PendingIntent.getService(ctx, code, Intent(ctx, RingService::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(ctx, RING).setSmallIcon(R.drawable.ic_comb).setContentTitle(title).setContentText(text)
            .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true).setColor(Look.GOLD)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open).setFullScreenIntent(open, true)
            .apply { if (canSnooze) addAction(Notification.Action.Builder(null, "Snooze", act(RingService.SNOOZE, 3)).build()) }
            .addAction(Notification.Action.Builder(null, "Stop", act(RingService.STOP, 4)).build()).build()
    }

    fun missed(ctx: Context, a: Alarm) {
        val open = PendingIntent.getActivity(ctx, 5, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager(ctx).notify(1000 + a.id, Notification.Builder(ctx, QUIET).setSmallIcon(R.drawable.ic_comb).setColor(Look.GOLD).setAutoCancel(true).setContentIntent(open)
            .setContentTitle("Missed alarm: ${Words.time(a.hour, a.minute, android.text.format.DateFormat.is24HourFormat(ctx))}")
            .setContentText(a.label.ifEmpty { "Nobody answered, or the phone was off." }).build())
    }

    /** May the wake-up screen open by itself over the lock screen? */
    fun fullScreen(ctx: Context) = android.os.Build.VERSION.SDK_INT < 34 || ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    fun allowed(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
}
