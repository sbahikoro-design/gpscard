package com.bsinaly.bsbtremote

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** Garde la liaison Bluetooth active écran éteint. */
class KeepAlive : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        Hid.init(this)
        if (i?.action == "stop") { Hid.stop(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("bt", "Liaison Bluetooth", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, KeepAlive::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "bt").setSmallIcon(R.drawable.ic_game).setContentTitle("BS BT REMOTE")
            .setContentText("Télécommande et manette prêtes").setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Arrêter", stop).build()).setOngoing(true).build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) else startForeground(1, n)
        } catch (_: Exception) { stopSelf(); return START_NOT_STICKY }
        Hid.start()
        return START_NOT_STICKY
    }
}
