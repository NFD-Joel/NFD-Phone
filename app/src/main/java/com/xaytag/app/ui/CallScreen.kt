package com.xaytag.app.ui

import android.telecom.CallAudioState
import android.telecom.TelecomManager
import android.telecom.PhoneAccountHandle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xaytag.app.App
import com.xaytag.app.R
import com.xaytag.app.call.CallService
import com.xaytag.app.call.Hub
import com.xaytag.app.call.LiveCall
import com.xaytag.app.core.numberKey
import com.xaytag.app.core.talkTime
import com.xaytag.app.core.roughTime
import kotlinx.coroutines.delay

private val Red = Color(0xFFC4483D)

@Composable
private fun RowScope.Control(icon: Int, name: String, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val c = if (on) colors.onPrimaryContainer else if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.35f)
    Column(
        Modifier.weight(1f).height(78.dp).clip(RoundedCornerShape(22.dp)).background(if (on) colors.primaryContainer else colors.surfaceContainerLow).clickable(enabled, onClick = onClick).semantics { selected = on }.padding(horizontal = 4.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, tint = c)
        Text(name, Modifier.padding(top = 4.dp), color = c, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RowScope.Wide(icon: Int, name: String, color: Color, onClick: () -> Unit) = Row(
    Modifier.weight(1f).height(72.dp).clip(RoundedCornerShape(24.dp)).background(color).clickable(onClick = onClick), Arrangement.Center, Alignment.CenterVertically,
) {
    Icon(painterResource(icon), null, tint = Color.White)
    Text(name, Modifier.padding(start = 12.dp), color = Color.White, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Who(app: App, name: String, sub: String, photo: String?, known: Boolean, status: String?, small: Boolean) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Face(name, photo, app.unlocked && app.store.accents, if (small) 64 else 112, known)
    Text(name, Modifier.padding(top = if (small) 10.dp else 22.dp), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (sub.isNotEmpty()) Text(sub, Modifier.padding(top = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    if (status != null) Text(status, Modifier.padding(top = 12.dp), fontSize = 20.sp, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
}

private fun sub(app: App, c: LiveCall): String {
    if (c.conference || c.number.isBlank()) return ""
    val p = c.person ?: return ""
    val label = p.phones.firstOrNull { numberKey(it.value) == numberKey(c.number) }?.label
    return listOfNotNull(app.store.pretty(c.number), label).joinToString(", ")
}

@Composable
private fun status(c: LiveCall): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(c.talking) { while (c.talking) { now = System.currentTimeMillis(); delay(500) } }
    return when {
        c.talking && c.since > 0 -> talkTime(((now - c.since) / 1000).coerceAtLeast(0))
        c.talking -> "In call"
        c.held -> "On hold"
        c.over -> c.reason
        c.choosing -> "Choose a SIM card"
        c.ringing -> "Incoming call"
        else -> "Calling…"
    }
}

/** Der ganze Anrufbildschirm. */
@Composable
fun CallScreen(app: App, onAddCall: () -> Unit, onContact: (LiveCall) -> Unit) {
    val c = Hub.front
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            val end = Hub.ended
            when {
                c == null -> if (end != null) Box(Modifier.fillMaxSize().padding(16.dp, 56.dp)) {
                    val name = end.person?.heading ?: if (end.number.isBlank()) "Hidden number" else if (app.unlocked) app.store.pretty(end.number) else end.number
                    Who(app, name, "", end.person?.photo, end.person != null, end.reason, false)
                }
                c.ringing -> Incoming(app, c)
                else -> Ongoing(app, c, onAddCall, onContact)
            }
        }
    }
}

@Composable
private fun Incoming(app: App, c: LiveCall) {
    val context = LocalContext.current
    var reply by remember(c) { mutableStateOf(false) }
    var write by remember(c) { mutableStateOf(false) }
    var remind by remember(c) { mutableStateOf(false) }
    val other = Hub.second
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val small = maxHeight < 560.dp
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(if (small) 8.dp else 56.dp))
                Who(app, CallService.title(app, c), sub(app, c), c.person?.photo, c.person != null, if (c.silent) "Silenced" else "Incoming call", small)
                if (app.unlocked && c.number.isNotBlank()) {
                    // Der klingelnde Anruf steht noch nicht in der Liste.
                    val last = remember(app.store.calls, c.number) { app.store.callsWith(c.number).firstOrNull() }
                    Spacer(Modifier.height(20.dp))
                    if (last != null) Card { Line(callIcon(last.type), "Last call", dayTime(context, last.time) + if (last.seconds > 0) ", ${roughTime(last.seconds)}" else "") }
                    else if (c.person == null && app.store.calls != null) Card { Line(R.drawable.person, "First call from this number", "Not in your contacts") }
                }
                if (other != null) Text("${CallService.title(app, other)} is put on hold when you answer", Modifier.fillMaxWidth().padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            }
            if (c.number.isNotBlank() && app.unlocked) Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
                Control(R.drawable.bell, "Remind me") { remind = true }
                Control(R.drawable.message, "Reply", enabled = c.canReply) { reply = true }
            }
            Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(10.dp)) {
                Wide(R.drawable.hangup, "Decline", Red) { c.decline() }
                Wide(R.drawable.call, "Answer", MaterialTheme.colorScheme.primaryContainer) { c.answer() }
            }
        }
    }
    if (remind) Choice("Decline and remind me", remindTimes(context), null, { remind = false }) { app.store.remind(c.number, it); c.decline() }
    if (reply) Choice("Decline and send", app.store.replies.map { it to it } + ("" to "Write a message…"), null, { reply = false }) { if (it.isEmpty()) write = true else c.decline(it) }
    if (write) NameDialog("Decline and send", "", "Send", onDismiss = { write = false }) { c.decline(it) }
}

@Composable
private fun Ongoing(app: App, c: LiveCall, onAddCall: () -> Unit, onContact: (LiveCall) -> Unit) {
    val context = LocalContext.current
    var keypad by remember(c) { mutableStateOf(false) }
    var routes by remember { mutableStateOf(false) }
    var pressed by remember { mutableLongStateOf(0L) }
    val other = Hub.second
    androidx.activity.compose.BackHandler(keypad) { keypad = false }
    if (c.choosing) ChooseSim(c)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val small = maxHeight < 620.dp || keypad
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            if (other != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable { other.hold(false) }.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(CallService.title(app, other), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Soft(status(other)) }
                Icon(painterResource(R.drawable.swap), "Swap calls", tint = MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.Top) {
                Spacer(Modifier.height(if (small) 12.dp else 56.dp))
                Who(app, CallService.title(app, c), sub(app, c), c.person?.photo, c.person != null || c.conference, status(c), small)
            }
            if (keypad) {
                Text(c.typed.takeLast(24), Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { contentDescription = "Typed ${c.typed}" }, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                Pads(if (this@BoxWithConstraints.maxHeight < 620.dp) 40 else 58, onLong = { true }, onDown = { pressed = System.currentTimeMillis(); c.tone(it) }, onUp = c::toneEnd) {
                    // Die Vorlesefunktion klickt, ohne zu drücken.
                    if (System.currentTimeMillis() - pressed > 2000) { c.tone(it); c.toneEnd() }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(10.dp)) {
                    Control(R.drawable.keypad, "Hide keypad", true) { keypad = false }
                    Row(Modifier.weight(2f)) { Wide(R.drawable.hangup, "End call", Red) { c.hangUp() } }
                }
            } else {
                Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
                    Control(R.drawable.mute, "Mute", Hub.muted) { Hub.mute(!Hub.muted) }
                    val sets = Hub.headsets
                    val name = when (Hub.route) { CallAudioState.ROUTE_BLUETOOTH -> runCatching { Hub.audio?.activeBluetoothDevice?.alias }.getOrNull() ?: "Bluetooth"; CallAudioState.ROUTE_WIRED_HEADSET -> if (sets.isEmpty()) "Speaker" else "Headset"; else -> if (sets.isEmpty() || Hub.route == CallAudioState.ROUTE_SPEAKER) "Speaker" else "Sound" }
                    Control(R.drawable.speaker, name, Hub.route == CallAudioState.ROUTE_SPEAKER || Hub.route == CallAudioState.ROUTE_BLUETOOTH) {
                        if (sets.isNotEmpty()) routes = true else Hub.route(if (Hub.route == CallAudioState.ROUTE_SPEAKER) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_SPEAKER)
                    }
                    Control(R.drawable.keypad, "Keypad", enabled = c.talking || !c.incoming) { keypad = true }
                }
                Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
                    Control(R.drawable.pause, if (c.held) "Resume" else "Hold", c.held, c.held || c.canHold && c.talking) { c.hold(!c.held) }
                    if (c.canMerge(other) && other != null) Control(R.drawable.merge, "Merge") { c.merge(other) }
                    else if (other != null) Control(R.drawable.swap, "Swap") { other.hold(false) }
                    else Control(R.drawable.plus, "Add call", enabled = c.talking || c.held) { onAddCall() }
                    Control(R.drawable.person, "Contact", enabled = app.unlocked && c.number.isNotBlank() && !c.conference) { onContact(c) }
                }
                Row(Modifier.padding(bottom = 12.dp)) { Wide(R.drawable.hangup, "End call", Red) { c.hangUp() } }
            }
        }
    }
    if (routes) {
        val mask = Hub.audio?.supportedRouteMask ?: 0
        val list = buildList<Pair<Any, String>> {
            Hub.headsets.forEach { add(it to (runCatching { it.alias }.getOrNull() ?: "Bluetooth")) }
            if (mask and CallAudioState.ROUTE_WIRED_HEADSET != 0) add(CallAudioState.ROUTE_WIRED_HEADSET to "Headset")
            if (mask and CallAudioState.ROUTE_EARPIECE != 0) add(CallAudioState.ROUTE_EARPIECE to "Phone")
            add(CallAudioState.ROUTE_SPEAKER to "Speaker")
        }
        val now: Any = if (Hub.route == CallAudioState.ROUTE_BLUETOOTH) Hub.audio?.activeBluetoothDevice ?: Hub.route else Hub.route
        Choice("Sound", list, now, { routes = false }) { if (it is android.bluetooth.BluetoothDevice) Hub.headset(it) else Hub.route(it as Int) }
    }
    c.waitingTones?.let { t ->
        fun send(yes: Boolean) { c.waitingTones = null; c.call.postDialContinue(yes) }
        AlertDialog({ send(false) }, title = { Text("Send these digits?") }, text = { Text(t) }, confirmButton = { TextButton({ send(true) }) { Text("Send") } }, dismissButton = { TextButton({ send(false) }) { Text("Cancel") } })
    }
}

/** Bei zwei SIM-Karten, wenn in Android keine feste eingestellt ist. */
@Composable
private fun ChooseSim(c: LiveCall) {
    val context = LocalContext.current
    val list = remember(c) {
        val telecom = context.getSystemService(TelecomManager::class.java)
        runCatching { telecom.callCapablePhoneAccounts.map { h -> h to (telecom.getPhoneAccount(h)?.label?.toString()?.ifBlank { null } ?: "SIM ${h.id}") } }.getOrDefault(emptyList<Pair<PhoneAccountHandle, String>>())
    }
    if (list.isNotEmpty()) AlertDialog({ c.hangUp() }, title = { Text("Call with") }, text = { Column { list.forEach { (h, name) -> Line(R.drawable.sim, name, onClick = { c.use(h) }) } } }, confirmButton = {}, dismissButton = { TextButton({ c.hangUp() }) { Text("Cancel") } })
}
