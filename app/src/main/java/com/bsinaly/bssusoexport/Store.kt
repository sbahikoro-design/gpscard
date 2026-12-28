package com.bsinaly.bssusoexport

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.InputStream

/** Enregistre les zip dans Téléchargements/<dossier> (visible dans le gestionnaire de fichiers). */
object Store {
    fun place(folder: String) = "Téléchargements/$folder"

    /** Copie le flux dans un nouveau fichier ; renvoie la taille. En cas d'échec, rien ne reste. */
    fun save(ctx: Context, folder: String, name: String, input: InputStream): Long {
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = ctx.contentResolver
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + folder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw SusoError("Impossible de créer le fichier $name sur le téléphone.")
            try {
                val n = (cr.openOutputStream(u) ?: throw SusoError("Impossible d'écrire $name.")).use { o -> input.copyTo(o, 1 shl 16) }
                cr.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                return n
            } catch (e: Exception) {
                try { cr.delete(u, null, null) } catch (_: Exception) {}
                throw e
            }
        }
        @Suppress("DEPRECATION")
        val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), folder).apply { mkdirs() }
        val f = File(d, name)
        try {
            val n = f.outputStream().use { o -> input.copyTo(o, 1 shl 16) }
            MediaScannerConnection.scanFile(ctx, arrayOf(f.path), arrayOf("application/zip"), null)
            return n
        } catch (e: Exception) { f.delete(); throw e }
    }
}
