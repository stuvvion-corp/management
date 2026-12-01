package org.stuvvion.management.payments.adapter.output.stripe

import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.springframework.http.MediaType
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.reactive.function.BodyInserters
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.payments.application.port.output.CheckoutGateway
import org.stuvvion.management.payments.application.result.ProviderCheckout
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.service.ReturnUrl
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/**
 * Stripe Checkout (página alojada) en modo "payment": POST /v1/checkout/sessions, form-encoded, Basic auth con la clave secreta.
 * La clave idempotente es el id del cobro. El cobro se concilia por client_reference_id. Nunca se registra ni se devuelve el cuerpo de error.
 */
class StripeCheckoutGateway(private val web: WebClient, private val secretKey: String, private val apiVersion: String?) : CheckoutGateway {
    override val provider = PaymentProvider.STRIPE

    override suspend fun createCheckout(payment: Payment, successUrl: String, cancelUrl: String, payerEmail: String?, expiresAt: Instant): ProviderCheckout {
        val form = LinkedMultiValueMap<String, String>()
        fun put(k: String, v: String) = form.add(k, v)
        put("mode", "payment")
        put("success_url", ReturnUrl.withPayment(successUrl, payment.id))
        put("cancel_url", ReturnUrl.withPayment(cancelUrl, payment.id))
        put("client_reference_id", payment.id.toString())
        put("line_items[0][quantity]", "1")
        put("line_items[0][price_data][currency]", payment.currency.lowercase())
        put("line_items[0][price_data][unit_amount]", payment.amountMinor.toString())
        put("line_items[0][price_data][product_data][name]", payment.description)
        put("metadata[payment_id]", payment.id.toString())
        put("metadata[purpose]", payment.purpose.name)
        put("payment_intent_data[metadata][payment_id]", payment.id.toString())
        put("expires_at", expiresAt.epochSecond.toString())
        payerEmail?.let { put("customer_email", it) }

        val (status, text) = try {
            withTimeout(TIMEOUT.toMillis()) {
                web.post().uri("/v1/checkout/sessions")
                    .headers { h ->
                        h.setBasicAuth(secretKey, "")
                        h.set("Idempotency-Key", payment.id.toString())
                        apiVersion?.let { h.set("Stripe-Version", it) }
                    }
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(BodyInserters.fromFormData(form))
                    .exchangeToMono { r -> r.bodyToMono(String::class.java).defaultIfEmpty("").map { r.statusCode().value() to it } }
                    .awaitSingle()
            }
        } catch (e: Exception) {
            throw PaymentProviderException("stripe_unreachable")
        }
        if (status !in 200..299) throw PaymentProviderException("stripe_http_$status")
        val json = try { Json.parseToJsonElement(text).jsonObject } catch (_: Exception) { throw PaymentProviderException("stripe_bad_response") }
        val url = json["url"]?.jsonPrimitive?.contentOrNull ?: throw PaymentProviderException("stripe_bad_response")
        return ProviderCheckout(json["id"]?.jsonPrimitive?.contentOrNull, url)
    }

    private companion object { val TIMEOUT: Duration = Duration.ofSeconds(15) }
}
