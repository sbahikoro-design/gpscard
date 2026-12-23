package com.bsinaly.bsnotes

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.os.*
import android.speech.tts.TextToSpeech
import android.view.*
import android.widget.*
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.Locale

/** Écran de l'alarme, visible même téléphone verrouillé. */
class RingActivity : Activity() {
    companion object {
        private var cur: WeakReference<RingActivity>? = null
        fun close(id: String) { cur?.get()?.let { a -> if (a.id == id) a.runOnUiThread { a.finish() } } }
    }
    private var id = ""; private var tts: TextToSpeech? = null; private val h = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        cur = WeakReference(this); show(intent)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); show(i) }

    private fun show(i: Intent) {
        val o = try { JSONObject(i.getStringExtra("o") ?: "{}") } catch (e: Exception) { JSONObject() }
        id = o.optString("id"); val d = resources.displayMetrics.density; fun dp(x: Int) = (x * d).toInt()
        val font = Typeface.create("sans-serif-black", Typeface.NORMAL)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF2334C4.toInt()); setPadding(dp(24), dp(56), dp(24), dp(32)); fitsSystemWindows = false }
        fun text(s: String, sp: Float, c: Int, f: Typeface? = null) = TextView(this).apply { text = s; textSize = sp; setTextColor(c); if (f != null) typeface = f }
        col.addView(text(o.optString("ev").ifEmpty { java.text.SimpleDateFormat("HH:mm", Locale.FRANCE).format(java.util.Date()) }, 64f, 0xFFFFE94D.toInt(), font))
        val scroll = ScrollView(this).apply { addView(LinearLayout(this@RingActivity).apply { orientation = LinearLayout.VERTICAL
            addView(text(o.optString("t"), 34f, Color.WHITE, font)); addView(text(o.optString("n"), 18f, 0xFFDFE3FF.toInt()).apply { setPadding(0, dp(12), 0, 0) }) }) }
        col.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(16) })
        fun btn(s: String, bg: Int, fg: Int, a: String) = col.addView(Button(this).apply { text = s; isAllCaps = false; textSize = 20f; setTextColor(fg); typeface = font; stateListAnimator = null
            background = GradientDrawable().apply { setColor(bg); cornerRadius = dp(32).toFloat() }; setOnClickListener { Alarms.act(applicationContext, a, this@RingActivity.id); finish() } }, LinearLayout.LayoutParams(-1, dp(64)).apply { topMargin = dp(12) })
        btn("Terminé", 0xFFE0244E.toInt(), Color.WHITE, Alarms.DONE); btn("Rappeler dans 10 minutes", Color.WHITE, 0xFF141A4D.toInt(), Alarms.SNOOZE); btn("Arrêter", 0xFF1A2590.toInt(), Color.WHITE, Alarms.STOP)
        setContentView(col)
        val say = try { JSONObject(getSharedPreferences("reglages", MODE_PRIVATE).getString("s", "{}")!!).optBoolean("say", true) } catch (e: Exception) { true }
        if (say) h.postDelayed({ speak(o.optString("t")) }, 2500)
    }
    private fun speak(s: String) {
        tts?.shutdown()
        tts = TextToSpeech(applicationContext) { ok -> if (ok == TextToSpeech.SUCCESS) tts?.run {
            language = Locale.FRANCE; setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            speak("Rappel. $s", TextToSpeech.QUEUE_FLUSH, null, "r") } }
    }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { Alarms.act(applicationContext, Alarms.STOP, id); @Suppress("DEPRECATION") super.onBackPressed() }
    override fun onDestroy() { h.removeCallbacksAndMessages(null); tts?.shutdown(); if (cur?.get() === this) cur = null; super.onDestroy() }
}
