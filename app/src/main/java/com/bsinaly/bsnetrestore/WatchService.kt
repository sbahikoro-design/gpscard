package com.bsinaly.bsnetrestore

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Veille réseau en arrière-plan : continue de cartographier le signal pendant les trajets
 * et sonne dès que le réseau ou Internet revient après une coupure.
 */
class WatchService : Service() {

    companion object {
        const val ACT_START = "start"
        const val ACT_STOP = "stop"
        private const val CH_RUN = "bsnr_run"
        private const val CH_BACK = "bsnr_back"
        private const val NID = 51
        private const val NID_BACK = 52
        @Volatile var running = false

        fun start(ctx: Context) {
            val i = Intent(ctx, WatchService::class.java).setAction(ACT_START)
            ctx.startForegroundService(i)
        }
        fun stop(ctx: Context) { ctx.startService(Intent(ctx, WatchService::class.java).setAction(ACT_STOP)) }
    }

    private val h = Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock? = null
    private var started = false

    private val refresh = object : Runnable {
        override fun run() {
            if (!started) return
            try { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NID, runNotif()) } catch (_: Exception) {}
            h.postDelayed(this, 5000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() { super.onCreate(); channels() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACT_STOP) { shutdown(); return START_NOT_STICKY }
        begin()
        return START_STICKY
    }

    @SuppressLint("WakelockTimeout")
    private fun begin() {
        if (started) return
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NID, runNotif(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(NID, runNotif())
        } catch (e: Exception) { stopSelf(); return }
        started = true; running = true
        Engine.acquire(this)
        Engine.armFromNow()
        Engine.onBack = { msg -> h.post { networkBack(msg) } }
        wake = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bsnr:watch").also { it.acquire() }
        h.postDelayed(refresh, 3000)
    }

    private fun shutdown() {
        if (started) {
            Engine.onBack = null
            Engine.release()
        }
        try { wake?.let { if (it.isHeld) it.release() } } catch (_: Exception) {}
        wake = null
        started = false; running = false
        h.removeCallbacks(refresh)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (started) { Engine.onBack = null; Engine.release(); try { wake?.release() } catch (_: Exception) {} }
        started = false; running = false
        h.removeCallbacks(refresh)
        super.onDestroy()
    }

    private fun networkBack(msg: String) {
        Beeper.victory()
        try {
            val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 150, 400, 150, 800), -1))
        } catch (_: Exception) {}
        val n = Notification.Builder(this, CH_BACK)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("📶 $msg")
            .setContentText("Envoyez vos messages maintenant, avant une nouvelle coupure.")
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        try { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NID_BACK, n) } catch (_: Exception) {}
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun runNotif(): Notification {
        val sig = if (Engine.fresh()) "${Engine.gen} · ${Engine.dbm} dBm · ${Engine.label(Engine.pct)}" else "Aucun signal mobile"
        val net = if (Engine.internet) "Internet OK (${Engine.transport})" else "Hors ligne — alarme au retour du réseau"
        val stop = PendingIntent.getService(this, 1, Intent(this, WatchService::class.java).setAction(ACT_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CH_RUN)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("BS NETWORK RESTORE — veille active")
            .setContentText("$sig • $net")
            .setStyle(Notification.BigTextStyle().bigText("$sig\n$net\nRelevés sur la carte : ${Engine.samples.size}"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(Notification.Action.Builder(null, "Arrêter", stop).build())
            .build()
    }

    private fun channels() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CH_RUN, "Veille réseau", NotificationManager.IMPORTANCE_LOW))
        val back = NotificationChannel(CH_BACK, "Retour du réseau", NotificationManager.IMPORTANCE_HIGH)
        back.enableVibration(true)
        back.setSound(android.provider.Settings.System.DEFAULT_NOTIFICATION_URI,
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        nm.createNotificationChannel(back)
    }
}
