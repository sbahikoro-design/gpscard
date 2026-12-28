package com.bsinaly.bssusoexport

import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Base64

/** Erreur à montrer telle quelle. retry = la panne peut passer (réseau), fatal = inutile d'insister (identifiants). */
class SusoError(msg: String, val retry: Boolean = false, val fatal: Boolean = false, val code: Int = 0) : Exception(msg)

data class Questionnaire(val identity: String, val id: String, val version: Long, val title: String, val variable: String) {
    val number: Int? get() = Forms.number(title) ?: Forms.number(variable)
    val label: String get() = (variable.ifBlank { title }).trim()
}

class ExportState(val status: String, val progress: Int, val hasFile: Boolean, val error: String)

object Forms {
    private val re = Regex("^\\s*F\\s*[-_.]?\\s*0*(\\d{1,3})(?!\\d)", RegexOption.IGNORE_CASE)
    fun number(s: String): Int? = re.find(s)?.groupValues?.get(1)?.toIntOrNull()
    fun code(n: Int) = "F" + n.toString().padStart(2, '0')
}

/** Client de l'API REST officielle de Survey Solutions (compte « API user », authentification Basic). */
class SusoClient(server: String, workspace: String, login: String, password: String) {
    val base = server.trim().trimEnd('/') + "/" + workspace.trim().trim('/')
    private val auth = "Basic " + Base64.getEncoder().encodeToString("$login:$password".toByteArray(Charsets.UTF_8))

    private fun open(url: String, method: String = "GET", body: String? = null, withAuth: Boolean = true, json: Boolean = true): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 25_000
        c.readTimeout = 180_000
        c.instanceFollowRedirects = false
        c.requestMethod = method
        c.setRequestProperty("User-Agent", "BS-SUSO-EXPORT/1.0")
        if (json) c.setRequestProperty("Accept", "application/json")
        if (withAuth) c.setRequestProperty("Authorization", auth)
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        return c
    }

    private fun <T> net(what: String, f: () -> T): T = try {
        f()
    } catch (e: SusoError) {
        throw e
    } catch (e: SocketTimeoutException) {
        throw SusoError("Le serveur ne répond pas ($what). Vérifiez la connexion du téléphone et l'adresse du serveur.", retry = true)
    } catch (e: IOException) {
        val m = e.message ?: ""
        if (m.contains("authentication challenge", true)) throw SusoError(msg401, fatal = true, code = 401)
        throw SusoError("Serveur injoignable ($what). Vérifiez la connexion Internet du téléphone et l'adresse du serveur. Détail : ${e.javaClass.simpleName} $m".trim(), retry = true)
    }

    private val msg401 = "Identifiants refusés (401) : vérifiez le login et le mot de passe du compte API user."

    private fun check(c: HttpURLConnection, what: String): Int {
        val code = c.responseCode
        if (code in 200..399) return code
        val txt = try { c.errorStream?.bufferedReader()?.use { it.readText() } } catch (_: Exception) { null }
            ?.replace(Regex("\\s+"), " ")?.take(250) ?: ""
        throw when (code) {
            401 -> SusoError(msg401, fatal = true, code = 401)
            403 -> SusoError("Accès refusé (403) : le compte n'a pas le rôle « API user » ou n'a pas accès à cet espace de travail.", fatal = true, code = 403)
            404 -> SusoError("Introuvable (404) pendant : $what. Vérifiez l'adresse du serveur et l'espace de travail.", code = 404)
            in 500..599 -> SusoError("Le serveur a renvoyé une erreur ($code) pendant : $what. $txt".trim(), retry = true, code = code)
            else -> SusoError("Erreur $code pendant : $what. $txt".trim(), code = code)
        }
    }

    private fun readJson(c: HttpURLConnection) = JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })

    private fun getJson(path: String, what: String): JSONObject = net(what) {
        val c = open(base + path)
        try { check(c, what); readJson(c) } finally { c.disconnect() }
    }

    /** Tous les questionnaires de l'espace, page par page (40 par page). */
    fun questionnaires(): List<Questionnaire> {
        val out = mutableListOf<Questionnaire>()
        var page = 1
        while (page <= 250) {
            val o = getJson("/api/v1/questionnaires?limit=40&offset=$page", "liste des questionnaires")
            val arr = o.optJSONArray("Questionnaires") ?: break
            for (i in 0 until arr.length()) {
                val q = arr.getJSONObject(i)
                val id = q.optString("QuestionnaireId")
                val v = q.optLong("Version")
                val ident = q.optString("QuestionnaireIdentity").ifBlank { id.replace("-", "") + "$" + v }
                out += Questionnaire(ident, id.ifBlank { ident.substringBefore('$') }, v, q.optString("Title"), q.optString("Variable"))
            }
            val total = o.optInt("TotalCount", -1)
            if (arr.length() == 0 || arr.length() < 40 || (total >= 0 && out.size >= total)) break
            page++
        }
        return out.distinctBy { it.identity }
    }

    fun startExport(identity: String, format: String): Long = net("lancement de l'export") {
        val body = JSONObject()
            .put("ExportType", format)
            .put("QuestionnaireId", identity)
            .put("InterviewStatus", "All")
            .put("IncludeMeta", true)
            .toString()
        val c = open("$base/api/v2/export", "POST", body)
        try {
            check(c, "lancement de l'export")
            val o = readJson(c)
            val id = o.optLong("JobId", 0)
            if (id <= 0) throw SusoError("Le serveur n'a pas donné de numéro d'export.")
            id
        } finally { c.disconnect() }
    }

    fun status(jobId: Long): ExportState {
        val o = getJson("/api/v2/export/$jobId", "suivi de l'export")
        val err = o.optJSONObject("Error")?.let { it.optString("Message").ifBlank { it.optString("Type") } } ?: ""
        return ExportState(o.optString("ExportStatus"), o.optInt("Progress", 0), o.optBoolean("HasExportFile", false), err)
    }

    /** Télécharge le fichier. Une redirection (302) est suivie SANS les identifiants. */
    fun download(jobId: Long, sink: (InputStream) -> Unit): Unit = net("téléchargement") {
        var url = "$base/api/v2/export/$jobId/file"
        var withAuth = true
        for (hop in 0..5) {
            val c = open(url, withAuth = withAuth, json = false)
            try {
                val code = check(c, "téléchargement du fichier")
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: throw SusoError("Redirection sans adresse pendant le téléchargement.")
                    url = URL(URL(url), loc).toString()
                    withAuth = false
                    continue
                }
                c.inputStream.use(sink)
                return@net
            } finally { c.disconnect() }
        }
        throw SusoError("Trop de redirections pendant le téléchargement.")
    }
}
