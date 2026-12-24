package com.ozorhaar.gullinkambi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Android's wake-up calls: an alarm or timer is due, the phone restarted, or its clock or time zone changed. */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val now = System.currentTimeMillis()
        when (i.action) {
            WAKE -> {}
            Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> Clock.change(ctx) { it.rescheduled(now, Clock.zone) }
            else -> return
        }
        var fired: State.Fired? = null
        Clock.change(ctx) { s -> s.fire(now, Clock.zone).also { fired = it }.state }
        val f = fired ?: return
        f.missed.forEach { Notices.missed(ctx, it) }
        if (f.ring.isNotEmpty() || f.timers.isNotEmpty()) RingService.ring(ctx, f.ring, f.timers)
    }
    companion object { const val WAKE = "com.ozorhaar.gullinkambi.WAKE" }
}
