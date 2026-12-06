package com.bsinaly.bsbtremote

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Rect
import android.hardware.*
import android.os.*
import android.view.*
import android.widget.*
import kotlin.math.*

/** Écran manette de jeu (paysage, plein écran). */
@SuppressLint("SetTextI18n")
class GameActivity : Activity(), SensorEventListener {
    private lateinit var pad: PadView
    private lateinit var bar: LinearLayout
    private lateinit var info: TextView
    private val ui = Handler(Looper.getMainLooper())
    private val onState: () -> Unit = { ui.post { state() } }
    private var lastBack = 0L
    private val loop = object : Runnable { override fun run() { pad.tick(); ui.postDelayed(this, 16) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Hid.init(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        val f = FrameLayout(this)
        pad = PadView(this).apply { onSel = { menu() }; tiltOn = model == "Course" }
        pad.addOnLayoutChangeListener { v, _, _, r, bt, _, _, _, _ ->
            if (Build.VERSION.SDK_INT >= 29) v.systemGestureExclusionRects = listOf(Rect(0, bt / 3, dp(60), bt), Rect(r - dp(60), bt / 3, r, bt)) }
        f.addView(pad, FrameLayout.LayoutParams(-1, -1))
        bar = LinearLayout(this)
        f.addView(bar, FrameLayout.LayoutParams(-2, dp(38), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(10) })
        info = label("", 12f, C.DIM, true).apply { gravity = Gravity.CENTER }
        f.addView(info, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(54) })
        setContentView(f)
        menu(); state()
    }
    private fun state() {
        info.text = when { pad.editing -> "Déplacez les boutons avec le doigt"; pad.turboSet -> "Touchez les boutons à mettre en turbo"
            Hid.ready -> "● " + Hid.name(Hid.host); else -> "○ Non connecté" }
        info.setTextColor(if (Hid.ready && !pad.editing && !pad.turboSet) C.MINT else C.AMBER)
    }
    private fun b(t: String, on: Boolean = false, f: () -> Unit) = bar.addView(label(t, 12.5f, if (on) C.BG else C.CREAM, true).apply {
        gravity = Gravity.CENTER; setPadding(dp(11), 0, dp(11), 0); background = round(if (on) C.MINT else C.KEY, dp(19).toFloat()); setOnClickListener { f(); menu(); state() }
        layoutParams = LinearLayout.LayoutParams(-2, -1).apply { setMargins(dp(3), 0, dp(3), 0) }
    })
    private fun menu() {
        bar.removeAllViews()
        if (pad.editing) {
            b("−") { pad.resize(.9f) }; b("+") { pad.resize(1.1f) }
            val s = pad.sel
            if (s != null && s.id in PadView.BIT && pad.kbm) b("Touche : " + pad.keyName(s.id)) {
                AlertDialog.Builder(this).setTitle("Touche du PC pour ${s.id}").setItems(PadView.KEYNAMES.map { it.first }.toTypedArray()) { _, i -> pad.setKey(s.id, PadView.KEYNAMES[i].second); menu() }.show()
            }
            b("Réinitialiser") { pad.reset() }; b("Terminé", true) { pad.editing = false }
            return
        }
        if (pad.turboSet) { b("Terminé", true) { pad.turboSet = false }; return }
        b("✕") { finish() }
        b(pad.model + " ▾") { AlertDialog.Builder(this).setTitle("Modèle de manette").setItems(arrayOf("Console – complète", "Course – volant par inclinaison + pédales", "Tir – viser en glissant le doigt", "Rétro – grosse croix et gros boutons")) { _, i ->
            pad.setModel(PadView.MODELS[i]); pad.tiltOn = pad.model == "Course"; menu() }.show() }
        b(if (pad.kbm) "Clavier PC" else "Manette", pad.kbm) { if (Hid.padOnly) { Toast.makeText(this, "Indisponible en type « manette seule ».", Toast.LENGTH_SHORT).show() } else pad.kbm = !pad.kbm }
        b("Volant", pad.tiltOn) { pad.tiltOn = !pad.tiltOn; pad.tilt = 0f; pad.invalidate() }
        b("Turbo") { pad.turboSet = true }
        b("Modifier") { pad.editing = true }
    }
    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (!has) { pad.clear(); return }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { it.hide(WindowInsets.Type.systemBars()); it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        } else @Suppress("DEPRECATION") {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }
    override fun onResume() {
        super.onResume(); Hid.listen(onState); Hid.start(); ui.post(loop); state()
        val sm = getSystemService(SensorManager::class.java)
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }
    override fun onPause() {
        super.onPause(); Hid.unlisten(onState); ui.removeCallbacks(loop); pad.clear()
        getSystemService(SensorManager::class.java).unregisterListener(this)
    }
    @Suppress("DEPRECATION")
    override fun onSensorChanged(e: SensorEvent) {
        if (!pad.tiltOn) return
        val gx = if (windowManager.defaultDisplay.rotation == Surface.ROTATION_270) e.values[1] else -e.values[1]
        val deg = Math.toDegrees(asin((-gx / 9.81f).coerceIn(-1f, 1f)).toDouble()).toFloat()
        val v = if (abs(deg) < 2.5f) 0f else ((abs(deg) - 2.5f) / 32f).coerceAtMost(1f) * sign(deg)
        pad.tilt += (v - pad.tilt) * .45f
        if (abs(pad.tilt) < .02f) pad.tilt = 0f
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    @Deprecated("") override fun onBackPressed() {
        val n = System.currentTimeMillis()
        if (n - lastBack < 2000) { finish(); return }
        lastBack = n; Toast.makeText(this, "Encore une fois pour quitter la manette", Toast.LENGTH_SHORT).show()
    }
    override fun onKeyDown(c: Int, e: KeyEvent?): Boolean {
        if (Hid.ready && c == KeyEvent.KEYCODE_VOLUME_UP) { Hid.act("vol+"); return true }
        if (Hid.ready && c == KeyEvent.KEYCODE_VOLUME_DOWN) { Hid.act("vol-"); return true }
        return super.onKeyDown(c, e)
    }
}
