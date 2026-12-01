package org.stuvvion.management.payments.adapter.output.stripe

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.stuvvion.management.payments.application.port.output.PaymentStatusGateway
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderPaymentStatus
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/** GET /v1/checkout/sessions/{id}: payment_status=paid → pagado; status=expired → expirado; otro → abierto. */
class StripePaymentStatusGateway(private val http: StripeHttp) : PaymentStatusGateway {
    override val provider = PaymentProvider.STRIPE

    override suspend fun fetchStatus(payment: Payment): ProviderPaymentStatus {
        val sessionId = payment.providerSessionId ?: throw PaymentProviderException("no_provider_session")
        val reply = http.get("/v1/checkout/sessions/" + sessionId)
        if (reply.status !in 200..299) throw PaymentProviderException("stripe_http_${reply.status}")
        val json = try { Json.parseToJsonElement(reply.body).jsonObject } catch (_: Exception) { throw PaymentProviderException("stripe_bad_response") }
        return when {
            json["payment_status"]?.jsonPrimitive?.contentOrNull == "paid" -> ProviderPaymentStatus.Paid(
                json["payment_intent"]?.jsonPrimitive?.contentOrNull ?: json["id"]?.jsonPrimitive?.contentOrNull,
                json["amount_total"]?.jsonPrimitive?.longOrNull, json["currency"]?.jsonPrimitive?.contentOrNull,
            )
            json["status"]?.jsonPrimitive?.contentOrNull == "expired" -> ProviderPaymentStatus.Expired
            else -> ProviderPaymentStatus.Open
        }
    }
}
