package com.bsinaly.afrifarmers

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream

/**
 * AFRI FARMERS ERP.
 * Ouvre l'application Google Apps Script dans une vue web plein écran : session mémorisée,
 * envoi de fichiers/photos depuis le téléphone, téléchargements dans « Téléchargements »,
 * appels directs, page d'erreur hors connexion avec « Réessayer ».
 */
class MainActivity : Activity() {

    companion object {
        /** Adresse /exec du déploiement Apps Script AFRI FARMERS ERP (modifiable depuis la page d'erreur). */
        const val ADRESSE_DEFAUT =
            "https://script.google.com/macros/s/AKfycbyevK1_jzq20MIU781pAmaTfoFECMmFrjBty2m1lUj-PZTISQWpzy4itY3e2TI1rqg/exec"
        private const val DEMANDE_STOCKAGE = 41
        private const val DEMANDE_FICHIER = 42
    }

    private lateinit var web: WebView
    private lateinit var barre: ProgressBar
    private var enAttente: Triple<String, String, String>? = null
    private var rappelFichier: android.webkit.ValueCallback<Array<Uri>>? = null
    private val prefs by lazy { getSharedPreferences("afri_farmers_erp", Context.MODE_PRIVATE) }

    private fun adresse(): String = prefs.getString("adresse", ADRESSE_DEFAUT) ?: ADRESSE_DEFAUT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#1B5E20")

        val racine = FrameLayout(this)
        web = WebView(this)
        barre = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#D4AF37"))
        }
        racine.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        racine.addView(barre, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 10, Gravity.TOP))
        setContentView(racine)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)      // les liens « nouvel onglet » restent dans l'application
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = "$userAgentString AfriFarmersERP/1.0"
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)   // session mémorisée dans la page Apps Script
        web.addJavascriptInterface(Pont(), "AndroidApp")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                val scheme = url.scheme ?: ""
                if (scheme == "tel" || scheme == "mailto" || scheme == "sms" || scheme == "intent") {
                    ouvrirExterne(url); return true
                }
                val hote = url.host ?: ""
                val google = hote.endsWith("google.com") || hote.endsWith("googleusercontent.com") || hote.endsWith("gstatic.com")
                if (scheme == "https" && google) return false
                ouvrirExterne(url); return true
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) afficherErreur(error.description?.toString() ?: "")
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                barre.progress = p
                barre.visibility = if (p >= 100) View.GONE else View.VISIBLE
            }

            // Champs « choisir un fichier » de l'ERP (pièces jointes, photos)
            override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                rappelFichier?.onReceiveValue(null)
                rappelFichier = cb
                return try {
                    startActivityForResult(params.createIntent(), DEMANDE_FICHIER); true
                } catch (e: Exception) {
                    rappelFichier = null
                    Toast.makeText(this@MainActivity, "Aucune application pour choisir un fichier.", Toast.LENGTH_SHORT).show()
                    false
                }
            }
        }
        // Téléchargements classiques 
        web.setDownloadListener { url, ua, cd, mime, _ ->
            if (!url.startsWith("http")) return@setDownloadListener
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

        if (savedInstanceState != null) web.restoreState(savedInstanceState) else charger()
    }

    private fun charger() {
        if (!enLigne()) { afficherErreur("Pas de connexion internet."); return }
        web.loadUrl(adresse())
    }

    @Suppress("DEPRECATION")
    private fun enLigne(): Boolean = try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.activeNetworkInfo?.isConnected == true
    } catch (e: Exception) { true }

    private fun ouvrirExterne(uri: Uri) {
        try { startActivity(Intent(if (uri.scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_VIEW, uri)) }
        catch (e: ActivityNotFoundException) { Toast.makeText(this, "Aucune application pour ouvrir ce lien.", Toast.LENGTH_SHORT).show() }
    }

    private fun afficherErreur(detail: String) {
        val esc = { s: String -> s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;") }
        val html = """
            <!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>body{margin:0;font-family:sans-serif;background:#1B5E20;color:#1f2a1f;display:flex;min-height:100vh;align-items:center;justify-content:center;padding:16px;box-sizing:border-box}
            .b{background:#fff;border-top:6px solid #D4AF37;padding:24px 20px;max-width:420px;width:100%}h1{color:#1B5E20;font-size:1.3rem;margin:0 0 8px}
            p{color:#5b6b5b}button{background:#D4AF37;border:0;padding:12px;width:100%;font-weight:bold;font-size:1rem;margin-top:8px}
            details{margin-top:18px;color:#5b6b5b}input{width:100%;padding:8px;box-sizing:border-box;margin:8px 0}.s{background:#e8ece2}</style></head>
            <body><div class="b"><h1>AFRI FARMERS ERP</h1><p>Le serveur n'a pas pu être joint.<br><small>${esc(detail)}</small></p>
            <button onclick="AndroidApp.recharger()">Réessayer</button>
            <details><summary>Adresse de l'application</summary><input id="u" value="${esc(adresse())}">
            <button class="s" onclick="AndroidApp.changerAdresse(document.getElementById('u').value)">Enregistrer l'adresse</button>
            <button class="s" onclick="AndroidApp.changerAdresse('')">Revenir à l'adresse d'origine</button></details></div></body></html>
        """.trimIndent()
        web.loadDataWithBaseURL("https://appassets.local/", html, "text/html", "utf-8", null)
    }

    /** Fonctions appelées par la page (y compris depuis le cadre Apps Script). */
    inner class Pont {
        @JavascriptInterface
        fun estAppli(): Boolean = true

        @JavascriptInterface
        fun recharger() { runOnUiThread { charger() } }

        @JavascriptInterface
        fun changerAdresse(u: String) {
            val v = u.trim()
            if (v.isEmpty()) prefs.edit().remove("adresse").apply()
            else if (v.startsWith("https://script.google.com/")) prefs.edit().putString("adresse", v).apply()
            else { runOnUiThread { Toast.makeText(this@MainActivity, "L'adresse doit commencer par https://script.google.com/", Toast.LENGTH_LONG).show() }; return }
            runOnUiThread { charger() }
        }

        /** Enregistre un fichier (base64) dans « Téléchargements » et propose de l'ouvrir. */
        @JavascriptInterface
        fun enregistrer(base64: String, nom: String, mime: String): Boolean {
            val propre = nom.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "fichier" }
            return try {
                val octets = Base64.decode(base64, Base64.DEFAULT)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                    checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    enAttente = Triple(base64, propre, mime)
                    runOnUiThread { requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), DEMANDE_STOCKAGE) }
                    return true
                }
                val uri = ecrire(octets, propre, mime)
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "Enregistré dans Téléchargements : $propre", Toast.LENGTH_LONG).show()
                    if (uri != null) try {
                        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    } catch (e: Exception) { /* pas d'application pour l'ouvrir : le fichier reste dans Téléchargements */ }
                }
                true
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this@MainActivity, "Enregistrement impossible : ${e.message}", Toast.LENGTH_LONG).show() }
                false
            }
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
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, valeurs) ?: throw IllegalStateException("dossier Téléchargements inaccessible")
            contentResolver.openOutputStream(uri)?.use { it.write(octets) }
            valeurs.clear(); valeurs.put(MediaStore.Downloads.IS_PENDING, 0)
            contentResolver.update(uri, valeurs, null, null)
            return uri
        }
        @Suppress("DEPRECATION")
        val dossier = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
        val f = File(dossier, nom)
        FileOutputStream(f).use { it.write(octets) }
        (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).addCompletedDownload(nom, nom, true, mime, f.absolutePath, f.length(), true)
        return null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != DEMANDE_STOCKAGE) return
        val p = enAttente; enAttente = null
        if (p != null && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) Pont().enregistrer(p.first, p.second, p.third)
        else Toast.makeText(this, "Autorisation refusée : le fichier n'a pas été enregistré.", Toast.LENGTH_LONG).show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != DEMANDE_FICHIER) return
        rappelFichier?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
        rappelFichier = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onResume() { super.onResume(); web.onResume(); CookieManager.getInstance().flush() }
    override fun onPause() { web.onPause(); CookieManager.getInstance().flush(); super.onPause() }
}
