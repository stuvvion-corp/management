package org.stuvvion.management.approvals.api

import java.util.UUID

/**
 * Contrato público de `approvals` para otros contextos. Una operación sensible exige `consume`: valida estado, vigencia,
 * coincidencia exacta de (acción, objetivo, solicitante) y la marca como usada (uso único). Llamar dentro de la misma transacción.
 */
interface ApprovalApi {
    suspend fun consume(approvalId: UUID, action: String, targetType: String, targetId: String, requestedBy: String)
}
