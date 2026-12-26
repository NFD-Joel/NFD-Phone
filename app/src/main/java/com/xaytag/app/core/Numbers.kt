package com.xaytag.app.core

import java.text.Normalizer

/** Nur die Ziffern, ein + am Anfang bleibt als 00 erkennbar. */
fun digits(number: String): String = number.filter { it in '0'..'9' }

/**
 * Dieselbe Nummer, einmal mit und einmal ohne Landesvorwahl: 0985 555 021 und +595 985 555 021.
 * Ab acht Ziffern zählt das Ende, kurze Nummern wie 911 müssen genau gleich sein.
 */
fun sameNumber(a: String, b: String): Boolean {
    val x = digits(a)
    val y = digits(b)
    if (x.isEmpty() || y.isEmpty()) return false
    return numberKey(a) == numberKey(b) && (x.length >= 8) == (y.length >= 8)
}

/** Gleicher Schlüssel, gleiche Nummer. Zum schnellen Nachschlagen. Codes mit * oder # bleiben ganz. */
fun numberKey(number: String): String {
    if (number.any { it == '*' || it == '#' }) return number.filter { it in "0123456789*#" }
    val d = digits(number)
    return if (d.length >= 8) d.takeLast(8) else d
}

/** Klein und ohne Akzente, damit "benitez" auch Benítez findet. */
fun plain(text: String): String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).filter { it.category != CharCategory.NON_SPACING_MARK }.replace("ß", "ss")

private const val KEYS = "22233344455566677778889999"

/** Tasten eines Wählfelds für einen Namen, Unbekanntes wird zu einem Leerzeichen. */
fun keys(name: String): String = plain(name).map { c -> if (c in 'a'..'z') KEYS[c - 'a'] else if (c in '0'..'9') c else ' ' }.joinToString("")

/** Passt die Eingabe am Wählfeld zu diesem Namen? Jedes Wort darf der Anfang sein, auch über mehrere Wörter: 262 findet "Ana Benítez" über an-b. */
fun nameMatches(name: String, typed: String): Boolean {
    if (typed.isEmpty() || typed.any { it !in '0'..'9' }) return false
    val words = keys(name).split(' ').filter { it.isNotEmpty() }
    fun from(word: Int, rest: String): Boolean {
        if (rest.isEmpty()) return true
        if (word >= words.size) return false
        val w = words[word]
        var n = 0
        while (n < w.length && n < rest.length && w[n] == rest[n]) n++
        for (used in n downTo 1) if (used == rest.length || from(word + 1, rest.drop(used))) return true
        return false
    }
    return words.indices.any { from(it, typed) }
}

fun initial(name: String): String = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#"

/** Feste Farbe zu einem Namen, damit man Leute wiedererkennt. */
fun faceColor(name: String): String = plain(name).fold(7) { h, c -> (h xor c.code) * 0x01000193 }.let { COLORS[Math.floorMod(it xor (it ushr 15), COLORS.size)] }
