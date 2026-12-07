package com.bsinaly.bscompress

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class EngineTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext

    private fun go(asset: String, s: Settings): Triple<Info, Info, File> {
        val src = File(ctx.cacheDir, asset)
        ins.context.assets.open(asset).use { i -> src.outputStream().use { i.copyTo(it) } }
        val info = Engine.probe(ctx, Uri.fromFile(src))
        assertTrue("vidéo reconnue", info.video)
        val out = File(ctx.cacheDir, "out.mp4"); var err: String? = "pas fini"; val l = CountDownLatch(1)
        ins.runOnMainSync { Engine.Run(ctx, Uri.fromFile(src), info, s, out, { _, _ -> }) { err = it; l.countDown() }.start() }
        assertTrue("terminé à temps", l.await(8, TimeUnit.MINUTES))
        assertNull(err, err)
        val o = Engine.probe(ctx, Uri.fromFile(out))
        android.util.Log.i("BSTEST", "$asset $s\n  avant $info\n  plan ${Engine.plan(info, s)}\n  apres $o")
        assertTrue(o.size < info.size)
        assertEquals(info.durationMs.toDouble(), o.durationMs.toDouble(), 400.0)
        assertTrue("son conservé", o.audioBps > 0)
        val p = Engine.plan(info, s)
        assertEquals("sens de l'image", info.h > info.w, o.h > o.w)
        // L'encodeur HEVC du simulateur est limité à 512 px ; plafond serré : taille d'image libre
        if (!s.hevc && s.limitMo > 10) assertEquals(p.w.toDouble(), o.w.toDouble(), 16.0)
        return Triple(info, o, out)
    }

    @Test fun qualite() { val (a, b, _) = go("paysage.mp4", Settings(Engine.QUALITE, 390, false)); assertEquals(a.h, b.h); assertTrue(b.size < a.size / 2) }
    @Test fun plafond() { val (_, b, _) = go("paysage.mp4", Settings(Engine.QUALITE, 2, false)); assertTrue(b.size <= 2_000_000) }
    @Test fun portrait60() { val (_, b, _) = go("portrait.mp4", Settings(Engine.EQUILIBRE, 390, false)); assertTrue(b.h > b.w); assertTrue("fps ${b.fps}", b.fps < 35f) }
    @Test fun hevc() { go("portrait.mp4", Settings(Engine.MINI, 390, true)) }

    @Test fun decoupage() {
        val src = File(ctx.cacheDir, "brut.bin").apply { writeBytes(kotlin.random.Random(1).nextBytes(2_500_000)) }
        val u = Uri.fromFile(src)
        val (uris, total) = Store.zipSplit(ctx, u, Engine.probe(ctx, u), 1_000_000, { false }) {}
        assertEquals(3, uris.size)
        val z = File(ctx.cacheDir, "joint.zip")
        z.outputStream().use { o -> uris.forEach { p -> ctx.contentResolver.openInputStream(p)!!.use { it.copyTo(o) } } }
        assertEquals(total, z.length())
        java.util.zip.ZipFile(z).use { f -> assertArrayEquals(src.readBytes(), f.getInputStream(f.getEntry("brut.bin")).readBytes()) }
    }

    /** Parcours complet : écran, service, enregistrement dans Films. */
    @Test fun service() {
        val src = File(ctx.cacheDir, "paysage.mp4")
        ins.context.assets.open("paysage.mp4").use { i -> src.outputStream().use { i.copyTo(it) } }
        ins.runOnMainSync { Jobs.list.clear() }
        val a = ins.startActivitySync(android.content.Intent(ctx, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        val j = Job(Uri.fromFile(src))
        ins.runOnMainSync { Jobs.settings = Settings(Engine.EQUILIBRE, 390, false); Jobs.list += j; WorkService.start(a, listOf(j.uri)) }
        val end = System.currentTimeMillis() + 300_000
        while (System.currentTimeMillis() < end && j.state != State.FINI && j.state != State.ERREUR) Thread.sleep(500)
        assertEquals(j.note, State.FINI, j.state)
        assertEquals(j.outSize, ctx.contentResolver.openAssetFileDescriptor(j.results[0], "r")!!.use { it.length })
        Thread.sleep(1500)
        val bmp = ins.uiAutomation.takeScreenshot()
        val v = android.content.ContentValues().apply { put("_display_name", "bs_ecran.png"); put("mime_type", "image/png"); put("relative_path", "Pictures") }
        val u = ctx.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
        ctx.contentResolver.openOutputStream(u)!!.use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
