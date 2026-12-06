package com.bsinaly.bsbtremote

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

enum class T { BTN, PILL, STICK, DPAD, PEDAL }
class Ctl(val id: String, val type: T, var x: Float, var y: Float, var r: Float, val color: Int = C.CREAM)

/** La manette : multi-touch, 4 modèles, turbo, gyroscope, boutons déplaçables. */
class PadView(c: Context) : View(c) {
    companion object {
        // Numéros de boutons reconnus par Android, Windows et Linux
        val BIT = mapOf("A" to 0, "B" to 1, "X" to 3, "Y" to 4, "L1" to 6, "R1" to 7, "L2" to 8, "R2" to 9, "SELECT" to 10, "START" to 11, "BS" to 12, "L3" to 13, "R3" to 14)
        val MODELS = listOf("Console", "Course", "Tir", "Rétro")
        const val ML = 1001; const val MR = 1002
        val KEYNAMES: List<Pair<String, Int>> = listOf("Clic gauche" to ML, "Clic droit" to MR, "Espace" to 0x2C, "Entrée" to 0x28, "Échap" to 0x29, "Tab" to 0x2B,
            "Maj" to 0xE1, "Ctrl" to 0xE0, "Alt" to 0xE2, "Haut" to 0x52, "Bas" to 0x51, "Gauche" to 0x50, "Droite" to 0x4F) +
            ('A'..'Z').map { it.toString() to 0x04 + (it - 'A') } + (1..9).map { "$it" to 0x1D + it } + listOf("0" to 0x27) + (1..12).map { "F$it" to 0x39 + it }
        val DEFKEY = mapOf("A" to 0x2C, "B" to 0xE0, "X" to 0x15, "Y" to 0x08, "L1" to 0x14, "R1" to 0x09, "L2" to MR, "R2" to ML,
            "SELECT" to 0x2B, "START" to 0x29, "BS" to 0x28, "L3" to 0xE1, "R3" to 0x06)
    }
    private val pr = Hid.prefs
    var model = pr.getString("model", "Console")!!; private set
    var kbm = pr.getBoolean("kbm", false); set(v) { field = v; pr.edit().putBoolean("kbm", v).apply(); Hid.releaseAll(); invalidate() }
    var editing = false; set(v) { field = v; clear(); sel = null; invalidate() }
    var turboSet = false; set(v) { field = v; clear(); invalidate() }
    var tiltOn = false
    var tilt = 0f
    val turbo = pr.getStringSet("turbo", emptySet())!!.toMutableSet()
    var sel: Ctl? = null
    var onSel: () -> Unit = {}
    private var ctls: List<Ctl> = emptyList()
    private val held = HashMap<Int, Ctl>()          // doigt -> contrôle
    private val pos = HashMap<String, PointF>()     // sticks / croix : -1..1 ; pédales : y = force
    private val click3 = HashSet<String>()
    private val lastDown = HashMap<String, Long>()
    private var aimId = -1; private var ax0 = 0f; private var ay0 = 0f; private var aim = PointF(); private var aimT = 0L
    private var fx = 0f; private var fy = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    init { load(); isHapticFeedbackEnabled = true }
    fun setModel(m: String) { model = m; pr.edit().putString("model", m).apply(); clear(); load() }
    fun keyOf(id: String) = pr.getInt("key_$id", DEFKEY[id] ?: 0)
    fun keyName(id: String) = KEYNAMES.firstOrNull { it.second == keyOf(id) }?.first ?: "—"
    fun setKey(id: String, code: Int) { pr.edit().putInt("key_$id", code).apply(); invalidate() }

    private fun face(cx: Float, cy: Float, o: Float, r: Float): List<Ctl> {
        val q = .48f // largeur / hauteur approchée : écart horizontal en fraction de largeur
        return listOf(Ctl("A", T.BTN, cx, cy + o, r, C.MINT), Ctl("B", T.BTN, cx + o * q, cy, r, C.PINK), Ctl("X", T.BTN, cx - o * q, cy, r, C.SKY), Ctl("Y", T.BTN, cx, cy - o, r, C.AMBER))
    }
    private fun sys(y: Float) = listOf(Ctl("SELECT", T.PILL, .40f, y, .06f), Ctl("BS", T.BTN, .5f, y, .06f, C.PINK), Ctl("START", T.PILL, .60f, y, .06f))
    private fun defaults() = when (model) {
        "Course" -> listOf(Ctl("L2", T.PEDAL, .13f, .66f, .25f, C.AMBER), Ctl("R2", T.PEDAL, .87f, .66f, .25f, C.MINT), Ctl("L1", T.PILL, .13f, .24f, .085f), Ctl("R1", T.PILL, .87f, .24f, .085f),
            Ctl("DPAD", T.DPAD, .355f, .70f, .20f)) + face(.63f, .66f, .155f, .085f) + sys(.32f)
        "Tir" -> listOf(Ctl("LS", T.STICK, .17f, .64f, .23f), Ctl("L2", T.PILL, .10f, .10f, .085f, C.AMBER), Ctl("L1", T.PILL, .10f, .29f, .085f), Ctl("R1", T.PILL, .90f, .12f, .085f),
            Ctl("R2", T.BTN, .88f, .46f, .13f, C.PINK), Ctl("A", T.BTN, .92f, .82f, .09f, C.MINT), Ctl("B", T.BTN, .81f, .85f, .085f, C.PINK), Ctl("X", T.BTN, .76f, .20f, .075f, C.SKY),
            Ctl("Y", T.BTN, .34f, .86f, .075f, C.AMBER), Ctl("L3", T.BTN, .31f, .42f, .065f), Ctl("DPAD", T.DPAD, .43f, .70f, .14f)) + sys(.26f)
        "Rétro" -> listOf(Ctl("DPAD", T.DPAD, .20f, .60f, .31f), Ctl("L1", T.PILL, .12f, .13f, .10f), Ctl("R1", T.PILL, .88f, .13f, .10f)) + face(.80f, .60f, .21f, .125f) + sys(.84f).filter { it.id != "BS" }
        else -> listOf(Ctl("L2", T.PILL, .10f, .09f, .085f, C.AMBER), Ctl("L1", T.PILL, .10f, .27f, .085f), Ctl("R2", T.PILL, .90f, .09f, .085f, C.AMBER), Ctl("R1", T.PILL, .90f, .27f, .085f),
            Ctl("LS", T.STICK, .155f, .62f, .21f), Ctl("DPAD", T.DPAD, .345f, .77f, .18f), Ctl("RS", T.STICK, .655f, .77f, .18f)) + face(.85f, .63f, .165f, .088f) + sys(.34f)
    }
    private fun load() {
        ctls = defaults()
        pr.getString("lay_$model", "")!!.split(";").forEach { s ->
            val a = s.split(","); if (a.size == 4) ctls.firstOrNull { it.id == a[0] }?.let { c -> c.x = a[1].toFloatOrNull() ?: c.x; c.y = a[2].toFloatOrNull() ?: c.y; c.r = a[3].toFloatOrNull() ?: c.r }
        }
        invalidate()
    }
    private fun save() = pr.edit().putString("lay_$model", ctls.joinToString(";") { "${it.id},${it.x},${it.y},${it.r}" }).apply()
    fun reset() { pr.edit().remove("lay_$model").apply(); sel = null; load() }
    fun resize(f: Float) { sel?.let { it.r = (it.r * f).coerceIn(.045f, .4f); save(); invalidate() } }

    private fun cx(c: Ctl) = c.x * width
    private fun cy(c: Ctl) = c.y * height
    private fun rr(c: Ctl) = c.r * height
    private fun hw(c: Ctl) = rr(c) * when (c.type) { T.PILL -> 1.75f; T.PEDAL -> .75f; else -> 1f }
    private fun hh(c: Ctl) = rr(c) * if (c.type == T.PILL) .8f else 1f
    private fun hit(x: Float, y: Float, k: Float = 1.25f): Ctl? = ctls.filter { c ->
        val dx = abs(x - cx(c)); val dy = abs(y - cy(c))
        if (c.type == T.PILL || c.type == T.PEDAL) dx < hw(c) * k && dy < hh(c) * k else hypot(dx, dy) < rr(c) * k
    }.minByOrNull { hypot(x - cx(it), y - cy(it)) / rr(it) }

    fun clear() { held.clear(); pos.clear(); click3.clear(); aimId = -1; aim = PointF(); Hid.releaseAll(); invalidate() }

    private fun down(id: Int, x: Float, y: Float) {
        val c = hit(x, y)
        if (c == null) { if (model == "Tir" && x > width * .45f && aimId < 0) { aimId = id; ax0 = x; ay0 = y }; return }
        held[id] = c; buzz()
        val now = System.currentTimeMillis()
        if (c.type == T.STICK) { if (now - (lastDown[c.id] ?: 0) < 280) click3 += c.id; lastDown[c.id] = now }
        track(id, x, y)
    }
    private fun track(id: Int, x: Float, y: Float) {
        if (id == aimId) { val dx = x - ax0; val dy = y - ay0; ax0 = x; ay0 = y; val d = resources.displayMetrics.density
            if (kbm) mouse(dx / d * 1.6f, dy / d * 1.6f)
            else { aim = PointF((dx / d / 9f).coerceIn(-1f, 1f), (dy / d / 9f).coerceIn(-1f, 1f)); aimT = System.currentTimeMillis() }
            return }
        val c = held[id] ?: return
        when (c.type) {
            T.STICK, T.DPAD -> { var dx = (x - cx(c)) / rr(c); var dy = (y - cy(c)) / rr(c); val m = hypot(dx, dy); if (m > 1) { dx /= m; dy /= m }
                val old = hat(); pos[c.id] = PointF(dx, dy); if (c.type == T.DPAD && hat() != old) buzz() }
            T.PEDAL -> pos[c.id] = PointF(0f, (.6f - (y - cy(c)) / hh(c) * .6f).coerceIn(.25f, 1f))
            T.BTN -> hit(x, y, 1.0f)?.let { if (it.type == T.BTN && it !== c) { held[id] = it; buzz() } } // glisser d'un bouton à l'autre
            else -> {}
        }
    }
    private fun up(id: Int) {
        if (id == aimId) { aimId = -1; aim = PointF() }
        held.remove(id)?.let { c -> if (held.values.none { it === c }) { pos.remove(c.id); click3.remove(c.id) } }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        if (editing) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sel = hit(e.x, e.y); onSel() }
                MotionEvent.ACTION_MOVE -> sel?.let { it.x = (e.x / width).coerceIn(.04f, .96f); it.y = (e.y / height).coerceIn(.06f, .94f) }
                MotionEvent.ACTION_UP -> save()
            }
            invalidate(); return true
        }
        if (turboSet) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) hit(e.x, e.y)?.let { if (it.id in BIT) { if (!turbo.remove(it.id)) turbo += it.id
                pr.edit().putStringSet("turbo", turbo.toSet()).apply(); buzz(); invalidate() } }
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { held.clear(); pos.clear(); click3.clear(); aimId = -1; down(e.getPointerId(i), e.getX(i), e.getY(i)) }
            MotionEvent.ACTION_POINTER_DOWN -> down(e.getPointerId(i), e.getX(i), e.getY(i))
            MotionEvent.ACTION_MOVE -> for (k in 0 until e.pointerCount) track(e.getPointerId(k), e.getX(k), e.getY(k))
            MotionEvent.ACTION_POINTER_UP -> up(e.getPointerId(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { held.keys.toList().forEach { up(it) }; up(aimId) }
        }
        push(); invalidate(); return true
    }

    private fun dir(q: PointF?): Pair<Int, Int> { if (q == null || hypot(q.x, q.y) < .28f) return 0 to 0
        val s = ((Math.toDegrees(atan2(q.y, q.x).toDouble()) + 382.5) % 360 / 45).toInt() // 0 = droite, sens horaire
        return listOf(1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1)[s] }
    private fun hat(): Int = when (dir(pos["DPAD"])) { 0 to -1 -> 0; 1 to -1 -> 1; 1 to 0 -> 2; 1 to 1 -> 3; 0 to 1 -> 4; -1 to 1 -> 5; -1 to 0 -> 6; -1 to -1 -> 7; else -> 8 }
    private fun pressed(): Set<String> {
        val off = System.currentTimeMillis() / 45 % 2 == 1L
        val s = held.values.filter { it.id in BIT && !(off && it.id in turbo) }.map { it.id }.toMutableSet()
        if ("LS" in click3) s += "L3"; if ("RS" in click3) s += "R3"
        return s
    }
    private fun dz(v: Float) = if (abs(v) < .06f) 0f else v
    private fun mouse(x: Float, y: Float) { fx += x; fy += y; val ix = fx.toInt(); val iy = fy.toInt(); fx -= ix; fy -= iy; if (ix != 0 || iy != 0) Hid.move(ix, iy) }

    /** Envoie l'état complet (seuls les changements partent en Bluetooth). */
    fun push() {
        if (editing || turboSet) return
        val on = pressed(); val ls = pos["LS"]; val rs = pos["RS"]
        val lx = if (ls != null) dz(ls.x) else if (tiltOn) tilt else 0f
        val ly = dz(ls?.y ?: 0f)
        if (kbm) {
            val keys = HashSet<Int>(); var m = 0
            for (id in on) when (val k = keyOf(id)) { ML -> m = m or 1; MR -> m = m or 2; 0 -> {} else -> keys += k }
            if (lx < -.35f) keys += 0x04; if (lx > .35f) keys += 0x07; if (ly < -.35f) keys += 0x1A; if (ly > .35f) keys += 0x16
            val (dx, dy) = dir(pos["DPAD"])
            if (dx < 0) keys += 0x50; if (dx > 0) keys += 0x4F; if (dy < 0) keys += 0x52; if (dy > 0) keys += 0x51
            Hid.hold(keys, m)
        } else {
            var b = 0; for (id in on) b = b or (1 shl BIT.getValue(id))
            fun trig(id: String) = if (id !in on) 0f else pos[id]?.y ?: 1f
            Hid.pad(b, hat(), lx, ly, dz(rs?.x ?: aim.x), dz(rs?.y ?: aim.y), trig("L2"), trig("R2"))
        }
    }
    /** Appelé ~60 fois par seconde : turbo, visée, inclinaison, souris au stick droit. */
    fun tick() {
        if (aim.x != 0f || aim.y != 0f) if (System.currentTimeMillis() - aimT > 60) aim = PointF()
        if (kbm) pos["RS"]?.let { mouse(it.x * abs(it.x) * 16f, it.y * abs(it.y) * 16f) }
        push()
        if (tiltOn) invalidate()
    }

    override fun onDraw(g: Canvas) {
        val h = height.toFloat()
        p.style = Paint.Style.FILL; p.alpha = 255
        g.drawColor(C.BG)
        p.color = C.SHELL; g.drawRoundRect(h * .015f, h * .015f, width - h * .015f, h * .985f, h * .16f, h * .16f, p)
        if (model == "Tir") { p.color = C.DIM; p.textSize = h * .032f; g.drawText("Glissez ici pour viser", width * .62f, h * .5f, p) }
        val on = held.values.map { it.id }.toSet()
        for (c in ctls) {
            val x = cx(c); val y = cy(c); val r = rr(c); val dn = c.id in on
            p.style = Paint.Style.FILL
            when (c.type) {
                T.STICK -> {
                    p.color = C.BG; g.drawCircle(x, y, r, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = r * .05f; p.color = if (dn) C.PINK else C.KEY; g.drawCircle(x, y, r * .97f, p)
                    p.style = Paint.Style.FILL; val q = pos[c.id] ?: PointF(if (c.id == "LS" && tiltOn) tilt else 0f, 0f); val kx = x + q.x * r * .5f; val ky = y + q.y * r * .5f
                    p.color = if (dn) C.PINK else C.CREAM; g.drawCircle(kx, ky, r * .5f, p)
                    p.color = if (dn) 0xFFD9256A.toInt() else 0xFFDFD2C4.toInt(); g.drawCircle(kx, ky, r * .34f, p)
                    p.color = if (dn) Color.WHITE else C.BG; p.textSize = r * .18f
                    val t = if (kbm) (if (c.id == "LS") "ZQSD" else "SOURIS") else if (c.id == "LS") "L" else "R"
                    g.drawText(t, kx, ky - (p.ascent() + p.descent()) / 2, p)
                }
                T.DPAD -> {
                    p.color = C.BG; g.drawCircle(x, y, r, p); p.color = C.CREAM; val a = r * .28f; val l = r * .84f; val k = a * .4f
                    g.drawRoundRect(x - l, y - a, x + l, y + a, k, k, p); g.drawRoundRect(x - a, y - l, x + a, y + l, k, k, p)
                    val (dx, dy) = dir(pos[c.id]); p.color = C.PINK
                    if (dx != 0) g.drawRoundRect(if (dx > 0) x + a else x - l, y - a, if (dx > 0) x + l else x - a, y + a, k, k, p)
                    if (dy != 0) g.drawRoundRect(x - a, if (dy > 0) y + a else y - l, x + a, if (dy > 0) y + l else y - a, k, k, p)
                    p.color = 0xFFDFD2C4.toInt(); g.drawCircle(x, y, a * .7f, p)
                }
                else -> {
                    val fill = if (dn) c.color else if (c.type == T.BTN) C.BG else C.KEY
                    p.color = fill
                    val w = hw(c); val v = hh(c); val rad = if (c.type == T.PEDAL) w * .35f else v
                    if (c.type == T.BTN) g.drawCircle(x, y, r, p) else g.drawRoundRect(x - w, y - v, x + w, y + v, rad, rad, p)
                    if (c.type == T.PEDAL && dn) { p.color = 0x44FFFFFF; val f = pos[c.id]?.y ?: 1f; g.drawRoundRect(x - w, y + v - 2 * v * f, x + w, y + v, rad, rad, p) }
                    if (c.type == T.BTN) { p.style = Paint.Style.STROKE; p.strokeWidth = r * .1f; p.color = c.color; g.drawCircle(x, y, r * .94f, p); p.style = Paint.Style.FILL }
                    p.color = if (dn) C.BG else c.color
                    val t = when { kbm && c.id in BIT -> keyName(c.id); c.type == T.PEDAL -> if (c.id == "R2") "GAZ" else "FREIN"; else -> c.id }
                    p.textSize = if (c.type == T.BTN && t.length == 1) r * .95f else r * .55f
                    val mw = w * 1.6f; p.measureText(t).let { if (it > mw) p.textSize *= mw / it }
                    g.drawText(t, x, y - (p.ascent() + p.descent()) / 2, p)
                }
            }
            if (c.id in turbo) { p.color = C.AMBER; g.drawCircle(x + hw(c) * .75f, y - hh(c) * .75f, h * .02f, p) }
            if (editing) { p.style = Paint.Style.STROKE; p.strokeWidth = h * .007f; p.color = if (c === sel) C.PINK else C.DIM
                val w = hw(c) * 1.08f; val v = hh(c) * 1.08f; g.drawRoundRect(x - w, y - v, x + w, y + v, h * .03f, h * .03f, p) }
        }
    }
}
