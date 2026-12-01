package org.stuvvion.management.payments.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.payments.application.port.output.SettlementRunRepository
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.SettlementFinding
import org.stuvvion.management.payments.domain.model.SettlementFindingKind
import org.stuvvion.management.payments.domain.model.SettlementRun

class R2dbcSettlementRunRepository(private val db: DatabaseClient) : SettlementRunRepository {

    override suspend fun insert(run: SettlementRun) {
        db.sql("INSERT INTO payments.settlement_run (id, provider, period_from, period_to, uploaded_by, uploaded_at, lines_count, matched_count) VALUES (:id, :p, :f, :t, :by, :at, :lc, :mc)")
            .bind("id", run.id)
            .bind("p", run.provider.name)
            .bind("f", run.periodFrom.atOffset(ZoneOffset.UTC))
            .bind("t", run.periodTo.atOffset(ZoneOffset.UTC))
            .bind("by", run.uploadedBy)
            .bind("at", run.uploadedAt.atOffset(ZoneOffset.UTC))
            .bind("lc", run.linesCount)
            .bind("mc", run.matchedCount).fetch().awaitRowsUpdated()
        run.findings.forEach { f ->
            var spec = db.sql("INSERT INTO payments.settlement_finding (id, run_id, kind, provider_reference, payment_id, expected_minor, actual_minor, currency) VALUES (:id, :run, :k, :ref, :pid, :exp, :act, :cur)")
                .bind("id", Uuid7.next()).bind("run", run.id).bind("k", f.kind.name)
            spec = f.providerReference?.let { spec.bind("ref", it) } ?: spec.bindNull("ref", String::class.java)
            spec = f.paymentId?.let { spec.bind("pid", it) } ?: spec.bindNull("pid", UUID::class.java)
            spec = f.expectedMinor?.let { spec.bind("exp", it) } ?: spec.bindNull("exp", Long::class.javaObjectType)
            spec = f.actualMinor?.let { spec.bind("act", it) } ?: spec.bindNull("act", Long::class.javaObjectType)
            spec = f.currency?.let { spec.bind("cur", it) } ?: spec.bindNull("cur", String::class.java)
            spec.fetch().awaitRowsUpdated()
        }
    }

    override suspend fun findById(id: UUID): SettlementRun? {
        val header = db.sql("$HEADER WHERE id = :id")
            .bind("id", id).map { r, _ -> r.toRun(emptyList()) }.awaitOneOrNull() ?: return null
        return header.copy(findings = findings(id))
    }

    override suspend fun list(limit: Int): List<SettlementRun> =
        db.sql("$HEADER ORDER BY uploaded_at DESC, id DESC LIMIT :limit")
            .bind("limit", limit).map { r, _ -> r.toRun(emptyList()) }.flow().toList()

    private suspend fun findings(runId: UUID): List<SettlementFinding> =
        db.sql("SELECT kind, provider_reference, payment_id, expected_minor, actual_minor, currency FROM payments.settlement_finding WHERE run_id = :r ORDER BY kind, provider_reference")
            .bind("r", runId).map { r, _ ->
                SettlementFinding(
                    SettlementFindingKind.valueOf(r.get("kind", String::class.java)!!),
                    r.get("provider_reference", String::class.java),
                    r.get("payment_id", UUID::class.java),
                    r.get("expected_minor", Long::class.javaObjectType),
                    r.get("actual_minor", Long::class.javaObjectType),
                    r.get("currency", String::class.java),
                )
            }.flow().toList()

    private fun Readable.toRun(findings: List<SettlementFinding>) = SettlementRun(
        get("id", UUID::class.java)!!, PaymentProvider.valueOf(get("provider", String::class.java)!!),
        get("period_from", OffsetDateTime::class.java)!!.toInstant(), get("period_to", OffsetDateTime::class.java)!!.toInstant(),
        get("uploaded_by", String::class.java)!!, get("uploaded_at", OffsetDateTime::class.java)!!.toInstant(),
        get("lines_count", Int::class.javaObjectType)!!, get("matched_count", Int::class.javaObjectType)!!, findings,
    )

    private companion object {
        const val HEADER = "SELECT id, provider, period_from, period_to, uploaded_by, uploaded_at, lines_count, matched_count FROM payments.settlement_run"
    }
}
