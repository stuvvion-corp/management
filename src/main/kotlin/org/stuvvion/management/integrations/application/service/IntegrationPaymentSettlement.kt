package org.stuvvion.management.integrations.application.service

import java.time.Clock
import java.time.temporal.ChronoUnit
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.payments.api.PaymentSettlementListener
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.api.model.PaymentSettlement
import org.stuvvion.management.integrations.application.port.output.InstallEventStore
import org.stuvvion.management.integrations.application.port.output.InstallRepository
import org.stuvvion.management.integrations.domain.model.InstallEventType
import org.stuvvion.management.integrations.domain.model.InstallStatus
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.shared.domain.util.Uuid7

/** Activa o rechaza la instalación cuando el proveedor liquida el cobro. Idempotente: solo actúa sobre PENDING_PAYMENT. */
class IntegrationPaymentSettlement(
    private val installs: InstallRepository,
    private val events: InstallEventStore,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
) : PaymentSettlementListener {

    private val actor = Actor("payments", ActorType.SYSTEM)

    override suspend fun onSettled(settlement: PaymentSettlement) {
        if (settlement.purpose != PaymentPurpose.INTEGRATION_INSTALL) return
        tx.inTransaction {
            val install = installs.findById(settlement.referenceId)?.takeIf { it.organizationId == settlement.organizationId } ?: return@inTransaction
            val now = clock.instant().truncatedTo(ChronoUnit.MICROS)
            if (install.status != InstallStatus.PENDING_PAYMENT) {
                // Pago cobrado pero la instalación ya no espera pago (rechazada/desactivada a mano): requiere conciliación.
                if (settlement.succeeded && install.status != InstallStatus.ACTIVE) {
                    audit.record(AuditRecord(actor, "integration.install.payment_orphan", "integration_install", install.id.toString(), install.organizationId,
                        AuditOutcome.FAILURE, null, mapOf("status" to install.status.name, "payment" to settlement.paymentId.toString())))
                }
                return@inTransaction
            }
            val next = if (settlement.succeeded) install.confirmPayment(settlement.reference.take(200), now) else install.reject(now)
            val saved = installs.update(next, install.version) ?: throw ConflictException("installation was modified by someone else") // se reintenta
            events.append(Uuid7.next(now), saved.id, if (settlement.succeeded) InstallEventType.ACTIVATED else InstallEventType.REJECTED, now)
            audit.record(AuditRecord(actor, if (settlement.succeeded) "integration.install.payment_settled" else "integration.install.payment_failed",
                "integration_install", saved.id.toString(), saved.organizationId, AuditOutcome.SUCCESS, null,
                mapOf("status" to saved.status.name, "payment" to settlement.paymentId.toString())))
        }
    }
}
