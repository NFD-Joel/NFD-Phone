package com.xaytag.app.call

import android.Manifest
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import com.xaytag.app.App
import com.xaytag.app.core.Verdict
import com.xaytag.app.data.withApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Anrufen und alles, was man sonst am Wählfeld eingeben kann. */
object Dial {
    fun isPhoneApp(c: Context) = c.getSystemService(TelecomManager::class.java)?.defaultDialerPackage == c.packageName
    fun screens(c: Context) = isPhoneApp(c) || c.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    fun allowed(c: Context) = c.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    /** null, wenn der Anruf läuft, sonst was dem Nutzer gesagt werden muss. */
    fun place(c: Context, number: String): String? {
        val n = number.trim()
        if (n.isEmpty()) return "Type a number first"
        if (n == "*#06#") return runCatching { c.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.fold({ null }, { "Find the IMEI in Android's settings under About phone" })
        val telecom = c.getSystemService(TelecomManager::class.java) ?: return "This device can't make calls"
        try {
            if (n.startsWith("*#*#") && n.endsWith("#*#*")) {
                c.getSystemService(TelephonyManager::class.java).sendDialerSpecialCode(n.drop(4).dropLast(4))
                return null
            }
            // PIN und PUK der SIM ändern, zum Beispiel **04*.
            if (n.endsWith("#") && isPhoneApp(c) && telecom.handleMmi(n)) return null
        } catch (e: SecurityException) { return "This code only works when NFD Phone is your phone app" }
        if (!allowed(c)) return runCatching { c.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.fold({ null }, { "Allow phone calls in Android's app settings first" })
        return runCatching { telecom.placeCall(Uri.fromParts("tel", n, null), Bundle()) }.fold({ null }, { it.message ?: "The call could not be started" })
    }

    fun voicemail(c: Context): String? {
        val telecom = c.getSystemService(TelecomManager::class.java)
        return runCatching {
            if (telecom.getVoiceMailNumber(telecom.getDefaultOutgoingPhoneAccount("tel")).isNullOrBlank()) return "Your SIM has no voicemail number"
            telecom.placeCall(Uri.fromParts("voicemail", "", null), Bundle())
        }.fold({ null }, { "The voicemail can't be called" })
    }
}

/** Knöpfe in Benachrichtigungen und im Widget. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val number = intent.data?.schemeSpecificPart.orEmpty()
        when (intent.action) {
            DECLINE -> Hub.ringing?.decline()
            HANGUP -> Hub.front?.hangUp()
            CALL -> {
                Dial.place(context, number)?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show() }
                withApp(context) { it.reminders.clear(com.xaytag.app.core.numberKey(number)); it.store.callbackDone(number); it.store.seen(); it.reminders.missed() }
            }
            LATER, HOUR -> withApp(context) {
                it.reminders.clear(com.xaytag.app.core.numberKey(number))
                it.store.remind(number, System.currentTimeMillis() + if (intent.action == HOUR) 3_600_000 else 600_000)
                if (intent.action == HOUR) { it.store.seen(); it.reminders.missed() }
            }
        }
    }

    companion object {
        const val CALL = "com.xaytag.app.CALL"
        const val LATER = "com.xaytag.app.LATER"
        const val HOUR = "com.xaytag.app.HOUR"
        const val DECLINE = "com.xaytag.app.DECLINE"
        const val HANGUP = "com.xaytag.app.HANGUP"
    }
}

/** Das System meldet verpasste Anrufe. Welche es sind, liest die App selbst nach. */
class MissedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = withApp(context) { it.store.reloadCalls(); it.reminders.missed() }
}

/** Fragt vor dem Klingeln, ob ein Anruf durchkommt. Im Zweifel klingelt es. */
class ScreeningService : CallScreeningService() {
    override fun onScreenCall(details: android.telecom.Call.Details) {
        val allow = CallResponse.Builder().build()
        val app = applicationContext as App
        if (details.callDirection != android.telecom.Call.Details.DIRECTION_INCOMING || !app.unlocked) return respondToCall(details, allow)
        val number = if (details.handlePresentation == TelecomManager.PRESENTATION_ALLOWED) details.handle?.schemeSpecificPart.orEmpty() else ""
        CoroutineScope(Dispatchers.Main).launch {
            val blocked = runCatching { withTimeoutOrNull(3500) { app.store.judge(number) } }.getOrNull() == Verdict.BLOCK
            val answer = if (!blocked) allow else if (app.store.silence) CallResponse.Builder().setSilenceCall(true).build()
                else CallResponse.Builder().setDisallowCall(true).setRejectCall(true).setSkipNotification(true).build()
            if (blocked && app.store.silence) Hub.silenced(number)
            respondToCall(details, answer)
            if (blocked) app.store.countBlocked(number)
        }
    }
}
