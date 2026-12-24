package org.stuvvion.management.payments.adapter.output.nuvei

import java.net.ConnectException
import java.net.UnknownHostException
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.withTimeout
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientRequestException
import org.stuvvion.management.shared.domain.exception.PaymentNotSentException
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/** Cliente HTTP mínimo de Paymentez (JSON + Auth-Token por petición). Nunca registra cuerpos ni cabeceras. */
class NuveiHttp(private val web: WebClient, private val config: NuveiConfig, private val clock: Clock) {
    data class Reply(val status: Int, val body: String)

    suspend fun post(url: String, json: String): Reply = try {
        withTimeout(POST_TIMEOUT.toMillis()) {
            web.post().uri(url)
                .headers { it.set("Auth-Token", NuveiAuth.token(config.appCode, config.appKey, clock.instant().epochSecond)) }
                .contentType(MediaType.APPLICATION_JSON).bodyValue(json)
                .exchangeToMono { r -> r.bodyToMono(String::class.java).defaultIfEmpty("").map { Reply(r.statusCode().value(), it) } }.awaitSingle()
        }
    } catch (e: Exception) { throw unreachable(e) }

    suspend fun get(url: String): Reply = try {
        withTimeout(TIMEOUT.toMillis()) {
            web.get().uri(url)
                .headers { it.set("Auth-Token", NuveiAuth.token(config.appCode, config.appKey, clock.instant().epochSecond)) }
                .exchangeToMono { r -> r.bodyToMono(String::class.java).defaultIfEmpty("").map { Reply(r.statusCode().value(), it) } }.awaitSingle()
        }
    } catch (e: Exception) { throw unreachable(e) }

    /** Solo si ni siquiera hubo conexión es seguro repetir un cobro; en cualquier otro corte pudo haberse hecho. */
    private fun unreachable(e: Exception): PaymentProviderException =
        if (e is WebClientRequestException && (e.cause is ConnectException || e.cause is UnknownHostException)) PaymentNotSentException("nuvei_unreachable")
        else PaymentProviderException("nuvei_unreachable")

    private companion object {
        val TIMEOUT: Duration = Duration.ofSeconds(15)
        /** Un débito puede tardar más de 15 s; cortarlo antes deja sin respuesta un cobro que sí se hizo. Menor que los 60 s de Nginx. */
        val POST_TIMEOUT: Duration = Duration.ofSeconds(45)
    }
}
