package com.xaytag.app.data

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import com.xaytag.app.core.*
import java.io.IOException

/**
 * Liest und ändert den Kontaktspeicher von Android. Dort bleiben die Kontakte auch, damit andere Apps sie sehen.
 * Geändert werden nur die Zeilen, die der Nutzer angefasst hat. Alles, was diese App nicht kennt, bleibt unberührt.
 */
class Contacts(private val context: Context) {
    private val resolver = context.contentResolver
    private val kinds = listOf(StructuredName.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE, StructuredPostal.CONTENT_ITEM_TYPE, Event.CONTENT_ITEM_TYPE, Organization.CONTENT_ITEM_TYPE, Note.CONTENT_ITEM_TYPE)

    private class Raw(val id: Long) {
        var key = ""; var name = ""; var starred = false; var photo: String? = null; var first = ""; var last = ""; var birthday = ""; var company = ""; var note = ""
        val phones = ArrayList<Pair<Field, Int>>(); val mails = ArrayList<Field>(); val places = ArrayList<Field>()
    }

    private fun label(kind: String, type: Int, text: String?): String = when (kind) {
        Phone.CONTENT_ITEM_TYPE -> when (type) { Phone.TYPE_MOBILE -> "Mobile"; Phone.TYPE_HOME -> "Home"; Phone.TYPE_WORK -> "Work"; Phone.TYPE_CUSTOM -> text?.ifBlank { null } ?: "Other"; Phone.TYPE_OTHER -> "Other"; else -> Phone.getTypeLabel(context.resources, type, text).toString() }
        Email.CONTENT_ITEM_TYPE -> when (type) { Email.TYPE_HOME -> "Home"; Email.TYPE_WORK -> "Work"; Email.TYPE_CUSTOM -> text?.ifBlank { null } ?: "Other"; else -> "Other" }
        else -> when (type) { StructuredPostal.TYPE_HOME -> "Home"; StructuredPostal.TYPE_WORK -> "Work"; StructuredPostal.TYPE_CUSTOM -> text?.ifBlank { null } ?: "Other"; else -> "Other" }
    }

    /** Alle Kontakte in einer einzigen Abfrage. */
    fun load(): List<Person> {
        val all = LinkedHashMap<Long, Raw>()
        val columns = arrayOf(Data._ID, Data.CONTACT_ID, Data.LOOKUP_KEY, Data.DISPLAY_NAME_PRIMARY, Data.STARRED, Data.PHOTO_URI, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.IS_SUPER_PRIMARY)
        resolver.query(Data.CONTENT_URI, columns, Data.MIMETYPE + " IN (" + kinds.joinToString(",") { "?" } + ")", kinds.toTypedArray(), "${Data.CONTACT_ID}, ${Data._ID}")?.use { c ->
            while (c.moveToNext()) {
                val r = all.getOrPut(c.getLong(1)) { Raw(c.getLong(1)).apply { key = c.getString(2).orEmpty(); name = c.getString(3).orEmpty(); starred = c.getInt(4) == 1; photo = c.getString(5) } }
                val v = c.getString(7)?.trim().orEmpty()
                val kind = c.getString(6)
                fun field() = Field(v, label(kind, c.getInt(8), c.getString(9)), c.getLong(0))
                when (kind) {
                    StructuredName.CONTENT_ITEM_TYPE -> if (r.first.isEmpty() && r.last.isEmpty()) { r.first = c.getString(8).orEmpty(); r.last = c.getString(9).orEmpty() }
                    // WhatsApp und andere legen dieselbe Nummer noch einmal an.
                    Phone.CONTENT_ITEM_TYPE -> if (v.isNotEmpty() && r.phones.none { numberKey(it.first.value) == numberKey(v) }) r.phones += field() to if (c.getInt(10) != 0) 0 else 1
                    Email.CONTENT_ITEM_TYPE -> if (v.isNotEmpty() && r.mails.none { it.value.equals(v, true) }) r.mails += field()
                    StructuredPostal.CONTENT_ITEM_TYPE -> if (v.isNotEmpty() && r.places.none { it.value == v }) r.places += field()
                    Event.CONTENT_ITEM_TYPE -> if (c.getInt(8) == Event.TYPE_BIRTHDAY && r.birthday.isEmpty()) r.birthday = v
                    Organization.CONTENT_ITEM_TYPE -> if (r.company.isEmpty()) r.company = v
                    Note.CONTENT_ITEM_TYPE -> if (r.note.isEmpty()) r.note = v
                }
            }
        } ?: throw IOException("Contacts can't be read")
        return all.values.map { r -> Person(r.id, r.key, r.first, r.last, r.name, r.phones.sortedBy { it.second }.map { it.first }, r.mails, r.places, r.birthday, r.company, r.note, r.starred, r.photo) }
    }

    /** Schnell, für einen Anruf, während die Liste noch lädt. */
    fun find(number: String): Person? {
        if (number.isBlank()) return null
        return resolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)), arrayOf(ContactsContract.PhoneLookup.CONTACT_ID, ContactsContract.PhoneLookup.LOOKUP_KEY, ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.PHOTO_URI, ContactsContract.PhoneLookup.TYPE, ContactsContract.PhoneLookup.LABEL), null, null, null)?.use { c ->
            if (c.moveToFirst()) Person(c.getLong(0), c.getString(1).orEmpty(), name = c.getString(2).orEmpty(), photo = c.getString(3), phones = listOf(Field(number, label(Phone.CONTENT_ITEM_TYPE, c.getInt(4), c.getString(5))))) else null
        } ?: resolver.query(Phone.CONTENT_URI, arrayOf(Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME_PRIMARY, Phone.PHOTO_URI, Phone.TYPE, Phone.LABEL, Phone.NUMBER), null, null, null)?.use { c ->
            // Im Ausland oder ohne Netz erkennt Android die eigene Vorwahl nicht immer.
            generateSequence { if (c.moveToNext()) c else null }.firstOrNull { sameNumber(it.getString(6).orEmpty(), number) }?.let { Person(it.getLong(0), it.getString(1).orEmpty(), name = it.getString(2).orEmpty(), photo = it.getString(3), phones = listOf(Field(number, label(Phone.CONTENT_ITEM_TYPE, it.getInt(4), it.getString(5))))) }
        }
    }

    fun star(person: Person, on: Boolean) {
        resolver.update(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, person.id), ContentValues().apply { put(ContactsContract.Contacts.STARRED, if (on) 1 else 0) }, null, null)
    }

    // Speichern

    /** Einträge von WhatsApp und ähnlichen darf nur die App ändern, der sie gehören. */
    private fun writable(contact: Long): List<Long> {
        val readOnly = android.content.ContentResolver.getSyncAdapterTypes().filter { it.authority == ContactsContract.AUTHORITY && !it.supportsUploading() }.mapTo(HashSet()) { it.accountType }
        return resolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID, RawContacts.ACCOUNT_TYPE), "${RawContacts.CONTACT_ID}=? AND ${RawContacts.DELETED}=0", arrayOf("$contact"), RawContacts._ID)?.use { c ->
            generateSequence { if (c.moveToNext()) c.getLong(0) to c.getString(1) else null }.filter { it.second == null || it.second !in readOnly }.map { it.first }.toList()
        }.orEmpty()
    }

    private class Row(val id: Long, val kind: String, val value: String, val type: Int)

    private fun type(kind: String, label: String): Int = when (kind) {
        Phone.CONTENT_ITEM_TYPE -> when (label) { "Mobile" -> Phone.TYPE_MOBILE; "Home" -> Phone.TYPE_HOME; "Work" -> Phone.TYPE_WORK; "Other" -> Phone.TYPE_OTHER; else -> Phone.TYPE_CUSTOM }
        Email.CONTENT_ITEM_TYPE -> when (label) { "Home" -> Email.TYPE_HOME; "Work" -> Email.TYPE_WORK; "Other" -> Email.TYPE_OTHER; else -> Email.TYPE_CUSTOM }
        else -> when (label) { "Home" -> StructuredPostal.TYPE_HOME; "Work" -> StructuredPostal.TYPE_WORK; "Other" -> StructuredPostal.TYPE_OTHER; else -> StructuredPostal.TYPE_CUSTOM }
    }

    private fun values(kind: String, f: Field, typed: Boolean = true) = ContentValues().apply {
        put(Data.DATA1, f.value)
        if (typed) type(kind, f.label).let { t -> put(Data.DATA2, t); if (t == 0) put(Data.DATA3, f.label) else putNull(Data.DATA3) }
    }

    /** [photo] null lässt das Bild, ein leeres Feld entfernt es. Gibt die Nummer des Kontakts zurück. */
    fun save(old: Person?, new: Person, photo: ByteArray? = null, extra: List<List<String>> = emptyList()): Long {
        val ops = ArrayList<ContentProviderOperation>()
        val mine = old?.let { writable(it.id) }.orEmpty()
        val fresh = mine.isEmpty()
        if (fresh) ops += ContentProviderOperation.newInsert(RawContacts.CONTENT_URI).withValue(RawContacts.ACCOUNT_TYPE, null).withValue(RawContacts.ACCOUNT_NAME, null).build()
        val rows = if (fresh) emptyList() else resolver.query(Data.CONTENT_URI, arrayOf(Data._ID, Data.MIMETYPE, Data.DATA1, Data.DATA2), "${Data.RAW_CONTACT_ID} IN (${mine.joinToString(",")})", null, Data._ID)?.use { c ->
            generateSequence { if (c.moveToNext()) Row(c.getLong(0), c.getString(1).orEmpty(), if (c.getType(2) == android.database.Cursor.FIELD_TYPE_BLOB) "" else c.getString(2).orEmpty().trim(), c.getInt(3)) else null }.toList()
        }.orEmpty()

        fun insert(kind: String, v: ContentValues) {
            ops += ContentProviderOperation.newInsert(Data.CONTENT_URI).run { if (fresh) withValueBackReference(Data.RAW_CONTACT_ID, 0) else withValue(Data.RAW_CONTACT_ID, mine[0]) }.withValue(Data.MIMETYPE, kind).withValues(v).build()
        }
        fun update(id: Long, v: ContentValues) { ops += ContentProviderOperation.newUpdate(ContentUris.withAppendedId(Data.CONTENT_URI, id)).withValues(v).build() }
        fun delete(id: Long) { ops += ContentProviderOperation.newDelete(ContentUris.withAppendedId(Data.CONTENT_URI, id)).build() }

        // Ohne eigenen Eintrag kommt alles hinein, sonst nur, was sich geändert hat.
        val before = old.takeIf { !fresh }
        val names = rows.filter { it.kind == StructuredName.CONTENT_ITEM_TYPE }
        if (before == null || before.first != new.first || before.last != new.last) {
            val v = ContentValues().apply { put(StructuredName.GIVEN_NAME, new.first.trim()); put(StructuredName.FAMILY_NAME, new.last.trim()) }
            if (names.isEmpty()) { if (new.first.isNotBlank() || new.last.isNotBlank()) insert(StructuredName.CONTENT_ITEM_TYPE, v) } else names.forEach { update(it.id, v) }
        }

        fun fields(kind: String, was: List<Field>, now: List<Field>, same: (String, String) -> Boolean) {
            val here = rows.filter { it.kind == kind }
            val kept = now.filter { it.value.isNotBlank() }.map { it.copy(value = it.value.trim()) }
            was.filter { w -> kept.none { it.id == w.id && w.id != 0L } }.forEach { w -> here.filter { same(it.value, w.value) }.forEach { delete(it.id) } }
            kept.forEach { f ->
                val w = was.firstOrNull { it.id == f.id && f.id != 0L }
                if (w == f) return@forEach
                val same = if (w == null) emptyList() else here.filter { same(it.value, w.value) }
                if (same.isEmpty()) insert(kind, values(kind, f)) else same.forEach { update(it.id, values(kind, f, w!!.label != f.label)) }
            }
        }
        fields(Phone.CONTENT_ITEM_TYPE, before?.phones.orEmpty(), new.phones) { a, b -> numberKey(a) == numberKey(b) }
        fields(Email.CONTENT_ITEM_TYPE, before?.mails.orEmpty(), new.mails) { a, b -> a.equals(b, true) }
        fields(StructuredPostal.CONTENT_ITEM_TYPE, before?.places.orEmpty(), new.places) { a, b -> a == b }

        fun single(kind: String, was: String?, now: String, more: ContentValues.() -> Unit = {}, fits: (Row) -> Boolean = { true }) {
            if (was == now || was == null && now.isBlank()) return
            val here = rows.filter { it.kind == kind && fits(it) }
            val v = ContentValues().apply { put(Data.DATA1, now.trim()); more() }
            when { now.isBlank() -> here.filter { it.value == was }.forEach { delete(it.id) }; here.isEmpty() -> insert(kind, v); else -> update((here.firstOrNull { it.value == was } ?: here[0]).id, v) }
        }
        single(Event.CONTENT_ITEM_TYPE, before?.birthday, new.birthday, { put(Event.TYPE, Event.TYPE_BIRTHDAY) }) { it.type == Event.TYPE_BIRTHDAY }
        single(Organization.CONTENT_ITEM_TYPE, before?.company, new.company)
        single(Note.CONTENT_ITEM_TYPE, before?.note, new.note)

        if (photo != null) {
            val here = rows.filter { it.kind == Photo.CONTENT_ITEM_TYPE }
            if (photo.isEmpty()) here.forEach { delete(it.id) } else ContentValues().apply { put(Photo.PHOTO, photo); put(Photo.IS_SUPER_PRIMARY, 1) }.let { v -> if (here.isEmpty()) insert(Photo.CONTENT_ITEM_TYPE, v) else update(here[0].id, v) }
        }
        extra.forEach { e -> insert(e[0], ContentValues().apply { e.drop(1).take(14).forEachIndexed { i, x -> if (x.isNotEmpty()) put("data${i + 1}", x) } }) }
        if (ops.isEmpty()) return old?.id ?: 0
        val done = resolver.applyBatch(ContactsContract.AUTHORITY, ops)
        val raw = if (fresh) ContentUris.parseId(done[0].uri!!) else mine[0]
        if (fresh && old != null) resolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID), "${RawContacts.CONTACT_ID}=? AND ${RawContacts.DELETED}=0", arrayOf("${old.id}"), null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }?.let { other ->
            // Mit dem Eintrag der anderen App zu einem Kontakt verbinden.
            resolver.update(ContactsContract.AggregationExceptions.CONTENT_URI, ContentValues().apply {
                put(ContactsContract.AggregationExceptions.TYPE, ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER)
                put(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, other); put(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, raw)
            }, null, null)
        }
        val id = resolver.query(ContentUris.withAppendedId(RawContacts.CONTENT_URI, raw), arrayOf(RawContacts.CONTACT_ID), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: 0
        if (new.starred && old?.starred != true && id > 0) star(Person(id), true)
        return id
    }

    fun add(card: Card): Long = save(null, card.person, card.photo, card.extra)

    fun delete(person: Person) {
        val uri = ContactsContract.Contacts.getLookupUri(person.id, person.key) ?: return
        if (resolver.delete(uri, null, null) == 0) throw IOException("\"${person.heading}\" can't be deleted")
    }

    /** So, wie Android selbst Kontakte weitergibt, mit Bild. */
    fun vcf(list: List<Person>): String {
        val out = StringBuilder()
        for ((starred, part) in list.filter { it.key.isNotEmpty() }.groupBy { it.starred }) for (some in part.chunked(40)) {
            val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_MULTI_VCARD_URI, Uri.encode(some.joinToString(":") { it.key }))
            val text = resolver.openAssetFileDescriptor(uri, "r")?.use { f -> f.createInputStream().use { it.readBytes().toString(Charsets.UTF_8) } } ?: throw IOException("Contacts can't be exported")
            out.append(if (starred) starAll(text) else text)
        }
        return out.toString()
    }

    /** Kontakte auf den SIM-Karten, je Karte eine Liste. */
    fun sim(slots: List<Int>): List<Person> {
        val uris = slots.map { Uri.parse("content://icc/adn/subId/$it") } + Uri.parse("content://icc/adn")
        val out = ArrayList<Person>()
        for (u in uris) runCatching {
            resolver.query(u, null, null, null, null)?.use { c ->
                val name = c.getColumnIndex("name"); val number = c.getColumnIndex("number")
                if (name >= 0 && number >= 0) while (c.moveToNext()) {
                    val n = c.getString(name).orEmpty().trim(); val p = c.getString(number).orEmpty().trim()
                    if (n.isNotEmpty() || p.isNotEmpty()) out += Person(first = n.substringBeforeLast(' ', n).trim(), last = if (' ' in n) n.substringAfterLast(' ') else "", name = n, phones = listOfNotNull(p.takeIf { it.isNotEmpty() }?.let { Field(it) }))
                }
            }
        }.onFailure { android.util.Log.w("NFD", "SIM $u", it) }
        return out.distinctBy { plain(it.name) to numberKey(it.phones.firstOrNull()?.value.orEmpty()) }
    }
}
