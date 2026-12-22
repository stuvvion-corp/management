package org.stuvvion.management.billing.application.port.output

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.billing.domain.model.TaxDocument
import org.stuvvion.management.billing.domain.model.TaxDocumentStatus

interface TaxDocumentRepository {
    suspend fun insertIfAbsent(document: TaxDocument): Boolean
    suspend fun find(invoiceId: UUID): TaxDocument?
    suspend fun listByOrganization(organizationId: UUID, limit: Int): List<TaxDocument>
    suspend fun listByStatus(status: TaxDocumentStatus?, limit: Int): List<TaxDocument>
    /** PENDING o SENT cuyo próximo intento ya venció, de la más antigua a la más nueva. */
    suspend fun listDue(now: Instant, limit: Int): List<TaxDocument>
    /** Guarda si la fila sigue en la versión de [document]; devuelve la fila con su versión nueva o null si otro la cambió. */
    suspend fun update(document: TaxDocument): TaxDocument?
}
