package com.bsinaly.bssusoexport

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Task(val q: Questionnaire) {
    var jobId = 0L
    var state = ATTENTE
    var note = ""
    var file = ""
    var size = 0L
    var tries = 0

    companion object {
        const val ATTENTE = "attente"; const val LANCE = "lance"; const val OK = "ok"; const val ECHEC = "echec"
    }
}

/** Un export complet (toutes les feuilles choisies). Gardé sur disque pour reprendre après une coupure. */
class Run(val started: Long, val manual: Boolean, val tasks: List<Task>) {
    var finished = false
    var ended = 0L
    var message = ""

    val done get() = tasks.count { it.state == Task.OK }
    val failed get() = tasks.count { it.state == Task.ECHEC }

    fun toJson(): JSONObject = JSONObject().put("started", started).put("manual", manual).put("finished", finished)
        .put("ended", ended).put("message", message).put("tasks", JSONArray().apply {
            tasks.forEach { t ->
                put(JSONObject().put("identity", t.q.identity).put("id", t.q.id).put("version", t.q.version)
                    .put("title", t.q.title).put("variable", t.q.variable).put("jobId", t.jobId).put("state", t.state)
                    .put("note", t.note).put("file", t.file).put("size", t.size).put("tries", t.tries))
            }
        })

    fun save(ctx: Context) = synchronized(Run) {
        val f = file(ctx); val tmp = File(f.path + ".tmp")
        tmp.writeText(toJson().toString()); tmp.renameTo(f)
    }

    companion object {
        private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, "run.json")

        fun load(ctx: Context): Run? = synchronized(Run) {
            try {
                val f = file(ctx); if (!f.exists()) return null
                val o = JSONObject(f.readText())
                val a = o.getJSONArray("tasks")
                val ts = (0 until a.length()).map { i ->
                    val j = a.getJSONObject(i)
                    Task(Questionnaire(j.getString("identity"), j.optString("id"), j.optLong("version"), j.optString("title"), j.optString("variable"))).apply {
                        jobId = j.optLong("jobId"); state = j.optString("state", Task.ATTENTE); note = j.optString("note")
                        file = j.optString("file"); size = j.optLong("size"); tries = j.optInt("tries")
                    }
                }
                Run(o.getLong("started"), o.optBoolean("manual"), ts).apply {
                    finished = o.optBoolean("finished"); ended = o.optLong("ended"); message = o.optString("message")
                }
            } catch (_: Exception) { null }
        }
    }
}

class Exporter(
    private val ctx: Context,
    private val cfg: Config,
    private val stop: () -> Boolean,
    private val onProgress: (Run) -> Unit = {},
) {
    private val client = SusoClient(cfg.server, cfg.workspace, cfg.login, cfg.password)
    private fun log(m: String) = Journal.add(ctx, m)

    fun run(manual: Boolean): Run {
        val now = System.currentTimeMillis()
        val old = Run.load(ctx)
        val r: Run
        if (old != null && !old.finished && now - old.started < 12 * 3600_000L) {
            r = old
            log("Reprise de l'export commencé le ${hm(old.started)} (${old.done}/${old.tasks.size} déjà enregistrés).")
        } else {
            log("Connexion à ${client.base} …")
            val all = client.questionnaires()
            log("${all.size} questionnaires (toutes versions) trouvés sur le serveur.")
            val sel = cfg.select(all)
            if (sel.isEmpty()) throw SusoError(
                "Aucun questionnaire ne correspond au choix (${Forms.code(cfg.from)} à ${Forms.code(cfg.to)}, ${cfg.versionsLabel()}). " +
                    "Ouvrez l'onglet Questionnaires pour vérifier.")
            r = Run(now, manual, sel.map { Task(it) })
            r.save(ctx)
            log("Export de ${sel.size} fichiers ${cfg.format} (statut Tous) : " + sel.joinToString(", ") { "${it.label} v${it.version}" })
        }
        loop(r)
        return r
    }

    private fun loop(r: Run) {
        val deadline = System.currentTimeMillis() + 4 * 3600_000L
        var netFails = 0
        while (true) {
            if (stop()) { r.save(ctx); log("Export interrompu : il reprendra au prochain lancement."); return }
            var netOk = true
            fun guard(t: Task, what: String, f: () -> Unit) {
                try { f() } catch (e: SusoError) {
                    if (e.fatal) { r.save(ctx); throw e }
                    if (e.retry) { netOk = false; t.note = e.message ?: ""; return }
                    t.tries++
                    if (t.tries >= 3) { t.state = Task.ECHEC; t.note = e.message ?: "Erreur"; log("${t.q.label} v${t.q.version} : échec ($what). ${e.message}") }
                    else { t.state = Task.ATTENTE; t.jobId = 0; log("${t.q.label} v${t.q.version} : ${e.message} → nouvel essai.") }
                }
            }
            val running = r.tasks.count { it.state == Task.LANCE }
            r.tasks.filter { it.state == Task.ATTENTE }.take((MAX_ACTIVE - running).coerceAtLeast(0)).forEach { t ->
                guard(t, "lancement") {
                    t.jobId = client.startExport(t.q.identity, cfg.format)
                    t.state = Task.LANCE; t.note = "Export lancé"
                    log("${t.q.label} v${t.q.version} : export lancé (n° ${t.jobId}).")
                }
            }
            r.tasks.filter { it.state == Task.LANCE }.forEach { t ->
                if (stop()) return@forEach
                guard(t, "suivi") {
                    val s = try { client.status(t.jobId) } catch (e: SusoError) {
                        if (e.code == 404) throw SusoError("l'export n° ${t.jobId} n'existe plus sur le serveur") else throw e
                    }
                    when (s.status.lowercase()) {
                        "completed" -> fetch(t)
                        "fail", "failed", "canceled", "cancelled" -> throw SusoError("le serveur a arrêté l'export (${s.status}${if (s.error.isNotBlank()) " : " + s.error else ""})")
                        else -> t.note = "${statusFr(s.status)} ${s.progress} %"
                    }
                }
            }
            netFails = if (netOk) 0 else netFails + 1
            r.save(ctx); onProgress(r)
            if (netFails >= 12) throw SusoError("Connexion perdue avec le serveur. L'export reprendra tout seul dès que le réseau revient.", retry = true)
            if (r.tasks.none { it.state == Task.ATTENTE || it.state == Task.LANCE }) break
            if (System.currentTimeMillis() > deadline) {
                r.tasks.filter { it.state == Task.ATTENTE || it.state == Task.LANCE }.forEach { it.state = Task.ECHEC; it.note = "Trop long : le serveur n'a pas fini à temps" }
                break
            }
            repeat(8) { if (!stop()) Thread.sleep(500) }
        }
        r.finished = true; r.ended = System.currentTimeMillis()
        r.message = if (r.failed == 0) "${r.done} fichiers enregistrés dans ${Store.place(cfg.folder)}."
        else "${r.done} fichiers enregistrés, ${r.failed} en échec (voir le journal)."
        r.save(ctx); onProgress(r)
        log("Terminé : ${r.message}")
    }

    private fun fetch(t: Task) {
        val stamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())
        val name = "${safe(t.q.label)}_${t.q.version}_${fmtLabel(cfg.format)}_All_$stamp.zip"
        t.note = "Téléchargement…"
        var size = 0L
        client.download(t.jobId) { input -> size = Store.save(ctx, cfg.folder, name, input) }
        if (size <= 0) throw SusoError("fichier vide reçu")
        t.state = Task.OK; t.file = name; t.size = size; t.note = "Enregistré"
        log("${t.q.label} v${t.q.version} : $name enregistré (${kb(size)}).")
    }

    companion object {
        const val MAX_ACTIVE = 5
        fun safe(s: String) = s.trim().replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(60).ifBlank { "questionnaire" }
        fun fmtLabel(f: String) = when (f.uppercase()) { "STATA" -> "STATA"; "TABULAR" -> "Tabular"; else -> "SPSS" }
        fun statusFr(s: String) = when (s.lowercase()) { "created", "queued" -> "En file d'attente"; "running" -> "Préparation"; else -> s }
        fun kb(n: Long) = if (n >= 1_048_576) String.format(Locale.FRANCE, "%.1f Mo", n / 1_048_576.0) else "${(n + 1023) / 1024} Ko"
        fun hm(t: Long): String = SimpleDateFormat("dd/MM à HH:mm", Locale.FRANCE).format(Date(t))
    }
}
