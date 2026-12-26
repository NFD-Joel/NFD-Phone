package com.xaytag.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.xaytag.app.R
import com.xaytag.app.core.*
import com.xaytag.app.data.plural
import java.time.LocalDate

/** Zeile einer Liste mit Überschriften. [group] null: Überschrift. */
private class Item(val key: String, val title: String = "", val group: CallGroup? = null, val first: Boolean = false, val last: Boolean = false)

private fun items(calls: List<CallEntry>): List<Item> {
    val today = LocalDate.now()
    val out = ArrayList<Item>()
    group(calls).groupBy { dayOf(it.last.time) }.forEach { (day, l) ->
        out += Item("day $day", dayName(day, today))
        l.forEachIndexed { i, g -> out += Item(g.key, group = g, first = i == 0, last = i == l.lastIndex) }
    }
    return out
}

@Composable
fun RecentsView(model: PhoneModel) {
    val store = model.store
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val calls = store.calls
    // Seit dem Öffnen markiert, auch wenn sie inzwischen als gesehen gelten.
    val list = remember(calls, LocalDate.now()) { items(calls.orEmpty()) }
    val byKey = remember(list) { list.mapNotNull { it.group }.associateBy { it.key } }
    val state = rememberLazyListState()
    // Kommt oben etwas dazu, soll man es sehen. Wer weiter unten liest, bleibt dort.
    LaunchedEffect(list.firstOrNull { it.group != null }?.key, store.callbacks.size) { if (state.firstVisibleItemIndex < 4 && !state.isScrollInProgress && model.selected.isEmpty()) state.scrollToItem(0) }
    val missed = calls.orEmpty().count { it.new && it.missed }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { model.started() }
    Column(Modifier.fillMaxSize()) {
        MainHeader(model, "Recents", if (missed > 0) plural(missed, "missed call") else "All calls seen")
        LazyColumn(
            Modifier.weight(1f).dragSelect(state, remember(list) { list.mapNotNull { it.group?.key } }, model.selected, { at -> state.indexAt(at)?.let { n -> list.getOrNull(n - store.callbacks.size - if (store.callbacks.isEmpty()) 0 else 1)?.group?.key } }) { model.selected = it },
            state, PaddingValues(12.dp, 0.dp, 12.dp, 16.dp),
        ) {
            if (store.callbacks.isNotEmpty()) {
                item("callbacks") { SectionTitle("Call back") }
                items(store.callbacks, { "back ${it.key}" }) { c ->
                    val i = store.callbacks.indexOf(c)
                    val p = store.person(c.number)
                    PersonRow(p?.heading ?: store.pretty(c.number), p?.photo, store.accents, p != null, Modifier.part(i == 0, i == store.callbacks.lastIndex).selectable({ model.openNumber(c.number) }) {},
                        sub = { Icon(painterResource(R.drawable.bell), null, Modifier.size(16.dp), tint = colors.onSurfaceVariant); Soft(if (c.time == 0L) "Now" else dayTime(context, c.time), Modifier.padding(start = 6.dp)) },
                    ) {
                        Row {
                            IconButton({ model.reminded(c) }) { Icon(painterResource(R.drawable.check), "Done", tint = colors.onSurfaceVariant) }
                            CallButton(p?.heading ?: c.number) { model.call(c.number) }
                        }
                    }
                }
            }
            items(list, { it.key }, { it.group == null }) { i ->
                val g = i.group
                if (g == null) { SectionTitle(i.title); return@items }
                val c = g.last
                val p = store.person(c.number)
                val name = p?.heading ?: store.pretty(c.number)
                val on = i.key in model.selected
                PersonRow(name, p?.photo, store.accents, p != null,
                    Modifier.part(i.first, i.last).selectable({ if (model.selected.isEmpty()) model.openNumber(c.number) else model.selected = if (on) model.selected - i.key else model.selected + i.key }) { model.selected += i.key }.semantics { selected = on },
                    on, c.missed, g.calls.size,
                    sub = {
                        Icon(painterResource(callIcon(c.type)), callName(c), Modifier.size(16.dp), tint = if (c.missed) colors.error else colors.onSurfaceVariant)
                        Soft(clock(context, c.time) + if (c.seconds > 0) ", ${roughTime(c.seconds)}" else "", Modifier.padding(start = 6.dp))
                        if (g.calls.any { it.id in store.matched }) Icon(painterResource(R.drawable.recording), "Recorded", Modifier.padding(start = 8.dp).size(16.dp), tint = colors.primary)
                    },
                ) { if (!c.hidden) CallButton(name) { model.call(c.number) } }
            }
            if (calls == null && !store.mayCalls) item { Empty("No access to your calls", "Allow the call log to see your calls here.", "Allow") { ask.launch(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG)) } }
            else if (calls != null && calls.isEmpty()) item { Empty("No calls yet", "Your calls show up here.") }
        }
        if (model.selected.isNotEmpty()) Actions {
            val groups = model.selected.mapNotNull { byKey[it] }
            Selected(model)
            if (groups.size == 1 && !groups[0].last.hidden) Action(R.drawable.bell, "Remind me") { model.remindFor = groups[0].number; model.selected = emptySet() }
            Action(R.drawable.block, if (groups.any { !it.last.hidden } && groups.filter { !it.last.hidden }.all { store.isBlocked(it.number) }) "Unblock" else "Block") { model.block(groups.map { it.number }) }
            Action(R.drawable.trash, "Delete", colors.error) { model.deleteCalls(groups.flatMap { it.calls }) }
        }
    }
}
