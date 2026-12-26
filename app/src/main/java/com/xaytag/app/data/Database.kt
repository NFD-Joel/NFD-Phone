package com.xaytag.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** [count]: so viele Anrufe wurden schon abgewehrt. */
data class Blocked(val key: String, val number: String, val count: Int, val created: Long)
/** Zurückrufen. [time] ist die nächste Erinnerung, 0 heißt: schon erinnert, aber noch offen. */
data class Callback(val key: String, val number: String, val time: Long)
data class Gone(val id: String, val name: String, val sub: String, val starred: Boolean, val time: Long)

/** Was Android nicht selbst speichert. [modified] ist schon für den späteren Abgleich da. */
class Database(context: Context, name: String = "phone.db") : SQLiteOpenHelper(context, name, null, 1) {
    override fun onConfigure(db: SQLiteDatabase) { db.enableWriteAheadLogging() }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE blocked (id TEXT PRIMARY KEY, number TEXT NOT NULL, count INTEGER NOT NULL, created INTEGER NOT NULL, modified INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE callbacks (id TEXT PRIMARY KEY, number TEXT NOT NULL, time INTEGER NOT NULL, modified INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE trash (id TEXT PRIMARY KEY, name TEXT NOT NULL, sub TEXT NOT NULL, starred INTEGER NOT NULL, time INTEGER NOT NULL, vcf TEXT NOT NULL)")
        db.execSQL("CREATE TABLE gone (id TEXT PRIMARY KEY, kind TEXT NOT NULL, time INTEGER NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}

    fun blocked(): List<Blocked> = readableDatabase.rawQuery("SELECT id, number, count, created FROM blocked ORDER BY created DESC", null).use { c -> generateSequence { if (c.moveToNext()) Blocked(c.getString(0), c.getString(1), c.getInt(2), c.getLong(3)) else null }.toList() }
    fun callbacks(): List<Callback> = readableDatabase.rawQuery("SELECT id, number, time FROM callbacks ORDER BY time", null).use { c -> generateSequence { if (c.moveToNext()) Callback(c.getString(0), c.getString(1), c.getLong(2)) else null }.toList() }
    fun trash(): List<Gone> = readableDatabase.rawQuery("SELECT id, name, sub, starred, time FROM trash ORDER BY time DESC", null).use { c -> generateSequence { if (c.moveToNext()) Gone(c.getString(0), c.getString(1), c.getString(2), c.getInt(3) == 1, c.getLong(4)) else null }.toList() }
    /** In Stücken, weil eine Zeile mit großem Bild sonst nicht durch den Cursor passt. */
    fun vcf(id: String): String {
        val out = StringBuilder()
        while (true) {
            val part = readableDatabase.rawQuery("SELECT substr(vcf, ?, 500000) FROM trash WHERE id=?", arrayOf("${out.length + 1}", id)).use { c -> if (c.moveToFirst()) c.getString(0) else "" }
            if (part.isEmpty()) return out.toString()
            out.append(part)
        }
    }

    private fun put(table: String, v: ContentValues) { writableDatabase.insertWithOnConflict(table, null, v, SQLiteDatabase.CONFLICT_REPLACE) }
    fun put(b: Blocked) = put("blocked", ContentValues().apply { put("id", b.key); put("number", b.number); put("count", b.count); put("created", b.created); put("modified", System.currentTimeMillis()) })
    fun put(c: Callback) = put("callbacks", ContentValues().apply { put("id", c.key); put("number", c.number); put("time", c.time); put("modified", System.currentTimeMillis()) })
    fun put(g: Gone, vcf: String) = put("trash", ContentValues().apply { put("id", g.id); put("name", g.name); put("sub", g.sub); put("starred", if (g.starred) 1 else 0); put("time", g.time); put("vcf", vcf) })
    fun remove(table: String, id: String) {
        writableDatabase.delete(table, "id=?", arrayOf(id))
        put("gone", ContentValues().apply { put("id", id); put("kind", table); put("time", System.currentTimeMillis()) })
    }
}
