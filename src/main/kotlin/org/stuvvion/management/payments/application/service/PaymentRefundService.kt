package org.stuvvion.management.payments.application.service

import java.time.Clock
import java.time.Duration
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.approvals.api.ApprovalApi
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.payments.application.command.RefundPaymentCommand
import org.stuvvion.management.payments.application.port.input.ConfirmManualRefund
import org.stuvvion.management.payments.application.port.input.RefundPayment
import org.stuvvion.management.payments.application.port.input.RegisterProviderReversal
import org.stuvvion.management.payments.application.port.output.PaymentRepository
import org.stuvvion.management.payments.application.port.output.RefundGateway
import org.stuvvion.management.payments.application.port.output.RefundRepository
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentStatus
import org.stuvvion.management.payments.domain.model.ProviderRefundResult
import org.stuvvion.management.payments.domain.model.Refund
import org.stuvvion.management.payments.domain.model.RefundOutcome
import org.stuvvion.management.payments.domain.model.RefundStatus
import org.stuvvion.management.payments.domain.service.RefundRules
import org.stuvvion.management.payments.domain.service.ReversalCutoff
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7

/**
 * Reembolsos. Solo plataforma, con aprobación previa de otra persona (uso único) y motivo obligatorio. Idempotente por (pago, requestKey):
 * repetir la solicitud nunca duplica el reembolso, y si el resultado en el proveedor quedó desconocido se reintenta con la misma clave idempotente.
 * Un reembolso NO cambia por sí solo el estado de la factura/instalación: queda registrado y auditado para que finanzas decida.
 */
class PaymentRefundService(
    private val payments: PaymentRepository,
    private val refunds: RefundRepository,
    gateways: List<RefundGateway>,
    private val approvals: ApprovalApi,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
    /** Plazo máximo desde el cobro para reembolsar (≤ 48 h: ventana para anular la factura ante el SRI). */
    private val refundWindow: Duration = Duration.ofHours(48),
    /** Cierre diario tras el cual el reverso por API ya no es posible y la devolución la hace el banco. */
    private val cutoffs: Map<PaymentProvider, ReversalCutoff> = emptyMap(),
    private val listeners: List<org.stuvvion.management.payments.api.RefundSettlementListener> = emptyList(),
) : RefundPayment, ConfirmManualRefund, RegisterProviderReversal {

    private val gatewayByProvider = gateways.associateBy { it.provider }
    private fun now() = clock.instant().truncatedTo(ChronoUnit.MICROS)

    override suspend fun refund(command: RefundPaymentCommand, actor: Actor, correlationId: String?): Refund {
        val reason = RefundRules.requireReason(command.reason)
        val key = RefundRules.requireKey(command.requestKey)
        val (refund, payment, created) = tx.inTransaction {
            val payment = payments.findById(command.paymentId) ?: throw NotFoundException("payment")
            refunds.findByKey(payment.id, key)?.let { existing ->
                if (command.amountMinor != null && command.amountMinor != existing.amountMinor) throw ConflictException("requestKey was already used with another amount")
                return@inTransaction Triple(existing, payment, false)
            }
            payment.settledAt?.let { settled ->
                if (now().isAfter(settled.plus(refundWindow))) {
                    throw ConflictException("the refund window (${refundWindow.toHours()} h from the payment) has elapsed: cancel the invoice and issue a credit note instead")
                }
            }
            val approvalId = command.approvalId ?: throw InvalidInputException("approvalId is required")
            val amount = RefundRules.resolveAmount(payment, command.amountMinor, refunds.committedTotal(payment.id))
            approvals.consume(approvalId, APPROVAL_ACTION, "payment", payment.id.toString(), actor.id)
            val saved = refunds.insertChecked(Refund.request(Uuid7.next(now()), payment, amount, reason, key, actor.id, approvalId, now()), payment.amountMinor)
            audit.record(AuditRecord(actor, "payment.refund.requested", "payment", payment.id.toString(), payment.organizationId, AuditOutcome.SUCCESS, correlationId,
                mapOf("refundId" to saved.id.toString(), "amountMinor" to amount.toString(), "currency" to payment.currency, "approvalId" to approvalId.toString())))
            Triple(saved, payment, true)
        }
        // Un reembolso ya final no se vuelve a tocar; uno PENDING sin id de proveedor (resultado desconocido) se reintenta con la misma clave.
        if (refund.isFinal || refund.status == RefundStatus.MANUAL_REQUIRED || (!created && refund.providerRefundId != null)) return refund
        return dispatch(refund, payment, actor, correlationId)
    }

    private suspend fun dispatch(refund: Refund, payment: Payment, actor: Actor, correlationId: String?): Refund {
        val gateway = gatewayByProvider[payment.provider]?.takeIf { it.supports(payment) }
        if (gateway != null && pastCutoff(payment)) {
            // Un intento anterior con resultado desconocido pudo aplicarse: se consulta antes de pedir la devolución al banco.
            val before = gateway.fetchRefund(payment.providerReference!!)
            if (before.outcome == RefundOutcome.SUCCEEDED) return apply(refund, before, actor, correlationId)
        }
        if (gateway == null || pastCutoff(payment)) {
            return tx.inTransaction {
                val saved = refunds.update(refund.requireManual(now()), refund.version) ?: throw ConflictException("refund was modified concurrently")
                record(actor, "payment.refund.manual_required", saved, correlationId, AuditOutcome.SUCCESS)
                saved
            }
        }
        val result = gateway.refund(payment, refund) // si lanza PaymentProviderException queda PENDING y se reintenta con la misma clave
        return apply(refund, result, actor, correlationId)
    }

    private fun pastCutoff(payment: Payment): Boolean {
        val settled = payment.settledAt ?: return false
        return cutoffs[payment.provider]?.let { !now().isBefore(it.deadline(settled)) } ?: false
    }

    /** Aplica el resultado del proveedor. Idempotente: un reembolso final no cambia. */
    suspend fun apply(refund: Refund, result: ProviderRefundResult, actor: Actor, correlationId: String?): Refund {
        val saved = applyResult(refund, result, actor, correlationId)
        if (saved.status == RefundStatus.SUCCEEDED) notifyRefunded(saved)
        return saved
    }

    /** Avisa a facturación (fuera de la transacción del reembolso): un reembolso total anula la factura. Idempotente. */
    private suspend fun notifyRefunded(refund: Refund) {
        if (listeners.isEmpty()) return
        val payment = payments.findById(refund.paymentId) ?: return
        val refunded = refunds.refundedTotals(listOf(payment.id))[payment.id] ?: 0L
        listeners.forEach { it.onRefunded(payment.id, payment.purpose, payment.referenceId, payment.organizationId, refunded >= payment.amountMinor) }
    }

    private suspend fun applyResult(refund: Refund, result: ProviderRefundResult, actor: Actor, correlationId: String?): Refund = tx.inTransaction {
        val current = refunds.findById(refund.id) ?: throw NotFoundException("refund")
        if (current.isFinal) return@inTransaction current
        val next = when (result.outcome) {
            RefundOutcome.SUCCEEDED -> current.succeed(result.providerRefundId, now())
            RefundOutcome.FAILED -> current.fail(result.failureReason ?: "provider_rejected", now())
            RefundOutcome.PENDING -> if (result.providerRefundId != null && current.providerRefundId == null) current.withProviderId(result.providerRefundId, now()) else current
        }
        if (next == current) return@inTransaction current
        val saved = refunds.update(next, current.version) ?: throw ConflictException("refund was modified concurrently")
        record(actor, "payment.refund." + saved.status.name.lowercase(), saved, correlationId,
            if (saved.status == RefundStatus.FAILED) AuditOutcome.FAILURE else AuditOutcome.SUCCESS)
        saved
    }

    override suspend fun confirm(refundId: UUID, reference: String, actor: Actor, correlationId: String?): Refund {
        val ref = reference.trim()
        if (ref.length !in 3..200) throw InvalidInputException("reference is required (3-200 characters)")
        val done = tx.inTransaction {
            val current = refunds.findById(refundId) ?: throw NotFoundException("refund")
            if (current.status != RefundStatus.MANUAL_REQUIRED) throw ConflictException("refund is not waiting for manual confirmation")
            if (current.requestedBy == actor.id) throw ConflictException("the person who requested the refund cannot confirm it") // cuatro ojos
            val saved = refunds.update(current.succeed(ref, now()), current.version) ?: throw ConflictException("refund was modified concurrently")
            record(actor, "payment.refund.manual_confirmed", saved, correlationId, AuditOutcome.SUCCESS)
            saved
        }
        notifyRefunded(done)
        return done
    }

    override suspend fun register(paymentId: UUID, providerReference: String?, actor: Actor): Boolean {
        val payment = payments.findById(paymentId) ?: return false
        val reference = payment.providerReference ?: return false
        // Solo la transacción que liquidó este cobro: devolver un cobro duplicado no anula la factura.
        if (payment.status != PaymentStatus.SUCCEEDED || providerReference != reference) return false
        val gateway = gatewayByProvider[payment.provider]?.takeIf { it.supports(payment) } ?: return false
        // El aviso no basta: se consulta al proveedor antes de dar el dinero por devuelto.
        if (gateway.fetchRefund(reference).outcome != RefundOutcome.SUCCEEDED) return false
        val existing = refunds.listForPayment(payment.id)
        val open = existing.firstOrNull { !it.isFinal }
        if (open != null) {
            apply(open, ProviderRefundResult(RefundOutcome.SUCCEEDED, null, null), actor, null)
            return true
        }
        val remaining = payment.amountMinor - existing.filter { it.status == RefundStatus.SUCCEEDED }.sumOf { it.amountMinor }
        if (remaining <= 0) {
            existing.firstOrNull { it.status == RefundStatus.SUCCEEDED }?.let { notifyRefunded(it) } // reintento tras un oyente fallido
            return true
        }
        val saved = tx.inTransaction {
            refunds.insertChecked(Refund.request(Uuid7.next(now()), payment, remaining, "reversed at the provider", "provider-reversal", actor.id, null, now()), payment.amountMinor)
        }
        apply(saved, ProviderRefundResult(RefundOutcome.SUCCEEDED, null, null), actor, null)
        return true
    }

    private suspend fun record(actor: Actor, action: String, r: Refund, correlationId: String?, outcome: AuditOutcome) =
        audit.record(AuditRecord(actor, action, "refund", r.id.toString(), r.organizationId, outcome, correlationId,
            mapOf("paymentId" to r.paymentId.toString(), "status" to r.status.name, "amountMinor" to r.amountMinor.toString())))

    private companion object { const val APPROVAL_ACTION = "payment.refund" }
}
