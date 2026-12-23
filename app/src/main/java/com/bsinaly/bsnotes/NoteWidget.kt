package com.bsinaly.bsnotes

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.widget.RemoteViews

class NoteWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = draw(c, m, ids)
    companion object {
        fun refresh(c: Context) { val m = AppWidgetManager.getInstance(c) ?: return; val ids = m.getAppWidgetIds(ComponentName(c, NoteWidget::class.java)); if (ids.isNotEmpty()) draw(c, m, ids) }
        private fun draw(c: Context, m: AppWidgetManager, ids: IntArray) {
            fun go(a: String) = PendingIntent.getActivity(c, 2, Intent(c, MainActivity::class.java).setAction(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val v = RemoteViews(c.packageName, R.layout.widget)
            v.setTextViewText(R.id.w_text, Alarms.prefs(c).getString("widget", "")!!.ifEmpty { "Rien de prévu. Touchez le micro pour dicter." })
            v.setOnClickPendingIntent(R.id.w_root, go("accueil")); v.setOnClickPendingIntent(R.id.w_mic, go(MainActivity.DICTATE)); m.updateAppWidget(ids, v)
        }
    }
}
