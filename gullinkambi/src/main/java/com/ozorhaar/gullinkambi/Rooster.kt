package com.ozorhaar.gullinkambi

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** Gullinkambi himself, in a 100 x 100 box with his feet at y = 99 (the same paths as res/values/rooster.xml). */
object Rooster {
    private val body = Path().apply {
        moveTo(88f, 22f); lineTo(99f, 18f); lineTo(90f, 28f)
        cubicTo(90f, 36f, 84f, 40f, 82f, 48f); cubicTo(82f, 66f, 72f, 80f, 56f, 84f); lineTo(58f, 96f)
        lineTo(64f, 96f); lineTo(64f, 99f); lineTo(50f, 99f)
        lineTo(50f, 84f); lineTo(46f, 84f); lineTo(46f, 96f)
        lineTo(52f, 96f); lineTo(52f, 99f); lineTo(38f, 99f)
        lineTo(42f, 83f); cubicTo(30f, 78f, 24f, 66f, 22f, 54f); cubicTo(16f, 62f, 14f, 72f, 16f, 82f)
        cubicTo(6f, 72f, 2f, 56f, 6f, 42f); cubicTo(8f, 26f, 18f, 14f, 30f, 12f); cubicTo(24f, 18f, 22f, 24f, 22f, 30f)
        cubicTo(28f, 22f, 36f, 20f, 42f, 24f); cubicTo(36f, 28f, 34f, 34f, 36f, 42f); cubicTo(46f, 46f, 58f, 42f, 64f, 32f)
        cubicTo(66f, 24f, 68f, 12f, 78f, 10f); cubicTo(84f, 9f, 88f, 14f, 88f, 22f); close()
    }
    private val comb = Path().apply {
        moveTo(68f, 14f); cubicTo(64f, 8f, 66f, 3f, 70f, 2f); cubicTo(71f, 5f, 72f, 6f, 74f, 7f)
        cubicTo(74f, 2f, 77f, -2f, 81f, -2f); cubicTo(81f, 2f, 82f, 5f, 84f, 6f); cubicTo(86f, 3f, 89f, 2f, 92f, 4f)
        cubicTo(90f, 8f, 89f, 12f, 87f, 14f); cubicTo(82f, 8f, 74f, 8f, 68f, 14f); close()
        moveTo(88f, 29f); cubicTo(93f, 32f, 93f, 39f, 89f, 42f); cubicTo(85f, 39f, 84f, 33f, 88f, 29f)
        close()
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Draws him standing at x, y, [size] tall. [lean] tips him back as he crows (degrees). */
    fun draw(c: Canvas, x: Float, y: Float, size: Float, gold: Int = Look.GOLD_HI, red: Int = Look.EMBER, lean: Float = 0f) {
        c.save(); c.translate(x, y); c.rotate(-lean); c.scale(size / 100f, size / 100f); c.translate(-50f, -99f)
        // a dark edge, so he stands out against the sun
        p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.strokeJoin = Paint.Join.ROUND; p.color = Look.NIGHT; c.drawPath(comb, p); c.drawPath(body, p)
        p.style = Paint.Style.FILL
        p.color = red; c.drawPath(comb, p)
        p.color = gold; c.drawPath(body, p)
        // the wing and the tail's feathers, cut in; the eye
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f; p.strokeCap = Paint.Cap.ROUND; p.color = Look.NIGHT
        c.drawPath(wing, p); c.drawPath(tail, p)
        p.style = Paint.Style.FILL; c.drawCircle(81f, 19f, 2.2f, p)
        c.restore()
    }
    private val wing = Path().apply { moveTo(42f, 54f); cubicTo(46f, 72f, 62f, 72f, 70f, 56f); moveTo(48f, 55f); cubicTo(51f, 64f, 60f, 64f, 64f, 55f) }
    private val tail = Path().apply { moveTo(12f, 60f); cubicTo(10f, 44f, 14f, 30f, 22f, 22f); moveTo(20f, 50f); cubicTo(20f, 42f, 24f, 34f, 30f, 28f) }
}
