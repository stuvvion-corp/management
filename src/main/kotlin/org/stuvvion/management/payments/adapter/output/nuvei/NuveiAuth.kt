package org.stuvvion.management.payments.adapter.output.nuvei

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Cabecera `Auth-Token` de Paymentez: base64("APPLICATION-CODE;UNIX-SECONDS;sha256hex(app_key + unix_seconds)"). Válido ~15 s: se crea por petición. */
object NuveiAuth {
    fun token(appCode: String, appKey: String, epochSeconds: Long): String {
        val uniq = sha256Hex(appKey + epochSeconds)
        return Base64.getEncoder().encodeToString("$appCode;$epochSeconds;$uniq".toByteArray(Charsets.UTF_8))
    }

    fun sha256Hex(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    /** `stoken` del webhook: md5(transaction_id + "_" + application_code + "_" + user_id + "_" + app_key). MD5 lo impone Paymentez (autenticidad, no confidencialidad). */
    fun stoken(transactionId: String, appCode: String, userId: String, appKey: String): String =
        MessageDigest.getInstance("MD5").digest("${transactionId}_${appCode}_${userId}_$appKey".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    /** Algoritmo nuevo de Paymentez, activo por defecto en las cuentas nuevas: HMAC-SHA256(app_key, "transaction_id_application_code_user_id") en hexadecimal. */
    fun hmacStoken(transactionId: String, appCode: String, userId: String, appKey: String): String =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(appKey.toByteArray(Charsets.UTF_8), "HmacSHA256")) }
            .doFinal("${transactionId}_${appCode}_$userId".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    /** Acepta el algoritmo que use la cuenta; la longitud los distingue (64 = HMAC-SHA256, 32 = MD5). */
    fun stokenMatches(received: String, transactionId: String, appCode: String, userId: String, appKey: String): Boolean = when (received.length) {
        64 -> constantTimeEquals(hmacStoken(transactionId, appCode, userId, appKey), received)
        32 -> constantTimeEquals(stoken(transactionId, appCode, userId, appKey), received)
        else -> false
    }

    fun constantTimeEquals(a: String, b: String): Boolean = MessageDigest.isEqual(a.lowercase().toByteArray(Charsets.US_ASCII), b.lowercase().toByteArray(Charsets.US_ASCII))
}
