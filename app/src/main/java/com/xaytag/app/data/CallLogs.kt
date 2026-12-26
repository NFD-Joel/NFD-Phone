package com.xaytag.app.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.MediaStore
import com.xaytag.app.core.*

/** Die Anrufliste von Android. */
class CallLogs(private val context: Context) {
    private val resolver = context.contentResolver

    fun load(): List<CallEntry> {
        val uri = Calls.CONTENT_URI.buildUpon().appendQueryParameter(Calls.LIMIT_PARAM_KEY, "2000").build()
        return resolver.query(uri, arrayOf(Calls._ID, Calls.NUMBER, Calls.TYPE, Calls.DATE, Calls.DURATION, Calls.NEW, Calls.NUMBER_PRESENTATION), "${Calls.TYPE}<>${Calls.VOICEMAIL_TYPE}", null, Calls.DEFAULT_SORT_ORDER)?.use { c ->
            generateSequence { if (c.moveToNext()) c else null }.map {
                val type = when (it.getInt(2)) { Calls.OUTGOING_TYPE -> CallType.OUT; Calls.MISSED_TYPE -> CallType.MISSED; Calls.REJECTED_TYPE -> CallType.REJECTED; Calls.BLOCKED_TYPE -> CallType.BLOCKED; else -> CallType.IN }
                CallEntry(it.getLong(0), if (it.getInt(6) == Calls.PRESENTATION_ALLOWED) it.getString(1).orEmpty() else "", type, it.getLong(3), it.getLong(4), it.getInt(5) == 1)
            }.toList()
        }.orEmpty()
    }

    /** Hat man diese Nummer schon einmal selbst angerufen? */
    fun called(number: String): Boolean {
        val key = numberKey(number)
        return resolver.query(Calls.CONTENT_URI, arrayOf(Calls.NUMBER), "${Calls.TYPE}=${Calls.OUTGOING_TYPE}", null, null)?.use { c -> generateSequence { if (c.moveToNext()) c.getString(0).orEmpty() else null }.any { numberKey(it) == key } } == true
    }

    fun outgoingSince(time: Long): List<String> = resolver.query(Calls.CONTENT_URI, arrayOf(Calls.NUMBER), "${Calls.TYPE}=${Calls.OUTGOING_TYPE} AND ${Calls.DATE}>$time", null, null)?.use { c -> generateSequence { if (c.moveToNext()) c.getString(0).orEmpty() else null }.toList() }.orEmpty()

    fun seen() {
        resolver.update(Calls.CONTENT_URI, ContentValues().apply { put(Calls.NEW, 0); put(Calls.IS_READ, 1) }, "${Calls.NEW}=1 AND ${Calls.TYPE}=${Calls.MISSED_TYPE}", null)
    }

    private val kept = arrayOf(Calls.NUMBER, Calls.NUMBER_PRESENTATION, Calls.TYPE, Calls.DATE, Calls.DURATION, Calls.NEW, Calls.IS_READ, Calls.FEATURES, Calls.PHONE_ACCOUNT_COMPONENT_NAME, Calls.PHONE_ACCOUNT_ID, Calls.COUNTRY_ISO, Calls.VIA_NUMBER, Calls.BLOCK_REASON)

    /** Löscht und gibt zurück, was für Rückgängig nötig ist. */
    fun delete(ids: Collection<Long>): List<ContentValues> {
        val out = ArrayList<ContentValues>()
        ids.chunked(400).forEach { some ->
            val where = "${Calls._ID} IN (${some.joinToString(",")})"
            resolver.query(Calls.CONTENT_URI, kept, where, null, null)?.use { c -> while (c.moveToNext()) out += ContentValues().apply { kept.forEachIndexed { i, k -> if (!c.isNull(i)) put(k, c.getString(i)) } } }
            resolver.delete(Calls.CONTENT_URI, where, null)
        }
        return out
    }

    fun restore(rows: List<ContentValues>) { rows.forEach { resolver.insert(Calls.CONTENT_URI, it) } }
}

/** Aufnahmen der Telefon-App von GrapheneOS. Sie liegen im Ordner Recordings, für Apps lesbar mit der Audio-Berechtigung. */
class Recordings(private val context: Context) {
    private val table: Uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    fun uri(r: Recording): Uri = ContentUris.withAppendedId(table, r.id)

    fun load(): List<Recording> {
        val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE)
        val path = MediaStore.Audio.Media.RELATIVE_PATH
        return context.contentResolver.query(table, columns, "$path LIKE 'Recordings/Call%' OR $path LIKE '%Call Recording%' OR $path LIKE '%CallRecording%'", null, null)?.use { c ->
            generateSequence { if (c.moveToNext()) c else null }.map {
                val name = it.getString(1).orEmpty()
                Recording(it.getLong(0), name, recordingStart(name, it.getLong(2) * 1000, it.getLong(3)), it.getLong(3), it.getLong(4))
            }.sortedByDescending { it.time }.toList()
        }.orEmpty()
    }

    fun rename(r: Recording, name: String) {
        if (context.contentResolver.update(uri(r), ContentValues().apply { put(MediaStore.Audio.Media.DISPLAY_NAME, name) }, null, null) == 0) throw java.io.IOException("Could not rename")
    }
}

/** Die Sperrliste von Android. Lesen und ändern dürfen sie nur die eingestellte Telefon- und Nachrichten-App, wirken tut sie immer. */
class BlockList(private val context: Context) {
    private val uri = android.provider.BlockedNumberContract.BlockedNumbers.CONTENT_URI
    private val number = android.provider.BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER
    fun all(): List<Blocked> = context.contentResolver.query(uri, arrayOf("_id", number), null, null, "_id DESC")?.use { c -> generateSequence { if (c.moveToNext()) Blocked(numberKey(c.getString(1).orEmpty()), c.getString(1).orEmpty(), 0, 0) else null }.filter { it.key.isNotEmpty() }.distinctBy { it.key }.toList() }.orEmpty()
    fun add(n: String) { context.contentResolver.insert(uri, ContentValues().apply { put(number, n) }) }
    fun remove(n: String) { context.contentResolver.delete(uri, "$number=?", arrayOf(n)) }
}
