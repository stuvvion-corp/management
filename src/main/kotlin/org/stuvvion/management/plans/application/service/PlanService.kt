package org.stuvvion.management.plans.application.service

import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.audit.api.model.AuditRecord
import org.stuvvion.management.catalog.api.ApplicationLookup
import org.stuvvion.management.organizations.api.OrganizationLookup
import org.stuvvion.management.plans.api.PlanCatalogApi
import org.stuvvion.management.plans.api.model.PlanGrantView
import org.stuvvion.management.plans.api.model.PlanVersionSnapshot
import org.stuvvion.management.plans.application.command.CreatePlanCommand
import org.stuvvion.management.plans.application.command.GrantInput
import org.stuvvion.management.plans.application.command.PriceInput
import org.stuvvion.management.plans.application.command.VersionContentCommand
import org.stuvvion.management.plans.application.port.input.CreatePlan
import org.stuvvion.management.plans.application.port.input.CreatePlanVersion
import org.stuvvion.management.plans.application.port.input.PlatformPlanQueries
import org.stuvvion.management.plans.application.port.input.PublishPlanVersion
import org.stuvvion.management.plans.application.port.input.RetirePlanVersion
import org.stuvvion.management.plans.application.port.input.TenantPlanQueries
import org.stuvvion.management.plans.application.port.input.UpdateDraftVersion
import org.stuvvion.management.plans.application.port.output.PlanReader
import org.stuvvion.management.plans.application.port.output.PlanRepository
import org.stuvvion.management.plans.application.query.ListPlansQuery
import org.stuvvion.management.plans.application.query.PlanCursor
import org.stuvvion.management.plans.application.result.PlanPage
import org.stuvvion.management.plans.application.result.PublishedPlanPage
import org.stuvvion.management.plans.domain.model.AppKey
import org.stuvvion.management.plans.domain.model.BillingPeriod
import org.stuvvion.management.plans.domain.model.ChargeType
import org.stuvvion.management.plans.domain.model.EntitlementCatalog
import org.stuvvion.management.plans.domain.model.EntitlementGrant
import org.stuvvion.management.plans.domain.model.EntitlementKey
import org.stuvvion.management.plans.domain.model.GrantValue
import org.stuvvion.management.plans.domain.model.Plan
import org.stuvvion.management.plans.domain.model.PlanDetail
import org.stuvvion.management.plans.domain.model.PlanKey
import org.stuvvion.management.plans.domain.model.PlanVersion
import org.stuvvion.management.plans.domain.model.Price
import org.stuvvion.management.plans.domain.model.PublishedPlanDetail
import org.stuvvion.management.plans.domain.model.RawGrant
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.util.Uuid7

class PlanService(
    private val repository: PlanRepository,
    private val reader: PlanReader,
    private val applications: ApplicationLookup,
    private val organizations: OrganizationLookup,
    private val audit: AuditRecorder,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val requireDistinctApprover: Boolean = true,
) : CreatePlan, CreatePlanVersion, UpdateDraftVersion, PublishPlanVersion, RetirePlanVersion,
    PlatformPlanQueries, TenantPlanQueries, PlanCatalogApi {

    override suspend fun create(
        command: CreatePlanCommand,
        actor: Actor,
        correlationId: String?,
    ): Plan {
        val now = now()
        val plan = Plan.create(
            Uuid7.next(now),
            command.appKey,
            PlanKey.of(command.planKey),
            command.name,
            command.visibility,
            command.organizationId,
            actor.id,
            now,
        )

        if (!applications.isActive(plan.appKey)) throw NotFoundException("application")
        plan.organizationId?.let {
            if (!organizations.isActive(it)) throw NotFoundException("organization")
        }

        return tx.inTransaction {
            val saved = repository.insertPlan(plan)

            audit.record(
                AuditRecord(
                    actor = actor,
                    action = "plan.create",
                    targetType = "plan",
                    targetId = saved.id.toString(),
                    organizationId = saved.organizationId,
                    outcome = AuditOutcome.SUCCESS,
                    correlationId = correlationId,
                    metadata = mapOf(
                        "appKey" to saved.appKey,
                        "planKey" to saved.key.value,
                        "visibility" to saved.visibility.name,
                    ),
                ),
            )

            saved
        }
    }

    override suspend fun create(
        planId: UUID,
        content: VersionContentCommand,
        actor: Actor,
        correlationId: String?,
    ): PlanVersion {
        val now = now()
        val price = content.price.toDomain()
        val grants = resolveGrants(content.grants)

        return tx.inTransaction {
            val plan = repository.findPlan(planId) ?: throw NotFoundException("plan")
            val number = repository.nextVersionNumber(planId)
            val saved = repository.insertVersion(
                PlanVersion.draft(
                    Uuid7.next(now),
                    planId,
                    number,
                    price,
                    grants,
                    actor.id,
                    now,
                ),
            )

            audit.record(versionAudit(actor, "plan.version.create", plan, saved, correlationId))
            saved
        }
    }

    override suspend fun update(
        planId: UUID,
        versionId: UUID,
        content: VersionContentCommand,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
    ): PlanVersion {
        val now = now()
        val price = content.price.toDomain()
        val grants = resolveGrants(content.grants)

        return tx.inTransaction {
            val plan = repository.findPlan(planId) ?: throw NotFoundException("plan")
            val current = repository.findVersion(planId, versionId) ?: throw NotFoundException("plan version")

            current.requireDraft()

            if (current.version != expectedVersion) {
                throw ConflictException("plan version was modified by someone else")
            }

            val saved = repository.replaceDraft(
                current.withDraftContent(price, grants, actor.id, now),
                expectedVersion,
            ) ?: throw ConflictException("plan version was modified by someone else")

            audit.record(versionAudit(actor, "plan.version.update", plan, saved, correlationId))
            saved
        }
    }

    override suspend fun publish(
        planId: UUID,
        versionId: UUID,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
        selfApprove: Boolean,
    ): PlanVersion {
        val now = now()

        return tx.inTransaction {
            val plan = repository.findPlan(planId) ?: throw NotFoundException("plan")
            val current = repository.findVersion(planId, versionId) ?: throw NotFoundException("plan version")

            if (current.version != expectedVersion) {
                throw ConflictException("plan version was modified by someone else")
            }

            // El super admin (scope approvals:self-approve) puede publicar lo que él mismo redactó; el resto sigue con cuatro ojos.
            val next = current.published(actor.id, requireDistinctApprover && !selfApprove, now)

            repository.retireOtherPublished(planId, versionId, actor.id, now)

            val saved = repository.markPublished(next, expectedVersion)
                ?: throw ConflictException("plan version was modified by someone else")

            audit.record(
                versionAudit(
                    actor,
                    "plan.version.publish",
                    plan,
                    saved,
                    correlationId,
                    "approvedBy" to actor.id,
                ),
            )

            saved
        }
    }

    override suspend fun retire(
        planId: UUID,
        versionId: UUID,
        expectedVersion: Long,
        actor: Actor,
        correlationId: String?,
    ): PlanVersion {
        val now = now()

        return tx.inTransaction {
            val plan = repository.findPlan(planId) ?: throw NotFoundException("plan")
            val current = repository.findVersion(planId, versionId) ?: throw NotFoundException("plan version")

            if (current.version != expectedVersion) {
                throw ConflictException("plan version was modified by someone else")
            }

            val saved = repository.markRetired(
                current.retired(actor.id, now),
                expectedVersion,
            ) ?: throw ConflictException("plan version was modified by someone else")

            audit.record(versionAudit(actor, "plan.version.retire", plan, saved, correlationId))
            saved
        }
    }

    override suspend fun list(query: ListPlansQuery): PlanPage {
        val limit = query.limit.coerceIn(1, MAX_PAGE)
        val appKey = query.appKey?.let { AppKey.require(it) }
        val rows = reader.listPlans(query.copy(appKey = appKey, limit = limit + 1))
        val items = rows.take(limit)

        return PlanPage(
            items,
            if (rows.size > limit) {
                items.last().let { PlanCursor(it.createdAt, it.id) }
            } else {
                null
            },
        )
    }

    override suspend fun detail(planId: UUID): PlanDetail =
        reader.planDetail(planId) ?: throw NotFoundException("plan")

    override suspend fun version(planId: UUID, versionId: UUID): PlanVersion =
        repository.findVersion(planId, versionId) ?: throw NotFoundException("plan version")

    override suspend fun list(
        organizationId: UUID,
        appKey: String,
        cursor: PlanCursor?,
        limit: Int,
    ): PublishedPlanPage {
        val size = limit.coerceIn(1, MAX_PAGE)
        val rows = reader.listVisible(organizationId, AppKey.require(appKey), cursor, size + 1)
        val items = rows.take(size)

        return PublishedPlanPage(
            items,
            if (rows.size > size) {
                items.last().let { PlanCursor(it.plan.createdAt, it.plan.id) }
            } else {
                null
            },
        )
    }

    override suspend fun get(organizationId: UUID, planId: UUID): PublishedPlanDetail =
        reader.findVisible(organizationId, planId) ?: throw NotFoundException("plan")

    override suspend fun findAssignable(
        planVersionId: UUID,
        organizationId: UUID,
    ): PlanVersionSnapshot? {
        val version = reader.findAssignable(planVersionId, organizationId) ?: return null
        val plan = reader.planOf(version.planId) ?: return null

        return snapshotOf(plan, version)
    }

    override suspend fun snapshot(planVersionId: UUID): PlanVersionSnapshot? {
        val version = reader.findVersionById(planVersionId) ?: return null
        val plan = reader.planOf(version.planId) ?: return null

        return snapshotOf(plan, version)
    }

    private fun now() = clock.instant().truncatedTo(ChronoUnit.MICROS)

    private suspend fun resolveGrants(inputs: List<GrantInput>): List<EntitlementGrant> {
        val raw = inputs.map { it.toRaw() }
        return EntitlementCatalog(repository.listDefinitions()).resolve(raw)
    }

    private fun versionAudit(
        actor: Actor,
        action: String,
        plan: Plan,
        version: PlanVersion,
        correlationId: String?,
        vararg extra: Pair<String, String>,
    ) = AuditRecord(
        actor = actor,
        action = action,
        targetType = "plan_version",
        targetId = version.id.toString(),
        organizationId = plan.organizationId,
        outcome = AuditOutcome.SUCCESS,
        correlationId = correlationId,
        metadata = mapOf(
            "planId" to plan.id.toString(),
            "planKey" to plan.key.value,
            "versionNumber" to version.number.toString(),
            "status" to version.status.name,
        ) + extra,
    )

    private fun snapshotOf(plan: Plan, version: PlanVersion) = PlanVersionSnapshot(
        planVersionId = version.id,
        planId = plan.id,
        appKey = plan.appKey,
        planKey = plan.key.value,
        versionNumber = version.number,
        period = version.price.period?.name,
        grants = version.grants.map {
            PlanGrantView(
                it.key.value,
                it.type.name,
                (it.value as? GrantValue.IntValue)?.value,
                (it.value as? GrantValue.BoolValue)?.value,
            )
        },
    )

    private companion object {
        const val MAX_PAGE = 100

        fun PriceInput.toDomain(): Price = Price(
            currency = currency,
            amountMinor = amountMinor,
            chargeType = ChargeType.entries.firstOrNull { it.name == chargeType }
                ?: throw InvalidInputException("invalid chargeType"),
            period = period?.let { raw ->
                BillingPeriod.entries.firstOrNull { it.name == raw }
                    ?: throw InvalidInputException("invalid period")
            },
        )

        fun GrantInput.toRaw(): RawGrant {
            if ((intValue == null) == (boolValue == null)) {
                throw InvalidInputException("each entitlement needs exactly one of intValue or boolValue")
            }

            return RawGrant(
                EntitlementKey.of(key),
                if (intValue != null) {
                    GrantValue.IntValue(intValue)
                } else {
                    GrantValue.BoolValue(boolValue!!)
                },
            )
        }
    }
}