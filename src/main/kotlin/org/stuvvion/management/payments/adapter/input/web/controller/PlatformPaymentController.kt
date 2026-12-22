package org.stuvvion.management.payments.adapter.input.web.controller

import jakarta.validation.Valid
import java.net.URI
import java.time.Clock
import java.time.Duration
import java.util.UUID
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.payments.adapter.input.web.dto.request.ConfirmManualRefundRequest
import org.stuvvion.management.payments.adapter.input.web.dto.request.RefundPaymentRequest
import org.stuvvion.management.payments.adapter.input.web.dto.response.PaymentPageResponse
import org.stuvvion.management.payments.adapter.input.web.dto.response.PaymentResponse
import org.stuvvion.management.payments.adapter.input.web.dto.response.ReconcileResponse
import org.stuvvion.management.payments.adapter.input.web.dto.response.RefundResponse
import org.stuvvion.management.payments.adapter.input.web.mapper.toResponse
import org.stuvvion.management.payments.application.command.RefundPaymentCommand
import org.stuvvion.management.payments.application.port.input.ConfirmManualRefund
import org.stuvvion.management.payments.application.port.input.QueryPayments
import org.stuvvion.management.payments.application.port.input.ReconcilePayments
import org.stuvvion.management.payments.application.port.input.RefundPayment
import org.stuvvion.management.payments.application.query.ListPaymentsQuery
import org.stuvvion.management.payments.application.query.PaymentCursor
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentStatus
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.domain.exception.InvalidInputException

/** Consulta de cobros, reembolsos y conciliación (solo plataforma). Reembolsar exige scope payments:refund + aprobación de otra persona. */
@RestController
@RequestMapping("/api/v1/platform/payments")
class PlatformPaymentController(
    private val query: QueryPayments,
    private val refund: RefundPayment,
    private val confirmRefund: ConfirmManualRefund,
    private val reconcile: ReconcilePayments,
    private val clock: Clock,
) {
    @GetMapping
    suspend fun list(
        @RequestParam(required = false) organizationId: UUID?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) provider: String?,
        /** Solo cobros creados hace más de N minutos (p. ej. PENDING de Nuvei que requieren revisión manual). */
        @RequestParam(required = false) olderThanMinutes: Long?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "50") limit: Int,
    ): PaymentPageResponse {
        val decoded = cursor?.let { CursorCodec.decode(it) }?.let { PaymentCursor(it.first, it.second) }
        val page = query.list(ListPaymentsQuery(
            organizationId, status?.let { enumOf<PaymentStatus>(it, "status") }, provider?.let { enumOf<PaymentProvider>(it, "provider") },
            olderThanMinutes?.let { clock.instant().minus(Duration.ofMinutes(it)) }, decoded, limit,
        ))
        val refunded = query.refundedTotals(page.items.map { it.id })
        return PaymentPageResponse(page.items.map { it.toResponse(refunded[it.id] ?: 0) }, page.next?.let { CursorCodec.encode(it.createdAt, it.id) })
    }

    @GetMapping("/{id}")
    suspend fun get(@PathVariable id: UUID): PaymentResponse = query.get(id).let { it.toResponse(query.refundedTotals(listOf(it.id))[it.id] ?: 0) }

    @GetMapping("/{id}/refunds")
    suspend fun refunds(@PathVariable id: UUID): List<RefundResponse> = query.refunds(id).map { it.toResponse() }

    @PostMapping("/{id}/refunds")
    suspend fun refund(
        @PathVariable id: UUID, @Valid @RequestBody body: RefundPaymentRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): ResponseEntity<RefundResponse> {
        val saved = refund.refund(RefundPaymentCommand(id, body.amountMinor, body.reason!!, body.requestKey!!, body.approvalId), RequestContext.actor(jwt), RequestContext.correlationId(correlationId))
        return ResponseEntity.created(URI.create("/api/v1/platform/payments/$id/refunds")).body(saved.toResponse())
    }

    @PostMapping("/refunds/{refundId}/confirm-manual")
    suspend fun confirmManual(
        @PathVariable refundId: UUID, @Valid @RequestBody body: ConfirmManualRefundRequest, @AuthenticationPrincipal jwt: Jwt,
        @RequestHeader("X-Correlation-Id", required = false) correlationId: String?,
    ): RefundResponse = confirmRefund.confirm(refundId, body.reference!!, RequestContext.actor(jwt), RequestContext.correlationId(correlationId)).toResponse()

    @PostMapping("/reconcile")
    suspend fun reconcileNow(): ReconcileResponse = reconcile.reconcile().toResponse()

    private inline fun <reified E : Enum<E>> enumOf(value: String, field: String): E =
        enumValues<E>().firstOrNull { it.name.equals(value.trim(), ignoreCase = true) } ?: throw InvalidInputException("invalid $field")
}
