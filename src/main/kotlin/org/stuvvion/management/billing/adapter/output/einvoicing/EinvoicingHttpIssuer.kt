package org.stuvvion.management.billing.adapter.output.einvoicing

import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.billing.application.port.output.ElectronicInvoiceIssuer
import org.stuvvion.management.billing.application.result.EmissionRefused
import org.stuvvion.management.billing.application.result.EmissionRequest
import org.stuvvion.management.billing.application.result.EmissionUnavailable
import org.stuvvion.management.billing.application.result.IssuedInvoice
import org.stuvvion.management.serviceauth.api.OrganizationTokens

/** Cliente de `einvoicing` (`/api/v1/invoices`). La organización emisora va en el token. Nunca registra cuerpos: llevan datos fiscales. */
class EinvoicingHttpIssuer(
    private val web: WebClient,
    private val tokens: OrganizationTokens,
    private val issuerOrganizationId: UUID,
    private val emissionPointId: UUID,
    vatPercent: BigDecimal,
) : ElectronicInvoiceIssuer {
    private val vatCode = requireNotNull(VAT_CODES[vatPercent.stripTrailingZeros().toPlainString()]) { "unsupported VAT percent: $vatPercent" }

    private class Reply(val status: Int, val body: ByteArray)

    override suspend fun emit(request: EmissionRequest): IssuedInvoice {
        val reply = call {
            web.post().uri("/api/v1/invoices").headers { it.setBearerAuth(tokens.issueFor(issuerOrganizationId)); it.set("Idempotency-Key", request.idempotencyKey) }
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body(request))
        }
        return parse(reply)
    }

    override suspend fun status(externalId: UUID): IssuedInvoice = parse(get("/api/v1/invoices/{id}", externalId))

    override suspend fun pdf(externalId: UUID): ByteArray = get("/api/v1/invoices/{id}/ride.pdf", externalId).also(::requireSuccess).body

    private suspend fun get(path: String, id: UUID): Reply =
        call { web.get().uri(path, id).headers { it.setBearerAuth(tokens.issueFor(issuerOrganizationId)) } }

    private suspend fun call(request: () -> WebClient.RequestHeadersSpec<*>): Reply = try {
        withTimeout(TIMEOUT.toMillis()) {
            request().exchangeToMono { r -> r.bodyToMono(ByteArray::class.java).defaultIfEmpty(ByteArray(0)).map { Reply(r.statusCode().value(), it) } }.awaitSingle()
        }
    } catch (_: TimeoutCancellationException) {
        throw EmissionUnavailable("einvoicing_timeout")
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        throw EmissionUnavailable("einvoicing_unreachable")
    }

    private fun requireSuccess(reply: Reply) {
        if (reply.status in 200..299) return
        if (reply.status !in 400..499) throw EmissionUnavailable("einvoicing_http_${reply.status}")
        val detail = json(reply)?.str("detail")
        throw EmissionRefused("einvoicing_http_${reply.status}" + (detail?.let { ": $it" } ?: ""), invalidData = reply.status == 422)
    }

    private fun parse(reply: Reply): IssuedInvoice {
        requireSuccess(reply)
        val o = json(reply)
        val id = o?.str("id")?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: throw EmissionUnavailable("einvoicing_bad_response")
        val outcome = when (o.str("state")) {
            "AUTHORIZED" -> IssuedInvoice.Outcome.AUTHORIZED
            "NOT_AUTHORIZED", "RETURNED", "FAILED", "VALIDATION_FAILED" -> IssuedInvoice.Outcome.REJECTED
            else -> IssuedInvoice.Outcome.IN_PROGRESS
        }
        return IssuedInvoice(id, o.str("accessKey"), outcome, o.str("authorizationNumber"),
            o.str("authorizedAt")?.let { runCatching { Instant.parse(it) }.getOrNull() }, o.str("lastError"))
    }

    internal fun body(r: EmissionRequest): String = JsonObject(mapOf(
        "emissionPointId" to JsonPrimitive(emissionPointId.toString()),
        "issueDate" to JsonPrimitive(r.issueDate.toString()),
        "buyer" to JsonObject(mapOf(
            "idType" to JsonPrimitive(r.buyer.idType.sriCode), "id" to JsonPrimitive(r.buyer.idNumber), "name" to JsonPrimitive(r.buyer.legalName),
            "address" to JsonPrimitive(r.buyer.address), "email" to JsonPrimitive(r.buyer.email),
        )),
        "lines" to JsonArray(listOf(JsonObject(mapOf(
            "mainCode" to JsonPrimitive(r.code), "description" to JsonPrimitive(r.description), "quantity" to JsonPrimitive("1"),
            "unitPrice" to JsonPrimitive(money(r.amount.netMinor)), "vat" to JsonPrimitive(vatCode),
        )))),
        "payments" to JsonArray(listOf(JsonObject(mapOf("method" to JsonPrimitive(r.paymentMethod), "total" to JsonPrimitive(money(r.amount.totalMinor)))))),
        "additionalInfo" to JsonObject(r.additionalInfo.mapValues { JsonPrimitive(it.value) }),
    )).toString()

    private fun money(minor: Long) = BigDecimal.valueOf(minor, 2).toPlainString()
    private fun json(reply: Reply): JsonObject? = runCatching { Json.parseToJsonElement(reply.body.decodeToString()).jsonObject }.getOrNull()
    private fun JsonObject.str(k: String): String? = this[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.takeIf { it.isNotBlank() }

    companion object {
        /** El RIDE en PDF puede superar los 256 KB que WebClient admite por defecto. */
        const val MAX_BODY_BYTES = 5 * 1024 * 1024
        private val TIMEOUT: Duration = Duration.ofSeconds(20)
        private val VAT_CODES = mapOf("0" to "ZERO", "5" to "FIVE", "12" to "TWELVE", "13" to "THIRTEEN", "14" to "FOURTEEN", "15" to "FIFTEEN")
    }
}
