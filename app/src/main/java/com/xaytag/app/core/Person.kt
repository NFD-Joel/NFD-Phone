package com.xaytag.app.core

import java.time.LocalDate

/** Nummer, Adresse oder Mail mit ihrer Bezeichnung. [id] ist die Zeile im Kontaktspeicher, 0 heißt neu. */
data class Field(val value: String, val label: String = "Mobile", val id: Long = 0)

val PHONE_LABELS = listOf("Mobile", "Home", "Work", "Other")
val OTHER_LABELS = listOf("Home", "Work", "Other")

data class Person(
    val id: Long = 0,
    val key: String = "",
    val first: String = "",
    val last: String = "",
    val name: String = "",
    val phones: List<Field> = emptyList(),
    val mails: List<Field> = emptyList(),
    val places: List<Field> = emptyList(),
    val birthday: String = "",
    val company: String = "",
    val note: String = "",
    val starred: Boolean = false,
    val photo: String? = null,
) {
    val heading: String get() = name.ifBlank { listOf(first, last).filter { it.isNotBlank() }.joinToString(" ") }.ifBlank { company }.ifBlank { phones.firstOrNull()?.value ?: mails.firstOrNull()?.value ?: "No name" }
}

/** Reihenfolge nach Vor- oder Nachname, ohne Akzente. Was nicht mit einem Buchstaben beginnt, kommt ans Ende. */
fun sorted(list: List<Person>, byLast: Boolean): List<Person> = list.map { p ->
    val t = plain(if (byLast && p.last.isNotBlank()) "${p.last} ${p.first}" else p.heading)
    Triple(if (t.firstOrNull()?.isLetter() == true) 0 else 1, t, p)
}.sortedWith(compareBy({ it.first }, { it.second }, { it.third.id })).map { it.third }

fun letter(p: Person, byLast: Boolean): String = plain(if (byLast && p.last.isNotBlank()) p.last else p.heading).firstOrNull()?.takeIf { it.isLetter() }?.uppercase() ?: "#"

fun search(list: List<Person>, query: String): List<Person> {
    val words = plain(query).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val number = digits(query)
    return list.filter { p ->
        val text = plain("${p.heading} ${p.company} ${p.note} ${p.mails.joinToString(" ") { it.value }}")
        words.all { it in text } || number.length >= 3 && query.none { it.isLetter() } && p.phones.any { number in digits(it.value) }
    }
}

/** "2003-01-20", "--01-20" oder "20030120". Ohne Jahr steht das Jahr 1600. */
fun birthDate(text: String): LocalDate? {
    val m = Regex("(?:(\\d{4})-?|--)(\\d\\d)-?(\\d\\d)(?:T.*)?").matchEntire(text.trim()) ?: return null
    return runCatching { LocalDate.of(m.groupValues[1].toIntOrNull()?.takeIf { it > 1600 } ?: 1600, m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
}

/** Schon da? Gleicher Name und keine Nummer, die noch fehlt. */
fun isKnown(new: Person, all: List<Person>): Boolean {
    val name = plain(new.heading)
    val mine = all.filter { plain(it.heading) == name }.flatMap { it.phones }.mapTo(HashSet()) { numberKey(it.value) }
    return if (new.phones.isEmpty()) all.any { plain(it.heading) == name } else new.phones.all { numberKey(it.value) in mine }
}
