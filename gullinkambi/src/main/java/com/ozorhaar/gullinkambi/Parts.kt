package com.ozorhaar.gullinkambi

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The dial: a carved shield with spear hands. Round its rim runs the whole day, midnight at the foot and noon at
 * the top, with Sól (or Máni by night) travelling it and an ember mark where the next alarm waits.
 */
class Dial(ctx: Context) : View(ctx) {
    var now = System.currentTimeMillis(); set(v) { field = v; invalidate() }
    var zone: ZoneId = ZoneId.systemDefault()
    /** The next alarm (epoch ms), 0 when there is none. */
    var next = 0L; set(v) { if (field != v) { field = v; invalidate() } }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val path = Path(); private val rf = RectF()

    override fun onMeasure(w: Int, h: Int) { val s = min(MeasureSpec.getSize(w), Look.dp(context, 330)); setMeasuredDimension(s, s) }

    override fun onDraw(c: Canvas) {
        val r = width / 2f; val z = Instant.ofEpochMilli(now).atZone(zone)
        c.save(); c.translate(r, r)
        val u = r / 100f; c.scale(u, u)
        // the day's rim: night at the foot, dawn on the left, noon at the top, dusk on the right
        p.style = Paint.Style.STROKE; p.strokeWidth = 8f; p.strokeCap = Paint.Cap.BUTT
        val night = 0xFF16213C.toInt(); val dawn = 0xFFB0583A.toInt(); val day = 0xFF6AA6D8.toInt(); val dusk = 0xFF8A4458.toInt()
        // a sweep starts at three o'clock (18:00) and runs clockwise: dusk, night, midnight, dawn, noon
        p.shader = SweepGradient(0f, 0f, intArrayOf(dusk, night, night, night, dawn, day, day, day, dusk), floatArrayOf(0f, 0.09f, 0.25f, 0.44f, 0.51f, 0.60f, 0.75f, 0.91f, 1f))
        c.drawCircle(0f, 0f, 91f, p); p.shader = null
        ring(c, 95.6f, 0.8f, Look.GOLD); ring(c, 86.4f, 0.8f, Look.GOLD)
        for (h in 0 until 24 step 6) { val a = hourAngle(h.toFloat()); line(c, a, 87f, 95f, 0.9f, Look.GOLD) }

        // the shield's face
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(0f, -20f, 100f, intArrayOf(0xFF1B2740.toInt(), Look.NIGHT2, 0xFF0A101C.toInt()), null, Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, 86f, p); p.shader = null
        knots(c)
        // sixty cuts for the minutes, staves for the hours, capped at the quarters
        for (m in 0 until 60) {
            val a = (m * 6f - 90f).rad
            if (m % 5 != 0) line(c, a, 78f, 81f, 0.7f, Look.fade(Look.GOLD, 0.55f))
            else {
                line(c, a, if (m % 15 == 0) 66f else 71f, 81f, if (m % 15 == 0) 2.2f else 1.6f, if (m % 15 == 0) Look.GOLD_HI else Look.GOLD)
                // a lozenge caps each quarter. Never forks here: a forked stave is a rune this house doesn't carve
                if (m % 15 == 0) { p.style = Paint.Style.FILL; c.save(); c.translate(cos(a) * 77f, sin(a) * 77f); c.rotate(45f); c.drawRect(-3.4f, -3.4f, 3.4f, 3.4f, p); c.restore() }
            }
        }

        // the next alarm on the rim, if it's within a day
        if (next in (now + 1)..(now + 86_400_000L)) {
            val n = Instant.ofEpochMilli(next).atZone(zone); val a = hourAngle(n.hour + n.minute / 60f)
            val x = cos(a) * 91f; val y = sin(a) * 91f
            glow(c, x, y, 12f, Look.EMBER, 0.7f)
            p.style = Paint.Style.FILL; p.color = Look.EMBER
            c.save(); c.translate(x, y); c.rotate(Math.toDegrees(a.toDouble()).toFloat() + 45f); c.drawRect(-3.6f, -3.6f, 3.6f, 3.6f, p); c.restore()
        }
        // Sól or Máni, where the day has got to
        val hr = z.hour + z.minute / 60f; val a = hourAngle(hr); val x = cos(a) * 91f; val y = sin(a) * 91f
        if (hr in 6f..18f) {
            glow(c, x, y, 16f, Look.GOLD_HI, 0.8f); p.style = Paint.Style.FILL; p.color = 0xFFFFE9A8.toInt(); c.drawCircle(x, y, 4.6f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f
            for (k in 0 until 8) { val b = k * PI.toFloat() / 4; c.drawLine(x + cos(b) * 5.8f, y + sin(b) * 5.8f, x + cos(b) * 7.6f, y + sin(b) * 7.6f, p) }
        } else {
            glow(c, x, y, 13f, 0xFFE8F0FF.toInt(), 0.5f); p.style = Paint.Style.FILL; p.color = 0xFFEDEFF5.toInt()
            path.reset(); path.addCircle(x, y, 5f, Path.Direction.CW); val bite = Path().apply { addCircle(x + 2.6f, y - 1.4f, 4.3f, Path.Direction.CW) }
            path.op(bite, Path.Op.DIFFERENCE); c.drawPath(path, p)
        }

        // the hands: a broad spear for the hour, a long one for the minute, a frost needle for the second
        spear(c, (z.hour % 12 + z.minute / 60f) * 30f, 44f, 4.6f, Look.GOLD)
        spear(c, (z.minute + z.second / 60f) * 6f, 67f, 3.4f, Look.GOLD_HI)
        c.save(); c.rotate(z.second * 6f); p.style = Paint.Style.STROKE; p.strokeWidth = 0.9f; p.color = Look.FROST; c.drawLine(0f, 14f, 0f, -74f, p); c.restore()
        // the shield boss
        p.style = Paint.Style.FILL; p.color = Look.IRON; c.drawCircle(0f, 0f, 7f, p); ring(c, 7f, 1.2f, Look.GOLD); p.style = Paint.Style.FILL; p.color = Look.GOLD_HI; c.drawCircle(0f, 0f, 2.4f, p)
        c.restore()
        val said = Words.time(z.hour, z.minute); if (contentDescription != said) contentDescription = said
    }

    private val Float.rad get() = (this * PI / 180).toFloat()
    /** Midnight at the foot, six in the morning on the left, noon at the top. */
    private fun hourAngle(h: Float) = (90f + h * 15f).rad
    private fun ring(c: Canvas, r: Float, w: Float, col: Int) { p.style = Paint.Style.STROKE; p.strokeWidth = w; p.color = col; c.drawCircle(0f, 0f, r, p) }
    private fun line(c: Canvas, a: Float, r0: Float, r1: Float, w: Float, col: Int) {
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = w; p.color = col; c.drawLine(cos(a) * r0, sin(a) * r0, cos(a) * r1, sin(a) * r1, p)
    }
    private fun glow(c: Canvas, x: Float, y: Float, r: Float, col: Int, a: Float) {
        p.style = Paint.Style.FILL; p.shader = RadialGradient(x, y, r, Look.fade(col, a), 0, Shader.TileMode.CLAMP); c.drawCircle(x, y, r, p); p.shader = null
    }
    /** A ring of interlace, faint, between the boss and the staves. */
    private fun knots(c: Canvas) {
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f; p.color = Look.fade(Look.GOLD, 0.24f)
        for (ph in 0..1) {
            path.reset()
            for (i in 0..180) { val a = i * PI.toFloat() / 90; val r = 53f + 5f * sin(a * 12 + ph * PI.toFloat()); if (i == 0) path.moveTo(cos(a) * r, sin(a) * r) else path.lineTo(cos(a) * r, sin(a) * r) }
            c.drawPath(path, p)
        }
        ring(c, 60.5f, 0.6f, Look.fade(Look.GOLD, 0.3f)); ring(c, 45.5f, 0.6f, Look.fade(Look.GOLD, 0.3f))
    }
    private fun spear(c: Canvas, deg: Float, len: Float, w: Float, col: Int) {
        c.save(); c.rotate(deg)
        val head = len * 0.36f
        for (pass in 0..1) {
            if (pass == 0) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f; p.color = Look.NIGHT; p.strokeJoin = Paint.Join.ROUND } else { p.style = Paint.Style.FILL; p.color = col }
            path.reset(); path.addRect(-w * 0.24f, -len + head, w * 0.24f, 12f, Path.Direction.CW)
            path.moveTo(0f, -len); path.quadTo(w * 1.5f, -len + head * 0.62f, w * 0.3f, -len + head); path.lineTo(-w * 0.3f, -len + head); path.quadTo(-w * 1.5f, -len + head * 0.62f, 0f, -len); path.close()
            c.drawPath(path, p)
        }
        p.color = Look.fade(Look.NIGHT, 0.55f); p.style = Paint.Style.STROKE; p.strokeWidth = 0.6f; c.drawLine(0f, -len + 3f, 0f, -len + head, p)
        c.restore()
    }
}

/** A switch like a shield on a rail: frost and iron when off, gold when on. */
class Shield(ctx: Context) : View(ctx) {
    var on = false; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val rf = RectF()
    init { isClickable = true; isFocusable = true }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(Look.dp(context, 64), Look.dp(context, 48))
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val cy = height / 2f; val l = 6 * d; val r = width - 6 * d; val hh = 13 * d
        rf.set(l, cy - hh, r, cy + hh)
        p.style = Paint.Style.FILL; p.color = if (on) Look.fade(Look.GOLD, 0.35f) else Look.IRON; c.drawRoundRect(rf, hh, hh, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = if (on) Look.GOLD else Look.ASH; c.drawRoundRect(rf, hh, hh, p)
        val x = if (on) r - hh else l + hh; val s = 10 * d
        p.style = Paint.Style.FILL; p.color = if (on) Look.GOLD_HI else Look.ASH; c.drawCircle(x, cy, s, p)
        p.style = Paint.Style.STROKE; p.color = Look.NIGHT; c.drawCircle(x, cy, s * 0.72f, p)
        p.style = Paint.Style.FILL; p.color = Look.NIGHT; c.drawCircle(x, cy, s * 0.26f, p)
    }
    override fun onInitializeAccessibilityNodeInfo(i: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(i); i.className = "android.widget.Switch"; i.isCheckable = true; @Suppress("DEPRECATION") i.setChecked(on) }
}

/** How much of a timer is left, as a burning ring. */
class Burn(ctx: Context) : View(ctx) {
    var left = 1f; set(v) { field = v; invalidate() }
    var lit = true
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val rf = RectF()
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val w = 5 * d; val r = min(width, height) / 2f - w
        rf.set(width / 2f - r, height / 2f - r, width / 2f + r, height / 2f + r)
        p.style = Paint.Style.STROKE; p.strokeWidth = w; p.strokeCap = Paint.Cap.ROUND; p.color = Look.IRON; c.drawOval(rf, p)
        p.color = if (lit) Look.EMBER else Look.ASH; c.drawArc(rf, -90f, 360f * left.coerceIn(0f, 1f), false, p)
        if (lit && left > 0f) { val a = (-90f + 360f * left) * PI.toFloat() / 180; p.style = Paint.Style.FILL; p.color = Look.GOLD_HI; c.drawCircle(width / 2f + cos(a) * r, height / 2f + sin(a) * r, w * 0.9f, p) }
    }
}

/** The wake-up screen's sky: night giving way to dawn, and Gullinkambi crowing on the hall's roof ridge. */
class DawnSky(ctx: Context) : View(ctx) {
    /** 0 = deep night, 1 = the sun is up. */
    var dawn = 0f
    /** Milliseconds, for the crowing. */
    var t = 0L; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val path = Path()
    private val stars = kotlin.random.Random(5).let { r -> List(90) { Triple(r.nextFloat(), r.nextFloat() * 0.5f, 0.5f + r.nextFloat()) } }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val u = w / 400f; val ridge = h * 0.60f; val k = dawn.coerceIn(0f, 1f)
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, 0f, ridge + 40 * u, intArrayOf(Look.mix(0xFF050812.toInt(), 0xFF24406E.toInt(), k), Look.mix(0xFF0F1830.toInt(), 0xFF8A5A72.toInt(), k), Look.mix(0xFF2A2440.toInt(), 0xFFF0A860.toInt(), k)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p); p.shader = null
        for ((x, y, s) in stars) { p.color = Look.fade(Look.BONE, (1 - k * 1.3f) * (0.4f + 0.4f * s)); c.drawCircle(x * w, y * h, s * 1.3f * u, p) }
        // the sun, climbing from behind the roof
        val sy = ridge + (70f - 120f * k) * u
        p.shader = RadialGradient(w / 2, sy, 210 * u, intArrayOf(Look.fade(0xFFFFD98A.toInt(), 0.35f + 0.5f * k), Look.fade(Look.EMBER, 0.12f + 0.2f * k), 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(w / 2, sy, 210 * u, p); p.shader = null
        p.color = Look.mix(Look.EMBER, 0xFFFFE9B0.toInt(), k); c.drawCircle(w / 2, sy, 62 * u, p)
        // the hall's roof, gable ends crossed
        p.color = 0xFF0A0E18.toInt()
        path.reset(); path.moveTo(0f, h); path.lineTo(0f, ridge + 96 * u); path.lineTo(64 * u, ridge + 8 * u); path.quadTo(w / 2, ridge - 4 * u, w - 64 * u, ridge + 8 * u); path.lineTo(w, ridge + 96 * u); path.lineTo(w, h); path.close(); c.drawPath(path, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 7 * u; p.strokeCap = Paint.Cap.ROUND
        for (x in floatArrayOf(64 * u, w - 64 * u)) { c.drawLine(x - 26 * u, ridge + 34 * u, x + 20 * u, ridge - 26 * u, p); c.drawLine(x + 26 * u, ridge + 34 * u, x - 20 * u, ridge - 26 * u, p) }
        p.strokeWidth = 1.2f * u; p.color = Look.fade(Look.GOLD, 0.28f)
        for (i in 1..4) { val y = ridge + i * 24 * u; val x0 = (64f - i * 17f).coerceAtLeast(0f) * u; path.reset(); path.moveTo(x0, y + 6 * u); path.quadTo(w / 2, y - 6 * u, w - x0, y + 6 * u); c.drawPath(path, p) }
        // he crows: throws his head back, and the call goes out in rings
        val cyc = (t % 3200L) / 3200f; val crow = if (cyc < 0.45f) sin(cyc / 0.45f * PI.toFloat()) else 0f
        Rooster.draw(c, w / 2, ridge + 2 * u, 128 * u, lean = 10f * crow)
        if (crow > 0f) for (i in 0..2) {
            val r = (22f + i * 18f + 14f * cyc / 0.45f) * u; val x = w / 2 + 50 * u; val y = ridge - 110 * u
            p.style = Paint.Style.STROKE; p.strokeWidth = 2.4f * u; p.color = Look.fade(Look.GOLD_HI, crow * (0.8f - i * 0.22f)); c.drawArc(x - r, y - r, x + r, y + r, -52f, 62f, false, p)
        }
    }
}
