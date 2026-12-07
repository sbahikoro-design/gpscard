package com.bsinaly.bscompress

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val ink = Color.parseColor("#2A1520")
    private val soft = Color.parseColor("#6E5A62")
    private val berry = Color.parseColor("#A3124A")
    private val line = Color.parseColor("#E3D8C8")
    private val green = Color.parseColor("#1D6B4F")
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var body: LinearLayout
    private lateinit var go: TextView
    private val prefs by lazy { getSharedPreferences("bs", MODE_PRIVATE) }
    private val canHevc by lazy { Engine.hasHevc() }
    private var lastSig = ""

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun box(fill: Int, r: Int = 14, stroke: Int = 0) = GradientDrawable().apply { setColor(fill); cornerRadius = dp(r).toFloat(); if (stroke != 0) setStroke(dp(1), stroke) }
    private fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun lp(w: Int = MATCH_PARENT, h: Int = WRAP_CONTENT, weight: Float = 0f, top: Int = 0, left: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = dp(top); leftMargin = dp(left) }
    private fun tv(t: String, sp: Float, c: Int = ink, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = sp; setTextColor(c); if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private fun btn(t: String, primary: Boolean, f: () -> Unit) = tv(t, 15f, if (primary) Color.WHITE else berry, true).apply {
        gravity = Gravity.CENTER; minHeight = dp(48); setPadding(dp(14), dp(8), dp(14), dp(8))
        background = RippleDrawable(ColorStateList.valueOf(0x33000000), if (primary) box(berry) else box(Color.WHITE, 14, berry), null)
        setOnClickListener { f() }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (!Jobs.running) Jobs.settings = Settings(prefs.getInt("mode", Engine.QUALITE), prefs.getInt("limit", 390), prefs.getBoolean("hevc", canHevc) && canHevc)
        val root = col()
        body = col().apply { setPadding(dp(20), dp(20), dp(20), dp(24)) }
        root.addView(ScrollView(this).apply { addView(body) }, lp(h = 0, weight = 1f))
        go = btn("", true) { toggle() }.apply { textSize = 17f; minHeight = dp(56) }
        root.addView(col().apply { setPadding(dp(20), dp(8), dp(20), dp(16)); addView(go, lp()) })
        setContentView(root)
        val ask = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33) ask += Manifest.permission.POST_NOTIFICATIONS
        if (Build.VERSION.SDK_INT <= 28) ask += Manifest.permission.WRITE_EXTERNAL_STORAGE
        ask.removeAll { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        if (ask.isNotEmpty()) requestPermissions(ask.toTypedArray(), 5)
        if (b == null) shared(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); shared(i) }
    override fun onResume() { super.onResume(); lastSig = ""; tick.run() }
    override fun onPause() { super.onPause(); ui.removeCallbacks(tick) }

    private val tick = object : Runnable {
        override fun run() { ui.removeCallbacks(this); render(); ui.postDelayed(this, 600) }
    }

    @Suppress("DEPRECATION")
    private fun shared(i: Intent?) {
        when (i?.action) {
            Intent.ACTION_SEND -> (i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { add(listOf(it)) }
            Intent.ACTION_SEND_MULTIPLE -> i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { add(it) }
        }
    }

    private fun pick() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        try { startActivityForResult(i, 7) } catch (_: Exception) { Toast.makeText(this, "Aucun gestionnaire de fichiers trouvé", Toast.LENGTH_LONG).show() }
    }

    override fun onActivityResult(q: Int, r: Int, d: Intent?) {
        super.onActivityResult(q, r, d)
        if (q != 7 || r != RESULT_OK || d == null) return
        val u = mutableListOf<Uri>()
        d.clipData?.let { c -> for (k in 0 until c.itemCount) u += c.getItemAt(k).uri } ?: d.data?.let { u += it }
        u.forEach { try { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {} }
        add(u)
    }

    private fun add(uris: List<Uri>) = uris.forEach { u ->
        // Par sécurité, une autre appli ne peut faire traiter que de vrais contenus partagés
        if (u.scheme != "content") return@forEach
        val j = Job(u); Jobs.list += j
        thread {
            val inf = try { Engine.probe(applicationContext, u) } catch (_: Exception) { null }
            ui.post { if (inf == null && j.state == State.ATTENTE) { j.state = State.ERREUR; j.note = "Fichier inaccessible" } else if (inf != null) j.info = inf }
        }
    }

    private fun toggle() {
        if (Jobs.running) { WorkService.stop(this); return }
        val w = Jobs.list.filter { it.state == State.ATTENTE }
        if (w.isEmpty()) pick() else WorkService.start(this, w.map { it.uri })
        lastSig = ""
    }

    private fun set(s: Settings) {
        if (Jobs.running) { Toast.makeText(this, "Réglages verrouillés pendant la compression", Toast.LENGTH_SHORT).show(); return }
        Jobs.settings = s
        prefs.edit().putInt("mode", s.mode).putInt("limit", s.limitMo).putBoolean("hevc", s.hevc).apply()
        render()
    }

    private fun <T> chips(opts: List<Pair<String, T>>, sel: T, f: (T) -> Unit) = row().apply {
        opts.forEachIndexed { k, (t, v) ->
            val on = v == sel
            addView(tv(t, 13f, if (on) Color.WHITE else ink, on).apply {
                gravity = Gravity.CENTER; minHeight = dp(46); setPadding(dp(2), dp(4), dp(2), dp(4))
                background = if (on) box(ink, 10) else box(Color.WHITE, 10, line)
                setOnClickListener { f(v) }
            }, lp(0, WRAP_CONTENT, 1f, left = if (k > 0) 6 else 0))
        }
    }

    private fun render() {
        val s = Jobs.settings
        val sig = "$s${Jobs.running}" + Jobs.list.joinToString { "${it.state}${it.progress}${it.note}${it.info != null}${if (it.state == State.ENCOURS) System.currentTimeMillis() / 5000 else 0}" }
        if (sig == lastSig) return
        lastSig = sig
        body.removeAllViews()
        body.addView(tv("BS COMPRESS", 27f, berry, true))
        body.addView(tv("Vos vidéos en plus léger, sans perte visible.", 15f, soft))

        body.addView(tv("Qualité", 14f, ink, true), lp(top = 20))
        body.addView(chips(listOf("Maximale" to 0, "Équilibrée" to 1, "Très léger" to 2), s.mode) { set(s.copy(mode = it)) }, lp(top = 6))
        body.addView(tv(when (s.mode) { 0 -> "Garde la netteté jusqu'à 1080p (Full HD)."; 1 -> "720p : très net sur téléphone, bien plus petit."; else -> "480p : pour connexion lente." }, 13f, soft), lp(top = 4))

        body.addView(tv("Taille à ne jamais dépasser", 14f, ink, true), lp(top = 16))
        body.addView(chips(listOf("390 Mo" to 390, "200 Mo" to 200, "100 Mo" to 100, "25 Mo" to 25, "Libre" to 0), s.limitMo) { set(s.copy(limitMo = it)) }, lp(top = 6))

        if (canHevc) {
            body.addView(tv("Format", 14f, ink, true), lp(top = 16))
            body.addView(chips(listOf("HEVC (plus petit)" to true, "H.264 (lu partout)" to false), s.hevc) { set(s.copy(hevc = it)) }, lp(top = 6))
        }

        val head = row()
        head.addView(tv(if (Jobs.list.isEmpty()) "Aucun fichier choisi" else "Fichiers (${Jobs.list.size})", 16f, ink, true), lp(0, WRAP_CONTENT, 1f))
        if (Jobs.list.isNotEmpty()) head.addView(tv("Ajouter", 15f, berry, true).apply { setPadding(dp(12), dp(12), 0, dp(12)); setOnClickListener { pick() } })
        if (Jobs.list.isNotEmpty() && !Jobs.running) head.addView(tv("Vider", 15f, soft, true).apply { setPadding(dp(16), dp(12), 0, dp(12)); setOnClickListener { Jobs.list.clear(); render() } })
        body.addView(head, lp(top = 20))
        if (Jobs.list.isEmpty()) body.addView(tv("Choisissez une vidéo ci-dessous, ou depuis la Galerie : Partager, puis BS COMPRESS. L'original n'est jamais modifié.", 14f, soft), lp(top = 6))
        Jobs.list.forEach { body.addView(card(it), lp(top = 10)) }

        go.text = if (Jobs.running) "Arrêter" else if (Jobs.list.any { it.state == State.ATTENTE }) "Réduire maintenant" else "Choisir des fichiers"
        body.addView(tv("BSINALY  ·  0779687995", 12f, soft).apply { gravity = Gravity.CENTER }, lp(top = 28))
    }

    private fun bar(label: String, size: Long, max: Long, c: Int) = col().apply {
        val t = row()
        t.addView(tv(label, 13f, soft), lp(0, WRAP_CONTENT, 1f)); t.addView(tv(Fmt.size(size), 14f, c, true))
        addView(t)
        val f = (size.toFloat() / max).coerceIn(0.02f, 1f)
        val b = row()
        b.addView(View(this@MainActivity).apply { background = box(c, 4) }, LinearLayout.LayoutParams(0, dp(8), f))
        b.addView(View(this@MainActivity), LinearLayout.LayoutParams(0, dp(8), 1f - f))
        addView(b, lp(top = 3))
    }

    private fun card(j: Job): View = col().apply {
        background = box(Color.WHITE, 14, line); setPadding(dp(14), dp(12), dp(14), dp(14))
        val i = j.info
        addView(tv(i?.name ?: "Analyse…", 15f, ink, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE })
        if (i == null) { if (j.note.isNotEmpty()) addView(tv(j.note, 14f, berry)); return@apply }
        val p = if (i.video) Engine.plan(i, Jobs.settings) else null
        addView(tv(if (p != null) "${i.w} × ${i.h}, ${Fmt.time(i.durationMs)}" else "Fichier (ZIP, découpé si besoin)", 13f, soft))
        addView(bar("Original", i.size, i.size.coerceAtLeast(1), ink), lp(top = 8))
        when (j.state) {
            State.ATTENTE -> if (p != null) addView(bar("Estimation (${p.w} × ${p.h})", p.estimate, i.size.coerceAtLeast(1), berry), lp(top = 8))
            State.ENCOURS -> {
                val el = System.currentTimeMillis() - j.startedAt
                val eta = if (j.progress in 2..99 && j.note.isEmpty()) "  reste environ " + Fmt.time(el * (100 - j.progress) / j.progress) else ""
                addView(tv("${j.progress} %$eta", 15f, berry, true), lp(top = 8))
                if (j.note.isNotEmpty()) addView(tv(j.note, 13f, soft))
                val f = (j.progress / 100f).coerceIn(0.01f, 1f)
                val b = row().apply { background = box(line, 4) }
                b.addView(View(this@MainActivity).apply { background = box(berry, 4) }, LinearLayout.LayoutParams(0, dp(8), f))
                b.addView(View(this@MainActivity), LinearLayout.LayoutParams(0, dp(8), 1f - f))
                addView(b, lp(top = 4))
            }
            State.FINI -> {
                addView(bar("Allégé", j.outSize, i.size.coerceAtLeast(1), green), lp(top = 8))
                val gain = if (i.size > 0) 100 - j.outSize * 100 / i.size else 0
                addView(tv((if (gain > 0) "Réduit de $gain %. " else "") + j.note, 14f, green, true), lp(top = 6))
                addView(tv(if (i.video) "Enregistré dans Films / BS COMPRESS" else "Enregistré dans Téléchargements / BS COMPRESS", 13f, soft))
                val r = row()
                if (i.video) r.addView(btn("Voir", false) { view(j) }, lp(0, WRAP_CONTENT, 1f))
                r.addView(btn("Partager", true) { share(j) }, lp(0, WRAP_CONTENT, 1f, left = if (i.video) 8 else 0))
                if (j.results.isNotEmpty()) addView(r, lp(top = 10))
            }
            State.ERREUR -> {
                addView(tv(j.note, 14f, berry, true), lp(top = 8))
                if (!Jobs.running) addView(btn("Réessayer", false) { j.state = State.ATTENTE; j.note = ""; render() }, lp(top = 8))
            }
        }
    }

    private fun view(j: Job) = try {
        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(j.results[0], "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (_: Exception) { Toast.makeText(this, "Aucun lecteur vidéo trouvé", Toast.LENGTH_LONG).show() }

    private fun share(j: Job) {
        val mime = if (j.info?.video == true) "video/mp4" else "*/*"
        val i = if (j.results.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, j.results[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(j.results))
        i.type = mime
        i.clipData = ClipData.newRawUri("", j.results[0]).apply { j.results.drop(1).forEach { addItem(ClipData.Item(it)) } }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(i, "Partager"))
    }
}
