package org.stuvvion.management.organizations.domain.service

import java.security.SecureRandom
import java.text.Normalizer

/** Genera slugs válidos (`^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$`) a partir del nombre que escribe el cliente. */
object CustomerSlugs {
    private val random = SecureRandom()
    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"

    fun from(name: String): String {
        val base = Normalizer.normalize(name, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(40)
            .trim('-')
            .ifEmpty { "org" }
        val suffix = (1..6).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")
        return "$base-$suffix"
    }
}
