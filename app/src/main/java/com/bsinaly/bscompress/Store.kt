package com.bsinaly.bscompress

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Enregistrement : Films/BS COMPRESS (vidéos) et Téléchargements/BS COMPRESS (autres fichiers). */
object Store {
    class Target(val stream: OutputStream, val finish: () -> Uri?, val abort: () -> Unit)

    fun create(ctx: Context, name: String, mime: String, video: Boolean): Target {
        val dir = if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_DOWNLOADS
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = ctx.contentResolver
            val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$dir/BS COMPRESS")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val u = cr.insert(base, v) ?: error("Enregistrement impossible")
            val o = cr.openOutputStream(u) ?: error("Enregistrement impossible")
            return Target(o, {
                cr.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null); u
            }, { cr.delete(u, null, null) })
        }
        val d = File(Environment.getExternalStoragePublicDirectory(dir), "BS COMPRESS").apply { mkdirs() }
        var f = File(d, name); var n = 2
        while (f.exists()) f = File(d, name.substringBeforeLast('.') + " ($n)." + name.substringAfterLast('.')).also { n++ }
        return Target(f.outputStream(), {
            var res: Uri? = null
            val l = java.util.concurrent.CountDownLatch(1)
            MediaScannerConnection.scanFile(ctx, arrayOf(f.path), arrayOf(mime)) { _, u -> res = u; l.countDown() }
            l.await(8, java.util.concurrent.TimeUnit.SECONDS); res
        }, { f.delete() })
    }

    fun saveVideo(ctx: Context, src: File, name: String): Uri? {
        val t = create(ctx, name, "video/mp4", true)
        try {
            t.stream.use { o -> src.inputStream().use { it.copyTo(o, 1 shl 18) } }
            return t.finish()
        } catch (e: Exception) { t.abort(); throw e }
    }

    /** Fichier ordinaire : ZIP, découpé en morceaux .001 .002… si le plafond est dépassé. */
    fun zipSplit(ctx: Context, uri: Uri, info: Info, limit: Long, stop: () -> Boolean, progress: (Int) -> Unit): Pair<List<Uri>, Long> {
        val done = mutableListOf<Target>()
        var total = 0L
        class Split : OutputStream() {
            var cur: Target? = null; var left = 0L; var n = 0
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                var o = off; var r = len
                while (r > 0) {
                    if (left == 0L) next()
                    val k = minOf(left, r.toLong()).toInt()
                    cur!!.stream.write(b, o, k)
                    o += k; r -= k; left -= k; total += k
                }
            }
            private fun next() {
                cur?.stream?.close(); n++
                // Un seul morceau attendu -> nom .zip normal
                val multi = limit > 0 && info.size > limit
                val nm = info.name + ".zip" + if (multi || n > 1) ".%03d".format(n) else ""
                cur = create(ctx, nm, if (multi || n > 1) "application/octet-stream" else "application/zip", false).also { done += it }
                left = if (limit > 0) limit else Long.MAX_VALUE
            }
            override fun close() { cur?.stream?.close() }
        }
        val split = Split()
        try {
            ZipOutputStream(split).use { z ->
                z.setLevel(Deflater.BEST_COMPRESSION)
                z.putNextEntry(ZipEntry(info.name))
                (ctx.contentResolver.openInputStream(uri) ?: error("Fichier inaccessible")).use { i ->
                    val buf = ByteArray(1 shl 18); var read = 0L
                    while (true) {
                        if (stop()) throw InterruptedException()
                        val k = i.read(buf); if (k < 0) break
                        z.write(buf, 0, k); read += k
                        if (info.size > 0) progress((read * 100 / info.size).toInt())
                    }
                }
                z.closeEntry()
            }
            return done.mapNotNull { it.finish() } to total
        } catch (e: Throwable) { done.forEach { try { it.abort() } catch (_: Exception) {} }; throw e }
    }
}
