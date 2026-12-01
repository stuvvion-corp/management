package org.stuvvion.management.payments.application.port.output

import java.util.UUID
import org.stuvvion.management.payments.domain.model.SettlementRun

interface SettlementRunRepository {
    suspend fun insert(run: SettlementRun)
    suspend fun findById(id: UUID): SettlementRun?
    suspend fun list(limit: Int): List<SettlementRun>
}
