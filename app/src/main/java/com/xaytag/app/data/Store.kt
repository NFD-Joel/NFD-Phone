package com.xaytag.app.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.BlockedNumberContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import android.telephony.PhoneNumberUtils
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.xaytag.app.call.Dial
import com.xaytag.app.core.*
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.*

const val DAY_MS = 86_400_000L
private const val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
private val BACKUP = Regex("NFD Contacts \\d{4}-\\d\\d-\\d\\d\\.vcf")
private const val KEEP = 14
val FIRST_REPLIES = listOf("I'll call you back.", "I can't talk right now.", "What's up?")

/** Kontakte, Anrufe, Aufnahmen und Einstellungen. Nur vom Hauptthread benutzen, gelesen und geschrieben wird im Hintergrund. */
class Store(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val disk = Dispatchers.IO.limitedParallelism(1)
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val db = Database(context)
    val contacts = Contacts(context)
    private val logs = CallLogs(context)
    private val list = BlockList(context)
    val files = Recordings(context)
    val ready = CompletableDeferred<Unit>()
    /** Kontakte oder Erinnerungen haben sich geändert. */
    var onChanged: () -> Unit = {}
    /** Etwas ging schief, zum Anzeigen. */
    var onError: (String) -> Unit = {}

    /** null, solange noch geladen wird. */
    var people by mutableStateOf<List<Person>?>(null); private set
    var calls by mutableStateOf<List<CallEntry>?>(null); private set
    var recordings by mutableStateOf<List<Recording>>(emptyList()); private set
    /** Aufnahmen zu jedem Anruf. */
    var matched by mutableStateOf<Map<Long, List<Recording>>>(emptyMap()); private set
    private var byNumber by mutableStateOf<Map<String, Person>>(emptyMap())
    var blocked by mutableStateOf<List<Blocked>>(emptyList()); private set
    var callbacks by mutableStateOf<List<Callback>>(emptyList()); private set
    var trash by mutableStateOf<List<Gone>>(emptyList()); private set

    var accents by mutableStateOf(prefs.getBoolean("accents", true)); private set
    var startView by mutableStateOf(prefs.getString("start", "recents")!!); private set
    var byLast by mutableStateOf(prefs.getBoolean("byLast", false)); private set
    var tones by mutableStateOf(prefs.getBoolean("tones", true)); private set
    var blockHidden by mutableStateOf(prefs.getBoolean("blockHidden", false)); private set
    var blockUnknown by mutableStateOf(prefs.getBoolean("blockUnknown", false)); private set
    var silence by mutableStateOf(prefs.getBoolean("silence", false)); private set
    var replies by mutableStateOf(prefs.getString("replies", null)?.split('\n')?.filter { it.isNotBlank() } ?: FIRST_REPLIES); private set
    var trashDays by mutableStateOf(prefs.getInt("trashDays", 30)); private set
    /** Mit einer anderen Telefon-App benutzen. Dann fragt die App beim Start nicht mehr danach. */
    var alongside by mutableStateOf(prefs.getBoolean("alongside", false)); private set
    var renamed by mutableStateOf(prefs.getStringSet("renamed", emptySet())!!.toSet()); private set
    var backupFolder by mutableStateOf(prefs.getString("backup", null)?.let(Uri::parse)); private set
    var lastBackup by mutableStateOf(prefs.getLong("lastBackup", 0)); private set
    var backupError by mutableStateOf<String?>(null); private set
    var backingUp by mutableStateOf(false); private set

    private val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    fun may(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    val mayContacts get() = may(Manifest.permission.READ_CONTACTS) && may(Manifest.permission.WRITE_CONTACTS)
    val mayCalls get() = may(Manifest.permission.READ_CALL_LOG) && may(Manifest.permission.WRITE_CALL_LOG)
    val mayAudio get() = may(audioPermission)
    val audio get() = audioPermission

    init {
        scope.launch {
            withContext(disk) { Triple(db.blocked(), db.callbacks(), db.trash()) }.let { (b, c, t) -> blocked = b; callbacks = c; trash = t }
            val old = System.currentTimeMillis() - trashDays * DAY_MS
            if (trashDays > 0) deleteForever(trash.filter { it.time < old })
            loadPeople(); loadCalls(); loadRecordings(); loadBlocked()
            ready.complete(Unit)
            onChanged()
        }
    }

    // Laden

    private val watched = HashSet<Uri>()
    private val waiting = HashMap<Uri, Job>()
    private fun watch(uri: Uri, load: suspend () -> Unit) {
        if (uri in watched) return
        runCatching {
            context.contentResolver.registerContentObserver(uri, true, object : ContentObserver(Handler(Looper.getMainLooper())) {
                // Beim Abgleich kommen viele Meldungen auf einmal.
                override fun onChange(self: Boolean) { waiting[uri]?.cancel(); waiting[uri] = scope.launch { delay(350); load() } }
            })
            watched += uri
        }
    }

    private suspend fun loadPeople() {
        if (!mayContacts) { people = null; byNumber = emptyMap(); return }
        watch(ContactsContract.AUTHORITY_URI, ::loadPeople)
        val last = byLast
        val (list, index) = withContext(Dispatchers.IO) {
            runCatching {
                val l = sorted(contacts.load(), last)
                l to HashMap<String, Person>(l.size * 2).also { m -> l.forEach { p -> p.phones.forEach { m.putIfAbsent(numberKey(it.value), p) } } }
            }.onFailure { android.util.Log.e("NFD", "Kontakte", it) }.getOrNull()
        } ?: return
        if (list != people) { byNumber = index; people = list; if (ready.isCompleted) onChanged() }
    }

    private suspend fun loadCalls() {
        if (!mayCalls) { calls = null; return }
        watch(CallLog.Calls.CONTENT_URI, ::loadCalls)
        calls = withContext(Dispatchers.IO) { runCatching { logs.load().also { l -> l.forEach { pretty(it.number) } } }.onFailure { android.util.Log.e("NFD", "Anrufe", it) }.getOrNull() } ?: calls
        match()
    }

    suspend fun loadRecordings() {
        if (!mayAudio) { recordings = emptyList(); matched = emptyMap(); return }
        watch(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ::loadRecordings)
        recordings = withContext(Dispatchers.IO) { runCatching { files.load() }.onFailure { android.util.Log.e("NFD", "Aufnahmen", it) }.getOrNull() } ?: recordings
        match()
    }

    private suspend fun match() {
        val c = calls.orEmpty(); val r = recordings
        matched = if (r.isEmpty()) emptyMap() else withContext(Dispatchers.Default) { match(c, r) }
    }

    /** Beim Öffnen der App und nach neuen Berechtigungen. */
    fun refresh() { scope.launch { if (ready.isCompleted) { loadPeople(); loadCalls(); loadRecordings(); loadBlocked() } } }
    suspend fun reloadCalls() = loadCalls()

    fun person(number: String): Person? = if (number.isBlank()) null else byNumber[numberKey(number)]
    fun person(id: Long, key: String): Person? = people?.let { l -> l.firstOrNull { it.id == id } ?: l.firstOrNull { it.key == key && key.isNotEmpty() } }
    fun callsWith(p: Person): List<CallEntry> { val keys = p.phones.mapTo(HashSet()) { numberKey(it.value) }; return calls.orEmpty().filter { !it.hidden && numberKey(it.number) in keys } }
    fun callsWith(number: String): List<CallEntry> { val key = numberKey(number); return calls.orEmpty().filter { if (number.isBlank()) it.hidden else !it.hidden && numberKey(it.number) == key } }
    val favorites: List<Person> get() = people.orEmpty().filter { it.starred }

    private val country = context.getSystemService(TelephonyManager::class.java).let { t -> listOf(runCatching { t?.networkCountryIso }.getOrNull(), runCatching { t?.simCountryIso }.getOrNull(), Locale.getDefault().country).firstOrNull { !it.isNullOrBlank() }?.uppercase(Locale.ROOT) ?: "PY" }
    private val formatted = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun pretty(number: String): String = if (number.isBlank()) "Hidden number" else formatted.getOrPut(number) { if (number.any { it == '*' || it == '#' || it == ',' || it == ';' || it == '@' }) number else PhoneNumberUtils.formatNumber(number, country) ?: number }
    fun nameOf(number: String): String = person(number)?.heading ?: pretty(number)

    // Anrufliste

    fun seen() { if (calls.orEmpty().any { it.new && it.missed }) { calls = calls?.map { if (it.new) it.copy(new = false) else it }; scope.launch(Dispatchers.IO) { runCatching { logs.seen() } } } }

    fun deleteCalls(ids: Collection<Long>, then: (List<ContentValues>) -> Unit) {
        val gone = ids.toSet()
        calls = calls?.filter { it.id !in gone }
        scope.launch { withContext(Dispatchers.IO) { runCatching { logs.delete(gone) } }.onSuccess(then).onFailure { onError("The calls can't be deleted"); loadCalls() } }
    }
    fun restoreCalls(rows: List<ContentValues>) { scope.launch(Dispatchers.IO) { runCatching { logs.restore(rows) } } }

    // Kontakte

    fun star(list: List<Person>, on: Boolean) {
        val ids = list.mapTo(HashSet()) { it.id }
        people = people?.map { if (it.id in ids) it.copy(starred = on) else it }
        onChanged()
        scope.launch { withContext(Dispatchers.IO) { runCatching { list.forEach { contacts.star(it, on) } } }.onFailure { onError("This contact can't be changed") } }
    }

    suspend fun save(old: Person?, new: Person, photo: ByteArray?): Long = withContext(Dispatchers.IO) { contacts.save(old, new, photo) }.also { loadPeople() }

    /** Löschen heißt Papierkorb: Der Kontakt liegt danach als Datei in der eigenen Datenbank. Gibt zurück, was im Papierkorb landete. */
    suspend fun delete(list: List<Person>): List<Gone> {
        val done = ArrayList<Gone>()
        try {
            withContext(disk) {
                list.forEach { p ->
                    val g = Gone(UUID.randomUUID().toString(), p.heading, p.phones.firstOrNull()?.value ?: p.mails.firstOrNull()?.value.orEmpty(), p.starred, System.currentTimeMillis())
                    val vcf = contacts.vcf(listOf(p))
                    // Erst sichern und prüfen, dann löschen.
                    if (fromVcf(vcf).isEmpty()) throw java.io.IOException("\"${p.heading}\" can't be saved to the trash, so it was not deleted")
                    db.put(g, vcf)
                    runCatching { contacts.delete(p) }.onFailure { db.remove("trash", g.id); throw it }
                    done += g
                }
            }
        } catch (e: Exception) { onError(e.message ?: "The contact can't be deleted") }
        trash = done.reversed() + trash
        loadPeople()
        return done
    }

    suspend fun restore(list: List<Gone>) {
        val back = ArrayList<Gone>()
        withContext(disk) { list.forEach { g -> runCatching { fromVcf(db.vcf(g.id)).forEach { contacts.add(it) }; db.remove("trash", g.id); back += g }.onFailure { android.util.Log.e("NFD", "Zurückholen", it) } } }
        if (back.size < list.size) onError("Not everything could be restored. The rest is still in the trash.")
        trash = trash - back.toSet()
        loadPeople()
    }

    fun deleteForever(list: List<Gone>) { trash = trash - list.toSet(); scope.launch(disk) { list.forEach { db.remove("trash", it.id) } } }

    /** Kontakte dazu, Vorhandene bleiben unverändert. */
    private suspend fun add(cards: List<Card>): String {
        var new = 0; var known = 0; var failed = 0
        withContext(disk) {
            val all = ArrayList(contacts.load())
            cards.forEach { c -> if (isKnown(c.person, all)) known++ else runCatching { contacts.add(c) }.onSuccess { new++; all += c.person }.onFailure { failed++; android.util.Log.e("NFD", "Import", it) } }
        }
        loadPeople()
        return listOfNotNull(if (new == 0) "Nothing new" else "${plural(new, "contact")} added", known.takeIf { it > 0 }?.let { "$it already here" }, failed.takeIf { it > 0 }?.let { "$it could not be added" }).joinToString(", ")
    }

    suspend fun import(uri: Uri): String {
        val cards = withContext(Dispatchers.IO) { fromVcf((context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw java.io.IOException("This file can't be read")).toString(Charsets.UTF_8)) }
        return if (cards.isEmpty()) "There are no contacts in this file" else add(cards)
    }

    suspend fun importSim(): String {
        val slots = runCatching { context.getSystemService(SubscriptionManager::class.java)?.activeSubscriptionInfoList.orEmpty().map { it.subscriptionId } }.getOrDefault(emptyList())
        val list = withContext(Dispatchers.IO) { contacts.sim(slots) }
        return if (list.isEmpty()) "No contacts found on the SIM card" else add(list.map { Card(it, null, emptyList()) })
    }

    // Blockieren

    val rules get() = BlockRules(blockHidden, blockUnknown, blocked.mapTo(HashSet()) { it.key })
    fun isBlocked(number: String) = number.isNotBlank() && numberKey(number).let { k -> blocked.any { it.key == k } }
    fun block(numbers: List<String>) {
        val new = numbers.filter { it.isNotBlank() && !isBlocked(it) }.distinctBy(::numberKey).map { Blocked(numberKey(it), it, 0, System.currentTimeMillis()) }
        blocked = new + blocked
        scope.launch { withContext(disk) { new.forEach(db::put) }; loadBlocked() }
    }
    fun unblock(numbers: List<String>) {
        val keys = numbers.mapTo(HashSet(), ::numberKey)
        blocked = blocked.filter { it.key !in keys }
        val shared = Dial.isPhoneApp(context)
        scope.launch {
            withContext(disk) { keys.forEach { db.remove("blocked", it) }; if (shared) runCatching { list.all().filter { it.key in keys }.forEach { list.remove(it.number) } } }
            loadBlocked()
        }
    }

    /**
     * Ist NFD Phone die Telefon-App, gilt die Sperrliste von Android, dieselbe wie in NFD Messages. Neben einer anderen
     * Telefon-App darf man sie nicht lesen. Was dann gesperrt wird, bleibt hier und zieht beim nächsten Wechsel um.
     */
    private suspend fun loadBlocked() {
        if (!Dial.isPhoneApp(context)) { blocked = withContext(disk) { db.blocked() }; return }
        watch(BlockedNumberContract.AUTHORITY_URI, ::loadBlocked)
        blocked = withContext(disk) {
            runCatching {
                val there = list.all().mapTo(HashSet()) { it.key }
                db.blocked().forEach { b -> if (b.key !in there) list.add(b.number); db.remove("blocked", b.key) }
                list.all()
            }.onFailure { android.util.Log.e("NFD", "Sperrliste", it) }.getOrElse { db.blocked() }
        }
    }
    /** So oft wurde diese Nummer schon abgewehrt. */
    fun blockedCalls(b: Blocked): Int = maxOf(b.count, calls.orEmpty().count { it.type == CallType.BLOCKED && numberKey(it.number) == b.key })

    fun countBlocked(number: String) {
        // Sonst käme eine in NFD Messages aufgehobene Sperre von hier zurück. Gezählt wird dann in der Anrufliste.
        if (Dial.isPhoneApp(context)) return
        val b = blocked.firstOrNull { it.key == numberKey(number) }?.let { it.copy(count = it.count + 1) } ?: return
        blocked = blocked.map { if (it.key == b.key) b else it }
        scope.launch(disk) { db.put(b) }
    }
    fun blockWho(hidden: Boolean = blockHidden, unknown: Boolean = blockUnknown, silent: Boolean = silence) {
        blockHidden = hidden; blockUnknown = unknown; silence = silent
        prefs.edit { putBoolean("blockHidden", hidden); putBoolean("blockUnknown", unknown); putBoolean("silence", silent) }
    }

    /** Ob ein Anruf durchkommt. Läuft auch, wenn die Listen noch laden. */
    suspend fun judge(number: String): Verdict {
        withContext(disk) {}
        if (blocked.isEmpty()) loadBlocked()
        val rules = rules
        return withContext(Dispatchers.IO) {
            if (number.isNotBlank() && numberKey(number) in rules.numbers) return@withContext Verdict.BLOCK
            if (!(if (number.isBlank()) rules.hidden else rules.unknown)) return@withContext Verdict.ALLOW
            // Nach einem Notruf ruft die Leitstelle oft mit unbekannter oder versteckter Nummer zurück.
            val phone = context.getSystemService(TelephonyManager::class.java)
            val emergency = runCatching { logs.outgoingSince(System.currentTimeMillis() - DAY_MS).any { it.isNotBlank() && phone.isEmergencyNumber(it) } }.getOrDefault(false)
            if (emergency) return@withContext Verdict.ALLOW
            // Lässt sich nicht nachsehen, wer es ist, kommt der Anruf lieber durch.
            val contact = runCatching { contacts.find(number) != null }.getOrDefault(true)
            val called = contact || runCatching { logs.called(number) }.getOrDefault(true)
            judge(number, rules, contact, called)
        }
    }

    // Zurückrufen

    fun remind(number: String, time: Long) = putCallback(Callback(numberKey(number), number, time))
    fun putCallback(c: Callback) {
        callbacks = (callbacks.filter { it.key != c.key } + c).sortedBy { if (it.time == 0L) Long.MIN_VALUE else it.time }
        scope.launch(disk) { db.put(c) }
        onChanged()
    }
    fun callbackDone(number: String) {
        val key = numberKey(number)
        if (callbacks.none { it.key == key }) return
        callbacks = callbacks.filter { it.key != key }
        scope.launch(disk) { db.remove("callbacks", key) }
        onChanged()
    }

    suspend fun flush() = withContext(disk) {}

    // Einstellungen

    fun showAccents(on: Boolean) { accents = on; prefs.edit { putBoolean("accents", on) }; onChanged() }
    fun startWith(view: String) { startView = view; prefs.edit { putString("start", view) } }
    var lastView: String
        get() = prefs.getString("lastView", "recents")!!
        set(v) = prefs.edit { putString("lastView", v) }
    fun sortBy(last: Boolean) { byLast = last; prefs.edit { putBoolean("byLast", last) }; people = people?.let { sorted(it, last) } }
    fun playTones(on: Boolean) { tones = on; prefs.edit { putBoolean("tones", on) } }
    fun saveReplies(list: List<String>) { replies = list; prefs.edit { putString("replies", list.joinToString("\n")) } }
    fun keepTrash(days: Int) { trashDays = days; prefs.edit { putInt("trashDays", days) } }
    fun useAlongside(on: Boolean = true) { alongside = on; prefs.edit { putBoolean("alongside", on) } }
    fun markRenamed(id: Long) { renamed = renamed + "$id"; prefs.edit { putStringSet("renamed", renamed) } }

    // Sicherung

    fun chooseBackup(uri: Uri?) {
        val old = backupFolder
        if (uri != null) runCatching { context.contentResolver.takePersistableUriPermission(uri, READ_WRITE) }
        if (old != null && old != uri) runCatching { context.contentResolver.releasePersistableUriPermission(old, READ_WRITE) }
        backupFolder = uri; backupError = null; lastBackup = 0
        prefs.edit { putString("backup", uri?.toString()); putLong("lastBackup", 0) }
        backup()
    }

    /** Eine Datei am Tag. Verglichen wird der Inhalt, damit auch Änderungen aus anderen Apps gesichert werden. */
    fun backup(force: Boolean = false) {
        val folder = backupFolder ?: return
        val list = people ?: return
        val now = list.hashCode()
        if (backingUp || !force && backupError == null && lastBackup > 0 && prefs.getInt("backupHash", 0) == now) return
        // Eine leere Liste überschreibt nie eine Sicherung.
        if (list.isEmpty()) return
        backingUp = true
        val time = System.currentTimeMillis()
        scope.launch {
            backupError = withContext(disk) {
                try {
                    val tree = SafTree(context, folder)
                    tree.write(listOf("NFD Contacts ${LocalDate.now()}.vcf"), contacts.vcf(list).toByteArray())
                    tree.list(emptyList()).filter { !it.dir && BACKUP.matches(it.name) }.map { it.name }.sortedDescending().drop(KEEP).forEach { tree.delete(listOf(it)) }
                    null
                } catch (e: Exception) { e.message ?: "The backup folder can't be written" }
            }
            backingUp = false
            if (backupError == null) { lastBackup = time; prefs.edit { putLong("lastBackup", time); putInt("backupHash", now) } }
        }
    }
}

fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"
