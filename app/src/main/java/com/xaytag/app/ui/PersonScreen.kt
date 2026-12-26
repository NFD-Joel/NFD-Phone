package com.xaytag.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.xaytag.app.R
import com.xaytag.app.core.*

@Composable
private fun RowScope.Big(icon: Int, name: String, main: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val c = if (main) colors.onPrimaryContainer else colors.onSurface
    Column(Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(18.dp)).background(if (main) colors.primaryContainer else colors.surfaceContainerLow).clickable(onClick = onClick), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = c)
        Text(name, Modifier.padding(top = 3.dp), color = c, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

private fun LazyListScope.calls(model: PhoneModel, list: List<CallEntry>, limit: Int, onMore: () -> Unit) {
    if (list.isEmpty()) return
    item("calls") { SectionTitle("Calls") }
    val shown = list.take(limit)
    items(shown, { it.id }) { c ->
        val context = LocalContext.current
        Column(Modifier.part(c === shown.first(), c === shown.last() && list.size <= limit).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
            Line(callIcon(c.type), dayTime(context, c.time), callName(c) + if (c.seconds > 0) ", ${roughTime(c.seconds)}" else "")
            model.store.matched[c.id]?.forEach { RecordingBar(model, it) }
        }
    }
    if (list.size > limit) item("more") { Column(Modifier.part(false, true).background(MaterialTheme.colorScheme.surfaceContainerLow)) { Line(null, "Show more", "${list.size - limit} older calls", onClick = onMore) } }
}

@Composable
fun ContactScreen(model: PhoneModel, s: Screen.Contact) {
    val store = model.store
    val colors = MaterialTheme.colorScheme
    val p = store.person(s.id, s.key)
    if (p == null) {
        // Kurz nach dem Speichern oder wenn eine andere App ihn gelöscht hat.
        Column { BackHeader("Contact", null, model::back); if (store.people != null) Empty("This contact is gone", "It was deleted or joined with another one.") }
        return
    }
    val calls = remember(p, store.calls) { store.callsWith(p) }
    var limit by remember { mutableIntStateOf(20) }
    val blocked = p.phones.isNotEmpty() && p.phones.all { store.isBlocked(it.value) }
    Column(Modifier.fillMaxSize()) {
        BackHeader(p.heading, listOfNotNull(if (p.starred) "Favorite" else null, p.company.takeIf { it.isNotBlank() && it != p.heading }, if (blocked) "Blocked" else null).joinToString(", ").ifEmpty { null }, model::back)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 16.dp)) {
            item("face") { Box(Modifier.fillMaxWidth().padding(bottom = 14.dp), Alignment.Center) { Face(p.heading, p.photo, store.accents, 92) } }
            item("buttons") {
                Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
                    if (p.phones.isNotEmpty()) {
                        Big(R.drawable.call, "Call", true) { model.call(p) }
                        Big(R.drawable.message, "Message") { model.withNumber(p, model::write) }
                    }
                    if (p.mails.isNotEmpty()) Big(R.drawable.mail, "Mail") { model.mail(p.mails[0].value) }
                    if (p.phones.isNotEmpty()) Big(R.drawable.bell, "Remind me") { model.withNumber(p) { model.remindFor = it } }
                }
            }
            item("fields") {
                Card {
                    p.phones.forEachIndexed { i, f ->
                        Line(if (i == 0) R.drawable.call else null, store.pretty(f.value), f.label, onClick = { model.call(f.value) }) {
                            IconButton({ model.copy(f.value) }) { Icon(painterResource(R.drawable.copy), "Copy ${f.value}", Modifier.size(20.dp), tint = colors.onSurfaceVariant) }
                        }
                    }
                    p.mails.forEachIndexed { i, f -> Line(if (i == 0) R.drawable.mail else null, f.value, f.label, onClick = { model.mail(f.value) }) }
                    p.places.forEachIndexed { i, f -> Line(if (i == 0) R.drawable.place else null, f.value, f.label, onClick = { model.map(f.value) }) }
                    birthText(p.birthday)?.let { Line(R.drawable.cake, it, birthNext(p.birthday)) }
                    if (p.company.isNotBlank()) Line(R.drawable.work, p.company, "Company")
                    if (p.note.isNotBlank()) Line(R.drawable.text, "Notes", p.note)
                }
            }
            calls(model, calls, limit) { limit += 100 }
        }
        Actions {
            Action(R.drawable.edit, "Edit") { model.edit(p) }
            Action(R.drawable.star, if (p.starred) "Unfavorite" else "Favorite", if (p.starred) colors.primary else colors.onSurface, p.starred) { model.star(listOf(p)) }
            Action(R.drawable.share, "Share") { model.share(listOf(p)) }
            if (p.phones.isNotEmpty()) Action(R.drawable.block, if (blocked) "Unblock" else "Block") { model.block(p.phones.map { it.value }) }
            Action(R.drawable.trash, "Delete", colors.error) { model.delete(listOf(p)) }
        }
    }
}

@Composable
fun NumberScreen(model: PhoneModel, number: String) {
    val store = model.store
    val colors = MaterialTheme.colorScheme
    // Inzwischen als Kontakt gespeichert?
    val known = store.person(number)
    LaunchedEffect(known) { if (known != null && model.screen == Screen.Number(number)) { model.stack.removeLastOrNull(); model.open(known) } }
    val calls = remember(number, store.calls) { store.callsWith(number) }
    var limit by remember { mutableIntStateOf(20) }
    val hidden = number.isBlank()
    Column(Modifier.fillMaxSize()) {
        BackHeader(store.pretty(number), if (hidden) "The caller did not show a number" else if (store.isBlocked(number)) "Not in your contacts, blocked" else "Not in your contacts", model::back)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 16.dp)) {
            item("face") { Box(Modifier.fillMaxWidth().padding(bottom = 14.dp), Alignment.Center) { Face("", null, false, 92, false) } }
            if (!hidden) item("buttons") {
                Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
                    Big(R.drawable.call, "Call", true) { model.call(number) }
                    Big(R.drawable.message, "Message") { model.write(number) }
                    Big(R.drawable.bell, "Remind me") { model.remindFor = number }
                }
            }
            calls(model, calls, limit) { limit += 100 }
        }
        Actions {
            if (!hidden) {
                Action(R.drawable.plus, "Add") { model.open(Screen.AddTo(Person(phones = listOf(Field(number))))) }
                Action(R.drawable.copy, "Copy") { model.copy(number) }
                Action(R.drawable.block, if (store.isBlocked(number)) "Unblock" else "Block") { model.block(listOf(number)) }
            } else Action(R.drawable.block, "Blocking") { model.open(Screen.Blocking) }
            if (calls.isNotEmpty()) Action(R.drawable.trash, "Delete", colors.error) { model.deleteCalls(calls); model.back() }
        }
    }
}

/** Neuer Kontakt oder zu einem vorhandenen dazu. */
@Composable
fun AddToScreen(model: PhoneModel, s: Screen.AddTo) {
    val store = model.store
    var query by remember { mutableStateOf("") }
    val list = remember(query, store.people) { if (query.isBlank()) store.people.orEmpty() else search(store.people.orEmpty(), query) }
    Column(Modifier.fillMaxSize().imePadding()) {
        BackHeader("Add to contacts", s.extra.phones.firstOrNull()?.let { store.pretty(it.value) } ?: s.extra.mails.firstOrNull()?.value, model::back)
        Card(Modifier.padding(horizontal = 12.dp)) { Line(R.drawable.plus, "New contact", onClick = { model.new(s.extra) }) }
        SearchField(query, "Or choose a contact", Modifier.padding(12.dp, 10.dp)) { query = it }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 16.dp)) {
            items(list, { it.id }) { p -> PersonRow(p.heading, p.photo, store.accents, true, Modifier.part(p === list.first(), p === list.last()).clickable { model.edit(p, s.extra) }, sub = { Soft(p.phones.firstOrNull()?.let { store.pretty(it.value) } ?: "No number") }) }
        }
    }
}
