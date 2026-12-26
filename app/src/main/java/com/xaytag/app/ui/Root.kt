package com.xaytag.app.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.xaytag.app.CallActivity
import com.xaytag.app.R
import com.xaytag.app.call.Hub

@Composable
fun Root(model: PhoneModel) {
    val snack = remember { SnackbarHostState() }
    val message = model.message
    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        val result = snack.showSnackbar(message.text, message.action.takeIf { message.undo != null }, duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) message.undo?.invoke()
        if (model.message === message) model.message = null
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            Column {
                Running()
                // Der Streifen reicht schon unter die Statusleiste, dann darf der Kopf nicht noch einmal Platz lassen.
                Box(Modifier.weight(1f).then(if (Hub.front?.over == false) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) {
                    if (model.needsSetup) SetupScreen(model) else when (val s = model.screen) {
                        null -> Home(model)
                        is Screen.Contact -> ContactScreen(model, s)
                        is Screen.Number -> NumberScreen(model, s.number)
                        is Screen.Edit -> EditScreen(model, s)
                        is Screen.AddTo -> AddToScreen(model, s)
                        Screen.Search -> SearchScreen(model)
                        Screen.Blocking -> BlockingScreen(model)
                        Screen.Replies -> RepliesScreen(model)
                        Screen.Trash -> TrashScreen(model)
                        Screen.Settings -> SettingsScreen(model)
                    }
                }
            }
        }
        BackHandler(!model.needsSetup && (model.selected.isNotEmpty() || model.stack.isNotEmpty() && model.screen !is Screen.Edit)) { if (model.selected.isNotEmpty()) model.selected = emptySet() else model.back() }
        model.busy?.let { Row(Modifier.align(Alignment.Center).background(MaterialTheme.colorScheme.inverseSurface, MaterialTheme.shapes.large).padding(20.dp, 14.dp)) { Text(it, color = MaterialTheme.colorScheme.inverseOnSurface) } }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 76.dp))
    }
    val context = LocalContext.current
    model.choose?.let { (p, work) -> Choice(p.heading, p.phones.map { it.value to "${model.store.pretty(it.value)}, ${it.label}" }, null, { model.choose = null }, work) }
    model.remindFor?.let { n -> Choice("Remind me to call back", remindTimes(context), null, { model.remindFor = null }) { model.remind(n, it) } }
    model.importing?.let { u -> ConfirmDialog("Add these contacts?", "Contacts you already have stay as they are.", "Add", onDismiss = { model.importing = null }) { model.importFile(u) } }
}

/** Solange telefoniert wird, führt ein Streifen oben zurück ins Gespräch. */
@Composable
private fun Running() {
    val c = Hub.front?.takeIf { !it.over } ?: return
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer).clickable { context.startActivity(Intent(context, CallActivity::class.java)) }.statusBarsPadding().padding(20.dp, 12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.call), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(if (c.ringing) "Incoming call" else "Back to the call", Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun Home(model: PhoneModel) = Column(Modifier.fillMaxSize()) {
    Box(Modifier.weight(1f)) {
        when (model.tab) {
            Tab.RECENTS -> RecentsView(model)
            Tab.CONTACTS -> ContactsView(model)
            Tab.KEYPAD -> KeypadView(model)
            Tab.RECORDINGS -> RecordingsView(model)
        }
    }
    // Beide Leisten sind gleich hoch, damit beim Auswählen nichts verrutscht.
    if (model.selected.isEmpty()) Actions {
        Tab.entries.forEach { t -> Action(t.icon, t.label, if (t == model.tab) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, t == model.tab) { model.show(t) } }
    }
}

/** Kopf jeder Hauptansicht. */
@Composable
fun MainHeader(model: PhoneModel, title: String, sub: String) = Header(title, sub) {
    IconButton({ model.open(Screen.Search) }) { Icon(painterResource(R.drawable.search), "Search") }
    IconButton({ model.open(Screen.Settings) }) { Icon(painterResource(R.drawable.settings), "Settings") }
}

/** Links in der Leiste: wie viele gewählt sind, antippen hebt die Auswahl auf. */
@Composable
fun RowScope.Selected(model: PhoneModel) = Action(R.drawable.close, "${model.selected.size} selected", MaterialTheme.colorScheme.primary) { model.selected = emptySet() }
