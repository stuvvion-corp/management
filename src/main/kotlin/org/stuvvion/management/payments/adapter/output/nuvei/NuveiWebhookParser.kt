package org.stuvvion.management.payments.adapter.output.nuvei

import java.util.UUID
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.stuvvion.management.payments.application.command.WebhookRequest
import org.stuvvion.management.payments.application.port.output.WebhookParser
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderEvent
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.payments.domain.model.WebhookParse
import org.stuvvion.management.payments.domain.service.MinorUnits

/**
 * Webhook de Nuvei Ecuador (Paymentez): POST JSON. Se autentica con `transaction.stoken`.
 * Pagado = status 1 + status_detail 3 (única validación de aprobado según Nuvei). status 4 = rechazado (el cliente puede reintentar en el enlace),
 * status 5 = expirado. status_detail 7 (reembolso) o 29 (anulada) = dinero devuelto; se confirma consultando a Nuvei antes de registrarlo.
 * El reembolso parcial (34), los pendientes y el resto se ignoran.
 */
class NuveiWebhookParser(private val appCode: String, private val appKey: String) : WebhookParser {
    override val provider = PaymentProvider.NUVEI

    override fun parse(request: WebhookRequest): WebhookParse {
        if (appCode.isBlank() || appKey.isBlank()) return WebhookParse.Rejected
        val root = try { Json.parseToJsonElement(request.body).jsonObject } catch (_: Exception) { return WebhookParse.Rejected }
        val tx = root["transaction"] as? JsonObject ?: return WebhookParse.Rejected
        val id = tx.str("id") ?: return WebhookParse.Rejected
        val stoken = tx.str("stoken") ?: return WebhookParse.Rejected
        val userId = (root["user"] as? JsonObject)?.str("id") ?: return WebhookParse.Rejected
        if (tx.str("application_code") != appCode) return WebhookParse.Rejected
        if (!NuveiAuth.stokenMatches(stoken, id, appCode, userId, appKey)) return WebhookParse.Rejected

        val status = tx.str("status")?.toIntOrNull() ?: return WebhookParse.Ignored
        val detail = tx.str("status_detail")?.toIntOrNull()
        val outcome = when {
            detail == 7 || detail == 29 -> WebhookOutcome.REVERSED
            status == 1 && detail == 3 -> WebhookOutcome.SUCCEEDED
            status == 4 -> WebhookOutcome.DECLINED
            status == 5 -> WebhookOutcome.EXPIRED
            else -> return WebhookParse.Ignored
        }
        val paymentId = tx.str("dev_reference")?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return WebhookParse.Ignored
        // Ecuador cobra en USD (2 decimales). Un importe ilegible en un pago aprobado nunca se da por bueno.
        val amount = tx.str("amount")?.let { MinorUnits.toMinor(it, "USD") }
        if (outcome == WebhookOutcome.SUCCEEDED && amount == null) return WebhookParse.Ignored
        return WebhookParse.Verified(ProviderEvent(paymentId, outcome, id, amount, null, tx.str("authorization_code")?.take(64)))
    }

    private fun JsonObject.str(k: String): String? = this[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.takeIf { it.isNotBlank() }
}
