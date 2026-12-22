package org.stuvvion.management.payments.application.port.output

import java.util.UUID
import org.stuvvion.management.payments.domain.model.Refund

interface RefundRepository {
    /**
     * Bloquea el cobro y comprueba en la MISMA transacción que lo reembolsado + en curso + este importe no supera lo cobrado.
     * @throws org.stuvvion.management.shared.domain.exception.ConflictException si lo supera o si la clave ya existe.
     */
    suspend fun insertChecked(refund: Refund, paymentAmountMinor: Long): Refund
    suspend fun findById(id: UUID): Refund?
    suspend fun findByKey(paymentId: UUID, requestKey: String): Refund?
    suspend fun listForPayment(paymentId: UUID): List<Refund>
    /** Reembolsado o en curso (todo menos FAILED). */
    suspend fun committedTotal(paymentId: UUID): Long
    /** Importe ya reembolsado (solo SUCCEEDED) por cobro, para mostrar «Reembolsado» en las listas. Los cobros sin reembolsos no aparecen. */
    suspend fun refundedTotals(paymentIds: Collection<UUID>): Map<UUID, Long>
    suspend fun update(refund: Refund, expectedVersion: Long): Refund?
    /** PENDING con id de proveedor, creados antes de [before]: candidatos a conciliar. */
    suspend fun listPendingAtProvider(before: java.time.Instant, limit: Int): List<Refund>
}
