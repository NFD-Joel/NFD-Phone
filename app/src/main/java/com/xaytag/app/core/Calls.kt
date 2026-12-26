package com.xaytag.app.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class CallType { IN, OUT, MISSED, REJECTED, BLOCKED }

/** Ein Eintrag der Anrufliste. Ohne [number] war sie unterdrückt. */
data class CallEntry(val id: Long, val number: String, val type: CallType, val time: Long, val seconds: Long, val new: Boolean = false) {
    val hidden: Boolean get() = number.isBlank()
    val missed: Boolean get() = type == CallType.MISSED
}

/** Mehrere Anrufe hintereinander mit derselben Nummer. Der neueste steht vorn. */
data class CallGroup(val calls: List<CallEntry>) {
    val last: CallEntry get() = calls.first()
    val key: String get() = last.id.toString()
    val number: String get() = last.number
}

fun dayOf(time: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()

/** Fasst zusammen, was am selben Tag direkt aufeinander folgt. Verpasste bleiben für sich, sonst übersieht man sie. */
fun group(calls: List<CallEntry>, zone: ZoneId = ZoneId.systemDefault()): List<CallGroup> {
    val out = ArrayList<MutableList<CallEntry>>()
    for (c in calls.sortedByDescending { it.time }) {
        val l = out.lastOrNull()?.last()
        val same = l != null && dayOf(l.time, zone) == dayOf(c.time, zone) && l.missed == c.missed && (l.hidden && c.hidden || sameNumber(l.number, c.number) || l.number.isNotEmpty() && l.number == c.number)
        if (same) out.last() += c else out += mutableListOf(c)
    }
    return out.map { CallGroup(it) }
}

/** Eine Aufnahme der Telefon-App von GrapheneOS. [time] ist der Beginn. */
data class Recording(val id: Long, val name: String, val time: Long, val millis: Long, val size: Long)

private val STAMP = Regex("(20\\d{2})-?(\\d\\d)-?(\\d\\d)[-_ T.]?(\\d\\d)[-:.]?(\\d\\d)[-:.]?(\\d\\d)")

/** Beginn einer Aufnahme: aus dem Dateinamen, sonst das Speichern minus die Länge. */
fun recordingStart(file: String, saved: Long, millis: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    val m = STAMP.find(file)
    if (m != null) runCatching {
        val (y, mo, d, h, mi, s) = m.destructured
        return java.time.LocalDateTime.of(y.toInt(), mo.toInt(), d.toInt(), h.toInt(), mi.toInt(), s.toInt()).atZone(zone).toInstant().toEpochMilli()
    }
    return saved - millis
}

/** Ordnet jede Aufnahme dem Anruf zu, in dem sie begann. Etwas Luft, weil Wählen und Klingeln nicht mitzählen. */
fun match(calls: List<CallEntry>, recordings: List<Recording>): Map<Long, List<Recording>> {
    val talked = calls.filter { it.seconds > 0 }.sortedBy { it.time }
    val out = HashMap<Long, MutableList<Recording>>()
    for (r in recordings) {
        val c = talked.lastOrNull { it.time <= r.time + 5_000 } ?: continue
        if (r.time <= c.time + c.seconds * 1000 + 120_000) out.getOrPut(c.id) { ArrayList() } += r
    }
    return out
}

/** Darf der Anruf durch? */
enum class Verdict { ALLOW, BLOCK }

class BlockRules(val hidden: Boolean, val unknown: Boolean, val numbers: Set<String>)

/** Gesperrte Nummern gehen vor. Kontakte und wen man selbst angerufen hat, sind nie unbekannt. */
fun judge(number: String, rules: BlockRules, contact: Boolean, calledBefore: Boolean): Verdict = when {
    number.isBlank() -> if (rules.hidden) Verdict.BLOCK else Verdict.ALLOW
    numberKey(number) in rules.numbers -> Verdict.BLOCK
    rules.unknown && !contact && !calledBefore -> Verdict.BLOCK
    else -> Verdict.ALLOW
}

fun talkTime(seconds: Long): String = if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)

/** "6 min", "45 sec", "1 h 5 min". */
fun roughTime(seconds: Long): String = when {
    seconds < 60 -> "$seconds sec"
    seconds < 3600 -> "${(seconds + 30) / 60} min"
    else -> "${seconds / 3600} h" + (seconds / 60 % 60).let { if (it > 0) " $it min" else "" }
}
