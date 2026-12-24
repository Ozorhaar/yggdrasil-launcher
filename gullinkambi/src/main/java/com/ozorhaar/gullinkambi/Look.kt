package com.ozorhaar.gullinkambi

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Yggdrasil's colours and lettering, and the few carved pieces the screens are built from. */
object Look {
    const val NIGHT = 0xFF0B1220.toInt(); const val NIGHT2 = 0xFF121B2E.toInt(); const val IRON = 0xFF2A2F36.toInt()
    const val GOLD = 0xFFC8A25A.toInt(); const val GOLD_HI = 0xFFECD08F.toInt(); const val FROST = 0xFF8FC4E0.toInt()
    const val EMBER = 0xFFE0703A.toInt(); const val BONE = 0xFFE8DCC4.toInt(); const val ASH = 0xFF96918A.toInt()

    private var face: Typeface? = null
    fun runic(ctx: Context): Typeface = face ?: (runCatching { ctx.resources.getFont(R.font.yggdrasil_runic) }.getOrNull() ?: Typeface.SERIF).also { face = it }

    fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun ch(x: Int, y: Int) = (x + (y - x) * k).toInt()
        return Color.argb(ch(Color.alpha(a), Color.alpha(b)), ch(Color.red(a), Color.red(b)), ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b)))
    }
    fun fade(c: Int, a: Float) = Color.argb((255 * a.coerceIn(0f, 1f)).toInt(), Color.red(c), Color.green(c), Color.blue(c))

    fun dp(ctx: Context, v: Float) = v * ctx.resources.displayMetrics.density
    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun plate(ctx: Context, fill: Int, line: Int, round: Float = 14f, width: Float = 1.2f): Drawable {
        val g = GradientDrawable().apply { setColor(fill); cornerRadius = dp(ctx, round); setStroke(dp(ctx, width).toInt().coerceAtLeast(1), line) }
        return RippleDrawable(ColorStateList.valueOf(fade(GOLD_HI, 0.25f)), g, g)
    }

    fun text(ctx: Context, s: CharSequence, size: Float, color: Int = BONE, runic: Boolean = false) = TextView(ctx).apply {
        text = s; textSize = size; setTextColor(color); includeFontPadding = false
        if (runic) typeface = runic(ctx)
    }

    fun button(ctx: Context, s: String, strong: Boolean = false, onClick: (View) -> Unit) = text(ctx, s, 17f, if (strong) NIGHT else GOLD_HI, runic = true).apply {
        gravity = Gravity.CENTER
        background = plate(ctx, if (strong) GOLD else NIGHT2, if (strong) GOLD_HI else fade(GOLD, 0.6f))
        setPadding(dp(ctx, 18), dp(ctx, 13), dp(ctx, 18), dp(ctx, 13)); minHeight = dp(ctx, 48)
        isClickable = true; isFocusable = true; setOnClickListener(onClick)
        accessibilityDelegate = asButton
    }
    private val asButton = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(v: View, i: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(v, i); i.className = "android.widget.Button"
        }
    }

    fun row(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    fun col(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun lp(w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) = LinearLayout.LayoutParams(w, h, weight).apply { setMargins(l, t, r, b) }
    const val FILL = -1; const val WRAP = -2
}
