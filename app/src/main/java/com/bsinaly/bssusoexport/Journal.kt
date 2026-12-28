package com.bsinaly.bssusoexport

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Journal visible dans l'appli (les 600 dernières lignes). */
object Journal {
    private val fmt get() = SimpleDateFormat("dd/MM HH:mm:ss", Locale.FRANCE)
    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, "journal.txt")

    @Synchronized fun add(ctx: Context, msg: String) {
        val f = file(ctx)
        f.appendText("[${fmt.format(Date())}] $msg\n")
        if (f.length() > 160_000) {
            val l = f.readLines()
            f.writeText(l.takeLast(600).joinToString("\n", postfix = "\n"))
        }
        android.util.Log.i("BSSUSO", msg)
    }

    @Synchronized fun read(ctx: Context): List<String> = file(ctx).let { if (it.exists()) it.readLines() else emptyList() }

    @Synchronized fun clear(ctx: Context) { file(ctx).delete() }
}
