package org.stuvvion.management.payments.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.payments.api.model.PaymentPurpose
import org.stuvvion.management.payments.domain.model.Payment

interface PaymentRepository {
    /** @throws org.stuvvion.management.shared.domain.exception.ConflictException si ya hay un cobro abierto para esa referencia. */
    suspend fun insert(payment: Payment): Payment
    suspend fun findById(id: UUID): Payment?
    suspend fun hasRefundable(purpose: PaymentPurpose, referenceId: UUID, since: Instant): Boolean
    suspend fun findOpen(purpose: PaymentPurpose, referenceId: UUID): Payment?
    suspend fun update(payment: Payment, expectedVersion: Long): Payment?
    suspend fun markNotified(id: UUID, now: Instant): Boolean
    suspend fun listUnnotified(finalBefore: Instant, limit: Int): List<Payment>
    /** PENDING creados antes de [createdBefore] (candidatos a conciliar). */
    suspend fun listStalePending(createdBefore: Instant, limit: Int): List<Payment>
    /** Marca el comprobante como enviado (una sola vez). */
    suspend fun markReceiptSent(id: UUID, now: Instant): Boolean
    /** Cobros aprobados con correo y sin comprobante enviado, liquidados antes de [settledBefore]. */
    suspend fun listReceiptPending(settledBefore: Instant, limit: Int): List<Payment>
    suspend fun list(query: org.stuvvion.management.payments.application.query.ListPaymentsQuery): List<Payment>
}
