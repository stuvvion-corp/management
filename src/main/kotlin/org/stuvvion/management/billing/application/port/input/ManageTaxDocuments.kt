package org.stuvvion.management.billing.application.port.input

import java.util.UUID
import org.stuvvion.management.billing.domain.model.TaxDocument
import org.stuvvion.management.billing.domain.model.TaxDocumentStatus
import org.stuvvion.management.shared.domain.model.Actor

/** Seguimiento de las facturas electrónicas por el equipo de STUVVION. */
interface ManageTaxDocuments {
    suspend fun listByStatus(status: TaxDocumentStatus?, limit: Int): List<TaxDocument>
    /** Genera la factura electrónica de un cobro ya pagado que no la tiene. */
    suspend fun emit(invoiceId: UUID, actor: Actor, correlationId: String?): TaxDocument
    /** Vuelve a emitir una rechazada con los datos fiscales actuales. */
    suspend fun reissue(invoiceId: UUID, actor: Actor, correlationId: String?): TaxDocument
    /** Registra que ya se anuló ante el SRI. */
    suspend fun confirmVoided(invoiceId: UUID, actor: Actor, correlationId: String?): TaxDocument
}
