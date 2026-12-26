package com.xaytag.app.call

import android.bluetooth.BluetoothDevice
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.xaytag.app.core.Person
import com.xaytag.app.core.numberKey

/** Ein laufender Anruf, so wie ihn die Oberfläche braucht. */
@Suppress("DEPRECATION")
class LiveCall(val call: Call, private val changed: () -> Unit) : Call.Callback() {
    var state by mutableIntStateOf(call.state); private set
    var details: Call.Details by mutableStateOf(call.details); private set
    var children by mutableStateOf(call.children.size); private set
    var person by mutableStateOf<Person?>(null)
    /** Töne nach einer Pause in der Nummer, die auf ein Ja warten. */
    var waitingTones by mutableStateOf<String?>(null)
    var silent = false
    /** Was man im Gespräch getippt hat. */
    var typed by mutableStateOf("")

    val number: String get() = if (details.handlePresentation == TelecomManager.PRESENTATION_ALLOWED || details.handlePresentation == 0) details.handle?.schemeSpecificPart.orEmpty() else ""
    val voicemail: Boolean get() = details.handle?.scheme == "voicemail"
    val conference: Boolean get() = details.hasProperty(Call.Details.PROPERTY_CONFERENCE)
    val incoming: Boolean get() = details.callDirection == Call.Details.DIRECTION_INCOMING
    val ringing: Boolean get() = state == Call.STATE_RINGING || state == Call.STATE_SIMULATED_RINGING
    val held: Boolean get() = state == Call.STATE_HOLDING
    val talking: Boolean get() = state == Call.STATE_ACTIVE
    val choosing: Boolean get() = state == Call.STATE_SELECT_PHONE_ACCOUNT
    val over: Boolean get() = state == Call.STATE_DISCONNECTED || state == Call.STATE_DISCONNECTING
    val since: Long get() = details.connectTimeMillis
    fun can(capability: Int) = details.can(capability)
    val canHold get() = can(Call.Details.CAPABILITY_HOLD)
    val canReply get() = can(Call.Details.CAPABILITY_RESPOND_VIA_TEXT)

    fun answer() = call.answer(VideoProfile.STATE_AUDIO_ONLY)
    fun decline(text: String? = null) = if (ringing) call.reject(text != null, text) else call.disconnect()
    fun hangUp() = if (ringing) call.reject(false, null) else call.disconnect()
    fun hold(on: Boolean) = if (on) call.hold() else call.unhold()
    fun use(account: PhoneAccountHandle) = call.phoneAccountSelected(account, false)
    fun tone(c: Char) { typed += c; call.playDtmfTone(c) }
    fun toneEnd() = call.stopDtmfTone()

    /** Zu einer Konferenz verbinden. */
    fun merge(other: LiveCall?) { if (other != null && other.call in call.conferenceableCalls) call.conference(other.call) else call.mergeConference() }
    fun canMerge(other: LiveCall?) = can(Call.Details.CAPABILITY_MERGE_CONFERENCE) || other != null && other.call in call.conferenceableCalls

    override fun onStateChanged(call: Call, state: Int) { this.state = state; details = call.details; changed() }
    override fun onDetailsChanged(call: Call, details: Call.Details) { this.details = details; changed() }
    override fun onChildrenChanged(call: Call, children: MutableList<Call>) { this.children = children.size; changed() }
    override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: MutableList<Call>) { details = call.details; changed() }
    override fun onParentChanged(call: Call, parent: Call?) { changed() }
    override fun onPostDialWait(call: Call, remaining: String) { waitingTones = remaining }

    /** Warum der Anruf zu Ende ist. */
    val reason: String get() {
        val c = details.disconnectCause ?: return "Call ended"
        return when (c.code) {
            DisconnectCause.BUSY -> "Busy"
            DisconnectCause.LOCAL, DisconnectCause.REMOTE -> "Call ended"
            DisconnectCause.MISSED -> "Missed"
            DisconnectCause.REJECTED -> "Declined"
            DisconnectCause.CANCELED -> "Canceled"
            else -> c.description?.toString()?.ifBlank { null } ?: c.label?.toString()?.ifBlank { null } ?: "Call failed"
        }
    }
}

class Ended(val person: Person?, val number: String, val reason: String, val quick: Boolean)

/** Verbindet den Dienst mit der Oberfläche. Nur Hauptthread. */
@Suppress("DEPRECATION")
object Hub {
    val calls = mutableStateListOf<LiveCall>()
    var audio by mutableStateOf<CallAudioState?>(null)
    var service: CallService? = null
    var ended by mutableStateOf<Ended?>(null)
    /** Der Anrufbildschirm ist offen. Dann stört eine Meldung oben nur. */
    var visible = false
        set(v) { field = v; service?.update() }
    private var quiet: Pair<String, Long>? = null

    /** Teilnehmer einer Konferenz stehen nicht einzeln da. */
    val shown: List<LiveCall> get() = calls.filter { it.call.parent == null }
    val ringing: LiveCall? get() = shown.firstOrNull { it.ringing }
    val front: LiveCall? get() = shown.minByOrNull { c ->
        when {
            c.ringing -> 0
            c.over -> 5
            c.talking -> 2
            c.held -> 3
            else -> 1
        }
    }
    val second: LiveCall? get() = front.let { f -> shown.firstOrNull { it !== f && !it.over } }

    fun silenced(number: String) { quiet = numberKey(number) to System.currentTimeMillis() }
    fun isQuiet(number: String): Boolean = quiet?.let { (k, t) -> k == numberKey(number) && System.currentTimeMillis() - t < 15_000 } == true

    val muted: Boolean get() = audio?.isMuted == true
    val route: Int get() = audio?.route ?: CallAudioState.ROUTE_EARPIECE
    val headsets: List<BluetoothDevice> get() = if ((audio?.supportedRouteMask ?: 0) and CallAudioState.ROUTE_BLUETOOTH != 0) audio?.supportedBluetoothDevices?.toList().orEmpty() else emptyList()
    fun mute(on: Boolean) { service?.setMuted(on) }
    fun route(r: Int) { service?.setAudioRoute(r) }
    fun headset(d: BluetoothDevice) { service?.requestBluetoothAudio(d) }
}
