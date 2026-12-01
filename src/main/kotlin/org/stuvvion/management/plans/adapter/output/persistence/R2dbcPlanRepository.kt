package org.stuvvion.management.plans.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.DuplicateKeyException
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOne
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.plans.application.port.output.PlanReader
import org.stuvvion.management.plans.application.port.output.PlanRepository
import org.stuvvion.management.plans.application.query.ListPlansQuery
import org.stuvvion.management.plans.application.query.PlanCursor
import org.stuvvion.management.plans.domain.model.BillingPeriod
import org.stuvvion.management.plans.domain.model.ChargeType
import org.stuvvion.management.plans.domain.model.EntitlementDefinition
import org.stuvvion.management.plans.domain.model.EntitlementGrant
import org.stuvvion.management.plans.domain.model.EntitlementKey
import org.stuvvion.management.plans.domain.model.EntitlementType
import org.stuvvion.management.plans.domain.model.FailurePolicy
import org.stuvvion.management.plans.domain.model.GrantValue
import org.stuvvion.management.plans.domain.model.Plan
import org.stuvvion.management.plans.domain.model.PlanDetail
import org.stuvvion.management.plans.domain.model.PlanKey
import org.stuvvion.management.plans.domain.model.PlanVersion
import org.stuvvion.management.plans.domain.model.PlanVersionStatus
import org.stuvvion.management.plans.domain.model.PlanVersionSummary
import org.stuvvion.management.plans.domain.model.PlanVisibility
import org.stuvvion.management.plans.domain.model.Price
import org.stuvvion.management.plans.domain.model.PublishedPlanDetail
import org.stuvvion.management.plans.domain.model.PublishedPlanSummary
import org.stuvvion.management.shared.adapter.output.persistence.bindNullable
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException

class R2dbcPlanRepository(private val db: DatabaseClient) : PlanRepository, PlanReader {

    override suspend fun insertPlan(plan: Plan): Plan {
        try {
            db.sql(INSERT_PLAN)
                .bind("id", plan.id)
                .bind("appKey", plan.appKey)
                .bind("planKey", plan.key.value)
                .bind("name", plan.name)
                .bind("visibility", plan.visibility.name)
                .bindNullable("org", plan.organizationId, UUID::class.java)
                .bind("createdBy", plan.createdBy)
                .bind("createdAt", plan.createdAt.atOffset(ZoneOffset.UTC))
                .bind("updatedAt", plan.updatedAt.atOffset(ZoneOffset.UTC))
                .fetch()
                .awaitRowsUpdated()
        } catch (e: DuplicateKeyException) {
            throw ConflictException("a plan with that key already exists for the application")
        }
        return plan
    }

    override suspend fun findPlan(id: UUID): Plan? =
        db.sql(FIND_PLAN)
            .bind("id", id)
            .map { row, _ -> row.toPlan() }
            .awaitOneOrNull()

    override suspend fun nextVersionNumber(planId: UUID): Int =
        db.sql(NEXT_VERSION_NUMBER)
            .bind("planId", planId)
            .map { row, _ -> row.get("n", Int::class.javaObjectType)!! }
            .awaitOne()

    override suspend fun insertVersion(version: PlanVersion): PlanVersion {
        try {
            db.sql(INSERT_VERSION)
                .bind("id", version.id)
                .bind("planId", version.planId)
                .bind("number", version.number)
                .bind("currency", version.price.currency)
                .bind("amount", version.price.amountMinor)
                .bind("charge", version.price.chargeType.name)
                .bindNullable("period", version.price.period?.name, String::class.java)
                .bind("createdBy", version.createdBy)
                .bind("createdAt", version.createdAt.atOffset(ZoneOffset.UTC))
                .bind("modifiedBy", version.modifiedBy)
                .bind("updatedAt", version.updatedAt.atOffset(ZoneOffset.UTC))
                .fetch()
                .awaitRowsUpdated()

            insertGrants(version.id, version.grants)
        } catch (e: DuplicateKeyException) {
            throw ConflictException("version number already taken, retry")
        } catch (e: DataIntegrityViolationException) {
            throw InvalidInputException("invalid price or entitlement")
        }
        return version
    }

    override suspend fun findVersion(planId: UUID, versionId: UUID): PlanVersion? =
        db.sql(FIND_VERSION)
            .bind("planId", planId)
            .bind("id", versionId)
            .map { row, _ -> row.toVersion(emptyList()) }
            .awaitOneOrNull()
            ?.let { it.copy(grants = loadGrants(it.id)) }

    override suspend fun replaceDraft(version: PlanVersion, expectedVersion: Long): PlanVersion? {
        val updated = try {
            db.sql(UPDATE_DRAFT)
                .bind("id", version.id)
                .bind("currency", version.price.currency)
                .bind("amount", version.price.amountMinor)
                .bind("charge", version.price.chargeType.name)
                .bindNullable("period", version.price.period?.name, String::class.java)
                .bind("by", version.modifiedBy)
                .bind("now", version.updatedAt.atOffset(ZoneOffset.UTC))
                .bind("expected", expectedVersion)
                .map { row, _ -> row.get("id", UUID::class.java)!! }
                .awaitOneOrNull()
        } catch (e: DataIntegrityViolationException) {
            throw InvalidInputException("invalid price")
        } ?: return null

        db.sql(DELETE_GRANTS)
            .bind("vid", updated)
            .fetch()
            .awaitRowsUpdated()

        try {
            insertGrants(updated, version.grants)
        } catch (e: DataIntegrityViolationException) {
            throw InvalidInputException("invalid entitlement")
        }

        return findVersionById(updated)
    }

    override suspend fun markPublished(version: PlanVersion, expectedVersion: Long): PlanVersion? =
        transition(MARK_PUBLISHED, version, expectedVersion)

    override suspend fun markRetired(version: PlanVersion, expectedVersion: Long): PlanVersion? =
        transition(MARK_RETIRED, version, expectedVersion)

    override suspend fun retireOtherPublished(
        planId: UUID,
        exceptVersionId: UUID,
        by: String,
        now: Instant,
    ): Int =
        db.sql(RETIRE_OTHER_PUBLISHED)
            .bind("planId", planId)
            .bind("except", exceptVersionId)
            .bind("by", by)
            .bind("now", now.atOffset(ZoneOffset.UTC))
            .fetch()
            .awaitRowsUpdated()
            .toInt()

    override suspend fun listDefinitions(): List<EntitlementDefinition> =
        db.sql(LIST_DEFINITIONS)
            .map { row, _ ->
                EntitlementDefinition(
                    EntitlementKey.fromTrusted(row.get("key", String::class.java)!!),
                    EntitlementType.valueOf(row.get("value_type", String::class.java)!!),
                    row.get("description", String::class.java)!!,
                    row.get("unit", String::class.java),
                    FailurePolicy.valueOf(row.get("failure_policy", String::class.java)!!),
                )
            }
            .flow()
            .toList()

    override suspend fun listPlans(query: ListPlansQuery): List<Plan> {
        val app = query.appKey
        val cursor = query.cursor

        val spec = when {
            app != null && cursor != null ->
                db.sql(LIST_PLANS_APP_AFTER)
                    .bind("app", app)
                    .bind("at", cursor.createdAt.atOffset(ZoneOffset.UTC))
                    .bind("cid", cursor.id)

            app != null ->
                db.sql(LIST_PLANS_APP_FIRST)
                    .bind("app", app)

            cursor != null ->
                db.sql(LIST_PLANS_AFTER)
                    .bind("at", cursor.createdAt.atOffset(ZoneOffset.UTC))
                    .bind("cid", cursor.id)

            else -> db.sql(LIST_PLANS_FIRST)
        }

        return spec.bind("limit", query.limit)
            .map { row, _ -> row.toPlan() }
            .flow()
            .toList()
    }

    override suspend fun planDetail(planId: UUID): PlanDetail? {
        val plan = findPlan(planId) ?: return null

        val versions = db.sql(LIST_VERSIONS_OF_PLAN)
            .bind("planId", planId)
            .map { row, _ ->
                PlanVersionSummary(
                    id = row.get("id", UUID::class.java)!!,
                    number = row.get("version_number", Int::class.javaObjectType)!!,
                    status = PlanVersionStatus.valueOf(row.get("status", String::class.java)!!),
                    price = row.toPrice(),
                    publishedAt = row.get("published_at", OffsetDateTime::class.java)?.toInstant(),
                    retiredAt = row.get("retired_at", OffsetDateTime::class.java)?.toInstant(),
                    version = row.get("version", Long::class.javaObjectType)!!,
                )
            }
            .flow()
            .toList()

        return PlanDetail(plan, versions)
    }

    override suspend fun listVisible(
        organizationId: UUID,
        appKey: String,
        cursor: PlanCursor?,
        limit: Int,
    ): List<PublishedPlanSummary> {
        val spec = if (cursor != null) {
            db.sql(LIST_VISIBLE_AFTER)
                .bind("app", appKey)
                .bind("org", organizationId)
                .bind("at", cursor.createdAt.atOffset(ZoneOffset.UTC))
                .bind("cid", cursor.id)
        } else {
            db.sql(LIST_VISIBLE_FIRST)
                .bind("app", appKey)
                .bind("org", organizationId)
        }

        return spec.bind("limit", limit)
            .map { row, _ -> row.toPublishedSummary() }
            .flow()
            .toList()
    }

    override suspend fun findVisible(organizationId: UUID, planId: UUID): PublishedPlanDetail? {
        val summary = db.sql(FIND_VISIBLE)
            .bind("id", planId)
            .bind("org", organizationId)
            .map { row, _ -> row.toPublishedSummary() }
            .awaitOneOrNull() ?: return null

        return PublishedPlanDetail(summary, loadGrants(summary.versionId))
    }

    override suspend fun findAssignable(planVersionId: UUID, organizationId: UUID): PlanVersion? =
        db.sql(FIND_ASSIGNABLE)
            .bind("vid", planVersionId)
            .bind("org", organizationId)
            .map { row, _ -> row.toVersion(emptyList()) }
            .awaitOneOrNull()
            ?.let { it.copy(grants = loadGrants(it.id)) }

    override suspend fun findVersionById(planVersionId: UUID): PlanVersion? =
        db.sql(FIND_VERSION_BY_ID)
            .bind("id", planVersionId)
            .map { row, _ -> row.toVersion(emptyList()) }
            .awaitOneOrNull()
            ?.let { it.copy(grants = loadGrants(it.id)) }

    override suspend fun planOf(planId: UUID): Plan? = findPlan(planId)

    private suspend fun transition(
        sql: String,
        version: PlanVersion,
        expectedVersion: Long,
    ): PlanVersion? {
        val statement = when (sql) {
            MARK_PUBLISHED -> db.sql(MARK_PUBLISHED)
            MARK_RETIRED -> db.sql(MARK_RETIRED)
            else -> error("unknown transition")
        }

        val id = statement
            .bind("id", version.id)
            .bind("by", version.modifiedBy)
            .bind("now", version.updatedAt.atOffset(ZoneOffset.UTC))
            .bind("expected", expectedVersion)
            .map { row, _ -> row.get("id", UUID::class.java)!! }
            .awaitOneOrNull() ?: return null

        return findVersionById(id)
    }

    private suspend fun insertGrants(versionId: UUID, grants: List<EntitlementGrant>) {
        grants.forEach { grant ->
            val intValue = (grant.value as? GrantValue.IntValue)?.value
            val boolValue = (grant.value as? GrantValue.BoolValue)?.value

            db.sql(INSERT_GRANT)
                .bind("vid", versionId)
                .bind("key", grant.key.value)
                .bind("type", grant.type.name)
                .bindNullable("intValue", intValue, Long::class.javaObjectType)
                .bindNullable("boolValue", boolValue, Boolean::class.javaObjectType)
                .fetch()
                .awaitRowsUpdated()
        }
    }

    private suspend fun loadGrants(versionId: UUID): List<EntitlementGrant> =
        db.sql(FIND_GRANTS)
            .bind("vid", versionId)
            .map { row, _ ->
                val type = EntitlementType.valueOf(row.get("value_type", String::class.java)!!)
                EntitlementGrant(
                    EntitlementKey.fromTrusted(row.get("entitlement_key", String::class.java)!!),
                    type,
                    if (type == EntitlementType.BOOLEAN) {
                        GrantValue.BoolValue(row.get("bool_value", Boolean::class.javaObjectType)!!)
                    } else {
                        GrantValue.IntValue(row.get("int_value", Long::class.javaObjectType)!!)
                    },
                )
            }
            .flow()
            .toList()

    private fun Readable.toPlan() = Plan(
        id = get("id", UUID::class.java)!!,
        appKey = get("app_key", String::class.java)!!,
        key = PlanKey.fromTrusted(get("plan_key", String::class.java)!!),
        name = get("name", String::class.java)!!,
        visibility = PlanVisibility.valueOf(get("visibility", String::class.java)!!),
        organizationId = get("organization_id", UUID::class.java),
        createdBy = get("created_by", String::class.java)!!,
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
    )

    private fun Readable.toPrice() = Price(
        currency = get("currency", String::class.java)!!,
        amountMinor = get("amount_minor", Long::class.javaObjectType)!!,
        chargeType = ChargeType.valueOf(get("charge_type", String::class.java)!!),
        period = get("period", String::class.java)?.let { BillingPeriod.valueOf(it) },
    )

    private fun Readable.toVersion(grants: List<EntitlementGrant>) = PlanVersion(
        id = get("id", UUID::class.java)!!,
        planId = get("plan_id", UUID::class.java)!!,
        number = get("version_number", Int::class.javaObjectType)!!,
        status = PlanVersionStatus.valueOf(get("status", String::class.java)!!),
        price = toPrice(),
        grants = grants,
        createdBy = get("created_by", String::class.java)!!,
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        modifiedBy = get("modified_by", String::class.java)!!,
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        approvedBy = get("approved_by", String::class.java),
        approvedAt = get("approved_at", OffsetDateTime::class.java)?.toInstant(),
        publishedAt = get("published_at", OffsetDateTime::class.java)?.toInstant(),
        retiredAt = get("retired_at", OffsetDateTime::class.java)?.toInstant(),
        version = get("version", Long::class.javaObjectType)!!,
    )

    private fun Readable.toPublishedSummary() = PublishedPlanSummary(
        plan = toPlan(),
        versionId = get("version_id", UUID::class.java)!!,
        versionNumber = get("version_number", Int::class.javaObjectType)!!,
        price = toPrice(),
        publishedAt = get("published_at", OffsetDateTime::class.java)!!.toInstant(),
    )

    private companion object {
        const val PLAN_COLUMNS =
            "p.id, p.app_key, p.plan_key, p.name, p.visibility, p.organization_id, " +
                    "p.created_by, p.created_at, p.updated_at "

        const val VERSION_COLUMNS =
            "v.id, v.plan_id, v.version_number, v.status, v.currency, v.amount_minor, " +
                    "v.charge_type, v.period, v.created_by, v.created_at, v.modified_by, v.updated_at, " +
                    "v.approved_by, v.approved_at, v.published_at, v.retired_at, v.version "

        const val INSERT_PLAN = """
            INSERT INTO plans.plan (
                id, app_key, plan_key, name, visibility, organization_id,
                created_by, created_at, updated_at
            )
            VALUES (
                :id, :appKey, :planKey, :name, :visibility, :org,
                :createdBy, :createdAt, :updatedAt
            )
        """

        const val FIND_PLAN =
            "SELECT $PLAN_COLUMNS FROM plans.plan p WHERE p.id = :id"

        const val NEXT_VERSION_NUMBER = """
            SELECT COALESCE(MAX(version_number), 0) + 1 AS n
            FROM plans.plan_version
            WHERE plan_id = :planId
        """

        const val INSERT_VERSION = """
            INSERT INTO plans.plan_version (
                id, plan_id, version_number, status, currency, amount_minor,
                charge_type, period, created_by, created_at, modified_by, updated_at
            )
            VALUES (
                :id, :planId, :number, 'DRAFT', :currency, :amount,
                :charge, :period, :createdBy, :createdAt, :modifiedBy, :updatedAt
            )
        """

        const val FIND_VERSION =
            "SELECT $VERSION_COLUMNS FROM plans.plan_version v WHERE v.plan_id = :planId AND v.id = :id"

        const val FIND_VERSION_BY_ID =
            "SELECT $VERSION_COLUMNS FROM plans.plan_version v WHERE v.id = :id"

        const val FIND_GRANTS = """
            SELECT entitlement_key, value_type, int_value, bool_value
            FROM plans.plan_version_entitlement
            WHERE plan_version_id = :vid
            ORDER BY entitlement_key
        """

        const val INSERT_GRANT = """
            INSERT INTO plans.plan_version_entitlement (
                plan_version_id, entitlement_key, value_type, int_value, bool_value
            )
            VALUES (:vid, :key, :type, :intValue, :boolValue)
        """

        const val DELETE_GRANTS = """
            DELETE FROM plans.plan_version_entitlement
            WHERE plan_version_id = :vid
        """

        const val UPDATE_DRAFT = """
            UPDATE plans.plan_version
            SET currency = :currency,
                amount_minor = :amount,
                charge_type = :charge,
                period = :period,
                modified_by = :by,
                updated_at = :now,
                version = version + 1
            WHERE id = :id
              AND status = 'DRAFT'
              AND version = :expected
            RETURNING id
        """

        const val MARK_PUBLISHED = """
            UPDATE plans.plan_version
            SET status = 'PUBLISHED',
                approved_by = :by,
                approved_at = :now,
                published_at = :now,
                modified_by = :by,
                updated_at = :now,
                version = version + 1
            WHERE id = :id
              AND status = 'DRAFT'
              AND version = :expected
            RETURNING id
        """

        const val MARK_RETIRED = """
            UPDATE plans.plan_version
            SET status = 'RETIRED',
                retired_at = :now,
                modified_by = :by,
                updated_at = :now,
                version = version + 1
            WHERE id = :id
              AND status = 'PUBLISHED'
              AND version = :expected
            RETURNING id
        """

        const val RETIRE_OTHER_PUBLISHED = """
            UPDATE plans.plan_version
            SET status = 'RETIRED',
                retired_at = :now,
                modified_by = :by,
                updated_at = :now,
                version = version + 1
            WHERE plan_id = :planId
              AND status = 'PUBLISHED'
              AND id <> :except
        """

        const val LIST_DEFINITIONS = """
            SELECT key, value_type, description, unit, failure_policy
            FROM plans.entitlement_definition
            WHERE status = 'ACTIVE'
            ORDER BY key
        """

        const val LIST_PLANS_FIRST = """
            SELECT $PLAN_COLUMNS
            FROM plans.plan p
            ORDER BY p.created_at DESC, p.id DESC
            LIMIT :limit
        """

        const val LIST_PLANS_AFTER = """
            SELECT $PLAN_COLUMNS
            FROM plans.plan p
            WHERE (p.created_at, p.id) < (:at, :cid)
            ORDER BY p.created_at DESC, p.id DESC
            LIMIT :limit
        """

        const val LIST_PLANS_APP_FIRST = """
            SELECT $PLAN_COLUMNS
            FROM plans.plan p
            WHERE p.app_key = :app
            ORDER BY p.created_at DESC, p.id DESC
            LIMIT :limit
        """

        const val LIST_PLANS_APP_AFTER = """
            SELECT $PLAN_COLUMNS
            FROM plans.plan p
            WHERE p.app_key = :app
              AND (p.created_at, p.id) < (:at, :cid)
            ORDER BY p.created_at DESC, p.id DESC
            LIMIT :limit
        """

        const val LIST_VERSIONS_OF_PLAN = """
            SELECT id, version_number, status, currency, amount_minor,
                   charge_type, period, published_at, retired_at, version
            FROM plans.plan_version
            WHERE plan_id = :planId
            ORDER BY version_number DESC
            LIMIT 200
        """

        const val VISIBLE_COLUMNS =
            "p.id, p.app_key, p.plan_key, p.name, p.visibility, p.organization_id, " +
                    "p.created_by, p.created_at, p.updated_at, " +
                    "v.id AS version_id, v.version_number, v.currency, v.amount_minor, " +
                    "v.charge_type, v.period, v.published_at "

        const val VISIBLE_FROM = """
            FROM plans.plan p
            JOIN plans.plan_version v
              ON v.plan_id = p.id
             AND v.status = 'PUBLISHED'
        """

        const val LIST_VISIBLE_FIRST = """
            SELECT $VISIBLE_COLUMNS
            $VISIBLE_FROM
            WHERE p.app_key = :app
              AND (p.visibility = 'PUBLIC' OR p.organization_id = :org)
            ORDER BY p.created_at DESC, p.id DESC
            LIMIT :limit
        """

        const val LIST_VISIBLE_AFTER = """
            SELECT $VISIBLE_COLUMNS
            $VISIBLE_FROM
            WHERE p.app_key = :app
              AND (p.visibility = 'PUBLIC' OR p.organization_id = :org)
              AND (p.created_at, p.id) < (:at, :cid)
            ORDER BY p.created_at DESC, p.id DESC
            LIMIT :limit
        """

        const val FIND_VISIBLE = """
            SELECT $VISIBLE_COLUMNS
            $VISIBLE_FROM
            WHERE p.id = :id
              AND (p.visibility = 'PUBLIC' OR p.organization_id = :org)
        """

        const val FIND_ASSIGNABLE = """
            SELECT $VERSION_COLUMNS
            FROM plans.plan_version v
            JOIN plans.plan p ON p.id = v.plan_id
            WHERE v.id = :vid
              AND v.status = 'PUBLISHED'
              AND (p.visibility = 'PUBLIC' OR p.organization_id = :org)
        """
    }
}