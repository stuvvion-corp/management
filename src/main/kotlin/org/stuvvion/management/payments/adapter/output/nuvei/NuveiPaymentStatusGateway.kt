package org.stuvvion.management.payments.adapter.output.nuvei

import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.stuvvion.management.payments.application.port.output.PaymentStatusGateway
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderPaymentStatus
import org.stuvvion.management.payments.domain.service.MinorUnits
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/**
 * `GET {cardsBaseUrl}/v2/transaction/{id}/` para los cobros con tarjeta que quedaron en revisión. Paymentez solo consulta por id de transacción:
 * un Link to Pay sin webhook, o un intento cuya respuesta se perdió, no se pueden consultar y se revisan a mano.
 */
class NuveiPaymentStatusGateway(private val web: NuveiHttp, private val config: NuveiConfig) : PaymentStatusGateway {
    override val provider = PaymentProvider.NUVEI

    override fun supports(payment: Payment) = payment.cardAttemptReference != null

    override suspend fun fetchStatus(payment: Payment): ProviderPaymentStatus {
        val id = payment.cardAttemptReference ?: throw PaymentProviderException("no_provider_transaction")
        val reply = web.get(config.cardsBaseUrl.trimEnd('/') + "/v2/transaction/" + URLEncoder.encode(id, Charsets.UTF_8) + "/")
        if (reply.status !in 200..299) throw PaymentProviderException("nuvei_http_${reply.status}")
        return parse(id, reply.body)
    }

    companion object {
        internal fun parse(id: String, body: String): ProviderPaymentStatus {
            val tx = try { Json.parseToJsonElement(body).jsonObject["transaction"]?.jsonObject } catch (_: Exception) { null }
                ?: throw PaymentProviderException("nuvei_bad_response")
            val status = tx.str("status")
            return when {
                // Un importe ilegible en un pago aprobado nunca se da por bueno.
                status == "success" && tx.str("status_detail") == "3" -> ProviderPaymentStatus.Paid(id,
                    tx.str("amount")?.let { MinorUnits.toMinor(it, "USD") } ?: throw PaymentProviderException("nuvei_bad_response"),
                    "USD", tx.str("authorization_code")?.take(64))
                status == "failure" || status == "cancelled" -> ProviderPaymentStatus.Declined(id)
                else -> ProviderPaymentStatus.Open
            }
        }

        private fun JsonObject.str(k: String): String? = this[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.takeIf { it.isNotBlank() }
    }
}
