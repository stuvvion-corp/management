package org.stuvvion.management.integrations.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.dao.DuplicateKeyException
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.integrations.application.port.output.IntegrationRepository
import org.stuvvion.management.integrations.domain.model.CommercialTerms
import org.stuvvion.management.integrations.domain.model.Integration
import org.stuvvion.management.integrations.domain.model.IntegrationStatus
import org.stuvvion.management.integrations.domain.model.PricingModel
import org.stuvvion.management.shared.domain.exception.ConflictException

class R2dbcIntegrationRepository(private val db: DatabaseClient) : IntegrationRepository {

    override suspend fun insert(integration: Integration): Integration {
        try {
            var spec = db.sql(INSERT)
                .bind("id", integration.id).bind("key", integration.key).bind("name", integration.name)
                .bind("apps", integration.appKeys.sorted().toTypedArray()).bind("pricing", integration.terms.pricingModel.name)
                .bind("currency", integration.terms.currency).bind("act", integration.terms.activationFeeMinor)
                .bind("rec", integration.terms.recurringFeeMinor).bind("uprice", integration.terms.usagePriceMinor)
                .bind("included", integration.terms.includedUnits).bind("status", integration.status.name)
                .bind("cat", integration.createdAt.atOffset(ZoneOffset.UTC))
            spec = integration.description?.let { spec.bind("desc", it) } ?: spec.bindNull("desc", String::class.java)
            spec = integration.terms.usageUnit?.let { spec.bind("unit", it) } ?: spec.bindNull("unit", String::class.java)
            spec = integration.entitlementKey?.let { spec.bind("ent", it) } ?: spec.bindNull("ent", String::class.java)
            spec.fetch().awaitRowsUpdated()
        } catch (e: DuplicateKeyException) {
            throw ConflictException("integration key already in use")
        }
        return integration
    }

    override suspend fun findByKey(key: String): Integration? =
        db.sql("$SELECT WHERE integration_key = :key").bind("key", key).map { row, _ -> row.toIntegration() }.awaitOneOrNull()

    override suspend fun listAll(): List<Integration> =
        db.sql("$SELECT ORDER BY integration_key").map { row, _ -> row.toIntegration() }.flow().toList()

    override suspend fun listActiveFor(appKey: String): List<Integration> =
        db.sql("$SELECT WHERE status = 'ACTIVE' AND :app = ANY(app_keys) ORDER BY integration_key").bind("app", appKey)
            .map { row, _ -> row.toIntegration() }.flow().toList()

    override suspend fun update(integration: Integration, expectedVersion: Long): Integration? =
        db.sql("UPDATE integrations.integration SET status = :status, updated_at = :uat, version = version + 1 " +
            "WHERE id = :id AND version = :expected RETURNING $COLUMNS")
            .bind("id", integration.id).bind("status", integration.status.name)
            .bind("uat", integration.updatedAt.atOffset(ZoneOffset.UTC)).bind("expected", expectedVersion)
            .map { row, _ -> row.toIntegration() }.awaitOneOrNull()

    private fun Readable.toIntegration() = Integration(
        id = get("id", UUID::class.java)!!,
        key = get("integration_key", String::class.java)!!,
        name = get("name", String::class.java)!!,
        description = get("description", String::class.java),
        appKeys = get("app_keys", Array<String>::class.java)!!.toSet(),
        terms = CommercialTerms(
            PricingModel.valueOf(get("pricing_model", String::class.java)!!),
            get("currency", String::class.java)!!,
            get("activation_fee_minor", Long::class.javaObjectType)!!,
            get("recurring_fee_minor", Long::class.javaObjectType)!!,
            get("usage_unit", String::class.java),
            get("usage_price_minor", Long::class.javaObjectType)!!,
            get("included_units", Long::class.javaObjectType)!!,
        ),
        entitlementKey = get("entitlement_key", String::class.java),
        status = IntegrationStatus.valueOf(get("status", String::class.java)!!),
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        version = get("version", Long::class.javaObjectType)!!,
    )

    private companion object {
        const val COLUMNS = "id, integration_key, name, description, app_keys, pricing_model, currency, activation_fee_minor, recurring_fee_minor, " +
            "usage_unit, usage_price_minor, included_units, entitlement_key, status, created_at, updated_at, version"
        const val SELECT = "SELECT $COLUMNS FROM integrations.integration"
        const val INSERT = "INSERT INTO integrations.integration (id, integration_key, name, description, app_keys, pricing_model, currency, " +
            "activation_fee_minor, recurring_fee_minor, usage_unit, usage_price_minor, included_units, entitlement_key, status, created_at, updated_at, version) " +
            "VALUES (:id, :key, :name, :desc, :apps, :pricing, :currency, :act, :rec, :unit, :uprice, :included, :ent, :status, :cat, :cat, 0)"
    }
}
