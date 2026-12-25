package com.xaytag.app.core

import org.junit.Assert.*
import org.junit.Test

class SealedTest {
    @Test fun opensOnlyWithThePassword() {
        val s = Secret.create("p\u00e4ssword", 1000)
        val data = Sealed.write("secret text", s)
        assertTrue(Sealed.matches(data)); assertFalse(String(data, Charsets.ISO_8859_1).contains("secret"))
        val (rounds, salt) = Sealed.head(data)
        assertEquals("secret text", Sealed.read(data, Secret.of("pa\u0308ssword", rounds, salt)))
        assertThrows(WrongPassword::class.java) { Sealed.read(data, Secret.of("x", rounds, salt)) }
        for (at in listOf(9, 40, data.size - 1)) assertThrows(java.io.IOException::class.java) { Sealed.read(data.clone().also { it[at] = (it[at] + 1).toByte() }, s) }
    }
}
