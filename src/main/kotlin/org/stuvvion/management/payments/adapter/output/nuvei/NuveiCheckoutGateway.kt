package org.stuvvion.management.payments.adapter.output.nuvei

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.stuvvion.management.payments.application.port.output.CheckoutGateway
import org.stuvvion.management.payments.application.result.ProviderCheckout
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.service.MinorUnits
import org.stuvvion.management.payments.domain.service.ReturnUrl
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/**
 * Nuvei Ecuador (Paymentez) Link to Pay: POST {linkToPayBaseUrl}/linktopay/init_order/ y se redirige al cliente a `data.payment.payment_url`.
 * El resultado llega por webhook (stoken) y se concilia por `dev_reference` (= id del cobro). El cliente puede reintentar en el mismo enlace
 * hasta que expire; el cobro queda PENDING hasta el webhook.
 */
class NuveiCheckoutGateway(private val web: NuveiHttp, private val config: NuveiConfig) : CheckoutGateway {
    override val provider = PaymentProvider.NUVEI

    override suspend fun createCheckout(payment: Payment, successUrl: String, cancelUrl: String, payerEmail: String?, expiresAt: Instant): ProviderCheckout {
        val email = payerEmail ?: config.fallbackEmail ?: throw PaymentProviderException("nuvei_payer_email_required")
        val seconds = Duration.between(Instant.now(), expiresAt).seconds.coerceAtLeast(MIN_EXPIRATION_SECONDS)
        val reply = web.post(config.linkToPayBaseUrl.trimEnd('/') + "/linktopay/init_order/", buildBody(payment, successUrl, cancelUrl, email, seconds))
        if (reply.status !in 200..299) throw PaymentProviderException("nuvei_http_${reply.status}")
        val data = try { Json.parseToJsonElement(reply.body).jsonObject["data"]?.jsonObject } catch (_: Exception) { null }
        val url = data?.get("payment")?.jsonObject?.get("payment_url")?.jsonPrimitive?.contentOrNull ?: throw PaymentProviderException("nuvei_bad_response")
        val orderId = data["order"]?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
        return ProviderCheckout(orderId, url)
    }

    internal fun buildBody(payment: Payment, successUrl: String, cancelUrl: String, email: String, expirationSeconds: Long): String {
        val total = BigDecimal(MinorUnits.toDecimal(payment.amountMinor, payment.currency))
        val taxable = total.divide(BigDecimal.ONE + config.vatPercent.movePointLeft(2), 2, RoundingMode.HALF_UP)
        val vat = total.subtract(taxable)
        val back = ReturnUrl.withPayment(successUrl, payment.id)
        val fail = ReturnUrl.withPayment(cancelUrl, payment.id)
        return JsonObject(mapOf(
            "user" to JsonObject(mapOf(
                "id" to JsonPrimitive(payment.organizationId.toString()), "email" to JsonPrimitive(email.take(250)),
                "name" to JsonPrimitive("Cliente"), "last_name" to JsonPrimitive("STUVVION"),
            )),
            "order" to JsonObject(mapOf(
                "dev_reference" to JsonPrimitive(payment.id.toString()),
                "description" to JsonPrimitive(payment.description.take(250).ifBlank { "STUVVION" }),
                "amount" to JsonPrimitive(total.toDouble()), "vat" to JsonPrimitive(vat.toDouble()),
                "taxable_amount" to JsonPrimitive(taxable.toDouble()), "tax_percentage" to JsonPrimitive(config.vatPercent.toDouble()),
                "installments_type" to JsonPrimitive(0), "currency" to JsonPrimitive(payment.currency),
            )),
            "configuration" to JsonObject(mapOf(
                "partial_payment" to JsonPrimitive(false), "expiration_time" to JsonPrimitive(expirationSeconds),
                "allowed_payment_methods" to JsonArray(listOf(JsonPrimitive("All"))),
                "success_url" to JsonPrimitive(back), "pending_url" to JsonPrimitive(back), "review_url" to JsonPrimitive(back),
                "failure_url" to JsonPrimitive(fail),
            )),
        )).toString()
    }

    private companion object { const val MIN_EXPIRATION_SECONDS = 300L }
}
