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
import org.stuvvion.management.shared.domain.exception.PaymentProviderException

/**
 * Reembolso TOTAL vía `POST {cardsBaseUrl}/v2/transaction/refund/`. Paymentez no ofrece clave de idempotencia, así que la seguridad ante un corte
 * de red se obtiene consultando el estado de la transacción (`GET /v2/transaction/{id}`) ANTES y DESPUÉS del POST:
 *  - antes: si ya figura reembolsada (status_detail 7) → SUCCEEDED sin volver a llamar; si no está aprobada → FAILED;
 *  - tras un resultado desconocido (5xx / timeout): se vuelve a consultar; reembolsada → SUCCEEDED; sigue aprobada → se devuelve PENDING con el id,
 *    y el conciliador ([fetchRefund]) lo resuelve solo: reembolsada → SUCCEEDED; sigue aprobada pasado el plazo del conciliador → FAILED para pedir otro.
 * Los reembolsos parciales no están soportados con Link to Pay en Ecuador: se rechazan (FAILED `partial_refund_not_supported`).
 */
class NuveiRefundGateway(private val web: NuveiHttp, private val config: NuveiConfig) : RefundGateway {
    override val provider = PaymentProvider.NUVEI

    override fun supports(payment: Payment) = !payment.providerReference.isNullOrBlank()

    override suspend fun refund(payment: Payment, refund: Refund): ProviderRefundResult {
        val tx = payment.providerReference!!
        if (refund.amountMinor != payment.amountMinor) return ProviderRefundResult(RefundOutcome.FAILED, null, "partial_refund_not_supported")
        when (val before = lookup(tx)) {
            Lookup.Refunded -> return ProviderRefundResult(RefundOutcome.SUCCEEDED, tx, null)
            Lookup.Paid -> Unit
            is Lookup.Other -> return ProviderRefundResult(RefundOutcome.FAILED, null, "not_refundable_" + before.status.take(40))
        }
        val reply = try {
            web.post(config.cardsBaseUrl.trimEnd('/') + "/v2/transaction/refund/", JsonObject(mapOf("transaction" to JsonObject(mapOf("id" to JsonPrimitive(tx))))).toString())
        } catch (_: PaymentProviderException) { return unknown(tx) }
        val json = parse(reply.body)
        return when {
            reply.status in 500..599 -> unknown(tx)
            reply.status in 400..499 -> failedOrAlreadyDone(tx, failure(json, "nuvei_http_${reply.status}"))
            json["status"]?.jsonPrimitive?.contentOrNull == "success" -> ProviderRefundResult(RefundOutcome.SUCCEEDED, tx, null)
            else -> failedOrAlreadyDone(tx, failure(json, "refund_failed"))
        }
    }

    /** Resuelve un reembolso PENDING consultando a Paymentez; [providerRefundId] = id de la transacción. */
    override suspend fun fetchRefund(providerRefundId: String): ProviderRefundResult = when (val s = lookup(providerRefundId)) {
        Lookup.Refunded -> ProviderRefundResult(RefundOutcome.SUCCEEDED, providerRefundId, null)
        // El conciliador solo consulta reembolsos con más de `reconcile-after` minutos: si sigue aprobada, el reembolso no se aplicó.
        Lookup.Paid -> ProviderRefundResult(RefundOutcome.FAILED, providerRefundId, "refund_not_applied")
        is Lookup.Other -> ProviderRefundResult(RefundOutcome.PENDING, providerRefundId, null)
    }

    private suspend fun unknown(tx: String): ProviderRefundResult = when (runCatching { lookup(tx) }.getOrNull()) {
        Lookup.Refunded -> ProviderRefundResult(RefundOutcome.SUCCEEDED, tx, null)
        else -> ProviderRefundResult(RefundOutcome.PENDING, tx, null) // se concilia solo; nunca se vuelve a llamar al POST sin consultar antes
    }

    /** Un rechazo puede significar "ya estaba reembolsada" (reintento tras éxito perdido): se comprueba antes de darlo por fallido. */
    private suspend fun failedOrAlreadyDone(tx: String, reason: String): ProviderRefundResult =
        if (runCatching { lookup(tx) }.getOrNull() == Lookup.Refunded) ProviderRefundResult(RefundOutcome.SUCCEEDED, tx, null)
        else ProviderRefundResult(RefundOutcome.FAILED, null, reason)

    private sealed interface Lookup {
        data object Paid : Lookup
        data object Refunded : Lookup
        data class Other(val status: String) : Lookup
    }

    private suspend fun lookup(tx: String): Lookup {
        val reply = web.get(config.cardsBaseUrl.trimEnd('/') + "/v2/transaction/" + java.net.URLEncoder.encode(tx, Charsets.UTF_8) + "/")
        if (reply.status !in 200..299) throw PaymentProviderException("nuvei_http_${reply.status}")
        val t = parse(reply.body)["transaction"] as? JsonObject ?: throw PaymentProviderException("nuvei_bad_response")
        val status = t["status"]?.jsonPrimitive?.contentOrNull ?: throw PaymentProviderException("nuvei_bad_response")
        val detail = t["status_detail"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
        return when {
            detail == 7 || detail == 29 -> Lookup.Refunded
            status == "success" && detail == 3 -> Lookup.Paid
            else -> Lookup.Other("$status/${detail ?: "?"}")
        }
    }

    private fun parse(body: String): JsonObject = try { Json.parseToJsonElement(body).jsonObject } catch (_: Exception) { JsonObject(emptyMap()) }

    private fun failure(json: JsonObject, fallback: String): String =
        ((json["error"] as? JsonObject)?.get("type") ?: json["detail"])?.jsonPrimitive?.contentOrNull?.take(100) ?: fallback
}
