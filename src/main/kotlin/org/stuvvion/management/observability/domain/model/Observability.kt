package org.stuvvion.management.observability.domain.model

import java.time.Duration
import java.time.Instant
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.InvalidInputException

/** [bucket]: tamaño de cada punto de la serie; los días son los de Ecuador. */
enum class Period(val key: String, val length: Duration, val bucket: String) {
    DAY("24h", Duration.ofDays(1), "hour"),
    WEEK("7d", Duration.ofDays(7), "day"),
    MONTH("30d", Duration.ofDays(30), "day");

    companion object {
        fun of(raw: String?): Period = if (raw.isNullOrBlank()) WEEK else entries.firstOrNull { it.key == raw }
            ?: throw InvalidInputException("period must be one of ${entries.joinToString { it.key }}")
    }
}

/** `4xx`, `5xx` o un código concreto. */
data class StatusRange(val from: Int, val to: Int) {
    companion object {
        fun of(raw: String?): StatusRange? {
            if (raw.isNullOrBlank()) return null
            if (raw.length == 3 && raw[0] in '1'..'5' && raw.endsWith("xx", ignoreCase = true)) return (raw[0].digitToInt() * 100).let { StatusRange(it, it + 99) }
            val code = raw.toIntOrNull()?.takeIf { it in 100..599 } ?: throw InvalidInputException("status must be an HTTP code or a class such as 5xx")
            return StatusRange(code, code)
        }
    }
}

/** Quién llama: el equipo de plataforma, un cliente, otra app de STUVVION o nadie identificado (webhooks, inicio de sesión). */
enum class Caller { ADMIN, CUSTOMER, SERVICE, ANONYMOUS }

/** Una petición ya terminada. [client] es la app o cuenta de servicio; de una persona no se guarda quién fue. */
data class RequestLog(
    val requestId: UUID, val caller: Caller, val client: String?, val organizationId: UUID?, val method: String, val route: String,
    val status: Int, val durationMs: Int, val error: String?, val createdAt: Instant,
)

data class RecordedRequest(val id: Long, val request: RequestLog)
data class RouteStats(val method: String, val route: String, val requests: Long, val errors: Long, val p95Ms: Long)
data class CallerStats(val caller: Caller, val client: String?, val requests: Long, val errors: Long)
data class ApiPoint(val at: Instant, val requests: Long, val errors5xx: Long)
data class ApiHealth(
    val requests: Long, val errors4xx: Long, val errors5xx: Long, val p50Ms: Long, val p95Ms: Long,
    val series: List<ApiPoint>, val routes: List<RouteStats>, val callers: List<CallerStats>,
)

/** Cobros por su fecha de inicio. `notCompleted`: caducados o cancelados; una tarjeta rechazada deja el cobro pendiente. */
data class PaymentTotals(val succeeded: Long, val notCompleted: Long, val pending: Long)
data class TaxDocumentTotals(val authorized: Long, val rejected: Long, val pending: Long, val authorizationP50Seconds: Long?)

/** Lo que necesita a una persona ahora mismo, sea de la fecha que sea. */
data class Attention(
    val taxDocumentsRejected: Long, val taxDocumentsDelayed: Long, val taxDocumentsToVoid: Long, val paymentsNotApplied: Long, val receiptsNotSent: Long,
    val refundsManual: Long, val openIncidents: Long,
)
