package app.filmcatalog

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

// Виджет «Продолжить просмотр»
class ContinueWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Lang.load(context)
        val list = Store.load(context).filter { it.status == "watching" }.sortedByDescending { it.added }.take(4)
        val text = if (list.isEmpty()) "Пока ничего не смотрите"
        else list.joinToString("\n") { i ->
            val name = if (i.title.length > 28) i.title.take(27) + "…" else i.title
            if (i.type == "movie") name else name + tr(" · серия ") + i.progress + (i.episodes?.let { "/$it" } ?: "")
        }
        val views = RemoteViews(context.packageName, R.layout.widget_continue)
        views.setTextViewText(R.id.widget_title, tr("Продолжить просмотр"))
        views.setTextViewText(R.id.widget_list, tr(text))
        views.setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        )
        manager.updateAppWidget(ids, views)
    }

    companion object {
        fun refresh(c: Context) {
            try {
                val m = AppWidgetManager.getInstance(c)
                val ids = m.getAppWidgetIds(ComponentName(c, ContinueWidget::class.java))
                if (ids.isNotEmpty()) ContinueWidget().onUpdate(c, m, ids)
            } catch (e: Exception) {
            }
        }
    }
}
