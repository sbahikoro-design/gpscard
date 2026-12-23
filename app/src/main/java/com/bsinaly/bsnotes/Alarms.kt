package com.bsinaly.bsnotes

import android.app.*
import android.content.*
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Programme, fait sonner et suit les alarmes. L'interface fournit la liste ; ici tout marche même application fermée. */
object Alarms {
    const val FIRE = "sonner"; const val DONE = "fait"; const val SNOOZE = "plus10"; const val STOP = "stop"; const val MISSED = "manque"
    private const val RING = "alarme"; private const val QUIET = "manque"
    private const val RING_MS = 120_000L

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("alarmes", Context.MODE_PRIVATE)
    private fun list(c: Context, k: String) = try { JSONArray(prefs(c).getString(k, "[]")) } catch (e: Exception) { JSONArray() }
    private fun put(c: Context, k: String, a: JSONArray) = prefs(c).edit().putString(k, a.toString()).commit()
    private fun items(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }
    private fun nid(id: String) = id.hashCode()

    private fun intent(c: Context, action: String, id: String) = PendingIntent.getBroadcast(c, 0,
        Intent(c, AlarmReceiver::class.java).setAction(action).setData(Uri.fromParts("bsnotes", id, null)).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun canExact(c: Context) = Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun set(c: Context, o: JSONObject) {
        val am = c.getSystemService(AlarmManager::class.java); val pi = intent(c, FIRE, o.getString("id")); val at = o.getLong("at")
        try {
            if (canExact(c)) am.setAlarmClock(AlarmManager.AlarmClockInfo(at, PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)), pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    @Synchronized fun schedule(c: Context, json: String) {
        val am = c.getSystemService(AlarmManager::class.java)
        items(list(c, "liste")).forEach { am.cancel(intent(c, FIRE, it.getString("id"))) }
        val a = JSONArray(json); put(c, "liste", a); items(a).forEach { set(c, it) }
        items(list(c, "report")).forEach { if (it.getLong("at") > System.currentTimeMillis()) set(c, it) }
    }

    /** Après redémarrage ou changement d'heure. Une alarme manquée pendant l'arrêt est signalée. */
    @Synchronized fun rearm(c: Context) {
        val now = System.currentTimeMillis()
        for (k in listOf("liste", "report")) {
            val keep = JSONArray()
            items(list(c, k)).forEach { o ->
                if (o.getLong("at") <= now) { quiet(c, o); if (!advance(o, now)) return@forEach }
                keep.put(o); set(c, o)
            }
            put(c, k, keep)
        }
    }

    private fun advance(o: JSONObject, now: Long): Boolean {
        val r = o.optString("r"); if (r.isEmpty()) return false
        val cal = Calendar.getInstance().apply { timeInMillis = o.getLong("at") }
        while (cal.timeInMillis <= now) when (r) { "m" -> cal.add(Calendar.MONTH, 1); "s" -> cal.add(Calendar.DATE, 7); else -> cal.add(Calendar.DATE, 1) }
        o.put("at", cal.timeInMillis); return true
    }

    @Synchronized fun fire(c: Context, id: String) {
        val k = if (items(list(c, "report")).any { it.getString("id") == id }) "report" else "liste"
        val all = items(list(c, k)); val o = all.find { it.getString("id") == id } ?: return
        val keep = JSONArray(); val copy = JSONObject(o.toString())
        all.forEach { if (it !== o) keep.put(it) else if (k == "liste" && advance(it, System.currentTimeMillis())) { keep.put(it); set(c, it) } }
        put(c, k, keep); ring(c, copy)
    }

    private fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(RING) == null) nm.createNotificationChannel(NotificationChannel(RING, "Alarmes des tâches", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true); vibrationPattern = longArrayOf(0, 600, 400, 600, 400); lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        if (nm.getNotificationChannel(QUIET) == null) nm.createNotificationChannel(NotificationChannel(QUIET, "Rappels manqués", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) })
    }

    private fun base(c: Context, ch: String, o: JSONObject): NotificationCompat.Builder {
        val id = o.getString("id")
        val open = Intent(c, MainActivity::class.java).setAction("ouvrir").setData(Uri.fromParts("bsnotes", id, null)).putExtra("ouvrir", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return NotificationCompat.Builder(c, ch).setSmallIcon(R.drawable.ic_stat).setColor(0xFFE0244E.toInt())
            .setContentTitle(o.optString("t").ifEmpty { "Tâche" }).setContentText(listOf(o.optString("ev"), o.optString("n")).filter { it.isNotEmpty() }.joinToString(" · "))
            .setContentIntent(PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Terminé", intent(c, DONE, id)).addAction(0, "Dans 10 min", intent(c, SNOOZE, id))
    }

    private fun ring(c: Context, o: JSONObject) {
        channels(c); val id = o.getString("id")
        prefs(c).edit().putString("en_cours_" + nid(id), o.toString()).commit()
        val full = Intent(c, RingActivity::class.java).setData(Uri.fromParts("bsnotes", id, null)).putExtra("o", o.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val n = base(c, RING, o).setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).setOngoing(true)
            .setFullScreenIntent(PendingIntent.getActivity(c, 0, full, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE), true)
            .addAction(0, "Arrêter", intent(c, STOP, id)).setDeleteIntent(intent(c, STOP, id)).build()
        n.flags = n.flags or Notification.FLAG_INSISTENT
        notify(c, id, n)
        val am = c.getSystemService(AlarmManager::class.java); val t = System.currentTimeMillis() + RING_MS
        try { if (canExact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, intent(c, MISSED, id)) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, intent(c, MISSED, id)) } catch (e: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, intent(c, MISSED, id)) }
    }

    private fun notify(c: Context, id: String, n: Notification) = try { c.getSystemService(NotificationManager::class.java).notify(nid(id), n) } catch (e: SecurityException) { }
    private fun quiet(c: Context, o: JSONObject) { channels(c); notify(c, o.getString("id"), base(c, QUIET, o).setSubText("Rappel manqué").setAutoCancel(true).build()) }

    private fun current(c: Context, id: String) = prefs(c).getString("en_cours_" + nid(id), null)?.let { JSONObject(it) }
    private fun end(c: Context, id: String, cancel: Boolean = true) {
        prefs(c).edit().remove("en_cours_" + nid(id)).commit()
        c.getSystemService(AlarmManager::class.java).cancel(intent(c, MISSED, id))
        if (cancel) c.getSystemService(NotificationManager::class.java).cancel(nid(id))
        RingActivity.close(id)
    }

    @Synchronized fun act(c: Context, action: String, id: String) {
        val o = current(c, id) ?: items(list(c, "liste")).find { it.getString("id") == id }
        when (action) {
            FIRE -> fire(c, id)
            STOP -> end(c, id)
            MISSED -> { val p = current(c, id); end(c, id); if (p != null && !id.startsWith("test")) quiet(c, p) }
            DONE -> { end(c, id); val real = id.removePrefix("z:"); if (!real.startsWith("test")) { val d = list(c, "faits"); d.put(real); put(c, "faits", d); MainActivity.tell("done", null) } }
            SNOOZE -> {
                end(c, id); val z = o ?: JSONObject().put("t", "Rappel").put("n", "")
                z.put("id", if (id.startsWith("z:")) id else "z:$id").put("at", System.currentTimeMillis() + 600_000).put("r", "")
                val a = JSONArray(); items(list(c, "report")).forEach { if (it.getString("id") != z.getString("id")) a.put(it) }
                a.put(z); put(c, "report", a); set(c, z)
            }
        }
    }

    /** Une tâche rouverte, terminée ou supprimée dans l'application ne doit plus sonner en report. */
    @Synchronized fun takeDone(c: Context): String { val s = list(c, "faits").toString(); put(c, "faits", JSONArray()); return s }
    @Synchronized fun prune(c: Context, open: Set<String>) {
        val am = c.getSystemService(AlarmManager::class.java); val a = JSONArray()
        items(list(c, "report")).forEach { val i = it.getString("id"); if (i.startsWith("z:test") || i.removePrefix("z:") in open) a.put(it) else am.cancel(intent(c, FIRE, i)) }
        put(c, "report", a)
    }
    @Synchronized fun test(c: Context, ms: Long = 10_000) {
        val o = JSONObject().put("id", "test").put("t", "Essai de l'alarme BS Notes").put("n", "Tout fonctionne").put("at", System.currentTimeMillis() + ms).put("r", "")
        val a = JSONArray(); items(list(c, "report")).forEach { if (it.getString("id") != "test") a.put(it) }; a.put(o); put(c, "report", a); set(c, o)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { Alarms.act(c.applicationContext, i.action ?: return, i.getStringExtra("id") ?: return) }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { Alarms.rearm(c.applicationContext) }
}
