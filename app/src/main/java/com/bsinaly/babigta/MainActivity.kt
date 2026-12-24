package com.bsinaly.babigta

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot

class MainActivity : Activity(), TextToSpeech.OnInitListener, SensorEventListener {
    private lateinit var web: WebView
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    @Volatile private var tiltDeg = 0f
    private var sensors: SensorManager? = null
    private var chooser: ValueCallback<Array<Uri>>? = null
    private var gone = false
    private var listening = false

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        tts = TextToSpeech(this, this)
        sensors = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        web = WebView(this)
        web.setBackgroundColor(Color.parseColor("#0B1530"))
        // Le jeu est à l'écran : Android ne doit pas le sacrifier en premier quand la mémoire manque
        if (Build.VERSION.SDK_INT >= 26) web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true            // sauvegarde de la partie et des personnages
            allowFileAccess = false
            mediaPlaybackRequiresUserGesture = false
            textZoom = 100
        }
        // Voix des personnages : le WebView n'a pas de synthèse vocale, on passe par celle d'Android
        web.addJavascriptInterface(Voice(), "BabiVoice")
        // Vibration et inclinaison du téléphone pour la conduite
        web.addJavascriptInterface(Pad(), "BabiPad")
        web.webViewClient = Local()
        web.webChromeClient = Chrome()
        setContentView(web)
        hideBars()
        web.loadUrl("https://$HOST/assets/index.html")
    }

    /** Les fichiers du jeu sont dans l'application : aucune connexion n'est nécessaire. */
    private inner class Local : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val u = request.url
            if (u.host != HOST) return null
            val path = (u.path ?: "").removePrefix("/assets/")
            val mime = when (path.substringAfterLast('.', "")) {
                "html" -> "text/html"
                "js" -> "application/javascript"
                "json" -> "application/json"
                "mp3" -> "audio/mpeg"
                "woff2" -> "font/woff2"
                "webp" -> "image/webp"
                else -> "application/octet-stream"
            }
            val text = mime.startsWith("text") || mime.endsWith("javascript") || mime.endsWith("json")
            return try {
                WebResourceResponse(mime, if (text) "utf-8" else null, assets.open(path))
            } catch (e: Exception) {
                WebResourceResponse("text/plain", "utf-8", 404, "Absent", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.host != HOST

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // Affichage arrêté par le système : on relance l'écran, le jeu reprend tout seul la partie
            // enregistrée avec une image plus légère. La cause est transmise pour l'écran de pause.
            lastEnd = if (Build.VERSION.SDK_INT >= 26 && detail.didCrash()) "affichage" else "mémoire"
            gone = true
            recreate()
            return true
        }
    }

    /** « Ma musique » : choix des morceaux dans le téléphone. */
    private inner class Chrome : WebChromeClient() {
        override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
            chooser?.onReceiveValue(null)
            chooser = cb
            val i = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            return try {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent.createChooser(i, "Choisir des morceaux"), PICK)
                true
            } catch (e: Exception) {
                chooser = null
                false
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == SPEAK) {
            listening = false
            val t = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: ""
            web.evaluateJavascript("window.__heard&&__heard(" + JSONObject.quote(t) + ")", null)
            return
        }
        if (requestCode != PICK) return
        val out = ArrayList<Uri>()
        if (resultCode == RESULT_OK && data != null) {
            val c = data.clipData
            if (c != null) for (k in 0 until c.itemCount) c.getItemAt(k).uri?.let { out.add(it) }
            else data.data?.let { out.add(it) }
        }
        chooser?.onReceiveValue(if (out.isEmpty()) null else out.toTypedArray())
        chooser = null
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val t = tts ?: return
        var r = t.setLanguage(Locale.FRANCE)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) r = t.setLanguage(Locale.FRENCH)
        ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
    }

    inner class Voice {
        @JavascriptInterface
        fun speak(text: String, pitch: Float, rate: Float, flush: Boolean) {
            if (!ttsReady) return
            runOnUiThread {
                val t = tts ?: return@runOnUiThread
                t.setPitch(pitch.coerceIn(0.5f, 2f))
                t.setSpeechRate(rate.coerceIn(0.5f, 2f))
                t.speak(text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "babi" + System.nanoTime())
            }
        }

        @JavascriptInterface
        fun stop() {
            runOnUiThread { tts?.stop() }
        }

        /** Parler aux personnages : la reconnaissance vocale du téléphone renvoie le texte au jeu. */
        @JavascriptInterface
        fun listen() {
            runOnUiThread {
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Parle, on t'écoute")
                }
                try {
                    listening = true
                    @Suppress("DEPRECATION")
                    startActivityForResult(i, SPEAK)
                } catch (e: Exception) {
                    listening = false
                    web.evaluateJavascript("window.__heard&&__heard('')", null)
                }
            }
        }
    }

    inner class Pad {
        /** Inclinaison gauche/droite en degrés, positive vers la droite. */
        @JavascriptInterface
        fun tilt(): Float = tiltDeg

        /** Cause du dernier arrêt de l'affichage : « mémoire », « affichage » ou vide. */
        @JavascriptInterface
        fun end(): String = lastEnd

        /** Mode photo : range l'image dans la galerie (dossier « BSINALY BABI CITY »), sans permission à demander. */
        @JavascriptInterface
        fun photo(b64: String, name: String): Boolean {
            if (Build.VERSION.SDK_INT < 29) return false
            return try {
                val data = Base64.decode(b64, Base64.DEFAULT)
                val v = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/BSINALY BABI CITY")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return false
                contentResolver.openOutputStream(uri)?.use { it.write(data) } ?: return false
                true
            } catch (e: Exception) {
                false
            }
        }

        @Suppress("DEPRECATION")
        @JavascriptInterface
        fun vibrate(ms: Int) {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            val d = ms.coerceIn(1, 400).toLong()
            try {
                if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(d, VibrationEffect.DEFAULT_AMPLITUDE))
                else v.vibrate(d)
            } catch (e: Exception) { /* téléphone sans vibreur */ }
        }
    }

    @Suppress("DEPRECATION")
    override fun onSensorChanged(e: SensorEvent) {
        val ax = e.values[0]; val ay = e.values[1]; val az = e.values[2]
        // axes du capteur ramenés à l'écran selon le sens de rotation
        val (sx, sy) = when (windowManager.defaultDisplay.rotation) {
            Surface.ROTATION_90 -> Pair(-ay, ax)
            Surface.ROTATION_270 -> Pair(ay, -ax)
            Surface.ROTATION_180 -> Pair(-ax, -ay)
            else -> Pair(ax, ay)
        }
        val d = Math.toDegrees(atan2(-sx.toDouble(), hypot(sy.toDouble(), az.toDouble()))).toFloat()
        tiltDeg += (d - tiltDeg) * 0.25f
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    @Suppress("DEPRECATION")
    private fun hideBars() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun onPause() {
        // Pause + sauvegarde quand on quitte l'appli (appel, notification…)
        // La fenêtre du micro passe devant le jeu sans l'interrompre
        if (!gone && !listening) web.evaluateJavascript("window.__pauseIfRacing&&__pauseIfRacing()", null)
        tts?.stop()
        sensors?.unregisterListener(this)
        if (!gone && !listening) web.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        sensors?.let { s ->
            s.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { s.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
        hideBars()
    }

    override fun onDestroy() {
        tts?.shutdown()
        (web.parent as? android.view.ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Retour : ferme la discussion / la carte / le menu, ouvre le menu en jeu, sinon quitte
        web.evaluateJavascript("window.__back?__back():0") { r -> if (r != "1") finish() }
    }

    private companion object {
        const val HOST = "appassets.androidplatform.net"
        const val PICK = 71
        const val SPEAK = 72
        @Volatile var lastEnd = ""
    }
}
