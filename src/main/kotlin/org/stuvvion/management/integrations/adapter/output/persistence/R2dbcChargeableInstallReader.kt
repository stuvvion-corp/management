package org.stuvvion.management.integrations.adapter.output.persistence

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.integrations.application.port.output.ChargeableInstallReader
import org.stuvvion.management.integrations.domain.model.ChargeableInstall
import org.stuvvion.management.integrations.domain.model.CommercialTerms
import org.stuvvion.management.integrations.domain.model.PricingModel

class R2dbcChargeableInstallReader(private val db: DatabaseClient) : ChargeableInstallReader {
    override suspend fun activeDuring(organizationId: UUID, appKey: String, periodStart: Instant, periodEnd: Instant): List<ChargeableInstall> =
        db.sql(SQL).bind("org", organizationId).bind("app", appKey)
            .bind("start", periodStart.atOffset(ZoneOffset.UTC)).bind("end", periodEnd.atOffset(ZoneOffset.UTC))
            .map { row, _ ->
                ChargeableInstall(
                    installId = row.get("id", UUID::class.java)!!,
                    integrationKey = row.get("integration_key", String::class.java)!!,
                    terms = CommercialTerms(
                        PricingModel.valueOf(row.get("model", String::class.java)!!), row.get("currency", String::class.java)!!,
                        row.get("act", Long::class.javaObjectType)!!, row.get("rec", Long::class.javaObjectType)!!,
                        row.get("unit", String::class.java), row.get("upm", Long::class.javaObjectType) ?: 0, row.get("inc", Long::class.javaObjectType) ?: 0,
                    ),
                    activatedAt = row.get("activated_at", OffsetDateTime::class.java)!!.toInstant(),
                    disabledAt = row.get("disabled_at", OffsetDateTime::class.java)?.toInstant(),
                )
            }.flow().toList()

    private companion object {
        const val SQL = "SELECT i.id, g.integration_key, i.terms_snapshot->>'pricingModel' AS model, i.terms_snapshot->>'currency' AS currency, " +
            "(i.terms_snapshot->>'activationFeeMinor')::bigint AS act, (i.terms_snapshot->>'recurringFeeMinor')::bigint AS rec, " +
            "i.terms_snapshot->>'usageUnit' AS unit, (i.terms_snapshot->>'usagePriceMinor')::bigint AS upm, (i.terms_snapshot->>'includedUnits')::bigint AS inc, " +
            "i.activated_at, i.disabled_at FROM integrations.integration_install i JOIN integrations.integration g ON g.id = i.integration_id " +
            "WHERE i.organization_id = :org AND i.app_key = :app AND i.activated_at IS NOT NULL AND i.activated_at < :end " +
            "AND (i.disabled_at IS NULL OR i.disabled_at >= :start) ORDER BY i.activated_at, i.id"
    }
}
