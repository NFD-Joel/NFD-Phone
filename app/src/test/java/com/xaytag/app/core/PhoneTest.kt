package com.xaytag.app.core

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class PhoneTest {
    private val zone = ZoneId.of("America/Asuncion")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private fun call(id: Long, number: String, type: CallType, time: String, seconds: Long = 60) = CallEntry(id, number, type, at(time), if (type == CallType.IN || type == CallType.OUT) seconds else 0)

    @Test fun numbers() {
        assertTrue(sameNumber("0985 555 021", "+595 985 555021")); assertTrue(sameNumber("+595-985-555-021", "00595985555021"))
        assertFalse(sameNumber("0985 555 021", "0985 555 022")); assertFalse(sameNumber("911", "0985 555 911")); assertTrue(sameNumber("911", "911")); assertFalse(sameNumber("", ""))
        assertEquals("*611#", numberKey("*611#")); assertNotEquals(numberKey("*611#"), numberKey("611"))
    }

    @Test fun keypadSearch() {
        assertTrue(nameMatches("Ana Benítez", "262")); assertTrue(nameMatches("Ana Benítez", "2364")); assertTrue(nameMatches("Ana Benítez", "26223")); assertFalse(nameMatches("Ana Benítez", "63"))
        assertTrue(nameMatches("Müller", "685537")); assertTrue(nameMatches("Taller 24 Horas", "24")); assertFalse(nameMatches("Ana", "")); assertFalse(nameMatches("Ana", "2*")); assertFalse(nameMatches("李", "2"))
        assertEquals("B", initial(" benítez")); assertEquals("#", initial("?")); assertEquals(faceColor("Ana"), faceColor("ANA"))
    }

    @Test fun groups() {
        val g = group(listOf(
            call(1, "0985555021", CallType.IN, "2026-12-25T10:00"), call(2, "+595985555021", CallType.OUT, "2026-12-25T10:05"), call(3, "0985555021", CallType.MISSED, "2026-12-25T10:10"),
            call(4, "", CallType.MISSED, "2026-12-25T11:00"), call(5, "", CallType.MISSED, "2026-12-25T11:01"), call(6, "0985555021", CallType.IN, "2026-12-24T23:59"),
        ), zone)
        assertEquals(listOf(listOf(5L, 4L), listOf(3L), listOf(2L, 1L), listOf(6L)), g.map { x -> x.calls.map { it.id } })
    }

    @Test fun recordings() {
        assertEquals(at("2026-12-25T14:32:05"), recordingStart("CallRecord_20261225-143205_+595985555021.m4a", 1, 1, zone)); assertEquals(at("2026-12-25T14:32:05"), recordingStart("2026-12-25 14.32.05 Ana.ogg", 1, 1, zone))
        assertEquals(9_000, recordingStart("Ana 0985555021123456.m4a", 10_000, 1_000, zone))
        val calls = listOf(call(1, "1", CallType.OUT, "2026-12-25T14:32", 360), call(2, "2", CallType.IN, "2026-12-25T15:00", 30), call(3, "3", CallType.MISSED, "2026-12-25T14:33"))
        fun rec(id: Long, t: String) = Recording(id, "", at(t), 1000, 1)
        val m = match(calls, listOf(rec(10, "2026-12-25T14:33"), rec(11, "2026-12-25T14:36"), rec(12, "2026-12-25T15:00:10"), rec(13, "2026-12-25T18:00"), rec(14, "2026-12-25T09:00")))
        assertEquals(mapOf(1L to listOf(10L, 11L), 2L to listOf(12L)), m.mapValues { (_, l) -> l.map { it.id } })
    }

    @Test fun blocking() {
        val open = BlockRules(false, false, setOf(numberKey("0985 555 077")))
        assertEquals(Verdict.BLOCK, judge("+595985555077", open, true, true)); assertEquals(Verdict.ALLOW, judge("", open, false, false)); assertEquals(Verdict.ALLOW, judge("0985555014", open, false, false))
        val strict = BlockRules(true, true, emptySet())
        assertEquals(Verdict.BLOCK, judge("", strict, false, false)); assertEquals(Verdict.BLOCK, judge("0985555014", strict, false, false))
        assertEquals(Verdict.ALLOW, judge("0985555014", strict, true, false)); assertEquals(Verdict.ALLOW, judge("0985555014", strict, false, true))
    }

    @Test fun times() {
        assertEquals("2:14", talkTime(134)); assertEquals("1:01:01", talkTime(3661)); assertEquals("45 sec", roughTime(45)); assertEquals("6 min", roughTime(362)); assertEquals("1 h 5 min", roughTime(3900)); assertEquals("1 h", roughTime(3600))
    }

    @Test fun people() {
        val l = listOf(Person(1, first = "Zoe", last = "Álvarez"), Person(2, first = "ána", last = "Zorn"), Person(3, name = "0985"), Person(4, company = "Motores", phones = listOf(Field("0985 555 021"))))
        assertEquals(listOf(2L, 4L, 1L, 3L), sorted(l, false).map { it.id }); assertEquals(listOf(1L, 4L, 2L, 3L), sorted(l, true).map { it.id })
        assertEquals("A", letter(l[0], true)); assertEquals("#", letter(l[2], false))
        assertEquals(listOf(1L), search(l, "alv zo").map { it.id }); assertEquals(listOf(4L), search(l, "555 02").map { it.id }); assertTrue(search(l, " ").isEmpty())
        assertTrue(isKnown(Person(name = "MOTORES", phones = listOf(Field("+595985555021"))), l)); assertFalse(isKnown(Person(name = "Motores", phones = listOf(Field("0985555099"))), l))
        assertEquals("2003-01-20", birthDate("20030120").toString()); assertEquals("1600-02-29", birthDate("--02-29").toString()); assertNull(birthDate("soon"))
    }

    @Test fun vcards() {
        val photo = java.util.Base64.getEncoder().encodeToString(ByteArray(300) { it.toByte() })
        val text = "BEGIN:VCARD\r\nVERSION:2.1\r\nN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:Ben=C3=ADtez;Ana;;;\r\nFN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:Ana Ben=\r\n=C3=ADtez\r\nTEL;CELL;PREF:0985-555-021\r\nTEL;WORK:071 555\r\nTEL;X-Taller:123\r\n" +
            "NOTE;ENCODING=QUOTED-PRINTABLE:a=0Ab=3Dc\r\nBDAY:2003-01-20\r\nX-ANDROID-CUSTOM:vnd.android.cursor.item/nickname;Anita;1;;;;;;;;;;;;;\r\nPHOTO;ENCODING=BASE64;JPEG:${photo.take(74)}\r\n ${photo.drop(74)}\r\n\r\nEND:VCARD\r\n" +
            "BEGIN:VCARD\nVERSION:3.0\nPRODID:-//Apple Inc.//iPhone\nN:Krause;Martin;;;\nFN:Martin Krause\nORG:Krause\\, Hijos;\nitem1.TEL;type=IPHONE;type=CELL;type=VOICE;type=pref:+49 171 555\nEMAIL;type=INTERNET;type=HOME:m@example.com\nADR;type=HOME:;;Calle 1\\, 2;Hohenau;Itapúa;6290;Paraguay\nNOTE:one\\ntwo folded\n  here\nEND:VCARD\n" +
            "BEGIN:VCARD\nVERSION:4.0\nFN:Only Name\nTEL;VALUE=uri;TYPE=\"voice,home\":tel:+595-71-555\nBDAY:--0229\nEND:VCARD\nBEGIN:VCARD\nVERSION:3.0\nEND:VCARD\n"
        val c = fromVcf(text)
        assertEquals(3, c.size)
        val a = c[0].person
        assertEquals("Ana", a.first); assertEquals("Benítez", a.last); assertEquals("Ana Benítez", a.name); assertEquals("a\nb=c", a.note); assertEquals("2003-01-20", a.birthday)
        assertEquals(listOf(Field("0985-555-021", "Mobile"), Field("071 555", "Work"), Field("123", "Taller")), a.phones)
        assertEquals(300, c[0].photo!!.size); assertEquals("Anita", c[0].extra.single()[1])
        val m = c[1].person
        assertEquals("Krause, Hijos", m.company); assertEquals("Calle 1, 2\n6290 Hohenau\nItapúa\nParaguay", m.places.single().value); assertEquals("one\ntwo folded here", m.note); assertEquals("Mobile", m.phones.single().label); assertEquals("Home", m.mails.single().label)
        val o = c[2].person
        assertEquals("Only Name", o.first); assertEquals(Field("+595-71-555", "Home"), o.phones.single()); assertEquals("1600-02-29", birthDate(o.birthday).toString())
        assertFalse(a.starred); assertTrue(fromVcf(starAll(text)).all { it.person.starred && it.person.heading.isNotEmpty() }); assertEquals(3, fromVcf(starAll(text)).size)
        assertTrue(fromVcf("hello").isEmpty())
    }
}
