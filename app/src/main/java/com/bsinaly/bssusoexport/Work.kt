package com.bsinaly.bssusoexport

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.app.Notification
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.Calendar
import java.util.concurrent.TimeUnit

object Notes {
    const val CH_RUN = "export_en_cours"
    const val CH_END = "export_resultat"
    const val ID_RUN = 41
    const val ID_END = 42

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_RUN, "Export en cours", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_END, "Résultat de l'export", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun open(ctx: Context) = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)

    fun running(ctx: Context, text: String): Notification {
        channels(ctx)
        return Notification.Builder(ctx, CH_RUN).setSmallIcon(R.drawable.ic_stat).setContentTitle("BS SUSO EXPORT")
            .setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open(ctx)).build()
    }

    fun result(ctx: Context, ok: Boolean, text: String) {
        channels(ctx)
        val n = Notification.Builder(ctx, CH_END).setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(if (ok) "Export SUSO terminé" else "Export SUSO : problème")
            .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true).setContentIntent(open(ctx)).build()
        try { ctx.getSystemService(NotificationManager::class.java).notify(ID_END, n) } catch (_: SecurityException) {}
    }
}

class ExportWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    private fun fg(text: String): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(Notes.ID_RUN, Notes.running(applicationContext, text), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(Notes.ID_RUN, Notes.running(applicationContext, text))

    override fun getForegroundInfo(): ForegroundInfo = fg("Export des formulaires en cours…")

    override fun doWork(): Result {
        val ctx = applicationContext
        val manual = inputData.getBoolean("manual", false)
        try { setForegroundAsync(fg("Export des formulaires en cours…")).get() } catch (e: Exception) {
            Journal.add(ctx, "Android n'a pas permis l'affichage permanent : l'export continue quand même.")
        }
        val cfg = Config.load(ctx)
        if (!cfg.ready) {
            val m = "Réglages incomplets : renseignez le serveur, l'espace, le login et le mot de passe du compte API user."
            Journal.add(ctx, m); Notes.result(ctx, false, m); return Result.failure()
        }
        Journal.add(ctx, if (manual) "Export lancé à la main." else "Export automatique de ${hhmm(cfg.hour, cfg.minute)}.")
        return try {
            val r = Exporter(ctx, cfg, { isStopped }) { run ->
                if (!isStopped) try { setForegroundAsync(fg("${run.done}/${run.tasks.size} fichiers enregistrés…")) } catch (_: Exception) {}
            }.run(manual)
            if (isStopped) return Result.success()
            Notes.result(ctx, r.failed == 0, r.message)
            Scheduler.markDone(ctx)
            Config.plain(ctx).edit().putLong("lastEnd", System.currentTimeMillis()).putString("lastMsg", r.message).putBoolean("lastOk", r.failed == 0).apply()
            Result.success()
        } catch (e: SusoError) {
            val m = e.message ?: "Erreur inconnue"
            if (e.retry && runAttemptCount < 6) {
                Journal.add(ctx, "$m (nouvel essai automatique dans quelques minutes)")
                Result.retry()
            } else {
                Journal.add(ctx, "Échec : $m"); Notes.result(ctx, false, m)
                Config.plain(ctx).edit().putLong("lastEnd", System.currentTimeMillis()).putString("lastMsg", m).putBoolean("lastOk", false).apply()
                Result.failure()
            }
        } catch (e: Exception) {
            val m = "Erreur inattendue : ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
            Journal.add(ctx, m); Notes.result(ctx, false, m)
            Result.failure()
        }
    }

    companion object {
        const val NAME = "export_suso"

        fun enqueue(ctx: Context, manual: Boolean) {
            val b = OneTimeWorkRequestBuilder<ExportWorker>()
                .setInputData(workDataOf("manual" to manual))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 3, TimeUnit.MINUTES)
            if (manual) b.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            WorkManager.getInstance(ctx).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, b.build())
        }

        fun cancel(ctx: Context) { WorkManager.getInstance(ctx).cancelUniqueWork(NAME) }

        fun active(ctx: Context): Boolean = try {
            WorkManager.getInstance(ctx).getWorkInfosForUniqueWork(NAME).get(2, TimeUnit.SECONDS)
                .any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
        } catch (_: Exception) { false }

        fun hhmm(h: Int, m: Int) = "%02d:%02d".format(h, m)
    }
}

/** Réveil quotidien à l'heure choisie (alarme précise si Android l'autorise). */
object Scheduler {
    private fun pi(ctx: Context) = PendingIntent.getBroadcast(ctx, 1, Intent(ctx, AlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun exactAllowed(ctx: Context): Boolean = Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun nextTime(h: Int, m: Int, from: Long = System.currentTimeMillis()): Long {
        val c = Calendar.getInstance().apply { timeInMillis = from; set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        if (c.timeInMillis <= from + 5_000) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    fun todayAt(h: Int, m: Int): Long = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    private fun today(): Int = Calendar.getInstance().let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) }

    fun arm(ctx: Context) {
        val cfg = Config.load(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java)
        am.cancel(pi(ctx))
        val p = Config.plain(ctx)
        if (!cfg.auto || !cfg.ready) { p.edit().putLong("next", 0).apply(); return }
        var at = nextTime(cfg.hour, cfg.minute)
        // Rattrapage : téléphone éteint à l'heure prévue aujourd'hui, export pas encore fait → dans 2 minutes.
        val due = todayAt(cfg.hour, cfg.minute)
        val now = System.currentTimeMillis()
        if (p.getInt("autoDay", 0) != today() && now > due && now - due < 6 * 3600_000L) at = now + 120_000
        if (exactAllowed(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx))
        p.edit().putLong("next", at).apply()
    }

    /** Un export réussi après l'heure prévue du jour compte comme l'export du jour (pas de rattrapage en double). */
    fun markDone(ctx: Context) {
        val cfg = Config.load(ctx)
        if (System.currentTimeMillis() >= todayAt(cfg.hour, cfg.minute)) Config.plain(ctx).edit().putInt("autoDay", today()).apply()
    }

    fun fired(ctx: Context) {
        Config.plain(ctx).edit().putInt("autoDay", today()).apply()
        if (Config.load(ctx).auto) ExportWorker.enqueue(ctx, false)
        arm(ctx)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) = Scheduler.fired(ctx)
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) = Scheduler.arm(ctx)
}
