package com.xaytag.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xaytag.app.R
import com.xaytag.app.core.*

private class Entry(val person: Person, val letter: String, val first: Boolean, val last: Boolean)

@Composable
fun ContactsView(model: PhoneModel) {
    val store = model.store
    val colors = MaterialTheme.colorScheme
    val people = store.people
    val list = remember(people, store.byLast) {
        val l = people.orEmpty().map { it to letter(it, store.byLast) }
        l.mapIndexed { i, (p, c) -> Entry(p, c, i == 0 || l[i - 1].second != c, i == l.lastIndex || l[i + 1].second != c) }
    }
    val favorites = remember(people) { people.orEmpty().filter { it.starred } }
    val state = rememberLazyListState()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { model.started() }
    val top = if (favorites.isEmpty()) 0 else 2
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            MainHeader(model, "Contacts", if (people == null) "" else "${people.size} on this phone")
            LazyColumn(
                Modifier.weight(1f).dragSelect(state, remember(list) { list.map { "${it.person.id}" } }, model.selected, { at -> state.indexAt(at)?.let { list.getOrNull(it - top)?.person?.id?.toString() } }) { model.selected = it },
                state, PaddingValues(12.dp, 0.dp, 12.dp, 92.dp),
            ) {
                if (favorites.isNotEmpty()) {
                    item("title") { SectionTitle("Favorites") }
                    item("favorites") {
                        Card(Modifier.padding(bottom = 10.dp)) {
                            Column(Modifier.padding(6.dp, 10.dp)) {
                                favorites.chunked(4).forEach { row ->
                                    Row {
                                        row.forEach { p ->
                                            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable { model.open(p) }.semantics(true) { contentDescription = "Favorite ${p.heading}" }.padding(4.dp, 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Face(p.heading, p.photo, store.accents, 60)
                                                Text(p.first.ifBlank { p.heading }, Modifier.padding(top = 5.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                }
                items(list, { it.person.id }) { e ->
                    val p = e.person
                    val key = "${p.id}"
                    val on = key in model.selected
                    Row(Modifier.padding(bottom = if (e.last) 8.dp else 0.dp)) {
                        Box(Modifier.width(34.dp).padding(start = 8.dp, top = 20.dp)) { if (e.first) Text(e.letter, color = colors.primary, style = MaterialTheme.typography.titleMedium) }
                        PersonRow(p.heading, p.photo, store.accents, true,
                            Modifier.weight(1f).part(e.first, e.last).selectable({ if (model.selected.isEmpty()) model.open(p) else model.selected = if (on) model.selected - key else model.selected + key }) { model.selected += key }.semantics { selected = on }, on,
                            sub = { Soft(p.company.takeIf { it.isNotBlank() && it != p.heading } ?: p.phones.map { it.label }.distinct().joinToString(", ").ifEmpty { if (p.mails.isNotEmpty()) "Mail" else "No number" }) },
                        ) { if (p.phones.isNotEmpty()) CallButton(p.heading) { model.call(p) } }
                    }
                }
                if (people == null && !store.mayContacts) item { Empty("No access to your contacts", "They stay in Android's contact storage. This app has no internet access.", "Allow") { ask.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)) } }
                else if (people != null && people.isEmpty()) item { Empty("No contacts yet", "Add one with the plus button, or bring them over from your SIM card or a .vcf file.", "Import") { model.open(Screen.Settings) } }
            }
            if (model.selected.isNotEmpty()) Actions {
                val chosen = people.orEmpty().filter { "${it.id}" in model.selected }
                Selected(model)
                Action(R.drawable.star, if (chosen.isNotEmpty() && chosen.all { it.starred }) "Unfavorite" else "Favorite") { model.star(chosen) }
                Action(R.drawable.share, "Share") { model.share(chosen) }
                Action(R.drawable.trash, "Delete", colors.error) { model.delete(chosen) }
            }
        }
        if (people != null && model.selected.isEmpty()) Plus("New contact", Modifier.align(Alignment.BottomEnd)) { model.new() }
    }
}

@Composable
fun Plus(name: String, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.padding(16.dp).size(60.dp).clip(RoundedCornerShape(21.dp)).background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onClick).semantics { contentDescription = name }, Alignment.Center,
) { Icon(painterResource(R.drawable.plus), null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
