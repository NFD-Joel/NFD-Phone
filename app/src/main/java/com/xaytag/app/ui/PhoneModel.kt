package com.xaytag.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xaytag.app.App
import com.xaytag.app.R
import com.xaytag.app.call.Dial
import com.xaytag.app.core.*
import com.xaytag.app.data.Callback
import kotlinx.coroutines.launch

enum class Tab(val id: String, val label: String, val icon: Int) {
    RECENTS("recents", "Recents", R.drawable.recents), CONTACTS("contacts", "Contacts", R.drawable.person), KEYPAD("keypad", "Keypad", R.drawable.keypad), RECORDINGS("recordings", "Recordings", R.drawable.recording)
}

sealed interface Screen {
    data class Contact(val id: Long, val key: String) : Screen
    /** Eine Nummer ohne Kontakt. Leer heißt unterdrückt. */
    data class Number(val number: String) : Screen
    class Edit(val old: Person?, val first: Person) : Screen {
        var draft by mutableStateOf(first)
        /** null: unverändert, leer: entfernt. */
        var photo by mutableStateOf<ByteArray?>(null)
        var picture by mutableStateOf<Uri?>(null)
        var saving by mutableStateOf(false)
        val changed: Boolean get() = draft != first || photo != null
    }
    /** Nummer oder Mail zu einem vorhandenen Kontakt dazu. */
    data class AddTo(val extra: Person) : Screen
    data object Search : Screen
    data object Blocking : Screen
    data object Replies : Screen
    data object Trash : Screen
    data object Settings : Screen
}

class Message(val text: String, val action: String = "Undo", val undo: (() -> Unit)? = null)

class PhoneModel(app: Application) : AndroidViewModel(app) {
    private val app = app as App
    val store = this.app.store
    val player = Player(app)
    var tab by mutableStateOf(Tab.entries.firstOrNull { it.id == if (store.startView == "last") store.lastView else store.startView } ?: Tab.RECENTS); private set
    val stack = mutableStateListOf<Screen>()
    val screen: Screen? get() = stack.lastOrNull()
    var message by mutableStateOf<Message?>(null)
    /** Gruppen in Recents, Kontakte oder Aufnahmen, je nach Ansicht. */
    var selected by mutableStateOf<Set<String>>(emptySet())
    var typed by mutableStateOf("")
    var query by mutableStateOf("")
    /** Zählt hoch, wenn sich Berechtigungen geändert haben können. */
    var checked by mutableIntStateOf(0); private set
    /** Zwischen mehreren Nummern wählen. */
    var choose by mutableStateOf<Pair<Person, (String) -> Unit>?>(null)
    /** Wann ans Zurückrufen erinnern. */
    var remindFor by mutableStateOf<String?>(null)
    var importing by mutableStateOf<Uri?>(null)
    var busy by mutableStateOf<String?>(null); private set

    val isPhoneApp: Boolean get() { checked; return Dial.isPhoneApp(app) }
    val needsSetup: Boolean get() { checked; return !(isPhoneApp || store.alongside) }

    init { store.onError = { message = Message(it) } }

    fun started() {
        checked++
        // Wer später für eine Aufnahme zurückwechselt, soll nicht wieder gefragt werden.
        if (Dial.isPhoneApp(app)) store.useAlongside()
        store.refresh()
        app.reminders.plan()
    }
    fun stopped() { player.pause(); if (tab == Tab.RECENTS && stack.isEmpty()) { store.seen(); app.reminders.missed() } }

    fun show(t: Tab) {
        if (tab == Tab.RECENTS && t != tab) { store.seen(); app.reminders.missed() }
        selected = emptySet()
        if (t != tab) player.stop()
        tab = t
        store.lastView = t.id
    }

    fun open(s: Screen) { selected = emptySet(); player.stop(); stack += s }
    fun open(p: Person) = open(Screen.Contact(p.id, p.key))
    fun openNumber(number: String) = store.person(number)?.let(::open) ?: open(Screen.Number(number))
    fun back() { if (stack.isNotEmpty()) { player.stop(); if (stack.removeLastOrNull() == Screen.Search) query = "" } }

    /** Von außen, aus dem Widget oder einer Benachrichtigung. Eine angefangene Eingabe geht dabei nicht verloren. */
    fun fresh(work: () -> Unit) {
        if ((screen as? Screen.Edit)?.changed == true) { message = Message("Save or discard this contact first"); return }
        stack.clear()
        work()
    }

    // Anrufen

    fun call(number: String): Boolean {
        Dial.place(app, number)?.let { message = Message(it); return false }
        store.callbackDone(number)
        return true
    }
    fun withNumber(p: Person, work: (String) -> Unit) = when (p.phones.size) { 0 -> message = Message("${p.heading} has no phone number"); 1 -> work(p.phones[0].value); else -> choose = p to work }
    fun call(p: Person) = withNumber(p) { call(it) }

    fun send(intent: Intent, missing: String) { runCatching { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { message = Message(missing) } }
    fun write(number: String) = send(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)), "There is no app for messages")
    fun mail(address: String) = send(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", address, null)), "There is no app for mail")
    fun map(place: String) = send(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(place)}")), "There is no app for maps")
    fun copy(text: String) { app.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Number", text)); if (android.os.Build.VERSION.SDK_INT < 33) message = Message("Copied") }

    // Ändern, immer mit Rückgängig

    fun deleteCalls(groups: Collection<CallEntry>) {
        val n = groups.size
        selected = emptySet()
        store.deleteCalls(groups.map { it.id }) { rows -> message = Message(if (n == 1) "Call deleted" else "$n calls deleted") { store.restoreCalls(rows) } }
    }

    fun delete(people: List<Person>) {
        if (people.isEmpty() || busy != null) return
        selected = emptySet()
        busy = "Deleting…"
        viewModelScope.launch {
            val gone = store.delete(people)
            busy = null
            if (gone.isEmpty()) return@launch
            stack.removeAll { s -> s is Screen.Contact && people.any { it.id == s.id } }
            message = Message(if (gone.size == 1) "${gone[0].name} moved to trash" else "${gone.size} contacts moved to trash") { viewModelScope.launch { store.restore(gone) } }
        }
    }

    fun star(people: List<Person>) {
        val on = people.any { !it.starred }
        val changed = people.filter { it.starred != on }
        selected = emptySet()
        store.star(changed, on)
        message = Message(if (on) "Added to favorites" else "Removed from favorites") { store.star(changed, !on) }
    }

    fun block(numbers: List<String>) {
        val real = numbers.filter { it.isNotBlank() }.distinctBy(::numberKey)
        selected = emptySet()
        if (real.isEmpty()) { message = Message("Hidden numbers can be blocked in Settings, Blocking"); return }
        if (real.all(store::isBlocked)) { store.unblock(real); message = Message("Unblocked") { store.block(real) } } else {
            val new = real.filter { !store.isBlocked(it) }
            store.block(new)
            message = if (Dial.screens(app)) Message(if (new.size == 1) "Blocked" else "${new.size} numbers blocked") { store.unblock(new) } else Message("Saved, but blocking is off", "Turn on") { open(Screen.Blocking) }
        }
    }

    fun remind(number: String, time: Long) {
        val before = store.callbacks.firstOrNull { it.key == numberKey(number) }
        store.remind(number, time)
        message = Message("Reminder set: ${dayTime(app, time)}") { if (before != null) store.putCallback(before) else store.callbackDone(number) }
    }
    fun reminded(c: Callback) { store.callbackDone(c.number); message = Message("Done") { store.putCallback(c) } }

    // Kontakt bearbeiten

    fun new(p: Person = Person()) = open(Screen.Edit(null, p))
    fun edit(p: Person, extra: Person? = null) {
        val e = Screen.Edit(p, p)
        if (extra != null) e.draft = p.copy(phones = p.phones + extra.phones.filter { n -> p.phones.none { numberKey(it.value) == numberKey(n.value) } }, mails = p.mails + extra.mails.filter { n -> p.mails.none { it.value.equals(n.value, true) } })
        open(e)
    }

    fun save(e: Screen.Edit) {
        if (e.saving) return
        val d = e.draft.copy(phones = e.draft.phones.filter { it.value.isNotBlank() }, mails = e.draft.mails.filter { it.value.isNotBlank() }, places = e.draft.places.filter { it.value.isNotBlank() })
        if (listOf(d.first, d.last, d.company).all { it.isBlank() } && d.phones.isEmpty() && d.mails.isEmpty()) { message = Message("Add a name or a number first"); return }
        if (!e.changed && e.old != null) { back(); return }
        e.saving = true
        viewModelScope.launch {
            runCatching { store.save(e.old, d, e.photo) }.onSuccess { id ->
                stack.remove(e)
                stack.removeAll { it is Screen.AddTo || it is Screen.Number }
                val now = store.people?.firstOrNull { it.id == id }
                stack.removeAll { it is Screen.Contact && (it.id == e.old?.id || it.id == id) }
                if (now != null) stack += Screen.Contact(now.id, now.key)
                message = Message("Saved")
            }.onFailure { e.saving = false; android.util.Log.e("NFD", "Speichern", it); message = Message("This contact could not be saved") }
        }
    }

    fun share(people: List<Person>) {
        viewModelScope.launch {
            runCatching {
                val keys = people.map { it.key }.filter { it.isNotEmpty() }
                Uri.withAppendedPath(android.provider.ContactsContract.Contacts.CONTENT_MULTI_VCARD_URI, Uri.encode(keys.joinToString(":")))
            }.onSuccess { selected = emptySet(); send(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/x-vcard").putExtra(Intent.EXTRA_STREAM, it).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri("", it) }, null), "Nothing to share with") }
        }
    }

    private fun work(text: String, job: suspend () -> String) {
        if (busy != null) return
        busy = text
        viewModelScope.launch { message = Message(runCatching { job() }.getOrElse { android.util.Log.e("NFD", text, it); it.message ?: "That did not work" }); busy = null }
    }
    fun importFile(uri: Uri) = work("Importing…") { store.import(uri) }
    fun importSim() = work("Reading the SIM card…") { store.importSim() }

    /** Titel einer Aufnahme: wer es war, oder der Name, den man ihr gegeben hat. */
    val callOf: Map<Long, CallEntry> by derivedStateOf { val byId = store.calls.orEmpty().associateBy { it.id }; store.matched.flatMap { (id, l) -> l.mapNotNull { r -> byId[id]?.let { r.id to it } } }.toMap() }
    fun title(r: Recording): String = callOf[r.id]?.takeIf { "${r.id}" !in store.renamed }?.let { store.nameOf(it.number) } ?: r.name.substringBeforeLast('.')

    override fun onCleared() { player.stop(); store.onError = {} }
}
