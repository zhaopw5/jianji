package com.zpw.jianji.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.zpw.jianji.MainActivity
import com.zpw.jianji.R
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.hasContent
import kotlinx.coroutines.runBlocking

/** Read-only home-screen widget with the first pending checklist items. */
class ChecklistWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        Thread {
            try {
                val lines = readPending(context)
                val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val click = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                appWidgetIds.forEach { widgetId ->
                    val views = RemoteViews(context.packageName, R.layout.widget_checklist).apply {
                        setOnClickPendingIntent(R.id.widget_root, click)
                        val rowIds = listOf(R.id.widget_item_1, R.id.widget_item_2, R.id.widget_item_3, R.id.widget_item_4, R.id.widget_item_5)
                        rowIds.forEachIndexed { index, id ->
                            val text = lines.getOrNull(index)
                            if (text == null) {
                                setViewVisibility(id, View.GONE)
                            } else {
                                setViewVisibility(id, View.VISIBLE)
                                setTextViewText(id, text)
                            }
                        }
                        setTextViewText(R.id.widget_empty, if (lines.isEmpty()) "暂无待办" else "")
                        setViewVisibility(R.id.widget_empty, if (lines.isEmpty()) View.VISIBLE else View.GONE)
                    }
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun readPending(context: Context): List<String> {
        val db = JianjiDatabase.open(context)
        return try {
            val repo = RecordRepository(db) { LocalImages(context).file(it) }
            val entries = runBlocking { repo.list() }
            entries.asSequence()
                .filter { it.trashedAt == null && !it.locked }
                .flatMap { entry ->
                    entry.document().filterIsInstance<DocumentBlock.Checklist>().flatMap { checklist ->
                        checklist.groups.asSequence().flatMap { group ->
                            group.items.asSequence()
                                .filter { it.hasContent() && !it.completed }
                                .map { item ->
                                    val prefix = group.title.trim().takeIf { it.isNotEmpty() }?.let { "$it：" }.orEmpty()
                                    "• $prefix${item.text}"
                                }
                        }
                    }
                }
                .distinct()
                .take(5)
                .toList()
        } finally {
            db.close()
        }
    }

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, ChecklistWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            val intent = Intent(context, ChecklistWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }
    }
}
