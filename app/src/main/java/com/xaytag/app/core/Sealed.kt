package com.xaytag.app.core

import java.io.IOException
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/*
 * Gesperrte Einträge in der Sicherung. In jeder App MAGIC und INFO anpassen und danach nie mehr ändern.
 *
 * MAGIC (8) | Durchläufe (4) | Salz zum Passwort (16) | Salz der Datei (32) | Inhalt mit AES-256-GCM
 *   Schlüssel: PBKDF2-HMAC-SHA256 aus dem Passwort, daraus per HKDF ein eigener für jede Datei.
 *   Weil jeder Schlüssel nur einmal benutzt wird, darf die Nonce fest sein. Der Kopf ist mit geprüft.
 */
private val MAGIC = "NFDTPL01".toByteArray()
private const val INFO = "nfd-template locked"
private const val HEAD = 60
const val SEALED_EXT = "nfdlock"

class WrongPassword : IOException("Wrong password")

/** Aus dem Passwort berechneter Schlüssel. Das Passwort selbst wird nirgends gespeichert. */
class Secret(val iterations: Int, val salt: ByteArray, val key: ByteArray) {
    companion object {
        const val ITERATIONS = 600_000

        fun create(password: String, iterations: Int = ITERATIONS) = of(password, iterations, ByteArray(16).also(SecureRandom()::nextBytes))

        fun of(password: String, iterations: Int, salt: ByteArray): Secret {
            // Gleiche Zeichen können auf Tastaturen verschieden zusammengesetzt sein.
            val spec = PBEKeySpec(Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray(), salt, iterations, 256)
            return try {
                Secret(iterations, salt, SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
            } finally {
                spec.clearPassword()
            }
        }
    }
}

object Sealed {
    fun matches(data: ByteArray) = data.size > HEAD && data.copyOf(8).contentEquals(MAGIC)

    private fun cipher(mode: Int, secret: Secret, head: ByteArray): Cipher {
        fun mac(k: ByteArray, vararg parts: ByteArray) = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(k, "HmacSHA256"))
            parts.forEach(::update)
            doFinal()
        }
        val key = mac(mac(head.copyOfRange(28, 60), secret.key), INFO.toByteArray(), byteArrayOf(1))
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, ByteArray(12)))
            updateAAD(head)
        }
    }

    fun write(text: String, secret: Secret): ByteArray {
        val head = MAGIC + ByteBuffer.allocate(4).putInt(secret.iterations).array() + secret.salt + ByteArray(32).also(SecureRandom()::nextBytes)
        return head + cipher(Cipher.ENCRYPT_MODE, secret, head).doFinal(text.toByteArray())
    }

    /** Durchläufe und Salz, um aus einem Passwort den passenden Schlüssel zu berechnen. */
    fun head(data: ByteArray): Pair<Int, ByteArray> {
        val rounds = if (matches(data)) ByteBuffer.wrap(data, 8, 4).int else 0
        if (rounds !in 1..20_000_000) throw IOException("Not a locked file")
        return rounds to data.copyOfRange(12, 28)
    }

    fun read(data: ByteArray, secret: Secret): String {
        head(data)
        val head = data.copyOf(HEAD)
        return try {
            String(cipher(Cipher.DECRYPT_MODE, secret, head).doFinal(data, HEAD, data.size - HEAD), Charsets.UTF_8)
        } catch (_: java.security.GeneralSecurityException) {
            // Ein falsches Passwort und eine beschädigte Datei sehen hier gleich aus.
            throw WrongPassword()
        }
    }
}
