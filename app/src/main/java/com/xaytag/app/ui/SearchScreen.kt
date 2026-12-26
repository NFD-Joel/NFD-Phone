package com.xaytag.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.xaytag.app.R
import com.xaytag.app.core.*
import com.xaytag.app.data.*
import kotlinx.coroutines.launch

@Composable
fun SearchField(value: String, hint: String, modifier: Modifier = Modifier, focus: FocusRequester = remember { FocusRequester() }, onChange: (String) -> Unit) = TextField(
    value, onChange, modifier.fillMaxWidth().focusRequester(focus), placeholder = { Text(hint) }, singleLine = true, shape = RoundedCornerShape(18.dp), colors = plainField(),
    trailingIcon = { if (value.isNotEmpty()) IconButton({ onChange(""); focus.requestFocus() }) { Icon(painterResource(R.drawable.close), "Clear") } },
)

@Composable
fun SearchScreen(model: PhoneModel) {
    val store = model.store
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (model.query.isEmpty()) focus.requestFocus() }
    val people = remember(model.query, store.people) { search(store.people.orEmpty(), model.query) }
    val d = digits(model.query)
    val calls = remember(model.query, store.calls, store.people) {
        if (d.length < 3 || model.query.any { it.isLetter() }) emptyList() else store.calls.orEmpty().filter { !it.hidden && d in digits(it.number) && store.person(it.number) == null }.distinctBy { numberKey(it.number) }.take(30)
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.statusBarsPadding().padding(4.dp, 8.dp, 12.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(model::back) { Icon(painterResource(R.drawable.back), "Back") }
            SearchField(model.query, "Name, number or note", Modifier.weight(1f), focus) { model.query = it }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 24.dp)) {
            if (people.isNotEmpty()) {
                item("people") { SectionTitle("Contacts") }
                items(people, { it.id }) { p -> PersonRow(p.heading, p.photo, store.accents, true, Modifier.part(p === people.first(), p === people.last()).clickable { model.open(p) }, sub = { Soft(p.phones.firstOrNull()?.let { store.pretty(it.value) } ?: p.mails.firstOrNull()?.value ?: "No number") }) { if (p.phones.isNotEmpty()) CallButton(p.heading) { model.call(p) } } }
            }
            if (calls.isNotEmpty()) {
                item("calls") { SectionTitle("Not in your contacts") }
                items(calls, { "c${it.id}" }) { c -> PersonRow(store.pretty(c.number), null, false, false, Modifier.part(c === calls.first(), c === calls.last()).clickable { model.openNumber(c.number) }, sub = { Soft(dayTime(context, c.time)) }) { CallButton(c.number) { model.call(c.number) } } }
            }
            if (model.query.isNotBlank() && people.isEmpty() && calls.isEmpty()) item { Text("Nothing found", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
fun TrashScreen(model: PhoneModel) {
    val store = model.store
    val list = store.trash
    var picked by remember { mutableStateOf<Gone?>(null) }
    var gone by remember { mutableStateOf<Gone?>(null) }
    var empty by remember { mutableStateOf(false) }
    fun restore(l: List<Gone>) { model.viewModelScope.launch { store.restore(l) } }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Trash", if (store.trashDays > 0) "Deleted contacts, emptied after ${store.trashDays} days" else "Deleted contacts", model::back)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list.isEmpty()) item { Text("The trash is empty", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(list, { it.id }) { g ->
                val days = ((System.currentTimeMillis() - g.time) / DAY_MS).toInt()
                Card { Line(R.drawable.person, g.name, listOf(g.sub, if (days == 0) "deleted today" else "deleted ${plural(days, "day")} ago").filter { it.isNotBlank() }.joinToString(", "), onClick = { picked = g }) }
            }
        }
        if (list.isNotEmpty()) Actions {
            Action(R.drawable.restore, "Restore all") { restore(list) }
            Action(R.drawable.trash, "Empty trash", MaterialTheme.colorScheme.error) { empty = true }
        }
    }
    picked?.let { g -> Choice(g.name, listOf(true to "Restore", false to "Delete forever"), null, { picked = null }) { if (it) restore(listOf(g)) else gone = g } }
    gone?.let { g -> ConfirmDialog("Delete forever?", "\"${g.name}\" can't be restored.", "Delete", true, { gone = null }) { store.deleteForever(listOf(g)) } }
    if (empty) ConfirmDialog("Empty trash?", "${plural(list.size, "contact")} can't be restored.", "Delete", true, { empty = false }) { store.deleteForever(list) }
}
