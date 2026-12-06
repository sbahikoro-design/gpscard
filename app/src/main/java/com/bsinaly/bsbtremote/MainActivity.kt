package com.bsinaly.bsbtremote

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.*
import android.os.*
import android.speech.RecognizerIntent
import android.text.*
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*

@SuppressLint("MissingPermission", "SetTextI18n")
class MainActivity : Activity(), SensorEventListener {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var body: FrameLayout
    private lateinit var pill: TextView
    private lateinit var nav: LinearLayout
    private var screen = "croix"
    private val found = LinkedHashMap<String, BluetoothDevice>()
    private var listBox: LinearLayout? = null
    private var stateTv: TextView? = null
    private var scanBtn: TextView? = null
    private var airOn = false
    private var asked = false
    private var wasReady = false
    private val onState: () -> Unit = { ui.post { refresh() } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Hid.init(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C.BG); setPadding(dp(16), dp(10), dp(16), dp(4)) }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        pill = label("", 14f, C.CREAM, true).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12)); maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            setCompoundDrawablePadding(dp(8)); setOnClickListener { show(if (screen == "connexion") "croix" else "connexion") }
        }
        top.addView(pill, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(KeyView(this, "GAME PAD", R.drawable.ic_game, C.PINK, Color.WHITE, showLabel = true) { openGame() },
            LinearLayout.LayoutParams(dp(104), dp(56)).apply { leftMargin = dp(10) })
        root.addView(top)
        body = FrameLayout(this)
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(10) })
        nav = LinearLayout(this)
        root.addView(nav, LinearLayout.LayoutParams(-1, dp(60)).apply { topMargin = dp(8) })
        root.addView(label("BSINALY – 0779687995", 11f, C.DIM).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(2)) })
        setContentView(root)
        Hid.listen(onState)
        registerReceiver(rx, IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND); addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED); addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        })
        show(if (Hid.prefs.contains("last")) "croix" else "connexion")
        refresh()
        val miss = missing()
        if (miss.isEmpty()) startBt() else requestPermissions(miss.toTypedArray(), 1)
        onNewIntent(intent)
    }
    override fun onNewIntent(i: Intent?) {
        super.onNewIntent(i)
        when (val o = i?.getStringExtra("open")) { null -> {} "game" -> openGame() else -> show(o) }
        i?.removeExtra("open")
    }
    override fun onDestroy() {
        Hid.unlisten(onState); unregisterReceiver(rx)
        super.onDestroy()
    }
    override fun onResume() {
        super.onResume()
        if (missing(false).isEmpty()) Hid.start()
    }
    override fun onPause() { super.onPause(); air(false) }
    @Deprecated("") override fun onBackPressed() { if (screen != "croix") show("croix") else super.onBackPressed() }
    private fun openGame() = startActivity(Intent(this, GameActivity::class.java))
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ---------------------------------------------------------------- Bluetooth
    private fun missing(all: Boolean = true): List<String> {
        val l = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 31) { l += Manifest.permission.BLUETOOTH_CONNECT
            if (all) { l += Manifest.permission.BLUETOOTH_ADVERTISE; l += Manifest.permission.BLUETOOTH_SCAN } }
        if (all && Build.VERSION.SDK_INT >= 33) l += Manifest.permission.POST_NOTIFICATIONS
        return l.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    }
    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (missing(false).isNotEmpty()) { toast("Autorisez « Appareils à proximité » pour utiliser la télécommande."); return }
        startBt(); if (rc == 2) scan()
    }
    private fun startBt() {
        val on = try { Hid.adapter?.isEnabled == true } catch (_: Exception) { false }
        if (Hid.adapter != null && !on && !asked) {
            asked = true
            try { startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 5) } catch (_: Exception) {}
        }
        try { startForegroundService(Intent(this, KeepAlive::class.java)) } catch (_: Exception) {}
        Hid.start()
    }
    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            @Suppress("DEPRECATION") val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
            when (i.action) {
                BluetoothDevice.ACTION_FOUND -> if (d != null && d.type != BluetoothDevice.DEVICE_TYPE_LE && found.put(d.address, d) == null) fillList()
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> if (d != null) { Hid.onBond(d, i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, 0)); fillList() }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> scanBtn?.text = "Rechercher ma télé ou mon PC"
                BluetoothAdapter.ACTION_STATE_CHANGED -> when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0)) {
                    BluetoothAdapter.STATE_ON -> if (missing(false).isEmpty()) Hid.start()
                    BluetoothAdapter.STATE_OFF -> Hid.lost()
                }
            }
        }
    }
    private fun scan() {
        if (Build.VERSION.SDK_INT < 31 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 2); return
        }
        missing().filter { it.contains("BLUETOOTH") }.let { if (it.isNotEmpty()) { requestPermissions(it.toTypedArray(), 3); return } }
        found.clear(); fillList()
        val ok = try { Hid.adapter?.startDiscovery() == true } catch (_: Exception) { false }
        scanBtn?.text = if (ok) "Recherche en cours…" else "Activez le Bluetooth puis réessayez"
    }
    private fun visible() = try {
        startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180))
    } catch (_: Exception) { toast("Activez le Bluetooth et autorisez « Appareils à proximité ».") }

    private fun refresh() {
        val r = Hid.ready
        pill.text = (if (r) "● " else "○ ") + (if (r) Hid.name(Hid.host) else Hid.state) + (if (r) "" else "\nToucher pour connecter")
        pill.setTextColor(if (r) C.MINT else C.CREAM)
        pill.background = round(C.SHELL, dp(20).toFloat())
        stateTv?.text = Hid.state
        if (r != wasReady) { wasReady = r; if (r && screen == "connexion") show("croix") else show(screen) }
    }

    // ---------------------------------------------------------------- écrans
    private fun show(s: String) {
        if (s != "souris") air(false)
        screen = s; listBox = null; stateTv = null; scanBtn = null
        body.removeAllViews()
        body.addView(when (s) { "souris" -> mouse(); "clavier" -> keyboard(); "plus" -> plus(); "connexion" -> connection(); else -> cross() })
        nav.removeAllViews()
        for ((id, t, ic) in listOf(Triple("croix", "Télécommande", R.drawable.ic_cross), Triple("souris", "Souris", R.drawable.ic_mouse),
            Triple("clavier", "Clavier", R.drawable.ic_keyb), Triple("plus", if (Hid.isPc) "Raccourcis" else "Chiffres", R.drawable.ic_more))) {
            val on = id == s
            nav.addView(KeyView(this, t, ic, if (on) C.CREAM else C.SHELL, if (on) C.BG else C.DIM, showLabel = true) { show(id) },
                LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
    }
    private fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun rowOf(h: Int, vararg v: View): LinearLayout = LinearLayout(this).apply {
        v.forEach { addView(it, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }) }
        layoutParams = LinearLayout.LayoutParams(-1, if (h > 0) dp(h) else 0, if (h > 0) 0f else 1f)
    }
    private fun k(t: String, a: String, ic: Int = 0, rep: Boolean = false, bg: Int = C.KEY, lab: Boolean = ic == 0) =
        KeyView(this, t, ic, bg, C.CREAM, rep, lab) { Hid.act(a) }

    private fun cross(): View = col().apply {
        addView(rowOf(64,
            KeyView(this@MainActivity, "Marche", R.drawable.ic_power, C.KEY, C.PINK) {
                if (!Hid.isPc) Hid.act("power") else AlertDialog.Builder(this@MainActivity).setMessage("Mettre le PC en veille ?")
                    .setPositiveButton("Oui") { _, _ -> Hid.act("power") }.setNegativeButton("Non", null).show()
            },
            KeyView(this@MainActivity, "Voix", R.drawable.ic_mic, C.KEY, C.MINT) { listen(7) },
            k("Recherche", "search", R.drawable.ic_search), k("Muet", "mute", R.drawable.ic_mute)))
        addView(FrameLayout(this@MainActivity).apply { setPadding(dp(8), dp(8), dp(8), dp(8)); addView(WheelView(this@MainActivity), FrameLayout.LayoutParams(-1, -1)) },
            LinearLayout.LayoutParams(-1, 0, 1f))
        addView(rowOf(62, k(if (Hid.isPc) "Échap" else "Retour", "back", R.drawable.ic_back, lab = true),
            k(if (Hid.isPc) "Windows" else "Accueil", "home", R.drawable.ic_home, lab = true), k("Menu", "menu", R.drawable.ic_menu, lab = true)))
        addView(rowOf(58, k("VOL −", "vol-", rep = true), k("VOL +", "vol+", rep = true),
            if (Hid.isPc) KeyView(this@MainActivity, "Alt+Tab") { Hid.tap(0x2B, Mod.ALT) } else k("CH −", "ch-", rep = true),
            if (Hid.isPc) KeyView(this@MainActivity, "F11") { Hid.tap(0x44) } else k("CH +", "ch+", rep = true)))
        addView(rowOf(58, k("Précédent", "prev", R.drawable.ic_prev), k("Lecture / pause", "play", R.drawable.ic_play, bg = 0xFF5A2350.toInt()), k("Suivant", "next", R.drawable.ic_next)))
    }

    private fun mouse(): View = col().apply {
        addView(TouchView(this@MainActivity), LinearLayout.LayoutParams(-1, 0, 1f))
        addView(rowOf(64, KeyView(this@MainActivity, "Clic gauche") { Hid.click(1) }, KeyView(this@MainActivity, "Clic droit") { Hid.click(2) }))
        val has = getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null
        addView(rowOf(58, k("Retour", "back", R.drawable.ic_back, lab = false),
            KeyView(this@MainActivity, if (!has) "Pas de gyroscope" else if (airOn) "Viser : OUI" else "Viser en l'air", 0, if (airOn) C.MINT else C.KEY, if (airOn) C.BG else C.CREAM) {
                if (has) { air(!airOn); show("souris") }
            }, k("Accueil", "home", R.drawable.ic_home, lab = false)))
    }

    private fun keyboard(): View = col().apply {
        val ed = EditText(this@MainActivity).apply {
            hint = "Écrivez ici…"; setHintTextColor(C.DIM); setTextColor(C.CREAM); textSize = 18f; minLines = 2; gravity = Gravity.TOP
            background = round(C.SHELL, dp(18).toFloat()); setPadding(dp(16), dp(14), dp(16), dp(14))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
        }
        addView(ed, LinearLayout.LayoutParams(-1, -2))
        fun go(enter: Boolean) { if (!Hid.ready) { toast("Connectez d'abord la télé ou le PC."); return }
            Hid.text(ed.text.toString(), enter); ed.text.clear() }
        addView(rowOf(60, KeyView(this@MainActivity, "Envoyer", 0, C.PINK, Color.WHITE) { go(false) },
            KeyView(this@MainActivity, "Envoyer + Entrée", 0, C.CREAM, C.BG) { go(true) },
            KeyView(this@MainActivity, "Dicter", R.drawable.ic_mic, C.KEY, C.MINT) { dictTarget = ed; listen(8) }))
        addView(rowOf(56, KeyView(this@MainActivity, "Effacer", repeat = true) { Hid.tap(0x2A) }, KeyView(this@MainActivity, "Espace", repeat = true) { Hid.tap(0x2C) }, KeyView(this@MainActivity, "Entrée") { Hid.tap(0x28) }))
        addView(rowOf(56, KeyView(this@MainActivity, "◀", repeat = true) { Hid.act("left") }, KeyView(this@MainActivity, "▲", repeat = true) { Hid.act("up") },
            KeyView(this@MainActivity, "▼", repeat = true) { Hid.act("down") }, KeyView(this@MainActivity, "▶", repeat = true) { Hid.act("right") }))
        addView(rowOf(56, KeyView(this@MainActivity, "Tab") { Hid.tap(0x2B) }, KeyView(this@MainActivity, "Échap") { Hid.tap(0x29) },
            KeyView(this@MainActivity, if (Hid.azerty) "AZERTY" else "QWERTY", 0, C.SHELL, C.AMBER) { Hid.azerty = !Hid.azerty; show("clavier") }))
        addView(label("Si les lettres arrivent mélangées, touchez AZERTY / QWERTY.", 12f, C.DIM).apply { setPadding(dp(6), dp(6), dp(6), 0) })
    }

    private fun plus(): View = col().apply {
        fun s(t: String, key: String, mod: Int) = KeyView(this@MainActivity, t, ts = 14f) { Hid.combo(key, mod) }
        if (Hid.isPc) {
            addView(rowOf(0, s("Copier", "c", Mod.CTRL), s("Coller", "v", Mod.CTRL), s("Annuler", "z", Mod.CTRL)))
            addView(rowOf(0, s("Tout sélect.", "a", Mod.CTRL), s("Enregistrer", "s", Mod.CTRL), s("Capture", "s", Mod.WIN or Mod.SHIFT)))
            addView(rowOf(0, s("Bureau", "d", Mod.WIN), s("Explorateur", "e", Mod.WIN), s("Verrouiller", "l", Mod.WIN)))
            addView(rowOf(0, s("Fermer fenêtre", "f4", Mod.ALT), s("Nouvel onglet", "t", Mod.CTRL), s("Fermer onglet", "w", Mod.CTRL)))
            addView(rowOf(0, s("Actualiser", "f5", 0), s("Diapo −", "pgup", 0), s("Diapo +", "pgdn", 0)))
        } else {
            for (r in listOf("123", "456", "789")) addView(rowOf(0, *r.map { k(it.toString(), it.toString()) }.toTypedArray()))
            addView(rowOf(0, k("Guide", "guide"), k("0", "0"), k("Info", "info")))
            addView(rowOf(0, k("Applis", "recent"), k("Sous-titres", "cc"), k("Assistant", "assist")))
            addView(rowOf(46, k("", "red", bg = 0xFFE5394B.toInt()), k("", "green", bg = 0xFF35B86B.toInt()), k("", "yellow", bg = 0xFFE9B824.toInt()), k("", "blue", bg = 0xFF3B7DE0.toInt())))
        }
    }

    private fun btn(t: String, bg: Int, fg: Int, f: () -> Unit) = label(t, 16f, fg, true).apply {
        gravity = Gravity.CENTER; setPadding(dp(14), dp(16), dp(14), dp(16)); background = round(bg, dp(18).toFloat()); setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
    }
    private fun connection(): View = ScrollView(this).apply {
        addView(col().apply {
            addView(label("Connecter une télé ou un PC", 22f, C.CREAM, true))
            stateTv = label(Hid.state, 14f, C.MINT).apply { setPadding(0, dp(4), 0, dp(4)) }; addView(stateTv)
            addView(label("Sur la télé ou le PC, ouvrez Paramètres › Bluetooth › Ajouter un appareil. Puis ici :", 14f, C.DIM))
            scanBtn = btn("Rechercher ma télé ou mon PC", C.PINK, Color.WHITE) { scan() }; addView(scanBtn)
            addView(btn("Rendre ce téléphone visible", C.CREAM, C.BG) { visible() })
            listBox = col().apply { setPadding(0, dp(10), 0, 0) }; addView(listBox)
            fillList()
            addView(label("Réglages", 18f, C.CREAM, true).apply { setPadding(0, dp(18), 0, 0) })
            addView(btn("L'appareil est : " + if (Hid.isPc) "un PC" else "une télé / box", C.SHELL, C.AMBER) { Hid.isPc = !Hid.isPc; show("connexion") })
            addView(btn(if (Hid.padOnly) "Type : manette seule" else "Type : télécommande + manette", C.SHELL, C.AMBER) {
                AlertDialog.Builder(this@MainActivity).setTitle(if (Hid.padOnly) "Revenir à télécommande + manette ?" else "Passer en manette seule ?")
                    .setMessage((if (Hid.padOnly) "" else "À utiliser seulement si un jeu ne reconnaît pas la manette. La télécommande, la souris et le clavier seront coupés.\n\n") +
                        "Ensuite, oubliez ce téléphone dans le Bluetooth de la télé ou du PC, puis associez-le de nouveau.")
                    .setPositiveButton("Oui") { _, _ -> Hid.padOnly = !Hid.padOnly; show("connexion") }.setNegativeButton("Non", null).show()
            })
            if (Hid.ready) addView(btn("Se déconnecter", C.SHELL, C.CREAM) { Hid.disconnect() })
            addView(label("Ça ne se connecte pas ?\n1. Oubliez l'association des deux côtés, puis recommencez.\n2. Fermez BS MAGIC KEYBOARD : une seule appli à la fois peut utiliser ce mode.\n3. Gardez cette appli ouverte pendant l'association.", 13f, C.DIM).apply { setPadding(0, dp(16), 0, dp(16)); setLineSpacing(0f, 1.25f) })
        })
    }
    private fun fillList() {
        val box = listBox ?: return
        box.removeAllViews()
        if (missing(false).isNotEmpty()) return
        val b = Hid.bonded()
        fun add(d: BluetoothDevice, sub: String) = box.addView(col().apply {
            setPadding(dp(16), dp(12), dp(16), dp(12)); background = round(C.SHELL, dp(16).toFloat())
            addView(label(Hid.name(d), 16f, C.CREAM, true)); addView(label(sub, 12f, C.DIM))
            setOnClickListener { Hid.connect(d) }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        })
        b.forEach { add(it, if (it.address == Hid.host?.address) "Connecté" else "Déjà associé – toucher pour connecter") }
        val seen = b.map { it.address }.toSet()
        found.values.filter { it.address !in seen && Hid.name(it) != it.address }.forEach { add(it, "Trouvé – toucher pour associer") }
    }

    // ---------------------------------------------------------------- voix
    private var dictTarget: EditText? = null
    private fun listen(rc: Int) = try {
        startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, if (rc == 7) "« Monte le son », « Accueil », « Cherche Magic System »…" else "Dictez le texte"), rc)
    } catch (_: Exception) { toast("La reconnaissance vocale Google n'est pas installée sur ce téléphone.") }
    @Deprecated("") override fun onActivityResult(rc: Int, res: Int, data: Intent?) {
        super.onActivityResult(rc, res, data)
        val t = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
        if (rc == 8) { dictTarget?.append(t); return }
        if (rc != 7) return
        val f = Voice.flat(t)
        if (f.contains("manette") || f.contains("mode jeu")) { openGame(); return }
        if (!Hid.ready) { toast("Connectez d'abord la télé ou le PC."); return }
        toast(Voice.run(t) ?: "« $t » : non compris. Essayez « écris … », « cherche … », « monte le son ».")
    }

    // ---------------------------------------------------------------- souris en l'air
    private fun air(on: Boolean) {
        if (on == airOn) return
        airOn = on
        val sm = getSystemService(SensorManager::class.java)
        if (on) sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE), SensorManager.SENSOR_DELAY_GAME) else sm.unregisterListener(this)
    }
    private var gx = 0f; private var gy = 0f
    override fun onSensorChanged(e: SensorEvent) {
        val a = -e.values[2]; val b = -e.values[0]
        if (Math.abs(a) > .03f) gx += a * 18f
        if (Math.abs(b) > .03f) gy += b * 18f
        val ix = gx.toInt(); val iy = gy.toInt(); gx -= ix; gy -= iy
        if (ix != 0 || iy != 0) Hid.move(ix, iy)
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    override fun onKeyDown(c: Int, e: KeyEvent?): Boolean {
        if (Hid.ready && c == KeyEvent.KEYCODE_VOLUME_UP) { Hid.act("vol+"); return true }
        if (Hid.ready && c == KeyEvent.KEYCODE_VOLUME_DOWN) { Hid.act("vol-"); return true }
        return super.onKeyDown(c, e)
    }
    override fun onKeyUp(c: Int, e: KeyEvent?) = if (Hid.ready && (c == KeyEvent.KEYCODE_VOLUME_UP || c == KeyEvent.KEYCODE_VOLUME_DOWN)) true else super.onKeyUp(c, e)
}
