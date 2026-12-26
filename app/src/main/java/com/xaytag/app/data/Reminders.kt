package com.xaytag.app.data

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import com.xaytag.app.App
import com.xaytag.app.AppActivity
import com.xaytag.app.R
import com.xaytag.app.call.ActionReceiver
import com.xaytag.app.core.CallType
import com.xaytag.app.core.group
import com.xaytag.app.ui.clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Erinnert ans Zurückrufen und zeigt verpasste Anrufe. Es ist immer nur ein Wecker gestellt. Nur vom Hauptthread benutzen. */
class Reminders(private val context: Context, private val store: Store) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val center = context.getSystemService(NotificationManager::class.java)
    private var planned: Long? = null

    init {
        center.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders to call back", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
        center.createNotificationChannel(NotificationChannel(MISSED, "Missed calls", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun plan() {
        val keys = store.callbacks.mapTo(HashSet()) { it.key }
        center.activeNotifications.filter { it.id == ID && it.tag !in keys }.forEach { center.cancel(it.tag, ID) }
        val next = store.callbacks.filter { it.time > 0 }.minOfOrNull { it.time }
        if (next == planned) return
        planned = next
        val intent = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java).setAction(CHECK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (next == null) alarms.cancel(intent)
        else if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, intent)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, intent)
    }

    /** Zeigt alles, was fällig ist, auch was ein ausgeschaltetes Handy verpasst hat. */
    fun fire() {
        val now = System.currentTimeMillis()
        val due = store.callbacks.filter { it.time in 1..now }
        due.forEach { c ->
            show(c)
            // Bleibt in der Liste stehen, bis man angerufen oder es abgehakt hat.
            store.putCallback(c.copy(time = 0))
        }
        planned = null
        plan()
    }

    private fun act(action: String, number: String) = PendingIntent.getBroadcast(context, 0, Intent(context, ActionReceiver::class.java).setAction(action).setData(Uri.fromParts("tel", number, null)), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun button(icon: Int, text: String, action: String, number: String) = Notification.Action.Builder(Icon.createWithResource(context, icon), text, act(action, number)).build()
    private fun open() = PendingIntent.getActivity(context, 0, Intent(context, AppActivity::class.java).setAction(AppActivity.RECENTS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun show(c: Callback) = post(c.key, ID, Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.bell).setContentTitle("Call back ${store.nameOf(c.number)}").setContentText(store.pretty(c.number))
        .setCategory(Notification.CATEGORY_REMINDER).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.bell).setContentTitle("Reminder to call back").build())
        .setContentIntent(open()).setAutoCancel(true).setShowWhen(true).addAction(button(R.drawable.call, "Call", ActionReceiver.CALL, c.number)).addAction(button(R.drawable.bell, "In 10 minutes", ActionReceiver.LATER, c.number)).build())

    /** Verpasste Anrufe, je Nummer eine Zeile. Verschwindet, sobald man sie in der App gesehen hat. */
    fun missed() {
        val new = store.calls.orEmpty().filter { it.new && it.type == CallType.MISSED }
        if (new.isEmpty()) { center.cancel(MISSED_ID); return }
        val groups = group(new)
        val first = groups[0].number
        val lines = groups.map { g -> store.nameOf(g.number) + (if (g.calls.size > 1) " (${g.calls.size})" else "") + ", " + clock(context, g.last.time) }
        val title = if (new.size == 1) "Missed call" else "${new.size} missed calls"
        val b = Notification.Builder(context, MISSED).setSmallIcon(R.drawable.missed).setContentTitle(title).setContentText(lines.joinToString(" · ")).setNumber(new.size)
            .setCategory(Notification.CATEGORY_MISSED_CALL).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(Notification.Builder(context, MISSED).setSmallIcon(R.drawable.missed).setContentTitle(title).build())
            .setContentIntent(open()).setAutoCancel(true).setShowWhen(true).setWhen(new[0].time).setOnlyAlertOnce(false)
        if (lines.size > 1) b.style = Notification.InboxStyle().also { s -> lines.take(6).forEach(s::addLine) }
        if (groups.map { it.number }.distinct().size == 1 && first.isNotBlank()) b.addAction(button(R.drawable.call, "Call back", ActionReceiver.CALL, first)).addAction(button(R.drawable.bell, "In 1 hour", ActionReceiver.HOUR, first))
        post(null, MISSED_ID, b.build())
    }

    private fun post(tag: String?, id: Int, n: Notification) { runCatching { center.notify(tag, id, n) } }
    fun clear(key: String) = center.cancel(key, ID)

    companion object {
        const val CHANNEL = "reminders"
        const val MISSED = "missed"
        const val ID = 2
        const val MISSED_ID = 3
        const val CHECK = "com.xaytag.app.CHECK"
    }
}

/** Arbeitet eine Meldung ab, sobald die Daten da sind. Vor dem ersten Entsperren gibt es noch keine. */
fun BroadcastReceiver.withApp(context: Context, work: suspend (App) -> Unit) {
    val app = context.applicationContext as App
    if (!app.unlocked) return
    val pending = goAsync()
    CoroutineScope(Dispatchers.Main).launch {
        try { withTimeoutOrNull(8000) { app.store.ready.await(); work(app); app.store.flush() } } finally { pending.finish() }
    }
}

/** Vom Wecker, nach einem Neustart, nach einem Update der App und wenn sich Uhr oder Zeitzone ändern. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = withApp(context) { it.reminders.fire() }
}
