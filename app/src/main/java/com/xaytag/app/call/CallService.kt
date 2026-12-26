package com.xaytag.app.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import com.xaytag.app.App
import com.xaytag.app.CallActivity
import com.xaytag.app.R
import com.xaytag.app.data.Contacts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Android verbindet sich hiermit, solange telefoniert wird. Klingeln und Vibrieren übernimmt das System. */
@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
class CallService : InCallService() {
    private val scope = CoroutineScope(Dispatchers.Main)
    private val center by lazy { getSystemService(NotificationManager::class.java) }
    private val near by lazy { getSystemService(PowerManager::class.java).run { if (isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "nfd:ear") else null } }
    private var shownFor: LiveCall? = null

    override fun onCreate() {
        super.onCreate()
        Hub.service = this
        // Ohne eigenen Ton: Klingeln kommt vom System.
        center.createNotificationChannel(NotificationChannel(RING, "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        center.createNotificationChannel(NotificationChannel(TALK, "Ongoing call", NotificationManager.IMPORTANCE_LOW).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        center.createNotificationChannel(NotificationChannel(QUIET, "Silenced calls and open call screen", NotificationManager.IMPORTANCE_LOW).apply { setSound(null, null) })
    }

    override fun onDestroy() {
        ear(false)
        center.cancel(ID)
        Hub.calls.clear()
        Hub.audio = null
        if (Hub.service === this) Hub.service = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        val live = LiveCall(call, ::update)
        live.silent = live.incoming && (Hub.isQuiet(live.number) || call.details.extras?.getBoolean("android.telecom.extra.SILENT_RINGING_REQUESTED") == true)
        Hub.calls += live
        Hub.ended = null
        call.registerCallback(live)
        val app = applicationContext as App
        if (app.unlocked && live.number.isNotBlank()) {
            live.person = app.store.person(live.number)
            if (live.person == null && app.store.mayContacts) scope.launch {
                live.person = withContext(Dispatchers.IO) { runCatching { Contacts(app).find(live.number) }.getOrNull() }
                update()
            }
        }
        update()
        if (!live.ringing) open()
    }

    override fun onCallRemoved(call: Call) {
        val live = Hub.calls.firstOrNull { it.call === call || it.call == call } ?: return
        call.unregisterCallback(live)
        if (Hub.shown.size == 1 && live in Hub.shown) Hub.ended = Ended(live.person, live.number, live.reason, live.incoming && live.since == 0L)
        Hub.calls -= live
        // Wen man zurückgerufen hat, der steht nicht mehr auf der Liste.
        val app = applicationContext as App
        if (app.unlocked && live.since > 0 && live.number.isNotBlank()) app.store.callbackDone(live.number)
        update()
    }

    override fun onCallAudioStateChanged(state: CallAudioState) { Hub.audio = state; update() }
    override fun onBringToForeground(keypad: Boolean) = open()
    override fun onSilenceRinger() {}

    fun open() { runCatching { startActivity(Intent(this, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { android.util.Log.e("NFD", "Anrufbildschirm", it) } }

    /** Bildschirm aus, wenn das Handy am Ohr ist. */
    private fun ear(on: Boolean) {
        val lock = near ?: return
        if (on && !lock.isHeld) lock.acquire() else if (!on && lock.isHeld) lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
    }

    fun update() {
        val c = Hub.front?.takeIf { !it.over }
        ear(c != null && !c.ringing && !c.choosing && (Hub.audio?.route ?: 0) == CallAudioState.ROUTE_EARPIECE)
        if (c == null) { center.cancel(ID); shownFor = null; return }
        val first = shownFor !== c
        shownFor = c
        runCatching { center.notify(ID, notification(c)) }.onFailure { android.util.Log.e("NFD", "Benachrichtigung", it); if (first && c.ringing) open() }
        if (first && c.ringing && !c.silent) {
            val power = getSystemService(PowerManager::class.java)
            val locked = !power.isInteractive || getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
            // Sind Benachrichtigungen aus, würde man einen Anruf sonst gar nicht sehen.
            val full = Build.VERSION.SDK_INT < 34 || center.canUseFullScreenIntent()
            if (!center.areNotificationsEnabled() || center.getNotificationChannel(RING)?.importance == NotificationManager.IMPORTANCE_NONE || locked && !full) open()
        }
    }

    private fun act(action: String) = PendingIntent.getBroadcast(this, 0, Intent(this, ActionReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun screen(action: String?) = PendingIntent.getActivity(this, 0, Intent(this, CallActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun notification(c: LiveCall): Notification {
        val app = applicationContext as App
        val name = title(app, c)
        val calm = c.silent || Hub.visible
        val b = Notification.Builder(this, if (!c.ringing) TALK else if (calm) QUIET else RING).setSmallIcon(R.drawable.call).setContentTitle(name).setCategory(Notification.CATEGORY_CALL).setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setContentIntent(screen(null)).setOnlyAlertOnce(true).setColor(getColor(R.color.widget_pill))
        if (c.ringing) {
            b.setContentText("Incoming call")
            if (!calm) b.setFullScreenIntent(screen(null), true)
            if (Build.VERSION.SDK_INT >= 31 && !calm) b.setStyle(Notification.CallStyle.forIncomingCall(android.app.Person.Builder().setName(name).setImportant(true).build(), act(ActionReceiver.DECLINE), screen(CallActivity.ANSWER)))
            else b.addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.hangup), "Decline", act(ActionReceiver.DECLINE)).build()).addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.call), "Answer", screen(CallActivity.ANSWER)).build())
        } else {
            b.setContentText(when { c.held -> "On hold"; c.talking -> "In call"; c.choosing -> "Choose a SIM card"; else -> "Calling" })
            if (c.talking && c.since > 0) b.setUsesChronometer(true).setWhen(c.since).setShowWhen(true)
            b.addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.hangup), "End call", act(ActionReceiver.HANGUP)).build())
        }
        return b.build()
    }

    companion object {
        const val RING = "ring"
        const val TALK = "talk"
        const val QUIET = "quiet"
        const val ID = 1

        fun title(app: App, c: LiveCall): String = when {
            c.conference -> "Conference" + if (c.children > 0) ", ${c.children} people" else ""
            c.voicemail -> "Voicemail"
            c.person != null -> c.person!!.heading
            c.number.isBlank() -> "Hidden number"
            else -> if (app.unlocked) app.store.pretty(c.number) else c.number
        }
    }
}
