package com.bsinaly.bsnetrestore

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Palette « Onde de nuit » : bleu nuit, cyan signal, vert lime, alertes corail. */
object C {
    val BG = 0xFF070B16.toInt()
    val CARD = 0xFF0F1628.toInt()
    val CARD2 = 0xFF17213A.toInt()
    val LINE = 0xFF243356.toInt()
    val CYAN = 0xFF00E5FF.toInt()
    val LIME = 0xFFB6FF3B.toInt()
    val CORAIL = 0xFFFF5A5F.toInt()
    val ORANGE = 0xFFFFA62B.toInt()
    val JAUNE = 0xFFFFE14D.toInt()
    val MAGENTA = 0xFFE36BFF.toInt()
    val TEXT = 0xFFEAF2FF.toInt()
    val GREY = 0xFF8C9BB8.toInt()

    /** Couleur selon la qualité (0..100). */
    fun q(pct: Int): Int = when {
        pct >= 75 -> LIME
        pct >= 50 -> CYAN
        pct >= 25 -> JAUNE
        pct > 0 -> ORANGE
        else -> CORAIL
    }
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun Context.box(color: Int, radiusDp: Int = 18, stroke: Int = 0, strokeColor: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radiusDp).toFloat()
        if (stroke > 0) setStroke(dp(stroke), strokeColor)
    }

fun Context.tv(text: String, sp: Float = 15f, color: Int = C.TEXT, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text; textSize = sp; setTextColor(color)
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        setLineSpacing(0f, 1.15f)
    }

fun Context.button(text: String, bg: Int, fg: Int, sp: Float = 15f, onClick: () -> Unit): TextView =
    tv(text, sp, fg, true).apply {
        gravity = Gravity.CENTER
        background = box(bg, 14)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        minHeight = dp(48)
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

fun Context.ghost(text: String, fg: Int = C.CYAN, onClick: () -> Unit): TextView =
    tv(text, 14f, fg, true).apply {
        gravity = Gravity.CENTER
        background = box(C.CARD2, 14, 1, C.LINE)
        setPadding(dp(12), dp(11), dp(12), dp(11))
        minHeight = dp(46)
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

fun Context.card(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = box(C.CARD, 20, 1, C.LINE)
    setPadding(dp(16), dp(14), dp(16), dp(16))
}

fun lp(w: Int = LinearLayout.LayoutParams.MATCH_PARENT, h: Int = LinearLayout.LayoutParams.WRAP_CONTENT, top: Int = 0, weight: Float = 0f) =
    LinearLayout.LayoutParams(w, h, weight).apply { topMargin = top }

// ====================================================================== jauge

/** Grande jauge du signal : arc de 240°, valeur en dBm au centre, ondes animées en mode chasseur. */
class GaugeView(ctx: Context) : View(ctx) {
    var pct = 0
    var big = "—"
    var unit = "dBm"
    var label = "Recherche…"
    var hunting = false
    private var phase = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val oval = RectF()

    fun tick() { phase = (phase + 0.025f) % 1f; invalidate() }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        setMeasuredDimension(width, (width * 0.78f).toInt())
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2f; val cy = h * 0.58f
        val r = min(w * 0.40f, h * 0.52f)
        val col = C.q(pct)

        // ondes qui s'élargissent
        if (hunting) {
            p.style = Paint.Style.STROKE; p.strokeWidth = context.dpf(2f)
            for (k in 0 until 3) {
                val f = (phase + k / 3f) % 1f
                p.color = col; p.alpha = ((1f - f) * 120).toInt()
                c.drawCircle(cx, cy, r * (0.55f + f * 0.75f), p)
            }
            p.alpha = 255
        }

        val sw = context.dpf(16f)
        oval.set(cx - r, cy - r, cx + r, cy + r)
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = sw
        p.shader = null; p.color = C.CARD2
        c.drawArc(oval, 150f, 240f, false, p)

        val sweep = 240f * pct / 100f
        if (sweep > 0.5f) {
            val g = SweepGradient(cx, cy, intArrayOf(C.CORAIL, C.ORANGE, C.JAUNE, C.CYAN, C.LIME, C.CORAIL),
                floatArrayOf(0f, 0.12f, 0.25f, 0.45f, 0.62f, 1f))
            val m = android.graphics.Matrix(); m.setRotate(140f, cx, cy); g.setLocalMatrix(m)
            p.shader = g
            c.drawArc(oval, 150f, sweep, false, p)
            p.shader = null
        }

        // graduations
        p.strokeWidth = context.dpf(2f); p.strokeCap = Paint.Cap.BUTT
        for (i in 0..12) {
            val a = Math.toRadians((150 + i * 20).toDouble())
            val r1 = r - sw * 1.2f; val r2 = r - sw * (if (i % 3 == 0) 2.0f else 1.6f)
            p.color = if (i * 100 / 12 <= pct) col else C.LINE
            c.drawLine(cx + (r1 * cos(a)).toFloat(), cy + (r1 * sin(a)).toFloat(),
                cx + (r2 * cos(a)).toFloat(), cy + (r2 * sin(a)).toFloat(), p)
        }

        t.color = C.TEXT; t.textSize = r * 0.46f; t.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        c.drawText(big, cx, cy + r * 0.10f, t)
        t.color = C.GREY; t.textSize = r * 0.13f; t.typeface = Typeface.DEFAULT
        c.drawText(unit, cx, cy + r * 0.30f, t)
        t.color = col; t.textSize = r * 0.17f; t.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        c.drawText(label, cx, cy + r * 0.58f, t)
        t.color = C.GREY; t.textSize = r * 0.11f; t.typeface = Typeface.DEFAULT
        c.drawText("0", cx + (r * cos(Math.toRadians(150.0))).toFloat(), cy + (r * sin(Math.toRadians(150.0))).toFloat() + r * 0.28f, t)
        c.drawText("100", cx + (r * cos(Math.toRadians(30.0))).toFloat(), cy + (r * sin(Math.toRadians(30.0))).toFloat() + r * 0.28f, t)
    }
}

// ====================================================================== courbe

/** Courbe de la qualité sur les dernières minutes. */
class SparkView(ctx: Context) : View(ctx) {
    var values: List<Int> = emptyList()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = C.LINE
        for (k in 1..3) c.drawLine(0f, h * k / 4f, w, h * k / 4f, p)
        if (values.size < 2) return
        path.reset()
        val n = values.size
        for (i in 0 until n) {
            val x = w * i / (n - 1).toFloat()
            val y = h - h * values[i].coerceIn(0, 100) / 100f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        p.color = C.q(values.last()); p.strokeWidth = context.dpf(2.5f); p.strokeJoin = Paint.Join.ROUND
        c.drawPath(path, p)
        path.lineTo(w, h); path.lineTo(0f, h); path.close()
        p.style = Paint.Style.FILL; p.alpha = 40
        c.drawPath(path, p); p.alpha = 255
    }
}

// ====================================================================== flèche

/** Flèche qui pointe vers le meilleur signal connu (tient compte de la boussole). */
class ArrowView(ctx: Context) : View(ctx) {
    var angle = 0f      // degrés, 0 = devant le téléphone
    var active = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2; val cy = h / 2; val r = min(w, h) * 0.45f
        p.style = Paint.Style.FILL; p.color = C.CARD2
        c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = context.dpf(1.5f); p.color = C.LINE
        c.drawCircle(cx, cy, r, p)
        if (!active) return
        c.save(); c.rotate(angle, cx, cy)
        path.reset()
        path.moveTo(cx, cy - r * 0.78f)
        path.lineTo(cx + r * 0.42f, cy + r * 0.42f)
        path.lineTo(cx, cy + r * 0.18f)
        path.lineTo(cx - r * 0.42f, cy + r * 0.42f)
        path.close()
        p.style = Paint.Style.FILL; p.color = C.LIME
        c.drawPath(path, p)
        c.restore()
    }
}

// ====================================================================== ciel

/** Vue du ciel : chaque point est un vrai satellite de navigation au-dessus de vous. */
class SkyView(ctx: Context) : View(ctx) {
    var sats: List<Sat> = emptyList()
    private var sweep = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = C.GREY }

    fun tick() { sweep = (sweep + 3f) % 360f; invalidate() }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w); setMeasuredDimension(width, width)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val cx = w / 2; val cy = w / 2; val r = w * 0.44f
        p.style = Paint.Style.FILL; p.color = C.CARD2
        c.drawCircle(cx, cy, r, p)
        // balayage radar
        val g = SweepGradient(cx, cy, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, 0x5500E5FF), floatArrayOf(0f, 0.8f, 1f))
        val m = android.graphics.Matrix(); m.setRotate(sweep - 90f, cx, cy); g.setLocalMatrix(m)
        p.shader = g; c.drawCircle(cx, cy, r, p); p.shader = null

        p.style = Paint.Style.STROKE; p.strokeWidth = context.dpf(1f); p.color = C.LINE
        c.drawCircle(cx, cy, r, p); c.drawCircle(cx, cy, r * 2 / 3f, p); c.drawCircle(cx, cy, r / 3f, p)
        c.drawLine(cx - r, cy, cx + r, cy, p); c.drawLine(cx, cy - r, cx, cy + r, p)

        t.textSize = context.dpf(12f); t.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        t.color = C.CORAIL; c.drawText("N", cx, cy - r - context.dpf(4f), t)
        t.color = C.GREY
        c.drawText("S", cx, cy + r + context.dpf(14f), t)
        c.drawText("E", cx + r + context.dpf(10f), cy + context.dpf(4f), t)
        c.drawText("O", cx - r - context.dpf(10f), cy + context.dpf(4f), t)
        t.textSize = context.dpf(9f); t.typeface = Typeface.DEFAULT
        c.drawText("60°", cx + context.dpf(10f), cy - r / 3f - context.dpf(2f), t)
        c.drawText("30°", cx + context.dpf(10f), cy - r * 2 / 3f - context.dpf(2f), t)

        for (s in sats) {
            if (s.el < 0) continue
            val rr = r * (90f - s.el) / 90f
            val a = Math.toRadians(s.az.toDouble())
            val x = cx + (rr * sin(a)).toFloat(); val y = cy - (rr * cos(a)).toFloat()
            val size = context.dpf(4f + (s.cn0.coerceIn(0f, 50f) / 50f) * 6f)
            val col = constColor(s.const)
            if (s.used) {
                p.style = Paint.Style.FILL; p.color = col; p.alpha = 60
                c.drawCircle(x, y, size * 1.9f, p); p.alpha = 255
                c.drawCircle(x, y, size, p)
            } else {
                p.style = Paint.Style.STROKE; p.strokeWidth = context.dpf(2f); p.color = col
                c.drawCircle(x, y, size, p)
            }
            t.color = C.TEXT; t.textSize = context.dpf(8.5f)
            c.drawText(s.svid.toString(), x, y - size - context.dpf(3f), t)
        }
    }

    companion object {
        fun constColor(k: Int): Int = when (k) {
            android.location.GnssStatus.CONSTELLATION_GPS -> C.CYAN
            android.location.GnssStatus.CONSTELLATION_GLONASS -> C.ORANGE
            android.location.GnssStatus.CONSTELLATION_GALILEO -> C.LIME
            android.location.GnssStatus.CONSTELLATION_BEIDOU -> C.MAGENTA
            android.location.GnssStatus.CONSTELLATION_SBAS -> C.JAUNE
            else -> C.GREY
        }
        fun constName(k: Int): String = when (k) {
            android.location.GnssStatus.CONSTELLATION_GPS -> "GPS (USA)"
            android.location.GnssStatus.CONSTELLATION_GLONASS -> "GLONASS (Russie)"
            android.location.GnssStatus.CONSTELLATION_GALILEO -> "Galileo (Europe)"
            android.location.GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou (Chine)"
            android.location.GnssStatus.CONSTELLATION_QZSS -> "QZSS (Japon)"
            android.location.GnssStatus.CONSTELLATION_SBAS -> "SBAS (correction)"
            android.location.GnssStatus.CONSTELLATION_IRNSS -> "NavIC (Inde)"
            else -> "Autre"
        }
    }
}

// ====================================================================== carte

/**
 * Carte du réseau : autour de vous, chaque case colorée est un relevé réel de la
 * qualité du signal à cet endroit. L'étoile = meilleur point connu.
 */
class MapView(ctx: Context) : View(ctx) {
    var center: android.location.Location? = null
    var samples: List<Sample> = emptyList()
    var best: Spot? = null
    var rangeM = 1000f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = C.GREY }
    private val dash = DashPathEffect(floatArrayOf(ctx.dpf(6f), ctx.dpf(6f)), 0f)

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w); setMeasuredDimension(width, width)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val cx = w / 2; val cy = w / 2; val half = w / 2
        p.style = Paint.Style.FILL; p.color = C.CARD2
        c.drawRoundRect(0f, 0f, w, w, context.dpf(18f), context.dpf(18f), p)
        val ctr = center
        if (ctr == null) {
            t.textSize = context.dpf(14f); t.color = C.GREY
            c.drawText("En attente de la position GPS…", cx, cy, t); return
        }
        val pxPerM = half / rangeM
        val cell = rangeM / 14f
        val cosLat = cos(Math.toRadians(ctr.latitude))

        // agrégation en cases
        val agg = HashMap<Long, IntArray>()
        for (s in samples) {
            val dx = ((s.lon - ctr.longitude) * 111320.0 * cosLat).toFloat()
            val dy = ((s.lat - ctr.latitude) * 110540.0).toFloat()
            if (kotlin.math.abs(dx) > rangeM * 1.05f || kotlin.math.abs(dy) > rangeM * 1.05f) continue
            val gx = kotlin.math.floor(dx / cell).toInt(); val gy = kotlin.math.floor(dy / cell).toInt()
            val key = (gx.toLong() shl 32) or (gy.toLong() and 0xffffffffL)
            val a = agg.getOrPut(key) { IntArray(2) }
            a[0] += s.pct; a[1]++
        }
        val cs = cell * pxPerM
        for ((k, a) in agg) {
            val gx = (k shr 32).toInt(); val gy = k.toInt()
            val x = cx + gx * cs; val y = cy - (gy + 1) * cs
            p.style = Paint.Style.FILL; p.color = C.q(a[0] / a[1]); p.alpha = 190
            c.drawRoundRect(x + 1, y + 1, x + cs - 1, y + cs - 1, cs * 0.2f, cs * 0.2f, p)
        }
        p.alpha = 255

        // anneaux de distance
        p.style = Paint.Style.STROKE; p.strokeWidth = context.dpf(1f); p.color = C.LINE
        t.textSize = context.dpf(10f); t.color = C.GREY
        for (k in 1..2) {
            val rr = half * k / 2f * 0.98f
            c.drawCircle(cx, cy, rr, p)
            c.drawText(dist(rangeM * k / 2f * 0.98f), cx, cy - rr + context.dpf(12f), t)
        }
        t.color = C.CORAIL; t.textSize = context.dpf(12f)
        c.drawText("N", cx, context.dpf(16f), t)

        // meilleur point
        best?.let { b ->
            val dx = ((b.lon - ctr.longitude) * 111320.0 * cosLat).toFloat() * pxPerM
            val dy = ((b.lat - ctr.latitude) * 110540.0).toFloat() * pxPerM
            var bx = cx + dx; var by = cy - dy
            val d = sqrt(dx * dx + dy * dy); val lim = half * 0.92f
            if (d > lim) { bx = cx + dx / d * lim; by = cy - dy / d * lim }
            p.style = Paint.Style.STROKE; p.strokeWidth = context.dpf(2f); p.color = C.LIME; p.pathEffect = dash
            c.drawLine(cx, cy, bx, by, p); p.pathEffect = null
            star(c, bx, by, context.dpf(11f))
        }

        // vous
        p.style = Paint.Style.FILL; p.color = C.CYAN; p.alpha = 70
        c.drawCircle(cx, cy, context.dpf(14f), p); p.alpha = 255
        c.drawCircle(cx, cy, context.dpf(6f), p)
        p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = context.dpf(2f)
        c.drawCircle(cx, cy, context.dpf(6f), p)
    }

    private fun star(c: Canvas, x: Float, y: Float, r: Float) {
        val path = Path()
        for (i in 0 until 10) {
            val rr = if (i % 2 == 0) r else r * 0.45f
            val a = Math.toRadians((-90 + i * 36).toDouble())
            val px = x + (rr * cos(a)).toFloat(); val py = y + (rr * sin(a)).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        p.style = Paint.Style.FILL; p.color = C.LIME; c.drawPath(path, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = context.dpf(1.5f); p.color = C.BG; c.drawPath(path, p)
    }

    companion object {
        fun dist(m: Float): String = if (m >= 1000f) String.format("%.1f km", m / 1000f) else "${max(0, m.toInt())} m"
    }
}
