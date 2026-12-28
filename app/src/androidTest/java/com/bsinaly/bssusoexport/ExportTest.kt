package com.bsinaly.bssusoexport

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/** Essai complet contre le faux serveur de .github/mock (joignable depuis l'émulateur en 10.0.2.2:8000). */
@RunWith(AndroidJUnit4::class)
class ExportTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext
    private fun log(m: String) = Log.i("BSTEST", m)

    private fun shot(name: String) {
        Thread.sleep(2500)
        val bmp = ins.uiAutomation.takeScreenshot()
        val v = ContentValues().apply { put("_display_name", "$name.png"); put("mime_type", "image/png"); put("relative_path", "Pictures") }
        val u = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
        ctx.contentResolver.openOutputStream(u)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun countFiles(): Int {
        ctx.contentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("Download/ANACARDE DEC%"), null)!!.use { c ->
            val names = mutableListOf<String>()
            while (c.moveToNext()) names += c.getString(0)
            log("Fichiers : " + names.take(5).joinToString() + " … (${names.size})")
            return names.size
        }
    }

    @Test
    fun exportComplet() {
        ins.uiAutomation.executeShellCommand("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS").close()
        val base = Config.load(ctx)
        assertEquals(1, base.from); assertEquals(38, base.to); assertEquals("toutes", base.versions)

        // Mauvais mot de passe → message 401 clair
        try { SusoClient("http://10.0.2.2:8000", "2026", "apiuser", "mauvais").questionnaires(); fail("401 attendu") }
        catch (e: SusoError) { log("401 : ${e.message}"); assertEquals(401, e.code) }

        val cfg = base.copy(server = "http://10.0.2.2:8000", workspace = "2026", login = "apiuser", password = "secret", auto = false)
        Config.save(ctx, cfg)
        val back = Config.load(ctx)
        assertEquals("secret", back.password)
        // Le mot de passe n'apparaît jamais en clair dans les fichiers de l'appli
        val prefsDir = File(ctx.applicationInfo.dataDir, "shared_prefs")
        prefsDir.listFiles()!!.forEach { assertTrue(it.name, !it.readText().contains("secret")) }

        val all = SusoClient(back.server, back.workspace, back.login, back.password).questionnaires()
        log("Questionnaires : ${all.size}")
        assertEquals(44, all.size)
        val sel = back.select(all)
        assertEquals(41, sel.size)
        assertTrue(sel.none { it.variable.startsWith("F39") || it.variable.startsWith("F40") || it.variable == "formation" })
        assertEquals(1, back.copy(versions = "derniere").select(all).count { it.variable == "F10_fiche" })

        // Export complet F01–F38, toutes versions
        File(ctx.filesDir, "run.json").delete()
        val t0 = System.currentTimeMillis()
        val r = Exporter(ctx, back, { false }).run(true)
        log("Export : ${r.message} en ${(System.currentTimeMillis() - t0) / 1000} s")
        assertEquals(41, r.done); assertEquals(0, r.failed)
        assertTrue(r.tasks.first { it.q.variable == "F01_fiche" && it.q.version == 2L }.file.matches(Regex("F01_fiche_2_SPSS_All_\\d{14}\\.zip")))
        assertEquals(41, countFiles())

        // Même chose par le travail en arrière-plan (comme l'export de 18 h), sur 3 formulaires
        Config.save(ctx, back.copy(to = 3, versions = "derniere"))
        File(ctx.filesDir, "run.json").delete()
        ExportWorker.enqueue(ctx, true)
        val wm = WorkManager.getInstance(ctx)
        var st: WorkInfo.State? = null
        for (i in 0 until 120) {
            st = wm.getWorkInfosForUniqueWork(ExportWorker.NAME).get(5, TimeUnit.SECONDS).firstOrNull()?.state
            if (st == WorkInfo.State.SUCCEEDED || st == WorkInfo.State.FAILED) break
            Thread.sleep(1000)
        }
        log("Travail en arrière-plan : $st")
        assertEquals(WorkInfo.State.SUCCEEDED, st)
        assertEquals(44, countFiles())

        // Écrans
        Config.save(ctx, back.copy(auto = true))
        val a = JSONArray(); all.forEach { a.put(JSONObject().put("identity", it.identity).put("id", it.id).put("version", it.version).put("title", it.title).put("variable", it.variable)) }
        File(ctx.filesDir, "questionnaires.json").writeText(JSONObject().put("at", System.currentTimeMillis()).put("list", a).toString())
        for (t in 0..3) {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("tab", t))
            shot("bs_ecran_$t")
        }
        Journal.read(ctx).takeLast(25).forEach { log("JOURNAL $it") }
    }
}
