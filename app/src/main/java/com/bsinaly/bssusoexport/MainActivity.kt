package com.bsinaly.bssusoexport

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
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
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val ink = Color.parseColor("#17301A")
    private val soft = Color.parseColor("#5B6B5D")
    private val green = Color.parseColor("#1B5E20")
    private val green2 = Color.parseColor("#2E7D32")
    private val gold = Color.parseColor("#D4AF37")
    private val line = Color.parseColor("#DCE3D8")
    private val red = Color.parseColor("#B3261E")
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var page: LinearLayout
    private lateinit var tabs: LinearLayout
    private var tab = 0
    private var liveBox: LinearLayout? = null
    private var liveSig = ""
    private var qList: List<Questionnaire> = emptyList()
    private var qMsg = ""
    private var loading = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun box(fill: Int, r: Int = 14, stroke: Int = 0) = GradientDrawable().apply { setColor(fill); cornerRadius = dp(r).toFloat(); if (stroke != 0) setStroke(dp(1), stroke) }
    private fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun lp(w: Int = MATCH_PARENT, h: Int = WRAP_CONTENT, weight: Float = 0f, top: Int = 0, left: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = dp(top); leftMargin = dp(left) }
    private fun tv(t: CharSequence, sp: Float, c: Int = ink, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = sp; setTextColor(c); if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private fun btn(t: String, primary: Boolean, f: () -> Unit) = tv(t, 15f, if (primary) Color.WHITE else green, true).apply {
        gravity = Gravity.CENTER; minHeight = dp(48); setPadding(dp(14), dp(8), dp(14), dp(8))
        background = RippleDrawable(ColorStateList.valueOf(0x33000000), if (primary) box(green) else box(Color.WHITE, 14, green2), null)
        setOnClickListener { f() }
    }
    private fun card() = col().apply { background = box(Color.WHITE, 16, line); setPadding(dp(16), dp(14), dp(16), dp(14)) }
    private fun section(t: String) = tv(t, 13f, green2, true).apply { setPadding(0, dp(18), 0, dp(6)); letterSpacing = 0.04f }
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Notes.channels(this)
        val root = col()
        root.addView(col().apply {
            setBackgroundColor(green); setPadding(dp(20), dp(16), dp(20), dp(14))
            addView(tv("BS SUSO EXPORT", 21f, Color.WHITE, true))
            addView(tv("Export automatique Survey Solutions · BSINALY", 13f, Color.parseColor("#E8F0E4")))
        })
        tabs = row().apply { setBackgroundColor(Color.WHITE); setPadding(dp(6), 0, dp(6), 0) }
        root.addView(tabs, lp())
        root.addView(View(this).apply { setBackgroundColor(line) }, lp(h = dp(1)))
        page = col().apply { setPadding(dp(18), dp(8), dp(18), dp(28)) }
        root.addView(ScrollView(this).apply { addView(page); isFillViewport = true }, lp(h = 0, weight = 1f))
        setContentView(root)
        loadCache()
        tab = intent?.getIntExtra("tab", 0) ?: 0
        if (!Config.load(this).ready && b == null && intent?.hasExtra("tab") != true) tab = 2
        show(tab)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 5)
        if (Build.VERSION.SDK_INT <= 28 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 6)
        thread { Scheduler.arm(applicationContext) }
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (i.hasExtra("tab")) show(i.getIntExtra("tab", 0)) }
    override fun onResume() { super.onResume(); liveSig = ""; tick.run() }
    override fun onPause() { super.onPause(); ui.removeCallbacks(tick) }

    private val tick = object : Runnable {
        override fun run() {
            ui.removeCallbacks(this)
            if (tab == 0 || tab == 3) refreshLive()
            ui.postDelayed(this, 1500)
        }
    }

    private fun show(t: Int) {
        tab = t; liveBox = null; liveSig = ""
        tabs.removeAllViews()
        listOf("Accueil", "Questionnaires", "Réglages", "Journal").forEachIndexed { i, name ->
            tabs.addView(col().apply {
                addView(tv(name, 14f, if (i == t) green else soft, i == t).apply { gravity = Gravity.CENTER; setPadding(dp(2), dp(14), dp(2), dp(10)) }, lp())
                addView(View(this@MainActivity).apply { setBackgroundColor(if (i == t) gold else Color.TRANSPARENT) }, lp(h = dp(3)).apply { leftMargin = dp(12); rightMargin = dp(12) })
                setOnClickListener { show(i) }
            }, lp(w = 0, weight = 1f))
        }
        page.removeAllViews()
        when (t) { 0 -> home(); 1 -> forms(); 2 -> settings(); else -> journal() }
        refreshLive()
    }

    // ---------------- Accueil ----------------
    private fun home() {
        val cfg = Config.load(this)
        val p = Config.plain(this)
        page.addView(section("PROCHAIN EXPORT"))
        page.addView(card().apply {
            val next = p.getLong("next", 0)
            val txt = when {
                !cfg.ready -> "Renseignez d'abord le compte API user dans Réglages."
                !cfg.auto -> "Export automatique désactivé."
                next > 0 -> "Automatique : " + SimpleDateFormat("EEEE d MMMM 'à' HH:mm", Locale.FRANCE).format(Date(next))
                else -> "Automatique chaque jour à ${ExportWorker.hhmm(cfg.hour, cfg.minute)}"
            }
            addView(tv(txt, 16f, ink, true))
            addView(tv("Formulaires ${Forms.code(cfg.from)} à ${Forms.code(cfg.to)}, ${cfg.versionsLabel()}, ${cfg.format}, statut Tous.\nDossier : ${Store.place(cfg.folder)}", 13.5f, soft).apply { setPadding(0, dp(6), 0, 0) })
            if (cfg.auto && cfg.ready && !Scheduler.exactAllowed(this@MainActivity)) {
                addView(tv("Android peut décaler l'heure de quelques minutes. Pour une heure précise :", 13f, soft).apply { setPadding(0, dp(10), 0, dp(6)) })
                addView(btn("Autoriser l'heure précise", false) {
                    try { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))) } catch (_: Exception) {}
                }, lp())
            }
            val pm = getSystemService(PowerManager::class.java)
            if (cfg.auto && cfg.ready && !pm.isIgnoringBatteryOptimizations(packageName)) {
                addView(tv("Pour que l'export tourne même écran éteint, autorisez l'appli à fonctionner en arrière-plan.", 13f, soft).apply { setPadding(0, dp(10), 0, dp(6)) })
                addView(btn("Laisser tourner en arrière-plan", false) {
                    try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
                    catch (_: Exception) { try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) {} }
                }, lp())
            }
        }, lp())
        page.addView(section("EXPORT"))
        liveBox = col()
        page.addView(liveBox, lp())
    }

    private fun refreshLive() {
        if (tab == 3) { journalLive(); return }
        val boxV = liveBox ?: return
        val r = Run.load(this)
        val active = ExportWorker.active(this)
        val p = Config.plain(this)
        val sig = "$active|${r?.toJson()}|${p.getString("lastMsg", "")}"
        if (sig == liveSig) return
        liveSig = sig
        boxV.removeAllViews()
        if (active) boxV.addView(btn("Arrêter l'export", false) { ExportWorker.cancel(this); toast("Export arrêté. Il reprendra là où il s'est arrêté au prochain lancement."); liveSig = "" }.apply { minHeight = dp(54) }, lp())
        else boxV.addView(btn("Exporter maintenant", true) { exportNow() }.apply { minHeight = dp(56); textSize = 17f }, lp())
        val last = p.getString("lastMsg", "") ?: ""
        if (!active && last.isNotBlank()) {
            val ok = p.getBoolean("lastOk", true)
            boxV.addView(tv((if (ok) "✓ " else "⚠ ") + "Dernier export (" + Exporter.hm(p.getLong("lastEnd", 0)) + ") : " + last, 14f, if (ok) green else red).apply { setPadding(0, dp(12), 0, 0) })
        }
        if (r == null || r.tasks.isEmpty()) {
            if (!active) boxV.addView(tv("Aucun export pour le moment.", 14f, soft).apply { setPadding(0, dp(12), 0, 0) })
            else boxV.addView(tv("Connexion au serveur…", 14f, soft).apply { setPadding(0, dp(12), 0, 0) })
            return
        }
        val head = when {
            active && !r.finished -> "En cours : ${r.done}/${r.tasks.size} fichiers enregistrés"
            r.finished -> "Export du ${Exporter.hm(r.started)} : ${r.done}/${r.tasks.size} enregistrés" + if (r.failed > 0) ", ${r.failed} en échec" else ""
            else -> "Export du ${Exporter.hm(r.started)} interrompu : ${r.done}/${r.tasks.size} enregistrés (reprendra au prochain lancement)"
        }
        boxV.addView(tv(head, 15f, ink, true).apply { setPadding(0, dp(16), 0, dp(8)) })
        val c = card().apply { setPadding(dp(14), dp(6), dp(14), dp(6)) }
        r.tasks.forEachIndexed { i, t ->
            if (i > 0) c.addView(View(this).apply { setBackgroundColor(line) }, lp(h = dp(1)))
            val (sym, color) = when (t.state) {
                Task.OK -> "✓" to green
                Task.ECHEC -> "✗" to red
                Task.LANCE -> "⏳" to gold
                else -> "•" to soft
            }
            c.addView(row().apply {
                setPadding(0, dp(8), 0, dp(8))
                addView(tv(sym, 16f, color, true).apply { gravity = Gravity.CENTER }, lp(w = dp(28)))
                addView(col().apply {
                    addView(tv("${t.q.label}  ·  version ${t.q.version}", 14.5f, ink, true))
                    val sub = when (t.state) { Task.OK -> "${t.file} (${Exporter.kb(t.size)})"; Task.ATTENTE -> t.note.ifBlank { "En attente" }; else -> t.note }
                    if (sub.isNotBlank()) addView(tv(sub, 12.5f, if (t.state == Task.ECHEC) red else soft))
                }, lp(w = 0, weight = 1f, left = 6))
            })
        }
        boxV.addView(c, lp())
    }

    private fun exportNow() {
        val cfg = Config.load(this)
        if (!cfg.ready) { toast("Renseignez d'abord le serveur et le compte API user."); show(2); return }
        // Un export terminé est recommencé à neuf ; un export interrompu reprend.
        Run.load(this)?.let { if (it.finished) File(filesDir, "run.json").delete() }
        ExportWorker.enqueue(this, true)
        toast("Export lancé. Vous pouvez quitter l'appli : une notification dira quand c'est fini.")
        liveSig = ""; ui.postDelayed({ refreshLive() }, 600)
    }

    // ---------------- Questionnaires ----------------
    private fun cacheFile() = File(filesDir, "questionnaires.json")

    private fun loadCache() {
        try {
            val o = JSONObject(cacheFile().readText())
            val a = o.getJSONArray("list")
            qList = (0 until a.length()).map { i -> a.getJSONObject(i).let { Questionnaire(it.getString("identity"), it.getString("id"), it.getLong("version"), it.getString("title"), it.getString("variable")) } }
            qMsg = "Liste du " + Exporter.hm(o.getLong("at"))
        } catch (_: Exception) {}
    }

    private fun saveCache(l: List<Questionnaire>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("identity", it.identity).put("id", it.id).put("version", it.version).put("title", it.title).put("variable", it.variable)) }
        cacheFile().writeText(JSONObject().put("at", System.currentTimeMillis()).put("list", a).toString())
    }

    private fun fetchList() {
        val cfg = Config.load(this)
        if (!cfg.ready) { toast("Renseignez d'abord le serveur et le compte API user."); show(2); return }
        loading = true; show(1)
        thread {
            val res = try { Result.success(SusoClient(cfg.server, cfg.workspace, cfg.login, cfg.password).questionnaires()) } catch (e: Exception) { Result.failure<List<Questionnaire>>(e) }
            ui.post {
                loading = false
                res.onSuccess { qList = it; saveCache(it); qMsg = "Liste du " + Exporter.hm(System.currentTimeMillis()); Journal.add(this, "${it.size} questionnaires listés.") }
                res.onFailure { qMsg = "⚠ " + (it.message ?: it.javaClass.simpleName); Journal.add(this, "Liste des questionnaires : ${it.message}") }
                if (tab == 1) show(1)
            }
        }
    }

    private fun forms() {
        val cfg = Config.load(this)
        page.addView(btn(if (loading) "Lecture du serveur…" else "Lister les questionnaires", true) { if (!loading) fetchList() }.apply { minHeight = dp(54) }, lp(top = 12))
        if (qMsg.isNotBlank()) page.addView(tv(qMsg, 13.5f, if (qMsg.startsWith("⚠")) red else soft).apply { setPadding(0, dp(10), 0, 0) })
        if (qList.isEmpty()) {
            page.addView(tv("Touchez « Lister les questionnaires » pour voir les formulaires du serveur. " +
                "Par défaut, tout ce qui commence par ${Forms.code(cfg.from)} à ${Forms.code(cfg.to)} est coché.", 14f, soft).apply { setPadding(0, dp(14), 0, 0) })
            return
        }
                val groups = qList.groupBy { it.id }.values.sortedWith(compareBy<List<Questionnaire>>({ it.first().number ?: 999 }, { it.first().label.lowercase() }))
        val header = tv("", 15f, ink, true).apply { setPadding(0, dp(16), 0, dp(4)) }
        fun count() {
            val k = Config.load(this)
            header.text = "${groups.count { k.checked(it.first()) }} formulaires cochés sur ${groups.size} · ${k.select(qList).size} fichiers à chaque export (${k.versionsLabel()})"
        }
        count()
        page.addView(header)
        if (cfg.overrides.isNotEmpty()) page.addView(btn("Revenir au choix automatique ${Forms.code(cfg.from)}–${Forms.code(cfg.to)}", false) { Config.clearOverrides(this); show(1) }, lp(top = 6))
        val c = card().apply { setPadding(dp(10), dp(4), dp(10), dp(4)) }
        groups.forEachIndexed { i, g ->
            val q = g.first()
            if (i > 0) c.addView(View(this).apply { setBackgroundColor(line) }, lp(h = dp(1)))
            val vers = g.map { it.version }.sorted()
            c.addView(row().apply {
                setPadding(0, dp(6), 0, dp(6))
                val cb = CheckBox(this@MainActivity).apply { isChecked = cfg.checked(q); buttonTintList = ColorStateList.valueOf(green2) }
                addView(cb)
                addView(col().apply {
                    addView(tv(q.title.ifBlank { q.variable }, 14.5f, ink, true))
                    val base = "${q.variable} · versions ${vers.joinToString(", ")}"
                    val sub = tv(base + if (cfg.overrides.containsKey(q.id)) " · choix manuel" else "", 12.5f, soft)
                    addView(sub)
                    cb.setOnCheckedChangeListener { _, v ->
                        val manual = v != cfg.autoChecked(q)
                        Config.setOverride(this@MainActivity, q.id, if (manual) v else null)
                        sub.text = base + if (manual) " · choix manuel" else ""
                        count()
                    }
                }, lp(w = 0, weight = 1f, left = 4))
                setOnClickListener { cb.toggle() }
            })
        }
        page.addView(c, lp(top = 10))
    }

    // ---------------- Réglages ----------------
    private fun field(label: String, value: String, type: Int = InputType.TYPE_CLASS_TEXT, hint: String = ""): EditText {
        page.addView(tv(label, 13.5f, soft).apply { setPadding(0, dp(12), 0, dp(4)) })
        val e = EditText(this).apply {
            setSingleLine(true); setText(value); inputType = type; this.hint = hint; textSize = 16f; setTextColor(ink)
            if ((type and InputType.TYPE_MASK_VARIATION) == InputType.TYPE_TEXT_VARIATION_PASSWORD) transformationMethod = android.text.method.PasswordTransformationMethod.getInstance()
            background = box(Color.WHITE, 12, line); setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        page.addView(e, lp())
        return e
    }

    private fun settings() {
        val c = Config.load(this)
        page.addView(section("SERVEUR SURVEY SOLUTIONS"))
        val server = field("Adresse du serveur", c.server, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, Config.DEFAULT_SERVER)
        val ws = field("Espace de travail", c.workspace, hint = "2026")
        val login = field("Login du compte API user", c.login, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val pass = field("Mot de passe", c.password, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val showPass = CheckBox(this).apply { text = "Afficher le mot de passe"; setTextColor(soft); buttonTintList = ColorStateList.valueOf(green2)
            setOnCheckedChangeListener { _, v ->
                pass.transformationMethod = if (v) null else android.text.method.PasswordTransformationMethod.getInstance()
                pass.setSelection(pass.text.length) } }
        page.addView(showPass)
        page.addView(tv("Le login et le mot de passe restent chiffrés sur ce téléphone. Le compte doit avoir le rôle « API user » : un administrateur du serveur le crée dans HQ (Équipes et rôles → API users).", 12.5f, soft).apply { setPadding(0, dp(4), 0, 0) })

        page.addView(section("FORMULAIRES À EXPORTER"))
        val rowF = row()
        val from = EditText(this).apply { setText(c.from.toString().padStart(2, '0')); inputType = InputType.TYPE_CLASS_NUMBER; textSize = 16f; gravity = Gravity.CENTER; background = box(Color.WHITE, 12, line); setPadding(dp(8), dp(10), dp(8), dp(10)) }
        val to = EditText(this).apply { setText(c.to.toString().padStart(2, '0')); inputType = InputType.TYPE_CLASS_NUMBER; textSize = 16f; gravity = Gravity.CENTER; background = box(Color.WHITE, 12, line); setPadding(dp(8), dp(10), dp(8), dp(10)) }
        rowF.addView(tv("De  F", 16f, ink, true)); rowF.addView(from, lp(w = dp(64), left = 4))
        rowF.addView(tv("à  F", 16f, ink, true).apply { setPadding(dp(16), 0, 0, 0) }); rowF.addView(to, lp(w = dp(64), left = 4))
        page.addView(rowF, lp(top = 4))
        page.addView(tv("Vous pouvez aussi cocher ou décocher chaque formulaire dans l'onglet Questionnaires.", 12.5f, soft).apply { setPadding(0, dp(6), 0, 0) })

        page.addView(tv("Versions", 13.5f, soft).apply { setPadding(0, dp(14), 0, 0) })
        val vg = RadioGroup(this)
        val vAll = RadioButton(this).apply { text = "Toutes les versions"; id = View.generateViewId() }
        val vLast = RadioButton(this).apply { text = "Dernière version seulement"; id = View.generateViewId() }
        val vList = RadioButton(this).apply { text = "Versions précises"; id = View.generateViewId() }
        listOf(vAll, vLast, vList).forEach { it.buttonTintList = ColorStateList.valueOf(green2); it.setTextColor(ink); vg.addView(it) }
        page.addView(vg)
        when (c.versions) { "derniere" -> vLast.isChecked = true; "liste" -> vList.isChecked = true; else -> vAll.isChecked = true }
        val vNums = field("Numéros de versions (si « Versions précises »)", c.versionList, hint = "ex. 3, 5")

        page.addView(tv("Format", 13.5f, soft).apply { setPadding(0, dp(14), 0, 0) })
        val fg = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val fmts = listOf("SPSS" to "SPSS", "STATA" to "Stata", "Tabular" to "Tabulé")
        val fBtns = fmts.map { (k, l) -> RadioButton(this).apply { text = l; tag = k; id = View.generateViewId(); buttonTintList = ColorStateList.valueOf(green2); setTextColor(ink); isChecked = c.format == k } }
        fBtns.forEach { fg.addView(it) }
        page.addView(fg)
        val folder = field("Dossier dans Téléchargements", c.folder)

        page.addView(section("EXPORT AUTOMATIQUE"))
        val auto = Switch(this).apply { text = "Exporter tout seul chaque jour"; isChecked = c.auto; textSize = 15f; setTextColor(ink) }
        page.addView(auto, lp(top = 4))
        var hour = c.hour; var minute = c.minute
        val timeBtn = btn("Heure : ${ExportWorker.hhmm(hour, minute)}", false) {}
        timeBtn.setOnClickListener {
            TimePickerDialog(this, { _, h, m -> hour = h; minute = m; timeBtn.text = "Heure : ${ExportWorker.hhmm(h, m)}" }, hour, minute, true).show()
        }
        page.addView(timeBtn, lp(top = 8))

        fun collect(): Config {
            val f = from.text.toString().toIntOrNull()?.coerceIn(0, 999) ?: 1
            val t = to.text.toString().toIntOrNull()?.coerceIn(0, 999) ?: 38
            return Config(server.text.toString().trim().ifBlank { Config.DEFAULT_SERVER }, ws.text.toString().trim(), login.text.toString().trim(), pass.text.toString(),
                minOf(f, t), maxOf(f, t),
                when { vLast.isChecked -> "derniere"; vList.isChecked -> "liste"; else -> "toutes" }, vNums.text.toString(),
                fBtns.firstOrNull { it.isChecked }?.tag as? String ?: "SPSS", folder.text.toString().trim().ifBlank { "ANACARDE DEC" },
                auto.isChecked, hour, minute, Config.load(this).overrides)
        }

        page.addView(btn("Enregistrer", true) {
            val n = collect()
            if (n.server.startsWith("http").not()) { toast("L'adresse du serveur doit commencer par http:// ou https://"); return@btn }
            Config.save(this, n)
            thread { Scheduler.arm(applicationContext) }
            Journal.add(this, "Réglages enregistrés (${Forms.code(n.from)}–${Forms.code(n.to)}, ${n.versionsLabel()}, ${n.format}, " + (if (n.auto) "auto à ${ExportWorker.hhmm(n.hour, n.minute)}" else "auto désactivé") + ").")
            toast("Réglages enregistrés.")
            show(0)
        }.apply { minHeight = dp(54) }, lp(top = 22))
        val testOut = tv("", 13.5f, soft).apply { setPadding(0, dp(10), 0, 0) }
        page.addView(btn("Tester la connexion", false) {
            val n = collect()
            if (!n.ready) { testOut.setTextColor(red); testOut.text = "Remplissez le serveur, l'espace, le login et le mot de passe."; return@btn }
            testOut.setTextColor(soft); testOut.text = "Connexion en cours…"
            thread {
                val msg = try {
                    val l = SusoClient(n.server, n.workspace, n.login, n.password).questionnaires()
                    val s = n.select(l)
                    "✓ Connexion réussie : ${l.size} questionnaires (toutes versions), ${s.size} fichiers à exporter avec le choix actuel."
                } catch (e: Exception) { "⚠ " + (e.message ?: e.javaClass.simpleName) }
                ui.post { testOut.setTextColor(if (msg.startsWith("✓")) green else red); testOut.text = msg }
            }
        }, lp(top = 10))
        page.addView(testOut)
        page.addView(tv("BS SUSO EXPORT 1.0 · BSINALY · 0779687995", 12f, soft).apply { gravity = Gravity.CENTER; setPadding(0, dp(24), 0, 0) }, lp())
    }

    // ---------------- Journal ----------------
    private var journalText: TextView? = null
    private fun journal() {
        page.addView(row().apply {
            addView(tv("Les événements les plus récents en haut.", 13.5f, soft), lp(w = 0, weight = 1f))
            addView(btn("Effacer", false) { Journal.clear(this@MainActivity); liveSig = ""; journalLive() }.apply { minHeight = dp(40) })
        }, lp(top = 12))
        journalText = tv("", 12.5f, ink).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); setPadding(0, dp(12), 0, 0) }
        page.addView(card().apply { addView(journalText) }, lp(top = 10))
    }

    private fun journalLive() {
        val t = journalText ?: return
        val l = Journal.read(this)
        val sig = "${l.size}|${l.lastOrNull()}"
        if (sig == liveSig) return
        liveSig = sig
        t.text = if (l.isEmpty()) "Rien pour le moment." else l.asReversed().take(400).joinToString("\n")
    }
}
