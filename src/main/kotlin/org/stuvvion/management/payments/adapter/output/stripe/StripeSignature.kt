package org.stuvvion.management.payments.adapter.output.stripe

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

/**
 * Cabecera Stripe-Signature: "t=<unix>,v1=<hex>[,v1=<hex>...]"; v1 = HMAC-SHA256(secreto, "<t>.<cuerpo crudo>").
 * [VERIFICAR] contra la documentación vigente de Stripe y con `stripe listen` / eventos de prueba.
 */
object StripeSignature {
    fun verify(payload: String, header: String?, secret: String, nowEpochSeconds: Long, toleranceSeconds: Long): Boolean {
        if (header.isNullOrBlank() || secret.isBlank()) return false
        var timestamp: Long? = null
        val candidates = mutableListOf<String>()
        for (part in header.split(',')) {
            val i = part.indexOf('=')
            if (i <= 0) continue
            val key = part.substring(0, i).trim()
            val value = part.substring(i + 1).trim()
            when (key) {
                "t" -> timestamp = value.toLongOrNull()
                "v1" -> candidates += value.lowercase()
            }
        }
        val t = timestamp ?: return false
        if (candidates.isEmpty() || abs(nowEpochSeconds - t) > toleranceSeconds) return false
        val expected = hmacHex(secret, "$t.$payload").toByteArray(Charsets.US_ASCII)
        // Comparación en tiempo constante contra cada firma v1 (Stripe puede enviar varias durante una rotación de secreto).
        return candidates.fold(false) { ok, c -> MessageDigest.isEqual(expected, c.toByteArray(Charsets.US_ASCII)) || ok }
    }

    fun hmacHex(secret: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
