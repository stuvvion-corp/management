package org.stuvvion.management.payments.application.port.input

import java.util.UUID
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.payments.application.command.ImportSettlementCommand
import org.stuvvion.management.payments.domain.model.SettlementRun

/** Conciliación contra el extracto de liquidación del proveedor (importado por un operador). No modifica cobros: solo informa discrepancias. */
interface ReconcileSettlements {
    suspend fun importExtract(actor: Actor, command: ImportSettlementCommand, correlationId: String?): SettlementRun
    suspend fun get(id: UUID): SettlementRun
    suspend fun list(limit: Int): List<SettlementRun>
}
