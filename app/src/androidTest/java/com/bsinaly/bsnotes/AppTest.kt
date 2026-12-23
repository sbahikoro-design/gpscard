package com.bsinaly.bsnotes

import android.app.NotificationManager
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.concurrent.*

@RunWith(AndroidJUnit4::class) @FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AppTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val ctx = ins.targetContext
    private val nm = ctx.getSystemService(NotificationManager::class.java)
    private fun sh(c: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes().decodeToString() }
    private fun shot(n: String) { Thread.sleep(600); sh("screencap -p /sdcard/Pictures/bs_$n.png") }
    private lateinit var a: MainActivity
    private fun js(s: String): String { val q = ArrayBlockingQueue<String>(1); ins.runOnMainSync { a.web.evaluateJavascript(s) { q.offer(it ?: "null") } }; return q.poll(10, TimeUnit.SECONDS) ?: "délai" }
    private fun until(m: String, s: Int = 30, f: () -> Boolean) { repeat(s * 5) { if (f()) return; Thread.sleep(200) }; fail("$m ; page : " + js("document.body.innerText.slice(0,300)")) }

    @Before fun open() {
        for (p in listOf("POST_NOTIFICATIONS", "RECORD_AUDIO")) sh("pm grant ${ctx.packageName} android.permission.$p")
        Log.i("BSTEST", "départ")
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        repeat(100) { if (MainActivity.current == null) Thread.sleep(200) }; a = MainActivity.current!!
        until("page chargée") { js("typeof bs+typeof notes+document.querySelectorAll('#tabs button').length") == "\"functionobject4\"" }
        Log.i("BSTEST", "WebView " + js("navigator.userAgent.match(/Chrome.[0-9]+/)[0]"))
    }

    @Test(timeout = 170000) fun t1_ranger() {
        shot("1vide")
        js("cap.value=\"réunion avec l'équipe demain à 9h et préparer la présentation et acheter du riz, de l'huile et du savon\";organise()")
        until("deux notes") { js("notes.size") == "2" }; Thread.sleep(1200)
        assertTrue("fichier écrit", File(ctx.filesDir, "notes.json").readText().contains("Riz"))
        assertNotNull("alarme programmée", ctx.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock)
        shot("2notes"); js("go('todo')"); shot("3faire"); js("open([...notes.values()].find(n=>n.c==='Réunion').id)"); shot("4note")
        assertEquals("true", js("bsBack()"))
        Alarms.rearm(ctx); assertNotNull("après redémarrage", ctx.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock)
    }

    @Test(timeout = 170000) fun t2_alarme() {
        // Parcours réel : tâche à la minute suivante, écran éteint
        js("{const d=new Date(Date.now()+75000);const n=clean({t:'Essai',k:[{i:'k1',t:'Appeler Moussa',d:iso(d),h:hm(d)}]});n.id='essai';save(n)}"); Thread.sleep(1500)
        val at = ctx.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock.triggerTime
        sh("input keyevent KEYCODE_SLEEP"); until("sonnerie", 90) { nm.activeNotifications.any { it.notification.channelId == "alarme" } }
        Log.i("BSTEST", "retard ms " + (System.currentTimeMillis() - at)); Thread.sleep(2500); shot("5alarme")
        val top = sh("dumpsys activity activities"); assertTrue("écran d'alarme affiché", top.lines().any { "ResumedActivity" in it && "RingActivity" in it })
        sh("input keyevent KEYCODE_WAKEUP"); sh("wm dismiss-keyguard")
        Alarms.act(ctx, Alarms.SNOOZE, "essai|k1"); assertTrue(nm.activeNotifications.none { it.notification.channelId == "alarme" })
        assertTrue("report gardé", Alarms.prefs(ctx).getString("report", "")!!.contains("z:essai|k1"))
        Alarms.act(ctx, Alarms.DONE, "z:essai|k1")
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        until("tâche cochée") { js("notes.get('essai').k[0].o") == "true" }
    }

    @Test(timeout = 170000) fun t3_photo() {
        val f = File(ctx.cacheDir, "t.png"); val b = Bitmap.createBitmap(1000, 300, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(Color.WHITE); drawText("Bonjour Odienné 2026", 40f, 170f, Paint().apply { textSize = 80f; isAntiAlias = true }) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val q = ArrayBlockingQueue<String>(1); ins.runOnMainSync { MainActivity.recognize(ctx, Uri.fromFile(f)) { q.offer(it ?: "échec") } }
        val t = q.poll(60, TimeUnit.SECONDS); Log.i("BSTEST", "photo lue : $t"); assertTrue("$t", t!!.contains("Bonjour"))
    }

    @Test(timeout = 170000) fun t4_voix_partage() {
        ins.runOnMainSync { a.startVoice() }; Thread.sleep(3000); Log.i("BSTEST", "voix : écoute=" + js("listening") + " message=" + js("toastText=document.querySelector('#toast span').textContent"))
        ins.runOnMainSync { a.stopVoice("") }; Thread.sleep(300); assertEquals("false", js("listening"))
        ctx.startActivity(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Texte reçu de WhatsApp").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        until("partage") { js("cap.value").contains("WhatsApp") }; js("go('set')"); shot("6reglages")
    }
}
