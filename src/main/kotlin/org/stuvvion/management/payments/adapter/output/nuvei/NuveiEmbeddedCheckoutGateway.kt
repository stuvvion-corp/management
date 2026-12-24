package org.stuvvion.management.payments.adapter.output.nuvei

import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.stuvvion.management.payments.application.port.output.EmbeddedCheckoutGateway
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.ProviderPaymentStatus
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/**
 * Checkout de Nuvei Ecuador (Paymentez): `POST {cardsBaseUrl}/v2/transaction/init_reference/` devuelve la referencia con la que el navegador abre
 * el modal. Nuvei pide la tarjeta y resuelve 3DS y OTP; la tarjeta no queda guardada.
 */
class NuveiEmbeddedCheckoutGateway(private val web: NuveiHttp, private val config: NuveiConfig) : EmbeddedCheckoutGateway {
    override val provider = PaymentProvider.NUVEI
    override val environment = if ("-stg." in config.cardsBaseUrl) "stg" else "prod"

    override suspend fun createReference(payment: Payment, userId: String, payerEmail: String): String {
        val reply = web.post(config.cardsBaseUrl.trimEnd('/') + "/v2/transaction/init_reference/", buildBody(payment, userId, payerEmail))
        if (reply.status !in 200..299) throw PaymentProviderException("nuvei_http_${reply.status}")
        val root = try { Json.parseToJsonElement(reply.body).jsonObject } catch (_: Exception) { null }
        return root?.str("reference") ?: throw PaymentProviderException("nuvei_bad_response")
    }

    internal fun buildBody(payment: Payment, userId: String, email: String): String = JsonObject(mapOf(
        "locale" to JsonPrimitive("es"),
        "order" to JsonObject(NuveiOrder.of(payment, config.vatPercent) + ("installments_type" to JsonPrimitive(0))),
        "user" to JsonObject(mapOf("id" to JsonPrimitive(userId), "email" to JsonPrimitive(email.take(250)))),
        "conf" to JsonObject(mapOf("theme" to JsonObject(theme()))),
    )).toString()

    private fun theme() = listOfNotNull(
        config.logoUrl?.let { "logo" to JsonPrimitive(it) }, "primary_color" to JsonPrimitive("#18181b"), "secondary_color" to JsonPrimitive("#545454"),
    ).toMap()

    override suspend fun fetchTransaction(payment: Payment, transactionId: String): ProviderPaymentStatus {
        val reply = web.get(config.cardsBaseUrl.trimEnd('/') + "/v2/transaction/" + URLEncoder.encode(transactionId, Charsets.UTF_8) + "/")
        if (reply.status !in 200..299) throw PaymentProviderException("nuvei_http_${reply.status}")
        val tx = try { Json.parseToJsonElement(reply.body).jsonObject["transaction"]?.jsonObject } catch (_: Exception) { null }
        // El id lo manda el navegador: solo vale si la transacción es de este cobro.
        if (tx?.str("dev_reference") != payment.id.toString()) return ProviderPaymentStatus.Open
        return NuveiPaymentStatusGateway.parse(transactionId, reply.body)
    }

    private fun JsonObject.str(k: String): String? = this[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.takeIf { it.isNotBlank() }
}
