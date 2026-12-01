package org.stuvvion.management.adminauth.domain.service

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** TOTP RFC 6238 (HMAC-SHA1, 6 dígitos, 30 s), compatible con Google Authenticator, Authy, 1Password, etc. */
object Totp {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val STEP_SECONDS = 30L
    private val random = SecureRandom()

    fun newSecret(): String = base32(ByteArray(20).also(random::nextBytes))

    fun otpAuthUri(issuer: String, account: String, secret: String): String =
        "otpauth://totp/" + enc("$issuer:$account") + "?secret=$secret&issuer=" + enc(issuer) + "&algorithm=SHA1&digits=6&period=30"

    fun step(epochSeconds: Long): Long = epochSeconds / STEP_SECONDS

    /** Devuelve el paso (time step) que coincide dentro de ±1 ventana y es posterior a [lastUsedStep]; null si no es válido o es un reuso. */
    fun verify(secret: String, code: String, epochSeconds: Long, lastUsedStep: Long?): Long? {
        if (code.length != 6 || !code.all { it in '0'..'9' }) return null
        val key = decode(secret) ?: return null
        val current = step(epochSeconds)
        for (s in (current - 1)..(current + 1)) {
            if (lastUsedStep != null && s <= lastUsedStep) continue
            if (constantTimeEquals(hotp(key, s), code)) return s
        }
        return null
    }

    internal fun hotp(key: ByteArray, counter: Long): String {
        val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(key, "HmacSHA1")) }
        val h = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array())
        val o = h[h.size - 1].toInt() and 0x0f
        val bin = ((h[o].toInt() and 0x7f) shl 24) or ((h[o + 1].toInt() and 0xff) shl 16) or ((h[o + 2].toInt() and 0xff) shl 8) or (h[o + 3].toInt() and 0xff)
        return (bin % 1_000_000).toString().padStart(6, '0')
    }

    private fun constantTimeEquals(a: String, b: String): Boolean = java.security.MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun enc(v: String): String = java.net.URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20")

    internal fun base32(bytes: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) { sb.append(ALPHABET[(buffer shr (bits - 5)) and 31]); bits -= 5 }
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    internal fun decode(s: String): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in s.uppercase().trimEnd('=')) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) { out.write((buffer shr (bits - 8)) and 0xff); bits -= 8 }
        }
        return out.toByteArray()
    }
}
