package org.stuvvion.management.payments.adapter.output.stripe

import java.time.Duration
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.withTimeout
import org.springframework.http.MediaType
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.reactive.function.BodyInserters
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/** Cliente HTTP mínimo de Stripe (Basic auth con la clave secreta, formularios). Nunca registra cuerpos ni cabeceras. */
class StripeHttp(private val web: WebClient, private val secretKey: String, private val apiVersion: String?) {
    data class Reply(val status: Int, val body: String)

    suspend fun post(path: String, form: LinkedMultiValueMap<String, String>, idempotencyKey: String): Reply = call {
        web.post().uri(path).headers { it.setBasicAuth(secretKey, ""); it.set("Idempotency-Key", idempotencyKey); apiVersion?.let { v -> it.set("Stripe-Version", v) } }
            .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(BodyInserters.fromFormData(form))
            .exchangeToMono { r -> r.bodyToMono(String::class.java).defaultIfEmpty("").map { Reply(r.statusCode().value(), it) } }.awaitSingle()
    }

    suspend fun get(path: String): Reply = call {
        web.get().uri(path).headers { it.setBasicAuth(secretKey, ""); apiVersion?.let { v -> it.set("Stripe-Version", v) } }
            .exchangeToMono { r -> r.bodyToMono(String::class.java).defaultIfEmpty("").map { Reply(r.statusCode().value(), it) } }.awaitSingle()
    }

    private suspend fun call(block: suspend () -> Reply): Reply = try { withTimeout(TIMEOUT.toMillis()) { block() } } catch (_: Exception) { throw PaymentProviderException("stripe_unreachable") }

    private companion object { val TIMEOUT: Duration = Duration.ofSeconds(15) }
}
