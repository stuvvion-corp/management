package org.stuvvion.management.payments.adapter.input.web.mapper

import org.stuvvion.management.payments.adapter.input.web.dto.request.ImportSettlementRequest
import org.stuvvion.management.payments.adapter.input.web.dto.response.SettlementFindingResponse
import org.stuvvion.management.payments.adapter.input.web.dto.response.SettlementRunResponse
import org.stuvvion.management.payments.application.command.ImportSettlementCommand
import org.stuvvion.management.payments.domain.model.SettlementLine
import org.stuvvion.management.payments.domain.model.SettlementRun

object SettlementMapper {
    fun toCommand(r: ImportSettlementRequest) = ImportSettlementCommand(
        r.provider, r.periodFrom, r.periodTo, r.lines.map { SettlementLine(it.providerReference.trim(), it.amountMinor, it.currency.uppercase(), it.occurredAt) },
    )

    fun toResponse(r: SettlementRun) = SettlementRunResponse(
        r.id, r.provider.name, r.periodFrom, r.periodTo, r.uploadedBy, r.uploadedAt, r.linesCount, r.matchedCount, r.clean,
        r.findings.map { SettlementFindingResponse(it.kind.name, it.providerReference, it.paymentId, it.expectedMinor, it.actualMinor, it.currency) },
    )
}
