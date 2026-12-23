package com.bsinaly.bsnotes

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** IA en ligne, uniquement avec la clé personnelle de l'utilisateur. */
object Online {
    class Err(m: String) : Exception(m)
    fun kind(k: String) = if (k.isEmpty()) "" else if (k.startsWith("sk-ant-")) "Claude" else "Gemini"
    private var model = "gemini-flash-latest"

    fun ask(key: String, prompt: String, json: Boolean): String = if (kind(key) == "Claude") {
        val r = call("https://api.anthropic.com/v1/messages", mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"),
            JSONObject().put("model", "claude-haiku-5-5").put("max_tokens", 4096).put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt))))
        join(r.getJSONArray("content"))
    } else {
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        if (json) body.put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val h = mapOf("x-goog-api-key" to key); val root = "https://generativelanguage.googleapis.com/v1beta/models"
        val r = try { call("$root/$model:generateContent", h, body) } catch (e: Err) {
            if (e.message != "404") throw e
            val l = call("$root?pageSize=200", h, null).getJSONArray("models")
            model = (0 until l.length()).map { l.getJSONObject(it) }.filter { it.optJSONArray("supportedGenerationMethods")?.toString()?.contains("\"generateContent\"") == true }
                .map { it.getString("name").removePrefix("models/") }.filter { "flash" in it && listOf("image", "tts", "live", "audio").none { x -> x in it } }.maxOrNull() ?: throw Err("Aucun modèle Gemini disponible avec cette clé.")
            call("$root/$model:generateContent", h, body)
        }
        val c = r.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: throw Err("L'IA n'a pas donné de réponse.")
        join(c)
    }
    private fun join(a: JSONArray) = (0 until a.length()).joinToString("") { val o = a.getJSONObject(it); if (o.optBoolean("thought")) "" else o.optString("text") }.trim().ifEmpty { throw Err("L'IA n'a pas donné de réponse.") }

    private fun call(url: String, head: Map<String, String>, body: JSONObject?): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000; c.readTimeout = 60000; head.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) { c.doOutput = true; c.setRequestProperty("content-type", "application/json"); c.outputStream.use { it.write(body.toString().toByteArray()) } }
            val code = c.responseCode
            if (code !in 200..299) throw Err(when (code) { 404 -> "404"; 400, 401, 403 -> "Clé refusée par le service. Vérifiez-la dans Réglages."; 429 -> "Limite d'utilisation de la clé atteinte."; else -> "Service indisponible ($code)." })
            return JSONObject(c.inputStream.bufferedReader().readText())
        } catch (e: java.io.IOException) { throw Err("Pas de connexion Internet.") } finally { c.disconnect() }
    }
}
