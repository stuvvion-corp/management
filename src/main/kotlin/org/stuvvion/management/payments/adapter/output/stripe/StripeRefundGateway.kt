package org.stuvvion.management.payments.adapter.output.stripe

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.springframework.util.LinkedMultiValueMap
import org.stuvvion.management.payments.application.port.output.RefundGateway
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderRefundResult
import org.stuvvion.management.payments.domain.model.Refund
import org.stuvvion.management.payments.domain.model.RefundOutcome
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/**
 * POST /v1/refunds con payment_intent + amount; Idempotency-Key = id del reembolso (repetir la llamada nunca duplica el reembolso).
 * Requiere la referencia pi_… guardada al liquidar el cobro; si solo hay la sesión (cs_…), pasa a MANUAL_REQUIRED.
 * Un 4xx de Stripe (p. ej. charge_already_refunded) es un FAILED definitivo; 5xx/red = resultado desconocido (se reintenta).
 */
class StripeRefundGateway(private val http: StripeHttp) : RefundGateway {
    override val provider = PaymentProvider.STRIPE

    override fun supports(payment: Payment) = payment.providerReference?.startsWith("pi_") == true

    override suspend fun refund(payment: Payment, refund: Refund): ProviderRefundResult {
        val form = LinkedMultiValueMap<String, String>()
        form.add("payment_intent", payment.providerReference!!)
        form.add("amount", refund.amountMinor.toString())
        form.add("metadata[refund_id]", refund.id.toString())
        form.add("metadata[payment_id]", payment.id.toString())
        return parse(http.post("/v1/refunds", form, refund.id.toString()))
    }

    override suspend fun fetchRefund(providerRefundId: String): ProviderRefundResult = parse(http.get("/v1/refunds/" + providerRefundId))

    private fun parse(reply: StripeHttp.Reply): ProviderRefundResult {
        val json = try { Json.parseToJsonElement(reply.body).jsonObject } catch (_: Exception) { JsonObject(emptyMap()) }
        if (reply.status in 400..499) {
            val code = (json["error"] as? JsonObject)?.get("code")?.jsonPrimitive?.contentOrNull ?: "stripe_http_${reply.status}"
            return ProviderRefundResult(RefundOutcome.FAILED, null, code.take(100))
        }
        if (reply.status !in 200..299) throw PaymentProviderException("stripe_http_${reply.status}")
        val id = json["id"]?.jsonPrimitive?.contentOrNull ?: throw PaymentProviderException("stripe_bad_response")
        return when (json["status"]?.jsonPrimitive?.contentOrNull) {
            "succeeded" -> ProviderRefundResult(RefundOutcome.SUCCEEDED, id, null)
            "failed", "canceled" -> ProviderRefundResult(RefundOutcome.FAILED, id, json["failure_reason"]?.jsonPrimitive?.contentOrNull ?: "refund_failed")
            else -> ProviderRefundResult(RefundOutcome.PENDING, id, null) // pending / requires_action
        }
    }
}
