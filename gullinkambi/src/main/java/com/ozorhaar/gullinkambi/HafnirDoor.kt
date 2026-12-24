package com.ozorhaar.gullinkambi

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle

/**
 * Where Hafnir hands over what it heard: call("content://com.ozorhaar.gullinkambi.hafnir", "hear", words, null).
 * The answer holds "handled" and, if so, a "reply" for Hafnir to speak. Open only to
 * Hafnir (by his signing certificate) and apps signed with this same key; nothing is stored or logged but the alarm or timer itself.
 */
class HafnirDoor : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context!!
        val from = Binder.getCallingUid()
        if (from != android.os.Process.myUid() && !friend(ctx.packageManager, from))
            throw SecurityException("Only Yggdrasil's own apps may speak to Gullinkambi")
        if (method != "hear" || arg == null || arg.length > 500) return Bundle().apply { putBoolean("handled", false) }
        val who = Binder.clearCallingIdentity()
        try {
            val a = hear(ctx, arg)
            return Bundle().apply { putBoolean("handled", a != null); if (a != null) putString("reply", a.reply) }
        } finally { Binder.restoreCallingIdentity(who) }
    }

    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun getType(u: Uri): String? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0

    private fun friend(pm: PackageManager, uid: Int) = pm.checkSignatures(uid, android.os.Process.myUid()) == PackageManager.SIGNATURE_MATCH ||
        runCatching { pm.hasSigningCertificate(uid, HAFNIR.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), PackageManager.CERT_INPUT_SHA256) }.getOrDefault(false)

    companion object {
        /** SHA-256 of Hafnir's signing certificate (public), the same one hafnir-phone's tools/install.sh checks. */
        const val HAFNIR = "c7f2dbb41e318f9835f3282ceefe23d73f2e6f63874fb5c8c075e425698a998b"

        fun hear(ctx: android.content.Context, words: String): Speech.Answer? {
            // worked out inside the change, so an alarm firing at the same moment isn't overwritten
            var heard: Speech.Answer? = null
            val now = System.currentTimeMillis(); val ringing = RingService.current != null
            if (Speech.hear(words, Clock.read(ctx), now, Clock.zone, ringing) == null) return null
            Clock.change(ctx) { s -> Speech.hear(words, s, now, Clock.zone, ringing).also { heard = it }?.state ?: s }
            val a = heard ?: return null
            when (a.ring) {
                Speech.Ring.STOP -> RingService.tell(ctx, RingService.STOP)
                Speech.Ring.SNOOZE -> if (RingService.current?.alarms?.isEmpty() == true) RingService.tell(ctx, RingService.STOP) else RingService.tell(ctx, RingService.SNOOZE, a.snoozeMinutes)
                null -> {}
            }
            return a
        }
    }
}
