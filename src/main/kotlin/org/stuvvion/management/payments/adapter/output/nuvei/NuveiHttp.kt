package org.stuvvion.management.payments.adapter.output.nuvei

import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.withTimeout
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/** Cliente HTTP mínimo de Paymentez (JSON + Auth-Token por petición). Nunca registra cuerpos ni cabeceras. */
class NuveiHttp(private val web: WebClient, private val config: NuveiConfig, private val clock: Clock) {
    data class Reply(val status: Int, val body: String)

    suspend fun post(url: String, json: String): Reply = try {
        withTimeout(TIMEOUT.toMillis()) {
            web.post().uri(url)
                .headers { it.set("Auth-Token", NuveiAuth.token(config.appCode, config.appKey, clock.instant().epochSecond)) }
                .contentType(MediaType.APPLICATION_JSON).bodyValue(json)
                .exchangeToMono { r -> r.bodyToMono(String::class.java).defaultIfEmpty("").map { Reply(r.statusCode().value(), it) } }.awaitSingle()
        }
    } catch (_: Exception) { throw PaymentProviderException("nuvei_unreachable") }

    suspend fun get(url: String): Reply = try {
        withTimeout(TIMEOUT.toMillis()) {
            web.get().uri(url)
                .headers { it.set("Auth-Token", NuveiAuth.token(config.appCode, config.appKey, clock.instant().epochSecond)) }
                .exchangeToMono { r -> r.bodyToMono(String::class.java).defaultIfEmpty("").map { Reply(r.statusCode().value(), it) } }.awaitSingle()
        }
    } catch (_: Exception) { throw PaymentProviderException("nuvei_unreachable") }

    private companion object { val TIMEOUT: Duration = Duration.ofSeconds(15) }
}
