package com.xaytag.app.data

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.xaytag.app.App
import com.xaytag.app.AppActivity
import com.xaytag.app.R
import com.xaytag.app.call.ActionReceiver
import com.xaytag.app.core.Person
import com.xaytag.app.core.faceColor
import com.xaytag.app.core.initial
import kotlinx.coroutines.*

/** Favoriten zum direkten Anrufen. Zeigt nur, was auf dem Handy liegt, und weckt es dafür nie auf. */
class FavoritesWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = withApp(context) { Widgets.draw(it) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = withApp(context) { Widgets.draw(it) }
}

object Widgets {
    private val scope = CoroutineScope(Dispatchers.Main)
    private var waiting: Job? = null

    /** Nach Änderungen. Kurz warten, damit viele auf einmal nur einmal zeichnen. */
    fun later(app: App) { waiting?.cancel(); waiting = scope.launch { delay(300); draw(app) } }

    suspend fun draw(app: App) {
        val manager = AppWidgetManager.getInstance(app) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(app, FavoritesWidget::class.java))
        if (ids.isEmpty()) return
        val people = app.store.favorites.filter { it.phones.isNotEmpty() }
        val accents = app.store.accents
        withContext(Dispatchers.Default) {
            runCatching { ids.forEach { id -> manager.updateAppWidget(id, sized(manager, id) { favorites(app, people, accents, it) }) } }.onFailure { android.util.Log.e("NFD", "Widget", it) }
        }
    }

    /** Eine Fassung für jede Größe, die das Widget gerade haben kann, meist hoch und quer. */
    private fun sized(manager: AppWidgetManager, id: Int, make: (SizeF) -> RemoteViews): RemoteViews {
        val o = manager.getAppWidgetOptions(id)
        fun n(key: String) = o.getInt(key).toFloat()
        val tall = SizeF(n(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), n(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)).takeIf { it.width > 0 && it.height > 0 } ?: SizeF(340f, 210f)
        if (Build.VERSION.SDK_INT < 31) return make(tall)
        @Suppress("DEPRECATION") val sizes = o.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty().filter { it.width > 0 && it.height > 0 }.distinct().take(4)
        return if (sizes.isEmpty()) make(tall) else RemoteViews(sizes.associateWith(make))
    }

    fun favorites(c: Context, people: List<Person>, accents: Boolean, size: SizeF): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.widget_favorites)
        val columns = (size.width / 84).toInt().coerceIn(2, 6)
        val rows = ((size.height - 53) / 76).toInt().coerceIn(1, 5)
        v.removeAllViews(R.id.rows)
        val shown = people.take(columns * rows)
        shown.chunked(columns).forEach { part ->
            val row = RemoteViews(c.packageName, R.layout.widget_row)
            row.removeAllViews(R.id.row)
            part.forEach { row.addView(R.id.row, cell(c, it, accents)) }
            // Leere Plätze, damit alle Karten gleich breit bleiben.
            if (shown.size > columns) repeat(columns - part.size) { row.addView(R.id.row, RemoteViews(c.packageName, R.layout.widget_cell).apply { setViewVisibility(R.id.cell, View.INVISIBLE) }) }
            v.addView(R.id.rows, row)
        }
        if (shown.isEmpty()) v.addView(R.id.rows, RemoteViews(c.packageName, R.layout.widget_none))
        val open = { action: String -> PendingIntent.getActivity(c, 0, Intent(c, AppActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        v.setOnClickPendingIntent(R.id.keypad, open(AppActivity.KEYPAD))
        v.setOnClickPendingIntent(android.R.id.background, open(AppActivity.CONTACTS))
        return v
    }

    private fun cell(c: Context, p: Person, accents: Boolean) = RemoteViews(c.packageName, R.layout.widget_cell).apply {
        setTextViewText(R.id.name, p.first.ifBlank { p.heading })
        setContentDescription(R.id.cell, "Call ${p.heading}")
        val photo = p.photo?.let { Photos.load(c, it, 110) }
        if (photo != null) {
            setImageViewBitmap(R.id.photo, Photos.rounded(photo, 0.32f))
            setViewVisibility(R.id.photo, View.VISIBLE)
            setViewVisibility(R.id.letter, View.INVISIBLE)
        } else {
            setTextViewText(R.id.letter, initial(p.heading))
            setInt(R.id.letter, "setBackgroundResource", when (if (accents) faceColor(p.heading) else "") {
                "yellow" -> R.drawable.face_yellow; "orange" -> R.drawable.face_orange; "red" -> R.drawable.face_red; "green" -> R.drawable.face_green; "teal" -> R.drawable.face_teal; "violet" -> R.drawable.face_violet; else -> R.drawable.face_grey
            })
        }
        setOnClickPendingIntent(R.id.cell, PendingIntent.getBroadcast(c, 0, Intent(c, ActionReceiver::class.java).setAction(ActionReceiver.CALL).setData(Uri.fromParts("tel", p.phones[0].value, null)), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }
}
