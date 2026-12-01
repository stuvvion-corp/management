package org.stuvvion.management.payments.application.service

import java.time.Clock
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.payments.application.command.ImportSettlementCommand
import org.stuvvion.management.payments.application.port.input.ReconcileSettlements
import org.stuvvion.management.payments.application.port.output.SettlementPaymentLookup
import org.stuvvion.management.payments.application.port.output.SettlementRunRepository
import org.stuvvion.management.payments.domain.model.SettlementFinding
import org.stuvvion.management.payments.domain.model.SettlementFindingKind
import org.stuvvion.management.payments.domain.model.SettlementRun

class SettlementReconciliationService(
    private val lookup: SettlementPaymentLookup,
    private val runs: SettlementRunRepository,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
) : ReconcileSettlements {

    override suspend fun importExtract(actor: Actor, command: ImportSettlementCommand, correlationId: String?): SettlementRun = tx.inTransaction {
        if (!command.periodTo.isAfter(command.periodFrom)) throw InvalidInputException("periodTo must be after periodFrom")
        if (command.lines.isEmpty() || command.lines.size > MAX_LINES) throw InvalidInputException("lines must contain 1-$MAX_LINES entries")
        command.lines.forEach {
            if (it.providerReference.isBlank() || it.providerReference.length > 200) throw InvalidInputException("providerReference must be 1-200 characters")
            if (it.amountMinor <= 0) throw InvalidInputException("amountMinor must be positive (refunds and fees are not reconciled here)")
            if (!CURRENCY.matches(it.currency)) throw InvalidInputException("currency must be a 3-letter uppercase code")
        }
        val findings = mutableListOf<SettlementFinding>()
        val seen = HashSet<String>()
        val unique = command.lines.filter { line ->
            if (seen.add(line.providerReference)) true
            else { findings += SettlementFinding(SettlementFindingKind.DUPLICATE_LINE, line.providerReference, null, null, line.amountMinor, line.currency); false }
        }
        val ours = lookup.findSucceededByReference(command.provider, unique.map { it.providerReference }).associateBy { it.providerReference }
        var matched = 0
        for (line in unique) {
            val p = ours[line.providerReference]
            when {
                p == null -> findings += SettlementFinding(SettlementFindingKind.UNKNOWN_PAYMENT, line.providerReference, null, null, line.amountMinor, line.currency)
                p.currency != line.currency -> findings += SettlementFinding(SettlementFindingKind.CURRENCY_MISMATCH, line.providerReference, p.id, p.amountMinor, line.amountMinor, line.currency)
                p.amountMinor != line.amountMinor -> findings += SettlementFinding(SettlementFindingKind.AMOUNT_MISMATCH, line.providerReference, p.id, p.amountMinor, line.amountMinor, line.currency)
                else -> matched++
            }
        }
        val inFile = unique.map { it.providerReference }.toSet()
        lookup.listSucceededSettledBetween(command.provider, command.periodFrom, command.periodTo)
            .filter { it.providerReference == null || it.providerReference !in inFile }
            .forEach { findings += SettlementFinding(SettlementFindingKind.MISSING_IN_SETTLEMENT, it.providerReference, it.id, it.amountMinor, null, it.currency) }

        val run = SettlementRun(Uuid7.next(clock.instant()), command.provider, command.periodFrom, command.periodTo, actor.id, clock.instant(), command.lines.size, matched, findings)
        runs.insert(run)
        audit.record(AuditRecord(actor, "payment.settlement.reconciled", "settlement_run", run.id.toString(), null,
            if (run.clean) AuditOutcome.SUCCESS else AuditOutcome.FAILURE, correlationId,
            mapOf("provider" to run.provider.name, "lines" to run.linesCount.toString(), "matched" to matched.toString(), "findings" to findings.size.toString())))
        run
    }

    override suspend fun get(id: UUID): SettlementRun = runs.findById(id) ?: throw NotFoundException("settlement run not found")

    override suspend fun list(limit: Int): List<SettlementRun> = runs.list(limit.coerceIn(1, 100))

    private companion object {
        const val MAX_LINES = 5000
        val CURRENCY = Regex("^[A-Z]{3}$")
    }
}
