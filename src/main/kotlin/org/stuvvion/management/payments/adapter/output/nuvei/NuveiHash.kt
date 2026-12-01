package org.stuvvion.management.payments.adapter.output.nuvei

import java.security.MessageDigest

/** SHA-256 (recomendado) o MD5 según la configuración del sitio en Nuvei. Resultado en hexadecimal minúscula. */
class NuveiHash(private val algorithm: String) {
    init { require(algorithm == "SHA-256" || algorithm == "MD5") { "unsupported hash algorithm" } }

    fun hex(input: String): String = MessageDigest.getInstance(algorithm).digest(input.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
