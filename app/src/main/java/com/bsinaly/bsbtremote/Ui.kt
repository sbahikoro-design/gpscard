package com.bsinaly.bsbtremote

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.*
import android.widget.TextView
import kotlin.math.*

object C {
    const val BG = 0xFF1A1026.toInt(); const val SHELL = 0xFF2A1B3D.toInt(); const val KEY = 0xFF3D2A57.toInt()
    const val CREAM = 0xFFF7EEE3.toInt(); const val PINK = 0xFFFF3D81.toInt(); const val MINT = 0xFF5BE7C4.toInt()
    const val AMBER = 0xFFFFB84D.toInt(); const val SKY = 0xFF6FB7FF.toInt(); const val DIM = 0xFFB9A8CC.toInt()
}
fun Context.dp(v: Number) = (v.toFloat() * resources.displayMetrics.density).roundToInt()
fun round(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r }
fun Context.label(t: String, size: Float = 14f, color: Int = C.CREAM, bold: Boolean = false) = TextView(this).apply {
    text = t; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
}
fun View.buzz() { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }

/** Touche de télécommande : icône et/ou texte, répétition en appui long. */
@SuppressLint("ViewConstructor")
class KeyView(c: Context, var label: String, icon: Int = 0, var bg: Int = C.KEY, var fg: Int = C.CREAM,
              private val repeat: Boolean = false, private val showLabel: Boolean = icon == 0, private val ts: Float = 15f,
              private val act: () -> Unit) : View(c) {
    private val ic = if (icon != 0) c.getDrawable(icon)!!.mutate() else null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rep = object : Runnable { override fun run() { fire(); postDelayed(this, 110) } }
    init { contentDescription = label; isClickable = true; isHapticFeedbackEnabled = true }
    private fun fire() { buzz(); act() }
    override fun performClick(): Boolean { super.performClick(); fire(); return true }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { isPressed = true; invalidate(); if (repeat) { fire(); postDelayed(rep, 420) } }
            MotionEvent.ACTION_UP -> { val inside = e.x in 0f..width.toFloat() && e.y in 0f..height.toFloat()
                isPressed = false; removeCallbacks(rep); invalidate(); if (!repeat && inside) fire() }
            MotionEvent.ACTION_CANCEL -> { isPressed = false; removeCallbacks(rep); invalidate() }
        }
        return true
    }
    override fun onDetachedFromWindow() { removeCallbacks(rep); super.onDetachedFromWindow() }
    override fun onDraw(g: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val r = min(min(w, h) / 2, context.dp(20).toFloat())
        p.color = if (isPressed) C.PINK else bg
        g.drawRoundRect(0f, 0f, w, h, r, r, p)
        val col = if (isPressed) Color.WHITE else fg
        val s = min(context.dp(26), (h * .55f).toInt())
        val both = ic != null && showLabel
        ic?.let { val cy = if (both) h * .38f else h / 2
            it.setTint(col); it.setBounds((w / 2 - s / 2).toInt(), (cy - s / 2).toInt(), (w / 2 + s / 2).toInt(), (cy + s / 2).toInt()); it.draw(g) }
        if (showLabel || ic == null) {
            p.color = col; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD
            p.textSize = context.dp(if (both) 11 else ts).toFloat()
            val m = p.measureText(label); if (m > w - context.dp(8)) p.textSize *= (w - context.dp(8)) / m
            g.drawText(label, w / 2, (if (both) h * .80f else h / 2) - (p.ascent() + p.descent()) / 2, p)
        }
    }
}

/** Grande molette directionnelle avec OK au centre. */
class WheelView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cur: String? = null
    private val rep = object : Runnable { override fun run() { cur?.let { if (it != "ok") { buzz(); Hid.act(it); postDelayed(this, 120) } } } }
    private fun zone(x: Float, y: Float): String? {
        val dx = x - width / 2f; val dy = y - height / 2f; val r = min(width, height) / 2f; val d = hypot(dx, dy)
        return when { d < r * .38f -> "ok"; d > r * 1.1f -> null
            abs(dx) > abs(dy) -> if (dx > 0) "right" else "left"; else -> if (dy > 0) "down" else "up" }
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { cur = zone(e.x, e.y); cur?.let { buzz(); Hid.act(it) }; removeCallbacks(rep); postDelayed(rep, 420) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { cur = null; removeCallbacks(rep) }
        }
        invalidate(); return true
    }
    override fun onDetachedFromWindow() { removeCallbacks(rep); super.onDetachedFromWindow() }
    override fun onDraw(g: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = min(width, height) / 2f
        p.style = Paint.Style.FILL
        p.color = C.CREAM; g.drawCircle(cx, cy, r, p)
        val dirs = listOf("right" to 0f, "down" to 90f, "left" to 180f, "up" to 270f)
        for ((n, a) in dirs) {
            if (cur == n) { p.color = 0xFFFFC9DC.toInt(); g.drawArc(cx - r, cy - r, cx + r, cy + r, a - 45, 90f, true, p) }
            g.save(); g.rotate(a, cx, cy); p.color = C.BG
            val t = Path().apply { moveTo(cx + r * .84f, cy); lineTo(cx + r * .68f, cy - r * .1f); lineTo(cx + r * .68f, cy + r * .1f); close() }
            g.drawPath(t, p); g.restore()
        }
        p.color = C.BG; g.drawCircle(cx, cy, r * .44f, p)
        p.color = if (cur == "ok") Color.WHITE else C.PINK; g.drawCircle(cx, cy, r * .38f, p)
        p.color = if (cur == "ok") C.PINK else Color.WHITE
        p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = r * .2f
        g.drawText("OK", cx, cy - (p.ascent() + p.descent()) / 2, p)
    }
}

/** Pavé tactile : 1 doigt = bouger / cliquer, 2 doigts = défiler / clic droit, appui long = glisser. */
class TouchView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lx = 0f; private var ly = 0f; private var t0 = 0L; private var moved = 0f; private var fingers = 0; private var drag = false
    private var fx = 0f; private var fy = 0f; private var fs = 0f
    var hint = "Glissez le doigt\nToucher = clic  •  2 doigts = défiler\nAppui long = glisser"
    private val longP = Runnable { if (moved < context.dp(8) && fingers == 1) { drag = true; buzz(); Hid.buttons(1) } }
    private fun ax(e: MotionEvent) = (0 until e.pointerCount).map { e.getX(it) }.average().toFloat()
    private fun ay(e: MotionEvent) = (0 until e.pointerCount).map { e.getY(it) }.average().toFloat()
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { fingers = 1; moved = 0f; t0 = e.eventTime; lx = e.x; ly = e.y; fs = 0f; postDelayed(longP, 450) }
            MotionEvent.ACTION_POINTER_DOWN -> { fingers = max(fingers, e.pointerCount); lx = ax(e); ly = ay(e); removeCallbacks(longP) }
            MotionEvent.ACTION_MOVE -> {
                val x = ax(e); val y = ay(e); val dx = x - lx; val dy = y - ly; lx = x; ly = y; moved += hypot(dx, dy)
                if (fingers >= 2) { fs += dy / context.dp(14); val k = fs.toInt(); if (k != 0) { fs -= k; Hid.move(0, 0, k) } }
                else { val d = resources.displayMetrics.density; val sp = hypot(dx, dy) / d
                    val k = (1.1f + min(sp, 30f) / 14f) / d * 1.3f
                    fx += dx * k; fy += dy * k; val ix = fx.toInt(); val iy = fy.toInt(); fx -= ix; fy -= iy
                    if (ix != 0 || iy != 0) Hid.move(ix, iy) }
            }
            MotionEvent.ACTION_POINTER_UP -> { val i = e.actionIndex; val o = (0 until e.pointerCount).filter { it != i }
                lx = o.map { e.getX(it) }.average().toFloat(); ly = o.map { e.getY(it) }.average().toFloat() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longP)
                if (drag) { drag = false; Hid.buttons(0) }
                else if (e.actionMasked == MotionEvent.ACTION_UP && moved < context.dp(10) && e.eventTime - t0 < 350) { buzz(); Hid.click(if (fingers >= 2) 2 else 1) }
            }
        }
        return true
    }
    override fun onDraw(g: Canvas) {
        val r = context.dp(26).toFloat(); p.color = C.SHELL; g.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p)
        p.color = 0xFF4A3568.toInt(); val st = context.dp(26)
        var y = st; while (y < height) { var x = st; while (x < width) { g.drawCircle(x.toFloat(), y.toFloat(), context.dp(1.2f).toFloat(), p); x += st }; y += st }
        p.color = C.DIM; p.textSize = context.dp(14).toFloat(); p.textAlign = Paint.Align.CENTER
        hint.split("\n").forEachIndexed { i, s -> g.drawText(s, width / 2f, height / 2f + (i - 1) * context.dp(22), p) }
    }
}
