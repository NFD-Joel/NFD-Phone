package com.xaytag.app.core

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/** Eigene Zeile in der Sicherung, andere Apps überlesen sie. */
const val STAR_LINE = "X-NFD-FAVORITE:1"

/** Markiert alle Kontakte in [vcf] als Favorit. */
fun starAll(vcf: String): String = vcf.replace(Regex("(?m)^END:VCARD"), "$STAR_LINE\r\nEND:VCARD")

/** Ein Kontakt aus einer .vcf-Datei. [extra]: Angaben, die nur Android kennt, als Art und Werte. */
class Card(val person: Person, val photo: ByteArray?, val extra: List<List<String>>)

private class Prop(val name: String, val types: Set<String>, val encoding: String, val charset: Charset, val value: String)

/**
 * Liest vCard 2.1, 3.0 und 4.0. Android selbst sichert als 2.1, iCloud und Google als 3.0.
 * Ein kaputter Kontakt verhindert die anderen nicht.
 */
fun fromVcf(text: String): List<Card> {
    val out = ArrayList<Card>()
    var block: ArrayList<Prop>? = null
    for (line in unfold(text)) {
        val p = prop(line) ?: continue
        when {
            p.name == "BEGIN" && p.value.trim().equals("VCARD", true) -> block = ArrayList()
            p.name == "END" -> { block?.let { b -> runCatching { card(b) }.getOrNull()?.let(out::add) }; block = null }
            else -> block?.add(p)
        }
    }
    return out
}

private fun unfold(text: String): List<String> {
    val out = ArrayList<StringBuilder>()
    var soft = false
    for (raw in text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
        // Quoted-Printable bricht mit einem = am Ende um, alles andere mit einem Leerzeichen am Anfang.
        if (soft) out.last().append(raw)
        else if (out.isNotEmpty() && raw.isNotEmpty() && (raw[0] == ' ' || raw[0] == '\t')) out.last().append(raw, 1, raw.length)
        else out += StringBuilder(raw)
        val now = out.last()
        soft = now.endsWith("=") && now.toString().substringBefore(':').contains("QUOTED-PRINTABLE", true)
        if (soft) now.setLength(now.length - 1)
    }
    return out.map { it.toString() }.filter { it.isNotBlank() }
}

private fun prop(line: String): Prop? {
    var quoted = false
    val at = line.indices.firstOrNull { i -> if (line[i] == '"') quoted = !quoted; line[i] == ':' && !quoted } ?: return null
    val head = line.substring(0, at).split(';')
    val types = LinkedHashSet<String>()
    var encoding = ""
    var charset = Charsets.UTF_8
    for (h in head.drop(1)) {
        val name = h.substringBefore('=').uppercase()
        val value = h.substringAfter('=', "").trim('"')
        when {
            '=' !in h -> when (name) { "QUOTED-PRINTABLE", "BASE64", "B" -> encoding = name; else -> types += name }
            name == "TYPE" -> value.split(',').forEach { types += it.uppercase() }
            name == "ENCODING" -> encoding = value.uppercase()
            name == "CHARSET" -> charset = runCatching { Charset.forName(value) }.getOrDefault(Charsets.UTF_8)
            name == "PREF" -> types += "PREF"
        }
    }
    return Prop(head[0].substringAfterLast('.').uppercase(), types, encoding, charset, line.substring(at + 1))
}

private fun quotedPrintable(s: String, charset: Charset): String {
    val out = ByteArrayOutputStream()
    var i = 0
    while (i < s.length) {
        val code = if (s[i] == '=' && i + 2 < s.length) s.substring(i + 1, minOf(i + 3, s.length)).takeIf { it.length == 2 }?.toIntOrNull(16) else null
        if (code != null) { out.write(code); i += 3 } else { out.write(s[i].toString().toByteArray(charset)); i++ }
    }
    return String(out.toByteArray(), charset)
}

/** Trennt an [by], aber nicht an \; oder \, und löst dabei die Schrägstriche auf. */
private fun parts(p: Prop, by: Char): List<String> {
    val s = if (p.encoding == "QUOTED-PRINTABLE") quotedPrintable(p.value, p.charset) else p.value
    val out = arrayListOf(StringBuilder())
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == '\\' && i + 1 < s.length) {
            when (val n = s[i + 1]) { 'n', 'N' -> out.last().append('\n'); ';', ',', '\\', ':' -> out.last().append(n); else -> out.last().append(c).append(n) }
            i += 2
            continue
        }
        if (c == by) out += StringBuilder() else out.last().append(c)
        i++
    }
    return out.map { it.toString().trim() }
}

private fun whole(p: Prop) = parts(p, '\u0000').first()

private fun card(b: List<Prop>): Card? {
    fun one(name: String) = b.firstOrNull { it.name == name && it.value.isNotBlank() }
    fun label(p: Prop, phone: Boolean): String = when {
        phone && ("CELL" in p.types || "MOBILE" in p.types || "IPHONE" in p.types) -> "Mobile"
        "WORK" in p.types -> "Work"
        "HOME" in p.types -> "Home"
        else -> p.types.firstOrNull { it.startsWith("X-") && it.length > 2 }?.drop(2)?.lowercase()?.replaceFirstChar(Char::uppercase) ?: if (phone && "VOICE" !in p.types) "Mobile".takeIf { p.types.isEmpty() } ?: "Other" else "Other"
    }
    val n = one("N")?.let { parts(it, ';') }.orEmpty()
    val name = one("FN")?.let(::whole).orEmpty()
    val phones = b.filter { it.name == "TEL" }.map { Field(whole(it).removePrefix("tel:"), label(it, true)) }.filter { it.value.isNotBlank() }
    val mails = b.filter { it.name == "EMAIL" }.map { Field(whole(it), label(it, false)) }.filter { it.value.isNotBlank() }
    val places = b.filter { it.name == "ADR" }.map { p -> Field(parts(p, ';').let { a -> listOf(a.getOrNull(2), a.getOrNull(1), a.getOrNull(0), listOfNotNull(a.getOrNull(5), a.getOrNull(3)).filter { it.isNotBlank() }.joinToString(" "), a.getOrNull(4), a.getOrNull(6)) }.filter { !it.isNullOrBlank() }.joinToString("\n"), label(p, false)) }.filter { it.value.isNotBlank() }
    val person = Person(
        first = listOf(n.getOrNull(1), n.getOrNull(2)).filter { !it.isNullOrBlank() }.joinToString(" ").ifEmpty { if (n.firstOrNull().isNullOrBlank()) name else "" }, last = n.getOrNull(0).orEmpty(), name = name,
        phones = phones, mails = mails, places = places, birthday = one("BDAY")?.let(::whole)?.takeIf { birthDate(it) != null }.orEmpty(),
        company = one("ORG")?.let { parts(it, ';').filter { x -> x.isNotBlank() }.joinToString(", ") }.orEmpty(), note = b.filter { it.name == "NOTE" }.joinToString("\n") { whole(it) }.trim(), starred = b.any { it.name == "X-NFD-FAVORITE" },
    )
    if (person.first.isBlank() && person.last.isBlank() && person.company.isBlank() && phones.isEmpty() && mails.isEmpty()) return null
    val photo = one("PHOTO")?.let { p ->
        val data = if (p.value.startsWith("data:")) p.value.substringAfter("base64,", "") else if (p.encoding == "BASE64" || p.encoding == "B") p.value else ""
        runCatching { java.util.Base64.getMimeDecoder().decode(data) }.getOrNull()?.takeIf { it.size > 100 }
    }
    val extra = b.filter { it.name == "X-ANDROID-CUSTOM" }.map { parts(it, ';') }.filter { it.size > 1 && it[0].startsWith("vnd.android.cursor.item/") }
    return Card(person, photo, extra)
}
