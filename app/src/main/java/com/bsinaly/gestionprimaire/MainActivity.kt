package com.bsinaly.gestionprimaire

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Gestion de classe (https://gestionprimaire.web.app/).
 * Vue web plein écran avec : saisie vocale (reconnaissance d'Android), caméra pour le scan,
 * impression / PDF des bulletins, fichiers enregistrés dans « Téléchargements », fenêtres
 * secondaires, cache hors connexion et page « Réessayer ».
 */
class MainActivity : Activity() {

    companion object {
        const val ADRESSE = "https://gestionprimaire.web.app/"
        private const val FOND = "#0A0F16"
        private const val DEMANDE_STOCKAGE = 41
        private const val DEMANDE_FICHIER = 42
        private const val DEMANDE_MICRO = 43
        private const val DEMANDE_PAGE = 44
        private const val DEMANDE_CAMERA_FICHIER = 45
    }

    private lateinit var racine: FrameLayout
    private lateinit var web: WebView
    private lateinit var barre: ProgressBar
    private var popup: WebView? = null
    private var cadrePopup: View? = null
    private val scriptPont: String by lazy { assets.open("pont.js").bufferedReader().use { it.readText() } }

    // fichiers
    private var enAttente: Triple<String, String, String>? = null
    private var rappelFichier: ValueCallback<Array<Uri>>? = null
    private var paramsFichier: WebChromeClient.FileChooserParams? = null
    private var photoUri: Uri? = null
    private var photoFichier: File? = null

    // autorisations demandées par la page (caméra / micro du scan)
    private var demandePage: PermissionRequest? = null

    // reconnaissance vocale
    private var reco: SpeechRecognizer? = null
    private var vueVocal: WebView? = null
    private var vocalLangue = "fr-FR"
    private var vocalInterim = false
    private var vocalContinu = false
    private var vocalMax = 1
    private var vocalVoulu = false
    private var vocalSession = false
    private var vocalDebut = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor(FOND)
        window.navigationBarColor = Color.parseColor(FOND)

        racine = FrameLayout(this).apply { setBackgroundColor(Color.parseColor(FOND)) }
        web = WebView(this)
        barre = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#3DDC84"))
        }
        racine.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        racine.addView(barre, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 8, Gravity.TOP))
        setContentView(racine)

        CookieManager.getInstance().setAcceptCookie(true)
        configurer(web, principale = true)

        if (savedInstanceState != null) web.restoreState(savedInstanceState) else charger()
    }

    /* ------------------------------------------------------------------ vue web */

    private fun configurer(vue: WebView, principale: Boolean) {
        vue.setBackgroundColor(Color.parseColor(FOND))
        vue.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = "$userAgentString GestionClasseApp/1.0"
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(vue, true)
        vue.addJavascriptInterface(Pont(vue), "AndroidApp")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try { WebViewCompat.addDocumentStartJavaScript(vue, scriptPont, setOf("*")) } catch (e: Exception) { }
        }

        vue.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                return when (url.scheme ?: "") {
                    "blob", "data" -> { telechargerDepuisPage(view, url.toString(), ""); true }
                    "tel", "mailto", "sms", "intent", "whatsapp", "geo" -> { ouvrirExterne(url); true }
                    "https" -> if (interne(url)) false else { ouvrirExterne(url); true }
                    "about", "javascript" -> false
                    else -> { ouvrirExterne(url); true }
                }
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                injecter(view)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                injecter(view)
                CookieManager.getInstance().flush()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (principale && view === web && request.isForMainFrame) afficherErreur(error.description?.toString() ?: "")
            }
        }

        vue.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                if (view !== web) return
                barre.progress = p
                barre.visibility = if (p >= 100) View.GONE else View.VISIBLE
            }

            // Caméra / micro demandés par la page (scan des notes)
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread { traiterDemandePage(request) }
            }

            override fun onPermissionRequestCanceled(request: PermissionRequest) {
                if (demandePage === request) demandePage = null
            }

            // Champs « choisir un fichier » (scan par photo, import)
            override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                rappelFichier?.onReceiveValue(null)
                rappelFichier = cb
                paramsFichier = params
                if (accepteImage(params) && !autorise(Manifest.permission.CAMERA)) {
                    requestPermissions(arrayOf(Manifest.permission.CAMERA), DEMANDE_CAMERA_FICHIER)
                } else ouvrirChoixFichier()
                return true
            }

            // window.open : fenêtre secondaire (aperçus, bulletins à imprimer)
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                val nouvelle = ouvrirPopup()
                val transport = resultMsg.obj as WebView.WebViewTransport
                transport.webView = nouvelle
                resultMsg.sendToTarget()
                return true
            }

            override fun onCloseWindow(window: WebView) {
                if (window === popup) fermerPopup()
            }
        }

        vue.setDownloadListener { url, ua, cd, mime, _ ->
            when {
                url.startsWith("blob:") || url.startsWith("data:") ->
                    telechargerDepuisPage(vue, url, URLUtil.guessFileName(url, cd, mime))
                url.startsWith("http") -> telechargerHttp(url, ua, cd, mime)
            }
            if (vue === popup && (vue.url == null || vue.url == "about:blank" || vue.url!!.startsWith("blob:"))) fermerPopup()
        }
    }

    private fun injecter(vue: WebView) {
        vue.evaluateJavascript(scriptPont, null)
    }

    private fun interne(u: Uri): Boolean {
        val h = (u.host ?: "").lowercase()
        return h == "gestionprimaire.web.app" || h == "gestionprimaire.firebaseapp.com" ||
            h.endsWith(".web.app") || h.endsWith(".firebaseapp.com") ||
            h == "google.com" || h.endsWith(".google.com") || h.endsWith(".googleapis.com") ||
            h.endsWith(".gstatic.com") || h.endsWith(".googleusercontent.com")
    }

    private fun charger() {
        // Hors connexion : on laisse le cache du site servir la page (fonctionnement hors ligne)
        web.settings.cacheMode = if (enLigne()) WebSettings.LOAD_DEFAULT else WebSettings.LOAD_CACHE_ELSE_NETWORK
        web.loadUrl(ADRESSE)
    }

    @Suppress("DEPRECATION")
    private fun enLigne(): Boolean = try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.activeNetworkInfo?.isConnected == true
    } catch (e: Exception) { true }

    private fun ouvrirExterne(uri: Uri) {
        try {
            val i = if (uri.scheme == "intent") Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
            else Intent(if (uri.scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_VIEW, uri)
            startActivity(i)
        } catch (e: Exception) {
            Toast.makeText(this, "Aucune application pour ouvrir ce lien.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun afficherErreur(detail: String) {
        val esc = { s: String -> s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;") }
        val html = """
            <!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>body{margin:0;font-family:sans-serif;background:#0A0F16;color:#e8eef5;display:flex;min-height:100vh;align-items:center;justify-content:center;padding:16px;box-sizing:border-box}
            .b{background:#121a25;border-top:6px solid #3DDC84;border-radius:12px;padding:26px 20px;max-width:420px;width:100%}h1{font-size:1.3rem;margin:0 0 10px}
            p{color:#9fb0c3;line-height:1.5}button{background:#3DDC84;color:#0A0F16;border:0;border-radius:8px;padding:13px;width:100%;font-weight:bold;font-size:1rem;margin-top:10px}</style></head>
            <body><div class="b"><h1>Gestion de classe</h1><p>Le site n'a pas pu être chargé. Vérifie la connexion internet puis réessaie.<br><small>${esc(detail)}</small></p>
            <button onclick="AndroidApp.recharger()">Réessayer</button></div></body></html>
        """.trimIndent()
        web.loadDataWithBaseURL("https://appassets.local/", html, "text/html", "utf-8", null)
    }

    /* ------------------------------------------------------------------ fenêtre secondaire */

    private fun ouvrirPopup(): WebView {
        fermerPopup()
        val vue = WebView(this)
        configurer(vue, principale = false)

        val cadre = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(FOND))
        }
        val bandeau = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#121A25"))
            gravity = Gravity.CENTER_VERTICAL
        }
        fun bouton(texte: String, action: () -> Unit) = TextView(this).apply {
            text = texte
            setTextColor(Color.parseColor("#E8EEF5"))
            typeface = Typeface.DEFAULT_BOLD
            textSize = 15f
            setPadding(36, 30, 36, 30)
            setOnClickListener { action() }
        }
        bandeau.addView(bouton("✕  Fermer") { fermerPopup() })
        bandeau.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        bandeau.addView(bouton("🖨  Imprimer / PDF") { imprimer(vue, vue.title ?: "") })
        cadre.addView(bandeau, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        cadre.addView(vue, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        racine.addView(cadre, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        popup = vue
        cadrePopup = cadre
        return vue
    }

    private fun fermerPopup() {
        val vue = popup ?: return
        popup = null
        cadrePopup?.let { racine.removeView(it) }
        cadrePopup = null
        try { vue.stopLoading(); vue.destroy() } catch (e: Exception) { }
    }

    /* ------------------------------------------------------------------ impression */

    private fun imprimer(vue: WebView, titre: String) {
        val nom = titre.ifBlank { "Gestion de classe" }.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        // petit délai : laisse la page finir sa mise en page (document.write puis print())
        vue.postDelayed({
            try {
                val pm = getSystemService(Context.PRINT_SERVICE) as PrintManager
                val attrs = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()
                pm.print(nom, vue.createPrintDocumentAdapter(nom), attrs)
            } catch (e: Exception) {
                Toast.makeText(this, "Impression impossible : ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, 450)
    }

    /* ------------------------------------------------------------------ téléchargements */

    private fun telechargerDepuisPage(vue: WebView, url: String, nom: String) {
        val cible = if (vue === popup) web else vue
        cible.evaluateJavascript(
            "window.__gpTelecharger && window.__gpTelecharger(${JSONObject.quote(url)}, ${JSONObject.quote(nom)});", null
        )
    }

    private fun telechargerHttp(url: String, ua: String, cd: String?, mime: String?) {
        try {
            val nom = URLUtil.guessFileName(url, cd, mime)
            val req = DownloadManager.Request(Uri.parse(url))
                .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url) ?: "")
                .addRequestHeader("User-Agent", ua)
                .setTitle(nom)
                .setMimeType(mime)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, nom)
            (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            Toast.makeText(this, "Téléchargement en cours : $nom", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Téléchargement impossible : ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    @Suppress("DEPRECATION")
    private fun ecrire(octets: ByteArray, nom: String, mime: String): Uri? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val valeurs = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, nom)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, valeurs)
                ?: throw IllegalStateException("dossier Téléchargements inaccessible")
            contentResolver.openOutputStream(uri)?.use { it.write(octets) }
            valeurs.clear(); valeurs.put(MediaStore.Downloads.IS_PENDING, 0)
            contentResolver.update(uri, valeurs, null, null)
            return uri
        }
        val dossier = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
        var f = File(dossier, nom)
        var n = 1
        while (f.exists()) { f = File(dossier, nom.substringBeforeLast('.') + " ($n)" + (if (nom.contains('.')) "." + nom.substringAfterLast('.') else "")); n++ }
        FileOutputStream(f).use { it.write(octets) }
        (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager)
            .addCompletedDownload(f.name, f.name, true, mime, f.absolutePath, f.length(), true)
        return null
    }

    private fun enregistrerFichier(base64: String, nomBrut: String, mime: String): Boolean {
        val nom = nomBrut.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "fichier" }
        return try {
            val octets = Base64.decode(base64, Base64.DEFAULT)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !autorise(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                enAttente = Triple(base64, nom, mime)
                runOnUiThread { requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), DEMANDE_STOCKAGE) }
                return true
            }
            val uri = ecrire(octets, nom, mime)
            runOnUiThread {
                Toast.makeText(this, "Enregistré dans Téléchargements : $nom", Toast.LENGTH_LONG).show()
                val ouvrable = mime == "application/pdf" || mime.startsWith("image/") ||
                    mime.contains("spreadsheet") || mime.contains("wordprocessing") || mime == "application/vnd.ms-excel"
                if (uri != null && ouvrable) try {
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } catch (e: Exception) { /* le fichier reste dans Téléchargements */ }
            }
            true
        } catch (e: Exception) {
            runOnUiThread { Toast.makeText(this, "Enregistrement impossible : ${e.message}", Toast.LENGTH_LONG).show() }
            false
        }
    }

    /* ------------------------------------------------------------------ fichiers / caméra */

    private fun autorise(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun accepteImage(params: WebChromeClient.FileChooserParams): Boolean {
        val types = params.acceptTypes.flatMap { it.split(",") }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        return types.isEmpty() || types.any { it.startsWith("image") || it == "*/*" || it == ".jpg" || it == ".jpeg" || it == ".png" }
    }

    private fun intentPhoto(): Intent? = try {
        val dossier = File(cacheDir, "photos").apply { mkdirs() }
        val f = File(dossier, "scan_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(this, "$packageName.fichiers", f)
        photoFichier = f
        photoUri = uri
        Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            .putExtra(MediaStore.EXTRA_OUTPUT, uri)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (e: Exception) { null }

    private fun ouvrirChoixFichier() {
        val params = paramsFichier ?: return
        photoUri = null; photoFichier = null
        val camera = if (accepteImage(params) && autorise(Manifest.permission.CAMERA)) intentPhoto() else null
        val intent = if (params.isCaptureEnabled && camera != null) camera else {
            val base = try { params.createIntent() } catch (e: Exception) {
                Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            }
            if (params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) base.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            Intent.createChooser(base, "Choisir une photo ou un fichier").apply {
                if (camera != null) putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(camera))
            }
        }
        try {
            startActivityForResult(intent, DEMANDE_FICHIER)
        } catch (e: ActivityNotFoundException) {
            rappelFichier?.onReceiveValue(null); rappelFichier = null
            Toast.makeText(this, "Aucune application pour choisir un fichier.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun traiterDemandePage(request: PermissionRequest) {
        val besoins = mutableListOf<String>()
        request.resources.forEach {
            if (it == PermissionRequest.RESOURCE_VIDEO_CAPTURE) besoins += Manifest.permission.CAMERA
            if (it == PermissionRequest.RESOURCE_AUDIO_CAPTURE) besoins += Manifest.permission.RECORD_AUDIO
        }
        val manquants = besoins.filter { !autorise(it) }
        if (manquants.isEmpty()) { accorderPage(request); return }
        demandePage?.deny()
        demandePage = request
        requestPermissions(manquants.toTypedArray(), DEMANDE_PAGE)
    }

    private fun accorderPage(request: PermissionRequest) {
        val ok = request.resources.filter {
            when (it) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> autorise(Manifest.permission.CAMERA)
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> autorise(Manifest.permission.RECORD_AUDIO)
                else -> false
            }
        }
        if (ok.isEmpty()) request.deny() else request.grant(ok.toTypedArray())
    }

    /* ------------------------------------------------------------------ reconnaissance vocale */

    private fun envoyerVocal(type: String, textes: List<String> = emptyList(), final: Boolean = false, code: String = "") {
        val vue = vueVocal ?: return
        val js = "window.__gpVocal && window.__gpVocal(${JSONObject.quote(type)}, ${JSONArray(textes)}, $final, ${JSONObject.quote(code)});"
        vue.post { try { vue.evaluateJavascript(js, null) } catch (e: Exception) { } }
    }

    private fun demarrerVocal(vue: WebView, langue: String, interim: Boolean, continu: Boolean, max: Int) {
        if (vocalSession) annulerVocal()
        vueVocal = vue
        vocalLangue = langue.ifBlank { "fr-FR" }
        vocalInterim = interim
        vocalContinu = continu
        vocalMax = max.coerceIn(1, 5)
        vocalVoulu = true
        vocalSession = true
        vocalDebut = false
        if (!autorise(Manifest.permission.RECORD_AUDIO)) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), DEMANDE_MICRO)
            return
        }
        lancerEcoute()
    }

    private fun lancerEcoute() {
        if (!vocalSession) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Reconnaissance vocale indisponible : installe ou active l'application Google.", Toast.LENGTH_LONG).show()
            envoyerVocal("error", listOf("Reconnaissance vocale indisponible"), code = "service-not-allowed")
            terminerVocal()
            return
        }
        try { reco?.destroy() } catch (e: Exception) { }
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        reco = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (!vocalDebut) { vocalDebut = true; envoyerVocal("start") }
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                if (!vocalInterim || reco !== r) return
                val l = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return
                if (l.isNotEmpty() && l[0].isNotBlank()) envoyerVocal("result", l.take(vocalMax), false)
            }

            override fun onResults(results: Bundle?) {
                if (reco !== r) return
                val l = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf()
                if (l.isNotEmpty()) envoyerVocal("result", l.take(vocalMax), true)
                if (vocalContinu && vocalVoulu) web.post { lancerEcoute() } else terminerVocal()
            }

            override fun onError(error: Int) {
                if (reco !== r) return
                val silence = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                if (silence && vocalContinu && vocalVoulu) { web.post { lancerEcoute() }; return }
                if (!vocalVoulu && (error == SpeechRecognizer.ERROR_CLIENT || silence)) { terminerVocal(); return }
                val code = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no-speech"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "not-allowed"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> "network"
                    SpeechRecognizer.ERROR_AUDIO -> "audio-capture"
                    else -> "aborted"
                }
                if (code == "network") Toast.makeText(this@MainActivity, "Saisie vocale : connexion internet nécessaire.", Toast.LENGTH_SHORT).show()
                envoyerVocal("error", listOf("Erreur $error"), code = code)
                terminerVocal()
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, vocalLangue)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, vocalLangue)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, vocalInterim)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, vocalMax)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        try {
            r.startListening(intent)
        } catch (e: Exception) {
            envoyerVocal("error", listOf(e.message ?: ""), code = "aborted")
            terminerVocal()
        }
    }

    private fun arreterVocal() {
        vocalVoulu = false
        val r = reco
        if (r == null) terminerVocal() else try { r.stopListening() } catch (e: Exception) { terminerVocal() }
    }

    private fun annulerVocal() {
        vocalVoulu = false
        try { reco?.cancel() } catch (e: Exception) { }
        terminerVocal()
    }

    private fun terminerVocal() {
        vocalVoulu = false
        val r = reco
        reco = null
        if (r != null) web.post { try { r.destroy() } catch (e: Exception) { } }
        if (vocalSession) {
            vocalSession = false
            envoyerVocal("end")
        }
    }

    /* ------------------------------------------------------------------ pont JavaScript */

    inner class Pont(private val vue: WebView) {
        @JavascriptInterface fun estAppli(): Boolean = true

        @JavascriptInterface fun recharger() { runOnUiThread { charger() } }

        @JavascriptInterface fun message(t: String) {
            runOnUiThread { Toast.makeText(this@MainActivity, t, Toast.LENGTH_LONG).show() }
        }

        @JavascriptInterface fun imprimer(titre: String) { runOnUiThread { this@MainActivity.imprimer(vue, titre) } }

        @JavascriptInterface fun enregistrer(base64: String, nom: String, mime: String): Boolean = enregistrerFichier(base64, nom, mime)

        @JavascriptInterface fun partagerTexte(t: String) {
            runOnUiThread {
                try {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "Partager"))
                } catch (e: Exception) { }
            }
        }

        @JavascriptInterface fun vocalDemarrer(langue: String, interim: Boolean, continu: Boolean, max: Int) {
            runOnUiThread { demarrerVocal(vue, langue, interim, continu, max) }
        }

        @JavascriptInterface fun vocalArreter() { runOnUiThread { arreterVocal() } }

        @JavascriptInterface fun vocalAnnuler() { runOnUiThread { annulerVocal() } }
    }

    /* ------------------------------------------------------------------ résultats */

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val accorde = grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        when (requestCode) {
            DEMANDE_STOCKAGE -> {
                val p = enAttente; enAttente = null
                if (p != null && accorde) enregistrerFichier(p.first, p.second, p.third)
                else Toast.makeText(this, "Autorisation refusée : le fichier n'a pas été enregistré.", Toast.LENGTH_LONG).show()
            }
            DEMANDE_MICRO -> {
                if (accorde) lancerEcoute() else {
                    Toast.makeText(this, "Autorise le micro pour la saisie à la voix.", Toast.LENGTH_LONG).show()
                    envoyerVocal("error", listOf("Micro refusé"), code = "not-allowed")
                    terminerVocal()
                }
            }
            DEMANDE_PAGE -> {
                val r = demandePage; demandePage = null
                if (r != null) accorderPage(r)
                if (!accorde) Toast.makeText(this, "Autorise la caméra pour scanner les notes.", Toast.LENGTH_LONG).show()
            }
            DEMANDE_CAMERA_FICHIER -> ouvrirChoixFichier()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != DEMANDE_FICHIER) return
        var resultat: Array<Uri>? = null
        if (resultCode == RESULT_OK) {
            val clip = data?.clipData
            val photo = photoFichier
            resultat = when {
                clip != null && clip.itemCount > 0 -> Array(clip.itemCount) { clip.getItemAt(it).uri }
                data?.data != null -> arrayOf(data.data!!)
                photo != null && photo.exists() && photo.length() > 0 && photoUri != null -> arrayOf(photoUri!!)
                else -> null
            }
        }
        rappelFichier?.onReceiveValue(resultat)
        rappelFichier = null
        paramsFichier = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            popup != null -> if (popup!!.canGoBack()) popup!!.goBack() else fermerPopup()
            web.canGoBack() -> web.goBack()
            else -> super.onBackPressed()
        }
    }

    override fun onResume() { super.onResume(); web.onResume(); CookieManager.getInstance().flush() }

    override fun onPause() {
        if (reco != null) annulerVocal()   // pas pendant la demande d'autorisation du micro
        web.onPause(); CookieManager.getInstance().flush(); super.onPause()
    }

    override fun onDestroy() {
        try { reco?.destroy() } catch (e: Exception) { }
        fermerPopup()
        web.destroy()
        super.onDestroy()
    }
}
