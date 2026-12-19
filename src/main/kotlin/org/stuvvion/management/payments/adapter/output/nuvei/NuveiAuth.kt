package org.stuvvion.management.payments.adapter.output.nuvei

import java.security.MessageDigest
import java.util.Base64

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

    fun constantTimeEquals(a: String, b: String): Boolean = MessageDigest.isEqual(a.lowercase().toByteArray(Charsets.US_ASCII), b.lowercase().toByteArray(Charsets.US_ASCII))
}
