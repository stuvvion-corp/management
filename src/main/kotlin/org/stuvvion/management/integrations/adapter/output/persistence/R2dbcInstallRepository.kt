package org.stuvvion.management.integrations.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.springframework.dao.DuplicateKeyException
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.integrations.application.port.output.InstallRepository
import org.stuvvion.management.integrations.application.query.ListInstallsQuery
import org.stuvvion.management.integrations.domain.model.CommercialTerms
import org.stuvvion.management.integrations.domain.model.InstallStatus
import org.stuvvion.management.integrations.domain.model.IntegrationInstall
import org.stuvvion.management.integrations.domain.model.PricingModel
import org.stuvvion.management.shared.domain.exception.ConflictException

class R2dbcInstallRepository(private val db: DatabaseClient) : InstallRepository {

    override suspend fun insert(install: IntegrationInstall): IntegrationInstall {
        try {
            db.sql(INSERT)
                .bind("id", install.id).bind("iid", install.integrationId).bind("org", install.organizationId).bind("app", install.appKey)
                .bind("status", install.status.name).bind("terms", install.termsSnapshot.toJson()).bind("by", install.requestedBy)
                .bind("cat", install.createdAt.atOffset(ZoneOffset.UTC))
                .fetch().awaitRowsUpdated()
        } catch (e: DuplicateKeyException) {
            throw ConflictException("integration already requested or active")
        }
        return install
    }

    override suspend fun findById(id: UUID): IntegrationInstall? =
        db.sql("$SELECT WHERE id = :id").bind("id", id).map { row, _ -> row.toInstall() }.awaitOneOrNull()

    override suspend fun update(install: IntegrationInstall, expectedVersion: Long): IntegrationInstall? {
        var spec = db.sql(UPDATE)
            .bind("id", install.id).bind("status", install.status.name).bind("uat", install.updatedAt.atOffset(ZoneOffset.UTC)).bind("expected", expectedVersion)
        spec = install.configRef?.let { spec.bind("cfg", it) } ?: spec.bindNull("cfg", String::class.java)
        spec = install.checkoutUrl?.let { spec.bind("url", it) } ?: spec.bindNull("url", String::class.java)
        spec = install.paymentReference?.let { spec.bind("pay", it) } ?: spec.bindNull("pay", String::class.java)
        spec = install.activatedAt?.let { spec.bind("act", it.atOffset(ZoneOffset.UTC)) } ?: spec.bindNull("act", OffsetDateTime::class.java)
        spec = install.disabledAt?.let { spec.bind("dis", it.atOffset(ZoneOffset.UTC)) } ?: spec.bindNull("dis", OffsetDateTime::class.java)
        return spec.map { row, _ -> row.toInstall() }.awaitOneOrNull()
    }

    override suspend fun liveIntegrationIds(organizationId: UUID, appKey: String): Set<UUID> =
        db.sql("SELECT integration_id FROM integrations.integration_install WHERE organization_id = :org AND app_key = :app " +
            "AND status IN ('REQUESTED','PENDING_PAYMENT','ACTIVE')")
            .bind("org", organizationId).bind("app", appKey).map { row, _ -> row.get("integration_id", UUID::class.java)!! }.flow().toList().toSet()

    override suspend fun list(query: ListInstallsQuery): List<IntegrationInstall> {
        val where = mutableListOf<String>()
        if (query.organizationId != null) where += "organization_id = :org"
        if (query.status != null) where += "status = :status"
        if (query.cursor != null) where += "(created_at, id) < (:at, :cid)"
        val sql = SELECT + (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) + " ORDER BY created_at DESC, id DESC LIMIT :limit"
        var spec = db.sql(sql)
        query.organizationId?.let { spec = spec.bind("org", it) }
        query.status?.let { spec = spec.bind("status", it.name) }
        query.cursor?.let { spec = spec.bind("at", it.createdAt.atOffset(ZoneOffset.UTC)).bind("cid", it.id) }
        return spec.bind("limit", query.limit).map { row, _ -> row.toInstall() }.flow().toList()
    }

    private fun CommercialTerms.toJson(): String = JsonObject(
        mapOf(
            "pricingModel" to JsonPrimitive(pricingModel.name), "currency" to JsonPrimitive(currency),
            "activationFeeMinor" to JsonPrimitive(activationFeeMinor), "recurringFeeMinor" to JsonPrimitive(recurringFeeMinor),
            "usageUnit" to (usageUnit?.let { JsonPrimitive(it) } ?: JsonNull), "usagePriceMinor" to JsonPrimitive(usagePriceMinor),
            "includedUnits" to JsonPrimitive(includedUnits),
        ),
    ).toString()

    private fun String.toTerms(): CommercialTerms {
        val o = Json.parseToJsonElement(this).jsonObject
        return CommercialTerms(
            PricingModel.valueOf(o.getValue("pricingModel").jsonPrimitive.content), o.getValue("currency").jsonPrimitive.content,
            o.getValue("activationFeeMinor").jsonPrimitive.content.toLong(), o.getValue("recurringFeeMinor").jsonPrimitive.content.toLong(),
            o["usageUnit"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content,
            o.getValue("usagePriceMinor").jsonPrimitive.content.toLong(), o.getValue("includedUnits").jsonPrimitive.content.toLong(),
        )
    }

    private fun Readable.toInstall() = IntegrationInstall(
        id = get("id", UUID::class.java)!!,
        integrationId = get("integration_id", UUID::class.java)!!,
        organizationId = get("organization_id", UUID::class.java)!!,
        appKey = get("app_key", String::class.java)!!,
        status = InstallStatus.valueOf(get("status", String::class.java)!!),
        termsSnapshot = get("terms", String::class.java)!!.toTerms(),
        configRef = get("config_ref", String::class.java),
        paymentReference = get("payment_reference", String::class.java),
        requestedBy = get("requested_by", String::class.java)!!,
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        activatedAt = get("activated_at", OffsetDateTime::class.java)?.toInstant(),
        disabledAt = get("disabled_at", OffsetDateTime::class.java)?.toInstant(),
        version = get("version", Long::class.javaObjectType)!!,
        checkoutUrl = get("checkout_url", String::class.java),
    )

    private companion object {
        const val COLUMNS = "id, integration_id, organization_id, app_key, status, terms_snapshot::text AS terms, config_ref, payment_reference, " +
            "requested_by, created_at, updated_at, activated_at, disabled_at, version, checkout_url"
        const val SELECT = "SELECT $COLUMNS FROM integrations.integration_install"
        const val INSERT = "INSERT INTO integrations.integration_install (id, integration_id, organization_id, app_key, status, terms_snapshot, " +
            "requested_by, created_at, updated_at, version) VALUES (:id, :iid, :org, :app, :status, CAST(:terms AS jsonb), :by, :cat, :cat, 0)"
        const val UPDATE = "UPDATE integrations.integration_install SET status = :status, config_ref = :cfg, payment_reference = :pay, " +
            "activated_at = :act, disabled_at = :dis, checkout_url = :url, updated_at = :uat, version = version + 1 WHERE id = :id AND version = :expected RETURNING $COLUMNS"
    }
}
