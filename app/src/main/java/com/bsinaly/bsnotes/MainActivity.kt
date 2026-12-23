package com.bsinaly.bsnotes

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.provider.Settings
import android.speech.*
import android.speech.tts.*
import android.util.AtomicFile
import android.view.WindowManager
import android.webkit.*
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.lang.ref.WeakReference
import java.util.Locale

@Suppress("DEPRECATION")
class MainActivity : Activity() {
    companion object {
        const val DICTATE = "com.bsinaly.bsnotes.DICTER"; private const val HOST = "bsnotes.local"
        private var live: WeakReference<MainActivity>? = null
        val current get() = live?.get()
        fun tell(ev: String, x: Any?) { live?.get()?.js(ev, x) }
        fun recognize(c: Context, u: Uri, cb: (String?) -> Unit) = try {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromFilePath(c, u))
                .addOnSuccessListener { t -> cb(t.textBlocks.joinToString("\n") { it.text }) }.addOnFailureListener { cb(null) }
            Unit
        } catch (e: Exception) { cb(null) }
    }
    lateinit var web: WebView
    private val h = Handler(Looper.getMainLooper()); private var ready = false; private val queue = ArrayList<String>()
    private var out = ""; private var photo: File? = null

    /* ---------- page ---------- */
    fun js(ev: String, x: Any?) = h.post { val s = "bs(${JSONObject.quote(ev)},${when (x) { null -> "null"; is String -> JSONObject.quote(x); else -> x.toString() }.replace("\u2028", " ").replace("\u2029", " ")})"; if (ready) web.evaluateJavascript(s, null) else queue.add(s) }.let { }

    @SuppressLint("SetJavaScriptEnabled") override fun onCreate(b: Bundle?) {
        super.onCreate(b); live = WeakReference(this)
        web = WebView(this); setContentView(web); web.setBackgroundColor(0xFF2334C4.toInt())
        web.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; textZoom = (resources.configuration.fontScale * 100).toInt().coerceIn(85, 130) }
        // Version d'essai seulement : le téléphone simulé de GitHub plante avec l'affichage accéléré des pages web.
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) web.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
        web.overScrollMode = android.view.View.OVER_SCROLL_NEVER; web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.host != HOST
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse {
                val p = r.url.path?.trimStart('/').orEmpty().ifEmpty { "index.html" }
                val m = when (p.substringAfterLast('.')) { "html" -> "text/html"; "js" -> "text/javascript"; "woff2" -> "font/woff2"; else -> "text/plain" }
                return try { if (r.url.host != HOST) throw java.io.IOException(); WebResourceResponse(m, if (m.startsWith("text")) "utf-8" else null, assets.open(p)) } catch (e: java.io.IOException) { WebResourceResponse("text/plain", "utf-8", 404, "Absent", emptyMap(), "".byteInputStream()) }
            }
            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { recreate(); return true }
        }
        web.addJavascriptInterface(Bridge(), "BS"); web.loadUrl("https://$HOST/index.html")
        if (b == null) take(intent)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); take(i) }
    private fun take(i: Intent) {
        when (i.action) {
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { js("share", it) }
            DICTATE -> js("dictate", null)
            "ouvrir" -> i.getStringExtra("ouvrir")?.let { Alarms.act(applicationContext, Alarms.STOP, it); js("open", it.removePrefix("z:").substringBefore("|")) }
        }
    }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); web.evaluateJavascript("theme()", null) }
    override fun onResume() { super.onResume(); web.onResume(); js("perms", null) }
    override fun onPause() { stopVoice(""); super.onPause() }
    override fun onDestroy() { sr?.destroy(); tts?.shutdown(); if (live?.get() === this) live = null; web.destroy(); super.onDestroy() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { web.evaluateJavascript("bsBack()") { if (it != "true") moveTaskToBack(true) } }

    /* ---------- dictée continue ---------- */
    private var sr: SpeechRecognizer? = null; private var on = false; private var empty = 0
    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    fun startVoice() {
        if (!has(Manifest.permission.RECORD_AUDIO)) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1); return }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { js("stop", "La reconnaissance vocale manque sur ce téléphone. Installez « Services vocaux Google » ou utilisez le micro du clavier."); return }
        on = true; empty = 0; window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); js("listen", null); next()
    }
    private fun next() {
        if (!on) return
        drop(sr); sr = SpeechRecognizer.createSpeechRecognizer(this).apply { setRecognitionListener(ear)
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName).putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)) }
    }
    /** Libère le micro hors du rappel en cours ; certains téléphones plantent sinon. */
    private fun drop(s: SpeechRecognizer?) { if (s != null) h.post { try { s.cancel() } catch (e: Exception) { }; try { s.destroy() } catch (e: Exception) { } } }
    private var tail = ""
    fun stopVoice(msg: String) {
        if (!on) return
        on = false; window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val s = sr; sr = null; if (tail.isNotBlank()) js("final", tail); tail = ""; js("stop", msg); drop(s)
    }
    private val ear = object : RecognitionListener {
        fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() { empty = 0 }
        override fun onRmsChanged(v: Float) { js("level", (v.coerceIn(0f, 10f) * 1.8f).toInt()) }
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onPartialResults(b: Bundle?) { val s = first(b); if (s.isNotBlank()) { tail = s; js("partial", s) } }
        override fun onResults(b: Bundle?) { val s = first(b).ifBlank { tail }; tail = ""; if (!on) return; if (s.isNotBlank()) { empty = 0; js("final", s) }; h.postDelayed({ next() }, 60) }
        override fun onError(e: Int) {
            if (!on) return
            if (tail.isNotBlank()) { js("final", tail); tail = "" }
            when (e) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> if (++empty >= 4) stopVoice("Micro arrêté : je n'entends plus rien.") else h.postDelayed({ next() }, 150)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT, 11 -> if (++empty >= 4) stopVoice("Le micro est occupé. Réessayez.") else h.postDelayed({ next() }, 600)
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> stopVoice("La dictée a besoin d'Internet, ou du français hors connexion à télécharger dans les réglages vocaux Google.")
                12, 13 -> stopVoice("Le français n'est pas installé pour la dictée. Ajoutez-le dans les réglages vocaux Google.")
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> stopVoice("Autorisez le micro pour l'application Google.")
                else -> stopVoice("Le micro n'a pas pu s'ouvrir. Réessayez.")
            }
        }
    }

    /* ---------- lecture à voix haute ---------- */
    private var tts: TextToSpeech? = null
    private fun say(t: String) {
        val go = { val e = tts!!; if (e.setLanguage(Locale.FRANCE) < 0) js("toast", "Installez la voix française dans les réglages de synthèse vocale.")
            else { js("talk", true); val parts = t.chunked(TextToSpeech.getMaxSpeechInputLength() - 100); parts.forEachIndexed { i, p -> e.speak(p, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, if (i == parts.size - 1) "fin" else "p$i") } } }
        if (tts != null) { go(); return }
        tts = TextToSpeech(this) { ok -> if (ok != TextToSpeech.SUCCESS) { tts = null; js("toast", "Aucune voix disponible sur ce téléphone.") } else { tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(u: String?) {}
            override fun onDone(u: String?) { if (u == "fin") js("talk", false) }
            @Deprecated("Deprecated in Java") override fun onError(u: String?) { js("talk", false) }
        }); go() } }
    }

    /* ---------- fichiers, photo, autorisations ---------- */
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(c, p, r); val ok = r.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (c == 1) { if (ok) startVoice() else { js("stop", "Sans l'autorisation du micro, la dictée ne peut pas fonctionner."); if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) appSettings() } }
        js("perms", null)
    }
    private fun appSettings() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    private fun open(i: Intent, code: Int = 0): Boolean = try { if (code == 0) startActivity(i) else startActivityForResult(i, code); true } catch (e: Exception) { js("toast", "Action impossible sur ce téléphone."); false }
    override fun onActivityResult(c: Int, r: Int, d: Intent?) {
        super.onActivityResult(c, r, d); if (r != RESULT_OK) return
        when (c) {
            10 -> d?.data?.let { u -> Thread { try { contentResolver.openOutputStream(u, "wt")!!.use { it.write(out.toByteArray()) }; js("toast", "Fichier enregistré.") } catch (e: Exception) { js("toast", "Le fichier n'a pas pu être enregistré.") } }.start() }
            11 -> d?.data?.let { u -> Thread { try { js("import", contentResolver.openInputStream(u)!!.use { it.readBytes() }.decodeToString()) } catch (e: Exception) { js("toast", "Le fichier n'a pas pu être lu.") } }.start() }
            12 -> { val u = d?.data ?: photo?.takeIf { it.length() > 0 }?.let { Uri.fromFile(it) } ?: return; js("wait", null)
                recognize(this, u) { t -> if (t == null) js("toast", "Cette image n'a pas pu être lue."); js("ocr", t); photo?.delete() } }
        }
    }

    inner class Bridge {
        private val file = AtomicFile(File(filesDir, "notes.json")); private val set = getSharedPreferences("reglages", MODE_PRIVATE); private val sec = getSharedPreferences("secret", MODE_PRIVATE)
        private fun ui(f: () -> Unit) { h.post(f) }
        @JavascriptInterface fun ready() = ui { ready = true; queue.forEach { web.evaluateJavascript(it, null) }; queue.clear() }
        @JavascriptInterface fun load(): String = try { file.readFully().decodeToString() } catch (e: Exception) { "{}" }
        @JavascriptInterface fun save(s: String): Boolean = synchronized(file) { var o: java.io.FileOutputStream? = null; try { o = file.startWrite(); o.write(s.toByteArray()); file.finishWrite(o)
            val ids = HashSet<String>(); val n = JSONObject(s).getJSONArray("n"); for (i in 0 until n.length()) { val x = n.getJSONObject(i); if (x.optLong("x") == 0L) { val k = x.getJSONArray("k"); for (j in 0 until k.length()) if (!k.getJSONObject(j).optBoolean("o")) ids.add(x.getString("id") + "|" + k.getJSONObject(j).getString("i")) } }
            Alarms.prune(applicationContext, ids); true } catch (e: Exception) { o?.let { file.failWrite(it) }; false } }
        @JavascriptInterface fun dark() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        @JavascriptInterface fun schedule(s: String) = Alarms.schedule(applicationContext, s)
        @JavascriptInterface fun takeDone() = Alarms.takeDone(applicationContext)
        @JavascriptInterface fun testAlarm() = Alarms.test(applicationContext)
        @JavascriptInterface fun widget(s: String) { Alarms.prefs(applicationContext).edit().putString("widget", s).apply(); NoteWidget.refresh(applicationContext) }
        @JavascriptInterface fun listen() = ui { startVoice() }
        @JavascriptInterface fun stopListen() = ui { stopVoice("") }
        @JavascriptInterface fun speak(s: String) = ui { say(s) }
        @JavascriptInterface fun hush() = ui { tts?.stop(); js("talk", false) }
        @JavascriptInterface fun copy(s: String) = ui { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("note", s)) }
        @JavascriptInterface fun share(s: String) = ui { open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), "Partager la note")) }
        @JavascriptInterface fun getSet(): String = set.getString("s", "{}")!!
        @JavascriptInterface fun setSet(s: String) { set.edit().putString("s", s).apply() }
        @JavascriptInterface fun keyKind() = Online.kind(sec.getString("k", "")!!)
        @JavascriptInterface fun setKey(k: String) { sec.edit().putString("k", k).apply() }
        @JavascriptInterface fun ask(id: Int, p: String, json: Boolean) { val k = sec.getString("k", "")!!; Thread { val r = JSONObject().put("id", id)
            try { r.put("ok", true).put("text", Online.ask(k, p, json)) } catch (e: Exception) { r.put("ok", false).put("text", (e as? Online.Err)?.message ?: "L'IA n'a pas répondu.") }; js("ai", r) }.start() }
        @JavascriptInterface fun exportFile(name: String, s: String) = ui { out = s; open(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, name), 10) }
        @JavascriptInterface fun importFile() = ui { open(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 11) }
        @JavascriptInterface fun pick() = ui { val f = File(cacheDir, "photo.jpg").also { it.delete(); photo = it }
            val cam = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, FileProvider.getUriForFile(this@MainActivity, "com.bsinaly.bsnotes.fichiers", f)).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            cam.clipData = ClipData.newRawUri("", cam.getParcelableExtra(MediaStore.EXTRA_OUTPUT))
            open(Intent.createChooser(Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), "Photo à lire").putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(cam)), 12) }
        @JavascriptInterface fun perms(): String { val nm = getSystemService(NotificationManager::class.java)
            return JSONObject().put("notif", nm.areNotificationsEnabled()).put("exact", Alarms.canExact(applicationContext)).put("full", Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()).put("bat", getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)).toString() }
        @JavascriptInterface fun needNotif() = ui { if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2) }
        @SuppressLint("BatteryLife", "InlinedApi") @JavascriptInterface fun fix(p: String) = ui { val u = Uri.parse("package:$packageName"); when (p) {
            "exact" -> open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, u)); "full" -> open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, u)); "bat" -> open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, u))
            else -> open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }; Unit }
    }
}
