package com.bsinaly.bsnetrestore

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class MainActivity : Activity(), SensorEventListener {

    private val h = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("bsnr", MODE_PRIVATE) }
    private lateinit var content: FrameLayout
    private val pages = ArrayList<View>()
    private val tabs = ArrayList<TextView>()
    private var tab = 0
    private lateinit var netChip: TextView

    // SIGNAL
    private lateinit var gauge: GaugeView
    private lateinit var genTv: TextView
    private lateinit var opTv: TextView
    private lateinit var trTv: TextView
    private lateinit var trendTv: TextView
    private lateinit var bestTv: TextView
    private lateinit var spark: SparkView
    private lateinit var huntBtn: TextView
    private lateinit var cellsTv: TextView
    private lateinit var wifiTv: TextView
    private var hunting = false
    private var lastHuntBeep = 0L

    // CARTE
    private lateinit var map: MapView
    private lateinit var arrow: ArrowView
    private lateinit var spotTv: TextView
    private lateinit var mapStat: TextView
    private val scaleBtns = ArrayList<TextView>()
    private var spot: Spot? = null
    private var spotAt = 0L

    // CIEL
    private lateinit var sky: SkyView
    private lateinit var skySum: TextView
    private lateinit var skyList: LinearLayout
    private lateinit var posTv: TextView

    // RESTAURER
    private lateinit var restoreBtn: TextView
    private lateinit var progress: ProgressBar
    private lateinit var stepTv: TextView
    private lateinit var resultBox: LinearLayout
    private var diagRunning = false

    // SURVIE
    private lateinit var watchBtn: TextView
    private lateinit var watchTv: TextView
    private lateinit var survPos: TextView
    private lateinit var phoneEt: EditText

    // boussole
    private var sm: SensorManager? = null
    private var azimuth = 0f
    private var hasCompass = false

    private var engineOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(build())
        select(0)
        askPerms()
    }

    override fun onStart() {
        super.onStart()
        if (!engineOn) { Engine.acquire(this); engineOn = true }
        sm = getSystemService(SENSOR_SERVICE) as SensorManager
        sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
            hasCompass = true; sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        h.removeCallbacks(anim); h.post(anim)
        h.removeCallbacks(data); h.post(data)
    }

    override fun onStop() {
        h.removeCallbacks(anim); h.removeCallbacks(data)
        try { sm?.unregisterListener(this) } catch (_: Exception) {}
        if (engineOn) { Engine.release(); engineOn = false }
        super.onStop()
    }

    // ================================================================== mise en page

    private fun build(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(8))
        }
        head.addView(View(this).apply { background = getDrawable(R.drawable.ic_launcher) }, LinearLayout.LayoutParams(dp(42), dp(42)))
        val ht = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
        ht.addView(tv("BS NETWORK RESTORE", 19f, C.CYAN, true).apply { letterSpacing = 0.04f })
        ht.addView(tv("Trouver · Réparer · Survivre sans réseau", 12f, C.GREY))
        head.addView(ht, lp(0, weight = 1f))
        netChip = tv("…", 11f, C.BG, true).apply {
            gravity = Gravity.CENTER; setPadding(dp(10), dp(5), dp(10), dp(5)); background = box(C.GREY, 20)
        }
        head.addView(netChip)
        root.addView(head)

        content = FrameLayout(this)
        root.addView(content, lp(h = 0, weight = 1f))
        for (p in listOf(pageSignal(), pageMap(), pageSky(), pageRestore(), pageSurvival())) {
            val sv = ScrollView(this).apply { isFillViewport = true; addView(p) }
            pages.add(sv); content.addView(sv)
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = box(C.CARD, 0, 1, C.LINE)
            setPadding(dp(4), dp(6), dp(4), dp(8))
        }
        val names = listOf("📶\nSIGNAL", "🗺\nCARTE", "🛰\nCIEL", "⚡\nRESTAURER", "🆘\nSURVIE")
        names.forEachIndexed { i, n ->
            val t = tv(n, 10.5f, C.GREY, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(6))
                setOnClickListener { select(i) }
            }
            tabs.add(t); bar.addView(t, lp(0, weight = 1f).apply { marginStart = dp(2); marginEnd = dp(2) })
        }
        root.addView(bar)
        return root
    }

    private fun page(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(6), dp(14), dp(24))
    }

    private fun title(t: String) = tv(t, 12f, C.GREY, true).apply { letterSpacing = 0.12f; setPadding(dp(2), 0, 0, dp(6)) }

    private fun chip(label: String): Pair<LinearLayout, TextView> {
        val l = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = box(C.CARD, 14, 1, C.LINE)
            setPadding(dp(10), dp(8), dp(10), dp(9))
        }
        l.addView(tv(label, 10f, C.GREY, true))
        val v = tv("—", 14f, C.TEXT, true).apply { maxLines = 1 }
        l.addView(v)
        return l to v
    }

    private fun select(i: Int) {
        tab = i
        pages.forEachIndexed { k, v -> v.visibility = if (k == i) View.VISIBLE else View.GONE }
        tabs.forEachIndexed { k, t ->
            t.setTextColor(if (k == i) C.BG else C.GREY)
            t.background = if (k == i) box(C.CYAN, 14) else null
        }
        refresh()
    }

    // ------------------------------------------------------------------ SIGNAL

    private fun pageSignal(): View {
        val p = page()
        val gc = card()
        gauge = GaugeView(this)
        gc.addView(gauge, lp())
        trendTv = tv("", 13f, C.GREY).apply { gravity = Gravity.CENTER }
        gc.addView(trendTv, lp())
        p.addView(gc, lp())

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val (c1, v1) = chip("TECHNO"); genTv = v1
        val (c2, v2) = chip("OPÉRATEUR"); opTv = v2
        val (c3, v3) = chip("CONNEXION"); trTv = v3
        row.addView(c1, lp(0, weight = 0.8f)); row.addView(c2, lp(0, weight = 1.2f).apply { marginStart = dp(8) })
        row.addView(c3, lp(0, weight = 1.3f).apply { marginStart = dp(8) })
        p.addView(row, lp(top = dp(10)))

        huntBtn = button("🎯  CHASSEUR DE SIGNAL", C.LIME, C.BG, 16f) { toggleHunt() }
        p.addView(huntBtn, lp(top = dp(12)))
        p.addView(tv("Marchez lentement en tenant le téléphone : le bip devient plus rapide et plus aigu quand le signal s'améliore. Arrêtez-vous là où il est le plus aigu.", 12.5f, C.GREY).apply { setPadding(dp(4), dp(6), dp(4), 0) })

        val sc = card()
        sc.addView(title("QUALITÉ SUR LES 4 DERNIÈRES MINUTES"))
        spark = SparkView(this)
        sc.addView(spark, lp(h = dp(90)))
        bestTv = tv("", 12.5f, C.GREY).apply { setPadding(0, dp(8), 0, 0) }
        sc.addView(bestTv)
        p.addView(sc, lp(top = dp(14)))

        val cc = card()
        cc.addView(title("ANTENNES CAPTÉES AUTOUR DE VOUS"))
        cellsTv = tv("Recherche…", 14f)
        cc.addView(cellsTv)
        wifiTv = tv("", 13f, C.CYAN).apply { setPadding(0, dp(8), 0, 0) }
        cc.addView(wifiTv)
        p.addView(cc, lp(top = dp(12)))

        val honest = card()
        honest.addView(title("COMMENT L'APPLI VOUS FAIT GAGNER DU RÉSEAU"))
        honest.addView(tv("La puissance radio dépend de l'antenne de votre téléphone : aucune appli ne peut l'augmenter (les « boosters » du Play Store ne font rien). BS NETWORK RESTORE vous fait gagner du réseau pour de vrai : en trouvant le meilleur endroit, la meilleure technologie (4G), le DNS le plus rapide, et en relançant une connexion bloquée.", 13f, C.TEXT))
        p.addView(honest, lp(top = dp(12)))
        return p
    }

    private fun toggleHunt() {
        hunting = !hunting
        gauge.hunting = hunting
        huntBtn.text = if (hunting) "⏹  ARRÊTER LE CHASSEUR" else "🎯  CHASSEUR DE SIGNAL"
        huntBtn.background = box(if (hunting) C.CORAIL else C.LIME, 14)
    }

    // ------------------------------------------------------------------ CARTE

    private fun pageMap(): View {
        val p = page()
        map = MapView(this)
        p.addView(map, lp())

        val sr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(500f to "500 m", 2000f to "2 km", 10000f to "10 km", 50000f to "50 km").forEachIndexed { i, (m, n) ->
            val b = ghost(n) { setScale(m) }
            scaleBtns.add(b); sr.addView(b, lp(0, weight = 1f).apply { if (i > 0) marginStart = dp(6) })
        }
        p.addView(sr, lp(top = dp(10)))

        val bc = card()
        val br = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        arrow = ArrowView(this)
        br.addView(arrow, LinearLayout.LayoutParams(dp(92), dp(92)))
        spotTv = tv("", 14f).apply { setPadding(dp(14), 0, 0, 0) }
        br.addView(spotTv, lp(0, weight = 1f))
        bc.addView(br)
        bc.addView(ghost("📍  Ouvrir ce point dans Maps") {
            val s = spot ?: return@ghost
            go(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${s.lat},${s.lon}?q=${s.lat},${s.lon}(Meilleur signal)")))
        }, lp(top = dp(10)))
        p.addView(bc, lp(top = dp(12)))

        val lc = card()
        lc.addView(title("LÉGENDE"))
        val lg = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((col, n) in listOf(C.LIME to "Excellent", C.CYAN to "Bon", C.JAUNE to "Faible", C.ORANGE to "Très faible", C.CORAIL to "Aucun")) {
            val item = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            item.addView(View(this).apply { background = box(col, 3) }, LinearLayout.LayoutParams(dp(11), dp(11)))
            item.addView(tv(n, 10.5f, C.GREY).apply { setPadding(dp(4), 0, 0, 0) })
            lg.addView(item, lp(0, weight = 1f))
        }
        lc.addView(lg)
        mapStat = tv("", 12.5f, C.GREY).apply { setPadding(0, dp(10), 0, 0) }
        lc.addView(mapStat)
        lc.addView(tv("Chaque déplacement enrichit la carte. Activez la VEILLE (onglet SURVIE) pour continuer à relever le signal écran éteint, pendant vos trajets dans les Zones.", 12.5f, C.TEXT).apply { setPadding(0, dp(6), 0, 0) })
        lc.addView(ghost("🗑  Effacer la carte", C.CORAIL) {
            AlertDialog.Builder(this).setTitle("Effacer la carte du réseau ?")
                .setMessage("Tous les relevés seront supprimés.")
                .setPositiveButton("Effacer") { _, _ -> Engine.clearMap(); spot = null; refresh() }
                .setNegativeButton("Annuler", null).show()
        }, lp(top = dp(10)))
        p.addView(lc, lp(top = dp(12)))
        setScale(prefs.getFloat("scale", 2000f))
        return p
    }

    private fun setScale(m: Float) {
        map.rangeM = m; prefs.edit().putFloat("scale", m).apply()
        val vals = listOf(500f, 2000f, 10000f, 50000f)
        scaleBtns.forEachIndexed { i, b ->
            val on = abs(vals[i] - m) < 1f
            b.setTextColor(if (on) C.BG else C.CYAN)
            b.background = if (on) box(C.CYAN, 14) else box(C.CARD2, 14, 1, C.LINE)
        }
        spotAt = 0L; refresh()
    }

    // ------------------------------------------------------------------ CIEL

    private fun pageSky(): View {
        val p = page()
        val c = card()
        sky = SkyView(this)
        c.addView(sky, lp())
        skySum = tv("", 15f, C.TEXT, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) }
        c.addView(skySum)
        c.addView(tv("● plein = utilisé pour votre position   ○ vide = visible", 11.5f, C.GREY).apply { gravity = Gravity.CENTER })
        p.addView(c, lp())

        val lc = card()
        lc.addView(title("CONSTELLATIONS CAPTÉES"))
        skyList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lc.addView(skyList)
        p.addView(lc, lp(top = dp(12)))

        val pc = card()
        pc.addView(title("VOTRE POSITION — SANS RÉSEAU NI INTERNET"))
        posTv = tv("En attente du GPS… (allez à découvert)", 14f)
        pc.addView(posTv)
        p.addView(pc, lp(top = dp(12)))

        val ic = card()
        ic.addView(title("ET INTERNET PAR SATELLITE ?"))
        ic.addView(tv("Les satellites ci-dessus (GPS, Galileo, GLONASS, BeiDou) envoient uniquement l'heure et leur position : ils permettent de vous localiser partout, mais ne transportent pas Internet, et le téléphone ne peut rien leur envoyer.\n\nPour avoir Internet par satellite, il faut du matériel dédié : une antenne type Starlink (que l'on partage ensuite en Wi-Fi), ou un téléphone récent compatible messagerie satellite avec un opérateur qui le propose.\n\nCe que l'appli fait avec les satellites : vous localiser hors réseau, cartographier le signal et vous guider vers la zone de réseau la plus proche.", 13f, C.TEXT))
        p.addView(ic, lp(top = dp(12)))
        return p
    }

    // ------------------------------------------------------------------ RESTAURER

    private fun pageRestore(): View {
        val p = page()
        val c = card()
        restoreBtn = tv("⚡\nRESTAURER\nMA CONNEXION", 20f, C.BG, true).apply {
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(C.CYAN, C.LIME)
            ).apply { shape = android.graphics.drawable.GradientDrawable.OVAL }
            setOnClickListener { runDiag() }
        }
        val holder = FrameLayout(this)
        holder.addView(restoreBtn, FrameLayout.LayoutParams(dp(190), dp(190), Gravity.CENTER))
        c.addView(holder, lp(h = dp(206)))
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = 0 }
        c.addView(progress, lp(top = dp(8)))
        stepTv = tv("Diagnostic complet : antenne, Internet, DNS, latence, débit — puis les remèdes adaptés à VOTRE situation.", 13f, C.GREY).apply { gravity = Gravity.CENTER }
        c.addView(stepTv, lp(top = dp(4)))
        p.addView(c, lp())

        resultBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        p.addView(resultBox, lp())

        val tc = card()
        tc.addView(title("OUTILS RAPIDES"))
        val tools = listOf(
            "✈️  Mode avion" to "airplane", "📡  Réseau mobile" to "mobile",
            "🔀  Choix opérateur" to "operator", "📶  Wi-Fi" to "wifi",
            "🌐  Panneau Internet" to "internet", "🧭  DNS privé" to "dns:one.one.one.one",
            "📉  Données utilisées" to "datasaver", "🛠  Menu radio caché" to "radio",
        )
        var row: LinearLayout? = null
        tools.forEachIndexed { i, (n, a) ->
            if (i % 2 == 0) { row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; tc.addView(row, lp(top = dp(8))) }
            row?.addView(ghost(n) { act(a) }, lp(0, weight = 1f).apply { if (i % 2 == 1) marginStart = dp(8) })
        }
        tc.addView(tv("Menu radio caché : sur beaucoup de téléphones il permet de forcer « LTE only ». S'il ne s'ouvre pas, composez *#*#4636#*#* dans le clavier téléphone.", 11.5f, C.GREY).apply { setPadding(0, dp(10), 0, 0) })
        p.addView(tc, lp(top = dp(12)))
        return p
    }

    private fun runDiag() {
        if (diagRunning) return
        diagRunning = true
        restoreBtn.alpha = 0.5f
        resultBox.removeAllViews()
        Thread {
            val r = Diag.run(this) { msg, pc -> runOnUiThread { stepTv.text = msg; progress.progress = pc } }
            runOnUiThread { diagRunning = false; restoreBtn.alpha = 1f; showReport(r) }
        }.start()
    }

    private fun showReport(r: Report) {
        resultBox.removeAllViews()
        val c = card()
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(tv("${r.score}", 46f, C.q(r.score), true))
        val tt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
        tt.addView(tv("/100 · SANTÉ DE LA CONNEXION", 11f, C.GREY, true))
        tt.addView(tv(when { r.score >= 80 -> "Excellente"; r.score >= 60 -> "Correcte"; r.score >= 35 -> "Dégradée"; else -> "En panne" }, 18f, C.q(r.score), true))
        top.addView(tt)
        c.addView(top)
        fun line(k: String, v: String, col: Int = C.TEXT) {
            val l = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
            l.addView(tv(k, 13f, C.GREY), lp(0, weight = 1f))
            l.addView(tv(v, 13f, col, true))
            c.addView(l)
        }
        line("Connexion", if (!r.connected) "Aucune" else r.transport + if (r.validated) " ✓" else " (sans Internet)", if (r.validated) C.LIME else C.CORAIL)
        line("DNS du téléphone", r.systemDnsMs?.let { "$it ms" } ?: "échec", r.systemDnsMs?.let { if (it < 150) C.LIME else C.JAUNE } ?: C.CORAIL)
        line("Latence", r.latencyMs?.let { "$it ms" } ?: "échec", r.latencyMs?.let { if (it < 250) C.LIME else if (it < 700) C.JAUNE else C.ORANGE } ?: C.CORAIL)
        line("Débit descendant", r.mbps?.let { String.format(Locale.FRANCE, "%.1f Mbit/s", it) } ?: "échec", r.mbps?.let { if (it > 5) C.LIME else if (it > 1) C.JAUNE else C.ORANGE } ?: C.CORAIL)
        c.addView(tv("SERVEURS DNS (du plus rapide au plus lent)", 10.5f, C.GREY, true).apply { setPadding(0, dp(12), 0, dp(2)) })
        for (d in r.dns) line("${d.name} (${d.ip})", d.ms?.let { "$it ms" } ?: "—", if (d == r.dns.first() && d.ms != null) C.LIME else C.TEXT)
        resultBox.addView(c, lp(top = dp(12)))

        resultBox.addView(title("REMÈDES CONSEILLÉS").apply { setPadding(dp(2), dp(16), 0, dp(4)) })
        r.fixes.forEachIndexed { i, f ->
            val fc = card()
            fc.addView(tv("${i + 1}. ${f.title}", 15f, C.CYAN, true))
            fc.addView(tv(f.why, 13f, C.TEXT).apply { setPadding(0, dp(4), 0, 0) })
            if (f.action != "none") fc.addView(button("Faire maintenant", C.CARD2, C.LIME, 14f) { act(f.action) }, lp(top = dp(10)))
            resultBox.addView(fc, lp(top = dp(8)))
        }
        if (r.validated) Beeper.tone(1100, 120) else Beeper.tone(330, 260)
    }

    // ------------------------------------------------------------------ SURVIE

    private fun pageSurvival(): View {
        val p = page()
        val wc = card()
        wc.addView(title("VEILLE RÉSEAU"))
        watchTv = tv("", 13f, C.TEXT)
        wc.addView(watchTv)
        watchBtn = button("", C.LIME, C.BG, 15f) { toggleWatch() }
        wc.addView(watchBtn, lp(top = dp(10)))
        p.addView(wc, lp())

        val pc = card()
        pc.addView(title("MA POSITION GPS (FONCTIONNE SANS RÉSEAU)"))
        survPos = tv("En attente du GPS…", 15f, C.TEXT, true)
        pc.addView(survPos)
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        r.addView(ghost("📋  Copier") { copy(posText()) }, lp(0, weight = 1f))
        r.addView(ghost("↗  Partager") {
            go(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, sosText()), "Partager ma position"))
        }, lp(0, weight = 1f).apply { marginStart = dp(8) })
        pc.addView(r, lp(top = dp(10)))
        p.addView(pc, lp(top = dp(12)))

        val sc = card()
        sc.addView(title("SMS DE SECOURS AVEC POSITION"))
        sc.addView(tv("Un SMS passe souvent avec une seule barre, même en 2G, quand Internet ne marche pas.", 12.5f, C.GREY))
        phoneEt = EditText(this).apply {
            hint = "Numéro du contact (ex. 07 XX XX XX XX)"; setHintTextColor(C.GREY); setTextColor(C.TEXT)
            inputType = InputType.TYPE_CLASS_PHONE
            background = box(C.CARD2, 12, 1, C.LINE); setPadding(dp(12), dp(10), dp(12), dp(10))
            setText(prefs.getString("sos", ""))
        }
        sc.addView(phoneEt, lp(top = dp(10)))
        sc.addView(button("✉️  ENVOYER MA POSITION PAR SMS", C.CORAIL, C.TEXT, 15f) {
            val num = phoneEt.text.toString().trim()
            prefs.edit().putString("sos", num).apply()
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(num))).putExtra("sms_body", sosText())
            go(i)
        }, lp(top = dp(10)))
        p.addView(sc, lp(top = dp(12)))

        val ec = card()
        ec.addView(title("NUMÉROS D'URGENCE (CÔTE D'IVOIRE)"))
        val er = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Police\n110" to "110", "Pompiers\n180" to "180", "SAMU\n185" to "185").forEachIndexed { i, (n, num) ->
            er.addView(ghost(n, C.CORAIL) { go(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$num"))) },
                lp(0, weight = 1f).apply { if (i > 0) marginStart = dp(8) })
        }
        ec.addView(er)
        ec.addView(tv("Les appels d'urgence passent par n'importe quel opérateur disponible, même sans crédit.", 11.5f, C.GREY).apply { setPadding(0, dp(8), 0, 0) })
        p.addView(ec, lp(top = dp(12)))
        return p
    }

    private fun toggleWatch() {
        if (WatchService.running) { WatchService.stop(this); h.postDelayed({ refresh() }, 400); return }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) { askPerms(); return }
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            Toast.makeText(this, "Activez la localisation (GPS) puis revenez", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)); return
        }
        WatchService.start(this)
        h.postDelayed({ refresh() }, 400)
    }

    private fun posText(): String {
        val l = Engine.loc ?: return "Position inconnue"
        return String.format(Locale.US, "%.6f, %.6f", l.latitude, l.longitude)
    }

    private fun sosText(): String {
        val l = Engine.loc ?: return "BS NETWORK RESTORE : je n'ai pas encore de position GPS."
        val t = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(l.time))
        return String.format(Locale.US,
            "Je suis ici : https://maps.google.com/?q=%.6f,%.6f (précision ±%d m, %s). Envoyé par BS NETWORK RESTORE.",
            l.latitude, l.longitude, l.accuracy.toInt(), t)
    }

    private fun dms(v: Double, pos: String, neg: String): String {
        val a = abs(v); val d = a.toInt(); val mF = (a - d) * 60; val m = mF.toInt(); val s = (mF - m) * 60
        return String.format(Locale.FRANCE, "%d°%02d'%04.1f\" %s", d, m, s, if (v >= 0) pos else neg)
    }

    // ================================================================== actions

    private fun act(a: String) {
        when {
            a == "airplane" -> { toast("Activez le mode avion, attendez 10 secondes, puis désactivez-le."); go(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) }
            a == "mobile" -> go(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
            a == "operator" -> go(Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
            a == "wifi" -> go(Intent(Settings.ACTION_WIFI_SETTINGS))
            a == "internet" -> if (Build.VERSION.SDK_INT >= 29) go(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) else go(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            a == "datasaver" -> go(Intent(Settings.ACTION_DATA_USAGE_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
            a.startsWith("dns:") -> {
                val host = a.removePrefix("dns:")
                copy(host)
                toast("« $host » copié. Choisissez DNS privé → Nom d'hôte, puis collez.")
                go(Intent("android.settings.PRIVATE_DNS_SETTINGS"), Intent(Settings.ACTION_WIRELESS_SETTINGS))
            }
            a == "radio" -> {
                val ok = go(Intent().setComponent(ComponentName("com.android.phone", "com.android.phone.settings.RadioInfo")), quiet = true) ||
                    go(Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.RadioInfo")), quiet = true)
                if (!ok) {
                    toast("Menu non accessible ici : composez *#*#4636#*#* dans le clavier téléphone.")
                    go(Intent(Intent.ACTION_DIAL))
                }
            }
            a == "map" -> select(1)
            a == "watch" -> select(4)
            a == "hunt" -> { select(0); if (!hunting) toggleHunt() }
        }
    }

    private fun go(i: Intent, fallback: Intent? = null, quiet: Boolean = false): Boolean {
        try { startActivity(i); return true } catch (_: Exception) {}
        if (fallback != null) try { startActivity(fallback); return true } catch (_: Exception) {}
        if (!quiet) toast("Réglage non disponible sur ce téléphone")
        return false
    }

    private fun copy(s: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("BS", s))
        if (Build.VERSION.SDK_INT < 33) toast("Copié")
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ================================================================== boucles

    private val anim = object : Runnable {
        override fun run() {
            when (tab) {
                0 -> gauge.tick()
                2 -> sky.tick()
                1 -> spot?.let { s -> if (hasCompass) { arrow.angle = s.bearing - azimuth; arrow.invalidate() } }
            }
            if (hunting) {
                val now = System.currentTimeMillis()
                val p = if (Engine.fresh()) Engine.pct else 0
                val every = if (p == 0) 1500L else (1250L - p * 11L).coerceAtLeast(130L)
                if (now - lastHuntBeep >= every) {
                    lastHuntBeep = now
                    if (p == 0) Beeper.tone(260, 160) else Beeper.hunt(p)
                }
            }
            h.postDelayed(this, 40)
        }
    }

    private val data = object : Runnable {
        override fun run() { refresh(); h.postDelayed(this, 700) }
    }

    private fun refresh() {
        if (pages.isEmpty()) return
        // pastille réseau
        if (Engine.internet) { netChip.text = "● EN LIGNE"; netChip.background = box(C.LIME, 20) }
        else if (Engine.fresh()) { netChip.text = "● SANS INTERNET"; netChip.background = box(C.ORANGE, 20) }
        else { netChip.text = "● HORS RÉSEAU"; netChip.background = box(C.CORAIL, 20) }

        when (tab) {
            0 -> refreshSignal()
            1 -> refreshMap()
            2 -> refreshSky()
            4 -> refreshSurvival()
        }
    }

    private fun refreshSignal() {
        val f = Engine.fresh()
        if (f) {
            gauge.pct = Engine.pct; gauge.big = "${Engine.dbm}"; gauge.unit = "dBm · ${Engine.pct} %"
            gauge.label = Engine.label(Engine.pct)
        } else if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            gauge.pct = 0; gauge.big = "?"; gauge.unit = "autorisation"; gauge.label = "AUTORISER « TÉLÉPHONE »"
        } else {
            gauge.pct = 0; gauge.big = "—"; gauge.unit = "dBm"; gauge.label = "AUCUN SIGNAL"
        }
        genTv.text = if (f) Engine.gen else "—"
        genTv.setTextColor(when (Engine.gen) { "5G", "4G" -> C.LIME; "3G" -> C.JAUNE; else -> C.ORANGE })
        opTv.text = Engine.operator.ifBlank { "—" }
        trTv.text = if (Engine.internet) Engine.transport else "Aucune"
        trTv.setTextColor(if (Engine.internet) C.LIME else C.CORAIL)

        val hist = synchronized(Engine.history) { ArrayList(Engine.history) }
        spark.values = hist; spark.invalidate()
        if (hist.size >= 6 && f) {
            val before = hist.subList(maxOf(0, hist.size - 8), hist.size - 3).average()
            val d = Engine.pct - before
            trendTv.text = when {
                d > 4 -> "▲ Le signal s'améliore — continuez dans cette direction"
                d < -4 -> "▼ Le signal baisse — revenez sur vos pas"
                else -> "■ Signal stable"
            }
            trendTv.setTextColor(when { d > 4 -> C.LIME; d < -4 -> C.CORAIL; else -> C.GREY })
        } else trendTv.text = ""
        bestTv.text = if (Engine.bestSession >= 0) "Meilleur relevé depuis l'ouverture : ${Engine.bestSession} % (${Engine.label(Engine.bestSession).lowercase()})" else ""

        val n = Engine.neighbors
        cellsTv.text = if (n.isEmpty()) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) "Autorisez la localisation pour voir les antennes."
            else "Aucune antenne détaillée par ce téléphone."
        } else {
            val sb = StringBuilder("${n.size} antenne(s) captée(s)\n")
            n.take(5).forEachIndexed { i, (g, d) ->
                sb.append(if (i == 0) "★ " else "• ").append(g).append("  ").append(d).append(" dBm  —  ")
                    .append(Engine.quality(d, g)).append(" %\n")
            }
            sb.toString().trimEnd()
        }
        wifiTv.text = Engine.wifiRssi?.let { "Wi-Fi : $it dBm (${if (it > -60) "fort" else if (it > -72) "correct" else "faible — rapprochez-vous de la box"})" } ?: ""
    }

    private fun refreshMap() {
        map.center = Engine.loc
        val all = Engine.snapshot()
        map.samples = all
        val now = System.currentTimeMillis()
        if (now - spotAt > 4000) { spot = Engine.bestSpot(map.rangeM); spotAt = now }
        map.best = spot
        map.invalidate()
        val s = spot
        arrow.active = s != null
        if (!hasCompass && s != null) { arrow.angle = s.bearing; arrow.invalidate() }
        spotTv.text = when {
            Engine.loc == null -> "En attente de la position GPS…"
            s == null -> "Pas encore de relevé dans ce rayon. Déplacez-vous avec l'appli ouverte (ou la veille active) pour construire la carte."
            s.distM < 30 -> "Vous êtes sur le meilleur point connu (${s.pct} %). Restez ici pour téléphoner ou envoyer vos messages."
            else -> "Meilleur signal connu : ${s.pct} %\nà ${MapView.dist(s.distM)} vers le ${Engine.bearingName(s.bearing)}" +
                (if (hasCompass) "\nSuivez la flèche ↑" else "\n(flèche orientée Nord en haut)")
        }
        mapStat.text = "${all.size} relevés enregistrés" + if (WatchService.running) " · veille active ●" else ""
    }

    private fun refreshSky() {
        val sats = Engine.sats
        sky.sats = sats
        val used = sats.count { it.used }
        skySum.text = if (sats.isEmpty()) "Recherche des satellites… (allez à découvert)" else "${sats.size} satellites visibles · $used utilisés"
        skyList.removeAllViews()
        val groups = sats.groupBy { it.const }.toList().sortedByDescending { it.second.size }
        for ((k, list) in groups) {
            val l = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(4)) }
            l.addView(View(this).apply { background = box(SkyView.constColor(k), 6) }, LinearLayout.LayoutParams(dp(12), dp(12)))
            l.addView(tv(SkyView.constName(k), 14f).apply { setPadding(dp(10), 0, 0, 0) }, lp(0, weight = 1f))
            val avg = list.map { it.cn0 }.average()
            l.addView(tv("${list.size} · ${list.count { it.used }} utilisés · ${avg.toInt()} dB-Hz", 12f, C.GREY))
            skyList.addView(l)
        }
        if (groups.isEmpty()) skyList.addView(tv("—", 13f, C.GREY))
        posTv.text = locText()
    }

    private fun locText(): String {
        val l = Engine.loc ?: return "En attente du GPS… (allez à découvert)"
        val age = (System.currentTimeMillis() - Engine.locAt) / 1000
        return String.format(Locale.US, "%.6f, %.6f", l.latitude, l.longitude) + "\n" +
            dms(l.latitude, "N", "S") + "   " + dms(l.longitude, "E", "O") + "\n" +
            "Précision ±${l.accuracy.toInt()} m" + (if (l.hasAltitude()) " · Altitude ${l.altitude.toInt()} m" else "") +
            " · " + (if (age < 5) "à l'instant" else "il y a ${age} s") + " · " + (l.provider ?: "")
    }

    private fun refreshSurvival() {
        val on = WatchService.running
        watchTv.text = if (on)
            "● Active. L'appli continue de cartographier le signal (même écran éteint) et une ALARME sonnera dès que le réseau ou Internet revient."
        else "Activez la veille pendant une coupure ou un trajet : alarme au retour du réseau + carte du signal enregistrée en arrière-plan."
        watchBtn.text = if (on) "⏹  ARRÊTER LA VEILLE" else "🔔  ACTIVER LA VEILLE"
        watchBtn.background = box(if (on) C.CORAIL else C.LIME, 14)
        watchBtn.setTextColor(if (on) C.TEXT else C.BG)
        survPos.text = locText()
    }

    // ================================================================== boussole

    private val rot = FloatArray(9)
    private val ori = FloatArray(3)
    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return
        SensorManager.getRotationMatrixFromVector(rot, e.values)
        SensorManager.getOrientation(rot, ori)
        val az = ((Math.toDegrees(ori[0].toDouble()) + 360) % 360).toFloat()
        var d = az - azimuth
        if (d > 180) d -= 360f
        if (d < -180) d += 360f
        azimuth = (azimuth + d * 0.25f + 360f) % 360f
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    // ================================================================== autorisations

    private fun askPerms() {
        val need = ArrayList<String>()
        for (p in listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_PHONE_STATE))
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 7)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Engine.restartSensors()
        refresh()
    }
}
