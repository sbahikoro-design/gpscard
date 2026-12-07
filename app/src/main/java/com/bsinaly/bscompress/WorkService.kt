package com.bsinaly.bscompress

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.io.File
import kotlin.concurrent.thread

enum class State { ATTENTE, ENCOURS, FINI, ERREUR }

class Job(val uri: Uri) {
    @Volatile var info: Info? = null
    @Volatile var state = State.ATTENTE
    @Volatile var progress = 0
    @Volatile var note = ""
    @Volatile var startedAt = 0L
    @Volatile var results: List<Uri> = emptyList()
    @Volatile var outSize = 0L
}

/** File de travail partagée par l'écran et le service (modifiée sur le fil principal uniquement). */
object Jobs {
    val list = mutableListOf<Job>()
    var settings = Settings(Engine.QUALITE, 390, true)
    var running = false
}

class WorkService : Service() {
    private val ui = Handler(Looper.getMainLooper())
    private var run: Engine.Run? = null
    private var current: Job? = null
    private var wake: PowerManager.WakeLock? = null
    @Volatile private var stopped = false
    private var lastShown = -1

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == STOP) { cancelAll(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("travail", "Compression en cours", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("fini", "Compression terminée", NotificationManager.IMPORTANCE_DEFAULT))
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, notif("Préparation…", 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(1, notif("Préparation…", 0))
        if (!Jobs.running) {
            Jobs.running = true
            wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bscompress:travail").apply { acquire(10 * 3600_000L) }
            File(dir(), ".").listFiles()?.forEach { it.delete() }
            next()
        }
        return START_NOT_STICKY
    }

    private fun dir() = File(externalCacheDir ?: cacheDir, "tmp").apply { mkdirs() }

    private fun notif(text: String, p: Int): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, WorkService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "travail").setSmallIcon(R.drawable.ic_stat).setContentTitle("BS COMPRESS")
            .setContentText(text).setProgress(100, p, p == 0).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Arrêter", stop).build()).build()
    }

    private fun next() {
        if (stopped) return
        val j = Jobs.list.firstOrNull { it.state == State.ATTENTE }
        if (j == null) { finish(); return }
        current = j
        j.state = State.ENCOURS; j.progress = 0; j.note = ""; j.startedAt = System.currentTimeMillis()
        val known = j.info
        if (known != null) go(j, known) else thread {
            val inf = try { Engine.probe(this, j.uri) } catch (_: Exception) { null }
            ui.post { if (!stopped) { j.info = inf; if (inf == null) fail(j, "Fichier inaccessible : choisissez-le à nouveau.") else go(j, inf) } }
        }
    }

    private fun go(j: Job, inf: Info) {
        val s = Jobs.settings
        if (!inf.video) {
            thread {
                try {
                    val (uris, total) = Store.zipSplit(this, j.uri, inf, s.limitMo * 1_000_000L, { stopped }) { p -> ui.post { prog(j, p, "") } }
                    ui.post { j.results = uris; j.outSize = total; ok(j, if (uris.size > 1) "Découpé en ${uris.size} morceaux" else "Compressé en ZIP") }
                } catch (_: InterruptedException) {
                } catch (e: Exception) { ui.post { fail(j, e.message ?: "Erreur") } }
            }
            return
        }
        val need = Engine.plan(inf, s).estimate * 2 + 50_000_000
        if (dir().usableSpace < need) { fail(j, "Espace insuffisant : libérez environ ${Fmt.size(need - dir().usableSpace)}."); return }
        val out = File(dir(), "travail.mp4")
        run = Engine.Run(this, j.uri, inf, s, out, { p, n -> prog(j, p, n) }) { err ->
            run = null
            if (err != null) fail(j, err) else {
                prog(j, 100, "Enregistrement…")
                val size = out.length()
                thread {
                    try {
                        val u = Store.saveVideo(this, out, inf.name.substringBeforeLast('.') + "_leger.mp4")
                        out.delete()
                        ui.post { j.results = listOfNotNull(u); j.outSize = size; ok(j, "") }
                    } catch (e: Exception) { out.delete(); ui.post { fail(j, e.message ?: "Enregistrement impossible") } }
                }
            }
        }.also { it.start() }
    }

    private fun prog(j: Job, p: Int, note: String) {
        if (stopped) return
        j.progress = p; j.note = note
        if (p != lastShown) { lastShown = p; getSystemService(NotificationManager::class.java).notify(1, notif("$p %  ${j.info?.name ?: ""}", p)) }
    }

    private fun ok(j: Job, note: String) { if (j.state != State.ENCOURS) return; j.state = State.FINI; j.note = note; next() }
    private fun fail(j: Job, m: String) { if (j.state != State.ENCOURS) return; j.state = State.ERREUR; j.note = m; next() }

    private fun cancelAll() {
        stopped = true
        run?.cancel(); run = null
        current?.let { if (it.state == State.ENCOURS) { it.state = State.ERREUR; it.note = "Arrêté" } }
        close()
    }

    private fun finish() {
        val n = Jobs.list.count { it.state == State.FINI }
        close()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        getSystemService(NotificationManager::class.java).notify(2, Notification.Builder(this, "fini").setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("BS COMPRESS : terminé").setContentText("$n fichier(s) prêt(s) à partager").setContentIntent(open).setAutoCancel(true).build())
    }

    private fun close() {
        Jobs.running = false
        wake?.let { if (it.isHeld) it.release() }; wake = null
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    override fun onDestroy() { if (Jobs.running) cancelAll(); super.onDestroy() }

    companion object {
        const val STOP = "stop"
        fun start(c: Context, uris: List<Uri>) {
            val i = Intent(c, WorkService::class.java)
            // Garde l'accès aux fichiers partagés même si l'écran est fermé
            val content = uris.filter { it.scheme == "content" }
            if (content.isNotEmpty()) {
                i.clipData = ClipData.newRawUri("", content[0]).apply { content.drop(1).forEach { addItem(ClipData.Item(it)) } }
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            c.startForegroundService(i)
        }
        fun stop(c: Context) { c.startService(Intent(c, WorkService::class.java).setAction(STOP)) }
    }
}

object Fmt {
    fun size(b: Long): String = when {
        b < 0 -> "?"
        b >= 1_000_000_000 -> "%.2f Go".format(b / 1e9)
        b >= 10_000_000 -> "%.0f Mo".format(b / 1e6)
        b >= 1_000_000 -> "%.1f Mo".format(b / 1e6)
        else -> "%d Ko".format(b / 1000)
    }
    fun time(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d h %02d min".format(s / 3600, s / 60 % 60) else if (s >= 60) "%d min %02d s".format(s / 60, s % 60) else "$s s" }
}
