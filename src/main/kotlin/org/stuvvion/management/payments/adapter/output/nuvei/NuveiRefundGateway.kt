package org.stuvvion.management.payments.adapter.output.nuvei

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.stuvvion.management.payments.application.port.output.RefundGateway
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderRefundResult
import org.stuvvion.management.payments.domain.model.Refund
import org.stuvvion.management.payments.domain.model.RefundOutcome
import org.stuvvion.management.payments.domain.service.MinorUnits
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/**
 * POST {cardsBaseUrl}/v2/transaction/refund/ con transaction.id (+ order.amount si es parcial). Paymentez no ofrece clave de idempotencia ni
 * consulta de reembolsos: un 4xx o `status != success` es FAILED definitivo; 5xx/red = resultado desconocido (excepción, no se marca nada).
 */
class NuveiRefundGateway(private val web: NuveiHttp, private val config: NuveiConfig) : RefundGateway {
    override val provider = PaymentProvider.NUVEI

    override fun supports(payment: Payment) = !payment.providerReference.isNullOrBlank()

    override suspend fun refund(payment: Payment, refund: Refund): ProviderRefundResult {
        val tx = payment.providerReference!!
        val body = JsonObject(buildMap {
            put("transaction", JsonObject(mapOf("id" to JsonPrimitive(tx))))
            if (refund.amountMinor != payment.amountMinor) {
                put("order", JsonObject(mapOf("amount" to JsonPrimitive(MinorUnits.toDecimal(refund.amountMinor, payment.currency).toBigDecimal().toDouble()))))
            }
        }).toString()
        val reply = web.post(config.cardsBaseUrl.trimEnd('/') + "/v2/transaction/refund/", body)
        val json = try { Json.parseToJsonElement(reply.body).jsonObject } catch (_: Exception) { JsonObject(emptyMap()) }
        if (reply.status in 500..599 || reply.status !in 200..499) throw PaymentProviderException("nuvei_http_${reply.status}")
        if (reply.status in 400..499) return ProviderRefundResult(RefundOutcome.FAILED, null, failure(json, "nuvei_http_${reply.status}"))
        return if (json["status"]?.jsonPrimitive?.contentOrNull == "success") ProviderRefundResult(RefundOutcome.SUCCEEDED, tx, null)
        else ProviderRefundResult(RefundOutcome.FAILED, null, failure(json, "refund_failed"))
    }

    /** Paymentez no expone consulta de reembolsos; como nunca devolvemos PENDING, esto no debería invocarse. */
    override suspend fun fetchRefund(providerRefundId: String): ProviderRefundResult = throw PaymentProviderException("nuvei_refund_lookup_unsupported")

    private fun failure(json: JsonObject, fallback: String): String =
        ((json["error"] as? JsonObject)?.get("type") ?: json["detail"])?.jsonPrimitive?.contentOrNull?.take(100) ?: fallback
}
