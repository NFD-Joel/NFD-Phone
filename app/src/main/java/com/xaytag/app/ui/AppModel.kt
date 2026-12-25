package com.xaytag.app.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel

class Message(val text: String, val action: String = "Undo", val undo: (() -> Unit)? = null)

class Entry(val id: String, val title: String, val color: String)

/** Beispiel für eine neue App. Zeigt das Muster: Zustand hier, Rückgängig zu jeder Änderung, Einstellungen in prefs. */
class AppModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var accents by mutableStateOf(prefs.getBoolean("accents", true))
        private set
    var settings by mutableStateOf(false)
    var message by mutableStateOf<Message?>(null)
    var selected by mutableStateOf<Set<String>>(emptySet())
    var entries by mutableStateOf(listOf("First entry" to "teal", "Second entry" to "orange", "Third entry" to "violet", "Fourth entry" to "").mapIndexed { i, (t, c) -> Entry("$i", t, c) })
        private set

    fun showAccents(on: Boolean) { accents = on; prefs.edit().putBoolean("accents", on).apply() }

    fun tap(e: Entry) { if (selected.isEmpty()) message = Message(e.title) else selected = if (e.id in selected) selected - e.id else selected + e.id }

    fun delete() = change("Deleted") { l -> l.filter { it.id !in selected } }
    fun add() = change("Saved") { it + Entry(java.util.UUID.randomUUID().toString(), "New entry", "") }

    private fun change(text: String, work: (List<Entry>) -> List<Entry>) {
        val before = entries
        entries = work(before)
        selected = emptySet()
        message = Message(text) { entries = before }
    }
}
