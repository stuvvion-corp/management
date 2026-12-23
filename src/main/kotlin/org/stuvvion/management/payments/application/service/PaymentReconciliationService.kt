package org.stuvvion.management.payments.application.service

import java.time.Clock
import java.time.Duration
import org.stuvvion.management.payments.application.port.input.ApplyProviderEvent
import org.stuvvion.management.payments.application.port.input.ReconcilePayments
import org.stuvvion.management.payments.application.port.output.PaymentRepository
import org.stuvvion.management.payments.application.port.output.PaymentStatusGateway
import org.stuvvion.management.payments.application.port.output.RefundGateway
import org.stuvvion.management.payments.application.port.output.RefundRepository
import org.stuvvion.management.payments.application.result.ReconcileResult
import org.stuvvion.management.payments.domain.model.ProviderEvent
import org.stuvvion.management.payments.domain.model.ProviderPaymentStatus
import org.stuvvion.management.payments.domain.model.WebhookOutcome
import org.stuvvion.management.shared.domain.exception.PaymentProviderException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType

/**
 * Conciliación: recupera webhooks perdidos consultando al proveedor los cobros que siguen PENDING pasado [staleAfter] y los reembolsos
 * PENDING. Aplica el resultado con la misma lógica que el webhook (idempotente). Los cobros que el proveedor no permite consultar (Link to Pay de Nuvei) se cuentan
 * como `unsupported` y se revisan a mano (GET /api/v1/platform/payments?status=PENDING&olderThanMinutes=…).
 */
class PaymentReconciliationService(
    private val payments: PaymentRepository,
    private val refunds: RefundRepository,
    statusGateways: List<PaymentStatusGateway>,
    refundGateways: List<RefundGateway>,
    private val applier: ApplyProviderEvent,
    private val refundService: PaymentRefundService,
    private val staleAfter: Duration,
    private val clock: Clock,
) : ReconcilePayments {

    private val statusBy = statusGateways.associateBy { it.provider }
    private val refundBy = refundGateways.associateBy { it.provider }
    private val actor = Actor("payments:reconciler", ActorType.SYSTEM)

    override suspend fun reconcile(): ReconcileResult {
        var checked = 0; var settled = 0; var expired = 0; var unsupported = 0; var refundsUpdated = 0
        val before = clock.instant().minus(staleAfter)
        for (p in payments.listStalePending(before, BATCH)) {
            val gateway = statusBy[p.provider]?.takeIf { it.supports(p) }
            if (gateway == null) { unsupported++; continue }
            checked++
            val status = try { gateway.fetchStatus(p) } catch (_: PaymentProviderException) { continue } // se reintenta en el siguiente ciclo
            when (status) {
                is ProviderPaymentStatus.Paid -> { applier.apply(p.provider, ProviderEvent(p.id, WebhookOutcome.SUCCEEDED, status.reference, status.amountMinor, status.currency, status.authorizationCode)); settled++ }
                is ProviderPaymentStatus.Declined -> applier.apply(p.provider, ProviderEvent(p.id, WebhookOutcome.DECLINED, status.reference, null, null))
                ProviderPaymentStatus.Expired -> { applier.apply(p.provider, ProviderEvent(p.id, WebhookOutcome.EXPIRED, null, null, null)); expired++ }
                ProviderPaymentStatus.Open -> Unit
            }
        }
        for (r in refunds.listPendingAtProvider(before, BATCH)) {
            val payment = payments.findById(r.paymentId) ?: continue
            val gateway = refundBy[payment.provider] ?: continue
            val result = try { gateway.fetchRefund(r.providerRefundId!!) } catch (_: PaymentProviderException) { continue }
            val after = refundService.apply(r, result, actor, null)
            if (after.status != r.status) refundsUpdated++
        }
        return ReconcileResult(checked, settled, expired, refundsUpdated, unsupported)
    }

    private companion object { const val BATCH = 50 }
}
